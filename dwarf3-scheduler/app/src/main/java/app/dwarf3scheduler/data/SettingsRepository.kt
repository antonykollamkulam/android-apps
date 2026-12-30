package app.dwarf3scheduler.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "dwarf3_scheduler_settings")

data class AppSettings(
    val dwarfIp: String = "192.168.31.81",
    val wsPort: Int = 9900,
    val httpPort: Int = 8082,
    val simulatorMode: Boolean = false,
    val latitude: Double = 9.571,
    val longitude: Double = 76.776,
    val cityName: String = "Pezhathamavu",
    val timezone: String = "Asia/Kolkata",
    val mountMode: String = "eq",
    val minAltDeg: Double = 25.0
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val DWARF_IP = stringPreferencesKey("dwarf_ip")
        val WS_PORT = intPreferencesKey("ws_port")
        val HTTP_PORT = intPreferencesKey("http_port")
        val SIMULATOR_MODE = booleanPreferencesKey("simulator_mode")
        val LATITUDE = doublePreferencesKey("latitude")
        val LONGITUDE = doublePreferencesKey("longitude")
        val CITY_NAME = stringPreferencesKey("city_name")
        val TIMEZONE = stringPreferencesKey("timezone")
        val MOUNT_MODE = stringPreferencesKey("mount_mode")
        val MIN_ALT = doublePreferencesKey("min_alt_deg")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            dwarfIp = prefs[Keys.DWARF_IP] ?: "192.168.31.81",
            wsPort = prefs[Keys.WS_PORT] ?: 9900,
            httpPort = prefs[Keys.HTTP_PORT] ?: 8082,
            simulatorMode = prefs[Keys.SIMULATOR_MODE] ?: false,
            latitude = prefs[Keys.LATITUDE] ?: 9.571,
            longitude = prefs[Keys.LONGITUDE] ?: 76.776,
            cityName = prefs[Keys.CITY_NAME] ?: "Pezhathamavu",
            timezone = prefs[Keys.TIMEZONE] ?: "Asia/Kolkata",
            mountMode = prefs[Keys.MOUNT_MODE] ?: "eq",
            minAltDeg = prefs[Keys.MIN_ALT] ?: 25.0
        )
    }

    suspend fun save(settings: AppSettings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DWARF_IP] = settings.dwarfIp.trim()
            prefs[Keys.WS_PORT] = settings.wsPort
            prefs[Keys.HTTP_PORT] = settings.httpPort
            prefs[Keys.SIMULATOR_MODE] = settings.simulatorMode
            prefs[Keys.LATITUDE] = settings.latitude
            prefs[Keys.LONGITUDE] = settings.longitude
            prefs[Keys.CITY_NAME] = settings.cityName.trim()
            prefs[Keys.TIMEZONE] = settings.timezone.trim()
            prefs[Keys.MOUNT_MODE] = settings.mountMode
            prefs[Keys.MIN_ALT] = settings.minAltDeg
        }
    }
}
