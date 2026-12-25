package app.sightline.net

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import app.sightline.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val htmlUrl: String,
    val expectedSha256: String?,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val currentVersion: String) : UpdateState
    data class Available(val release: ReleaseInfo) : UpdateState
    data class Downloading(val release: ReleaseInfo, val progressFraction: Float, val bytesRead: Long, val totalBytes: Long) : UpdateState
    data class ReadyToInstall(val release: ReleaseInfo, val apkFile: File) : UpdateState
    data class Error(val message: String) : UpdateState
}

/**
 * In-App Auto-Updater powered by GitHub Releases (`antonykollamkulam/android-apps`, tag prefix `sightline-v`).
 *
 * - Automatically checks for newer releases on launch (throttled) and on demand in Settings.
 * - Compares semantic versions (`2.0.1 > 2.0.0`) cleanly.
 * - Streams APK to `cacheDir/updates/` with live progress.
 * - Verifies SHA-256 checksum if present in the GitHub release notes (`SHA-256: ...`).
 * - Launches Android's system package installer via FileProvider (prompting for Unknown Sources
 *   permission smoothly if not yet granted).
 */
class AppUpdater(
    private val context: Context,
    private val client: OkHttpClient,
) {
    private val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }

    suspend fun checkForUpdate(
        currentVersion: String = BuildConfig.VERSION_NAME,
        repo: String = BuildConfig.GITHUB_REPO,
        tagPrefix: String = BuildConfig.RELEASE_TAG_PREFIX,
    ): UpdateState = withContext(Dispatchers.IO) {
        val url = "https://api.github.com/repos/$repo/releases?per_page=25"
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Sightline/$currentVersion")
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext UpdateState.Error("Update check failed (HTTP ${resp.code})")
                }
                val body = resp.body?.string() ?: "[]"
                val latest = findLatestSightlineRelease(body, tagPrefix)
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
        onProgress: (UpdateState.Downloading) -> Unit,
    ): UpdateState = withContext(Dispatchers.IO) {
        val destFile = File(updatesDir, "Sightline-${release.versionName}.apk")
        val tmpFile = File(updatesDir, "Sightline-${release.versionName}.apk.part")
        // Clean stale APKs
        updatesDir.listFiles()?.forEach { f ->
            if (f != destFile && f != tmpFile) runCatching { f.delete() }
        }

        val req = Request.Builder()
            .url(release.apkDownloadUrl)
            .header("User-Agent", "Sightline/${BuildConfig.VERSION_NAME}")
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

                body.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buf = ByteArray(32_768)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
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
                    }
                }

                // Verify SHA-256 if release notes specify one
                val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                val expected = release.expectedSha256?.lowercase()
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
            tmpFile.delete()
            UpdateState.Error(e.message ?: "APK download failed")
        }
    }

    /** Returns true if install intent was launched; false if user needs to grant Unknown Sources first. */
    fun launchInstaller(apkFile: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(settingsIntent)
            return false
        }

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        return true
    }

    companion object {
        private val SHA256_REGEX = Regex("""SHA-?256[:\s`]+([0-9a-fA-F]{64})""")

        fun findLatestSightlineRelease(releasesJson: String, tagPrefix: String = "sightline-v"): ReleaseInfo? {
            val arr = JSONArray(releasesJson)
            var best: ReleaseInfo? = null
            for (i in 0 until arr.length()) {
                val rel = arr.optJSONObject(i) ?: continue
                if (rel.optBoolean("draft", false)) continue
                val tag = rel.optString("tag_name")
                if (!tag.startsWith(tagPrefix, ignoreCase = true)) continue
                val version = tag.substring(tagPrefix.length).trimStart('v', 'V')
                val assets = rel.optJSONArray("assets") ?: continue
                var apkUrl: String? = null
                var apkSize = 0L
                for (j in 0 until assets.length()) {
                    val a = assets.optJSONObject(j) ?: continue
                    val name = a.optString("name")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = a.optString("browser_download_url")
                        apkSize = a.optLong("size", 0L)
                        break
                    }
                }
                if (apkUrl.isNullOrBlank()) continue
                val notes = rel.optString("body", "")
                val sha = SHA256_REGEX.find(notes)?.groupValues?.getOrNull(1)
                val info = ReleaseInfo(
                    tagName = tag,
                    versionName = version,
                    releaseName = rel.optString("name", tag),
                    releaseNotes = notes,
                    apkDownloadUrl = apkUrl,
                    apkSizeBytes = apkSize,
                    htmlUrl = rel.optString("html_url", ""),
                    expectedSha256 = sha,
                )
                if (best == null || compareSemver(info.versionName, best.versionName) > 0) {
                    best = info
                }
            }
            return best
        }

        fun compareSemver(a: String, b: String): Int {
            val pa = a.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val pb = b.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val maxLen = maxOf(pa.size, pb.size)
            for (i in 0 until maxLen) {
                val va = pa.getOrElse(i) { 0 }
                val vb = pb.getOrElse(i) { 0 }
                if (va != vb) return va.compareTo(vb)
            }
            return 0
        }
    }
}
