package app.sightline.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.SensorManager
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.sightline.BuildConfig
import app.sightline.core.dem.DemSet
import app.sightline.core.flight.Airport
import app.sightline.core.flight.FlightEngine
import app.sightline.core.flight.FlightLandmark
import app.sightline.core.flight.FlightPoseEstimate
import app.sightline.core.flight.PassingAlert
import app.sightline.core.flight.SeatRecommendation
import app.sightline.core.flight.WindowSide
import app.sightline.core.flight.WorldAviationCatalog
import app.sightline.core.geo.CameraBasis
import app.sightline.core.geo.CameraPose
import app.sightline.core.geo.Canon
import app.sightline.core.geo.DayCelestialSummary
import app.sightline.core.geo.Ephemeris
import app.sightline.core.geo.LatLon
import app.sightline.core.geo.LatLonHeight
import app.sightline.core.geo.LosResult
import app.sightline.core.geo.PanoramaData
import app.sightline.core.geo.PanoramaEngine
import app.sightline.core.geo.PanoramaSvgLabel
import app.sightline.core.geo.RaycastHit
import app.sightline.core.geo.SightlineSample3D
import app.sightline.core.geo.analyzeLos
import app.sightline.core.geo.apparentElevationDeg
import app.sightline.core.geo.basisFromPose
import app.sightline.core.geo.directGeodesic
import app.sightline.core.geo.formatDistance
import app.sightline.core.geo.formatLatLon
import app.sightline.core.geo.inverseGeodesic
import app.sightline.core.geo.projectDirection
import android.graphics.Matrix
import kotlinx.coroutines.flow.updateAndGet
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import app.sightline.core.geo.raycastTerrain
import app.sightline.core.geo.sample3dSightline
import app.sightline.core.geo.screenHorizontalFovDeg
import app.sightline.core.geo.signedDeltaDegrees
import app.sightline.core.geo.unproject
import app.sightline.core.geo.wrap360
import app.sightline.core.geo.zoomedHorizontalFovDeg
import app.sightline.core.search.FuzzySearch
import app.sightline.core.search.IndexedPlace
import app.sightline.core.search.PlaceKind
import app.sightline.core.search.SearchHit
import app.sightline.core.share.GpxCodec
import app.sightline.core.share.GpxWaypoint
import app.sightline.core.share.ShareParser
import app.sightline.data.DisplayMode
import app.sightline.data.OfflineRegionEntity
import app.sightline.data.PinEntity
import app.sightline.data.PlaceCatalog
import app.sightline.data.RecentEntity
import app.sightline.data.SettingsStore
import app.sightline.data.SightlineDb
import app.sightline.data.UserSettings
import app.sightline.net.AppUpdater
import app.sightline.net.GoogleSuggestion
import app.sightline.net.ReleaseInfo
import app.sightline.net.SightlineNetwork
import app.sightline.net.UpdateState
import app.sightline.sensor.HapticGuide
import app.sightline.sensor.LocationController
import app.sightline.sensor.LocationSample
import app.sightline.sensor.OrientationController
import app.sightline.sensor.OrientationSample
import app.sightline.sensor.SensorSourceMode
import app.sightline.sensor.barometricDeltaM
import app.sightline.sensor.movedMeters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

enum class Route { Camera, Favorites, Map, Settings, PhotoId }

enum class Sheet {
    None,
    Search,
    Measure,
    VisiblePeaks,
    SunMoon,
    Calibration,
    LayersAndFly,
    SensorHealth,
    Flight,
}

enum class SearchFilter(val label: String) {
    All("All"),
    Peaks("Peaks"),
    Places("Places"),
    MyPins("My Pins"),
}

enum class AccuracyLevel { High, Medium, Low }

data class FlightState(
    val active: Boolean = false,
    val origin: Airport = WorldAviationCatalog.byIata("COK") ?: WorldAviationCatalog.airports.first(),
    val destination: Airport = WorldAviationCatalog.byIata("DXB") ?: WorldAviationCatalog.airports[1],
    val windowSide: WindowSide = WindowSide.RIGHT,
    val cruiseAltitudeFt: Int = 35_000,
    val progressFraction: Double = 0.08,
    val departureOffsetHours: Int = 0,
    val useLiveGps: Boolean = true,
    val usingLiveGpsNow: Boolean = false,
    val nightFlightAntiGlare: Boolean = false,
    val pose: FlightPoseEstimate? = null,
    val cabinAltitudeFt: Int? = null,
    val seatAdvice: SeatRecommendation? = null,
    val passingHomeAlert: PassingAlert? = null,
    val upcomingAlerts: List<PassingAlert> = emptyList(),
    val windowLandmarks: List<FlightLandmark> = emptyList(),
    val corridorTilesCached: Int = 0,
)

data class ObserverFix(
    val latitude: Double = Canon.ILLIKKAL_LAT,
    val longitude: Double = Canon.ILLIKKAL_LON,
    val groundM: Double = 931.0,
    val eyeM: Double = 932.5,
    val altitudeBoostM: Double = 0.0,
    val gpsAccuracyM: Float? = null,
    val altitudeSource: String = "SRTM 30 m",
    val demSource: String = "SRTM 30 m (offline)",
    val geoidOffsetM: Double = -92.0,
    val declinationDeg: Double = -1.6,
    val isTeleported: Boolean = false,
    val teleportName: String? = null,
    val hasRealGpsFix: Boolean = false,
) {
    val effectiveEyeM: Double get() = eyeM + altitudeBoostM
    val asLatLonHeight: LatLonHeight get() = LatLonHeight(latitude, longitude, effectiveEyeM)
    val latLon: LatLon get() = LatLon(latitude, longitude)
}

data class PoseFix(
    val headingDeg: Double = 202.0,
    val pitchDeg: Double = -6.0,
    val rollDeg: Double = 0.0,
    val basis: CameraBasis = basisFromPose(CameraPose(202.0, -6.0, 0.0, 52.0)),
    val accuracyDeg: Double = 3.0,
    val level: AccuracyLevel = AccuracyLevel.High,
    val sensorMode: SensorSourceMode = SensorSourceMode.ROTATION_VECTOR,
    val magneticFieldUt: Double? = null,
    val expectedFieldUt: Double? = 41.0,
    val magneticInterference: Boolean = false,
    val flatPhoneDetected: Boolean = false,
)

data class VisibleLandmark(
    val place: IndexedPlace,
    val distanceM: Double,
    val bearingDeg: Double,
    val apparentElevationDeg: Double,
    val isVisible: Boolean,
    val priorityScore: Double,
)

data class TargetFix(
    val place: IndexedPlace,
    val elevationM: Double,
    val los: LosResult?,
    val sightline3D: List<SightlineSample3D>,
)

data class MeasureFix(
    val hit: RaycastHit,
    val snappedPlace: IndexedPlace?,
    val title: String,
    val subtitle: String,
    val isHidden: Boolean = false,
    val occluderDistanceM: Double? = null,
)

data class PhotoIdState(
    val imageUri: String? = null,
    val bitmap: Bitmap? = null,
    val latitude: Double = Canon.ILLIKKAL_LAT,
    val longitude: Double = Canon.ILLIKKAL_LON,
    val elevationM: Double = Canon.ILLIKKAL_PUBLISHED_M,
    val headingDeg: Double = 202.0,
    val pitchDeg: Double = 0.0,
    val fovDeg: Double = 55.0,
    val panorama: PanoramaData? = null,
    val landmarks: List<VisibleLandmark> = emptyList(),
    val infoMessage: String = "Pick any landscape photo from your gallery to label its peaks!",
)

data class OfflineDownloadProgress(
    val active: Boolean = false,
    val label: String = "",
    val done: Int = 0,
    val total: Int = 0,
)

data class UiState(
    val route: Route = Route.Camera,
    val sheet: Sheet = Sheet.None,
    val settings: UserSettings = UserSettings(),
    val observer: ObserverFix = ObserverFix(),
    val pose: PoseFix = PoseFix(),
    val panorama: PanoramaData? = null,
    val celestial: DayCelestialSummary? = null,
    val timeOffsetMinutes: Int = 0,
    val dateOffsetDays: Int = 0,
    val target: TargetFix? = null,
    val visibleLandmarks: List<VisibleLandmark> = emptyList(),
    val measure: MeasureFix? = null,
    val homePin: PinEntity? = null,
    val pins: List<PinEntity> = emptyList(),
    val recents: List<RecentEntity> = emptyList(),
    val offlineRegions: List<OfflineRegionEntity> = emptyList(),
    val catalogCount: Int = 0,
    // Camera & interactive modes
    val showCamera: Boolean = true,
    val hasCameraPermission: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val demoMode: Boolean = false,
    val backdropAsset: String = "bg_rock_85.jpg",
    val touchPanMode: Boolean = false,
    val gyroHold: Boolean = false,
    val telescopeMode: Boolean = false,
    val horizonAlignMode: Boolean = false,
    val pendingAlignHeadingDelta: Double = 0.0,
    val pendingAlignPitchDelta: Double = 0.0,
    val viewportW: Float = 1080f,
    val viewportH: Float = 2400f,
    val zoomRatio: Double = 1.0,
    val minZoom: Double = 1.0,
    val maxZoom: Double = 8.0,
    val horizontalFovDeg: Double = 52.0,
    // Search
    val searchQuery: String = "",
    val searchFilter: SearchFilter = SearchFilter.All,
    val searchResults: List<SearchHit> = emptyList(),
    val onlineResults: List<IndexedPlace> = emptyList(),
    val googleResults: List<GoogleSuggestion> = emptyList(),
    val isSearchingOnline: Boolean = false,
    // Photo Peak ID
    val photoId: PhotoIdState = PhotoIdState(),
    // Airplane Window Mode
    val flight: FlightState = FlightState(),
    // Auto-updater & Offline downloads
    val updateState: UpdateState = UpdateState.Idle,
    val offlineDownload: OfflineDownloadProgress = OfflineDownloadProgress(),
    val bannerMessage: String? = null,
)

class SightlineViewModel(application: Application) : AndroidViewModel(application) {
    private val appCtx: Context = application.applicationContext
    private val db = SightlineDb.get(appCtx)
    private val settingsStore = SettingsStore(appCtx)
    private val catalogLoader = PlaceCatalog(appCtx)
    private val network = SightlineNetwork(appCtx)
    val updater = AppUpdater(appCtx, network.client)
    private val haptics = HapticGuide(appCtx)

    private val _state = MutableStateFlow(UiState(settings = settingsStore.load()))
    val state: StateFlow<UiState> = _state.asStateFlow()

    @Volatile private var demSet: DemSet = DemSet()
    @Volatile private var demReady: Boolean = false
    @Volatile private var catalogPlaces: List<IndexedPlace> = emptyList()

    private var lastGpsLocation: LocationSample? = null
    private var baroRefHpa: Float? = null
    private var baroRefGroundM: Double? = null
    private var baroRefLatLon: LatLon? = null
    private var lastPanoramaCenter: LatLonHeight? = null
    private var lastAutoGlobalFetchCenter: LatLon? = null

    private var basePortraitFovDeg: Double = 52.0
    private var cameraFovProvided: Boolean = false
    private var lastMeasuredCameraFovDeg: Double? = null

    private var panoramaJob: Job? = null
    private var searchJob: Job? = null
    private var losJob: Job? = null
    private var bannerJob: Job? = null
    private var celestialJob: Job? = null
    private var flightCalcJob: Job? = null
    private var lastSeatAdviceKey: String = ""
    private val autoSummitHandledIds = ConcurrentHashMap.newKeySet<Long>()
    @Volatile var pendingInstallAfterPermission: Boolean = false

    private val orientationController = OrientationController(appCtx) { sample ->
        onOrientationSample(sample)
    }

    private val locationController = LocationController(appCtx) { sample ->
        onLocationSample(sample)
    }

    private fun tapHaptic() {
        if (_state.value.settings.hapticsEnabled) haptics.tap()
    }

    init {
        val loaded = _state.value.settings
        orientationController.setCalibrationOffsets(loaded.headingOffsetDeg, loaded.pitchOffsetDeg)

        // Observe Room tables
        viewModelScope.launch {
            db.pinDao().observeAll().collect { pins ->
                val home = pins.firstOrNull { it.isHome }
                _state.update { it.copy(pins = pins, homePin = home) }
                rebuildVisibleLandmarks()
                refreshSearchLocal()
            }
        }
        viewModelScope.launch {
            db.recentDao().observeRecents().collect { recents ->
                _state.update { it.copy(recents = recents) }
            }
        }
        viewModelScope.launch {
            db.offlineRegionDao().observeAll().collect { regions ->
                _state.update { it.copy(offlineRegions = regions) }
            }
        }

        // Load bundled SLDEM, cached Terrarium DEM tiles, OSM places, and seed default Home pin if DB empty
        viewModelScope.launch(Dispatchers.IO) {
            val bundledDem = runCatching {
                appCtx.assets.open("dem/central_kerala.sldem").use { DemSet.fromSldemStream(it) }
            }.getOrElse { DemSet() }
            demSet = bundledDem
            network.hydrateCachedTerrariumTiles(demSet)

            catalogPlaces = catalogLoader.loadBundled(demSet)
            demReady = true
            _state.update { it.copy(catalogCount = catalogPlaces.size) }

            // Seed Pezhathamavu Home pin only if user has no pins yet (first launch!)
            if (db.pinDao().getAll().isEmpty()) {
                val homeElev = demSet.sample(Canon.HOME_LAT, Canon.HOME_LON) ?: Canon.HOME_ELEVATION_M
                db.pinDao().upsert(
                    PinEntity(
                        name = "Pezhathamavu",
                        subtitle = "Home · Kanjirappally, Kottayam",
                        latitude = Canon.HOME_LAT,
                        longitude = Canon.HOME_LON,
                        elevationM = homeElev,
                        kind = PlaceKind.HOME.name,
                        isFavorite = true,
                        isHome = true,
                    )
                )
            }

            // Re-apply observer with loaded DEM while preserving any cold-start GPS, teleport, demo, or flight state!
            val cur = _state.value
            if (cur.flight.active) {
                refreshFlightCalculations()
            } else {
                val obs = cur.observer
                val gps = if (!obs.isTeleported && !cur.demoMode) lastGpsLocation else null
                val lat = gps?.latitude ?: obs.latitude
                val lon = gps?.longitude ?: obs.longitude
                applyObserverCoordinates(
                    lat = lat,
                    lon = lon,
                    gpsSample = gps,
                    teleportName = obs.teleportName,
                    forcePanorama = true,
                )
            }

            // Auto-check for GitHub Release updates on launch (throttled to 12 hours)
            val s = _state.value.settings
            if (s.autoCheckUpdates && System.currentTimeMillis() - s.lastUpdateCheckMs > 12 * 3_600_000L) {
                checkForAppUpdate(silentIfUpToDate = true)
            }
        }
    }

    fun onPermissionsUpdated(cameraGranted: Boolean, locationGranted: Boolean) {
        _state.update {
            it.copy(
                hasCameraPermission = cameraGranted,
                hasLocationPermission = locationGranted,
                showCamera = cameraGranted && !it.demoMode,
            )
        }
        if (locationGranted) locationController.start()
    }

    fun startSensors() {
        orientationController.start()
        if (_state.value.hasLocationPermission) locationController.start()
        if (!orientationController.hasCompassSensors) {
            _state.update { it.copy(touchPanMode = true) }
        }
    }

    fun stopSensors() {
        orientationController.stop()
        locationController.stop()
    }

    fun setDisplayRotation(degrees: Int) {
        orientationController.displayRotationDeg = degrees
    }

    fun onLiveCameraActiveChanged(active: Boolean) {
        if (!active) {
            cameraFovProvided = false
        }
    }

    fun setViewport(width: Float, height: Float) {
        if (width <= 1f || height <= 1f) return
        _state.update { cur ->
            val fov = if (cameraFovProvided) {
                cur.horizontalFovDeg
            } else {
                zoomedHorizontalFovDeg(screenHorizontalFovDeg(basePortraitFovDeg, width, height), cur.zoomRatio)
            }
            cur.copy(
                viewportW = width,
                viewportH = height,
                horizontalFovDeg = fov,
                pose = cur.pose.copy(basis = cur.pose.basis.copy(horizontalFovDeg = fov)),
            )
        }
    }

    fun onCameraFovMeasured(displayedHorizontalFovDeg: Double) {
        if (!displayedHorizontalFovDeg.isFinite() || displayedHorizontalFovDeg !in 4.0..150.0) return
        cameraFovProvided = true
        lastMeasuredCameraFovDeg = displayedHorizontalFovDeg
        _state.update { cur ->
            cur.copy(
                horizontalFovDeg = displayedHorizontalFovDeg,
                pose = cur.pose.copy(basis = cur.pose.basis.copy(horizontalFovDeg = displayedHorizontalFovDeg)),
            )
        }
    }

    fun setZoomRange(minZoom: Double, maxZoom: Double) {
        val lo = minZoom.coerceIn(0.4, 1.0)
        val hi = maxZoom.coerceIn(lo, 20.0)
        _state.update { it.copy(minZoom = lo, maxZoom = hi, zoomRatio = it.zoomRatio.coerceIn(lo, hi)) }
    }

    fun setZoom(ratio: Double) {
        _state.update { cur ->
            val clamped = ratio.coerceIn(cur.minZoom, cur.maxZoom.coerceAtLeast(cur.minZoom))
            val fov = if (cameraFovProvided) {
                // CameraX update callback will refresh exact cropped FOV; apply immediate ratio estimate
                zoomedHorizontalFovDeg(cur.horizontalFovDeg, clamped / cur.zoomRatio.coerceAtLeast(0.3))
            } else {
                zoomedHorizontalFovDeg(screenHorizontalFovDeg(basePortraitFovDeg, cur.viewportW, cur.viewportH), clamped)
            }
            cur.copy(
                zoomRatio = clamped,
                horizontalFovDeg = fov,
                pose = cur.pose.copy(basis = cur.pose.basis.copy(horizontalFovDeg = fov)),
            )
        }
    }

    fun pinchZoomBy(factor: Double) {
        if (!factor.isFinite() || factor <= 0.0 || abs(factor - 1.0) < 0.002) return
        setZoom(_state.value.zoomRatio * factor)
    }

    fun toggleTelescopeMode() {
        val enabling = !_state.value.telescopeMode
        _state.update { it.copy(telescopeMode = enabling) }
        if (enabling && _state.value.zoomRatio < 2.5) {
            setZoom(minOf(3.0, _state.value.maxZoom))
        } else if (!enabling && _state.value.zoomRatio > 1.5) {
            setZoom(1.0)
        }
        tapHaptic()
    }

    fun toggleTouchPanMode(enabled: Boolean? = null) {
        val cur = _state.value
        if (cur.demoMode) {
            showBanner("Demo Mode uses Touch-Pan — tap Live to use sensors")
            return
        }
        val next = enabled ?: !cur.touchPanMode
        if (!next && !orientationController.hasCompassSensors) {
            showBanner("No compass sensor detected — staying in Touch-Pan mode")
            return
        }
        _state.update { it.copy(touchPanMode = next) }
        showBanner(if (next) "Touch-Pan active — drag anywhere to look 360°" else "Live Compass AR active")
    }

    fun panManually(deltaHeadingDeg: Double, deltaPitchDeg: Double) {
        _state.update { cur ->
            val newHeading = wrap360(cur.pose.headingDeg + deltaHeadingDeg)
            val newPitch = (cur.pose.pitchDeg + deltaPitchDeg).coerceIn(-65.0, 75.0)
            val basis = basisFromPose(CameraPose(newHeading, newPitch, 0.0, cur.horizontalFovDeg))
            cur.copy(
                pose = cur.pose.copy(
                    headingDeg = newHeading,
                    pitchDeg = newPitch,
                    rollDeg = 0.0,
                    basis = basis,
                )
            )
        }
    }

    /** PeakLens-style interactive Drag-to-Align Skyline Calibration! */
    fun startHorizonAlignCalibration() {
        _state.update {
            it.copy(
                sheet = Sheet.None,
                horizonAlignMode = true,
                pendingAlignHeadingDelta = 0.0,
                pendingAlignPitchDelta = 0.0,
            )
        }
        showBanner("Drag the mountain skyline to match the real ridges, then tap Lock!")
    }

    fun nudgeHorizonAlign(deltaHeadingDeg: Double, deltaPitchDeg: Double) {
        _state.update { cur ->
            val nh = (cur.pendingAlignHeadingDelta + deltaHeadingDeg).coerceIn(-45.0, 45.0)
            val np = (cur.pendingAlignPitchDelta + deltaPitchDeg).coerceIn(-18.0, 18.0)
            val updatedPose = if (cur.touchPanMode || cur.demoMode) {
                val h = wrap360(cur.pose.headingDeg + deltaHeadingDeg)
                val p = (cur.pose.pitchDeg + deltaPitchDeg).coerceIn(-85.0, 85.0)
                cur.pose.copy(
                    headingDeg = h,
                    pitchDeg = p,
                    basis = basisFromPose(CameraPose(h, p, cur.pose.rollDeg, cur.horizontalFovDeg)),
                )
            } else cur.pose
            cur.copy(pendingAlignHeadingDelta = nh, pendingAlignPitchDelta = np, pose = updatedPose)
        }
    }

    fun commitHorizonAlign() {
        val cur = _state.value
        val newHeadingOff = signedDeltaDegrees(0.0, cur.settings.headingOffsetDeg + cur.pendingAlignHeadingDelta)
        val newPitchOff = (cur.settings.pitchOffsetDeg + cur.pendingAlignPitchDelta).coerceIn(-20.0, 20.0)
        val note = String.format(Locale.US, "Skyline locked (%+.1f° az, %+.1f° el)", newHeadingOff, newPitchOff)
        updateSettings {
            it.copy(headingOffsetDeg = newHeadingOff, pitchOffsetDeg = newPitchOff, calibrationNote = note)
        }
        orientationController.setCalibrationOffsets(newHeadingOff, newPitchOff)
        _state.update {
            it.copy(horizonAlignMode = false, pendingAlignHeadingDelta = 0.0, pendingAlignPitchDelta = 0.0)
        }
        tapHaptic()
        showBanner(note)
    }

    fun cancelHorizonAlign() {
        _state.update { cur ->
            val revertedPose = if (cur.touchPanMode || cur.demoMode) {
                val h = wrap360(cur.pose.headingDeg - cur.pendingAlignHeadingDelta)
                val p = (cur.pose.pitchDeg - cur.pendingAlignPitchDelta).coerceIn(-85.0, 85.0)
                cur.pose.copy(
                    headingDeg = h,
                    pitchDeg = p,
                    basis = basisFromPose(CameraPose(h, p, cur.pose.rollDeg, cur.horizontalFovDeg)),
                )
            } else cur.pose
            cur.copy(horizonAlignMode = false, pendingAlignHeadingDelta = 0.0, pendingAlignPitchDelta = 0.0, pose = revertedPose)
        }
    }

    fun alignCompassWithSun() {
        // Always calibrate against REAL-TIME Sun position (never scrubbed time-travel sun!)
        val obs = _state.value.observer
        val sun = Ephemeris.sunPosition(obs.latitude, obs.longitude, System.currentTimeMillis())
        if (sun.elevationDeg < -3.0) {
            showBanner("The Sun is below the horizon right now — try Moon or Skyline lock!")
            return
        }
        val delta = signedDeltaDegrees(_state.value.pose.headingDeg, sun.azimuthDeg)
        val newOff = signedDeltaDegrees(0.0, _state.value.settings.headingOffsetDeg + delta)
        val note = String.format(Locale.US, "Aligned with Sun (%+.1f°)", newOff)
        updateSettings { it.copy(headingOffsetDeg = newOff, calibrationNote = note) }
        orientationController.setCalibrationOffsets(newOff, _state.value.settings.pitchOffsetDeg)
        _state.update { it.copy(sheet = Sheet.None) }
        tapHaptic()
        showBanner("Compass locked to Sun!")
    }

    fun alignCompassWithMoon() {
        // Always calibrate against REAL-TIME Moon position!
        val obs = _state.value.observer
        val moon = Ephemeris.moonPosition(obs.latitude, obs.longitude, System.currentTimeMillis())
        if (moon.elevationDeg < -2.0) {
            showBanner("The Moon is below the horizon right now.")
            return
        }
        val delta = signedDeltaDegrees(_state.value.pose.headingDeg, moon.azimuthDeg)
        val newOff = signedDeltaDegrees(0.0, _state.value.settings.headingOffsetDeg + delta)
        val note = String.format(Locale.US, "Aligned with Moon (%+.1f°)", newOff)
        updateSettings { it.copy(headingOffsetDeg = newOff, calibrationNote = note) }
        orientationController.setCalibrationOffsets(newOff, _state.value.settings.pitchOffsetDeg)
        _state.update { it.copy(sheet = Sheet.None) }
        tapHaptic()
        showBanner("Compass locked to Moon!")
    }

    fun alignCompassWithKnownPeak(place: IndexedPlace) {
        val geo = inverseGeodesic(_state.value.observer.latLon, LatLon(place.latitude, place.longitude))
        val delta = signedDeltaDegrees(_state.value.pose.headingDeg, geo.bearingDeg)
        val newOff = signedDeltaDegrees(0.0, _state.value.settings.headingOffsetDeg + delta)
        val note = String.format(Locale.US, "Aligned with %s (%+.1f°)", place.name, newOff)
        updateSettings { it.copy(headingOffsetDeg = newOff, calibrationNote = note) }
        orientationController.setCalibrationOffsets(newOff, _state.value.settings.pitchOffsetDeg)
        _state.update { it.copy(sheet = Sheet.None) }
        tapHaptic()
        showBanner("Compass locked to ${place.name}!")
    }

    fun clearCalibration() {
        updateSettings {
            it.copy(headingOffsetDeg = 0.0, pitchOffsetDeg = 0.0, calibrationNote = "No heading correction yet.")
        }
        orientationController.setCalibrationOffsets(0.0, 0.0)
        setGyroHold(false)
        showBanner("Compass calibration cleared")
    }

    fun setGyroHold(enabled: Boolean) {
        if (enabled && !orientationController.hasGyroscope) {
            showBanner("This device does not support 3D Gyro Hold.")
            return
        }
        orientationController.setGyroHold(enabled)
        _state.update { it.copy(gyroHold = enabled) }
        showBanner(if (enabled) "3D Gyro Hold active — immune to magnetic interference" else "Gyro Hold off")
    }

    private fun onOrientationSample(sample: OrientationSample) {
        val cur = _state.value
        if (cur.demoMode || cur.touchPanMode) return

        val fov = cur.horizontalFovDeg
        val adjustedHeading = wrap360(sample.headingDeg + if (cur.horizonAlignMode) cur.pendingAlignHeadingDelta else 0.0)
        val adjustedPitch = (sample.pitchDeg + if (cur.horizonAlignMode) cur.pendingAlignPitchDelta else 0.0).coerceIn(-89.0, 89.0)
        val adjustedBasis = if (cur.horizonAlignMode && (abs(cur.pendingAlignHeadingDelta) > 0.01 || abs(cur.pendingAlignPitchDelta) > 0.01)) {
            basisFromPose(CameraPose(adjustedHeading, adjustedPitch, sample.rollDeg, fov))
        } else {
            sample.basis.copy(horizontalFovDeg = fov)
        }

        val acc = sample.accuracyDeg ?: 10.0
        val level = when {
            sample.magneticInterference || acc > 10.0 || sample.status <= SensorManager.SENSOR_STATUS_ACCURACY_LOW -> AccuracyLevel.Low
            acc > 5.0 || sample.status == SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> AccuracyLevel.Medium
            else -> AccuracyLevel.High
        }

        // Always keep pose.headingDeg in True North so AR math, CompassTape ticks, turnGuidance,
        // and calibration stay 100% consistent! Magnetic North offset is applied only at display readout.
        _state.update {
            it.copy(
                pose = PoseFix(
                    headingDeg = adjustedHeading,
                    pitchDeg = adjustedPitch,
                    rollDeg = sample.rollDeg,
                    basis = adjustedBasis,
                    accuracyDeg = acc,
                    level = level,
                    sensorMode = sample.sensorMode,
                    magneticFieldUt = sample.magneticFieldUt,
                    expectedFieldUt = sample.expectedFieldUt,
                    magneticInterference = sample.magneticInterference,
                    flatPhoneDetected = sample.flatPhoneDetected,
                )
            )
        }

        // Pitch- and azimuth-aware haptic homing when actively guiding to a target
        val target = cur.target
        if (target != null && cur.settings.hapticsEnabled && cur.route == Route.Camera && cur.sheet == Sheet.None) {
            val geo = inverseGeodesic(cur.observer.latLon, LatLon(target.place.latitude, target.place.longitude))
            val appEl = apparentElevationDeg(cur.observer.effectiveEyeM, target.elevationM, geo.distanceM)
            val hit = projectDirection(geo.bearingDeg, appEl, adjustedBasis, cur.viewportW, cur.viewportH, geo.distanceM)
            val delta = signedDeltaDegrees(adjustedHeading, geo.bearingDeg)
            haptics.updateGuidance(delta, hit.onScreen)
        }
    }

    private fun onLocationSample(sample: LocationSample) {
        lastGpsLocation = sample
        val cur = _state.value
        if (cur.flight.active && cur.flight.useLiveGps) {
            refreshFlightCalculations(liveSample = sample)
            return
        }
        if (cur.demoMode || cur.observer.isTeleported) return

        val moved = movedMeters(cur.observer.latitude, cur.observer.longitude, sample.latitude, sample.longitude)
        val firstFix = !cur.observer.hasRealGpsFix
        if (!firstFix && moved < 3.0 && sample.accuracyM != null && cur.observer.gpsAccuracyM != null &&
            abs(sample.accuracyM - cur.observer.gpsAccuracyM) < 2.0
        ) {
            return
        }

        applyObserverCoordinates(
            lat = sample.latitude,
            lon = sample.longitude,
            gpsSample = sample,
            teleportName = null,
            forcePanorama = firstFix || moved > 45.0,
        )

        // Peak Bagger auto-summit detection! If within 90 m of any saved peak pin, mark visited!
        checkAutoSummit(sample.latitude, sample.longitude)
    }

    private fun checkAutoSummit(lat: Double, lon: Double) {
        viewModelScope.launch(Dispatchers.IO) {
            val pins = _state.value.pins
            for (pin in pins) {
                if (!pin.visited && pin.kind == PlaceKind.PEAK.name && !autoSummitHandledIds.contains(pin.id)) {
                    val d = movedMeters(lat, lon, pin.latitude, pin.longitude)
                    if (d <= 90.0) {
                        autoSummitHandledIds.add(pin.id)
                        db.pinDao().setVisited(pin.id, true, System.currentTimeMillis())
                        showBanner("Summit reached! Logged ${pin.name} in Peak Bagger!")
                    }
                }
            }
        }
    }

    private fun applyObserverCoordinates(
        lat: Double,
        lon: Double,
        gpsSample: LocationSample?,
        teleportName: String?,
        forcePanorama: Boolean,
        resetBoost: Boolean = false,
    ) {
        val demGround = demSet.sample(lat, lon)
        val geoid = Canon.geoidUndulationM(lat, lon)
        val gpsMsl = gpsSample?.altitudeWgs84M?.let { Canon.wgs84ToMsl(it, lat, lon) }
        val baroHpa = orientationController.latestPressureHpa

        val (groundM, altSource) = when {
            demGround != null -> {
                // Fuse relative barometric height ONLY while stationary horizontally (< 18 m, e.g. balcony/tower)
                // and re-anchor whenever moving onto new terrain so hiking uphill is never double-counted!
                val baroDelta = if (baroHpa != null && teleportName == null) {
                    val refLatLon = baroRefLatLon
                    val refHpa = baroRefHpa
                    val movedHoriz = refLatLon?.let { movedMeters(it.latitude, it.longitude, lat, lon) } ?: Double.POSITIVE_INFINITY
                    if (refHpa != null && movedHoriz < 18.0) {
                        val d = barometricDeltaM(refHpa, baroHpa)
                        if (abs(d) < 30.0) d else {
                            baroRefHpa = baroHpa
                            baroRefGroundM = demGround
                            baroRefLatLon = LatLon(lat, lon)
                            0.0
                        }
                    } else {
                        baroRefHpa = baroHpa
                        baroRefGroundM = demGround
                        baroRefLatLon = LatLon(lat, lon)
                        0.0
                    }
                } else {
                    0.0
                }
                val label = if (abs(baroDelta) > 0.8) "SRTM + Baro" else "SRTM DEM"
                (demGround + baroDelta) to label
            }
            gpsMsl != null -> gpsMsl to "GPS (EGM96)"
            else -> 100.0 to "Estimated"
        }

        val decl = orientationController.updateGeomagneticModel(lat, lon, groundM.toFloat())
        val demLabel = demSet.sourceLabel(lat, lon)

        val prevBoost = if (resetBoost) 0.0 else _state.value.observer.altitudeBoostM
        val newObserver = ObserverFix(
            latitude = lat,
            longitude = lon,
            groundM = groundM,
            eyeM = groundM + Canon.EYE_HEIGHT_M,
            altitudeBoostM = prevBoost,
            gpsAccuracyM = gpsSample?.accuracyM ?: if (teleportName != null) null else _state.value.observer.gpsAccuracyM,
            altitudeSource = altSource,
            demSource = demLabel,
            geoidOffsetM = geoid,
            declinationDeg = decl,
            isTeleported = teleportName != null,
            teleportName = teleportName,
            hasRealGpsFix = gpsSample != null || _state.value.observer.hasRealGpsFix,
        )
        _state.update { it.copy(observer = newObserver) }

        // Only auto-fetch worldwide Terrarium + OSM AFTER bundled Kerala DEM finished loading!
        if (demReady && !demSet.covers(lat, lon) && _state.value.settings.autoFetchGlobalDem) {
            val lastFetch = lastAutoGlobalFetchCenter
            if (lastFetch == null || movedMeters(lastFetch.latitude, lastFetch.longitude, lat, lon) > 15_000.0) {
                lastAutoGlobalFetchCenter = LatLon(lat, lon)
                downloadOfflinePackForLocation(lat, lon, teleportName ?: "Current Area", radiusTiles = 1, silent = true)
            }
        }

        val lastCenter = lastPanoramaCenter
        val needsPano = forcePanorama ||
            lastCenter == null ||
            movedMeters(lastCenter.latitude, lastCenter.longitude, lat, lon) > 45.0 ||
            abs(lastCenter.elevationM - newObserver.effectiveEyeM) > 6.0

        if (needsPano) {
            recomputePanoramaAndDependents(newObserver)
        } else {
            refreshTargetLos()
            rebuildVisibleLandmarks()
        }
    }

    private fun recomputePanoramaAndDependents(observer: ObserverFix, debounceMs: Long = 0L) {
        lastPanoramaCenter = observer.asLatLonHeight
        panoramaJob?.cancel()
        panoramaJob = viewModelScope.launch(Dispatchers.Default) {
            if (debounceMs > 0L) delay(debounceMs)
            val pano = PanoramaEngine.compute(observer.asLatLonHeight, demSet)
            val celestial = Ephemeris.computeDaySummary(
                observer.latitude,
                observer.longitude,
                effectiveCelestialMillis(),
                pano,
            )
            _state.update { it.copy(panorama = pano, celestial = celestial) }
            rebuildVisibleLandmarks()
            refreshTargetLos()
        }
    }

    /** "Fly Like a Bird" vertical boost (0 m .. 4000 m above ground)! */
    fun setAltitudeBoost(boostMeters: Double) {
        val clamped = boostMeters.coerceIn(0.0, 4_000.0)
        val cur = _state.value
        val updated = cur.observer.copy(altitudeBoostM = clamped)
        val restoreCompass = clamped <= 1.0 && !updated.isTeleported && !cur.demoMode && orientationController.hasCompassSensors
        _state.update {
            it.copy(
                observer = updated,
                touchPanMode = if (restoreCompass) false else it.touchPanMode,
            )
        }
        recomputePanoramaAndDependents(updated, debounceMs = 65L)
    }

    /**
     * One-tap "Lift Over Ridge":
     * Adds the exact vertical altitude required to clear the blocking ridge, switches into the
     * immersive 3D PeakFinder world so you visually soar over the mountain, and aims straight at
     * the now-visible target!
     */
    fun liftOverBlockingRidge() {
        val cur = _state.value
        val needed = cur.target?.los?.requiredBoostToSeeM ?: 150.0
        val targetBoost = (cur.observer.altitudeBoostM + needed + 40.0).coerceIn(40.0, 4_000.0)
        val updatedObs = cur.observer.copy(altitudeBoostM = targetBoost)
        cameraFovProvided = false
        val fov = screenHorizontalFovDeg(54.0, cur.viewportW, cur.viewportH)

        // Aim 3D viewpoint directly toward the target so the user immediately sees over the ridge!
        val t = cur.target
        if (t != null) {
            val geo = inverseGeodesic(updatedObs.latLon, LatLon(t.place.latitude, t.place.longitude))
            val appEl = apparentElevationDeg(updatedObs.effectiveEyeM, t.elevationM, geo.distanceM).coerceIn(-35.0, 35.0)
            val basis = basisFromPose(CameraPose(geo.bearingDeg, appEl, 0.0, fov))
            _state.update {
                it.copy(
                    observer = updatedObs,
                    touchPanMode = true,
                    zoomRatio = 1.0,
                    telescopeMode = false,
                    flight = it.flight.copy(active = false),
                    horizontalFovDeg = fov,
                    pose = it.pose.copy(headingDeg = geo.bearingDeg, pitchDeg = appEl, rollDeg = 0.0, basis = basis),
                )
            }
        } else {
            _state.update {
                it.copy(
                    observer = updatedObs,
                    touchPanMode = true,
                    zoomRatio = 1.0,
                    telescopeMode = false,
                    flight = it.flight.copy(active = false),
                    horizontalFovDeg = fov,
                    pose = it.pose.copy(basis = it.pose.basis.copy(horizontalFovDeg = fov)),
                )
            }
        }
        recomputePanoramaAndDependents(updatedObs)
        tapHaptic()
        showBanner("Soared +${targetBoost.toInt()} m over the ridge — drag 360° or tap Live to return!")
    }

    /**
     * Virtual Teleport ("You are actually there!"):
     * Enters full 360° immersive 3D PeakFinder topographic world at (lat, lon), automatically
     * aiming toward your active target, Home, or the most scenic mountain skyline — no backyard
     * camera bleed-through! Drag with your finger or spin your phone with Gyro!
     */
    fun teleportTo(name: String, lat: Double, lon: Double) {
        val cur = _state.value
        val teleportLl = LatLon(lat, lon)
        if (cur.flight.active) {
            orientationController.setCalibrationOffsets(cur.settings.headingOffsetDeg, cur.settings.pitchOffsetDeg)
            orientationController.setGyroHold(false)
        }
        cameraFovProvided = false

        // If user teleported onto their currently selected target, clear target so "You're right here!" doesn't block the view
        val keepTarget = cur.target?.takeIf {
            movedMeters(lat, lon, it.place.latitude, it.place.longitude) > 80.0
        }

        // Auto-aim virtual camera toward active target, Home (if > 200m away), or nearest prominent peak!
        val aimTargetLl: LatLon? = keepTarget?.let { LatLon(it.place.latitude, it.place.longitude) }
            ?: cur.homePin?.takeIf { movedMeters(lat, lon, it.latitude, it.longitude) > 200.0 }
                ?.let { LatLon(it.latitude, it.longitude) }
            ?: mergedPlaces()
                .filter { it.kind == PlaceKind.PEAK && movedMeters(lat, lon, it.latitude, it.longitude) in 800.0..40_000.0 }
                .maxByOrNull { it.elevationM ?: 0.0 }
                ?.let { LatLon(it.latitude, it.longitude) }

        val initialHeading = aimTargetLl?.let { inverseGeodesic(teleportLl, it).bearingDeg } ?: cur.pose.headingDeg
        val initialPitch = -2.0
        val fov = screenHorizontalFovDeg(56.0, cur.viewportW, cur.viewportH)
        val newBasis = basisFromPose(CameraPose(initialHeading, initialPitch, 0.0, fov))

        _state.update {
            it.copy(
                route = Route.Camera,
                sheet = Sheet.None,
                demoMode = false,
                touchPanMode = true,
                zoomRatio = 1.0,
                telescopeMode = false,
                gyroHold = false,
                flight = it.flight.copy(active = false, nightFlightAntiGlare = false),
                target = keepTarget,
                horizontalFovDeg = fov,
                pose = it.pose.copy(
                    headingDeg = initialHeading,
                    pitchDeg = initialPitch,
                    rollDeg = 0.0,
                    basis = newBasis,
                ),
            )
        }
        applyObserverCoordinates(lat, lon, null, teleportName = name, forcePanorama = true, resetBoost = true)
        showBanner("Standing at $name · Drag 360° or tap Gyro to look around!")
    }

    fun returnToGpsLocation() {
        val cur = _state.value
        val gps = lastGpsLocation
        val wasFlightNight = cur.flight.nightFlightAntiGlare
        // Always restore saved user compass calibration offsets (in case exiting Flight Mode!)
        orientationController.setCalibrationOffsets(cur.settings.headingOffsetDeg, cur.settings.pitchOffsetDeg)
        orientationController.setGyroHold(false)
        val restoredFov = lastMeasuredCameraFovDeg ?: screenHorizontalFovDeg(basePortraitFovDeg, cur.viewportW, cur.viewportH)
        _state.update {
            it.copy(
                demoMode = false,
                touchPanMode = !orientationController.hasCompassSensors,
                showCamera = it.hasCameraPermission,
                zoomRatio = 1.0,
                telescopeMode = false,
                gyroHold = false,
                flight = it.flight.copy(active = false, nightFlightAntiGlare = false),
                horizontalFovDeg = restoredFov,
                pose = it.pose.copy(basis = it.pose.basis.copy(horizontalFovDeg = restoredFov)),
                observer = it.observer.copy(altitudeBoostM = 0.0, isTeleported = false, teleportName = null),
            )
        }
        if (wasFlightNight) {
            updateSettings { it.copy(displayMode = DisplayMode.STANDARD) }
        }
        if (gps != null) {
            applyObserverCoordinates(gps.latitude, gps.longitude, gps, teleportName = null, forcePanorama = true, resetBoost = true)
        } else {
            applyObserverCoordinates(Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON, null, teleportName = null, forcePanorama = true, resetBoost = true)
        }
        showBanner("Back to live GPS camera")
    }

    /** One-tap "Find Home" — Antony's core Sightline use case! */
    fun aimAtHome() {
        val home = _state.value.homePin
        if (home != null) {
            selectTarget(home.toIndexedPlace())
        } else {
            val fallback = IndexedPlace(
                id = "canon-home",
                name = "Pezhathamavu",
                subtitle = "Home · Kanjirappally, Kottayam",
                latitude = Canon.HOME_LAT,
                longitude = Canon.HOME_LON,
                elevationM = Canon.HOME_ELEVATION_M,
                kind = PlaceKind.HOME,
                isFavorite = true,
                isHome = true,
            )
            selectTarget(fallback)
        }
    }

    fun selectPin(pin: PinEntity) = selectTarget(pin.toIndexedPlace())

    fun selectTarget(place: IndexedPlace) {
        haptics.reset()
        _state.update {
            it.copy(
                route = Route.Camera,
                sheet = Sheet.None,
                measure = null,
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            db.recentDao().upsert(
                RecentEntity(
                    key = place.id,
                    name = place.name,
                    subtitle = place.subtitle,
                    latitude = place.latitude,
                    longitude = place.longitude,
                    elevationM = place.elevationM,
                    kind = place.kind.name,
                    usedAtMs = System.currentTimeMillis(),
                )
            )
        }
        // Keep place.elevationM null when DEM isn't loaded yet so refreshTargetLos re-samples once DEM loads!
        val knownElev = place.elevationM?.takeIf { it.isFinite() } ?: demSet.sample(place.latitude, place.longitude)
        val displayElev = knownElev ?: _state.value.observer.groundM
        val storedPlace = if (knownElev != null) place.copy(elevationM = knownElev) else place
        _state.update { it.copy(target = TargetFix(storedPlace, displayElev, null, emptyList())) }
        refreshTargetLos()
        tapHaptic()
    }

    fun clearTarget() {
        haptics.reset()
        _state.update { it.copy(target = null) }
    }

    private fun refreshTargetLos() {
        val target = _state.value.target ?: return
        val observer = _state.value.observer
        losJob?.cancel()
        losJob = viewModelScope.launch(Dispatchers.Default) {
            val sampledElev = target.place.elevationM?.takeIf { it.isFinite() } ?: demSet.sample(target.place.latitude, target.place.longitude)
            val tElev = sampledElev ?: target.elevationM
            val targetLlh = LatLonHeight(target.place.latitude, target.place.longitude, tElev)
            val los = analyzeLos(observer.asLatLonHeight, targetLlh, demSet)
            val samples3D = sample3dSightline(observer.asLatLonHeight, targetLlh, los)
            _state.update { cur ->
                if (cur.target?.place?.id == target.place.id) {
                    val updatedPlace = if (sampledElev != null && cur.target.place.elevationM == null) {
                        cur.target.place.copy(elevationM = sampledElev)
                    } else cur.target.place
                    cur.copy(target = cur.target.copy(place = updatedPlace, elevationM = tElev, los = los, sightline3D = samples3D))
                } else cur
            }
        }
    }

    private fun rebuildVisibleLandmarks() {
        val cur = _state.value
        if (cur.flight.active) return // Flight Mode manages its own 400 km aerial window landmarks
        val observer = cur.observer
        val pano = cur.panorama
        val allPlaces = mergedPlaces()
        val list = ArrayList<VisibleLandmark>(allPlaces.size)

        for (p in allPlaces) {
            val geo = inverseGeodesic(observer.latLon, LatLon(p.latitude, p.longitude))
            if (geo.distanceM < 30.0 || geo.distanceM > 140_000.0) continue
            val elev = p.elevationM?.takeIf { it.isFinite() } ?: demSet.sample(p.latitude, p.longitude) ?: observer.groundM
            val appElev = apparentElevationDeg(observer.effectiveEyeM, elev, geo.distanceM)
            val visible = pano?.isLikelyVisible(geo.bearingDeg, appElev, geo.distanceM) ?: true

            val kindWeight = when (p.kind) {
                PlaceKind.HOME -> 1000.0
                PlaceKind.PIN -> 520.0
                PlaceKind.PEAK -> 360.0 + (elev * 0.12) + (p.prominenceM ?: 0.0) * 0.5
                PlaceKind.VIEWPOINT -> 260.0
                PlaceKind.WATER -> 220.0
                PlaceKind.PLACE -> 180.0
            }
            val score = kindWeight + (if (p.isFavorite) 150.0 else 0.0) + (if (visible) 80.0 else -60.0) - (geo.distanceM / 1200.0)
            list += VisibleLandmark(
                place = p.copy(elevationM = elev),
                distanceM = geo.distanceM,
                bearingDeg = geo.bearingDeg,
                apparentElevationDeg = appElev,
                isVisible = visible,
                priorityScore = score,
            )
        }
        list.sortByDescending { it.priorityScore }
        _state.update { it.copy(visibleLandmarks = list) }
    }

    /** Fixed Tap-to-Inspect raycaster with smart nearest-peak snapping & real LOS occlusion! */
    fun inspectAtScreenPoint(xPx: Float, yPx: Float) {
        val cur = _state.value
        if (cur.horizonAlignMode) return
        val (bearing, elevation) = unproject(xPx, yPx, cur.viewportW, cur.viewportH, cur.pose.basis)
        viewModelScope.launch(Dispatchers.Default) {
            // Check if user tapped directly on a known visible peak/pin within 2.6° angular tolerance
            val snapped = cur.visibleLandmarks
                .filter { it.isVisible || it.place.isHome || it.place.kind == PlaceKind.PIN }
                .minByOrNull { lm ->
                    val dAz = abs(signedDeltaDegrees(bearing, lm.bearingDeg))
                    val dEl = abs(elevation - lm.apparentElevationDeg)
                    if (dAz < 2.6 && dEl < 2.8) dAz * dAz + dEl * dEl else Double.MAX_VALUE
                }?.takeIf { lm ->
                    abs(signedDeltaDegrees(bearing, lm.bearingDeg)) < 2.6 &&
                        abs(elevation - lm.apparentElevationDeg) < 2.8
                }

            val hit = raycastTerrain(cur.observer.asLatLonHeight, bearing, elevation, demSet)
            if (hit == null && snapped == null) {
                showBanner("Pointed at open sky — tap on a mountain ridge or ground!")
                return@launch
            }

            val finalHit: RaycastHit
            val isHidden: Boolean
            val occluderDist: Double?
            if (hit != null) {
                finalHit = hit
                val los = analyzeLos(cur.observer.asLatLonHeight, hit.point, demSet, samples = 80)
                isHidden = los.isHidden
                occluderDist = los.occluderDistanceM
            } else {
                val p = snapped!!.place
                val e = p.elevationM ?: cur.observer.groundM
                val llh = LatLonHeight(p.latitude, p.longitude, e)
                val los = analyzeLos(cur.observer.asLatLonHeight, llh, demSet, samples = 80)
                isHidden = los.isHidden
                occluderDist = los.occluderDistanceM
                finalHit = RaycastHit(
                    point = llh,
                    distanceM = snapped.distanceM,
                    bearingDeg = snapped.bearingDeg,
                    elevationDeg = snapped.apparentElevationDeg,
                    heightAboveObserverM = e - cur.observer.effectiveEyeM,
                    distanceUncertaintyM = snapped.distanceM * 0.02,
                    slopePct = 0,
                    profile = los.profile,
                )
            }

            // Also snap to any catalog place within 450 m of the raycast ground hit
            val nearHitPlace = snapped?.place ?: mergedPlaces()
                .minByOrNull { movedMeters(finalHit.point.latitude, finalHit.point.longitude, it.latitude, it.longitude) }
                ?.takeIf { movedMeters(finalHit.point.latitude, finalHit.point.longitude, it.latitude, it.longitude) < 450.0 }

            val title = nearHitPlace?.name ?: "Ground Point"
            val subtitle = nearHitPlace?.subtitle
                ?: "${formatLatLon(finalHit.point.latitude, finalHit.point.longitude, 4)} · Slope ${finalHit.slopePct}%"

            _state.update {
                it.copy(
                    measure = MeasureFix(finalHit, nearHitPlace, title, subtitle, isHidden, occluderDist),
                    sheet = Sheet.Measure,
                )
            }
            tapHaptic()
        }
    }

    fun clearMeasure() {
        _state.update { it.copy(measure = null, sheet = if (it.sheet == Sheet.Measure) Sheet.None else it.sheet) }
    }

    // --- Pins, Home & Peak Bagger ---

    fun savePin(
        name: String,
        subtitle: String,
        lat: Double,
        lon: Double,
        elevationM: Double? = null,
        kind: PlaceKind = PlaceKind.PIN,
        makeHome: Boolean = false,
        selectAfter: Boolean = false,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val elev = elevationM?.takeIf { it.isFinite() } ?: demSet.sample(lat, lon)
            val entity = PinEntity(
                name = name.trim().ifBlank { "Saved Pin" },
                subtitle = subtitle.ifBlank { if (makeHome) "Home" else "Saved Pin" },
                latitude = lat,
                longitude = lon,
                elevationM = elev,
                kind = if (makeHome) PlaceKind.HOME.name else kind.name,
                isFavorite = true,
                isHome = makeHome,
            )
            val id = if (makeHome) db.pinDao().upsertAsHomeAtomic(entity) else db.pinDao().upsert(entity)
            showBanner(if (makeHome) "Saved ${entity.name} as Home!" else "Saved pin: ${entity.name}")
            if (selectAfter) {
                selectTarget(
                    IndexedPlace(
                        id = "pin-$id",
                        name = entity.name,
                        subtitle = entity.subtitle,
                        latitude = lat,
                        longitude = lon,
                        elevationM = elev,
                        kind = if (makeHome) PlaceKind.HOME else kind,
                        isFavorite = true,
                        isHome = makeHome,
                    )
                )
            }
        }
    }

    fun saveCurrentSpotAsPin(name: String = "My Viewpoint", makeHome: Boolean = false) {
        val obs = _state.value.observer
        val sub = if (makeHome) "Home · saved from GPS" else formatLatLon(obs.latitude, obs.longitude, 4)
        savePin(name, sub, obs.latitude, obs.longitude, obs.groundM, if (makeHome) PlaceKind.HOME else PlaceKind.VIEWPOINT, makeHome)
    }

    fun setPinAsHome(pin: PinEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            db.pinDao().setHomeAtomic(pin.id)
            showBanner("${pin.name} is now set as Home!")
        }
    }

    fun togglePinVisited(pin: PinEntity) {
        autoSummitHandledIds.add(pin.id)
        viewModelScope.launch(Dispatchers.IO) {
            val next = !pin.visited
            db.pinDao().setVisited(pin.id, next, if (next) System.currentTimeMillis() else null)
        }
    }

    fun deletePin(pin: PinEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            db.pinDao().deleteById(pin.id)
            showBanner("Removed ${pin.name}")
        }
    }

    fun toggleTargetFavorite() {
        val target = _state.value.target?.place ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val existing = _state.value.pins.firstOrNull {
                "pin-${it.id}" == target.id || movedMeters(it.latitude, it.longitude, target.latitude, target.longitude) < 80.0
            }
            if (existing != null) {
                if (existing.isHome) {
                    showBanner("${existing.name} is your Home pin (always saved)")
                } else if (existing.isFavorite && !existing.visited) {
                    db.pinDao().deleteById(existing.id)
                    showBanner("Removed ${target.name} from Favorites")
                } else {
                    db.pinDao().setFavorite(existing.id, !existing.isFavorite)
                    showBanner(if (!existing.isFavorite) "Added ${target.name} to Favorites" else "Removed from Favorites")
                }
            } else {
                savePin(target.name, target.subtitle, target.latitude, target.longitude, target.elevationM, target.kind)
            }
        }
    }

    // --- Search (Offline Fuzzy + Online Nominatim + Optional Google Places + Shared Links) ---

    fun onSearchQueryChange(query: String) {
        _state.update { it.copy(searchQuery = query) }
        refreshSearchLocal()

        // Check if query is directly a coordinate or Google Maps URL (including short maps.app.goo.gl links!)
        val parsed = ShareParser.parse(query)
        if (parsed != null && parsed.latitude != null && parsed.longitude != null) {
            searchJob?.cancel()
            val coordPlace = IndexedPlace(
                id = "coord-${parsed.latitude}-${parsed.longitude}",
                name = parsed.label ?: formatLatLon(parsed.latitude, parsed.longitude, 5),
                subtitle = "Coordinates / Link",
                latitude = parsed.latitude,
                longitude = parsed.longitude,
                elevationM = demSet.sample(parsed.latitude, parsed.longitude),
                kind = PlaceKind.PIN,
                source = "coords",
            )
            _state.update {
                it.copy(onlineResults = listOf(coordPlace), googleResults = emptyList(), isSearchingOnline = false)
            }
            return
        }

        if (parsed?.shortUrlToResolve != null) {
            searchJob?.cancel()
            searchJob = viewModelScope.launch {
                _state.update { it.copy(isSearchingOnline = true, googleResults = emptyList()) }
                val resolved = network.resolveRedirectUrl(parsed.shortUrlToResolve)
                val second = ShareParser.parse(resolved)
                if (second?.latitude != null && second.longitude != null) {
                    val linkPlace = IndexedPlace(
                        id = "link-${second.latitude}-${second.longitude}",
                        name = second.label ?: parsed.label ?: "Shared Map Link",
                        subtitle = formatLatLon(second.latitude, second.longitude, 5),
                        latitude = second.latitude,
                        longitude = second.longitude,
                        elevationM = demSet.sample(second.latitude, second.longitude),
                        kind = PlaceKind.PIN,
                        source = "share",
                    )
                    _state.update { it.copy(onlineResults = listOf(linkPlace), isSearchingOnline = false) }
                } else {
                    _state.update { it.copy(onlineResults = emptyList(), isSearchingOnline = false) }
                }
            }
            return
        }

        searchJob?.cancel()
        if (query.trim().length < 2) {
            _state.update { it.copy(onlineResults = emptyList(), googleResults = emptyList(), isSearchingOnline = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(650)
            _state.update { it.copy(isSearchingOnline = true) }
            val obs = _state.value.observer
            val nom = network.searchNominatim(query, obs.latitude, obs.longitude)
            val key = _state.value.settings.googlePlacesApiKey
            val goog = if (key.isNotBlank()) {
                network.searchGooglePlaces(key, query, obs.latitude, obs.longitude)
            } else emptyList()
            _state.update {
                it.copy(onlineResults = nom, googleResults = goog, isSearchingOnline = false)
            }
        }
    }

    fun setSearchFilter(filter: SearchFilter) {
        _state.update { it.copy(searchFilter = filter) }
        refreshSearchLocal()
    }

    private fun refreshSearchLocal() {
        val cur = _state.value
        val filtered = mergedPlaces().filter { p ->
            when (cur.searchFilter) {
                SearchFilter.All -> true
                SearchFilter.Peaks -> p.kind == PlaceKind.PEAK || p.kind == PlaceKind.VIEWPOINT
                SearchFilter.Places -> p.kind == PlaceKind.PLACE || p.kind == PlaceKind.WATER
                SearchFilter.MyPins -> p.isHome || p.isFavorite || p.kind == PlaceKind.PIN
            }
        }
        val hits = FuzzySearch.search(cur.searchQuery, filtered, cur.observer.latLon)
        _state.update { it.copy(searchResults = hits) }
    }

    fun selectGoogleSuggestion(suggestion: GoogleSuggestion) {
        val key = _state.value.settings.googlePlacesApiKey
        viewModelScope.launch {
            val place = network.fetchGooglePlaceDetails(key, suggestion.placeId)
            if (place != null) {
                selectTarget(place)
            } else {
                showBanner("Could not load details for ${suggestion.primary}")
            }
        }
    }

    /** Ingest shared Google Maps / WhatsApp / geo: intent straight into Sightline! */
    fun ingestSharedText(raw: String?) {
        val parsed = ShareParser.parse(raw) ?: return
        if (parsed.latitude != null && parsed.longitude != null) {
            val place = IndexedPlace(
                id = "share-${System.currentTimeMillis()}",
                name = parsed.label ?: "Shared Location",
                subtitle = formatLatLon(parsed.latitude, parsed.longitude, 5),
                latitude = parsed.latitude,
                longitude = parsed.longitude,
                elevationM = demSet.sample(parsed.latitude, parsed.longitude),
                kind = PlaceKind.PIN,
                source = "share",
            )
            selectTarget(place)
            showBanner("Locked onto ${place.name}!")
            return
        }
        val shortUrl = parsed.shortUrlToResolve ?: return
        showBanner("Resolving shared Google Maps link...")
        viewModelScope.launch {
            val resolved = network.resolveRedirectUrl(shortUrl)
            val second = ShareParser.parse(resolved)
            if (second?.latitude != null && second.longitude != null) {
                val place = IndexedPlace(
                    id = "share-${System.currentTimeMillis()}",
                    name = second.label ?: parsed.label ?: "Shared Spot",
                    subtitle = formatLatLon(second.latitude, second.longitude, 5),
                    latitude = second.latitude,
                    longitude = second.longitude,
                    elevationM = demSet.sample(second.latitude, second.longitude),
                    kind = PlaceKind.PIN,
                    source = "share",
                )
                selectTarget(place)
                showBanner("Locked onto ${place.name}!")
            } else {
                showBanner("Could not extract coordinates from that link.")
            }
        }
    }

    // --- Sun & Moon Time-Travel Scrubber ---

    fun setCelestialTimeOffset(minutesOffset: Int, daysOffset: Int) {
        _state.update { it.copy(timeOffsetMinutes = minutesOffset, dateOffsetDays = daysOffset) }
        val obs = _state.value.observer
        val pano = _state.value.panorama
        celestialJob?.cancel()
        celestialJob = viewModelScope.launch(Dispatchers.Default) {
            delay(40)
            val summary = Ephemeris.computeDaySummary(obs.latitude, obs.longitude, effectiveCelestialMillis(), pano)
            _state.update { it.copy(celestial = summary) }
        }
    }

    fun resetCelestialToNow() = setCelestialTimeOffset(0, 0)

    fun effectiveCelestialMillis(): Long {
        val cur = _state.value
        return System.currentTimeMillis() +
            cur.timeOffsetMinutes * 60_000L +
            cur.dateOffsetDays * 86_400_000L
    }

    // --- Post-Hike Photo Peak Identifier ---

    fun loadPhotoForPeakId(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            var lat = _state.value.observer.latitude
            var lon = _state.value.observer.longitude
            var heading = _state.value.pose.headingDeg
            var focal35 = 0
            var exifRotationDeg = 0
            var exifFlipped = false
            var hasExifGps = false
            var note = "Drag horizontally & vertically to align ridges with your photo!"

            runCatching {
                appCtx.contentResolver.openInputStream(uri)?.use { stream ->
                    val exif = ExifInterface(stream)
                    val latLong = exif.latLong
                    if (latLong != null && latLong[0].isFinite() && latLong[1].isFinite()) {
                        lat = latLong[0]
                        lon = latLong[1]
                        hasExifGps = true
                        note = "EXIF GPS found (${formatLatLon(lat, lon, 4)}) — drag to fine-tune!"
                    }
                    val imgDir = exif.getAttributeDouble(ExifInterface.TAG_GPS_IMG_DIRECTION, Double.NaN)
                    if (imgDir.isFinite()) heading = wrap360(imgDir)
                    focal35 = exif.getAttributeInt(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, 0)
                    exifRotationDeg = exif.rotationDegrees
                    exifFlipped = exif.isFlipped
                }
            }

            // 1. Bounds-only pass to prevent OOM on 50-200 MP phone photos!
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            runCatching {
                appCtx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            }
            var sampleSize = 1
            val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxSide / sampleSize > 2048) sampleSize *= 2

            val decoded = runCatching {
                appCtx.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, BitmapFactory.Options().apply { inSampleSize = sampleSize })
                }
            }.getOrNull()

            if (decoded == null) {
                showBanner("Could not read image from gallery.")
                return@launch
            }

            // 2. Apply EXIF rotation / flip so portrait camera photos are NEVER sideways!
            val bmp = if (exifRotationDeg != 0 || exifFlipped) {
                runCatching {
                    val m = Matrix()
                    if (exifFlipped) m.postScale(-1f, 1f)
                    if (exifRotationDeg != 0) m.postRotate(exifRotationDeg.toFloat())
                    Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true).also {
                        if (it != decoded) decoded.recycle()
                    }
                }.getOrDefault(decoded)
            } else decoded

            // 3. Adjust 35mm-equivalent horizontal FOV for portrait (24mm wide) vs landscape (36mm wide)!
            val isPortraitPhoto = bmp.height > bmp.width
            val halfSensorWidthMm = if (isPortraitPhoto) 12.0 else 18.0
            val fov = if (focal35 in 12..300) {
                (2.0 * kotlin.math.atan(halfSensorWidthMm / focal35) * 180.0 / Math.PI).coerceIn(15.0, 110.0)
            } else if (isPortraitPhoto) 46.0 else 62.0

            val elev = (demSet.sample(lat, lon) ?: _state.value.observer.groundM) + 1.5
            val llh = LatLonHeight(lat, lon, elev)
            val pano = PanoramaEngine.compute(llh, demSet)
            val landmarks = computeLandmarksFor(llh, pano)

            if (hasExifGps && !pano.hasTerrain) {
                note = "Photo GPS is outside cached offline DEM — download offline terrain in Settings!"
            }

            _state.update {
                it.copy(
                    route = Route.PhotoId,
                    sheet = Sheet.None,
                    photoId = PhotoIdState(
                        imageUri = uri.toString(),
                        bitmap = bmp,
                        latitude = lat,
                        longitude = lon,
                        elevationM = elev,
                        headingDeg = heading,
                        pitchDeg = 0.0,
                        fovDeg = fov,
                        panorama = pano,
                        landmarks = landmarks,
                        infoMessage = note,
                    ),
                )
            }
        }
    }

    fun adjustPhotoIdPose(dHeading: Double, dPitch: Double, fovDeg: Double? = null) {
        _state.update { cur ->
            val p = cur.photoId
            cur.copy(
                photoId = p.copy(
                    headingDeg = wrap360(p.headingDeg + dHeading),
                    pitchDeg = (p.pitchDeg + dPitch).coerceIn(-45.0, 55.0),
                    fovDeg = fovDeg?.coerceIn(15.0, 110.0) ?: p.fovDeg,
                )
            )
        }
    }

    private fun computeLandmarksFor(observer: LatLonHeight, pano: PanoramaData): List<VisibleLandmark> {
        return mergedPlaces().mapNotNull { p ->
            val geo = inverseGeodesic(observer.latLon, LatLon(p.latitude, p.longitude))
            if (geo.distanceM < 50.0 || geo.distanceM > 140_000.0) return@mapNotNull null
            val e = p.elevationM?.takeIf { it.isFinite() } ?: demSet.sample(p.latitude, p.longitude) ?: observer.elevationM
            val app = apparentElevationDeg(observer.elevationM, e, geo.distanceM)
            val vis = pano.isLikelyVisible(geo.bearingDeg, app, geo.distanceM)
            VisibleLandmark(p.copy(elevationM = e), geo.distanceM, geo.bearingDeg, app, vis, (e * 0.1) + if (vis) 100.0 else 0.0)
        }.sortedByDescending { it.priorityScore }
    }

    // --- Worldwide Offline Region Packs ---

    fun downloadOfflinePackForLocation(
        lat: Double = _state.value.observer.latitude,
        lon: Double = _state.value.observer.longitude,
        label: String = _state.value.observer.teleportName ?: "Current Area",
        radiusTiles: Int = 1,
        silent: Boolean = false,
    ) {
        if (_state.value.offlineDownload.active) {
            if (!silent) showBanner("Offline download already in progress...")
            return
        }
        viewModelScope.launch {
            if (!silent) {
                _state.update {
                    it.copy(offlineDownload = OfflineDownloadProgress(true, "Downloading terrain for $label...", 0, 10))
                }
            }
            val (tiles, bytes) = network.ensureTerrariumArea(lat, lon, demSet, zoom = 11, ringRadiusTiles = radiusTiles) { d, tot ->
                if (!silent) {
                    _state.update { it.copy(offlineDownload = OfflineDownloadProgress(true, "Terrain tiles ($d/$tot)...", d, tot)) }
                }
            }
            val radiusKm = if (radiusTiles >= 2) 45 else 25
            val osmPlaces = network.fetchOverpassRegion(lat, lon, radiusKm, demSet)
            if (osmPlaces.isNotEmpty()) {
                val reloaded = withContext(Dispatchers.IO) { catalogLoader.loadBundled(demSet) }
                catalogPlaces = reloaded
                _state.update { it.copy(catalogCount = reloaded.size) }
                rebuildVisibleLandmarks()
                refreshSearchLocal()
            }
            if (tiles > 0) {
                withContext(Dispatchers.IO) {
                    db.offlineRegionDao().upsert(
                        OfflineRegionEntity(
                            id = "reg_${(lat * 10).toInt()}_${(lon * 10).toInt()}",
                            name = label,
                            centerLat = lat,
                            centerLon = lon,
                            radiusKm = radiusKm,
                            tileCount = tiles,
                            placeCount = osmPlaces.size,
                            sizeBytes = bytes,
                        )
                    )
                }
                recomputePanoramaAndDependents(_state.value.observer)
                if (!silent) showBanner("Offline pack ready: $tiles terrain tiles & ${osmPlaces.size} peaks/places!")
            } else if (!silent) {
                showBanner("Could not download offline terrain — check internet connection.")
            }
            _state.update { it.copy(offlineDownload = OfflineDownloadProgress(false)) }
        }
    }

    fun deleteOfflineRegion(region: OfflineRegionEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            db.offlineRegionDao().deleteById(region.id)
            showBanner("Removed ${region.name} from offline list")
        }
    }

    // --- GPX, SVG & Snapshot Async Export / Import ---

    fun exportAndSharePinsGpx(context: Context) {
        val pins = _state.value.pins
        if (pins.isEmpty()) {
            showBanner("No saved pins to export yet.")
            return
        }
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(appCtx.cacheDir, "exports").apply { mkdirs() }
                    val f = File(dir, "sightline-pins.gpx")
                    val waypoints = pins.map {
                        GpxWaypoint(it.name, it.latitude, it.longitude, it.elevationM, it.subtitle, it.kind)
                    }
                    f.writeText(GpxCodec.exportGpx(waypoints))
                    f
                }.getOrNull()
            }
            if (file == null || !SnapshotExporter.shareFile(context, file, "application/gpx+xml", "Export Sightline Pins (GPX)")) {
                showBanner("Could not export GPX file.")
            }
        }
    }

    fun importPinsFromGpxUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val text = runCatching {
                appCtx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (text.isNullOrBlank()) {
                showBanner("Could not read GPX file.")
                return@launch
            }
            val imported = GpxCodec.importGpx(text)
            if (imported.isEmpty()) {
                showBanner("No waypoints found in that GPX file.")
                return@launch
            }
            val existing = db.pinDao().getAll()
            var addedCount = 0
            for (w in imported) {
                val dup = existing.firstOrNull { p ->
                    p.name.equals(w.name, ignoreCase = true) &&
                        movedMeters(p.latitude, p.longitude, w.latitude, w.longitude) < 50.0
                }
                if (dup != null) continue
                val kind = PlaceKind.entries.firstOrNull { it.name.equals(w.category, ignoreCase = true) } ?: PlaceKind.PIN
                db.pinDao().upsert(
                    PinEntity(
                        name = w.name,
                        subtitle = w.description.ifBlank { "Imported GPX" },
                        latitude = w.latitude,
                        longitude = w.longitude,
                        elevationM = w.elevationM ?: demSet.sample(w.latitude, w.longitude),
                        kind = if (kind == PlaceKind.HOME) PlaceKind.PIN.name else kind.name,
                        isFavorite = true,
                    )
                )
                addedCount++
            }
            showBanner(
                if (addedCount > 0) "Imported $addedCount new pins from GPX!"
                else "All ${imported.size} GPX pins are already saved."
            )
        }
    }

    fun exportAndSharePanoramaSvg(context: Context) {
        val cur = _state.value
        val pano = cur.panorama
        if (pano == null || !pano.hasTerrain) {
            showBanner("No terrain panorama loaded to export yet.")
            return
        }
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(appCtx.cacheDir, "exports").apply { mkdirs() }
                    val f = File(dir, "sightline-panorama-360.svg")
                    val labels = cur.visibleLandmarks
                        .filter { it.isVisible }
                        .take(40)
                        .map {
                            PanoramaSvgLabel(
                                name = it.place.name,
                                bearingDeg = it.bearingDeg,
                                elevationDeg = it.apparentElevationDeg,
                                elevationM = it.place.elevationM ?: 0.0,
                            )
                        }
                    val title = cur.observer.teleportName
                        ?: "${formatLatLon(cur.observer.latitude, cur.observer.longitude, 4)} (${cur.observer.effectiveEyeM.toInt()}m)"
                    f.writeText(pano.toSvg(title, labels))
                    f
                }.getOrNull()
            }
            if (file == null || !SnapshotExporter.shareFile(context, file, "image/svg+xml", "Export 360° SVG Panorama")) {
                showBanner("Could not export 360° SVG panorama.")
            }
        }
    }

    fun exportAndShareSnapshot(
        context: Context,
        background: Bitmap?,
        width: Int,
        height: Int,
        basis: CameraBasis,
        headingDeg: Double,
        observerLat: Double,
        observerLon: Double,
        observerAltM: Double,
        panorama: PanoramaData?,
        landmarks: List<VisibleLandmark>,
        targetTitle: String?,
        chooserTitle: String = "Share Sightline Snapshot",
    ) {
        val imperial = _state.value.settings.useImperial
        showBanner("Preparing AR postcard...")
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    SnapshotExporter.renderPostcard(
                        context = appCtx,
                        background = background,
                        width = width,
                        height = height,
                        basis = basis,
                        headingDeg = headingDeg,
                        observerLat = observerLat,
                        observerLon = observerLon,
                        observerAltM = observerAltM,
                        panorama = panorama,
                        landmarks = landmarks,
                        targetTitle = targetTitle,
                        imperial = imperial,
                    )
                }.getOrNull()
            }
            if (file == null || !SnapshotExporter.shareFile(context, file, "image/png", chooserTitle)) {
                showBanner("Could not export AR snapshot.")
            }
        }
    }

    // --- In-App Auto-Updater ---

    fun checkForAppUpdate(silentIfUpToDate: Boolean = false) {
        viewModelScope.launch {
            if (!silentIfUpToDate) _state.update { it.copy(updateState = UpdateState.Checking) }
            val result = updater.checkForUpdate(BuildConfig.VERSION_NAME)
            // Only record lastUpdateCheckMs when GitHub was actually reached (don't throttle offline errors for 12h!)
            if (result !is UpdateState.Error) {
                updateSettings { it.copy(lastUpdateCheckMs = System.currentTimeMillis()) }
            }
            if (silentIfUpToDate && result !is UpdateState.Available) {
                _state.update { it.copy(updateState = UpdateState.Idle) }
            } else {
                _state.update { it.copy(updateState = result) }
            }
        }
    }

    fun downloadAndInstallUpdate(release: ReleaseInfo) {
        if (_state.value.updateState is UpdateState.Downloading) return
        viewModelScope.launch {
            val result = updater.downloadRelease(release) { progress ->
                _state.update { it.copy(updateState = progress) }
            }
            _state.update { it.copy(updateState = result) }
            if (result is UpdateState.ReadyToInstall) {
                val launched = updater.launchInstaller(result.apkFile)
                if (!launched) {
                    pendingInstallAfterPermission = true
                    showBanner("Enable 'Allow from this source' for Sightline, then return!")
                } else {
                    pendingInstallAfterPermission = false
                }
            }
        }
    }

    fun installDownloadedUpdate() {
        val ready = _state.value.updateState as? UpdateState.ReadyToInstall ?: return
        val launched = updater.launchInstaller(ready.apkFile)
        if (!launched) {
            pendingInstallAfterPermission = true
            showBanner("Allow app installs for Sightline in Settings, then return and tap Install.")
        } else {
            pendingInstallAfterPermission = false
        }
    }

    fun dismissUpdateBanner() {
        pendingInstallAfterPermission = false
        _state.update { it.copy(updateState = UpdateState.Idle) }
    }

    // --- Demo Scenes (Preserved from v1.0.2 for easy indoor preview & testing!) ---

    fun applyDemoScene(scene: String) {
        if (scene == "live") {
            returnToGpsLocation()
            return
        }
        cameraFovProvided = false
        val (backdrop, lat, lon, heading, pitch) = when (scene) {
            "offscreen" -> DemoSpec("bg_rock_15.jpg", Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON, 264.0, -4.0)
            "peak" -> {
                val obs = directGeodesic(LatLon(Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON), 232.0, 1_200.0)
                DemoSpec("bg_peak.jpg", obs.latitude, obs.longitude, 52.0, 8.0)
            }
            else -> DemoSpec("bg_rock_85.jpg", Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON, 202.0, -8.0)
        }
        val fov = screenHorizontalFovDeg(52.0, _state.value.viewportW, _state.value.viewportH)
        _state.update {
            it.copy(
                route = Route.Camera,
                sheet = Sheet.None,
                demoMode = true,
                showCamera = false,
                backdropAsset = backdrop,
                touchPanMode = true,
                zoomRatio = 1.0,
                telescopeMode = false,
                flight = it.flight.copy(active = false, nightFlightAntiGlare = false),
                horizontalFovDeg = fov,
                pose = PoseFix(
                    headingDeg = heading,
                    pitchDeg = pitch,
                    rollDeg = 0.0,
                    basis = basisFromPose(CameraPose(heading, pitch, 0.0, fov)),
                    accuracyDeg = 2.0,
                    level = AccuracyLevel.High,
                ),
            )
        }
        applyObserverCoordinates(lat, lon, null, teleportName = "Demo: Illikkal Kallu", forcePanorama = true, resetBoost = true)
        if (scene == "peak") {
            selectTarget(
                IndexedPlace(
                    id = "canon-illikkal",
                    name = "Illikkal Kallu",
                    subtitle = "Peak · Kottayam, Kerala",
                    latitude = Canon.ILLIKKAL_LAT,
                    longitude = Canon.ILLIKKAL_LON,
                    elevationM = Canon.ILLIKKAL_PUBLISHED_M,
                    kind = PlaceKind.PEAK,
                    source = "curated",
                )
            )
        } else {
            aimAtHome()
        }
    }

    private data class DemoSpec(val backdrop: String, val lat: Double, val lon: Double, val heading: Double, val pitch: Double)

    // --- Navigation & Settings ---

    fun navigate(route: Route) {
        _state.update { it.copy(route = route, sheet = Sheet.None) }
    }

    fun openSheet(sheet: Sheet) {
        _state.update { it.copy(sheet = sheet) }
        if (sheet == Sheet.Search) refreshSearchLocal()
    }

    fun closeSheet() {
        _state.update { it.copy(sheet = Sheet.None) }
    }

    fun updateSettings(transform: (UserSettings) -> UserSettings) {
        val next = _state.updateAndGet { cur -> cur.copy(settings = transform(cur.settings)) }.settings
        settingsStore.save(next)
    }

    fun showBanner(message: String) {
        bannerJob?.cancel()
        _state.update { it.copy(bannerMessage = message) }
        bannerJob = viewModelScope.launch {
            delay(3600)
            _state.update { it.copy(bannerMessage = null) }
        }
    }

    // =========================================================================
    // AIRPLANE WINDOW MODE (Sightline Flight)
    // =========================================================================

    fun openFlightSetup() {
        _state.update { it.copy(sheet = Sheet.Flight) }
        refreshFlightCalculations()
    }

    private fun computeCurrentFlightPoseSync(f: FlightState, liveSample: LocationSample? = null): Pair<FlightPoseEstimate, Boolean> {
        val gps = liveSample ?: if (f.useLiveGps) lastGpsLocation else null
        val gpsSpeedKmh = gps?.speedMps?.let { it * 3.6 }
        val gpsAltM = gps?.altitudeWgs84M?.let { Canon.wgs84ToMsl(it, gps.latitude, gps.longitude) }
        val isAirborneGps = gps != null && ((gpsSpeedKmh ?: 0.0) > 180.0 || (gpsAltM ?: 0.0) > 600.0)
        val pose = FlightEngine.computeFlightPose(
            origin = f.origin,
            destination = f.destination,
            progressFraction = f.progressFraction,
            windowSide = f.windowSide,
            cruiseAltM = f.cruiseAltitudeFt * 0.3048,
            liveGpsLat = if (isAirborneGps) gps?.latitude else null,
            liveGpsLon = if (isAirborneGps) gps?.longitude else null,
            liveGpsAltM = if (isAirborneGps) gpsAltM else null,
            liveGpsBearingDeg = if (isAirborneGps) gps?.bearingDeg?.toDouble() else null,
            liveGpsSpeedKmh = if (isAirborneGps) gpsSpeedKmh else null,
        )
        return pose to isAirborneGps
    }

    fun startFlightMode() {
        val f = _state.value.flight
        if (f.origin.iata == f.destination.iata) {
            showBanner("Pick two different airports for your flight route.")
            return
        }
        val (fPose, isAirborne) = computeCurrentFlightPoseSync(f)
        _state.update {
            it.copy(
                sheet = Sheet.None,
                route = Route.Camera,
                demoMode = false,
                flight = f.copy(active = true, pose = fPose, usingLiveGpsNow = isAirborne),
            )
        }
        lockWindowSeatGyro(silent = true, explicitPose = fPose)
        refreshFlightCalculations()
        showBanner("Flight Mode active: ${f.origin.iata} -> ${f.destination.iata} (${f.windowSide.label})")
    }

    fun exitFlightMode() {
        val wasNight = _state.value.flight.nightFlightAntiGlare
        // Always restore user's real ground compass calibration!
        orientationController.setCalibrationOffsets(
            _state.value.settings.headingOffsetDeg,
            _state.value.settings.pitchOffsetDeg,
        )
        orientationController.setGyroHold(false)
        _state.update {
            it.copy(
                gyroHold = false,
                flight = it.flight.copy(active = false, nightFlightAntiGlare = false),
            )
        }
        if (wasNight) {
            updateSettings { it.copy(displayMode = DisplayMode.STANDARD) }
        }
        returnToGpsLocation()
        showBanner("Exited Airplane Window Mode")
    }

    fun setFlightOrigin(airport: Airport) {
        if (airport.iata == _state.value.flight.destination.iata) {
            showBanner("Departure and arrival airports must be different.")
            return
        }
        _state.update { it.copy(flight = it.flight.copy(origin = airport)) }
        refreshFlightCalculations()
    }

    fun setFlightDestination(airport: Airport) {
        if (airport.iata == _state.value.flight.origin.iata) {
            showBanner("Arrival and departure airports must be different.")
            return
        }
        _state.update { it.copy(flight = it.flight.copy(destination = airport)) }
        refreshFlightCalculations()
    }

    fun swapFlightAirports() {
        _state.update { cur ->
            val f = cur.flight
            cur.copy(flight = f.copy(origin = f.destination, destination = f.origin))
        }
        refreshFlightCalculations()
    }

    fun setFlightWindowSide(side: WindowSide) {
        val updatedFlight = _state.value.flight.copy(windowSide = side)
        val (fPose, isAirborne) = computeCurrentFlightPoseSync(updatedFlight)
        _state.update {
            it.copy(flight = updatedFlight.copy(pose = fPose, usingLiveGpsNow = isAirborne))
        }
        if (updatedFlight.active) lockWindowSeatGyro(silent = true, explicitPose = fPose)
        refreshFlightCalculations()
    }

    fun setFlightProgress(fraction: Double) {
        _state.update {
            it.copy(flight = it.flight.copy(progressFraction = fraction.coerceIn(0.0, 1.0), useLiveGps = false))
        }
        refreshFlightCalculations()
    }

    fun setFlightUseLiveGps(enabled: Boolean) {
        _state.update { it.copy(flight = it.flight.copy(useLiveGps = enabled)) }
        refreshFlightCalculations(liveSample = if (enabled) lastGpsLocation else null)
    }

    fun setFlightCruiseAltitudeFt(feet: Int) {
        _state.update { it.copy(flight = it.flight.copy(cruiseAltitudeFt = feet.coerceIn(5_000, 45_000))) }
        refreshFlightCalculations()
    }

    fun setFlightDepartureOffsetHours(hours: Int) {
        _state.update { it.copy(flight = it.flight.copy(departureOffsetHours = hours.coerceIn(-12, 24))) }
        refreshFlightCalculations()
    }

    /**
     * Fuselage-Proof Window-Seat Gyro Lock:
     * Snaps Sightline's heading perpendicular to the aircraft wing (Left -90° / Right +90°)
     * and engages 3D Gyro Hold so metal cabin walls cannot distort your compass!
     * Uses a transient flight offset cleanly restored when exiting Flight Mode.
     */
    fun lockWindowSeatGyro(silent: Boolean = false, explicitPose: FlightPoseEstimate? = null) {
        val cur = _state.value
        if (!cur.flight.active && explicitPose == null) {
            startFlightMode()
            return
        }
        val fPose = explicitPose ?: cur.flight.pose ?: return
        val lookHeading = fPose.windowLookBearingDeg
        val dipPitch = (fPose.horizonDipDeg - 6.0).coerceIn(-25.0, 0.0)
        if (orientationController.hasGyroscope && !cur.touchPanMode) {
            val delta = signedDeltaDegrees(cur.pose.headingDeg, lookHeading)
            val newOff = signedDeltaDegrees(0.0, orientationController.currentHeadingOffsetDeg + delta)
            orientationController.setCalibrationOffsets(newOff, cur.settings.pitchOffsetDeg)
            orientationController.setGyroHold(true)
            _state.update { it.copy(gyroHold = true) }
        } else {
            val fov = cur.horizontalFovDeg
            val basis = basisFromPose(CameraPose(lookHeading, dipPitch, 0.0, fov))
            _state.update {
                it.copy(
                    touchPanMode = true,
                    pose = it.pose.copy(headingDeg = lookHeading, pitchDeg = dipPitch, rollDeg = 0.0, basis = basis),
                )
            }
        }
        if (!silent) {
            showBanner("Window locked to ${fPose.windowLookBearingDeg.toInt()}° (${_state.value.flight.windowSide.label}) with 3D Gyro Hold!")
        }
    }

    /** Ultra-dim Anti-Reflection Night-Flight HUD prevents glass glare on cabin windows! */
    fun toggleNightFlightMode() {
        val next = !_state.value.flight.nightFlightAntiGlare
        _state.update { it.copy(flight = it.flight.copy(nightFlightAntiGlare = next)) }
        updateSettings { it.copy(displayMode = if (next) DisplayMode.NIGHT_RED else DisplayMode.STANDARD) }
        showBanner(if (next) "Night-Flight Anti-Reflection HUD enabled" else "Standard Flight HUD enabled")
    }

    fun downloadFlightCorridorOffline() {
        if (_state.value.offlineDownload.active) {
            showBanner("Download already in progress...")
            return
        }
        val f = _state.value.flight
        val waypoints = FlightEngine.routeCorridorWaypoints(
            LatLon(f.origin.latitude, f.origin.longitude),
            LatLon(f.destination.latitude, f.destination.longitude),
        )
        viewModelScope.launch {
            _state.update {
                it.copy(offlineDownload = OfflineDownloadProgress(true, "Caching ${f.origin.iata}->${f.destination.iata} flight corridor...", 0, waypoints.size))
            }
            val (tiles, bytes) = network.downloadFlightCorridor(waypoints, demSet) { done, tot ->
                _state.update { it.copy(offlineDownload = OfflineDownloadProgress(true, "Flight terrain tiles ($done/$tot)...", done, tot)) }
            }
            if (tiles > 0) {
                withContext(Dispatchers.IO) {
                    db.offlineRegionDao().upsert(
                        OfflineRegionEntity(
                            id = "flt_${f.origin.iata}_${f.destination.iata}",
                            name = "Flight ${f.origin.iata} → ${f.destination.iata}",
                            centerLat = (f.origin.latitude + f.destination.latitude) / 2.0,
                            centerLon = (f.origin.longitude + f.destination.longitude) / 2.0,
                            radiusKm = 160,
                            tileCount = tiles,
                            placeCount = WorldAviationCatalog.aerialLandmarks.size,
                            sizeBytes = bytes,
                        )
                    )
                }
            }
            _state.update {
                it.copy(
                    offlineDownload = OfflineDownloadProgress(false),
                    flight = it.flight.copy(corridorTilesCached = tiles),
                )
            }
            showBanner("Flight corridor ready offline ($tiles wide-area terrain tiles cached)!")
        }
    }

    private fun refreshFlightCalculations(liveSample: LocationSample? = null) {
        flightCalcJob?.cancel()
        flightCalcJob = viewModelScope.launch(Dispatchers.Default) {
            val cur = _state.value
            val f = cur.flight
            val (fPose, isAirborneGps) = computeCurrentFlightPoseSync(f, liveSample)

            val homePlace = cur.homePin?.toIndexedPlace()
            val allFlightCandidates = ArrayList<IndexedPlace>().apply {
                addAll(cur.pins.map { it.toIndexedPlace() })
                addAll(WorldAviationCatalog.aerialLandmarks)
                addAll(WorldAviationCatalog.airportPlaces)
                addAll(catalogPlaces)
            }

            // Cache Seat Advice unless route, departure offset, or pins changed (saves CPU during slider scrub!)
            val adviceKey = "${f.origin.iata}_${f.destination.iata}_${f.departureOffsetHours}_${cur.pins.size}_${cur.homePin?.id}"
            val advice = if (adviceKey == lastSeatAdviceKey && f.seatAdvice != null) {
                f.seatAdvice
            } else {
                lastSeatAdviceKey = adviceKey
                val depMs = System.currentTimeMillis() + f.departureOffsetHours * 3_600_000L
                FlightEngine.recommendWindowSeat(
                    origin = f.origin,
                    destination = f.destination,
                    departureMillis = depMs,
                    landmarks = allFlightCandidates,
                    homePlace = homePlace,
                )
            }

            // Reject passing alerts beyond the flight's destination (+100 km buffer)!
            val maxAlongTrack = fPose.distanceRemainingM + 100_000.0
            val homeAlert = homePlace?.let { FlightEngine.computePassingAlert(fPose, it) }
                ?.takeIf { it.closestDistanceM <= 320_000.0 && it.alongTrackRemainingM <= maxAlongTrack }

            val windowLandmarks = FlightEngine.computeWindowLandmarks(fPose, allFlightCandidates)

            val upcoming = windowLandmarks
                .map { FlightEngine.computePassingAlert(fPose, it.place) }
                .filter { !it.passedAlready && it.closestDistanceM <= 260_000.0 && it.alongTrackRemainingM <= maxAlongTrack && it.etaMinutes in 0..90 }
                .sortedBy { it.etaMinutes }
                .take(5)

            val cabinM = FlightEngine.cabinAltitudeFromPressureM(orientationController.latestPressureHpa)
            val cabinFt = cabinM?.let { (it * 3.28084).toInt() }

            val flightCelestial = if (f.active) {
                Ephemeris.computeDaySummary(fPose.latitude, fPose.longitude, effectiveCelestialMillis(), panorama = null)
            } else null
            val flightDecl = if (f.active) {
                orientationController.updateGeomagneticModel(fPose.latitude, fPose.longitude, fPose.altitudeM.toFloat())
            } else cur.observer.declinationDeg

            _state.update { st ->
                val updatedFlight = st.flight.copy(
                    usingLiveGpsNow = isAirborneGps,
                    pose = fPose,
                    cabinAltitudeFt = cabinFt,
                    seatAdvice = advice,
                    passingHomeAlert = homeAlert,
                    upcomingAlerts = upcoming,
                    windowLandmarks = windowLandmarks,
                )
                // If Flight Mode is active, sync ObserverFix, Celestial & VisibleLandmarks to the 35,000-ft viewpoint!
                if (updatedFlight.active) {
                    val convertedLandmarks = windowLandmarks.map { fl ->
                        VisibleLandmark(
                            place = fl.place,
                            distanceM = fl.distanceM,
                            bearingDeg = fl.bearingDeg,
                            apparentElevationDeg = fl.apparentElevationDeg,
                            isVisible = true,
                            priorityScore = fl.priority,
                        )
                    }
                    val aircraftObs = st.observer.copy(
                        latitude = fPose.latitude,
                        longitude = fPose.longitude,
                        groundM = fPose.altitudeM,
                        eyeM = fPose.altitudeM,
                        altitudeBoostM = 0.0,
                        declinationDeg = flightDecl,
                        altitudeSource = if (isAirborneGps) "Airborne GPS" else "Flight Cruise",
                        isTeleported = true,
                        teleportName = "Flight ${f.origin.iata}->${f.destination.iata}",
                    )
                    st.copy(
                        flight = updatedFlight,
                        observer = aircraftObs,
                        celestial = flightCelestial ?: st.celestial,
                        visibleLandmarks = convertedLandmarks,
                    )
                } else {
                    st.copy(flight = updatedFlight)
                }
            }
        }
    }

    private fun mergedPlaces(): List<IndexedPlace> {
        val pinPlaces = _state.value.pins.map { it.toIndexedPlace() }
        val result = ArrayList<IndexedPlace>(pinPlaces.size + catalogPlaces.size)
        result.addAll(pinPlaces)
        result.addAll(catalogPlaces)
        return result
    }

    private fun PinEntity.toIndexedPlace(): IndexedPlace {
        val parsedKind = runCatching { PlaceKind.valueOf(kind) }.getOrDefault(PlaceKind.PIN)
        return IndexedPlace(
            id = "pin-$id",
            name = name,
            subtitle = subtitle,
            latitude = latitude,
            longitude = longitude,
            elevationM = elevationM,
            kind = if (isHome) PlaceKind.HOME else parsedKind,
            source = "pin",
            isFavorite = isFavorite,
            isHome = isHome,
            visited = visited,
        )
    }

    override fun onCleared() {
        super.onCleared()
        stopSensors()
    }
}
