package app.sightline.core.geo

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

data class CameraPose(
    val headingDeg: Double,
    val pitchDeg: Double,
    val rollDeg: Double = 0.0,
    val horizontalFovDeg: Double = 52.0,
)

/**
 * Orthonormal camera basis in world ENU coordinates (east, north, up).
 * Avoids Euler gimbal lock when tilting near straight up or down.
 */
data class CameraBasis(
    val forward: Vec3,
    val right: Vec3,
    val up: Vec3,
    val horizontalFovDeg: Double,
) {
    fun toPose(): CameraPose = poseFromBasis(forward, up, horizontalFovDeg)
}

/**
 * Computes the EXACT displayed horizontal FOV (degrees) for a CameraX PreviewView using
 * ScaleType.FILL_CENTER.
 *
 * Fixes a major v1.0.2 accuracy bug: a 4:3 camera sensor center-cropped to a tall 20:9
 * portrait screen (or wide landscape screen) loses a significant fraction of its FOV along
 * the cropped axis. Without accounting for sensor-vs-view aspect crop, AR markers drift
 * toward screen edges.
 */
fun computeDisplayedHorizontalFovDeg(
    focalLengthMm: Double,
    sensorWidthMm: Double,
    sensorHeightMm: Double,
    viewWidthPx: Float,
    viewHeightPx: Float,
    zoomRatio: Double = 1.0,
): Double {
    if (focalLengthMm <= 0.1 || sensorWidthMm <= 0.1 || sensorHeightMm <= 0.1) {
        return zoomedHorizontalFovDeg(52.0, zoomRatio)
    }
    val sensorLong = max(sensorWidthMm, sensorHeightMm)
    val sensorShort = min(sensorWidthMm, sensorHeightMm)

    if (viewWidthPx <= 1f || viewHeightPx <= 1f) {
        val rawShortFov = 2.0 * atan((sensorShort / 2.0) / focalLengthMm).toDegrees()
        return zoomedHorizontalFovDeg(rawShortFov, zoomRatio)
    }

    val isLandscape = viewWidthPx > viewHeightPx
    // In portrait, camera sensor's long side aligns with screen height; short side with screen width.
    // In landscape, camera sensor's long side aligns with screen width; short side with screen height.
    val alignedSensorW = if (isLandscape) sensorLong else sensorShort
    val alignedSensorH = if (isLandscape) sensorShort else sensorLong

    val sensorAspect = alignedSensorW / alignedSensorH
    val viewAspect = (viewWidthPx / viewHeightPx).toDouble()

    // FILL_CENTER scales so the smaller relative dimension fills the viewport and the other is cropped.
    val visibleSensorW = if (viewAspect < sensorAspect) {
        // Screen is narrower than sensor -> horizontal edges of sensor are cropped!
        alignedSensorH * viewAspect
    } else {
        // Screen is wider than sensor -> full horizontal sensor width is visible (vertical is cropped).
        alignedSensorW
    }

    val baseHfov = 2.0 * atan((visibleSensorW / 2.0) / focalLengthMm).toDegrees()
    return zoomedHorizontalFovDeg(baseHfov, zoomRatio)
}

/** Adjust a portrait short-side FOV to landscape width when sensor dimensions aren't available (demo mode). */
fun screenHorizontalFovDeg(shortSideFovDeg: Double, widthPx: Float, heightPx: Float): Double {
    if (widthPx <= 1f || heightPx <= 1f || widthPx <= heightPx) return shortSideFovDeg
    val longOverShort = (widthPx / heightPx).toDouble()
    val half = atan(tan((shortSideFovDeg / 2.0).toRadians()) * longOverShort)
    return (2.0 * half).toDegrees().coerceIn(1.0, 150.0)
}

/** Pinhole FOV after zoom. Supports ultrawide (< 1.0x) as well as telephoto (> 1.0x). */
fun zoomedHorizontalFovDeg(baseHorizontalFovDeg: Double, zoomRatio: Double): Double {
    val zoom = zoomRatio.coerceIn(0.3, 30.0)
    val half = atan(tan((baseHorizontalFovDeg.coerceIn(2.0, 150.0) / 2.0).toRadians()) / zoom)
    return (2.0 * half).toDegrees().coerceIn(1.0, 150.0)
}

fun screenDeviceAxes(surfaceRotationDeg: Int): Pair<FloatArray, FloatArray> =
    when (((surfaceRotationDeg % 360) + 360) % 360) {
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

/**
 * Builds an orthonormal world-ENU [CameraBasis] from Android's 3x3 device-to-world rotation
 * matrix, display rotation, magnetic declination + user heading offset, and optional pitch offset
 * (from Drag-to-Align skyline calibration).
 */
fun basisFromRotationMatrix(
    matrix: FloatArray,
    surfaceRotationDeg: Int,
    headingCorrectionDeg: Double = 0.0,
    pitchCorrectionDeg: Double = 0.0,
    horizontalFovDeg: Double = 52.0,
): CameraBasis {
    require(matrix.size >= 9)
    val (rightD, upD) = screenDeviceAxes(surfaceRotationDeg)
    var forward = transformDevice(matrix, floatArrayOf(0f, 0f, -1f)).normalized()
    var right = transformDevice(matrix, rightD).normalized()
    var up = transformDevice(matrix, upD).normalized()

    // Rotate around world Up (+Z) by clockwise headingCorrectionDeg -> angle = -headingCorrectionDeg
    if (abs(headingCorrectionDeg) > 1e-6) {
        val rad = (-headingCorrectionDeg).toRadians()
        val c = cos(rad)
        val s = sin(rad)
        fun rotZ(v: Vec3) = Vec3(v.x * c - v.y * s, v.x * s + v.y * c, v.z)
        forward = rotZ(forward)
        right = rotZ(right)
        up = rotZ(up)
    }

    // Apply pitch calibration around camera's right vector (positive pitch tilts forward upward)
    if (abs(pitchCorrectionDeg) > 1e-6) {
        val rad = pitchCorrectionDeg.toRadians()
        val c = cos(rad)
        val s = sin(rad)
        val newForward = (forward * c + up * s).normalized()
        val newUp = (up * c - forward * s).normalized()
        forward = newForward
        up = newUp
    }

    // Re-orthogonalize to eliminate floating-point drift
    right = forward.cross(up).normalized()
    up = right.cross(forward).normalized()
    return CameraBasis(forward, right, up, horizontalFovDeg)
}

fun poseFromRotationMatrix(
    matrix: FloatArray,
    surfaceRotationDeg: Int,
    horizontalFovDeg: Double = 52.0,
): CameraPose = basisFromRotationMatrix(matrix, surfaceRotationDeg, 0.0, 0.0, horizontalFovDeg).toPose()

/** Construct [CameraBasis] from Euler pose (used in demo mode, Touch-Pan, and Photo Import). */
fun basisFromPose(pose: CameraPose): CameraBasis {
    val heading = pose.headingDeg.toRadians()
    val pitch = pose.pitchDeg.coerceIn(-89.5, 89.5).toRadians()
    val roll = pose.rollDeg.toRadians()

    val forward = Vec3(sin(heading) * cos(pitch), cos(heading) * cos(pitch), sin(pitch)).normalized()
    val right0 = Vec3(cos(heading), -sin(heading), 0.0)
    val up0 = right0.cross(forward).normalized()

    val cr = cos(roll)
    val sr = sin(roll)
    val right = (right0 * cr + up0 * sr).normalized()
    val up = (up0 * cr - right0 * sr).normalized()
    return CameraBasis(forward, right, up, pose.horizontalFovDeg)
}

/** [forward] and [screenUp] are in world ENU (east, north, up). Gimbal-lock safe near ±90° pitch. */
fun poseFromBasis(forward: Vec3, screenUp: Vec3, horizontalFovDeg: Double = 52.0): CameraPose {
    val f = forward.normalized()
    val u = screenUp.normalized()
    val horiz = hypot(f.x, f.y)
    val pitch = atan2(f.z, horiz).toDegrees()
    val heading = if (horiz > 1e-3) {
        wrap360(atan2(f.x, f.y).toDegrees())
    } else {
        // Looking straight up/down: derive heading from screenUp (or -screenUp when looking up)
        val ref = if (f.z > 0) Vec3(-u.x, -u.y, 0.0) else Vec3(u.x, u.y, 0.0)
        wrap360(atan2(ref.x, ref.y).toDegrees())
    }
    val h = heading.toRadians()
    val right0 = Vec3(cos(h), -sin(h), 0.0)
    val up0 = right0.cross(f).normalized()
    val roll = atan2(-u.dot(right0), u.dot(up0)).toDegrees()
    return CameraPose(heading, pitch, roll, horizontalFovDeg)
}

data class ScreenHit(
    val x: Float,
    val y: Float,
    val depthM: Double,
    val onScreen: Boolean,
)

/** Project world ENU vector using orthonormal [CameraBasis] (zero gimbal lock). */
fun projectEnu(enu: Enu, basis: CameraBasis, widthPx: Float, heightPx: Float): ScreenHit {
    if (widthPx <= 1f || heightPx <= 1f) {
        return ScreenHit(0f, 0f, -1.0, onScreen = false)
    }
    val v = Vec3(enu.east, enu.north, enu.up)
    val depth = v.dot(basis.forward)
    val camX = v.dot(basis.right)
    val camY = v.dot(basis.up)
    if (!depth.isFinite() || depth <= 0.4) {
        return ScreenHit(widthPx / 2f, heightPx / 2f, depth, onScreen = false)
    }
    val hFov = basis.horizontalFovDeg.coerceIn(1.0, 150.0).toRadians()
    val fx = (widthPx / 2.0) / tan(hFov / 2.0)
    val fy = fx // square pixels! (width/2)/tan(hFov/2) == (height/2)/tan(vFov/2)
    val x = (widthPx / 2.0 + (camX / depth) * fx).toFloat()
    val y = (heightPx / 2.0 - (camY / depth) * fy).toFloat()
    val onScreen = x.isFinite() && y.isFinite() && x >= 0f && y >= 0f && x <= widthPx && y <= heightPx
    return ScreenHit(x, y, depth, onScreen)
}

fun projectEnu(enu: Enu, pose: CameraPose, widthPx: Float, heightPx: Float): ScreenHit =
    projectEnu(enu, basisFromPose(pose), widthPx, heightPx)

/** Project an angular direction (bearingDeg, elevationDeg) directly into screen coordinates. */
fun projectDirection(
    bearingDeg: Double,
    elevationDeg: Double,
    basis: CameraBasis,
    widthPx: Float,
    heightPx: Float,
    rangeM: Double = 1000.0,
): ScreenHit = projectEnu(sightlineEnu(bearingDeg, elevationDeg, rangeM), basis, widthPx, heightPx)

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

/** Inverse of [projectEnu]: screen pixel -> (bearingDeg, elevationDeg). */
fun unproject(xPx: Float, yPx: Float, widthPx: Float, heightPx: Float, basis: CameraBasis): Pair<Double, Double> {
    if (widthPx <= 1f || heightPx <= 1f) return 0.0 to 0.0
    val hFov = basis.horizontalFovDeg.coerceIn(1.0, 150.0).toRadians()
    val fx = (widthPx / 2.0) / tan(hFov / 2.0)
    val camX = (xPx - widthPx / 2.0) / fx
    val camY = -(yPx - heightPx / 2.0) / fx
    val world = (basis.forward + basis.right * camX + basis.up * camY).normalized()
    val bearing = wrap360(atan2(world.x, world.y).toDegrees())
    val elevation = atan2(world.z, hypot(world.x, world.y)).toDegrees()
    return bearing to elevation
}

fun unproject(xPx: Float, yPx: Float, widthPx: Float, heightPx: Float, pose: CameraPose): Pair<Double, Double> =
    unproject(xPx, yPx, widthPx, heightPx, basisFromPose(pose))

data class TurnGuidance(
    val degrees: Double,
    val left: Boolean,
    val magnitude: Int,
) {
    val sentence: String
        get() = when {
            magnitude <= 2 -> "Right ahead"
            else -> "Turn $magnitude° ${if (left) "left" else "right"}"
        }
}

fun turnGuidance(headingDeg: Double, bearingDeg: Double): TurnGuidance {
    val from = wrap360(headingDeg).roundToInt() % 360
    val to = wrap360(bearingDeg).roundToInt() % 360
    val delta = signedDeltaDegrees(from.toDouble(), to.toDouble())
    return TurnGuidance(
        degrees = delta,
        left = delta < 0,
        magnitude = abs(delta).roundToInt().coerceIn(0, 180),
    )
}

enum class ScreenEdge { LEFT, RIGHT, TOP, BOTTOM }

data class EdgeAnchor(val edge: ScreenEdge, val fraction: Float)

fun edgeAnchor(hit: ScreenHit, width: Float, height: Float, headingDeg: Double, bearingDeg: Double): EdgeAnchor {
    if (width <= 1f || height <= 1f) return EdgeAnchor(ScreenEdge.RIGHT, 0.5f)
    val delta = signedDeltaDegrees(headingDeg, bearingDeg)
    if (hit.depthM <= 0.4 || !hit.x.isFinite() || !hit.y.isFinite()) {
        return if (delta < 0) EdgeAnchor(ScreenEdge.LEFT, 0.48f) else EdgeAnchor(ScreenEdge.RIGHT, 0.48f)
    }
    if (hit.x < 0f) return EdgeAnchor(ScreenEdge.LEFT, (hit.y / height).coerceIn(0.18f, 0.82f))
    if (hit.x > width) return EdgeAnchor(ScreenEdge.RIGHT, (hit.y / height).coerceIn(0.18f, 0.82f))
    return if (hit.y < 0f) EdgeAnchor(ScreenEdge.TOP, (hit.x / width).coerceIn(0.15f, 0.85f))
    else EdgeAnchor(ScreenEdge.BOTTOM, (hit.x / width).coerceIn(0.15f, 0.85f))
}
