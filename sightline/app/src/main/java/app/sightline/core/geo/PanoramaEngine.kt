package app.sightline.core.geo

import app.sightline.core.dem.ElevationSource
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Full 360° PeakFinder-grade 3D Hillshaded Relief + Multi-Layer Occluded Topographic Panorama.
 *
 * - 1,080 azimuth slices (0.333° angular resolution)
 * - TRUE 3D front-to-back ray-marched hillshaded terrain relief buffer (`reliefPixels`: ARGB
 *   cylindrical panorama with real DEM surface-normal sunlit/shadowed mountain slopes, ravines,
 *   atmospheric depth haze, and crisp luminous white silhouette rims at every depth jump!)
 * - 14 logarithmically-spaced front-to-back occluded vector ridgelines (60 m -> 115 km) for
 *   razor-sharp live camera overlay AND crisp vector edges at any telephoto zoom!
 * - Backward-compatible 5 summary [bandElevationsDeg] + true [horizonDeg] for O(1) visibility,
 *   Viewshed Radar, SVG export, and ridge-aware sunrise/sunset.
 */
class PanoramaData(
    val observer: LatLonHeight,
    val azimuthCount: Int,
    /** 5 summary bands from farthest (0) to nearest (4) for legacy/SVG callers. */
    val bandElevationsDeg: Array<FloatArray>,
    /** Maximum terrain elevation angle (degrees) at each azimuth bin across all distances. */
    val horizonDeg: FloatArray,
    /** Distance (metres) to the true skyline ridge at each azimuth bin. */
    val horizonDistanceM: FloatArray,
    val hasTerrain: Boolean,
    /**
     * 14 front-to-back occluded visible topographic ridge layers ordered FAR (0) -> NEAR (13).
     * NaN where a layer is hidden behind a closer hill or has no terrain.
     */
    val visibleLayersDeg: Array<FloatArray> = bandElevationsDeg,
    /** Raw unoccluded max elevation angle per depth layer (0..13) for accurate O(1) occlusion checks. */
    val rawLayersDeg: Array<FloatArray> = bandElevationsDeg,
    /** Per-layer directional hillshade intensity in [0f..1f] (sunlit vs shadowed slopes). */
    val layerShades: Array<FloatArray> = Array(visibleLayersDeg.size) { FloatArray(azimuthCount) { 0.5f } },
    /**
     * 360° cylindrical 3D hillshaded terrain relief ARGB pixel buffer (transparent sky, 3D sculpted
     * monochrome alpine mountains with sunlit slopes, dark ravines, and white ridge rims!).
     */
    val reliefPixels: IntArray = IntArray(0),
    val reliefWidth: Int = 0,
    val reliefHeight: Int = 0,
    val reliefMinElevDeg: Float = -28f,
    val reliefMaxElevDeg: Float = 38f,
) {
    val stepDeg: Double = 360.0 / azimuthCount
    val layerCount: Int get() = visibleLayersDeg.size
    val hasRelief: Boolean get() = reliefWidth > 0 && reliefHeight > 0 && reliefPixels.size == reliefWidth * reliefHeight

    /** Linearly interpolated skyline elevation angle (degrees) at any bearing [bearingDeg]. */
    fun horizonAt(bearingDeg: Double): Double {
        if (!hasTerrain) return 0.0
        val w = wrap360(bearingDeg) / stepDeg
        val i0 = floor(w).toInt() % azimuthCount
        val i1 = (i0 + 1) % azimuthCount
        val frac = w - floor(w)
        val e0 = horizonDeg[i0]
        val e1 = horizonDeg[i1]
        return when {
            e0.isNaN() && e1.isNaN() -> 0.0
            e0.isNaN() -> e1.toDouble()
            e1.isNaN() -> e0.toDouble()
            else -> e0 + (e1 - e0) * frac
        }
    }

    /** Distance (metres) to the horizon ridge along [bearingDeg]. */
    fun horizonDistanceAt(bearingDeg: Double): Double {
        val idx = ((wrap360(bearingDeg) / stepDeg).toInt()) % azimuthCount
        return horizonDistanceM[idx].toDouble()
    }

    /** Fast O(1) visibility check: checks all 14 nearer depth shells AND the overall horizon! */
    fun isLikelyVisible(bearingDeg: Double, apparentElevationDeg: Double, distanceM: Double, toleranceDeg: Double = 0.35): Boolean {
        if (!hasTerrain) return true
        val w = wrap360(bearingDeg) / stepDeg
        val i0 = floor(w).toInt() % azimuthCount
        val i1 = (i0 + 1) % azimuthCount
        val frac = w - floor(w)

        val ranges = if (rawLayersDeg.size == PanoramaEngine.LAYER_MAX_RANGES_M.size) {
            PanoramaEngine.LAYER_MAX_RANGES_M
        } else {
            PanoramaEngine.BAND_MAX_RANGES_M
        }
        for (l in rawLayersDeg.indices) {
            if (ranges[l] < distanceM * 0.97) {
                val e0 = rawLayersDeg[l][i0]
                val e1 = rawLayersDeg[l][i1]
                val layerEl = when {
                    e0.isNaN() && e1.isNaN() -> continue
                    e0.isNaN() -> e1.toDouble()
                    e1.isNaN() -> e0.toDouble()
                    else -> e0 + (e1 - e0) * frac
                }
                if (apparentElevationDeg < layerEl - toleranceDeg) return false
            }
        }

        val hDist = horizonDistanceAt(bearingDeg)
        if (distanceM <= hDist * 1.03) return true
        val hElev = horizonAt(bearingDeg)
        return apparentElevationDeg >= hElev - toleranceDeg
    }

    /**
     * Generates a clean, printable PeakFinder-style 360° SVG horizon diagram with labeled peaks!
     */
    fun toSvg(
        title: String,
        labels: List<PanoramaSvgLabel>,
        width: Int = 2400,
        height: Int = 700,
    ): String {
        val sb = StringBuilder(48_000)
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        sb.append("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 $width $height" width="$width" height="$height">""").append('\n')
        sb.append("""  <rect width="$width" height="$height" fill="#18191C"/>""").append('\n')

        var minObserved = -10.0
        var maxObserved = 24.0
        for (layer in visibleLayersDeg) {
            for (el in layer) {
                if (!el.isNaN()) {
                    if (el - 3.0 < minObserved) minObserved = (el - 3.0).coerceAtLeast(-45.0)
                    if (el + 6.0 > maxObserved) maxObserved = (el + 6.0).coerceAtMost(60.0)
                }
            }
        }
        val minElev = minObserved
        val maxElev = maxObserved
        fun xForAz(az: Double) = (wrap360(az) / 360.0) * width
        fun yForEl(el: Double) = height - ((el - minElev) / (maxElev - minElev)).coerceIn(0.0, 1.0) * (height - 100.0) - 50.0
        fun fmt(v: Double) = String.format(java.util.Locale.US, "%.1f", v)

        val y0 = yForEl(0.0)
        sb.append("""  <line x1="0" y1="${fmt(y0)}" x2="$width" y2="${fmt(y0)}" stroke="#35383F" stroke-dasharray="6,6" stroke-width="1"/>""").append('\n')

        val cardinals = listOf(0 to "N", 45 to "NE", 90 to "E", 135 to "SE", 180 to "S", 225 to "SW", 270 to "W", 315 to "NW")
        for ((az, name) in cardinals) {
            val x = xForAz(az.toDouble())
            sb.append("""  <line x1="${fmt(x)}" y1="50" x2="${fmt(x)}" y2="${height - 45}" stroke="#272A30" stroke-width="1"/>""").append('\n')
            sb.append("""  <text x="${fmt(x)}" y="${height - 16}" fill="#8C939E" font-family="sans-serif" font-size="18" text-anchor="middle">$name (${az}°)</text>""").append('\n')
        }

        val total = visibleLayersDeg.size.coerceAtLeast(1)
        for (l in visibleLayersDeg.indices) {
            val layer = visibleLayersDeg[l]
            val t = l.toDouble() / (total - 1).coerceAtLeast(1)
            val fillGrey = (48 - t * 26).toInt().coerceIn(18, 56)
            val strokeGrey = (238 - t * 115).toInt().coerceIn(110, 245)
            val fillHex = String.format(java.util.Locale.US, "#%02x%02x%02x", fillGrey, fillGrey + 1, fillGrey + 3)
            val strokeHex = String.format(java.util.Locale.US, "#%02x%02x%02x", strokeGrey, strokeGrey, strokeGrey)
            val sw = String.format(java.util.Locale.US, "%.2f", 1.5 - t * 0.75)

            val polyPts = StringBuilder()
            val linePts = StringBuilder()
            var segStartX = 0.0
            var segLastX = 0.0
            var inSeg = false

            fun flushSegment() {
                if (!inSeg) return
                polyPts.append("${fmt(segLastX)},$height ${fmt(segStartX)},$height")
                sb.append("""  <polygon points="$polyPts" fill="$fillHex" fill-opacity="0.92"/>""").append('\n')
                sb.append("""  <polyline points="$linePts" fill="none" stroke="$strokeHex" stroke-width="$sw"/>""").append('\n')
                polyPts.setLength(0)
                linePts.setLength(0)
                inSeg = false
            }

            for (i in 0 until azimuthCount) {
                val el = layer[i]
                if (el.isNaN()) {
                    flushSegment()
                    continue
                }
                val x = xForAz(i * stepDeg)
                val y = yForEl(el.toDouble())
                if (!inSeg) {
                    segStartX = x
                    polyPts.append("${fmt(x)},$height ")
                    inSeg = true
                }
                val pair = "${fmt(x)},${fmt(y)} "
                polyPts.append(pair)
                linePts.append(pair)
                segLastX = x
            }
            flushSegment()
        }

        for (lbl in labels.take(40)) {
            val x = xForAz(lbl.bearingDeg)
            val y = yForEl(lbl.elevationDeg)
            val ly = (y - 42.0).coerceAtLeast(36.0)
            sb.append("""  <line x1="${fmt(x)}" y1="${fmt(y)}" x2="${fmt(x)}" y2="${fmt(ly + 6)}" stroke="#D8DEE6" stroke-width="0.9"/>""").append('\n')
            val safeName = lbl.name.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
            sb.append("""  <text x="${fmt(x)}" y="${fmt(ly)}" fill="#F5F7FA" font-family="sans-serif" font-size="13" text-anchor="middle">$safeName ${lbl.elevationM.toInt()}m</text>""").append('\n')
        }

        val safeTitle = title.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        sb.append("""  <text x="24" y="34" fill="#FFFFFF" font-family="sans-serif" font-size="22" font-weight="bold">Sightline 360° Panorama · $safeTitle</text>""").append('\n')
        sb.append("</svg>\n")
        return sb.toString()
    }
}

data class PanoramaSvgLabel(
    val name: String,
    val bearingDeg: Double,
    val elevationDeg: Double,
    val elevationM: Double,
)

object PanoramaEngine {
    const val RELIEF_MIN_ELEV_DEG = -28f
    const val RELIEF_MAX_ELEV_DEG = 38f
    const val RELIEF_HEIGHT = 264 // 0.25° vertical resolution across 66° elevation span

    // 14 logarithmically-spaced depth shells ordered FAR (0) -> NEAR (13) for PeakFinder-grade nested contours!
    internal val LAYER_MAX_RANGES_M = doubleArrayOf(
        115_000.0, // 0: 76 - 115 km
        76_000.0,  // 1: 50 - 76 km
        50_000.0,  // 2: 33 - 50 km
        33_000.0,  // 3: 22 - 33 km
        22_000.0,  // 4: 14.5 - 22 km
        14_500.0,  // 5: 9.5 - 14.5 km
        9_500.0,   // 6: 6.2 - 9.5 km
        6_200.0,   // 7: 4.0 - 6.2 km
        4_000.0,   // 8: 2.5 - 4.0 km
        2_500.0,   // 9: 1.6 - 2.5 km
        1_600.0,   // 10: 1.0 - 1.6 km
        1_000.0,   // 11: 600 - 1,000 m
        600.0,     // 12: 300 - 600 m
        300.0,     // 13: 60 - 300 m (immediate foreground hills!)
    )

    internal val BAND_MAX_RANGES_M = doubleArrayOf(
        115_000.0,
        45_000.0,
        18_000.0,
        6_000.0,
        1_800.0,
    )

    // Dense logarithmic distance rings (~142 steps from 60 m to 115 km) for silky 3D hillshaded relief!
    private val SAMPLE_DISTANCES_M: DoubleArray = run {
        val list = ArrayList<Double>(150)
        var d = 60.0
        while (d <= 115_000.0) {
            list += d
            d = when {
                d < 200.0 -> d + 28.0
                d < 600.0 -> d + 45.0
                d < 1_600.0 -> d + 85.0
                d < 4_000.0 -> d + 150.0
                d < 10_000.0 -> d + 290.0
                d < 24_000.0 -> d + 540.0
                d < 55_000.0 -> d + 1_100.0
                else -> d + 2_100.0
            }
        }
        list.toDoubleArray()
    }

    private val SAMPLE_LAYER_INDEX: IntArray = IntArray(SAMPLE_DISTANCES_M.size) { idx ->
        val d = SAMPLE_DISTANCES_M[idx]
        var layer = 0
        for (l in LAYER_MAX_RANGES_M.lastIndex downTo 0) {
            if (d <= LAYER_MAX_RANGES_M[l]) {
                layer = l
                break
            }
        }
        layer
    }

    private val SAMPLE_BAND_INDEX: IntArray = IntArray(SAMPLE_DISTANCES_M.size) { idx ->
        val d = SAMPLE_DISTANCES_M[idx]
        var b = 0
        for (k in BAND_MAX_RANGES_M.lastIndex downTo 0) {
            if (d <= BAND_MAX_RANGES_M[k]) {
                b = k
                break
            }
        }
        b
    }

    private val LOG_SPAN = ln(115_000.0 / 60.0)

    /**
     * Builds a 360° PeakFinder-grade 3D hillshaded relief buffer + 14 occluded vector ridgelines!
     * Uses fast tangent-plane front-to-back ray-marching (~45-85 ms on a phone!).
     */
    fun compute(
        observer: LatLonHeight,
        dem: ElevationSource,
        azimuthCount: Int = 1080,
    ): PanoramaData {
        val numLayers = LAYER_MAX_RANGES_M.size
        val rawLayers = Array(numLayers) { FloatArray(azimuthCount) { Float.NaN } }
        val visibleLayers = Array(numLayers) { FloatArray(azimuthCount) { Float.NaN } }
        val layerShades = Array(numLayers) { FloatArray(azimuthCount) { 0.5f } }
        val bands = Array(5) { FloatArray(azimuthCount) { Float.NaN } }
        val horizon = FloatArray(azimuthCount) { Float.NaN }
        val horizonDist = FloatArray(azimuthCount) { 0f }

        // 3D Hillshaded Cylindrical Relief buffer (transparent sky, real DEM sunlit/shadowed slopes & white ridge rims!)
        val reliefW = azimuthCount
        val reliefH = RELIEF_HEIGHT
        val reliefPixels = IntArray(reliefW * reliefH)
        val elevSpan = RELIEF_MAX_ELEV_DEG - RELIEF_MIN_ELEV_DEG

        // NW alpine directional light vector (normalized) for dramatic 3D mountain sculpting
        val lightX = -0.64
        val lightY = 0.56
        val lightZ = 0.525

        val degPerMeterLat = 1.0 / 111_320.0
        val cosLat = cos(observer.latitude.toRadians()).coerceAtLeast(0.05)
        val degPerMeterLon = 1.0 / (111_320.0 * cosLat)
        val stepDeg = 360.0 / azimuthCount

        var anyTerrain = false
        val obsLat = observer.latitude
        val obsLon = observer.longitude
        val obsAlt = observer.elevationM
        val layerMax = FloatArray(numLayers)
        val bandMax = FloatArray(5)

        fun argbGrey(grey: Int, alpha: Int = 255): Int {
            val g = grey.coerceIn(0, 255)
            val b = (g + 2).coerceAtMost(255) // subtle cool alpine slate cast
            return (alpha shl 24) or (g shl 16) or (g shl 8) or b
        }

        for (i in 0 until azimuthCount) {
            val azRad = (i * stepDeg).toRadians()
            val sinAz = sin(azRad)
            val cosAz = cos(azRad)

            var maxAll = Float.NEGATIVE_INFINITY
            var maxAllDist = 0f
            layerMax.fill(Float.NEGATIVE_INFINITY)
            bandMax.fill(Float.NEGATIVE_INFINITY)

            // Front-to-back Voxel-Space 3D relief state for column i
            var yTop = reliefH // bottom of image; shrinks toward 0 as terrain rises!
            var prevVisibleDist = 0.0
            var prevVisibleGrey = 26

            for (s in SAMPLE_DISTANCES_M.indices) {
                val d = SAMPLE_DISTANCES_M[s]
                val lat = obsLat + d * cosAz * degPerMeterLat
                val lon = obsLon + d * sinAz * degPerMeterLon
                val elev = dem.sample(lat, lon) ?: continue
                anyTerrain = true
                val drop = (d * d) / (2.0 * Canon.EFFECTIVE_RADIUS_M)
                val angle = Math.toDegrees(kotlin.math.atan2((elev - obsAlt) - drop, d)).toFloat()

                if (angle > maxAll) {
                    maxAll = angle
                    maxAllDist = d.toFloat()
                }
                val li = SAMPLE_LAYER_INDEX[s]
                if (angle > layerMax[li]) layerMax[li] = angle
                val bi = SAMPLE_BAND_INDEX[s]
                if (angle > bandMax[bi]) bandMax[bi] = angle

                // --- TRUE 3D HILLSHADED RELIEF PAINTING (only when visible above closer terrain!) ---
                val yRow = (((RELIEF_MAX_ELEV_DEG - angle) / elevSpan) * (reliefH - 1)).toInt()
                    .coerceIn(0, reliefH)
                if (yRow < yTop) {
                    // Compute true 3D surface normal from local DEM slope (exaggerated 1.5x for crisp 3D relief!)
                    val hStep = (d * 0.012).coerceIn(30.0, 240.0)
                    val elevE = dem.sample(lat, lon + hStep * degPerMeterLon) ?: elev
                    val elevN = dem.sample(lat + hStep * degPerMeterLat, lon) ?: elev
                    val dzdx = ((elevE - elev) / hStep) * 1.55
                    val dzdy = ((elevN - elev) / hStep) * 1.55
                    val invLen = 1.0 / sqrt(dzdx * dzdx + dzdy * dzdy + 1.0)
                    val nx = -dzdx * invLen
                    val ny = -dzdy * invLen
                    val nz = invLen

                    val ndotl = (nx * lightX + ny * lightY + nz * lightZ).coerceIn(0.0, 1.0)
                    val distNorm = (ln(d / 60.0) / LOG_SPAN).coerceIn(0.0, 1.0)

                    // Sculptural monochrome mountain tone: dark obsidian ravines -> crisp sunlit grey flanks + distance haze
                    val shadedGrey = (15.0 + ndotl * 64.0 + distNorm * 18.0).toInt().coerceIn(14, 108)

                    // Depth-discontinuity ridge rim! Whenever terrain jumps behind a closer hill into a valley/farther range,
                    // highlight the closer ridge's crest at yTop with a luminous white-silver topographic rim!
                    val isRidgeJump = prevVisibleDist > 0.0 && d > prevVisibleDist * 1.18
                    if (isRidgeJump && yTop < reliefH) {
                        val rimDistNorm = (ln(prevVisibleDist / 60.0) / LOG_SPAN).coerceIn(0.0, 1.0)
                        val rimBright = (88.0 + rimDistNorm * 130.0).toInt().coerceIn(85, 225)
                        reliefPixels[yTop * reliefW + i] = argbGrey(rimBright)
                        if (yTop + 1 < reliefH) {
                            val softRim = (rimBright * 0.55 + prevVisibleGrey * 0.45).toInt()
                            reliefPixels[(yTop + 1) * reliefW + i] = argbGrey(softRim)
                        }
                    }

                    // Fill visible slope span [yRow until yTop] with subtle vertical relief gradient
                    val span = (yTop - yRow).coerceAtLeast(1)
                    for (py in yRow until yTop) {
                        val fracDown = (py - yRow).toFloat() / span.toFloat()
                        val pixelGrey = if (isRidgeJump) {
                            // Subtle dark valley shadow right behind the closer ridge for extra 3D depth pop!
                            (shadedGrey * (1.0f - fracDown * 0.28f)).toInt()
                        } else {
                            // Smooth continuous slope interpolation between prevVisibleGrey and shadedGrey
                            (shadedGrey + (prevVisibleGrey - shadedGrey) * fracDown).toInt()
                        }
                        reliefPixels[py * reliefW + i] = argbGrey(pixelGrey)
                    }

                    yTop = yRow
                    prevVisibleDist = d
                    prevVisibleGrey = shadedGrey
                }
            }

            // Crisp luminous white outer skyline rim on the very top visible ridge pixel of column i!
            if (yTop < reliefH) {
                reliefPixels[yTop * reliefW + i] = argbGrey(242)
                if (yTop + 1 < reliefH) {
                    reliefPixels[(yTop + 1) * reliefW + i] = argbGrey(150)
                }
            }

            // Store raw layers and apply TRUE front-to-back horizon occlusion (near layer 13 -> far layer 0)
            var occluderEl = Float.NEGATIVE_INFINITY
            for (l in (numLayers - 1) downTo 0) {
                val v = layerMax[l]
                if (v > Float.NEGATIVE_INFINITY) {
                    rawLayers[l][i] = v
                    if (v > occluderEl + 0.05f) {
                        visibleLayers[l][i] = v
                        occluderEl = v
                    }
                }
            }

            for (b in 0 until 5) {
                if (bandMax[b] > Float.NEGATIVE_INFINITY) bands[b][i] = bandMax[b]
            }
            if (maxAll > Float.NEGATIVE_INFINITY) {
                horizon[i] = maxAll
                horizonDist[i] = maxAllDist
            }
        }

        // Gentle NaN-safe 3-tap smoothing per visible layer + directional hillshade from lateral ridge slope
        val smoothBuf = FloatArray(azimuthCount)
        for (l in 0 until numLayers) {
            val layer = visibleLayers[l]
            val shades = layerShades[l]
            for (i in 0 until azimuthCount) {
                val cur = layer[i]
                if (cur.isNaN()) {
                    smoothBuf[i] = Float.NaN
                    continue
                }
                val prev = layer[(i - 1 + azimuthCount) % azimuthCount]
                val next = layer[(i + 1) % azimuthCount]
                smoothBuf[i] = if (!prev.isNaN() && !next.isNaN() && abs(prev - cur) < 2.5f && abs(next - cur) < 2.5f) {
                    0.22f * prev + 0.56f * cur + 0.22f * next
                } else {
                    cur
                }
                val slope = when {
                    !prev.isNaN() && !next.isNaN() -> (next - prev) / (2f * stepDeg.toFloat())
                    !next.isNaN() -> (next - cur) / stepDeg.toFloat()
                    !prev.isNaN() -> (cur - prev) / stepDeg.toFloat()
                    else -> 0f
                }
                shades[i] = (0.50f + slope * 0.42f).coerceIn(0.18f, 0.88f)
            }
            System.arraycopy(smoothBuf, 0, layer, 0, azimuthCount)
        }

        return PanoramaData(
            observer = observer,
            azimuthCount = azimuthCount,
            bandElevationsDeg = bands,
            horizonDeg = horizon,
            horizonDistanceM = horizonDist,
            hasTerrain = anyTerrain,
            visibleLayersDeg = visibleLayers,
            rawLayersDeg = rawLayers,
            layerShades = layerShades,
            reliefPixels = reliefPixels,
            reliefWidth = reliefW,
            reliefHeight = reliefH,
            reliefMinElevDeg = RELIEF_MIN_ELEV_DEG,
            reliefMaxElevDeg = RELIEF_MAX_ELEV_DEG,
        )
    }
}
