package com.example.dwarf

/**
 * Verified Dwarf 3 WebSocket & BLE protobuf message definitions (DWARFLAB firmware protocol).
 */
object DwarfProtocol {
    const val DEFAULT_AP_HOST = "192.168.88.1"
    const val DEFAULT_WS_PORT = 9900
    const val DEFAULT_CLIENT_ID = "0000DAF3-0000-1000-8000-00805F9B34FB"
    const val DEFAULT_BLE_PASSWORD = "DWARF_12345678"

    const val BLE_CHARACTERISTIC_UUID = "00009999-0000-1000-8000-00805f9b34fb"
    val BLE_SERVICE_UUIDS = listOf(
        "0000daf3-0000-1000-8000-00805f9b34fb", // Dwarf 3
        "0000daf2-0000-1000-8000-00805f9b34fb", // Dwarf II
        "0000daf4-0000-1000-8000-00805f9b34fb"  // Dwarf Mini
    )

    // Module IDs (protocol.proto)
    const val MODULE_CAMERA_TELE = 1
    const val MODULE_ASTRO = 3
    const val MODULE_SYSTEM = 4
    const val MODULE_NOTIFY = 9

    // Message types
    const val TYPE_REQUEST = 0
    const val TYPE_RESPONSE = 1
    const val TYPE_NOTIFICATION = 2
    const val TYPE_NOTIFICATION_RESPONSE = 3

    // Commands (websocket-code-registry)
    const val CMD_ASTRO_START_CALIBRATION = 11000
    const val CMD_ASTRO_STOP_CALIBRATION = 11001
    const val CMD_ASTRO_START_GOTO_DSO = 11002
    const val CMD_ASTRO_STOP_GOTO = 11004
    const val CMD_ASTRO_START_ONE_CLICK_GOTO_DSO = 11013
    const val CMD_ASTRO_STOP_ONE_CLICK_GOTO = 11015
    const val CMD_ASTRO_START_EQ_SOLVING = 11018
    const val CMD_ASTRO_STOP_EQ_SOLVING = 11019

    const val CMD_SYSTEM_SET_TIME = 13000
    const val CMD_SYSTEM_SET_TIME_ZONE = 13001
    const val CMD_SYSTEM_SET_MASTER = 13004

    // Notifications (notify.proto)
    const val CMD_NOTIFY_ELE = 15201
    const val CMD_NOTIFY_STATE_ASTRO_CALIBRATION = 15210
    const val CMD_NOTIFY_STATE_ASTRO_GOTO = 15211
    const val CMD_NOTIFY_STATE_ASTRO_TRACKING = 15212
    const val CMD_NOTIFY_EQ_SOLVING_STATE = 15239
    const val CMD_NOTIFY_CALIBRATION_RESULT = 15256
    const val CMD_NOTIFY_BODY_STATUS = 15262

    // BLE frame constants
    private const val BLE_FRAME_HEADER = 0xAA.toByte()
    private const val BLE_FRAME_END = 0x0D.toByte()
    private const val BLE_PROTOCOL_ID = 0x01.toByte()

    data class WsPacket(
        val majorVersion: Int = 1,
        val minorVersion: Int = 2,
        val deviceId: Int = 1,
        val moduleId: Int,
        val cmd: Int,
        val type: Int = TYPE_REQUEST,
        val data: ByteArray = ByteArray(0),
        val clientId: String = DEFAULT_CLIENT_ID
    ) {
        fun encode(): ByteArray = ProtoWire.Encoder().apply {
            writeVarintField(1, majorVersion.toLong())
            writeVarintField(2, minorVersion.toLong())
            writeVarintField(3, deviceId.toLong())
            writeVarintField(4, moduleId.toLong())
            writeVarintField(5, cmd.toLong())
            writeVarintField(6, type.toLong())
            writeBytesField(7, data)
            writeStringField(8, clientId)
        }.toByteArray()

        companion object {
            fun decode(bytes: ByteArray): WsPacket {
                var major = 1
                var minor = 2
                var devId = 1
                var modId = 0
                var cmd = 0
                var type = 0
                var data = ByteArray(0)
                var clientId = ""
                for (f in ProtoWire.decode(bytes)) {
                    when (f.number) {
                        1 -> major = f.asInt()
                        2 -> minor = f.asInt()
                        3 -> devId = f.asInt()
                        4 -> modId = f.asInt()
                        5 -> cmd = f.asInt()
                        6 -> type = f.asInt()
                        7 -> data = f.bytes
                        8 -> clientId = f.asString()
                    }
                }
                return WsPacket(major, minor, devId, modId, cmd, type, data, clientId)
            }
        }
    }

    data class EqSolveResult(
        val aziErrDeg: Double,
        val altErrDeg: Double,
        val code: Int
    ) {
        val isSuccess: Boolean get() = code == 0
    }

    data class OneClickGotoResult(
        val step: Int,
        val code: Int,
        val allEnd: Boolean
    )

    data class BleConfigResult(
        val cmd: Int,
        val code: Int,
        val wifiMode: Int, // 1 = AP, 2 = STA
        val ssid: String,
        val ip: String
    ) {
        val modeLabel: String
            get() = when (wifiMode) {
                1 -> "AP Mode"
                2 -> "STA Mode"
                else -> "Wi-Fi"
            }
    }

    enum class BodyMode { UNKNOWN, EQ_MODE, AZI_MODE }
    enum class OpState { IDLE, RUNNING, STOPPING, STOPPED }

    fun encodeSetMasterLock(lock: Boolean): ByteArray = ProtoWire.Encoder().apply {
        writeBoolField(1, lock)
    }.toByteArray()

    fun encodeSetTime(epochSeconds: Long, timezoneOffsetHours: Double): ByteArray = ProtoWire.Encoder().apply {
        writeVarintField(1, epochSeconds)
        writeDoubleField(2, timezoneOffsetHours)
    }.toByteArray()

    fun encodeSetTimezone(tzId: String): ByteArray = ProtoWire.Encoder().apply {
        writeStringField(1, tzId)
    }.toByteArray()

    /** ReqStartEqSolving { double lon = 1; double lat = 2; optional bool use_calibration = 3; } */
    fun encodeStartEqSolving(lon: Double, lat: Double): ByteArray = ProtoWire.Encoder().apply {
        writeDoubleFieldAlways(1, lon)
        writeDoubleFieldAlways(2, lat)
    }.toByteArray()

    /** ResStartEqSolving { double azi_err = 1; double alt_err = 2; int32 code = 3; } */
    fun decodeStartEqSolvingResponse(bytes: ByteArray): EqSolveResult {
        var azi = 0.0
        var alt = 0.0
        var code = 0
        for (f in ProtoWire.decode(bytes)) {
            when (f.number) {
                1 -> azi = f.asDouble()
                2 -> alt = f.asDouble()
                3 -> code = f.asInt()
            }
        }
        return EqSolveResult(aziErrDeg = azi, altErrDeg = alt, code = code)
    }

    /**
     * ReqOneClickGotoDSO { double ra = 1 (hours); double dec = 2 (deg); string target_name = 3;
     * double lon = 4; double lat = 5; int32 shooting_mode = 6; bool goto_only = 7; }
     */
    fun encodeOneClickGotoDso(
        raHours: Double,
        decDeg: Double,
        targetName: String,
        lon: Double,
        lat: Double,
        gotoOnly: Boolean = true
    ): ByteArray = ProtoWire.Encoder().apply {
        writeDoubleFieldAlways(1, raHours)
        writeDoubleFieldAlways(2, decDeg)
        writeStringField(3, targetName)
        writeDoubleFieldAlways(4, lon)
        writeDoubleFieldAlways(5, lat)
        writeVarintField(6, 2L) // DSO shooting mode = 2
        writeBoolField(7, gotoOnly)
    }.toByteArray()

    fun decodeOneClickGotoResponse(bytes: ByteArray): OneClickGotoResult {
        var step = 0
        var code = 0
        var allEnd = false
        for (f in ProtoWire.decode(bytes)) {
            when (f.number) {
                1 -> step = f.asInt()
                2 -> code = f.asInt()
                3 -> allEnd = f.asBool()
            }
        }
        return OneClickGotoResult(step, code, allEnd)
    }

    fun decodeComResponseCode(bytes: ByteArray): Int {
        for (f in ProtoWire.decode(bytes)) {
            if (f.number == 1) return f.asInt()
        }
        return 0
    }

    fun decodeBatteryNotify(bytes: ByteArray): Int? {
        for (f in ProtoWire.decode(bytes)) {
            if (f.number == 1) return f.asInt().coerceIn(0, 100)
        }
        return null
    }

    fun decodeEqSolvingState(bytes: ByteArray): OpState {
        for (f in ProtoWire.decode(bytes)) {
            if (f.number == 1) {
                return when (f.asInt()) {
                    1 -> OpState.RUNNING
                    2 -> OpState.STOPPING
                    3 -> OpState.STOPPED
                    else -> OpState.IDLE
                }
            }
        }
        return OpState.IDLE
    }

    fun decodeBodyStatus(bytes: ByteArray): BodyMode {
        for (f in ProtoWire.decode(bytes)) {
            if (f.number == 1) {
                return when (f.asInt()) {
                    1 -> BodyMode.EQ_MODE
                    2 -> BodyMode.AZI_MODE
                    else -> BodyMode.UNKNOWN
                }
            }
        }
        return BodyMode.UNKNOWN
    }

    fun decodeGotoStateNotify(bytes: ByteArray): Pair<Int, String> {
        var state = 0
        var target = ""
        for (f in ProtoWire.decode(bytes)) {
            when (f.number) {
                1 -> state = f.asInt()
                2 -> target = f.asString()
            }
        }
        return state to target
    }

    // ---- BLE Framing ----

    fun buildBleGetConfigFrame(
        blePassword: String = DEFAULT_BLE_PASSWORD,
        clientId: String = DEFAULT_CLIENT_ID
    ): ByteArray {
        val payload = ProtoWire.Encoder().apply {
            writeVarintField(1, 1L) // cmd = 1 (ReqGetconfig)
            writeStringField(2, blePassword)
            writeStringField(3, clientId)
        }.toByteArray()
        return buildBleFrame(cmd = 1, payload = payload)
    }

    fun buildBleFrame(cmd: Int, payload: ByteArray): ByteArray {
        val core = ByteArray(9 + payload.size)
        core[0] = BLE_FRAME_HEADER
        core[1] = BLE_PROTOCOL_ID
        core[2] = (cmd and 0xFF).toByte()
        core[3] = 0x00 // package_id
        core[4] = 0x01 // total_id
        core[5] = 0x00 // reserved1
        core[6] = 0x00 // reserved2
        core[7] = ((payload.size ushr 8) and 0xFF).toByte()
        core[8] = (payload.size and 0xFF).toByte()
        System.arraycopy(payload, 0, core, 9, payload.size)
        val crc = ProtoWire.crc16Modbus(core)
        val frame = ByteArray(core.size + 3)
        System.arraycopy(core, 0, frame, 0, core.size)
        frame[core.size] = ((crc ushr 8) and 0xFF).toByte()
        frame[core.size + 1] = (crc and 0xFF).toByte()
        frame[core.size + 2] = BLE_FRAME_END
        return frame
    }

    /** Parse a complete BLE frame and decode ResGetconfig (cmd = 1). */
    fun parseBleGetConfigFrame(frame: ByteArray): BleConfigResult? {
        if (frame.size < 12) return null
        if (frame[0] != BLE_FRAME_HEADER || frame.last() != BLE_FRAME_END) return null
        val payloadLen = ((frame[7].toInt() and 0xFF) shl 8) or (frame[8].toInt() and 0xFF)
        if (9 + payloadLen + 3 > frame.size) return null
        val expectedCrc = ((frame[9 + payloadLen].toInt() and 0xFF) shl 8) or
            (frame[10 + payloadLen].toInt() and 0xFF)
        val actualCrc = ProtoWire.crc16Modbus(frame, 0, 9 + payloadLen)
        if (expectedCrc != actualCrc) return null

        val payload = frame.copyOfRange(9, 9 + payloadLen)
        var cmd = 0
        var code = 0
        var wifiMode = 0
        var ssid = ""
        var ip = ""
        for (f in ProtoWire.decode(payload)) {
            when (f.number) {
                1 -> cmd = f.asInt()
                2 -> code = f.asInt()
                4 -> wifiMode = f.asInt()
                8 -> ssid = f.asString()
                10 -> ip = f.asString()
            }
        }
        return BleConfigResult(cmd = cmd, code = code, wifiMode = wifiMode, ssid = ssid, ip = ip)
    }

    fun describeErrorCode(code: Int): String = when (code) {
        0 -> "OK"
        -11500 -> "Plate solving failed — ensure clear dark sky and stars in focus."
        -11501 -> "Dwarf 3 astronomy module is busy — stop any active session first."
        -11504 -> "Polar calibration failed — check view of the sky and wedge angle."
        -11505 -> "GoTo failed — check horizon clearance and EQ calibration."
        -11513 -> "Calibration needed before GoTo."
        -11516 -> "EQ polar solving failed (code -11516) — make sure the lens has a clear view of stars at night."
        -14518, -14519 -> "Mount hit motor limit — adjust tripod azimuth slightly and retry."
        else -> "Dwarf 3 returned error code $code"
    }
}
