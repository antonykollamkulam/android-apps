package app.sightline.data

import android.content.Context
import android.content.SharedPreferences

enum class DisplayMode(val label: String) {
    STANDARD("Dark Glass"),
    SUNLIGHT("Sunlight Contrast"),
    NIGHT_RED("Night Red-Light"),
}

data class UserSettings(
    val googlePlacesApiKey: String = "",
    val headingOffsetDeg: Double = 0.0,
    val pitchOffsetDeg: Double = 0.0,
    val calibrationNote: String = "No heading correction yet.",
    val useImperial: Boolean = false,
    val useMagneticNorth: Boolean = false,
    val displayMode: DisplayMode = DisplayMode.STANDARD,
    val showRidgeWireframe: Boolean = true,
    val showAllPeakLabels: Boolean = true,
    val showSunMoonArcs: Boolean = true,
    val showRangeRings: Boolean = false,
    val showViewshedRadar: Boolean = false,
    val panoramaBlend: Float = 0.0f, // 0f = clean camera feed, 1f = pure PeakFinder panorama
    val hapticsEnabled: Boolean = true,
    val autoCheckUpdates: Boolean = true,
    val lastUpdateCheckMs: Long = 0L,
    val autoFetchGlobalDem: Boolean = true,
)

class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("sightline_settings_v2", Context.MODE_PRIVATE)

    fun load(): UserSettings = UserSettings(
        googlePlacesApiKey = prefs.getString("google_api_key", "") ?: "",
        headingOffsetDeg = java.lang.Double.longBitsToDouble(
            prefs.getLong("heading_offset", java.lang.Double.doubleToRawLongBits(0.0))
        ).takeIf { it.isFinite() } ?: 0.0,
        pitchOffsetDeg = java.lang.Double.longBitsToDouble(
            prefs.getLong("pitch_offset", java.lang.Double.doubleToRawLongBits(0.0))
        ).takeIf { it.isFinite() } ?: 0.0,
        calibrationNote = prefs.getString("cal_note", "No heading correction yet.") ?: "No heading correction yet.",
        useImperial = prefs.getBoolean("use_imperial", false),
        useMagneticNorth = prefs.getBoolean("use_magnetic_north", false),
        displayMode = runCatching {
            DisplayMode.valueOf(prefs.getString("display_mode", DisplayMode.STANDARD.name) ?: DisplayMode.STANDARD.name)
        }.getOrDefault(DisplayMode.STANDARD),
        showRidgeWireframe = prefs.getBoolean("show_ridges", true),
        showAllPeakLabels = prefs.getBoolean("show_peaks", true),
        showSunMoonArcs = prefs.getBoolean("show_sun_moon", true),
        showRangeRings = prefs.getBoolean("show_range_rings", false),
        showViewshedRadar = prefs.getBoolean("show_radar", false),
        panoramaBlend = prefs.getFloat("panorama_blend", 0.0f).takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.0f,
        hapticsEnabled = prefs.getBoolean("haptics", true),
        autoCheckUpdates = prefs.getBoolean("auto_updates", true),
        lastUpdateCheckMs = prefs.getLong("last_update_check", 0L),
        autoFetchGlobalDem = prefs.getBoolean("auto_global_dem", true),
    )

    fun save(s: UserSettings) {
        val safeHeading = if (s.headingOffsetDeg.isFinite()) s.headingOffsetDeg else 0.0
        val safePitch = if (s.pitchOffsetDeg.isFinite()) s.pitchOffsetDeg else 0.0
        val safeBlend = if (s.panoramaBlend.isFinite()) s.panoramaBlend.coerceIn(0f, 1f) else 0.0f
        prefs.edit()
            .putString("google_api_key", s.googlePlacesApiKey.trim())
            .putLong("heading_offset", java.lang.Double.doubleToRawLongBits(safeHeading))
            .putLong("pitch_offset", java.lang.Double.doubleToRawLongBits(safePitch))
            .putString("cal_note", s.calibrationNote)
            .putBoolean("use_imperial", s.useImperial)
            .putBoolean("use_magnetic_north", s.useMagneticNorth)
            .putString("display_mode", s.displayMode.name)
            .putBoolean("show_ridges", s.showRidgeWireframe)
            .putBoolean("show_peaks", s.showAllPeakLabels)
            .putBoolean("show_sun_moon", s.showSunMoonArcs)
            .putBoolean("show_range_rings", s.showRangeRings)
            .putBoolean("show_radar", s.showViewshedRadar)
            .putFloat("panorama_blend", safeBlend)
            .putBoolean("haptics", s.hapticsEnabled)
            .putBoolean("auto_updates", s.autoCheckUpdates)
            .putLong("last_update_check", s.lastUpdateCheckMs)
            .putBoolean("auto_global_dem", s.autoFetchGlobalDem)
            .apply()
    }
}
