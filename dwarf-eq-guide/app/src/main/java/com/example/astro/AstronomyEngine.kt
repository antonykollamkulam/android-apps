package com.example.astro

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

enum class TargetCategory(val label: String) {
    NEBULA("Nebula"),
    GALAXY("Galaxy"),
    CLUSTER("Cluster"),
    PLANETARY("Planetary")
}

enum class VisibilityBand(val label: String) {
    OPTIMAL("Optimal (30°+)"),
    VISIBLE("Visible (15°–30°)"),
    LOW("Low (0°–15°)"),
    BELOW_HORIZON("Below Horizon")
}

data class CelestialObject(
    val id: String,
    val name: String,
    val catalog: String,
    val category: TargetCategory,
    val constellation: String,
    val raHours: Double,          // J2000 Right Ascension in decimal hours [0, 24)
    val decDeg: Double,           // J2000 Declination in degrees [-90, 90]
    val visualMagnitude: Double,
    val angularSizeArcmin: String,
    val recommendedFilter: String, // e.g. "Duo-Band (Ha+OIII)" or "VIS / Astro"
    val eqExposureGuide: String    // e.g. "60s · Gain 60"
)

data class HorizontalPosition(
    val altitudeDeg: Double,
    val azimuthDeg: Double,
    val hourAngleHours: Double,
    val visibility: VisibilityBand
)

data class RankedTarget(
    val target: CelestialObject,
    val position: HorizontalPosition
)

data class PolarTargetInfo(
    val isNorthernHemisphere: Boolean,
    val poleName: String,
    val guideStar: String,
    val targetAzimuthDeg: Double,
    val targetTiltDeg: Double,
    val compassDirection: String,
    val lowLatitudeHint: String?
)

object AstronomyEngine {

    /**
     * Prime deep-sky catalog curated for Dwarf 3's 35mm f/4.3 tele lens (~3.1° x 1.7° FOV)
     * in equatorial (EQ) mode, with real J2000 RA/Dec coordinates.
     */
    val Catalog: List<CelestialObject> = listOf(
        CelestialObject(
            "M42", "Orion Nebula", "M42", TargetCategory.NEBULA, "Orion",
            raHours = 5.588, decDeg = -5.391, visualMagnitude = 4.0,
            angularSizeArcmin = "85' × 60'",
            recommendedFilter = "Duo-Band (Ha+OIII) / VIS",
            eqExposureGuide = "30s · Gain 60 (avoid core clip)"
        ),
        CelestialObject(
            "IC434", "Horsehead & Flame Nebulae", "IC 434 / NGC 2024", TargetCategory.NEBULA, "Orion",
            raHours = 5.683, decDeg = -2.458, visualMagnitude = 6.8,
            angularSizeArcmin = "60' × 10'",
            recommendedFilter = "Duo-Band (Ha+OIII)",
            eqExposureGuide = "60s · Gain 60"
        ),
        CelestialObject(
            "NGC2244", "Rosette Nebula", "NGC 2237 / 2244", TargetCategory.NEBULA, "Monoceros",
            raHours = 6.532, decDeg = 4.948, visualMagnitude = 4.8,
            angularSizeArcmin = "80' × 80'",
            recommendedFilter = "Duo-Band (Ha+OIII)",
            eqExposureGuide = "60s · Gain 60"
        ),
        CelestialObject(
            "M31", "Andromeda Galaxy", "M31", TargetCategory.GALAXY, "Andromeda",
            raHours = 0.712, decDeg = 41.269, visualMagnitude = 3.4,
            angularSizeArcmin = "178' × 63'",
            recommendedFilter = "Astro / VIS",
            eqExposureGuide = "30s–60s · Gain 60"
        ),
        CelestialObject(
            "M33", "Triangulum Galaxy", "M33", TargetCategory.GALAXY, "Triangulum",
            raHours = 1.564, decDeg = 30.660, visualMagnitude = 5.7,
            angularSizeArcmin = "73' × 45'",
            recommendedFilter = "Astro / VIS",
            eqExposureGuide = "60s · Gain 60"
        ),
        CelestialObject(
            "M45", "Pleiades Star Cluster", "M45", TargetCategory.CLUSTER, "Taurus",
            raHours = 3.790, decDeg = 24.117, visualMagnitude = 1.6,
            angularSizeArcmin = "110'",
            recommendedFilter = "VIS (Reflection dust)",
            eqExposureGuide = "30s · Gain 60"
        ),
        CelestialObject(
            "IC1805", "Heart Nebula", "IC 1805", TargetCategory.NEBULA, "Cassiopeia",
            raHours = 2.545, decDeg = 61.450, visualMagnitude = 6.5,
            angularSizeArcmin = "150' × 150'",
            recommendedFilter = "Duo-Band (Ha+OIII)",
            eqExposureGuide = "60s · Gain 60"
        ),
        CelestialObject(
            "NGC7000", "North America Nebula", "NGC 7000", TargetCategory.NEBULA, "Cygnus",
            raHours = 20.980, decDeg = 44.330, visualMagnitude = 4.0,
            angularSizeArcmin = "120' × 100'",
            recommendedFilter = "Duo-Band (Ha+OIII)",
            eqExposureGuide = "60s · Gain 60"
        ),
        CelestialObject(
            "NGC6960", "Eastern & Western Veil Nebula", "NGC 6960 / 6992", TargetCategory.NEBULA, "Cygnus",
            raHours = 20.761, decDeg = 30.716, visualMagnitude = 7.0,
            angularSizeArcmin = "180'",
            recommendedFilter = "Duo-Band (Ha+OIII)",
            eqExposureGuide = "60s · Gain 60"
        ),
        CelestialObject(
            "M8", "Lagoon Nebula", "M8", TargetCategory.NEBULA, "Sagittarius",
            raHours = 18.060, decDeg = -24.387, visualMagnitude = 6.0,
            angularSizeArcmin = "90' × 40'",
            recommendedFilter = "Duo-Band (Ha+OIII)",
            eqExposureGuide = "60s · Gain 60"
        ),
        CelestialObject(
            "M20", "Trifid Nebula", "M20", TargetCategory.NEBULA, "Sagittarius",
            raHours = 18.043, decDeg = -23.030, visualMagnitude = 6.3,
            angularSizeArcmin = "28'",
            recommendedFilter = "Duo-Band / VIS",
            eqExposureGuide = "60s · Gain 60"
        ),
        CelestialObject(
            "M16", "Eagle Nebula (Pillars)", "M16", TargetCategory.NEBULA, "Serpens",
            raHours = 18.313, decDeg = -13.783, visualMagnitude = 6.0,
            angularSizeArcmin = "70' × 50'",
            recommendedFilter = "Duo-Band (Ha+OIII)",
            eqExposureGuide = "60s · Gain 60"
        ),
        CelestialObject(
            "M17", "Omega (Swan) Nebula", "M17", TargetCategory.NEBULA, "Sagittarius",
            raHours = 18.346, decDeg = -16.176, visualMagnitude = 6.0,
            angularSizeArcmin = "46' × 37'",
            recommendedFilter = "Duo-Band (Ha+OIII)",
            eqExposureGuide = "60s · Gain 60"
        ),
        CelestialObject(
            "M27", "Dumbbell Nebula", "M27", TargetCategory.PLANETARY, "Vulpecula",
            raHours = 19.993, decDeg = 22.721, visualMagnitude = 7.5,
            angularSizeArcmin = "8' × 6'",
            recommendedFilter = "Duo-Band (Ha+OIII)",
            eqExposureGuide = "60s · Gain 60"
        ),
        CelestialObject(
            "M57", "Ring Nebula", "M57", TargetCategory.PLANETARY, "Lyra",
            raHours = 18.893, decDeg = 33.029, visualMagnitude = 8.8,
            angularSizeArcmin = "1.4' × 1.0'",
            recommendedFilter = "Duo-Band / Astro",
            eqExposureGuide = "30s–60s · Gain 60"
        ),
        CelestialObject(
            "M81", "Bode's & Cigar Galaxies", "M81 / M82", TargetCategory.GALAXY, "Ursa Major",
            raHours = 9.926, decDeg = 69.065, visualMagnitude = 6.9,
            angularSizeArcmin = "27' × 14'",
            recommendedFilter = "Astro / VIS",
            eqExposureGuide = "60s · Gain 60"
        ),
        CelestialObject(
            "M51", "Whirlpool Galaxy", "M51", TargetCategory.GALAXY, "Canes Venatici",
            raHours = 13.498, decDeg = 47.195, visualMagnitude = 8.4,
            angularSizeArcmin = "11' × 7'",
            recommendedFilter = "Astro / VIS",
            eqExposureGuide = "60s · Gain 60"
        ),
        CelestialObject(
            "M101", "Pinwheel Galaxy", "M101", TargetCategory.GALAXY, "Ursa Major",
            raHours = 14.053, decDeg = 54.349, visualMagnitude = 7.9,
            angularSizeArcmin = "29' × 27'",
            recommendedFilter = "Astro / VIS",
            eqExposureGuide = "60s · Gain 60"
        ),
        CelestialObject(
            "M13", "Hercules Globular Cluster", "M13", TargetCategory.CLUSTER, "Hercules",
            raHours = 16.695, decDeg = 36.461, visualMagnitude = 5.8,
            angularSizeArcmin = "20'",
            recommendedFilter = "VIS / Astro",
            eqExposureGuide = "30s · Gain 60"
        ),
        CelestialObject(
            "NGC3372", "Carina Nebula", "NGC 3372", TargetCategory.NEBULA, "Carina",
            raHours = 10.751, decDeg = -59.867, visualMagnitude = 1.0,
            angularSizeArcmin = "120' × 120'",
            recommendedFilter = "Duo-Band (Ha+OIII)",
            eqExposureGuide = "60s · Gain 60"
        ),
        CelestialObject(
            "NGC5139", "Omega Centauri", "NGC 5139", TargetCategory.CLUSTER, "Centaurus",
            raHours = 13.446, decDeg = -47.479, visualMagnitude = 3.9,
            angularSizeArcmin = "36'",
            recommendedFilter = "VIS / Astro",
            eqExposureGuide = "30s · Gain 60"
        ),
        CelestialObject(
            "NGC2070", "Tarantula Nebula (LMC)", "NGC 2070", TargetCategory.NEBULA, "Dorado",
            raHours = 5.644, decDeg = -69.101, visualMagnitude = 8.0,
            angularSizeArcmin = "40' × 25'",
            recommendedFilter = "Duo-Band (Ha+OIII)",
            eqExposureGuide = "60s · Gain 60"
        )
    )

    /** Convert Unix epoch milliseconds to Julian Date. */
    fun julianDate(utcMillis: Long): Double {
        return utcMillis / 86_400_000.0 + 2_440_587.5
    }

    /** Greenwich Mean Sidereal Time in decimal hours [0, 24). */
    fun gmstHours(utcMillis: Long): Double {
        val jd = julianDate(utcMillis)
        val d = jd - 2_451_545.0
        val gmstDeg = 280.46061837 + 360.98564736629 * d
        return normalizeDegrees(gmstDeg) / 15.0
    }

    /** Local Sidereal Time in decimal hours [0, 24). East longitude is positive. */
    fun localSiderealTimeHours(lonDeg: Double, utcMillis: Long): Double {
        val lst = gmstHours(utcMillis) + lonDeg / 15.0
        return ((lst % 24.0) + 24.0) % 24.0
    }

    /**
     * Compute real-time horizontal coordinates (Altitude & Azimuth) for a celestial target.
     */
    fun computeHorizontalPosition(
        raHours: Double,
        decDeg: Double,
        latDeg: Double,
        lonDeg: Double,
        utcMillis: Long
    ): HorizontalPosition {
        val lstHours = localSiderealTimeHours(lonDeg, utcMillis)
        var haHours = lstHours - raHours
        while (haHours < -12.0) haHours += 24.0
        while (haHours > 12.0) haHours -= 24.0

        val haRad = Math.toRadians(haHours * 15.0)
        val decRad = Math.toRadians(decDeg)
        val latRad = Math.toRadians(latDeg)

        val sinAlt = (sin(decRad) * sin(latRad) + cos(decRad) * cos(latRad) * cos(haRad))
            .coerceIn(-1.0, 1.0)
        val altRad = asin(sinAlt)
        val altDeg = Math.toDegrees(altRad)

        val y = -sin(haRad) * cos(decRad)
        val x = sin(decRad) * cos(latRad) - cos(decRad) * sin(latRad) * cos(haRad)
        val azDeg = normalizeDegrees(Math.toDegrees(atan2(y, x)))

        val band = when {
            altDeg >= 30.0 -> VisibilityBand.OPTIMAL
            altDeg >= 15.0 -> VisibilityBand.VISIBLE
            altDeg >= 0.0 -> VisibilityBand.LOW
            else -> VisibilityBand.BELOW_HORIZON
        }

        return HorizontalPosition(
            altitudeDeg = altDeg,
            azimuthDeg = azDeg,
            hourAngleHours = haHours,
            visibility = band
        )
    }

    /** Rank the catalog by live altitude (highest & currently visible first). */
    fun rankTargetsForNow(
        latDeg: Double,
        lonDeg: Double,
        utcMillis: Long,
        catalog: List<CelestialObject> = Catalog
    ): List<RankedTarget> {
        return catalog.map { target ->
            RankedTarget(
                target = target,
                position = computeHorizontalPosition(
                    raHours = target.raHours,
                    decDeg = target.decDeg,
                    latDeg = latDeg,
                    lonDeg = lonDeg,
                    utcMillis = utcMillis
                )
            )
        }.sortedWith(
            compareByDescending<RankedTarget> { it.position.altitudeDeg }
                .thenBy { it.target.visualMagnitude }
        )
    }

    /** Polar alignment target and wedge angle derived from observer latitude. */
    fun polarTargetForLatitude(latDeg: Double): PolarTargetInfo {
        val isNorth = latDeg >= 0.0
        val absLat = abs(latDeg).coerceIn(0.0, 90.0)
        val lowLatHint = when {
            absLat < 5.0 -> "Very close to the equator (${"%.1f".format(java.util.Locale.US, absLat)}°). " +
                "The celestial pole sits near the horizon — ensure your tripod is dead-level and point Dwarf 3 cleanly toward ${if (isNorth) "True North" else "True South"}."
            absLat < 15.0 -> "Low latitude (${"%.1f".format(java.util.Locale.US, absLat)}°): " +
                "the pole sits low on the horizon. Use a clear ${if (isNorth) "northern" else "southern"} view and let Dwarf 3's 3-point EQ plate-solve refine your alignment."
            else -> null
        }
        return PolarTargetInfo(
            isNorthernHemisphere = isNorth,
            poleName = if (isNorth) "North Celestial Pole" else "South Celestial Pole",
            guideStar = if (isNorth) "Polaris" else "Sigma Octantis",
            targetAzimuthDeg = if (isNorth) 0.0 else 180.0,
            targetTiltDeg = absLat,
            compassDirection = if (isNorth) "True North (0°)" else "True South (180°)",
            lowLatitudeHint = lowLatHint
        )
    }

    fun normalizeDegrees(deg: Double): Double {
        val m = deg % 360.0
        return if (m < 0.0) m + 360.0 else m
    }

    /** Shortest signed angle from currentDeg to targetDeg in [-180, +180]. */
    fun shortestAngleDelta(currentDeg: Double, targetDeg: Double): Double {
        var delta = (targetDeg - currentDeg) % 360.0
        if (delta > 180.0) delta -= 360.0
        if (delta < -180.0) delta += 360.0
        return delta
    }

    fun formatCardinal(azimuthDeg: Double): String {
        val dirs = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        val idx = (((normalizeDegrees(azimuthDeg) + 22.5) / 45.0).toInt()) % 8
        return dirs[idx]
    }

    fun formatLst(lstHours: Double): String {
        val totalMinutes = ((lstHours % 24.0 + 24.0) % 24.0 * 60.0).toInt()
        val h = (totalMinutes / 60) % 24
        val m = totalMinutes % 60
        return String.format(java.util.Locale.US, "%02dh %02dm", h, m)
    }
}
