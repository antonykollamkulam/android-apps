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

        // 1. Background (photo/camera frame or velvety PeakFinder dark studio sky + 3D hillshaded relief!)
        if (background != null) {
            val scale = maxOf(w.toFloat() / background.width, h.toFloat() / background.height)
            val dw = background.width * scale
            val dh = background.height * scale
            val left = (w - dw) / 2f
            val top = (h - dh) / 2f
            canvas.drawBitmap(background, null, RectF(left, top, left + dw, top + dh), Paint(Paint.FILTER_BITMAP_FLAG))
        } else {
            val skyPaint = Paint().apply {
                shader = LinearGradient(0f, 0f, 0f, h.toFloat(), Color.parseColor("#191B1F"), Color.parseColor("#23262C"), Shader.TileMode.CLAMP)
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), skyPaint)
            if (panorama != null && panorama.hasRelief) {
                val pose = basis.toPose()
                val hfov = basis.horizontalFovDeg.coerceIn(5.0, 140.0)
                val vfov = Math.toDegrees(2.0 * kotlin.math.atan(kotlin.math.tan(Math.toRadians(hfov / 2.0)) * (h.toFloat() / w.coerceAtLeast(1))))
                val pxPerDegX = w / hfov.toFloat()
                val pxPerDegY = h / vfov.toFloat()
                val overscanDeg = (hfov * 0.68).coerceAtMost(175.0)
                val spanDeg = overscanDeg * 2.0
                val azStart = wrap360(pose.headingDeg - overscanDeg)
                val dstLeft = (w / 2f) - (overscanDeg.toFloat() * pxPerDegX)
                val dstTop = (h / 2f) - (panorama.reliefMaxElevDeg - pose.pitchDeg.toFloat()) * pxPerDegY
                val dstBottom = (h / 2f) - (panorama.reliefMinElevDeg - pose.pitchDeg.toFloat()) * pxPerDegY
                val reliefBmp = Bitmap.createBitmap(panorama.reliefPixels, panorama.reliefWidth, panorama.reliefHeight, Bitmap.Config.ARGB_8888)
                val filterPaint = Paint(Paint.FILTER_BITMAP_FLAG)
                canvas.save()
                canvas.rotate(pose.rollDeg.toFloat(), w / 2f, h / 2f)
                if (dstBottom < h + 200f) {
                    val groundPaint = Paint().apply { color = Color.parseColor("#131417") }
                    canvas.drawRect(-w * 0.4f, dstBottom - 2f, w * 1.4f, h + 300f, groundPaint)
                }
                val rw = panorama.reliefWidth
                val rh = panorama.reliefHeight
                val azEnd = azStart + spanDeg
                if (azEnd <= 360.0) {
                    val srcX = ((azStart / 360.0) * rw).roundToInt().coerceIn(0, rw - 1)
                    val srcW = ((spanDeg / 360.0) * rw).roundToInt().coerceIn(1, rw - srcX)
                    val dstW = spanDeg.toFloat() * pxPerDegX
                    canvas.drawBitmap(reliefBmp, android.graphics.Rect(srcX, 0, srcX + srcW, rh), RectF(dstLeft, dstTop, dstLeft + dstW, dstBottom), filterPaint)
                } else {
                    val deg1 = 360.0 - azStart
                    val deg2 = azEnd - 360.0
                    val srcX1 = ((azStart / 360.0) * rw).roundToInt().coerceIn(0, rw - 1)
                    val dstW1 = deg1.toFloat() * pxPerDegX
                    canvas.drawBitmap(reliefBmp, android.graphics.Rect(srcX1, 0, rw, rh), RectF(dstLeft, dstTop, dstLeft + dstW1, dstBottom), filterPaint)
                    val srcW2 = ((deg2 / 360.0) * rw).roundToInt().coerceIn(1, rw)
                    val dstW2 = deg2.toFloat() * pxPerDegX
                    canvas.drawBitmap(reliefBmp, android.graphics.Rect(0, 0, srcW2, rh), RectF(dstLeft + dstW1, dstTop, dstLeft + dstW1 + dstW2, dstBottom), filterPaint)
                }
                canvas.restore()
                reliefBmp.recycle()
            }
        }

        // 2. Smooth 14-layer front-to-back occluded PeakFinder ridgelines (zero North 0°/360° seam!)
        if (panorama != null && panorama.hasTerrain) {
            val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }

            val halfSteps = ceil((basis.horizontalFovDeg * 0.70) / panorama.stepDeg).toInt().coerceAtMost(panorama.azimuthCount / 2)
            val centerIdx = ((wrap360(headingDeg) / panorama.stepDeg).roundToInt()) % panorama.azimuthCount
            val layers = panorama.visibleLayersDeg
            val totalLayers = layers.size.coerceAtLeast(1)
            val scaleFactor = w / 1080f

            fun drawLayer(elevs: FloatArray, depthFrac: Float, isMain: Boolean) {
                val path = Path()
                var segCount = 0
                var prevX = 0f
                var prevY = 0f
                for (step in -halfSteps..halfSteps) {
                    val i = ((centerIdx + step) % panorama.azimuthCount + panorama.azimuthCount) % panorama.azimuthCount
                    val el = elevs[i]
                    if (el.isNaN()) {
                        if (segCount >= 2) path.lineTo(prevX, prevY)
                        segCount = 0
                        continue
                    }
                    val az = i * panorama.stepDeg
                    val hit = projectDirection(az, el.toDouble(), basis, w.toFloat(), h.toFloat())
                    if (hit.depthM <= 0.4) {
                        if (segCount >= 2) path.lineTo(prevX, prevY)
                        segCount = 0
                        continue
                    }
                    if (segCount == 0 || abs(hit.x - prevX) > w * 0.14f) {
                        if (segCount >= 2) path.lineTo(prevX, prevY)
                        path.moveTo(hit.x, hit.y)
                        segCount = 1
                    } else if (segCount == 1) {
                        path.lineTo(hit.x, hit.y)
                        segCount = 2
                    } else {
                        path.quadTo(prevX, prevY, (prevX + hit.x) * 0.5f, (prevY + hit.y) * 0.5f)
                        segCount++
                    }
                    prevX = hit.x
                    prevY = hit.y
                }
                if (segCount >= 2) path.lineTo(prevX, prevY)

                val alpha = if (isMain) 245 else ((218 - depthFrac * 145).toInt().coerceIn(60, 225))
                val sw = (if (isMain) 2.5f else (2.1f - depthFrac * 1.0f).coerceIn(1.0f, 2.1f)) * scaleFactor
                if (background != null) {
                    haloPaint.strokeWidth = sw + 1.8f * scaleFactor
                    haloPaint.color = Color.argb((alpha * 0.42f).toInt(), 255, 255, 255)
                    canvas.drawPath(path, haloPaint)
                    linePaint.strokeWidth = sw
                    linePaint.color = Color.argb(alpha, 16, 19, 24)
                    canvas.drawPath(path, linePaint)
                } else {
                    linePaint.strokeWidth = sw
                    linePaint.color = Color.argb(if (isMain) 240 else (alpha * 0.72f).toInt(), 243, 246, 250)
                    canvas.drawPath(path, linePaint)
                }
            }

            for (l in layers.indices) {
                drawLayer(layers[l], l.toFloat() / (totalLayers - 1).coerceAtLeast(1).toFloat(), isMain = false)
            }
            drawLayer(panorama.horizonDeg, 0f, isMain = true)
        }

        // 3. PeakFinder-style 45°-angled dark peak pills with straight vertical white hairline stems!
        val scaleFactor = w / 1080f
        val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(210, 18, 20, 24) }
        val stemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(215, 240, 244, 248)
            strokeWidth = 1.6f * scaleFactor
        }
        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 23f * scaleFactor
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val elevPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B8C0CC")
            textSize = 19f * scaleFactor
        }

        val placedX = ArrayList<Float>()
        val minSpacing = 76f * scaleFactor
        val galleryY = h * 0.28f
        for (lm in landmarks.filter { it.isVisible || it.place.isHome }.take(35)) {
            if (placedX.size >= 14) break
            val hit = projectDirection(lm.bearingDeg, lm.apparentElevationDeg, basis, w.toFloat(), h.toFloat())
            if (!hit.onScreen || hit.y > h - 140f * scaleFactor || hit.y < 100f * scaleFactor) continue
            if (placedX.any { abs(it - hit.x) < minSpacing }) continue
            placedX += hit.x

            val stemTopY = if (background == null) {
                minOf(hit.y - 42f * scaleFactor, galleryY).coerceAtLeast(95f * scaleFactor)
            } else {
                (hit.y - 36f * scaleFactor).coerceAtLeast(95f * scaleFactor)
            }
            canvas.drawLine(hit.x, hit.y, hit.x, stemTopY, stemPaint)
            canvas.drawCircle(hit.x, hit.y, 3.5f * scaleFactor, stemPaint)

            val nameStr = lm.place.name
            val elevStr = lm.place.elevationM?.let { " " + formatMeters(it, imperial).replace(" ", "") }.orEmpty()
            val nameW = namePaint.measureText(nameStr)
            val elevW = if (elevStr.isNotEmpty()) elevPaint.measureText(elevStr) else 0f
            val pillW = nameW + elevW + 28f * scaleFactor
            val pillH = 38f * scaleFactor

            canvas.save()
            canvas.translate(hit.x, stemTopY)
            canvas.rotate(-45f)
            val rect = RectF(-10f * scaleFactor, -pillH / 2f, pillW - 10f * scaleFactor, pillH / 2f)
            canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, pillBg)
            val baseline = 7f * scaleFactor
            canvas.drawText(nameStr, 4f * scaleFactor, baseline, namePaint)
            if (elevStr.isNotEmpty()) {
                canvas.drawText(elevStr, 4f * scaleFactor + nameW, baseline, elevPaint)
            }
            canvas.restore()
        }

        // 4. Crisp telemetry watermark strip at bottom (hemisphere-aware + auto-fit width!)
        val footerH = 92f * scaleFactor
        val footerPaint = Paint().apply { color = Color.argb(220, 16, 18, 22) }
        canvas.drawRect(0f, h - footerH, w.toFloat(), h.toFloat(), footerPaint)
        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0EA5E9")
            textSize = 26f * scaleFactor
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
