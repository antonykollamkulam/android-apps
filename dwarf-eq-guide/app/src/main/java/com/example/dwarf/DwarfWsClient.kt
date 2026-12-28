package com.example.dwarf

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class ConnectionPhase { DISCONNECTED, CONNECTING, CONNECTED, ERROR }

data class DwarfLiveState(
    val host: String = DwarfProtocol.DEFAULT_AP_HOST,
    val phase: ConnectionPhase = ConnectionPhase.DISCONNECTED,
    val statusMessage: String = "Not connected to Dwarf 3 Wi-Fi",
    val batteryPercent: Int? = null,
    val bodyMode: DwarfProtocol.BodyMode = DwarfProtocol.BodyMode.UNKNOWN,
    val eqSolvingRunning: Boolean = false,
    val lastEqResult: DwarfProtocol.EqSolveResult? = null,
    val eqStatusMessage: String? = null,
    val gotoTargetName: String? = null,
    val gotoRunning: Boolean = false,
    val gotoStatusMessage: String? = null
)

/**
 * Real Dwarf 3 WebSocket control-plane client (`ws://<host>:9900/`).
 *
 * Implements the verified DWARFLAB binary protobuf WsPacket protocol:
 * - Session handshake: Master lock (13004), UTC time (13000), Timezone (13001)
 * - Real EQ Polar Solving: CMD_ASTRO_START_EQ_SOLVING (11018) / STOP (11019)
 * - Real One-Click DSO GoTo: CMD_ASTRO_START_ONE_CLICK_GOTO_DSO (11013) / STOP (11015)
 * - Live notifications: battery (15201), EQ solving state (15239), body EQ/AZ mode (15262), GoTo state (15211)
 */
class DwarfWsClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // keep WebSocket open indefinitely
        .pingInterval(15, TimeUnit.SECONDS)
        .build()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(DwarfLiveState())
    val state: StateFlow<DwarfLiveState> = _state.asStateFlow()

    private var webSocket: WebSocket? = null
    private val pending = ConcurrentHashMap<Pair<Int, Int>, CompletableDeferred<DwarfProtocol.WsPacket>>()

    fun connect(host: String) {
        val cleanHost = host.trim().ifBlank { DwarfProtocol.DEFAULT_AP_HOST }
        disconnect(silent = true)

        _state.update {
            it.copy(
                host = cleanHost,
                phase = ConnectionPhase.CONNECTING,
                statusMessage = "Connecting to ws://$cleanHost:${DwarfProtocol.DEFAULT_WS_PORT}..."
            )
        }

        val url = "ws://$cleanHost:${DwarfProtocol.DEFAULT_WS_PORT}/?client_id=${DwarfProtocol.DEFAULT_CLIENT_ID}"
        val req = Request.Builder().url(url).build()

        webSocket = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _state.update {
                    it.copy(
                        phase = ConnectionPhase.CONNECTED,
                        statusMessage = "Connected to Dwarf 3 ($cleanHost)"
                    )
                }
                scope.launch { performHandshake() }
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handleIncoming(bytes.toByteArray())
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val msg = t.message ?: "Connection failed"
                failAllPending(IllegalStateException(msg))
                _state.update {
                    it.copy(
                        phase = ConnectionPhase.ERROR,
                        eqSolvingRunning = false,
                        gotoRunning = false,
                        statusMessage = "Could not connect to $cleanHost:9900 ($msg). Join Dwarf 3 Wi-Fi or check STA IP."
                    )
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                failAllPending(IllegalStateException("WebSocket closed"))
                _state.update {
                    it.copy(
                        phase = ConnectionPhase.DISCONNECTED,
                        eqSolvingRunning = false,
                        gotoRunning = false,
                        statusMessage = "Disconnected from Dwarf 3"
                    )
                }
            }
        })
    }

    fun disconnect(silent: Boolean = false) {
        runCatching { webSocket?.close(1000, "User disconnected") }
        webSocket = null
        failAllPending(IllegalStateException("Disconnected"))
        if (!silent) {
            _state.update {
                it.copy(
                    phase = ConnectionPhase.DISCONNECTED,
                    eqSolvingRunning = false,
                    gotoRunning = false,
                    statusMessage = "Disconnected"
                )
            }
        }
    }

    private suspend fun performHandshake() {
        // 1. Acquire master control lock
        runCatching {
            sendCommand(
                moduleId = DwarfProtocol.MODULE_SYSTEM,
                cmd = DwarfProtocol.CMD_SYSTEM_SET_MASTER,
                payload = DwarfProtocol.encodeSetMasterLock(true),
                timeoutMs = 5_000L
            )
        }
        // 2. Sync UTC epoch time and timezone offset
        val nowSec = System.currentTimeMillis() / 1000L
        val tz = TimeZone.getDefault()
        val offsetHours = tz.getOffset(System.currentTimeMillis()) / 3_600_000.0
        runCatching {
            sendCommand(
                moduleId = DwarfProtocol.MODULE_SYSTEM,
                cmd = DwarfProtocol.CMD_SYSTEM_SET_TIME,
                payload = DwarfProtocol.encodeSetTime(nowSec, offsetHours),
                timeoutMs = 5_000L
            )
        }
        runCatching {
            sendCommand(
                moduleId = DwarfProtocol.MODULE_SYSTEM,
                cmd = DwarfProtocol.CMD_SYSTEM_SET_TIME_ZONE,
                payload = DwarfProtocol.encodeSetTimezone(tz.id),
                timeoutMs = 5_000L
            )
        }
    }

    /**
     * Trigger real Dwarf 3 EQ Polar Alignment solving (CMD_ASTRO_START_EQ_SOLVING = 11018).
     * Dwarf 3 slews, captures & plate-solves the sky, and returns exact (azi_err, alt_err) in degrees.
     */
    suspend fun startEqSolving(latDeg: Double, lonDeg: Double): Result<DwarfProtocol.EqSolveResult> {
        if (_state.value.phase != ConnectionPhase.CONNECTED) {
            return Result.failure(IllegalStateException("Connect to Dwarf 3 Wi-Fi first."))
        }
        _state.update {
            it.copy(
                eqSolvingRunning = true,
                eqStatusMessage = "Dwarf 3 is capturing and plate-solving sky frames for EQ polar alignment (takes 15–45s)..."
            )
        }
        return runCatching {
            val resp = sendCommand(
                moduleId = DwarfProtocol.MODULE_ASTRO,
                cmd = DwarfProtocol.CMD_ASTRO_START_EQ_SOLVING,
                payload = DwarfProtocol.encodeStartEqSolving(lon = lonDeg, lat = latDeg),
                timeoutMs = 90_000L
            )
            val eq = DwarfProtocol.decodeStartEqSolvingResponse(resp.data)
            _state.update {
                it.copy(
                    eqSolvingRunning = false,
                    lastEqResult = eq,
                    eqStatusMessage = if (eq.isSuccess) {
                        "EQ polar solve complete!"
                    } else {
                        DwarfProtocol.describeErrorCode(eq.code)
                    }
                )
            }
            eq
        }.onFailure { err ->
            _state.update {
                it.copy(
                    eqSolvingRunning = false,
                    eqStatusMessage = "EQ solve error: ${err.message}"
                )
            }
        }
    }

    suspend fun stopEqSolving() {
        if (_state.value.phase != ConnectionPhase.CONNECTED) return
        runCatching {
            sendCommand(
                moduleId = DwarfProtocol.MODULE_ASTRO,
                cmd = DwarfProtocol.CMD_ASTRO_STOP_EQ_SOLVING,
                payload = ByteArray(0),
                timeoutMs = 5_000L
            )
        }
        _state.update { it.copy(eqSolvingRunning = false, eqStatusMessage = "EQ solving stopped.") }
    }

    /**
     * Trigger real Dwarf 3 One-Click DSO GoTo (CMD_ASTRO_START_ONE_CLICK_GOTO_DSO = 11013).
     */
    suspend fun startOneClickGotoDso(
        targetName: String,
        raHours: Double,
        decDeg: Double,
        latDeg: Double,
        lonDeg: Double
    ): Result<DwarfProtocol.OneClickGotoResult> {
        if (_state.value.phase != ConnectionPhase.CONNECTED) {
            return Result.failure(IllegalStateException("Connect to Dwarf 3 Wi-Fi first."))
        }
        _state.update {
            it.copy(
                gotoTargetName = targetName,
                gotoRunning = true,
                gotoStatusMessage = "Slewing & plate-solving to $targetName..."
            )
        }
        return runCatching {
            val resp = sendCommand(
                moduleId = DwarfProtocol.MODULE_ASTRO,
                cmd = DwarfProtocol.CMD_ASTRO_START_ONE_CLICK_GOTO_DSO,
                payload = DwarfProtocol.encodeOneClickGotoDso(
                    raHours = raHours,
                    decDeg = decDeg,
                    targetName = targetName,
                    lon = lonDeg,
                    lat = latDeg,
                    gotoOnly = true
                ),
                timeoutMs = 120_000L
            )
            val res = DwarfProtocol.decodeOneClickGotoResponse(resp.data)
            _state.update {
                it.copy(
                    gotoRunning = !res.allEnd && res.code == 0,
                    gotoStatusMessage = if (res.code == 0) {
                        if (res.allEnd) "Centered & tracking $targetName!" else "GoTo step ${res.step} in progress..."
                    } else {
                        DwarfProtocol.describeErrorCode(res.code)
                    }
                )
            }
            res
        }.onFailure { err ->
            _state.update {
                it.copy(
                    gotoRunning = false,
                    gotoStatusMessage = "GoTo failed: ${err.message}"
                )
            }
        }
    }

    suspend fun stopGoto() {
        if (_state.value.phase != ConnectionPhase.CONNECTED) return
        runCatching {
            sendCommand(
                moduleId = DwarfProtocol.MODULE_ASTRO,
                cmd = DwarfProtocol.CMD_ASTRO_STOP_ONE_CLICK_GOTO,
                payload = ByteArray(0),
                timeoutMs = 5_000L
            )
        }
        _state.update { it.copy(gotoRunning = false, gotoStatusMessage = "GoTo stopped.") }
    }

    private suspend fun sendCommand(
        moduleId: Int,
        cmd: Int,
        payload: ByteArray,
        timeoutMs: Long
    ): DwarfProtocol.WsPacket {
        val ws = webSocket ?: throw IllegalStateException("Not connected to Dwarf 3")
        val key = moduleId to cmd
        val deferred = CompletableDeferred<DwarfProtocol.WsPacket>()
        pending[key] = deferred

        val packet = DwarfProtocol.WsPacket(
            moduleId = moduleId,
            cmd = cmd,
            type = DwarfProtocol.TYPE_REQUEST,
            data = payload
        ).encode()

        if (!ws.send(packet.toByteString())) {
            pending.remove(key)
            throw IllegalStateException("Failed to send WebSocket command $cmd")
        }
        return try {
            withTimeout(timeoutMs) { deferred.await() }
        } finally {
            pending.remove(key)
        }
    }

    private fun handleIncoming(bytes: ByteArray) {
        val pkt = runCatching { DwarfProtocol.WsPacket.decode(bytes) }.getOrNull() ?: return
        if (pkt.type == DwarfProtocol.TYPE_RESPONSE || pkt.type == DwarfProtocol.TYPE_NOTIFICATION_RESPONSE) {
            pending.remove(pkt.moduleId to pkt.cmd)?.complete(pkt)
            return
        }
        if (pkt.type == DwarfProtocol.TYPE_NOTIFICATION || pkt.moduleId == DwarfProtocol.MODULE_NOTIFY) {
            when (pkt.cmd) {
                DwarfProtocol.CMD_NOTIFY_ELE -> {
                    DwarfProtocol.decodeBatteryNotify(pkt.data)?.let { pct ->
                        _state.update { it.copy(batteryPercent = pct) }
                    }
                }
                DwarfProtocol.CMD_NOTIFY_BODY_STATUS -> {
                    val mode = DwarfProtocol.decodeBodyStatus(pkt.data)
                    _state.update { it.copy(bodyMode = mode) }
                }
                DwarfProtocol.CMD_NOTIFY_EQ_SOLVING_STATE -> {
                    val op = DwarfProtocol.decodeEqSolvingState(pkt.data)
                    _state.update {
                        it.copy(
                            eqSolvingRunning = op == DwarfProtocol.OpState.RUNNING,
                            eqStatusMessage = when (op) {
                                DwarfProtocol.OpState.RUNNING -> "Dwarf 3 EQ plate-solving running..."
                                DwarfProtocol.OpState.STOPPING -> "Stopping EQ solve..."
                                DwarfProtocol.OpState.STOPPED -> "EQ solve stopped."
                                DwarfProtocol.OpState.IDLE -> it.eqStatusMessage
                            }
                        )
                    }
                }
                DwarfProtocol.CMD_NOTIFY_STATE_ASTRO_GOTO -> {
                    val (st, target) = DwarfProtocol.decodeGotoStateNotify(pkt.data)
                    _state.update {
                        it.copy(
                            gotoTargetName = target.ifBlank { it.gotoTargetName },
                            gotoRunning = st == 1 || st == 4,
                            gotoStatusMessage = when (st) {
                                1 -> "Slewing to ${target.ifBlank { "target" }}..."
                                4 -> "Plate-solving sky around ${target.ifBlank { "target" }}..."
                                3 -> "GoTo stopped."
                                else -> it.gotoStatusMessage
                            }
                        )
                    }
                }
            }
        }
    }

    private fun failAllPending(error: Throwable) {
        val keys = pending.keys.toList()
        for (k in keys) {
            pending.remove(k)?.completeExceptionally(error)
        }
    }
}
