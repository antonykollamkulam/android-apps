package app.sightline.core.flight

import app.sightline.core.geo.Canon
import app.sightline.core.geo.Ephemeris
import app.sightline.core.geo.LatLon
import app.sightline.core.geo.apparentElevationDeg
import app.sightline.core.geo.directGeodesic
import app.sightline.core.geo.inverseGeodesic
import app.sightline.core.geo.signedDeltaDegrees
import app.sightline.core.geo.toDegrees
import app.sightline.core.geo.toRadians
import app.sightline.core.geo.wrap360
import app.sightline.core.search.IndexedPlace
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class WindowSide(val label: String, val seatHint: String) {
    LEFT("Left Window", "Seats A"),
    RIGHT("Right Window", "Seats F / K"),
}

data class FlightPoseEstimate(
    val latitude: Double,
    val longitude: Double,
    val altitudeM: Double,
    val aircraftHeadingDeg: Double,
    val windowLookBearingDeg: Double,
    val groundSpeedKmh: Double,
    val distanceFlownM: Double,
    val distanceRemainingM: Double,
    val etaMinutes: Int,
    val horizonRangeM: Double,
    val horizonDipDeg: Double,
)

data class PassingAlert(
    val place: IndexedPlace,
    val windowSide: WindowSide,
    val closestDistanceM: Double,
    val alongTrackRemainingM: Double,
    val etaMinutes: Int,
    val passedAlready: Boolean,
)

data class SeatRecommendation(
    val recommendedSide: WindowSide,
    val leftLandmarks: List<String>,
    val rightLandmarks: List<String>,
    val homeWindowSide: WindowSide?,
    val homeClosestKm: Double?,
    val sunSide: WindowSide?,
    val hasSunriseOrSunset: Boolean,
    val headline: String,
    val details: String,
)

data class FlightLandmark(
    val place: IndexedPlace,
    val distanceM: Double,
    val bearingDeg: Double,
    val apparentElevationDeg: Double,
    val windowSide: WindowSide,
    val priority: Double,
)

/**
 * High-Altitude (up to 45,000 ft / 420 km horizon) Flight Math & Window-Seat Engine.
 *
 * Solves every real-world airplane problem:
 * - True spherical 400 km horizon distance & dip angle (-3.3° at 35,000 ft)
 * - Fuselage-proof window look bearing perpendicular to aircraft track (Left -90° / Right +90°)
 * - ISA barometric Cabin Pressure Altitude readout from the phone's barometer
 * - Closest-Point-of-Approach ("Passing Home in 6 min on your RIGHT window!")
 * - Pre-flight Left vs. Right Window Seat & Sun Glare Advisor!
 */
object FlightEngine {

    const val MAX_AERIAL_RANGE_M = 420_000.0
    const val DEFAULT_CRUISE_ALT_M = 10_668.0 // 35,000 ft
    const val DEFAULT_CRUISE_SPEED_KMH = 850.0

    /** Geometric + atmospheric-refraction horizon distance (metres) from [altitudeM]. */
    fun horizonDistanceM(altitudeM: Double): Double {
        val h = altitudeM.coerceAtLeast(10.0)
        return sqrt(2.0 * Canon.EFFECTIVE_RADIUS_M * h + h * h)
    }

    /** Dip angle of the Earth's horizon below horizontal (negative degrees, e.g. -3.3° at 35,000 ft). */
    fun horizonDipDeg(altitudeM: Double): Double {
        val h = altitudeM.coerceAtLeast(1.0)
        val r = Canon.EFFECTIVE_RADIUS_M
        return -acos((r / (r + h)).coerceIn(-1.0, 1.0)).toDegrees()
    }

    /** ISA standard atmosphere pressure -> Cabin Pressure Altitude (metres). */
    fun cabinAltitudeFromPressureM(pressureHpa: Float?): Double? {
        if (pressureHpa == null || pressureHpa !in 300f..1100f) return null
        return 44_330.0 * (1.0 - (pressureHpa / 1013.25).pow(0.190295))
    }

    /** Sample great-circle coordinates & instantaneous heading at fraction [t] in [0, 1]. */
    fun interpolateGreatCircle(origin: LatLon, destination: LatLon, t: Double): Pair<LatLon, Double> {
        val f = t.coerceIn(0.0, 1.0)
        val geo = inverseGeodesic(origin, destination)
        val pos = directGeodesic(origin, geo.bearingDeg, geo.distanceM * f)
        val heading = if (f < 0.995) {
            inverseGeodesic(pos, destination).bearingDeg
        } else {
            val prev = directGeodesic(origin, geo.bearingDeg, geo.distanceM * 0.99)
            inverseGeodesic(prev, destination).bearingDeg
        }
        return pos to heading
    }

    /** Generate route corridor waypoints (every ~120 km) for pre-flight offline downloading. */
    fun routeCorridorWaypoints(origin: LatLon, destination: LatLon, stepKm: Double = 120.0): List<LatLon> {
        val total = inverseGeodesic(origin, destination).distanceM
        val steps = (total / (stepKm * 1000.0)).roundToInt().coerceIn(2, 24)
        return (0..steps).map { i -> interpolateGreatCircle(origin, destination, i.toDouble() / steps).first }
    }

    /** Compute full live or simulated aircraft pose, window look bearing, ETA, and 400 km horizon stats. */
    fun computeFlightPose(
        origin: Airport,
        destination: Airport,
        progressFraction: Double,
        windowSide: WindowSide,
        cruiseAltM: Double = DEFAULT_CRUISE_ALT_M,
        cruiseSpeedKmh: Double = DEFAULT_CRUISE_SPEED_KMH,
        liveGpsLat: Double? = null,
        liveGpsLon: Double? = null,
        liveGpsAltM: Double? = null,
        liveGpsBearingDeg: Double? = null,
        liveGpsSpeedKmh: Double? = null,
    ): FlightPoseEstimate {
        val origLl = LatLon(origin.latitude, origin.longitude)
        val destLl = LatLon(destination.latitude, destination.longitude)
        val totalDistM = inverseGeodesic(origLl, destLl).distanceM.coerceAtLeast(1000.0)

        val (pos, heading) = if (liveGpsLat != null && liveGpsLon != null) {
            val ll = LatLon(liveGpsLat, liveGpsLon)
            val h = liveGpsBearingDeg ?: inverseGeodesic(ll, destLl).bearingDeg
            ll to h
        } else {
            interpolateGreatCircle(origLl, destLl, progressFraction)
        }

        val altM = (liveGpsAltM?.takeIf { it > 400.0 } ?: cruiseAltM).coerceIn(300.0, 15_000.0)
        val speedKmh = (liveGpsSpeedKmh?.takeIf { it > 180.0 } ?: cruiseSpeedKmh).coerceIn(200.0, 1200.0)
        val remM = inverseGeodesic(pos, destLl).distanceM
        val flownM = (totalDistM - remM).coerceAtLeast(0.0)
        val etaMin = ((remM / 1000.0) / speedKmh * 60.0).roundToInt().coerceAtLeast(0)
        val lookBearing = wrap360(heading + if (windowSide == WindowSide.LEFT) -90.0 else 90.0)

        return FlightPoseEstimate(
            latitude = pos.latitude,
            longitude = pos.longitude,
            altitudeM = altM,
            aircraftHeadingDeg = heading,
            windowLookBearingDeg = lookBearing,
            groundSpeedKmh = speedKmh,
            distanceFlownM = flownM,
            distanceRemainingM = remM,
            etaMinutes = etaMin,
            horizonRangeM = horizonDistanceM(altM),
            horizonDipDeg = horizonDipDeg(altM),
        )
    }

    /**
     * Computes Closest Point of Approach along the current aircraft track to [target]
     * using exact spherical cross-track & along-track formulas!
     */
    fun computePassingAlert(
        pose: FlightPoseEstimate,
        target: IndexedPlace,
    ): PassingAlert {
        val geo = inverseGeodesic(LatLon(pose.latitude, pose.longitude), LatLon(target.latitude, target.longitude))
        val relDeg = signedDeltaDegrees(pose.aircraftHeadingDeg, geo.bearingDeg)
        val relRad = relDeg.toRadians()
        val side = if (relDeg < 0.0) WindowSide.LEFT else WindowSide.RIGHT
        val delta13 = geo.distanceM / Canon.MEAN_RADIUS_M
        val sinD13 = sin(delta13)
        val xtRad = kotlin.math.asin((sinD13 * sin(relRad)).coerceIn(-1.0, 1.0))
        val crossTrackM = abs(xtRad) * Canon.MEAN_RADIUS_M
        val alongTrackM = kotlin.math.atan2(sinD13 * cos(relRad), cos(delta13)) * Canon.MEAN_RADIUS_M
        val passed = alongTrackM < -15_000.0
        val etaMin = if (alongTrackM <= 0.0) 0 else ((alongTrackM / 1000.0) / pose.groundSpeedKmh.coerceAtLeast(200.0) * 60.0).roundToInt()
        return PassingAlert(
            place = target,
            windowSide = side,
            closestDistanceM = crossTrackM,
            alongTrackRemainingM = alongTrackM,
            etaMinutes = etaMin,
            passedAlready = passed,
        )
    }

    /**
     * Pre-Flight Window Seat Advisor: analyzes the entire flight path + departure time to
     * recommend LEFT (`A`) vs. RIGHT (`F`) window based on Home pin, scenic mountain ranges/cities,
     * and Sunrise/Sunset/Sun Glare side!
     */
    fun recommendWindowSeat(
        origin: Airport,
        destination: Airport,
        departureMillis: Long,
        landmarks: List<IndexedPlace>,
        homePlace: IndexedPlace?,
        cruiseSpeedKmh: Double = DEFAULT_CRUISE_SPEED_KMH,
    ): SeatRecommendation {
        val origLl = LatLon(origin.latitude, origin.longitude)
        val destLl = LatLon(destination.latitude, destination.longitude)
        val totalDistM = inverseGeodesic(origLl, destLl).distanceM.coerceAtLeast(10_000.0)
        val flightDurationMs = ((totalDistM / 1000.0) / cruiseSpeedKmh * 3_600_000.0).toLong()

        // Track closest point per landmark so each landmark is assigned strictly to ONE window side!
        data class BestSide(val name: String, val side: WindowSide, val distM: Double, val weight: Double)
        val bestByLandmark = LinkedHashMap<String, BestSide>()

        var bestHomeDistM = Double.POSITIVE_INFINITY
        var bestHomeSide: WindowSide? = null

        var daylightCount = 0
        var sunLeftCount = 0
        var sunRightCount = 0
        var goldenLeftCount = 0
        var goldenRightCount = 0

        val samples = (totalDistM / 120_000.0).roundToInt().coerceIn(24, 96)
        for (i in 0..samples) {
            val f = i.toDouble() / samples
            val (pt, hdg) = interpolateGreatCircle(origLl, destLl, f)
            val tMs = departureMillis + (flightDurationMs * f).toLong()

            // Sun side check (strictly side-window cone 20°..160°, ignoring nose/tail fuselage!)
            val sun = Ephemeris.sunPosition(pt.latitude, pt.longitude, tMs)
            if (sun.elevationDeg > -2.0) {
                daylightCount++
                val sunRel = signedDeltaDegrees(hdg, sun.azimuthDeg)
                val absRel = abs(sunRel)
                if (absRel in 20.0..160.0) {
                    val isGolden = sun.elevationDeg in -2.0..10.0
                    if (sunRel < 0.0) {
                        sunLeftCount++
                        if (isGolden) goldenLeftCount++
                    } else {
                        sunRightCount++
                        if (isGolden) goldenRightCount++
                    }
                }
            }

            // Home proximity check
            if (homePlace != null) {
                val g = inverseGeodesic(pt, LatLon(homePlace.latitude, homePlace.longitude))
                if (g.distanceM < bestHomeDistM) {
                    bestHomeDistM = g.distanceM
                    val rel = signedDeltaDegrees(hdg, g.bearingDeg)
                    bestHomeSide = if (rel < 0.0) WindowSide.LEFT else WindowSide.RIGHT
                }
            }

            // Notable scenic landmarks within 240 km of route (skip Home here to avoid double-scoring!)
            for (lm in landmarks) {
                if (lm.isHome) continue
                val g = inverseGeodesic(pt, LatLon(lm.latitude, lm.longitude))
                if (g.distanceM in 15_000.0..240_000.0) {
                    val rel = signedDeltaDegrees(hdg, g.bearingDeg)
                    if (abs(rel) in 20.0..155.0) {
                        val side = if (rel < 0.0) WindowSide.LEFT else WindowSide.RIGHT
                        val w = if (lm.elevationM != null && lm.elevationM > 1500.0) 6.0 else 2.5
                        val key = lm.name.lowercase()
                        val prev = bestByLandmark[key]
                        if (prev == null || g.distanceM < prev.distM) {
                            bestByLandmark[key] = BestSide(lm.name, side, g.distanceM, w)
                        }
                    }
                }
            }
        }

        val leftNames = ArrayList<String>()
        val rightNames = ArrayList<String>()
        var leftScore = 0.0
        var rightScore = 0.0
        for (entry in bestByLandmark.values.sortedByDescending { it.weight }) {
            if (entry.side == WindowSide.LEFT) {
                leftNames += entry.name
                leftScore += entry.weight
            } else {
                rightNames += entry.name
                rightScore += entry.weight
            }
        }

        val homeVisible = bestHomeDistM <= 300_000.0
        if (homeVisible && bestHomeSide == WindowSide.LEFT) {
            leftScore += 25.0
            if (homePlace != null) leftNames.add(0, homePlace.name)
        } else if (homeVisible && bestHomeSide == WindowSide.RIGHT) {
            rightScore += 25.0
            if (homePlace != null) rightNames.add(0, homePlace.name)
        }

        val isNightFlight = daylightCount == 0
        val hasGoldenLeft = goldenLeftCount > 0
        val hasGoldenRight = goldenRightCount > 0
        val hasGolden = hasGoldenLeft || hasGoldenRight
        val goldenSide = when {
            goldenLeftCount > goldenRightCount -> WindowSide.LEFT
            goldenRightCount > goldenLeftCount -> WindowSide.RIGHT
            else -> null
        }
        val sunSide = when {
            sunLeftCount > sunRightCount + 2 -> WindowSide.LEFT
            sunRightCount > sunLeftCount + 2 -> WindowSide.RIGHT
            else -> null
        }

        // Reward golden-hour window side; for harsh daytime glare, gently favor the shaded side!
        if (goldenSide != null) {
            if (goldenSide == WindowSide.LEFT) leftScore += 8.0 else rightScore += 8.0
        } else if (sunSide != null) {
            if (sunSide == WindowSide.LEFT) rightScore += 4.0 else leftScore += 4.0
        }

        val recommended = if (rightScore > leftScore) WindowSide.RIGHT else WindowSide.LEFT
        val sunPhrase = when {
            isNightFlight -> "Night flight (great for glowing city lights on both sides!)"
            goldenSide != null -> "Sunrise/Sunset glows on the ${goldenSide.label}!"
            sunSide != null -> "Direct daytime sun on ${sunSide.label} (${if (sunSide == WindowSide.LEFT) "Right" else "Left"} has less glare)"
            else -> "Daytime flight with balanced sun along the nose/tail"
        }
        val homePhrase = if (homeVisible && bestHomeSide != null && homePlace != null) {
            " · Passes ${(bestHomeDistM / 1000.0).roundToInt()} km from ${homePlace.name} on ${bestHomeSide.label}!"
        } else ""

        return SeatRecommendation(
            recommendedSide = recommended,
            leftLandmarks = leftNames.distinct().take(6),
            rightLandmarks = rightNames.distinct().take(6),
            homeWindowSide = if (homeVisible) bestHomeSide else null,
            homeClosestKm = if (homeVisible) bestHomeDistM / 1000.0 else null,
            sunSide = goldenSide ?: sunSide,
            hasSunriseOrSunset = hasGolden,
            headline = "Pick ${recommended.label} (${recommended.seatHint})",
            details = "$sunPhrase$homePhrase",
        )
    }

    /**
     * Collects and projects all landmarks visible out the airplane window up to 420 km away!
     */
    fun computeWindowLandmarks(
        pose: FlightPoseEstimate,
        allCandidates: List<IndexedPlace>,
    ): List<FlightLandmark> {
        val maxRange = minOf(MAX_AERIAL_RANGE_M, pose.horizonRangeM * 1.15)
        val obsLl = LatLon(pose.latitude, pose.longitude)
        val out = ArrayList<FlightLandmark>()
        val seen = HashSet<String>()

        for (p in allCandidates) {
            val geo = inverseGeodesic(obsLl, LatLon(p.latitude, p.longitude))
            if (geo.distanceM < 2_000.0 || geo.distanceM > maxRange) continue
            // Deduplicate AFTER range check so out-of-range places never shadow in-range landmarks!
            val dedupeKey = "${p.name.trim().lowercase()}_${(p.latitude * 10).toInt()}_${(p.longitude * 10).toInt()}"
            if (!seen.add(dedupeKey)) continue
            val elev = p.elevationM?.takeIf { it.isFinite() } ?: 100.0
            val appElev = apparentElevationDeg(pose.altitudeM, elev, geo.distanceM)
            val relTrack = signedDeltaDegrees(pose.aircraftHeadingDeg, geo.bearingDeg)
            val side = if (relTrack < 0.0) WindowSide.LEFT else WindowSide.RIGHT

            val priority = when {
                p.isHome -> 1000.0
                p.source == "pin" -> 700.0
                p.source == "flight" -> 500.0 + (elev * 0.05)
                p.source == "airport" -> 420.0
                else -> 240.0 + (elev * 0.04)
            } - (geo.distanceM / 1000.0) * 0.7

            out += FlightLandmark(p, geo.distanceM, geo.bearingDeg, appElev, side, priority)
        }
        return out.sortedByDescending { it.priority }.take(50)
    }
}
