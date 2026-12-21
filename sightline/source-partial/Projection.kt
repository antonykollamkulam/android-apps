package app.sightline.core.geo

import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

data class CameraPose(
    val headingDeg: Double,
    val pitchDeg: Double,
    val rollDeg: Double = 0.0,
    val horizontalFovDeg: Double = 35.0,
)

/**
 * [shortSideFovDeg] is the camera's field of view across the shorter screen edge
 * (portrait width). In landscape that same angle is the vertical field, and the
 * horizontal field is the long edge. Passing the portrait angle across a landscape
 * width crushes the vertical field and pushes an in-view target off the top.
 */
fun screenHorizontalFovDeg(shortSideFovDeg: Double, widthPx: Float, heightPx: Float): Double {
    if (widthPx <= 1f || heightPx <= 1f || widthPx <= heightPx) return shortSideFovDeg
    val longOverShort = (widthPx / heightPx).toDouble()
    val half = atan(tan((shortSideFovDeg / 2.0).toRadians()) * longOverShort)
    return (2.0 * half).toDegrees().coerceIn(1.0, 150.0)
}

/** Pinhole field of view after a camera zoom. 2× halves the half-angle tangent, not the angle itself. */
fun zoomedHorizontalFovDeg(baseHorizontalFovDeg: Double, zoomRatio: Double): Double {
    val zoom = zoomRatio.coerceAtLeast(0.2)
    val half = atan(tan((baseHorizontalFovDeg / 2.0).toRadians()) / zoom)
    return (2.0 * half).toDegrees().coerceIn(1.0, 140.0)
}

/**
 * Extra roll that turns portrait screen axes into the current display orientation.
 * 0 is portrait, 90 is landscape with the device's top to the left, 270 is the reverse landscape.
 */
fun displayRollOffsetDeg(surfaceRotationDeg: Int): Double = when (((surfaceRotationDeg % 360) + 360) % 360) {
    90 -> -90.0
    180 -> 180.0
    270 -> 90.0
    else -> 0.0
}

data class Vec3(val x: Double, val y: Double, val z: Double) {
    fun dot(other: Vec3) = x * other.x + y * other.y + z * other.z
    fun normalized(): Vec3 {
        val n = hypot(hypot(x, y), z).coerceAtLeast(1e-9)
        return Vec3(x / n, y / n, z / n)
    }
}

/**
 * Heading, pitch and roll of the camera from a device-to-world rotation matrix
 * (Android's 3×3, row-major) and the display rotation. The camera looks along device −Z.
 * Screen-up follows the rotation, so landscape does not swap bearing and elevation.
 */
fun poseFromRotationMatrix(
    matrix: FloatArray,
    surfaceRotationDeg: Int,
    horizontalFovDeg: Double = 35.0,
): CameraPose {
    require(matrix.size >= 9)
    val (rightD, upD) = screenDeviceAxes(surfaceRotationDeg)
    val forward = transformDevice(matrix, floatArrayOf(0f, 0f, -1f))
    val screenUp = transformDevice(matrix, upD)
    return poseFromBasis(forward, screenUp, horizontalFovDeg).also {
        // rightD is part of the contract used by tests via screenDeviceAxes; touch it so the axis pair stays the source of truth.
        if (rightD.isEmpty()) error("axes")
    }
}

fun screenDeviceAxes(surfaceRotationDeg: Int): Pair<FloatArray, FloatArray> = when (((surfaceRotationDeg % 360) + 360) % 360) {
    90 -> floatArrayOf(0f, -1f, 0f) to floatArrayOf(1f, 0f, 0f)
    180 -> floatArrayOf(-1f, 0f, 0f) to floatArrayOf(0f, -1f, 0f)
    270 -> floatArrayOf(0f, 1f, 0f) to floatArrayOf(-1f, 0f, 0f)
    else -> floatArrayOf(1f, 0f, 0f) to floatArrayOf(0f, 1f, 0f)
}

private fun transformDevice(matrix: FloatArray, device: FloatArray): Vec3 = Vec3(
    x = (matrix[0] * device[0] + matrix[1] * device[1] + matrix[2] * device[2]).toDouble(),
    y = (matrix[3] * device[0] + matrix[4] * device[1] + matrix[5] * device[2]).toDouble(),
    z = (matrix[6] * device[0] + matrix[7] * device[1] + matrix[8] * device[2]).toDouble(),
)

/** [forward] and [screenUp] are in east, north, up. */
fun poseFromBasis(forward: Vec3, screenUp: Vec3, horizontalFovDeg: Double = 35.0): CameraPose {
    val f = forward.normalized()
    val heading = wrap360(atan2(f.x, f.y).toDegrees())
    val pitch = atan2(f.z, hypot(f.x, f.y)).toDegrees()
    val h = heading.toRadians()
    val p = pitch.toRadians()
    val right0 = Vec3(cos(h), -sin(h), 0.0)
    val up0 = Vec3(
        right0.y * f.z - right0.z * f.y,
        right0.z * f.x - right0.x * f.z,
        right0.x * f.y - right0.y * f.x,
    )
    val up = screenUp.normalized()
    val roll = atan2(-up.dot(right0), up.dot(up0)).toDegrees()
    return CameraPose(heading, pitch, roll, horizontalFovDeg)
}

data class ScreenHit(
    val x: Float,
    val y: Float,
    /** Metres in front of the camera. Negative means behind. */
    val depthM: Double,
    val onScreen: Boolean,
)

/**
 * Project a local ENU vector into a portrait viewfinder.
 * Camera looks along [CameraPose.headingDeg] (clockwise from true north) at [CameraPose.pitchDeg]
 * (positive up). Horizontal field of view is the full angle across the screen width.
 */
fun projectEnu(enu: Enu, pose: CameraPose, widthPx: Float, heightPx: Float): ScreenHit {
    val heading = pose.headingDeg.toRadians()
    val pitch = pose.pitchDeg.toRadians()
    val roll = pose.rollDeg.toRadians()
    val forwardEast = sin(heading) * cos(pitch)
    val forwardNorth = cos(heading) * cos(pitch)
    val forwardUp = sin(pitch)
    val rightEast0 = cos(heading)
    val rightNorth0 = -sin(heading)
    val rightUp0 = 0.0
    // up = right × forward, so the basis is right-handed with +up.
    val upEast0 = rightNorth0 * forwardUp - rightUp0 * forwardNorth
    val upNorth0 = rightUp0 * forwardEast - rightEast0 * forwardUp
    val upUp0 = rightEast0 * forwardNorth - rightNorth0 * forwardEast
    val cr = cos(roll)
    val sr = sin(roll)
    val rightEast = rightEast0 * cr + upEast0 * sr
    val rightNorth = rightNorth0 * cr + upNorth0 * sr
    val rightUp = rightUp0 * cr + upUp0 * sr
    val upEast = -rightEast0 * sr + upEast0 * cr
    val upNorth = -rightNorth0 * sr + upNorth0 * cr
    val upUp = -rightUp0 * sr + upUp0 * cr

    val depth = enu.east * forwardEast + enu.north * forwardNorth + enu.up * forwardUp
    val camX = enu.east * rightEast + enu.north * rightNorth + enu.up * rightUp
    val camY = enu.east * upEast + enu.north * upNorth + enu.up * upUp
    if (depth <= 0.4) {
        return ScreenHit(widthPx / 2f, heightPx / 2f, depth, onScreen = false)
    }
    val hFov = pose.horizontalFovDeg.toRadians()
    val fx = (widthPx / 2.0) / tan(hFov / 2.0)
    val vFov = 2.0 * atan(tan(hFov / 2.0) * (heightPx / widthPx))
    val fy = (heightPx / 2.0) / tan(vFov / 2.0)
    val x = (widthPx / 2.0 + camX / depth * fx).toFloat()
    val y = (heightPx / 2.0 - camY / depth * fy).toFloat()
    val onScreen = x >= 0f && y >= 0f && x <= widthPx && y <= heightPx
    return ScreenHit(x, y, depth, onScreen)
}

/**
 * ENU vector that lands on the requested bearing and apparent elevation.
 * [slantM] is the straight-line range used only for scale; direction is what projection uses.
 */
fun sightlineEnu(bearingDeg: Double, elevationDeg: Double, slantM: Double): Enu {
    val b = bearingDeg.toRadians()
    val e = elevationDeg.toRadians()
    val horiz = slantM * cos(e)
    return Enu(
        east = horiz * sin(b),
        north = horiz * cos(b),
        up = slantM * sin(e),
    )
}

/**
 * Inverse of [projectEnu]: a screen pixel becomes a world bearing and elevation.
 * Bearing is degrees clockwise from true north. Elevation is degrees above the horizon.
 */
fun unproject(xPx: Float, yPx: Float, widthPx: Float, heightPx: Float, pose: CameraPose): Pair<Double, Double> {
    val hFov = pose.horizontalFovDeg.toRadians()
    val fx = (widthPx / 2.0) / tan(hFov / 2.0)
    val vFov = 2.0 * atan(tan(hFov / 2.0) * (heightPx / widthPx))
    val fy = (heightPx / 2.0) / tan(vFov / 2.0)
    val camX = (xPx - widthPx / 2.0) / fx
    val camY = -(yPx - heightPx / 2.0) / fy
    val heading = pose.headingDeg.toRadians()
    val pitch = pose.pitchDeg.toRadians()
    val roll = pose.rollDeg.toRadians()
    val forwardEast = sin(heading) * cos(pitch)
    val forwardNorth = cos(heading) * cos(pitch)
    val forwardUp = sin(pitch)
    val rightEast0 = cos(heading)
    val rightNorth0 = -sin(heading)
    val rightUp0 = 0.0
    val upEast0 = rightNorth0 * forwardUp - rightUp0 * forwardNorth
    val upNorth0 = rightUp0 * forwardEast - rightEast0 * forwardUp
    val upUp0 = rightEast0 * forwardNorth - rightNorth0 * forwardEast
    val cr = cos(roll)
    val sr = sin(roll)
    val rightEast = rightEast0 * cr + upEast0 * sr
    val rightNorth = rightNorth0 * cr + upNorth0 * sr
    val rightUp = rightUp0 * cr + upUp0 * sr
    val upEast = -rightEast0 * sr + upEast0 * cr
    val upNorth = -rightNorth0 * sr + upNorth0 * cr
    val upUp = -rightUp0 * sr + upUp0 * cr
    val east = forwardEast + rightEast * camX + upEast * camY
    val north = forwardNorth + rightNorth * camX + upNorth * camY
    val up = forwardUp + rightUp * camX + upUp * camY
    val bearing = wrap360(atan2(east, north).toDegrees())
    val elevation = atan2(up, hypot(east, north)).toDegrees()
    return bearing to elevation
}

data class TurnGuidance(
    /** Signed degrees, positive = target is to the right. */
    val degrees: Double,
    val left: Boolean,
    val magnitude: Int,
) {
    val sentence: String
        get() = if (magnitude == 0) "You're facing it" else "Turn $magnitude° ${if (left) "left" else "right"}"
}

fun turnGuidance(headingDeg: Double, bearingDeg: Double): TurnGuidance {
    // Round the same way the compass and the bearing readout do, so 202° and 194° is 8°, not 7°.
    val from = wrap360(headingDeg).roundToInt() % 360
    val to = wrap360(bearingDeg).roundToInt() % 360
    val delta = signedDeltaDegrees(from.toDouble(), to.toDouble())
    return TurnGuidance(
        degrees = delta,
        left = delta < 0,
        magnitude = kotlin.math.abs(delta).roundToInt().coerceIn(0, 180),
    )
}

/** Where an off-screen target should dock: left, right, top or bottom, plus a 0–1 position along that edge. */
enum class ScreenEdge { LEFT, RIGHT, TOP, BOTTOM }

data class EdgeAnchor(val edge: ScreenEdge, val fraction: Float)

fun edgeAnchor(hit: ScreenHit, width: Float, height: Float, headingDeg: Double, bearingDeg: Double): EdgeAnchor {
    val delta = signedDeltaDegrees(headingDeg, bearingDeg)
    // Mostly a horizontal miss: dock on the side you're turning toward.
    if (kotlin.math.abs(delta) >= 12.0 || hit.depthM <= 0.4) {
        return if (delta < 0) {
            EdgeAnchor(ScreenEdge.LEFT, (hit.y / height).coerceIn(0.18f, 0.82f))
        } else {
            EdgeAnchor(ScreenEdge.RIGHT, (hit.y / height).coerceIn(0.18f, 0.82f))
        }
    }
    return if (hit.y < 0f) EdgeAnchor(ScreenEdge.TOP, (hit.x / width).coerceIn(0.15f, 0.85f))
    else EdgeAnchor(ScreenEdge.BOTTOM, (hit.x / width).coerceIn(0.15f, 0.85f))
}
