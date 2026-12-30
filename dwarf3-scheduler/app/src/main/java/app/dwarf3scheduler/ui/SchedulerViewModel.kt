package app.dwarf3scheduler.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.dwarf3scheduler.core.AstronomyEngine
import app.dwarf3scheduler.core.DsoCatalog
import app.dwarf3scheduler.core.DsoCatalogParser
import app.dwarf3scheduler.core.DwarfTables
import app.dwarf3scheduler.core.NightWindow
import app.dwarf3scheduler.core.PlannedTask
import app.dwarf3scheduler.core.ProtoWire
import app.dwarf3scheduler.core.ScheduleParser
import app.dwarf3scheduler.core.TargetEvaluation
import app.dwarf3scheduler.data.AppSettings
import app.dwarf3scheduler.data.SettingsRepository
import app.dwarf3scheduler.net.DeviceInfoResult
import app.dwarf3scheduler.net.Dwarf3Client
import app.dwarf3scheduler.net.DwarfBleScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max

data class UiState(
    val settings: AppSettings = AppSettings(),
    val nightWindow: NightWindow? = null,
    val scheduleName: String = "Tonight's Plan",
    val inputText: String = "",
    val parseSummary: String = "",
    val tasks: List<PlannedTask> = emptyList(),
    val requestedReports: List<TargetEvaluation> = emptyList(),
    val recommendations: List<TargetEvaluation> = emptyList(),
    val deviceInfo: DeviceInfoResult? = null,
    val deviceSchedules: List<ProtoWire.WireSchedule> = emptyList(),
    val isBusy: Boolean = false,
    val isBleScanning: Boolean = false,
    val statusBanner: String? = null,
    val statusIsError: Boolean = false,
    val pendingReplaceSchedule: ProtoWire.WireSchedule? = null,
    val conflictIds: List<String> = emptyList()
)

class SchedulerViewModel(application: Application) : AndroidViewModel(application) {
    private val settingsRepo = SettingsRepository(application)
    private val client = Dwarf3Client()
    private val bleScanner = DwarfBleScanner(application)
    private var catalog: DsoCatalog = DsoCatalog(DsoCatalogParser.builtinExtras())

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                try {
                    getApplication<Application>().assets.open("dso_catalog.json").use {
                        DsoCatalog.fromStream(it)
                    }
                } catch (_: Exception) {
                    DsoCatalog(DsoCatalogParser.builtinExtras())
                }
            }
            catalog = loaded
        }

        viewModelScope.launch {
            settingsRepo.settingsFlow.collect { s ->
                val nw = AstronomyEngine.getNightWindow(s.latitude, s.longitude, s.timezone)
                _state.update {
                    it.copy(
                        settings = s,
                        nightWindow = nw,
                        scheduleName = if (it.scheduleName == "Tonight's Plan") "Night ${nw.nightDate}" else it.scheduleName
                    )
                }
            }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val next = transform(_state.value.settings)
        val nw = AstronomyEngine.getNightWindow(next.latitude, next.longitude, next.timezone)
        _state.update { it.copy(settings = next, nightWindow = nw) }
        viewModelScope.launch { settingsRepo.save(next) }
    }

    fun setInputText(text: String) {
        _state.update { it.copy(inputText = text) }
    }

    fun setScheduleName(name: String) {
        _state.update { it.copy(scheduleName = name) }
    }

    fun loadExampleTable() {
        val sample = "19:30-02:00 | NGC 2264 | Duo-Band | 60s | 80 | 360"
        _state.update { it.copy(inputText = sample) }
        parseInput(sample)
    }

    fun parseInput(overrideText: String? = null) {
        val s = _state.value.settings
        val nw = _state.value.nightWindow ?: AstronomyEngine.getNightWindow(s.latitude, s.longitude, s.timezone)
        val text = overrideText ?: _state.value.inputText
        val res = ScheduleParser.parseUserRequest(
            text = text,
            nightDateStr = nw.nightDate,
            tzName = s.timezone,
            latDeg = s.latitude,
            lonDeg = s.longitude,
            windowStartS = nw.duskEpoch,
            windowEndS = nw.dawnEpoch,
            catalog = catalog,
            minAltDeg = s.minAltDeg,
            mountMode = s.mountMode
        )
        _state.update {
            it.copy(
                parseSummary = res.summary,
                tasks = res.tasks,
                requestedReports = res.requestedReports,
                recommendations = res.recommendations,
                statusBanner = null,
                statusIsError = false
            )
        }
    }

    fun autoPlanTonight() {
        val s = _state.value.settings
        val nw = _state.value.nightWindow ?: AstronomyEngine.getNightWindow(s.latitude, s.longitude, s.timezone)
        val plan = AstronomyEngine.buildTonightPlan(
            latDeg = s.latitude,
            lonDeg = s.longitude,
            tzName = s.timezone,
            windowStartS = nw.duskEpoch,
            windowEndS = nw.dawnEpoch,
            catalog = catalog,
            mountMode = s.mountMode,
            minAltDeg = s.minAltDeg,
            maxTargets = 4
        )
        _state.update {
            it.copy(
                parseSummary = "Auto-planned ${plan.tasks.size} top target(s) for ${nw.nightDate} (${if (s.mountMode == "eq") "EQ" else "Alt-Az"} mode).",
                tasks = plan.tasks,
                requestedReports = emptyList(),
                recommendations = plan.recommendations,
                statusBanner = null,
                statusIsError = false
            )
        }
    }

    fun removeTask(taskId: String) {
        _state.update { it.copy(tasks = it.tasks.filterNot { t -> t.id == taskId }) }
    }

    fun updateTask(
        taskId: String,
        targetName: String,
        raStr: String,
        decStr: String,
        startHm: String,
        endHm: String,
        filterName: String,
        shutterName: String,
        gainName: String,
        framesStr: String
    ) {
        val s = _state.value.settings
        val tz = try { ZoneId.of(s.timezone) } catch (_: Exception) { ZoneOffset.UTC }
        val nw = _state.value.nightWindow ?: AstronomyEngine.getNightWindow(s.latitude, s.longitude, s.timezone)
        val nightDate = LocalDate.parse(nw.nightDate)

        _state.update { cur ->
            val updated = cur.tasks.map { t ->
                if (t.id != taskId) return@map t
                val (dso, _) = catalog.resolve(targetName)
                val raH = DsoCatalogParser.parseRaHours(raStr) ?: dso?.raHours ?: t.raHours
                val decD = DsoCatalogParser.parseDecDeg(decStr) ?: dso?.decDeg ?: t.decDeg

                val st = parseHhMm(startHm) ?: LocalTime.parse(t.startTime)
                val et = parseHhMm(endHm) ?: LocalTime.parse(t.endTime)
                var baseDate = nightDate
                if (st.hour < 12) baseDate = baseDate.plusDays(1)
                val startDt = baseDate.atTime(st).atZone(tz)
                var endDt = startDt.toLocalDate().atTime(et).atZone(tz)
                if (!endDt.isAfter(startDt)) endDt = endDt.plusDays(1)

                val sEp = startDt.toEpochSecond() - (startDt.toEpochSecond() % 60L)
                val eEp = endDt.toEpochSecond() - (endDt.toEpochSecond() % 60L)
                val durMin = max(1, ((eEp - sEp) / 60L).toInt())

                val fRes = DwarfTables.normalizeFilter(filterName)
                val shRes = DwarfTables.normalizeShutter(shutterName)
                val gRes = DwarfTables.normalizeGain(gainName)
                val frames = framesStr.trim().toIntOrNull()?.coerceAtLeast(0)
                    ?: DwarfTables.estimateFrames(durMin, shRes.seconds)

                val warns = mutableListOf<String>()
                fRes.warning?.let { warns.add(it) }
                shRes.warning?.let { warns.add(it) }
                gRes.warning?.let { warns.add(it) }
                warns.addAll(AstronomyEngine.daylightWindowWarnings(s.latitude, s.longitude, s.timezone, sEp, eEp))
                if (raH == null || decD == null) warns.add("Missing valid RA/Dec coordinates.")

                val ev = if (raH != null && decD != null) {
                    val tempDso = dso ?: app.dwarf3scheduler.core.DsoEntry(
                        designation = t.designation.ifBlank { targetName },
                        displayName = targetName,
                        friendlyName = targetName,
                        alternateNames = "",
                        raHours = raH,
                        decDeg = decD,
                        raHms = DsoCatalogParser.formatRaHms(raH),
                        decDms = DsoCatalogParser.formatDecDms(decD),
                        type = t.type,
                        typeCategory = "",
                        constellation = "",
                        magnitude = null,
                        size = "",
                        sizeMaxArcmin = 0.0,
                        showcase = false
                    )
                    AstronomyEngine.evaluateTargetWindow(tempDso, s.latitude, s.longitude, s.timezone, sEp, eEp, s.minAltDeg, s.mountMode)
                } else null
                if (ev != null && !ev.viable) warns.addAll(ev.issues)

                val fmt = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
                t.copy(
                    name = targetName.ifBlank { t.name },
                    designation = dso?.designation ?: t.designation,
                    raHours = raH,
                    decDeg = decD,
                    raHms = raH?.let { DsoCatalogParser.formatRaHms(it) }.orEmpty(),
                    decDms = decD?.let { DsoCatalogParser.formatDecDms(it) }.orEmpty(),
                    startTime = startDt.format(fmt),
                    endTime = endDt.format(fmt),
                    startEpoch = sEp,
                    endEpoch = eEp,
                    durationMin = durMin,
                    filter = fRes.name,
                    filterIndex = fRes.index,
                    shutter = shRes.name,
                    shutterIndex = shRes.index,
                    gain = gRes.name,
                    gainIndex = gRes.index,
                    frames = frames,
                    maxAltDeg = ev?.maxAltDeg,
                    verdict = ev?.verdict ?: t.verdict,
                    warnings = warns,
                    pushBlocked = false
                )
            }
            cur.copy(tasks = updated)
        }
    }

    private fun parseHhMm(s: String): LocalTime? {
        val parts = s.trim().split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return LocalTime.of(h, m)
    }

    fun testConnection() {
        val s = _state.value.settings
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, statusBanner = "Checking DWARF 3 at ${s.dwarfIp}:${s.httpPort}…", statusIsError = false) }
            val info = client.getDeviceInfo(s.dwarfIp, s.httpPort, s.simulatorMode)
            _state.update {
                it.copy(
                    isBusy = false,
                    deviceInfo = info,
                    statusBanner = if (info.connected) {
                        val modeTag = if (info.simulator) " (Simulator)" else ""
                        "Connected to ${info.deviceName}$modeTag at ${info.ip}"
                    } else {
                        info.error ?: "Connection failed"
                    },
                    statusIsError = !info.connected
                )
            }
        }
    }

    fun scanBleForIp() {
        viewModelScope.launch {
            _state.update { it.copy(isBleScanning = true, statusBanner = "Scanning Bluetooth LE for DWARF 3…", statusIsError = false) }
            val res = bleScanner.discoverDwarfIp()
            if (res.ok && res.ip.isNotBlank()) {
                updateSettings { it.copy(dwarfIp = res.ip, simulatorMode = false) }
                _state.update {
                    it.copy(
                        isBleScanning = false,
                        statusBanner = "Found ${res.deviceName} via BLE — IP set to ${res.ip}" +
                            (if (res.ssid.isNotBlank()) " (${res.ssid})" else ""),
                        statusIsError = false
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        isBleScanning = false,
                        statusBanner = res.error ?: "BLE scan failed",
                        statusIsError = true
                    )
                }
            }
        }
    }

    fun refreshDeviceSchedules() {
        val s = _state.value.settings
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, statusBanner = "Reading schedules from DWARF 3…", statusIsError = false) }
            val res = client.getAllSchedules(s.dwarfIp, s.wsPort, s.simulatorMode)
            _state.update {
                it.copy(
                    isBusy = false,
                    deviceSchedules = if (res.ok) res.schedules else it.deviceSchedules,
                    statusBanner = if (res.ok) {
                        "Read ${res.schedules.size} schedule(s) from ${if (res.simulator) "Simulator" else "DWARF 3"}."
                    } else {
                        res.error ?: "Failed to read schedules"
                    },
                    statusIsError = !res.ok
                )
            }
        }
    }

    fun pushCurrentPlan(replace: Boolean = false) {
        val cur = _state.value
        val s = cur.settings
        if (cur.tasks.isEmpty()) {
            _state.update { it.copy(statusBanner = "Add or parse at least one target first.", statusIsError = true) }
            return
        }
        val blocked = cur.tasks.firstOrNull { it.pushBlocked }
        if (blocked != null) {
            _state.update { it.copy(statusBanner = "'${blocked.name}' has a time problem — edit that row before pushing.", statusIsError = true) }
            return
        }
        val missingCoords = cur.tasks.firstOrNull { it.raHours == null || it.decDeg == null }
        if (missingCoords != null) {
            _state.update { it.copy(statusBanner = "Target '${missingCoords.name}' is missing RA/Dec coordinates.", statusIsError = true) }
            return
        }

        val wireTasks = cur.tasks.map { t ->
            ProtoWire.TaskInput(
                name = t.name,
                raHours = t.raHours!!,
                decDeg = t.decDeg!!,
                startEpoch = t.startEpoch,
                endEpoch = t.endEpoch,
                filter = t.filter,
                shutter = t.shutter,
                gain = t.gain,
                frames = t.frames,
                mosaic = t.mosaic,
                horizontalScale = t.horizontalScale,
                verticalScale = t.verticalScale
            )
        }

        val wireSchedule = if (replace && cur.pendingReplaceSchedule != null) {
            cur.pendingReplaceSchedule
        } else {
            ProtoWire.buildWireSchedule(
                scheduleName = cur.scheduleName,
                tasks = wireTasks,
                latitude = s.latitude,
                longitude = s.longitude,
                cityName = s.cityName,
                deviceId = cur.deviceInfo?.deviceId ?: ProtoWire.DEFAULT_DWARF3_MODEL_ID,
                macAddress = cur.deviceInfo?.macAddress.orEmpty()
            )
        }

        viewModelScope.launch {
            _state.update {
                it.copy(
                    isBusy = true,
                    pendingReplaceSchedule = null,
                    conflictIds = emptyList(),
                    statusBanner = if (replace) "Replacing schedule on DWARF 3…" else "Pushing schedule to DWARF 3…",
                    statusIsError = false
                )
            }
            val res = client.syncSchedule(s.dwarfIp, s.wsPort, wireSchedule, replace = replace, simulatorMode = s.simulatorMode)
            if (res.ok) {
                val all = client.getAllSchedules(s.dwarfIp, s.wsPort, s.simulatorMode)
                _state.update {
                    it.copy(
                        isBusy = false,
                        deviceSchedules = if (all.ok) all.schedules else it.deviceSchedules,
                        statusBanner = "Schedule synced to ${if (res.simulator) "Simulator" else "DWARF 3"}!",
                        statusIsError = false
                    )
                }
            } else if (res.code == -16302 && res.canReplace) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        pendingReplaceSchedule = wireSchedule,
                        conflictIds = res.conflictIds,
                        statusBanner = res.error ?: "Schedule time conflict",
                        statusIsError = true
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        isBusy = false,
                        statusBanner = res.error ?: "Push failed (code ${res.code})",
                        statusIsError = true
                    )
                }
            }
        }
    }

    fun dismissConflictPrompt() {
        _state.update { it.copy(pendingReplaceSchedule = null, conflictIds = emptyList()) }
    }

    fun deleteDeviceSchedule(scheduleId: String) {
        val s = _state.value.settings
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, statusBanner = "Deleting schedule…", statusIsError = false) }
            val res = client.deleteSchedule(s.dwarfIp, s.wsPort, scheduleId, simulatorMode = s.simulatorMode)
            val all = client.getAllSchedules(s.dwarfIp, s.wsPort, s.simulatorMode)
            _state.update {
                it.copy(
                    isBusy = false,
                    deviceSchedules = if (all.ok) all.schedules else it.deviceSchedules,
                    statusBanner = if (res.ok) "Schedule deleted." else (res.error ?: "Delete failed"),
                    statusIsError = !res.ok
                )
            }
        }
    }

    fun cancelDeviceSchedule(scheduleId: String) {
        val s = _state.value.settings
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, statusBanner = "Stopping / cancelling schedule…", statusIsError = false) }
            val res = client.cancelSchedule(s.dwarfIp, s.wsPort, scheduleId, simulatorMode = s.simulatorMode)
            val all = client.getAllSchedules(s.dwarfIp, s.wsPort, s.simulatorMode)
            _state.update {
                it.copy(
                    isBusy = false,
                    deviceSchedules = if (all.ok) all.schedules else it.deviceSchedules,
                    statusBanner = if (res.ok) "Schedule cancelled / stopped." else (res.error ?: "Cancel failed"),
                    statusIsError = !res.ok
                )
            }
        }
    }

    fun cancelAllActiveSchedules() {
        val schedules = _state.value.deviceSchedules
        if (schedules.isEmpty()) {
            _state.update { it.copy(statusBanner = "No schedules loaded to stop. Tap Read Schedules first.", statusIsError = true) }
            return
        }
        val s = _state.value.settings
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, statusBanner = "Stopping all schedules on DWARF 3…", statusIsError = false) }
            var failures = 0
            for (sc in schedules) {
                val r = client.cancelSchedule(s.dwarfIp, s.wsPort, sc.scheduleId, simulatorMode = s.simulatorMode)
                if (!r.ok) failures++
            }
            val all = client.getAllSchedules(s.dwarfIp, s.wsPort, s.simulatorMode)
            _state.update {
                it.copy(
                    isBusy = false,
                    deviceSchedules = if (all.ok) all.schedules else it.deviceSchedules,
                    statusBanner = if (failures == 0) "Stopped ${schedules.size} schedule(s)." else "Stopped with $failures error(s).",
                    statusIsError = failures > 0
                )
            }
        }
    }

    fun clearBanner() {
        _state.update { it.copy(statusBanner = null) }
    }

    fun formatEpochLocal(epochSeconds: Long): String {
        val tz = try { ZoneId.of(_state.value.settings.timezone) } catch (_: Exception) { ZoneOffset.UTC }
        return Instant.ofEpochSecond(epochSeconds).atZone(tz)
            .format(DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.US))
    }
}
