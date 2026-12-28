package com.example.net

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val htmlUrl: String,
    val expectedSha256: String?
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val currentVersion: String) : UpdateState
    data class Available(val release: ReleaseInfo) : UpdateState
    data class Downloading(
        val release: ReleaseInfo,
        val progressFraction: Float,
        val bytesRead: Long,
        val totalBytes: Long
    ) : UpdateState
    data class ReadyToInstall(val release: ReleaseInfo, val apkFile: File) : UpdateState
    data class Error(val message: String) : UpdateState
}

/**
 * In-App Auto-Updater powered by GitHub Releases (`antonykollamkulam/android-apps`,
 * tag prefix `dwarf-eq-guide-v`).
 *
 * Checks for newer releases on GitHub, downloads the APK to app cache with live progress,
 * verifies ZIP magic + SHA-256 checksum (when present in release notes), and hands off
 * to Android's package installer via FileProvider.
 */
class AppUpdater(
    private val context: Context,
    private val client: OkHttpClient = defaultClient()
) {
    private val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
    private val downloadMutex = Mutex()

    suspend fun checkForUpdate(
        currentVersion: String = BuildConfig.VERSION_NAME,
        repo: String = BuildConfig.GITHUB_REPO,
        tagPrefix: String = BuildConfig.RELEASE_TAG_PREFIX
    ): UpdateState = withContext(Dispatchers.IO) {
        val url = "https://api.github.com/repos/$repo/releases?per_page=100"
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "DwarfEQGuide/$currentVersion")
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext UpdateState.Error("Update check failed (HTTP ${resp.code})")
                }
                val body = resp.body?.string() ?: "[]"
                val latest = findLatestRelease(body, tagPrefix)
                    ?: return@withContext UpdateState.UpToDate(currentVersion)

                if (compareSemver(latest.versionName, currentVersion) > 0) {
                    UpdateState.Available(latest)
                } else {
                    UpdateState.UpToDate(currentVersion)
                }
            }
        }.getOrElse { e ->
            UpdateState.Error(e.message ?: "Unable to reach GitHub Releases")
        }
    }

    suspend fun downloadRelease(
        release: ReleaseInfo,
        onProgress: (UpdateState.Downloading) -> Unit
    ): UpdateState = withContext(Dispatchers.IO) {
        if (!downloadMutex.tryLock()) {
            return@withContext UpdateState.Error("Download already in progress")
        }
        updatesDir.mkdirs()
        val safeVer = release.versionName.replace(Regex("[^0-9A-Za-z._-]"), "_")
        val destFile = File(updatesDir, "Dwarf-EQ-Guide-$safeVer.apk")
        var tmpFile: File? = null
        try {
            val expected = release.expectedSha256?.lowercase()
            if (destFile.exists() && destFile.length() > 100_000L && !expected.isNullOrBlank()) {
                val cachedSha = runCatching { sha256OfFile(destFile) }.getOrNull()
                if (cachedSha == expected) {
                    return@withContext UpdateState.ReadyToInstall(release, destFile)
                }
            }

            updatesDir.listFiles()?.forEach { f ->
                if (f != destFile) runCatching { f.delete() }
            }

            tmpFile = File.createTempFile("Dwarf-EQ-Guide-$safeVer-", ".apk.part", updatesDir)
            val req = Request.Builder()
                .url(release.apkDownloadUrl)
                .header("User-Agent", "DwarfEQGuide/${BuildConfig.VERSION_NAME}")
                .build()

            runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext UpdateState.Error("Download failed (HTTP ${resp.code})")
                    }
                    val body = resp.body ?: return@withContext UpdateState.Error("Empty APK download")
                    val total = body.contentLength().takeIf { it > 0 } ?: release.apkSizeBytes
                    val digest = MessageDigest.getInstance("SHA-256")
                    var readTotal = 0L
                    var lastEmit = 0L
                    val header = ByteArray(4)
                    var headerRead = 0

                    body.byteStream().use { input ->
                        FileOutputStream(tmpFile).use { output ->
                            val buf = ByteArray(32_768)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                if (headerRead < 4) {
                                    val copyLen = minOf(4 - headerRead, n)
                                    System.arraycopy(buf, 0, header, headerRead, copyLen)
                                    headerRead += copyLen
                                }
                                output.write(buf, 0, n)
                                digest.update(buf, 0, n)
                                readTotal += n
                                val now = System.currentTimeMillis()
                                if (now - lastEmit >= 120L || readTotal == total) {
                                    lastEmit = now
                                    val frac = if (total > 0) (readTotal.toFloat() / total).coerceIn(0f, 1f) else 0f
                                    onProgress(UpdateState.Downloading(release, frac, readTotal, total))
                                }
                            }
                            output.flush()
                        }
                    }

                    val isZip = headerRead == 4 &&
                        header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() &&
                        header[2] == 0x03.toByte() && header[3] == 0x04.toByte()
                    if (!isZip || readTotal < 100_000L) {
                        tmpFile.delete()
                        return@withContext UpdateState.Error("Downloaded file was incomplete or invalid — please retry.")
                    }

                    val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!expected.isNullOrBlank() && actualSha != expected) {
                        tmpFile.delete()
                        return@withContext UpdateState.Error("APK checksum mismatch — download aborted for safety.")
                    }

                    if (destFile.exists()) destFile.delete()
                    if (!tmpFile.renameTo(destFile)) {
                        tmpFile.copyTo(destFile, overwrite = true)
                        tmpFile.delete()
                    }
                    UpdateState.ReadyToInstall(release, destFile)
                }
            }.getOrElse { e ->
                tmpFile?.delete()
                UpdateState.Error(e.message ?: "APK download failed")
            }
        } finally {
            tmpFile?.let { if (it.exists()) runCatching { it.delete() } }
            downloadMutex.unlock()
        }
    }

    private fun sha256OfFile(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(32_768)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Returns true if install intent was launched; false if Unknown Sources permission is needed first. */
    fun launchInstaller(apkFile: File): Boolean {
        if (!apkFile.exists()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(settingsIntent) }
            return false
        }

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(installIntent)
            true
        }.getOrDefault(false)
    }

    companion object {
        private val SHA256_REGEX = Regex("""SHA-?256[^\n0-9a-fA-F]{0,40}([0-9a-fA-F]{64})""", RegexOption.IGNORE_CASE)

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        fun findLatestRelease(
            releasesJson: String,
            tagPrefix: String = "dwarf-eq-guide-v"
        ): ReleaseInfo? {
            val arr = JSONArray(releasesJson)
            var best: ReleaseInfo? = null
            for (i in 0 until arr.length()) {
                val rel = arr.optJSONObject(i) ?: continue
                if (rel.optBoolean("draft", false) || rel.optBoolean("prerelease", false)) continue
                val tag = if (rel.isNull("tag_name")) "" else rel.optString("tag_name", "")
                if (!tag.startsWith(tagPrefix, ignoreCase = true)) continue
                val version = tag.substring(tagPrefix.length).trimStart('v', 'V')
                val assets = rel.optJSONArray("assets") ?: continue
                var apkUrl: String? = null
                var apkSize = 0L
                var fallbackUrl: String? = null
                var fallbackSize = 0L
                for (j in 0 until assets.length()) {
                    val a = assets.optJSONObject(j) ?: continue
                    val name = if (a.isNull("name")) "" else a.optString("name", "")
                    if (!name.endsWith(".apk", ignoreCase = true)) continue
                    val url = if (a.isNull("browser_download_url")) "" else a.optString("browser_download_url", "")
                    if (url.isBlank()) continue
                    val sz = a.optLong("size", 0L)
                    if (!name.contains("debug", ignoreCase = true) && !name.contains("unsigned", ignoreCase = true)) {
                        apkUrl = url
                        apkSize = sz
                        break
                    } else if (fallbackUrl == null) {
                        fallbackUrl = url
                        fallbackSize = sz
                    }
                }
                val finalApkUrl = apkUrl ?: fallbackUrl ?: continue
                val finalApkSize = if (apkUrl != null) apkSize else fallbackSize
                val notes = if (rel.isNull("body")) "" else rel.optString("body", "")
                val sha = SHA256_REGEX.find(notes)?.groupValues?.getOrNull(1)
                val info = ReleaseInfo(
                    tagName = tag,
                    versionName = version,
                    releaseName = if (rel.isNull("name")) tag else rel.optString("name", tag).ifBlank { tag },
                    releaseNotes = notes,
                    apkDownloadUrl = finalApkUrl,
                    apkSizeBytes = finalApkSize,
                    htmlUrl = if (rel.isNull("html_url")) "" else rel.optString("html_url", ""),
                    expectedSha256 = sha
                )
                if (best == null || compareSemver(info.versionName, best.versionName) > 0) {
                    best = info
                }
            }
            return best
        }

        fun compareSemver(a: String, b: String): Int {
            val aCore = a.substringBefore('-')
            val bCore = b.substringBefore('-')
            val pa = aCore.split('.').map { it.toIntOrNull() ?: 0 }
            val pb = bCore.split('.').map { it.toIntOrNull() ?: 0 }
            val maxLen = maxOf(pa.size, pb.size)
            for (i in 0 until maxLen) {
                val va = pa.getOrElse(i) { 0 }
                val vb = pb.getOrElse(i) { 0 }
                if (va != vb) return va.compareTo(vb)
            }
            val aPre = a.contains('-')
            val bPre = b.contains('-')
            return when {
                !aPre && bPre -> 1
                aPre && !bPre -> -1
                aPre && bPre -> a.substringAfter('-').compareTo(b.substringAfter('-'))
                else -> 0
            }
        }
    }
}
