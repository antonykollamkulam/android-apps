package com.example.sensors

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.sqrt

data class AlignmentSensorReading(
    val tiltDeg: Double = 0.0,         // Phone inclination from horizontal [0, 90] deg
    val rollDeg: Double = 0.0,         // Lateral level error in degrees (0 = level)
    val trueAzimuthDeg: Double = 0.0,  // True North azimuth [0, 360) deg
    val declinationDeg: Float = 0f,    // Magnetic declination applied
    val hasAccelerometer: Boolean = false,
    val hasCompass: Boolean = false,
    val compassAccuracy: Int = SensorManager.SENSOR_STATUS_UNRELIABLE
)

/**
 * Live inclinometer + declination-corrected True North/South compass backed by Android
 * hardware sensors, with low-pass smoothing for steady EQ wedge alignment.
 */
class AlignmentSensorManager(
    context: Context,
    private val onReading: (AlignmentSensorReading) -> Unit
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    private var gravity: FloatArray? = null
    private var geomagnetic: FloatArray? = null
    private var declinationDeg: Float = 0f
    private var compassAccuracy: Int = SensorManager.SENSOR_STATUS_UNRELIABLE

    private var smoothedTilt = Double.NaN
    private var smoothedRoll = Double.NaN
    private var smoothedAzSin = Double.NaN
    private var smoothedAzCos = Double.NaN
    private var lastEmitMs = 0L

    fun updateLocation(latDeg: Double, lonDeg: Double, altMeters: Double = 0.0) {
        val field = GeomagneticField(
            latDeg.toFloat(),
            lonDeg.toFloat(),
            altMeters.toFloat(),
            System.currentTimeMillis()
        )
        declinationDeg = field.declination
    }

    fun start() {
        accelSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        magSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        emit(force = true)
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_GRAVITY, Sensor.TYPE_ACCELEROMETER -> {
                gravity = event.values.clone()
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                geomagnetic = event.values.clone()
                compassAccuracy = event.accuracy
            }
        }
        emit(force = false)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        if (sensor?.type == Sensor.TYPE_MAGNETIC_FIELD) {
            compassAccuracy = accuracy
        }
    }

    private fun emit(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastEmitMs < 60L) return
        lastEmitMs = now

        val g = gravity
        var tiltDeg = 0.0
        var rollDeg = 0.0
        if (g != null) {
            val gx = g[0].toDouble()
            val gy = g[1].toDouble()
            val gz = g[2].toDouble()
            val norm = sqrt(gx * gx + gy * gy + gz * gz)
            if (norm > 0.1) {
                // Angle of phone's long axis (Y) relative to horizontal plane:
                // flat on table = 0°, upright portrait = 90° (matches Dwarf 3 wedge backplate).
                val rawTilt = Math.toDegrees(atan2(kotlin.math.abs(gy), sqrt(gx * gx + gz * gz)))
                val rawRoll = Math.toDegrees(atan2(gx, sqrt(gy * gy + gz * gz)))
                val alpha = 0.18
                smoothedTilt = if (smoothedTilt.isNaN()) rawTilt else smoothedTilt + alpha * (rawTilt - smoothedTilt)
                smoothedRoll = if (smoothedRoll.isNaN()) rawRoll else smoothedRoll + alpha * (rawRoll - smoothedRoll)
                tiltDeg = smoothedTilt.coerceIn(0.0, 90.0)
                rollDeg = smoothedRoll
            }
        }

        var trueAzDeg = 0.0
        val m = geomagnetic
        if (g != null && m != null) {
            val rot = FloatArray(9)
            val inc = FloatArray(9)
            if (SensorManager.getRotationMatrix(rot, inc, g, m)) {
                val orient = FloatArray(3)
                SensorManager.getOrientation(rot, orient)
                val magAzRad = orient[0].toDouble()
                val trueAzRad = magAzRad + Math.toRadians(declinationDeg.toDouble())
                val s = kotlin.math.sin(trueAzRad)
                val c = kotlin.math.cos(trueAzRad)
                val alpha = 0.18
                smoothedAzSin = if (smoothedAzSin.isNaN()) s else smoothedAzSin + alpha * (s - smoothedAzSin)
                smoothedAzCos = if (smoothedAzCos.isNaN()) c else smoothedAzCos + alpha * (c - smoothedAzCos)
                val deg = Math.toDegrees(atan2(smoothedAzSin, smoothedAzCos))
                trueAzDeg = ((deg % 360.0) + 360.0) % 360.0
            }
        }

        onReading(
            AlignmentSensorReading(
                tiltDeg = tiltDeg,
                rollDeg = rollDeg,
                trueAzimuthDeg = trueAzDeg,
                declinationDeg = declinationDeg,
                hasAccelerometer = accelSensor != null,
                hasCompass = accelSensor != null && magSensor != null,
                compassAccuracy = compassAccuracy
            )
        )
    }
}
