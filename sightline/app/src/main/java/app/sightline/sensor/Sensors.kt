package app.sightline.sensor

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import app.sightline.core.geo.CameraBasis
import app.sightline.core.geo.Quat
import app.sightline.core.geo.basisFromRotationMatrix
import app.sightline.core.geo.wrap360
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class SensorSourceMode(val label: String) {
    ROTATION_VECTOR("9-axis Rotation Vector"),
    GAME_GYRO_HOLD("3D Gyro Hold (mag-free)"),
    GEOMAGNETIC_VECTOR("6-axis Geomagnetic Vector"),
    ACCEL_MAG_FALLBACK("Accel + Compass Fallback"),
    TOUCH_ONLY("Touch-Pan Only (no sensors)"),
}

data class OrientationSample(
    val headingDeg: Double,
    val pitchDeg: Double,
    val rollDeg: Double,
    val basis: CameraBasis,
    val accuracyDeg: Double?,
    val status: Int,
    val sensorMode: SensorSourceMode,
    val magneticFieldUt: Double?,
    val expectedFieldUt: Double?,
    val magneticInterference: Boolean,
    val flatPhoneDetected: Boolean,
)

data class LocationSample(
    val latitude: Double,
    val longitude: Double,
    val accuracyM: Float?,
    val altitudeWgs84M: Double?,
    val provider: String,
    val timestampMs: Long,
    val speedMps: Float? = null,
    val bearingDeg: Float? = null,
)

/**
 * Hardened 60-120 Hz Orientation Controller with:
 * - Full sensor fallback chain (RotationVector -> Geomagnetic -> Accel+Mag -> TouchOnly)
 * - Velocity-adaptive Quaternion SLERP smoothing (rock-steady still, zero-lag panning)
 * - True 3D Gyro Hold anchoring (full quaternion delta, not 1D yaw subtraction!)
 * - Real-time Magnetic Interference Monitor comparing measured µT vs local geomagnetic model
 * - Both Heading AND Pitch calibration offsets (for Sun/Peak/Drag-to-Align Skyline Lock)
 * - Low-pass filtered Barometric pressure readings
 */
class OrientationController(
    context: Context,
    private val onSample: (OrientationSample) -> Unit,
) : SensorEventListener {

    private val sensors = context.getSystemService(SensorManager::class.java)
    private val rotationSensor = sensors?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val gameSensor = sensors?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    private val geoMagSensor = sensors?.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
    private val accelSensor = sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magSensor = sensors?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    private val pressureSensor = sensors?.getDefaultSensor(Sensor.TYPE_PRESSURE)

    private var started = false
    private var useGyroHold = false
    private var activeMode = SensorSourceMode.TOUCH_ONLY

    // 3D Quaternion filter state
    private var smoothedQuat: Quat? = null
    // Full 3D Gyro Hold anchor: worldQuat = anchorWorld * anchorGame.conjugate() * currentGame
    private var gyroHoldOffsetQuat: Quat? = null
    private var lastWorldQuat: Quat? = null

    // Fallback Accel + Mag buffers
    private val lastAccel = FloatArray(3)
    private val lastMag = FloatArray(3)
    private var hasAccel = false
    private var hasMag = false

    // Magnetic health monitoring
    private var smoothedFieldUt: Double? = null
    private var expectedFieldUt: Double = 41.0 // Kerala default (~41 µT), updated from GeomagneticField
    private var sensorStatus = SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM
    private var declinationDeg = 0.0
    private var headingOffsetDeg = 0.0
    private var pitchOffsetDeg = 0.0
    private var lastEmitMs = 0L

    @Volatile
    var displayRotationDeg: Int = 0

    @Volatile
    var latestPressureHpa: Float? = null
        private set

    val hasGyroscope: Boolean get() = gameSensor != null || rotationSensor != null
    val hasCompassSensors: Boolean get() = rotationSensor != null || geoMagSensor != null || (accelSensor != null && magSensor != null)

    fun setDeclination(degreesEast: Double) {
        if (degreesEast.isFinite()) declinationDeg = degreesEast
    }

    fun setCalibrationOffsets(headingDeg: Double, pitchDeg: Double) {
        if (headingDeg.isFinite()) headingOffsetDeg = headingDeg
        if (pitchDeg.isFinite()) pitchOffsetDeg = pitchDeg.coerceIn(-25.0, 25.0)
    }

    fun setGyroHold(enabled: Boolean) {
        val want = enabled && gameSensor != null
        if (want == useGyroHold) return
        useGyroHold = want
        gyroHoldOffsetQuat = null
        if (started) {
            stop()
            start()
        }
    }

    fun updateGeomagneticModel(latitude: Double, longitude: Double, altitudeM: Float): Double {
        return runCatching {
            val field = GeomagneticField(latitude.toFloat(), longitude.toFloat(), altitudeM, System.currentTimeMillis())
            declinationDeg = field.declination.toDouble()
            // GeomagneticField.fieldStrength is in nanoTesla -> divide by 1000 for microTesla (µT)
            expectedFieldUt = (field.fieldStrength / 1000.0).coerceIn(20.0, 75.0)
            declinationDeg
        }.getOrDefault(declinationDeg)
    }

    fun start() {
        if (started || sensors == null) return
        started = true
        smoothedQuat = null

        val rate = SensorManager.SENSOR_DELAY_GAME
        when {
            useGyroHold && gameSensor != null -> {
                activeMode = SensorSourceMode.GAME_GYRO_HOLD
                sensors.registerListener(this, gameSensor, rate)
            }
            rotationSensor != null -> {
                activeMode = SensorSourceMode.ROTATION_VECTOR
                sensors.registerListener(this, rotationSensor, rate)
            }
            geoMagSensor != null -> {
                activeMode = SensorSourceMode.GEOMAGNETIC_VECTOR
                sensors.registerListener(this, geoMagSensor, rate)
            }
            accelSensor != null && magSensor != null -> {
                activeMode = SensorSourceMode.ACCEL_MAG_FALLBACK
                sensors.registerListener(this, accelSensor, rate)
                sensors.registerListener(this, magSensor, rate)
            }
            else -> {
                activeMode = SensorSourceMode.TOUCH_ONLY
            }
        }

        // Always listen to magnetometer (low rate) to monitor magnetic interference in µT
        if (magSensor != null && activeMode != SensorSourceMode.ACCEL_MAG_FALLBACK) {
            sensors.registerListener(this, magSensor, SensorManager.SENSOR_DELAY_UI)
        }
        pressureSensor?.let {
            sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    fun stop() {
        if (!started) return
        started = false
        sensors?.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_PRESSURE -> {
                val hpa = event.values.firstOrNull() ?: return
                if (hpa in 300f..1150f) {
                    val prev = latestPressureHpa
                    latestPressureHpa = if (prev == null) hpa else prev * 0.85f + hpa * 0.15f
                }
                return
            }

            Sensor.TYPE_MAGNETIC_FIELD -> {
                if (event.values.size >= 3) {
                    val bx = event.values[0].toDouble()
                    val by = event.values[1].toDouble()
                    val bz = event.values[2].toDouble()
                    val mag = sqrt(bx * bx + by * by + bz * bz)
                    if (mag.isFinite() && mag in 1.0..500.0) {
                        val prev = smoothedFieldUt
                        smoothedFieldUt = if (prev == null) mag else prev * 0.8 + mag * 0.2
                    }
                    if (activeMode == SensorSourceMode.ACCEL_MAG_FALLBACK) {
                        System.arraycopy(event.values, 0, lastMag, 0, 3)
                        hasMag = true
                        if (hasAccel) emitFromAccelMag()
                    }
                }
                return
            }

            Sensor.TYPE_ACCELEROMETER -> {
                if (activeMode == SensorSourceMode.ACCEL_MAG_FALLBACK && event.values.size >= 3) {
                    System.arraycopy(event.values, 0, lastAccel, 0, 3)
                    hasAccel = true
                    if (hasMag) emitFromAccelMag()
                }
                return
            }

            Sensor.TYPE_ROTATION_VECTOR,
            Sensor.TYPE_GAME_ROTATION_VECTOR,
            Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR -> {
                val now = SystemClock.elapsedRealtime()
                if (now - lastEmitMs < 14L) return // ~60-70 Hz smooth rendering
                lastEmitMs = now

                val rawMatrix = FloatArray(9)
                runCatching { SensorManager.getRotationMatrixFromVector(rawMatrix, event.values) }.onFailure { return }
                var q = Quat.fromRotationMatrix(rawMatrix)

                if (activeMode == SensorSourceMode.GAME_GYRO_HOLD) {
                    // Anchor full 3D gyro frame to last known calibrated world orientation!
                    val offset = gyroHoldOffsetQuat ?: run {
                        val worldRef = lastWorldQuat ?: q
                        (worldRef * q.conjugate()).also { gyroHoldOffsetQuat = it }
                    }
                    q = (offset * q).normalized()
                } else {
                    lastWorldQuat = q
                }

                val accDeg = if (event.values.size > 4 && event.values[4] >= 0f && event.values[4].isFinite()) {
                    Math.toDegrees(event.values[4].toDouble()).coerceIn(0.5, 45.0)
                } else null

                emitFromQuaternion(q, accDeg)
            }
        }
    }

    private fun emitFromAccelMag() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastEmitMs < 20L) return
        lastEmitMs = now
        val rMat = FloatArray(9)
        if (!SensorManager.getRotationMatrix(rMat, null, lastAccel, lastMag)) return
        val q = Quat.fromRotationMatrix(rMat)
        lastWorldQuat = q
        emitFromQuaternion(q, accuracyDeg = 12.0)
    }

    private fun emitFromQuaternion(rawQuat: Quat, accuracyDeg: Double?) {
        // Velocity-adaptive SLERP: rock steady when still (< 0.5°), zero-lag when panning fast (> 6°)!
        val prev = smoothedQuat
        val filtered = if (prev == null) {
            rawQuat
        } else {
            val deltaDeg = prev.angularDistanceDeg(rawQuat)
            val alpha = when {
                deltaDeg < 0.35 -> 0.14
                deltaDeg < 1.5 -> 0.28
                deltaDeg < 5.0 -> 0.50
                else -> 0.80
            }
            prev.slerp(rawQuat, alpha)
        }
        smoothedQuat = filtered

        val rotMatrix = filtered.toRotationMatrix()
        val totalHeadingCorrection = declinationDeg + headingOffsetDeg
        val basis = basisFromRotationMatrix(
            matrix = rotMatrix,
            surfaceRotationDeg = displayRotationDeg,
            headingCorrectionDeg = totalHeadingCorrection,
            pitchCorrectionDeg = pitchOffsetDeg,
        )
        val pose = basis.toPose()

        val fieldUt = smoothedFieldUt
        val interference = if (fieldUt != null && activeMode != SensorSourceMode.GAME_GYRO_HOLD) {
            val relDiff = abs(fieldUt - expectedFieldUt) / expectedFieldUt.coerceAtLeast(20.0)
            relDiff > 0.22 || fieldUt > 72.0 || fieldUt < 18.0
        } else {
            false
        }

        // Detect phone held nearly flat (pitch < -62° or > 68°) to optionally suggest Touch-Pan mode
        val flatPhone = pose.pitchDeg < -62.0 || pose.pitchDeg > 68.0

        val effectiveAccuracy = when {
            activeMode == SensorSourceMode.GAME_GYRO_HOLD -> 1.5
            interference -> maxOf(accuracyDeg ?: 12.0, 12.0)
            accuracyDeg != null -> accuracyDeg
            sensorStatus == SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> 3.0
            sensorStatus == SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> 7.0
            else -> 15.0
        }

        onSample(
            OrientationSample(
                headingDeg = wrap360(pose.headingDeg),
                pitchDeg = pose.pitchDeg,
                rollDeg = pose.rollDeg,
                basis = basis,
                accuracyDeg = effectiveAccuracy,
                status = if (interference) SensorManager.SENSOR_STATUS_ACCURACY_LOW else sensorStatus,
                sensorMode = activeMode,
                magneticFieldUt = fieldUt,
                expectedFieldUt = expectedFieldUt,
                magneticInterference = interference,
                flatPhoneDetected = flatPhone,
            )
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        if (sensor?.type == Sensor.TYPE_ROTATION_VECTOR ||
            sensor?.type == Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR ||
            sensor?.type == Sensor.TYPE_MAGNETIC_FIELD
        ) {
            sensorStatus = accuracy
        }
    }
}

/**
 * Hardened LocationController:
 * - Immediately seeds from lastKnownLocation (Fused + GPS + Network) so cold start never hangs
 * - Requests high-accuracy fused updates with seamless LocationManager fallback
 */
class LocationController(
    context: Context,
    private val onSample: (LocationSample) -> Unit,
) {
    private val app = context.applicationContext
    private val fused by lazy { LocationServices.getFusedLocationProviderClient(app) }
    private val manager = app.getSystemService(LocationManager::class.java)
    private var started = false

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.lastLocation?.let { emit(it, "fused") }
        }
    }

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) = emit(location, location.provider ?: "gps")
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (started) return
        started = true

        // 1. Seed immediately with last known location so user never stares at blank coordinates
        runCatching {
            fused.lastLocation.addOnSuccessListener { loc ->
                if (loc != null) emit(loc, "last-fused")
            }
        }
        runCatching {
            val bestLast = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .mapNotNull { p -> runCatching { manager?.getLastKnownLocation(p) }.getOrNull() }
                .maxByOrNull { it.time }
            if (bestLast != null) emit(bestLast, "last-${bestLast.provider}")
        }

        // 2. Live high-accuracy updates
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1500L)
            .setMinUpdateIntervalMillis(750L)
            .build()
        val fusedOk = runCatching {
            fused.requestLocationUpdates(request, callback, Looper.getMainLooper())
        }.isSuccess
        if (!fusedOk) {
            runCatching { manager?.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1500L, 1f, listener) }
            runCatching { manager?.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 3000L, 2f, listener) }
        }
    }

    fun stop() {
        if (!started) return
        started = false
        runCatching { fused.removeLocationUpdates(callback) }
        runCatching { manager?.removeUpdates(listener) }
    }

    private fun emit(location: Location, provider: String) {
        if (!location.latitude.isFinite() || !location.longitude.isFinite()) return
        onSample(
            LocationSample(
                latitude = location.latitude,
                longitude = location.longitude,
                accuracyM = if (location.hasAccuracy()) location.accuracy else null,
                altitudeWgs84M = if (location.hasAltitude()) location.altitude else null,
                provider = provider,
                timestampMs = location.time.takeIf { it > 0 } ?: System.currentTimeMillis(),
                speedMps = if (location.hasSpeed()) location.speed else null,
                bearingDeg = if (location.hasBearing()) location.bearing else null,
            )
        )
    }
}

/**
 * Progressive Haptic Target Lock feedback:
 * - Soft tick when approaching target bearing
 * - Crisp double-tap when target locks dead-center in viewfinder!
 */
class HapticGuide(context: Context) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Vibrator::class.java)
    }

    private var lastTickMs = 0L
    private var wasLocked = false

    fun updateGuidance(deltaDeg: Double, onScreen: Boolean) {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        val absDelta = abs(deltaDeg)
        val now = SystemClock.elapsedRealtime()

        if (onScreen && absDelta <= 3.5) {
            if (!wasLocked) {
                wasLocked = true
                lastTickMs = now
                runCatching {
                    vib.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 22, 55, 32), intArrayOf(0, 140, 0, 210), -1))
                }
            }
            return
        }

        if (absDelta > 6.0) wasLocked = false

        // Subtle homing ticks as you turn from 30° -> 5° toward target
        if (absDelta in 5.0..28.0) {
            val interval = (absDelta * 22).toLong().coerceIn(260L, 700L)
            if (now - lastTickMs > interval) {
                lastTickMs = now
                val amp = (110 - absDelta * 2.2).toInt().coerceIn(35, 100)
                runCatching { vib.vibrate(VibrationEffect.createOneShot(14L, amp)) }
            }
        }
    }

    fun tap() {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        runCatching { vib.vibrate(VibrationEffect.createOneShot(18L, 120)) }
    }
}

/** Relative height change from barometric pressure change (metres). Positive when pressure falls. */
fun barometricDeltaM(referenceHpa: Float, currentHpa: Float, temperatureC: Float = 24f): Double {
    if (referenceHpa <= 0f || currentHpa <= 0f) return 0.0
    val t = temperatureC + 273.15
    val exponent = 287.05 * 0.0065 / 9.80665
    return (t / 0.0065) * (1.0 - (currentHpa / referenceHpa).toDouble().pow(exponent))
}

fun movedMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
    return 2.0 * 6_371_000.0 * kotlin.math.asin(sqrt(a.coerceIn(0.0, 1.0)))
}
