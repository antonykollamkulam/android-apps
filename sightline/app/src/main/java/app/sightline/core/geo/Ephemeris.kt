package app.sightline.core.geo

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

data class SunPosition(
    val azimuthDeg: Double,
    val elevationDeg: Double,
)

data class MoonPosition(
    val azimuthDeg: Double,
    val elevationDeg: Double,
    /** 0.0 = New Moon, 0.5 = Full Moon, 1.0 = New Moon */
    val phaseFraction: Double,
    val illuminationPercent: Int,
    val phaseName: String,
)

data class CelestialArcPoint(
    val epochMillis: Long,
    val azimuthDeg: Double,
    val elevationDeg: Double,
)

data class DayCelestialSummary(
    val sunNow: SunPosition,
    val moonNow: MoonPosition,
    val astroSunriseMillis: Long?,
    val astroSunsetMillis: Long?,
    /** Exact minute Sun clears/drops behind the real DEM ridges! */
    val ridgeSunriseMillis: Long?,
    val ridgeSunsetMillis: Long?,
    val goldenHourMorningEndMillis: Long?,
    val goldenHourEveningStartMillis: Long?,
    val solarNoonMillis: Long?,
    val solarNoonElevationDeg: Double,
    val moonriseMillis: Long?,
    val moonsetMillis: Long?,
    val sunArc: List<CelestialArcPoint>,
    val moonArc: List<CelestialArcPoint>,
)

/**
 * Analytical Solar & Lunar Ephemeris (NOAA / Jean Meeus low-precision formulas).
 * - Sun accuracy: ~0.01° - 0.02°
 * - Moon accuracy: ~0.3°
 * Supports terrain-aware local sunrise/sunset using [PanoramaData] ridges!
 */
object Ephemeris {

    private fun julianDay(epochMillis: Long): Double = epochMillis / 86_400_000.0 + 2_440_587.5

    /** Atmospheric refraction correction in degrees for apparent altitude near horizon. */
    private fun refractionDeg(trueElevDeg: Double): Double {
        if (trueElevDeg < -2.0) return 0.0
        val h = trueElevDeg.coerceAtLeast(-0.5)
        return (1.02 / tan((h + 10.3 / (h + 5.11)).toRadians())) / 60.0
    }

    fun sunPosition(latitude: Double, longitude: Double, epochMillis: Long): SunPosition {
        val jd = julianDay(epochMillis)
        val n = jd - 2_451_545.0
        val l = wrap360(280.460 + 0.9856474 * n)
        val g = wrap360(357.528 + 0.9856003 * n).toRadians()
        val lambda = wrap360(l + 1.915 * sin(g) + 0.020 * sin(2.0 * g)).toRadians()
        val epsilon = (23.439 - 0.0000004 * n).toRadians()

        val ra = atan2(cos(epsilon) * sin(lambda), cos(lambda))
        val dec = asin((sin(epsilon) * sin(lambda)).coerceIn(-1.0, 1.0))

        // Greenwich Mean Sidereal Time in degrees
        val gmst = wrap360(280.46061837 + 360.98564736629 * n)
        val lst = wrap360(gmst + longitude).toRadians()
        val ha = lst - ra

        val latR = latitude.toRadians()
        val sinAlt = (sin(latR) * sin(dec) + cos(latR) * cos(dec) * cos(ha)).coerceIn(-1.0, 1.0)
        val trueAltDeg = asin(sinAlt).toDegrees()
        val apparentAltDeg = trueAltDeg + refractionDeg(trueAltDeg)

        val azRad = atan2(-sin(ha), tan(dec) * cos(latR) - sin(latR) * cos(ha))
        val azimuthDeg = wrap360(azRad.toDegrees())
        return SunPosition(azimuthDeg, apparentAltDeg)
    }

    fun moonPosition(latitude: Double, longitude: Double, epochMillis: Long): MoonPosition {
        val jd = julianDay(epochMillis)
        val d = jd - 2_451_545.0

        // Low-precision lunar ecliptic coordinates (Meeus / Schlyter)
        val L = wrap360(218.316 + 13.176396 * d)
        val M = wrap360(134.963 + 13.064993 * d).toRadians()
        val F = wrap360(93.272 + 13.229350 * d).toRadians()

        val lonEcl = (L + 6.289 * sin(M)).toRadians()
        val latEcl = (5.128 * sin(F)).toRadians()
        val distKm = 385_001.0 - 20_905.0 * cos(M)
        val eps = (23.439 - 0.0000004 * d).toRadians()

        val ra = atan2(sin(lonEcl) * cos(eps) - tan(latEcl) * sin(eps), cos(lonEcl))
        val dec = asin((sin(latEcl) * cos(eps) + cos(latEcl) * sin(eps) * sin(lonEcl)).coerceIn(-1.0, 1.0))

        val gmst = wrap360(280.46061837 + 360.98564736629 * d)
        val lst = wrap360(gmst + longitude).toRadians()
        val ha = lst - ra

        val latR = latitude.toRadians()
        val sinAlt = (sin(latR) * sin(dec) + cos(latR) * cos(dec) * cos(ha)).coerceIn(-1.0, 1.0)
        var altDeg = asin(sinAlt).toDegrees()
        // Topocentric parallax correction (~0.95° at horizon)
        val parallaxDeg = (6371.0 / distKm).toDegrees() * cos(altDeg.toRadians())
        val topoAlt = altDeg - parallaxDeg
        altDeg = topoAlt + refractionDeg(topoAlt)

        val azRad = atan2(-sin(ha), tan(dec) * cos(latR) - sin(latR) * cos(ha))
        val azimuthDeg = wrap360(azRad.toDegrees())

        // Lunar phase from Sun-Moon ecliptic longitude difference
        val sunL = wrap360(280.460 + 0.9856474 * d)
        val sunG = wrap360(357.528 + 0.9856003 * d).toRadians()
        val sunLon = wrap360(sunL + 1.915 * sin(sunG) + 0.020 * sin(2.0 * sunG))
        val elongation = wrap360(lonEcl.toDegrees() - sunLon)
        val phaseFrac = elongation / 360.0
        val illum = ((1.0 - cos(elongation.toRadians())) * 50.0).roundToInt().coerceIn(0, 100)
        val phaseName = when {
            phaseFrac < 0.03 || phaseFrac > 0.97 -> "New Moon"
            phaseFrac < 0.22 -> "Waxing Crescent"
            phaseFrac < 0.28 -> "First Quarter"
            phaseFrac < 0.47 -> "Waxing Gibbous"
            phaseFrac < 0.53 -> "Full Moon"
            phaseFrac < 0.72 -> "Waning Gibbous"
            phaseFrac < 0.78 -> "Last Quarter"
            else -> "Waning Crescent"
        }
        return MoonPosition(azimuthDeg, altDeg, phaseFrac, illum, phaseName)
    }

    /**
     * Computes full 24-hour solar & lunar arcs, astronomical rise/set, golden hour, AND
     * terrain-aware ridge sunrise/sunset (when [panorama] is provided)!
     */
    fun computeDaySummary(
        latitude: Double,
        longitude: Double,
        targetMillis: Long,
        panorama: PanoramaData?,
        tzOffsetMillis: Long = TimeZone.getDefault().getOffset(targetMillis).toLong(),
    ): DayCelestialSummary {
        // Start of local day
        val localMs = targetMillis + tzOffsetMillis
        val dayStartLocal = localMs - ((localMs % 86_400_000L + 86_400_000L) % 86_400_000L)
        val dayStartUtc = dayStartLocal - tzOffsetMillis

        val sunNow = sunPosition(latitude, longitude, targetMillis)
        val moonNow = moonPosition(latitude, longitude, targetMillis)

        var astroRise: Long? = null
        var astroSet: Long? = null
        var ridgeRise: Long? = null
        var ridgeSet: Long? = null
        var goldenEndAm: Long? = null
        var goldenStartPm: Long? = null
        var noonMs: Long? = null
        var maxSunElev = -90.0
        var moonRise: Long? = null
        var moonSet: Long? = null

        val sunArc = ArrayList<CelestialArcPoint>(97)
        val moonArc = ArrayList<CelestialArcPoint>(97)

        val stepMs = 5 * 60_000L // 5-minute resolution
        var prevSun: SunPosition? = null
        var prevRidgeDiff: Double? = null
        var prevMoonElev: Double? = null

        for (min in 0..1440 step 5) {
            val t = dayStartUtc + min * 60_000L
            val s = sunPosition(latitude, longitude, t)
            val m = moonPosition(latitude, longitude, t)

            if (min % 15 == 0) {
                sunArc += CelestialArcPoint(t, s.azimuthDeg, s.elevationDeg)
                moonArc += CelestialArcPoint(t, m.azimuthDeg, m.elevationDeg)
            }

            if (s.elevationDeg > maxSunElev) {
                maxSunElev = s.elevationDeg
                noonMs = t
            }

            val ridgeElev = if (panorama != null && panorama.hasTerrain) panorama.horizonAt(s.azimuthDeg) else 0.0
            val ridgeDiff = s.elevationDeg - ridgeElev

            val ps = prevSun
            if (ps != null) {
                // Astronomical sunrise/sunset (-0.25° accounts for solar semi-diameter)
                if (ps.elevationDeg < -0.25 && s.elevationDeg >= -0.25 && astroRise == null) {
                    val f = (-0.25 - ps.elevationDeg) / (s.elevationDeg - ps.elevationDeg)
                    astroRise = t - stepMs + (f * stepMs).toLong()
                }
                if (ps.elevationDeg >= -0.25 && s.elevationDeg < -0.25) {
                    val f = (-0.25 - ps.elevationDeg) / (s.elevationDeg - ps.elevationDeg)
                    astroSet = t - stepMs + (f * stepMs).toLong()
                }
                // Golden hour (Sun 6° above horizon)
                if (ps.elevationDeg < 6.0 && s.elevationDeg >= 6.0 && goldenEndAm == null) {
                    goldenEndAm = t
                }
                if (ps.elevationDeg >= 6.0 && s.elevationDeg < 6.0) {
                    goldenStartPm = t
                }
            }

            val pr = prevRidgeDiff
            if (pr != null) {
                if (pr < 0.0 && ridgeDiff >= 0.0 && ridgeRise == null) {
                    val f = (0.0 - pr) / (ridgeDiff - pr)
                    ridgeRise = t - stepMs + (f * stepMs).toLong()
                }
                // Take the LAST downward crossing so a morning mountain spire doesn't report false sunset
                if (pr >= 0.0 && ridgeDiff < 0.0) {
                    val f = (0.0 - pr) / (ridgeDiff - pr)
                    ridgeSet = t - stepMs + (f * stepMs).toLong()
                }
            }

            val pm = prevMoonElev
            if (pm != null) {
                if (pm < 0.0 && m.elevationDeg >= 0.0 && moonRise == null) moonRise = t
                if (pm >= 0.0 && m.elevationDeg < 0.0 && moonSet == null) moonSet = t
            }

            prevSun = s
            prevRidgeDiff = ridgeDiff
            prevMoonElev = m.elevationDeg
        }

        return DayCelestialSummary(
            sunNow = sunNow,
            moonNow = moonNow,
            astroSunriseMillis = astroRise,
            astroSunsetMillis = astroSet,
            ridgeSunriseMillis = ridgeRise ?: astroRise,
            ridgeSunsetMillis = ridgeSet ?: astroSet,
            goldenHourMorningEndMillis = goldenEndAm,
            goldenHourEveningStartMillis = goldenStartPm,
            solarNoonMillis = noonMs,
            solarNoonElevationDeg = maxSunElev,
            moonriseMillis = moonRise,
            moonsetMillis = moonSet,
            sunArc = sunArc,
            moonArc = moonArc,
        )
    }

    fun formatTime(epochMillis: Long?): String {
        if (epochMillis == null) return "—"
        return SimpleDateFormat("h:mm a", Locale.US).format(Date(epochMillis))
    }
}
