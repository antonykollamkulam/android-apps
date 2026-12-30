package app.dwarf3scheduler.net

import app.dwarf3scheduler.core.DwarfTables
import app.dwarf3scheduler.core.ProtoWire
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class DeviceInfoResult(
    val connected: Boolean,
    val simulator: Boolean = false,
    val deviceId: Int = ProtoWire.DEFAULT_DWARF3_MODEL_ID,
    val deviceName: String = "DWARF 3",
    val macAddress: String = "",
    val wifiSsid: String = "",
    val sdCardAvailable: Boolean = true,
    val ip: String = "",
    val error: String? = null
)

data class GetAllSchedulesResult(
    val ok: Boolean,
    val simulator: Boolean = false,
    val code: Int = 0,
    val schedules: List<ProtoWire.WireSchedule> = emptyList(),
    val error: String? = null
)

data class SyncScheduleResult(
    val ok: Boolean,
    val simulator: Boolean = false,
    val code: Int = 0,
    val scheduleId: String = "",
    val conflictIds: List<String> = emptyList(),
    val canReplace: Boolean = false,
    val tooEarly: Boolean = false,
    val error: String? = null
)

data class ActionResult(
    val ok: Boolean,
    val simulator: Boolean = false,
    val code: Int = 0,
    val id: String = "",
    val error: String? = null
)

/**
 * Direct phone-to-DWARF 3 Wi-Fi client: HTTP /deviceInfo (:8082) + WebSocket Module 13 (:9900),
 * plus an in-memory Simulator Mode that exercises real protobuf round-trips & firmware constraints.
 */
class Dwarf3Client(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()
) {
    private val simSchedules = mutableListOf<ProtoWire.WireSchedule>()

    suspend fun getDeviceInfo(
        ip: String,
        httpPort: Int = 8082,
        simulatorMode: Boolean = false
    ): DeviceInfoResult = withContext(Dispatchers.IO) {
        if (simulatorMode) {
            return@withContext DeviceInfoResult(
                connected = true,
                simulator = true,
                deviceId = ProtoWire.DEFAULT_DWARF3_MODEL_ID,
                deviceName = "DWARF3_SIMULATOR",
                macAddress = "D3:00:51:00:1A:2B",
                wifiSsid = "Home-WiFi-5G",
                sdCardAvailable = true,
                ip = ip
            )
        }
        val url = "http://$ip:$httpPort/deviceInfo"
        try {
            val req = Request.Builder()
                .url(url)
                .post("{}".toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext DeviceInfoResult(
                        connected = false,
                        ip = ip,
                        error = "HTTP ${resp.code} from $url"
                    )
                }
                val bodyStr = resp.body?.string().orEmpty()
                val root = if (bodyStr.isNotBlank()) JSONObject(bodyStr) else JSONObject()
                val rawData = root.opt("data")
                val data = when (rawData) {
                    is JSONObject -> rawData
                    is String -> try { JSONObject(rawData) } catch (_: Exception) { JSONObject() }
                    else -> JSONObject()
                }
                val devId = data.optInt("deviceId", ProtoWire.DEFAULT_DWARF3_MODEL_ID)
                DeviceInfoResult(
                    connected = true,
                    simulator = false,
                    deviceId = devId,
                    deviceName = data.optString("deviceName", "DWARF 3").ifBlank { "DWARF 3" },
                    macAddress = data.optString("macAddress", ""),
                    wifiSsid = data.optString("wifiSsid", ""),
                    sdCardAvailable = data.optBoolean("sdCardAvailable", true),
                    ip = ip
                )
            }
        } catch (e: Exception) {
            DeviceInfoResult(
                connected = false,
                ip = ip,
                error = "Could not reach DWARF 3 at $ip:$httpPort (${e.message ?: e.javaClass.simpleName})"
            )
        }
    }

    suspend fun wsExchange(
        ip: String,
        wsPort: Int = 9900,
        cmd: Int,
        payloadBytes: ByteArray,
        clientId: String = ProtoWire.DEFAULT_CLIENT_ID,
        timeoutMs: Long = 8000L
    ): ProtoWire.WsPacket = withContext(Dispatchers.IO) {
        val wirePkt = ProtoWire.encodeWsPacket(
            cmd = cmd,
            data = payloadBytes,
            moduleId = ProtoWire.MODULE_SHOOTING_SCHEDULE,
            typeId = ProtoWire.TYPE_REQUEST,
            clientId = clientId
        )
        val deferred = CompletableDeferred<ProtoWire.WsPacket>()
        val req = Request.Builder().url("ws://$ip:$wsPort").build()
        var wsRef: WebSocket? = null
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(wirePkt.toByteString())
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                try {
                    val pkt = ProtoWire.decodeWsPacket(bytes.toByteArray())
                    if (pkt.cmd == cmd) {
                        deferred.complete(pkt)
                        webSocket.close(1000, "done")
                    }
                } catch (e: Exception) {
                    if (!deferred.isCompleted) deferred.completeExceptionally(e)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (!deferred.isCompleted) deferred.completeExceptionally(t)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!deferred.isCompleted) {
                    deferred.completeExceptionally(IllegalStateException("WebSocket closed before reply ($code $reason)"))
                }
            }
        }
        wsRef = httpClient.newWebSocket(req, listener)
        try {
            withTimeout(timeoutMs) {
                deferred.await()
            }
        } finally {
            wsRef.cancel()
        }
    }

    suspend fun getAllSchedules(
        ip: String,
        wsPort: Int = 9900,
        simulatorMode: Boolean = false
    ): GetAllSchedulesResult {
        if (simulatorMode) {
            return GetAllSchedulesResult(ok = true, simulator = true, code = 0, schedules = simSchedules.toList())
        }
        return try {
            val pkt = wsExchange(ip, wsPort, ProtoWire.CMD_GET_ALL_SHOOTING_SCHEDULE, ProtoWire.encodeReqGetAllSchedules())
            val res = ProtoWire.decodeResGetAllSchedules(pkt.data)
            GetAllSchedulesResult(
                ok = res.code == 0,
                simulator = false,
                code = res.code,
                schedules = res.schedules,
                error = if (res.code == 0) null else DwarfTables.describeError(res.code)
            )
        } catch (e: Exception) {
            GetAllSchedulesResult(ok = false, code = -1, error = e.message ?: "WebSocket error")
        }
    }

    suspend fun syncSchedule(
        ip: String,
        wsPort: Int = 9900,
        wireSchedule: ProtoWire.WireSchedule,
        replace: Boolean = false,
        simulatorMode: Boolean = false
    ): SyncScheduleResult {
        if (simulatorMode) {
            val rt = ProtoWire.decodeShootingSchedule(ProtoWire.encodeShootingSchedule(wireSchedule))
            val nowS = System.currentTimeMillis() / 1000L
            if (rt.endTime <= nowS) {
                return SyncScheduleResult(ok = false, simulator = true, code = -16301, error = DwarfTables.describeError(-16301))
            }
            if (ProtoWire.isTooEarlyForDevice(rt.startTime, nowS)) {
                return SyncScheduleResult(ok = false, simulator = true, code = -16308, tooEarly = true, error = DwarfTables.describeError(-16308))
            }
            val conflicts = simSchedules.filter { s ->
                s.scheduleId != rt.scheduleId &&
                    s.startTime < rt.endTime + 300L &&
                    rt.startTime < s.endTime + 300L
            }.map { it.scheduleId }
            if (conflicts.isNotEmpty() && !replace) {
                return SyncScheduleResult(
                    ok = false,
                    simulator = true,
                    code = -16302,
                    conflictIds = conflicts,
                    canReplace = true,
                    error = DwarfTables.describeError(-16302)
                )
            }
            simSchedules.removeAll { it.scheduleId == rt.scheduleId || it.scheduleId in conflicts }
            simSchedules.add(rt)
            return SyncScheduleResult(ok = true, simulator = true, code = 0, scheduleId = rt.scheduleId)
        }

        return try {
            val cmd = if (replace) ProtoWire.CMD_REPLACE_SHOOTING_SCHEDULE else ProtoWire.CMD_SYNC_SHOOTING_SCHEDULE
            val pkt = wsExchange(ip, wsPort, cmd, ProtoWire.encodeReqSyncSchedule(wireSchedule))
            val res = ProtoWire.decodeResSyncSchedule(pkt.data)
            SyncScheduleResult(
                ok = res.code == 0,
                simulator = false,
                code = res.code,
                scheduleId = res.shootingSchedule?.scheduleId?.ifBlank { wireSchedule.scheduleId } ?: wireSchedule.scheduleId,
                conflictIds = res.conflictIds,
                canReplace = res.canReplace,
                tooEarly = res.code == -16308,
                error = if (res.code == 0) null else DwarfTables.describeError(res.code)
            )
        } catch (e: Exception) {
            SyncScheduleResult(ok = false, code = -1, error = e.message ?: "WebSocket sync failed")
        }
    }

    suspend fun deleteSchedule(
        ip: String,
        wsPort: Int = 9900,
        scheduleId: String,
        password: String = "",
        simulatorMode: Boolean = false
    ): ActionResult {
        if (simulatorMode) {
            simSchedules.removeAll { it.scheduleId == scheduleId }
            return ActionResult(ok = true, simulator = true, code = 0, id = scheduleId)
        }
        return try {
            val pkt = wsExchange(ip, wsPort, ProtoWire.CMD_DELETE_SHOOTING_SCHEDULE, ProtoWire.encodeReqIdPassword(scheduleId, password))
            val res = ProtoWire.decodeResIdCode(pkt.data)
            ActionResult(
                ok = res.code == 0,
                simulator = false,
                code = res.code,
                id = res.id.ifBlank { scheduleId },
                error = if (res.code == 0) null else DwarfTables.describeError(res.code)
            )
        } catch (e: Exception) {
            ActionResult(ok = false, code = -1, id = scheduleId, error = e.message ?: "Delete failed")
        }
    }

    suspend fun cancelSchedule(
        ip: String,
        wsPort: Int = 9900,
        scheduleId: String,
        password: String = "",
        simulatorMode: Boolean = false
    ): ActionResult {
        if (simulatorMode) {
            simSchedules.removeAll { it.scheduleId == scheduleId }
            return ActionResult(ok = true, simulator = true, code = 0, id = scheduleId)
        }
        return try {
            val pkt = wsExchange(ip, wsPort, ProtoWire.CMD_CANCEL_SHOOTING_SCHEDULE, ProtoWire.encodeReqIdPassword(scheduleId, password))
            val res = ProtoWire.decodeResIdCode(pkt.data)
            ActionResult(
                ok = res.code == 0,
                simulator = false,
                code = res.code,
                id = res.id.ifBlank { scheduleId },
                error = if (res.code == 0) null else DwarfTables.describeError(res.code)
            )
        } catch (e: Exception) {
            ActionResult(ok = false, code = -1, id = scheduleId, error = e.message ?: "Cancel failed")
        }
    }
}
