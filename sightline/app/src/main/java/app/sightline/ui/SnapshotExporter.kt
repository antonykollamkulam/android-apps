package app.sightline.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import app.sightline.core.geo.CameraBasis
import app.sightline.core.geo.PanoramaData
import app.sightline.core.geo.cardinal
import app.sightline.core.geo.formatDistance
import app.sightline.core.geo.formatLatLon
import app.sightline.core.geo.formatMeters
import app.sightline.core.geo.projectDirection
import app.sightline.core.geo.wrap360
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Renders a shareable high-resolution AR Postcard combining either a captured camera frame,
 * an imported gallery photo, or a pure PeakFinder topographic panorama with ridge silhouettes,
 * anti-overlap peak labels, and a clean telemetry footer!
 */
object SnapshotExporter {

    fun renderPostcard(
        context: Context,
        background: Bitmap?,
        width: Int,
        height: Int,
        basis: CameraBasis,
        headingDeg: Double,
        observerLat: Double,
        observerLon: Double,
        observerAltM: Double,
        panorama: PanoramaData?,
        landmarks: List<VisibleLandmark>,
        targetTitle: String?,
        imperial: Boolean,
    ): File {
        // Preserve EXACT viewport aspect ratio when scaling so AR ridges & labels never shift in landscape!
        val srcW = width.coerceAtLeast(360)
        val srcH = height.coerceAtLeast(360)
        val maxDim = maxOf(srcW, srcH).toFloat()
        val scaleToTarget = when {
            maxDim > 1920f -> 1920f / maxDim
            maxDim < 1080f -> 1080f / maxDim
            else -> 1f
        }
        val w = (srcW * scaleToTarget).roundToInt().coerceAtLeast(480)
        val h = (srcH * scaleToTarget).roundToInt().coerceAtLeast(480)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        // 1. Background (photo/camera frame or rich atmospheric panorama sky)
        if (background != null) {
            val scale = maxOf(w.toFloat() / background.width, h.toFloat() / background.height)
            val dw = background.width * scale
            val dh = background.height * scale
            val left = (w - dw) / 2f
            val top = (h - dh) / 2f
            canvas.drawBitmap(background, null, RectF(left, top, left + dw, top + dh), Paint(Paint.FILTER_BITMAP_FLAG))
        } else {
            val skyPaint = Paint().apply {
                shader = LinearGradient(0f, 0f, 0f, h.toFloat(), Color.parseColor("#0A1526"), Color.parseColor("#1D3956"), Shader.TileMode.CLAMP)
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), skyPaint)
        }

        // 2. PeakFinder ridge silhouettes (monotonic left-to-right azimuth order -> zero 0°/360° North seam!)
        if (panorama != null && panorama.hasTerrain) {
            val bandAlpha = if (background != null) 75 else 210
            val fillColors = intArrayOf(
                Color.argb(bandAlpha, 29, 52, 74),
                Color.argb(bandAlpha, 25, 44, 63),
                Color.argb(bandAlpha, 21, 37, 54),
                Color.argb(bandAlpha, 17, 29, 43),
                Color.argb(bandAlpha, 11, 19, 29),
            )
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.6f
                color = Color.argb(215, 165, 218, 255)
            }
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

            val halfSteps = ceil((basis.horizontalFovDeg * 0.72) / panorama.stepDeg).toInt().coerceAtMost(panorama.azimuthCount / 2)
            val centerIdx = ((wrap360(headingDeg) / panorama.stepDeg).roundToInt()) % panorama.azimuthCount

            for (b in panorama.bandElevationsDeg.indices) {
                val band = panorama.bandElevationsDeg[b]
                val ridgePath = Path()
                val fillPath = Path()
                var started = false
                var firstX = 0f
                var lastX = 0f

                fun closeFillSegment() {
                    if (!started) return
                    fillPath.lineTo(lastX, h.toFloat())
                    fillPath.lineTo(firstX, h.toFloat())
                    fillPath.close()
                    started = false
                }

                for (step in -halfSteps..halfSteps) {
                    val i = ((centerIdx + step) % panorama.azimuthCount + panorama.azimuthCount) % panorama.azimuthCount
                    val el = band[i]
                    if (el.isNaN()) {
                        closeFillSegment()
                        continue
                    }
                    val az = i * panorama.stepDeg
                    val hit = projectDirection(az, el.toDouble(), basis, w.toFloat(), h.toFloat())
                    if (hit.depthM <= 0.4) {
                        closeFillSegment()
                        continue
                    }
                    if (!started || abs(hit.x - lastX) > w * 0.22f) {
                        closeFillSegment()
                        ridgePath.moveTo(hit.x, hit.y)
                        fillPath.moveTo(hit.x, h.toFloat())
                        fillPath.lineTo(hit.x, hit.y)
                        firstX = hit.x
                        started = true
                    } else {
                        ridgePath.lineTo(hit.x, hit.y)
                        fillPath.lineTo(hit.x, hit.y)
                    }
                    lastX = hit.x
                }
                closeFillSegment()

                fillPaint.color = fillColors[b]
                canvas.drawPath(fillPath, fillPaint)
                canvas.drawPath(ridgePath, strokePaint)
            }
        }

        // 3. Anti-overlap Peak & Landmark Labels
        val labelBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(195, 14, 21, 30) }
        val stemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(215, 90, 180, 255); strokeWidth = 2.4f }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B8CBE0")
            textSize = 20f
        }

        val placedBoxes = ArrayList<RectF>()
        for (lm in landmarks.filter { it.isVisible || it.place.isHome }.take(35)) {
            val hit = projectDirection(lm.bearingDeg, lm.apparentElevationDeg, basis, w.toFloat(), h.toFloat())
            if (!hit.onScreen || hit.y > h - 150f || hit.y < 80f) continue
            val elevPart = lm.place.elevationM?.let { " · ${formatMeters(it, imperial)}" }.orEmpty()
            val sub = "${formatDistance(lm.distanceM, imperial)}$elevPart"
            val textW = maxOf(titlePaint.measureText(lm.place.name), subPaint.measureText(sub), 120f) + 28f
            val boxH = 62f
            var boxY = (hit.y - 105f).coerceAtLeast(36f)
            val boxX = (hit.x - textW / 2f).coerceIn(16f, (w - textW - 16f).coerceAtLeast(16f))
            var rect = RectF(boxX, boxY, boxX + textW, boxY + boxH)
            var tries = 0
            while (placedBoxes.any { RectF.intersects(it, rect) } && tries < 4) {
                boxY -= (boxH + 10f)
                rect = RectF(boxX, boxY, boxX + textW, boxY + boxH)
                tries++
            }
            if (boxY < 20f || placedBoxes.any { RectF.intersects(it, rect) }) continue
            placedBoxes += rect

            canvas.drawLine(hit.x, hit.y, rect.centerX(), rect.bottom, stemPaint)
            canvas.drawCircle(hit.x, hit.y, 6f, stemPaint)
            canvas.drawRoundRect(rect, 14f, 14f, labelBg)
            canvas.drawText(lm.place.name, rect.left + 14f, rect.top + 28f, titlePaint)
            canvas.drawText(sub, rect.left + 14f, rect.top + 52f, subPaint)
        }

        // 4. Crisp telemetry watermark strip at bottom (hemisphere-aware + auto-fit width!)
        val footerH = 104f
        val footerPaint = Paint().apply { color = Color.argb(225, 10, 15, 22) }
        canvas.drawRect(0f, h - footerH, w.toFloat(), h.toFloat(), footerPaint)
        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#5BB4FF")
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D4E1EE")
            textSize = 22f
        }
        val dateStr = SimpleDateFormat("dd MMM yyyy · HH:mm", Locale.US).format(Date())
        val headingStr = "${wrap360(headingDeg).roundToInt() % 360}° ${cardinal(headingDeg)}"
        val header = if (targetTitle != null) "Sightline · $targetTitle" else "Sightline 2.0"
        val metaLine = "${formatLatLon(observerLat, observerLon, 4)} · Alt ${formatMeters(observerAltM, imperial)} · Facing $headingStr · $dateStr"
        val availW = (w - 56f).coerceAtLeast(240f)
        while (brandPaint.measureText(header) > availW && brandPaint.textSize > 16f) {
            brandPaint.textSize -= 2f
        }
        while (metaPaint.measureText(metaLine) > availW && metaPaint.textSize > 13f) {
            metaPaint.textSize -= 1.5f
        }
        canvas.drawText(header, 28f, h - 60f, brandPaint)
        canvas.drawText(metaLine, 28f, h - 24f, metaPaint)

        val dir = File(context.cacheDir, "snapshots").apply { mkdirs() }
        // Clean old snapshot cache files beyond latest 10
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(10)?.forEach { runCatching { it.delete() } }
        val outFile = File(dir, "sightline_${System.currentTimeMillis()}.png")
        FileOutputStream(outFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 94, it) }
        bmp.recycle()
        return outFile
    }

    fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String): Boolean {
        return runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }
}
