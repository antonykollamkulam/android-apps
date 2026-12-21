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
import android.os.Bundle
import android.os.Looper
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import app.sightline.core.geo.poseFromRotationMatrix
import kotlin.math.cos
import kotlin.math.sin

data class OrientationSample(
    val headingDeg: Double,
    val pitchDeg: Double,
    val rollDeg: Double,
    val accuracyDeg: Double?,
    val status: Int,
)

data class LocationSample(
    val latitude: Double,
    val longitude: Double,
    val accuracyM: Float?,
    val altitudeM: Double?,
)

class OrientationController(context: Context, private val onSample: (OrientationSample) -> Unit) : SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val rotation = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val game = sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    private val pressure = sensors.getDefaultSensor(Sensor.TYPE_PRESSURE)
    private var useGame = false
    private var gameAnchor: Double? = null
    private var headingAnchor: Double? = null
    private var status = SensorManager.SENSOR_STATUS_UNRELIABLE
    private var declination = 0.0
    private var userOffset = 0.0
    private var lastEmit = 0L
    var displayRotationDeg: Int = 0
    var latestPressureHpa: Float? = null
        private set

    fun setDeclination(degreesEast: Double) {
        declination = degreesEast
    }

    fun setUserOffset(degrees: Double) {
        userOffset = degrees
    }

    fun setGyroHold(enabled: Boolean, currentCorrectedHeading: Double?) {
        useGame = enabled && game != null
        if (useGame) {
            gameAnchor = null
            headingAnchor = currentCorrectedHeading
        }
        restart()
    }

    fun start() {
        val sensor = if (useGame) game ?: rotation else rotation
        sensor?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        pressure?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
    }

    fun stop() {
        sensors.unregisterListener(this)
    }

    private fun restart() {
        sensors.unregisterListener(this)
        start()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type == Sensor.TYPE_PRESSURE) {
            latestPressureHpa = event.values[0]
            return
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastEmit < 40) return
        lastEmit = now
        val matrix = FloatArray(9)
        SensorManager.getRotationMatrixFromVector(matrix, event.values)
        // Camera looks along device −Z. Screen axes follow the display rotation, so landscape
        // does not swap bearing and elevation the way a portrait-only remap does.
        val pose = poseFromRotationMatrix(matrix, displayRotationDeg)
        var heading = pose.headingDeg
        val pitch = pose.pitchDeg
        val roll = pose.rollDeg
        if (useGame) {
            if (gameAnchor == null) gameAnchor = heading
            val base = headingAnchor ?: heading
            heading = base + (heading - (gameAnchor ?: heading))
        } else {
            heading += declination + userOffset
        }
        heading = (heading % 360.0 + 360.0) % 360.0
        val accuracy = if (event.values.size > 4) Math.toDegrees(event.values[4].toDouble()) else null
        onSample(OrientationSample(heading, pitch, roll, accuracy, status))
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        if (sensor?.type == Sensor.TYPE_ROTATION_VECTOR || sensor?.type == Sensor.TYPE_GAME_ROTATION_VECTOR) {
            status = accuracy
        }
    }

    fun declinationAt(latitude: Double, longitude: Double, altitudeM: Float): Double {
        val field = GeomagneticField(latitude.toFloat(), longitude.toFloat(), altitudeM, System.currentTimeMillis())
        declination = field.declination.toDouble()
        return declination
    }
}

class LocationController(context: Context, private val onSample: (LocationSample) -> Unit) {
    private val app = context.applicationContext
    private val fused by lazy { LocationServices.getFusedLocationProviderClient(app) }
    private val manager = app.getSystemService(LocationManager::class.java)
    private var started = false
    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.lastLocation?.let(::emit)
        }
    }
    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) = emit(location)
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (started) return
        started = true
        val request = LocationRequest.Builder(1000L)
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .setMinUpdateIntervalMillis(500L)
            .build()
        val fusedOk = runCatching {
            fused.requestLocationUpdates(request, callback, Looper.getMainLooper())
        }.isSuccess
        if (!fusedOk) {
            runCatching { manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0.5f, listener) }
            runCatching { manager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 2000L, 1f, listener) }
        }
    }

    fun stop() {
        if (!started) return
        started = false
        runCatching { fused.removeLocationUpdates(callback) }
        runCatching { manager.removeUpdates(listener) }
    }

    private fun emit(location: Location) {
        onSample(
            LocationSample(
                latitude = location.latitude,
                longitude = location.longitude,
                accuracyM = if (location.hasAccuracy()) location.accuracy else null,
                altitudeM = if (location.hasAltitude()) location.altitude else null,
            ),
        )
    }
}

/** Relative height change from a pressure change, metres. Positive when pressure falls. */
fun barometricDeltaM(referenceHpa: Float, currentHpa: Float, temperatureC: Float = 20f): Double {
    if (referenceHpa <= 0f || currentHpa <= 0f) return 0.0
    val t = temperatureC + 273.15
    val exponent = 287.05 * 0.0065 / 9.80665
    return (t / 0.0065) * (1.0 - Math.pow((currentHpa / referenceHpa).toDouble(), exponent))
}

fun movedMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * 6_371_000.0 * Math.asin(Math.sqrt(a.coerceIn(0.0, 1.0)))
}
