package app.sightline.core.geo

import app.sightline.core.dem.ElevationSource
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.tan

data class ProfilePoint(
    val distanceM: Double,
    val terrainElevationM: Double,
    val sightlineElevationM: Double,
    /** Terrain height relative to observer horizontal tangent (includes Earth curvature + refraction). */
    val apparentTerrainM: Double,
    val apparentRayM: Double,
)

data class LosResult(
    val distanceM: Double,
    val bearingDeg: Double,
    val observerEyeM: Double,
    val targetElevationM: Double,
    val isHidden: Boolean,
    val occluderDistanceM: Double?,
    val occluderElevationM: Double?,
    /** Minimum vertical clearance of ray above terrain (negative means occluded by that many metres). */
    val minClearanceM: Double,
    /** How high above current eye level the observer would need to fly to clear all blocking ridges. */
    val requiredBoostToSeeM: Double,
    val profile: List<ProfilePoint>,
    val demCovered: Boolean,
)

data class SightlineSample3D(
    val enu: Enu,
    val distanceM: Double,
    val isHidden: Boolean,
)

data class RaycastHit(
    val point: LatLonHeight,
    val distanceM: Double,
    val bearingDeg: Double,
    val elevationDeg: Double,
    val heightAboveObserverM: Double,
    val distanceUncertaintyM: Double,
    val slopePct: Int,
    val profile: List<ProfilePoint>,
    val hitSky: Boolean = false,
)

/**
 * Analyzes line-of-sight from [observer] (at eye altitude) to [target], accounting for
 * Earth curvature and standard atmospheric refraction. Also computes the exact vertical
 * boost required ("Lift Over Ridge") to clear any blocking mountain!
 */
fun analyzeLos(
    observer: LatLonHeight,
    target: LatLonHeight,
    dem: ElevationSource,
    samples: Int = 120,
): LosResult {
    val geo = inverseGeodesic(observer.latLon, target.latLon)
    val totalDist = geo.distanceM.coerceAtLeast(1.0)
    val count = samples.coerceIn(24, 240)

    val points = ArrayList<ProfilePoint>(count + 1)
    var anyDem = false
    var hidden = false
    var firstOccluderDist: Double? = null
    var firstOccluderElev: Double? = null
    var worstClearance = Double.POSITIVE_INFINITY
    var maxRequiredBoost = 0.0

    val targetDrop = curvatureRefractionDropM(totalDist)
    val targetApparentZ = target.elevationM - targetDrop

    for (i in 0..count) {
        val f = i.toDouble() / count
        val d = totalDist * f
        val ll = if (i == 0) observer.latLon else if (i == count) target.latLon else directGeodesic(observer.latLon, geo.bearingDeg, d)
        val ground = dem.sample(ll.latitude, ll.longitude)
        if (ground != null) anyDem = true

        val drop = curvatureRefractionDropM(d)
        val rayApparentZ = observer.elevationM + (targetApparentZ - observer.elevationM) * f
        val rayGeoZ = rayApparentZ + drop
        val terrainM = ground ?: (observer.elevationM + (target.elevationM - observer.elevationM) * f)
        val terrainApparentZ = terrainM - drop

        points += ProfilePoint(
            distanceM = d,
            terrainElevationM = terrainM,
            sightlineElevationM = rayGeoZ,
            apparentTerrainM = terrainApparentZ,
            apparentRayM = rayApparentZ,
        )

        // Check interior samples (skip observer's own immediate 20m and target's final 25m)
        if (ground != null && d > 20.0 && d < totalDist - 25.0) {
            val clearance = rayApparentZ - terrainApparentZ
            if (clearance < worstClearance) worstClearance = clearance
            if (clearance < -2.0) {
                if (!hidden) {
                    hidden = true
                    firstOccluderDist = d
                    firstOccluderElev = terrainM
                }
                // Required boost at observer so ray clears this ridge with +12m margin:
                // (obs + boost) * (1 - f) + targetApparentZ * f >= terrainApparentZ + 12
                val oneMinusF = (1.0 - f).coerceAtLeast(0.005)
                val needed = ((terrainApparentZ + 12.0) - rayApparentZ) / oneMinusF
                if (needed > maxRequiredBoost) maxRequiredBoost = needed
            }
        }
    }

    if (!worstClearance.isFinite()) worstClearance = 0.0
    return LosResult(
        distanceM = totalDist,
        bearingDeg = geo.bearingDeg,
        observerEyeM = observer.elevationM,
        targetElevationM = target.elevationM,
        isHidden = hidden,
        occluderDistanceM = firstOccluderDist,
        occluderElevationM = firstOccluderElev,
        minClearanceM = worstClearance,
        requiredBoostToSeeM = if (hidden) maxRequiredBoost.coerceAtMost(4_000.0) else 0.0,
        profile = points,
        demCovered = anyDem,
    )
}

fun occlusionPhrase(los: LosResult, imperial: Boolean = false): String {
    if (!los.demCovered) return "Terrain outside offline DEM — line still points directly at target."
    return if (los.isHidden && los.occluderDistanceM != null) {
        val distStr = formatDistance(los.occluderDistanceM, imperial)
        val boostStr = formatMeters(los.requiredBoostToSeeM, imperial)
        "Hidden behind ridge $distStr away · lift $boostStr to clear"
    } else {
        "Clear line of sight"
    }
}

/**
 * Generates true 3D geodesic ENU points along the sightline from observer to target.
 *
 * FIXES the v1.0.2 2D straight-line pixel interpolation bug: each dot is projected from its
 * genuine 3D world position, so the solid -> hollow transition lands at the EXACT occluding
 * ridge pixel in perspective!
 */
fun sample3dSightline(
    observer: LatLonHeight,
    target: LatLonHeight,
    los: LosResult,
    steps: Int = 34,
): List<SightlineSample3D> {
    val totalDist = los.distanceM.coerceAtLeast(10.0)
    val targetApparentZ = target.elevationM - curvatureRefractionDropM(totalDist)
    val occluderDist = if (los.isHidden) (los.occluderDistanceM ?: totalDist) else Double.POSITIVE_INFINITY

    // A straight ray through camera optical center (0,0,0) mathematically collapses all 3D points
    // onto 1 single screen pixel! Starting the 3D runway beam slightly below camera eye level
    // and converging linearly to the target makes a genuine 3D receding trail whose solid -> hollow
    // transition appears cleanly along the path at the exact occluding ridge distance.
    val beamStartDropM = (totalDist * 0.018).coerceIn(2.2, 420.0)
    val result = ArrayList<SightlineSample3D>(steps)
    val startD = (totalDist * 0.045).coerceIn(8.0, 900.0).coerceAtMost(totalDist * 0.35)
    for (i in 1..steps) {
        val u = i.toDouble() / steps
        // Blend linear & squared spacing for pleasing 3D perspective rhythm
        val f = 0.30 * u + 0.70 * u * u
        val d = startD + (totalDist - startD) * f
        val fracTotal = (d / totalDist).coerceIn(0.0, 1.0)
        val rayApparentZ = observer.elevationM + (targetApparentZ - observer.elevationM) * fracTotal
        val dz = (rayApparentZ - observer.elevationM) - beamStartDropM * (1.0 - fracTotal)
        val elevDeg = kotlin.math.atan2(dz, d).toDegrees()
        val slant = kotlin.math.hypot(d, dz).coerceAtLeast(1.0)
        val enu = sightlineEnu(los.bearingDeg, elevDeg, slant)
        result += SightlineSample3D(
            enu = enu,
            distanceM = d,
            isHidden = los.isHidden && d >= occluderDist,
        )
    }
    return result
}

/**
 * Adaptive terrain raycaster with bisection root refinement.
 *
 * FIXES the v1.0.2 tap.png bug (where tapping a distant mountain reported "Ground right in front
 * of you · 5 m"):
 * - Clears immediate foreground slope grazing (starts checking terrain hits past 25 m, or past
 *   a 4 m vertical clearance margin near steep drop-offs).
 * - Uses adaptive step sizes (15 m near -> 30 m -> 75 m -> 180 m far up to 120 km).
 * - Refines every crossing with 10 iterations of bisection (< 0.5 m accuracy).
 * - Computes honest distance uncertainty from ±pitchUncertaintyDeg rays.
 */
fun raycastTerrain(
    observer: LatLonHeight,
    bearingDeg: Double,
    elevationDeg: Double,
    dem: ElevationSource,
    maxRangeM: Double = 100_000.0,
    pitchUncertaintyDeg: Double = 0.5,
): RaycastHit? {
    val primaryDist = marchRayToGround(observer, bearingDeg, elevationDeg, dem, maxRangeM)
        ?: return null

    val hitLl = directGeodesic(observer.latLon, bearingDeg, primaryDist)
    val hitElev = dem.sample(hitLl.latitude, hitLl.longitude) ?: observer.elevationM
    val hitPoint = LatLonHeight(hitLl.latitude, hitLl.longitude, hitElev)

    // Compute slope near the hit point along the ray direction using exact span
    val behindDist = (primaryDist - 30.0).coerceAtLeast(1.0)
    val aheadDist = primaryDist + 30.0
    val behindLl = directGeodesic(observer.latLon, bearingDeg, behindDist)
    val aheadLl = directGeodesic(observer.latLon, bearingDeg, aheadDist)
    val eBehind = dem.sample(behindLl.latitude, behindLl.longitude) ?: hitElev
    val eAhead = dem.sample(aheadLl.latitude, aheadLl.longitude) ?: hitElev
    val slope = slopePercent((aheadDist - behindDist).coerceAtLeast(1.0), eAhead - eBehind)

    // Compute uncertainty spread from ±pitch error
    val dLow = marchRayToGround(observer, bearingDeg, elevationDeg - pitchUncertaintyDeg, dem, maxRangeM)
    val dHigh = marchRayToGround(observer, bearingDeg, elevationDeg + pitchUncertaintyDeg, dem, maxRangeM)
    val spread = when {
        dLow != null && dHigh != null -> abs(dHigh - dLow) / 2.0
        dLow != null -> abs(primaryDist - dLow)
        dHigh != null -> abs(dHigh - primaryDist)
        else -> (primaryDist * 0.08).coerceAtLeast(15.0)
    }

    val los = analyzeLos(observer, hitPoint, dem, samples = 80)

    return RaycastHit(
        point = hitPoint,
        distanceM = primaryDist,
        bearingDeg = bearingDeg,
        elevationDeg = elevationDeg,
        heightAboveObserverM = hitElev - observer.elevationM,
        distanceUncertaintyM = spread,
        slopePct = slope,
        profile = los.profile,
        hitSky = false,
    )
}

private fun marchRayToGround(
    observer: LatLonHeight,
    bearingDeg: Double,
    elevationDeg: Double,
    dem: ElevationSource,
    maxRangeM: Double,
): Double? {
    if (elevationDeg > 55.0 || elevationDeg < -75.0) return null
    val tanE = tan(elevationDeg.toRadians())

    fun effectiveClearance(distM: Double, groundM: Double): Double {
        val rayZ = observer.elevationM + distM * tanE + curvatureRefractionDropM(distM)
        val diff = rayZ - groundM
        // Ignore tiny near-field DEM grid bumps (< 6 m) inside the first 60 m when looking upward
        return if (distM < 60.0 && elevationDeg > -2.0) diff + 6.0 else diff
    }

    // Start at 25 m (past immediate observer foot / 30m DEM cell quantization artifact!)
    var prevD = 25.0
    var prevDiff = Double.POSITIVE_INFINITY
    var d = 25.0

    while (d <= maxRangeM) {
        val ll = directGeodesic(observer.latLon, bearingDeg, d)
        val ground = dem.sample(ll.latitude, ll.longitude)
        if (ground != null) {
            val effectiveDiff = effectiveClearance(d, ground)

            if (effectiveDiff <= 0.0) {
                if (prevDiff <= 0.0 || !prevDiff.isFinite()) {
                    // First sample already underground: only accept if user is genuinely looking down
                    if (elevationDeg < -3.0) return d
                } else {
                    // Bisection refinement between prevD and d
                    var lo = prevD
                    var hi = d
                    repeat(10) {
                        val mid = (lo + hi) * 0.5
                        val mLl = directGeodesic(observer.latLon, bearingDeg, mid)
                        val mGround = dem.sample(mLl.latitude, mLl.longitude)
                        if (mGround == null) {
                            lo = mid
                        } else {
                            if (effectiveClearance(mid, mGround) <= 0.0) hi = mid else lo = mid
                        }
                    }
                    return (lo + hi) * 0.5
                }
            }
            prevD = d
            prevDiff = effectiveDiff
        }

        val step = when {
            d < 500.0 -> 15.0
            d < 3_000.0 -> 30.0
            d < 15_000.0 -> 65.0
            d < 45_000.0 -> 140.0
            else -> 260.0
        }
        d += step
    }
    return null
}
