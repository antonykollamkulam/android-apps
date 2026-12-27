package app.sightline.core.geo

import java.util.Locale
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class LatLon(val latitude: Double, val longitude: Double)

data class LatLonHeight(
    val latitude: Double,
    val longitude: Double,
    val elevationM: Double,
) {
    val latLon: LatLon get() = LatLon(latitude, longitude)
}

data class Enu(val east: Double, val north: Double, val up: Double)

data class Geodesic(val distanceM: Double, val bearingDeg: Double)

data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Double) = Vec3(x * s, y * s, z * s)
    fun dot(other: Vec3): Double = x * other.x + y * other.y + z * other.z
    fun cross(other: Vec3): Vec3 = Vec3(
        y * other.z - z * other.y,
        z * other.x - x * other.z,
        x * other.y - y * other.x,
    )
    fun norm(): Double = hypot(hypot(x, y), z)
    fun normalized(): Vec3 {
        val n = norm()
        if (!n.isFinite() || n < 1e-12) return Vec3(0.0, 1.0, 0.0)
        return Vec3(x / n, y / n, z / n)
    }
}

/**
 * Unit quaternion (w, x, y, z) representing a 3D rotation without gimbal lock.
 * Used for smooth 60-120 Hz sensor fusion SLERP and 3D Gyro Hold anchoring.
 */
data class Quat(val w: Double, val x: Double, val y: Double, val z: Double) {
    fun normalized(): Quat {
        val n = sqrt(w * w + x * x + y * y + z * z)
        if (!n.isFinite() || n < 1e-12) return IDENTITY
        return Quat(w / n, x / n, y / n, z / n)
    }

    fun conjugate(): Quat = Quat(w, -x, -y, -z)

    operator fun times(o: Quat): Quat = Quat(
        w = w * o.w - x * o.x - y * o.y - z * o.z,
        x = w * o.x + x * o.w + y * o.z - z * o.y,
        y = w * o.y - x * o.z + y * o.w + z * o.x,
        z = w * o.z + x * o.y - y * o.x + z * o.w,
    )

    /** Angular separation in degrees between two unit quaternions. */
    fun angularDistanceDeg(other: Quat): Double {
        val dot = abs(w * other.w + x * other.x + y * other.y + z * other.z).coerceIn(0.0, 1.0)
        return (2.0 * kotlin.math.acos(dot)).toDegrees()
    }

    /** Spherical linear interpolation from this to [target] by [t] in [0, 1]. */
    fun slerp(target: Quat, t: Double): Quat {
        val clamped = t.coerceIn(0.0, 1.0)
        var dot = w * target.w + x * target.x + y * target.y + z * target.z
        var tw = target.w
        var tx = target.x
        var ty = target.y
        var tz = target.z
        if (dot < 0.0) {
            dot = -dot
            tw = -tw; tx = -tx; ty = -ty; tz = -tz
        }
        if (dot > 0.9995) {
            return Quat(
                w + (tw - w) * clamped,
                x + (tx - x) * clamped,
                y + (ty - y) * clamped,
                z + (tz - z) * clamped,
            ).normalized()
        }
        val theta0 = kotlin.math.acos(dot.coerceIn(-1.0, 1.0))
        val sinTheta0 = sin(theta0)
        val s0 = sin((1.0 - clamped) * theta0) / sinTheta0
        val s1 = sin(clamped * theta0) / sinTheta0
        return Quat(
            s0 * w + s1 * tw,
            s0 * x + s1 * tx,
            s0 * y + s1 * ty,
            s0 * z + s1 * tz,
        ).normalized()
    }

    /** Convert to 3x3 row-major rotation matrix matching Android SensorManager convention. */
    fun toRotationMatrix(): FloatArray {
        val n = normalized()
        val xx = n.x * n.x; val yy = n.y * n.y; val zz = n.z * n.z
        val xy = n.x * n.y; val xz = n.x * n.z; val yz = n.y * n.z
        val wx = n.w * n.x; val wy = n.w * n.y; val wz = n.w * n.z
        return floatArrayOf(
            (1.0 - 2.0 * (yy + zz)).toFloat(), (2.0 * (xy - wz)).toFloat(), (2.0 * (xz + wy)).toFloat(),
            (2.0 * (xy + wz)).toFloat(), (1.0 - 2.0 * (xx + zz)).toFloat(), (2.0 * (yz - wx)).toFloat(),
            (2.0 * (xz - wy)).toFloat(), (2.0 * (yz + wx)).toFloat(), (1.0 - 2.0 * (xx + yy)).toFloat(),
        )
    }

    companion object {
        val IDENTITY = Quat(1.0, 0.0, 0.0, 0.0)

        /** Build quaternion from 3x3 row-major rotation matrix. */
        fun fromRotationMatrix(m: FloatArray): Quat {
            require(m.size >= 9)
            val m00 = m[0].toDouble(); val m01 = m[1].toDouble(); val m02 = m[2].toDouble()
            val m10 = m[3].toDouble(); val m11 = m[4].toDouble(); val m12 = m[5].toDouble()
            val m20 = m[6].toDouble(); val m21 = m[7].toDouble(); val m22 = m[8].toDouble()
            val trace = m00 + m11 + m22
            val q = when {
                trace > 0.0 -> {
                    val s = sqrt(trace + 1.0) * 2.0
                    Quat(0.25 * s, (m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s)
                }
                m00 > m11 && m00 > m22 -> {
                    val s = sqrt(1.0 + m00 - m11 - m22) * 2.0
                    Quat((m21 - m12) / s, 0.25 * s, (m01 + m10) / s, (m02 + m20) / s)
                }
                m11 > m22 -> {
                    val s = sqrt(1.0 + m11 - m00 - m22) * 2.0
                    Quat((m02 - m20) / s, (m01 + m10) / s, 0.25 * s, (m12 + m21) / s)
                }
                else -> {
                    val s = sqrt(1.0 + m22 - m00 - m11) * 2.0
                    Quat((m10 - m01) / s, (m02 + m20) / s, (m12 + m21) / s, 0.25 * s)
                }
            }
            return q.normalized()
        }

        /** Rotation quaternion around unit [axis] by [angleDeg] degrees (right-hand rule). */
        fun fromAxisAngle(axis: Vec3, angleDeg: Double): Quat {
            val u = axis.normalized()
            val half = (angleDeg / 2.0).toRadians()
            val s = sin(half)
            return Quat(cos(half), u.x * s, u.y * s, u.z * s).normalized()
        }
    }
}

fun Double.toRadians(): Double = Math.toRadians(this)
fun Double.toDegrees(): Double = Math.toDegrees(this)

fun wrap360(deg: Double): Double {
    if (!deg.isFinite()) return 0.0
    val m = deg % 360.0
    return if (m < 0.0) m + 360.0 else m
}

/** Signed shortest angle from [fromDeg] to [toDeg] in [-180, 180]. Positive = clockwise/right. */
fun signedDeltaDegrees(fromDeg: Double, toDeg: Double): Double {
    if (!fromDeg.isFinite() || !toDeg.isFinite()) return 0.0
    var d = (toDeg - fromDeg) % 360.0
    if (d > 180.0) d -= 360.0
    if (d < -180.0) d += 360.0
    return d
}

/** Great-circle distance (metres) and initial forward bearing (degrees clockwise from true north). */
fun inverseGeodesic(from: LatLon, to: LatLon): Geodesic {
    val lat1 = from.latitude.toRadians()
    val lat2 = to.latitude.toRadians()
    val dLat = lat2 - lat1
    val dLon = (to.longitude - from.longitude).toRadians()
    val sinDLat = sin(dLat / 2.0)
    val sinDLon = sin(dLon / 2.0)
    val a = (sinDLat * sinDLat + cos(lat1) * cos(lat2) * sinDLon * sinDLon).coerceIn(0.0, 1.0)
    val c = 2.0 * asin(sqrt(a))
    val distanceM = Canon.MEAN_RADIUS_M * c
    val y = sin(dLon) * cos(lat2)
    val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
    val bearing = if (distanceM < 1e-4) 0.0 else wrap360(atan2(y, x).toDegrees())
    return Geodesic(distanceM, bearing)
}

/** Destination point given [start], [bearingDeg] (true north CW), and [distanceM] (metres). */
fun directGeodesic(start: LatLon, bearingDeg: Double, distanceM: Double): LatLon {
    val lat1 = start.latitude.toRadians()
    val lon1 = start.longitude.toRadians()
    val brng = bearingDeg.toRadians()
    val dr = distanceM / Canon.MEAN_RADIUS_M
    val sinLat1 = sin(lat1)
    val cosLat1 = cos(lat1)
    val sinDr = sin(dr)
    val cosDr = cos(dr)
    val lat2 = asin((sinLat1 * cosDr + cosLat1 * sinDr * cos(brng)).coerceIn(-1.0, 1.0))
    val lon2 = lon1 + atan2(sin(brng) * sinDr * cosLat1, cosDr - sinLat1 * sin(lat2))
    val wrappedLon = ((lon2.toDegrees() + 540.0) % 360.0) - 180.0
    return LatLon(lat2.toDegrees(), wrappedLon)
}

/**
 * Earth curvature + atmospheric refraction drop (metres) over horizontal distance [distanceM].
 * Positive value means the distant point appears lower than on a flat Earth.
 */
fun curvatureRefractionDropM(distanceM: Double, refractionK: Double = Canon.REFRACTION_K): Double {
    val rEff = Canon.MEAN_RADIUS_M / (1.0 - refractionK)
    return (distanceM * distanceM) / (2.0 * rEff)
}

/**
 * Apparent elevation angle (degrees above horizontal) from observer at [observerAltM]
 * to a target at horizontal [distanceM] and elevation [targetAltM], including Earth curvature
 * and standard atmospheric refraction.
 */
fun apparentElevationDeg(
    observerAltM: Double,
    targetAltM: Double,
    distanceM: Double,
    refractionK: Double = Canon.REFRACTION_K,
): Double {
    if (distanceM <= 0.5) return 0.0
    val drop = curvatureRefractionDropM(distanceM, refractionK)
    val dz = (targetAltM - observerAltM) - drop
    return atan2(dz, distanceM).toDegrees()
}

/** Local ENU vector from [observer] to [target] including curvature and refraction. */
fun targetToEnu(observer: LatLonHeight, target: LatLonHeight): Enu {
    val geo = inverseGeodesic(observer.latLon, target.latLon)
    val elev = apparentElevationDeg(observer.elevationM, target.elevationM, geo.distanceM)
    val slant = hypot(geo.distanceM, target.elevationM - observer.elevationM).coerceAtLeast(1.0)
    return sightlineEnu(geo.bearingDeg, elev, slant)
}

fun cardinal(bearingDeg: Double): String {
    val dirs = arrayOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
    val idx = ((wrap360(bearingDeg) + 11.25) / 22.5).toInt() % 16
    return dirs[idx]
}

fun formatBearing(bearingDeg: Double): String {
    val deg = wrap360(bearingDeg).roundToInt() % 360
    return "${deg}° ${cardinal(bearingDeg)}"
}

fun formatDistance(meters: Double, imperial: Boolean = false): String {
    if (!meters.isFinite() || meters < 0) return "—"
    return if (imperial) {
        val feet = meters * 3.28084
        if (feet < 1000.0) "${feet.roundToInt()} ft"
        else {
            val miles = meters / 1609.344
            if (miles < 10.0) String.format(Locale.US, "%.1f mi", miles)
            else String.format(Locale.US, "%.0f mi", miles)
        }
    } else {
        when {
            meters < 1000.0 -> "${meters.roundToInt()} m"
            meters < 10_000.0 -> String.format(Locale.US, "%.2f km", meters / 1000.0)
            meters < 100_000.0 -> String.format(Locale.US, "%.1f km", meters / 1000.0)
            else -> String.format(Locale.US, "%.0f km", meters / 1000.0)
        }
    }
}

fun formatMeters(meters: Double, imperial: Boolean = false, signed: Boolean = false): String {
    if (!meters.isFinite()) return "—"
    val v = if (imperial) (meters * 3.28084).roundToInt() else meters.roundToInt()
    val unit = if (imperial) "ft" else "m"
    val prefix = if (signed && v > 0) "+" else ""
    return "$prefix$v $unit"
}

fun slopePercent(horizontalM: Double, deltaAltM: Double): Int {
    if (!horizontalM.isFinite() || horizontalM < 1.0) return 0
    return ((deltaAltM / horizontalM) * 100.0).roundToInt()
}

fun formatLatLon(latitude: Double, longitude: Double, decimals: Int = 4): String {
    if (!latitude.isFinite() || !longitude.isFinite()) return "—"
    val latHem = if (latitude >= 0.0) "N" else "S"
    val lonHem = if (longitude >= 0.0) "E" else "W"
    val fmt = "%.${decimals.coerceIn(1, 6)}f°%s, %.${decimals.coerceIn(1, 6)}f°%s"
    return String.format(Locale.US, fmt, abs(latitude), latHem, abs(longitude), lonHem)
}
