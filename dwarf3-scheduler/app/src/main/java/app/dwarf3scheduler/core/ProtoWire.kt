package app.dwarf3scheduler.core

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/**
 * Zero-dependency Protobuf wire codec for DWARF 3 WsPacket & MODULE_SHOOTING_SCHEDULE (Module 13),
 * plus BLE GetConfig framing (reused from Dwarf EQ Guide).
 *
 * Matches exact field numbers, wire types, and V3 envelope header (version 1.20, device_id 4,
 * client_id 0000DAF2-...) from stevejcl/dwarf_python_api and dwarf3-scheduler/dwarf3/proto_wire.py.
 */
object ProtoWire {
    // V3 firmware WebSocket envelope constants (Module 13 Shooting Schedule)
    const val WS_MAJOR_VERSION = 1
    const val WS_MINOR_VERSION = 20
    const val WS_ENVELOPE_DEVICE_ID = 4
    const val DEFAULT_DWARF3_MODEL_ID = 2
    const val DEFAULT_CLIENT_ID = "0000DAF2-0000-1000-8000-00805F9B34FB"
    const val MODULE_SHOOTING_SCHEDULE = 13

    const val TYPE_REQUEST = 0
    const val TYPE_REPLY = 1
    const val TYPE_NOTIFY = 2
    const val TYPE_RESPONSE = 3

    const val CMD_SYNC_SHOOTING_SCHEDULE = 16100
    const val CMD_CANCEL_SHOOTING_SCHEDULE = 16101
    const val CMD_GET_ALL_SHOOTING_SCHEDULE = 16102
    const val CMD_GET_SHOOTING_SCHEDULE_BY_ID = 16103
    const val CMD_REPLACE_SHOOTING_SCHEDULE = 16105
    const val CMD_DELETE_SHOOTING_SCHEDULE = 16108

    const val MAX_ADVANCE_SYNC_SECONDS = 12L * 3600L

    // BLE constants (from verified Dwarf EQ Guide)
    const val DEFAULT_BLE_PASSWORD = "DWARF_12345678" // gitleaks:allow (public DwarfLab factory BLE default)
    const val BLE_CLIENT_ID = "0000DAF3-0000-1000-8000-00805F9B34FB"
    const val BLE_CHARACTERISTIC_UUID = "00009999-0000-1000-8000-00805f9b34fb"
    val BLE_SERVICE_UUIDS = listOf(
        "0000daf3-0000-1000-8000-00805f9b34fb", // Dwarf 3
        "0000daf2-0000-1000-8000-00805f9b34fb", // Dwarf II
        "0000daf4-0000-1000-8000-00805f9b34fb"  // Dwarf Mini
    )
    private const val BLE_FRAME_HEADER = 0xAA.toByte()
    private const val BLE_FRAME_END = 0x0D.toByte()
    private const val BLE_PROTOCOL_ID = 0x01.toByte()

    val SCHEDULE_STATE_LABELS = mapOf(
        0 to "Initialized",
        1 to "Planned",
        2 to "Shooting",
        3 to "Completed",
        4 to "Expired"
    )

    val TASK_STATE_LABELS = mapOf(
        0 to "Pending",
        1 to "Shooting",
        2 to "Success",
        3 to "Failed",
        4 to "Interrupted"
    )

    // ---- Low-level proto3 wire primitives ----

    private fun encodeVarint(value: Long, out: ByteArrayOutputStream) {
        var v = value
        while (true) {
            val b = (v and 0x7FL).toInt()
            v = v ushr 7
            if (v != 0L) {
                out.write(b or 0x80)
            } else {
                out.write(b)
                break
            }
        }
    }

    private fun decodeVarint(buf: ByteArray, startPos: Int): Pair<Long, Int> {
        var result = 0L
        var shift = 0
        var pos = startPos
        while (pos < buf.size) {
            val b = buf[pos++].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) return result to pos
            shift += 7
            if (shift > 64) throw IllegalArgumentException("Malformed varint")
        }
        throw IllegalArgumentException("Truncated varint in protobuf buffer")
    }

    private fun writeTag(fieldNo: Int, wireType: Int, out: ByteArrayOutputStream) {
        encodeVarint(((fieldNo shl 3) or wireType).toLong(), out)
    }

    private fun writeVarintField(fieldNo: Int, value: Long, out: ByteArrayOutputStream, force: Boolean = false) {
        if (value == 0L && !force) return
        writeTag(fieldNo, 0, out)
        encodeVarint(value, out)
    }

    private fun writeBytesField(fieldNo: Int, data: ByteArray, out: ByteArrayOutputStream, force: Boolean = false) {
        if (data.isEmpty() && !force) return
        writeTag(fieldNo, 2, out)
        encodeVarint(data.size.toLong(), out)
        out.write(data)
    }

    private fun writeStringField(fieldNo: Int, s: String, out: ByteArrayOutputStream) {
        if (s.isEmpty()) return
        writeBytesField(fieldNo, s.toByteArray(Charsets.UTF_8), out)
    }

    private data class RawField(val number: Int, val wireType: Int, val varint: Long = 0L, val bytes: ByteArray = ByteArray(0))

    private fun parseFields(buf: ByteArray): List<RawField> {
        val fields = mutableListOf<RawField>()
        var pos = 0
        while (pos < buf.size) {
            val (key, nextPos) = decodeVarint(buf, pos)
            pos = nextPos
            val fieldNo = (key ushr 3).toInt()
            val wireType = (key and 0x7L).toInt()
            when (wireType) {
                0 -> {
                    val (v, p2) = decodeVarint(buf, pos)
                    pos = p2
                    fields.add(RawField(fieldNo, 0, varint = v))
                }
                1 -> {
                    val end = min(pos + 8, buf.size)
                    fields.add(RawField(fieldNo, 1, bytes = buf.copyOfRange(pos, end)))
                    pos += 8
                }
                2 -> {
                    val (lenLong, p2) = decodeVarint(buf, pos)
                    val len = lenLong.toInt()
                    pos = p2
                    fields.add(RawField(fieldNo, 2, bytes = buf.copyOfRange(pos, pos + len)))
                    pos += len
                }
                5 -> {
                    val end = min(pos + 4, buf.size)
                    fields.add(RawField(fieldNo, 5, bytes = buf.copyOfRange(pos, end)))
                    pos += 4
                }
                else -> throw IllegalArgumentException("Unsupported protobuf wire type $wireType")
            }
        }
        return fields
    }

    // ---- WsPacket (base.proto) ----

    data class WsPacket(
        val majorVersion: Int = WS_MAJOR_VERSION,
        val minorVersion: Int = WS_MINOR_VERSION,
        val deviceId: Int = WS_ENVELOPE_DEVICE_ID,
        val moduleId: Int = MODULE_SHOOTING_SCHEDULE,
        val cmd: Int,
        val type: Int = TYPE_REQUEST,
        val data: ByteArray = ByteArray(0),
        val clientId: String = DEFAULT_CLIENT_ID
    )

    fun encodeWsPacket(
        cmd: Int,
        data: ByteArray,
        moduleId: Int = MODULE_SHOOTING_SCHEDULE,
        typeId: Int = TYPE_REQUEST,
        clientId: String = DEFAULT_CLIENT_ID,
        deviceId: Int = WS_ENVELOPE_DEVICE_ID,
        majorVersion: Int = WS_MAJOR_VERSION,
        minorVersion: Int = WS_MINOR_VERSION
    ): ByteArray {
        val out = ByteArrayOutputStream()
        writeVarintField(1, majorVersion.toLong(), out)
        writeVarintField(2, minorVersion.toLong(), out)
        writeVarintField(3, deviceId.toLong(), out)
        writeVarintField(4, moduleId.toLong(), out)
        writeVarintField(5, cmd.toLong(), out)
        writeVarintField(6, typeId.toLong(), out)
        writeBytesField(7, data, out)
        writeStringField(8, clientId, out)
        return out.toByteArray()
    }

    fun decodeWsPacket(buf: ByteArray): WsPacket {
        var major = 0
        var minor = 0
        var devId = 0
        var modId = 0
        var cmd = 0
        var type = 0
        var data = ByteArray(0)
        var clientId = ""
        for (f in parseFields(buf)) {
            when {
                f.number == 1 && f.wireType == 0 -> major = f.varint.toInt()
                f.number == 2 && f.wireType == 0 -> minor = f.varint.toInt()
                f.number == 3 && f.wireType == 0 -> devId = f.varint.toInt()
                f.number == 4 && f.wireType == 0 -> modId = f.varint.toInt()
                f.number == 5 && f.wireType == 0 -> cmd = f.varint.toInt()
                f.number == 6 && f.wireType == 0 -> type = f.varint.toInt()
                f.number == 7 && f.wireType == 2 -> data = f.bytes
                f.number == 8 && f.wireType == 2 -> clientId = String(f.bytes, Charsets.UTF_8)
            }
        }
        return WsPacket(major, minor, devId, modId, cmd, type, data, clientId)
    }

    // ---- ShootingTaskMsg & ShootingScheduleMsg (shooting_schedule.proto) ----

    data class WireTask(
        val scheduleId: String = "",
        val paramsJson: String = "{}",
        val state: Int = 0,
        val code: Int = 0,
        val createdTime: Long = 0L,
        val updatedTime: Long = 0L,
        val scheduleTaskId: String = "",
        val paramMode: Int = 0,
        val paramVersion: Int = 1,
        val createFrom: Int = 2
    ) {
        val stateLabel: String get() = TASK_STATE_LABELS[state] ?: state.toString()

        fun parsedParams(): JSONObject = try {
            JSONObject(paramsJson.ifBlank { "{}" })
        } catch (_: Exception) {
            JSONObject()
        }
    }

    data class WireSchedule(
        val scheduleId: String = "",
        val scheduleName: String = "",
        val deviceId: Int = DEFAULT_DWARF3_MODEL_ID,
        val macAddress: String = "",
        val startTime: Long = 0L,
        val endTime: Long = 0L,
        val result: Int = 0,
        val createdTime: Long = 0L,
        val updatedTime: Long = 0L,
        val state: Int = 1,
        val lock: Int = 0,
        val password: String = "",
        val shootingTasks: List<WireTask> = emptyList(),
        val paramMode: Int = 0,
        val paramVersion: Int = 1,
        val paramsJson: String = "{}",
        val scheduleTime: Long = 0L,
        val syncState: Int = 0
    ) {
        val stateLabel: String get() = SCHEDULE_STATE_LABELS[state] ?: state.toString()

        fun parsedParams(): JSONObject = try {
            JSONObject(paramsJson.ifBlank { "{}" })
        } catch (_: Exception) {
            JSONObject()
        }
    }

    fun snapMinuteWindow(startS: Long, endS: Long): Pair<Long, Long> {
        val s = startS - (startS % 60L)
        var e = endS - (endS % 60L)
        if (e <= s) e = s + 60L
        return s to e
    }

    fun isTooEarlyForDevice(startEpoch: Long, nowS: Long = System.currentTimeMillis() / 1000L): Boolean {
        return (startEpoch - nowS) > MAX_ADVANCE_SYNC_SECONDS
    }

    fun generateDwarfIds(nTasks: Int, nowMs: Long = System.currentTimeMillis()): Pair<String, List<String>> {
        val raw = UUID.randomUUID().toString()
        val scheduleId = "${raw}${nowMs}.Android"
        val taskIds = (0 until nTasks).map { i -> "${raw}${nowMs + 1 + i}" }
        return scheduleId to taskIds
    }

    fun encodeShootingTask(task: WireTask): ByteArray {
        val out = ByteArrayOutputStream()
        writeStringField(1, task.scheduleId, out)
        writeStringField(2, task.paramsJson, out)
        writeVarintField(3, task.state.toLong(), out)
        writeVarintField(4, task.code.toLong(), out)
        writeVarintField(5, task.createdTime, out)
        writeVarintField(6, task.updatedTime, out)
        writeStringField(7, task.scheduleTaskId, out)
        writeVarintField(8, task.paramMode.toLong(), out)
        writeVarintField(9, task.paramVersion.toLong(), out)
        writeVarintField(10, task.createFrom.toLong(), out)
        return out.toByteArray()
    }

    fun decodeShootingTask(buf: ByteArray): WireTask {
        var scheduleId = ""
        var paramsJson = ""
        var state = 0
        var code = 0
        var createdTime = 0L
        var updatedTime = 0L
        var taskId = ""
        var paramMode = 0
        var paramVersion = 1
        var createFrom = 0
        for (f in parseFields(buf)) {
            when {
                f.number == 1 && f.wireType == 2 -> scheduleId = String(f.bytes, Charsets.UTF_8)
                f.number == 2 && f.wireType == 2 -> paramsJson = String(f.bytes, Charsets.UTF_8)
                f.number == 3 && f.wireType == 0 -> state = f.varint.toInt()
                f.number == 4 && f.wireType == 0 -> code = f.varint.toInt()
                f.number == 5 && f.wireType == 0 -> createdTime = f.varint
                f.number == 6 && f.wireType == 0 -> updatedTime = f.varint
                f.number == 7 && f.wireType == 2 -> taskId = String(f.bytes, Charsets.UTF_8)
                f.number == 8 && f.wireType == 0 -> paramMode = f.varint.toInt()
                f.number == 9 && f.wireType == 0 -> paramVersion = f.varint.toInt()
                f.number == 10 && f.wireType == 0 -> createFrom = f.varint.toInt()
            }
        }
        return WireTask(scheduleId, paramsJson, state, code, createdTime, updatedTime, taskId, paramMode, paramVersion, createFrom)
    }

    fun encodeShootingSchedule(sched: WireSchedule): ByteArray {
        val out = ByteArrayOutputStream()
        writeStringField(1, sched.scheduleId, out)
        writeStringField(2, sched.scheduleName, out)
        writeVarintField(3, sched.deviceId.toLong(), out)
        writeStringField(4, sched.macAddress, out)
        writeVarintField(5, sched.startTime, out)
        writeVarintField(6, sched.endTime, out)
        writeVarintField(7, sched.result.toLong(), out)
        writeVarintField(8, sched.createdTime, out)
        writeVarintField(9, sched.updatedTime, out)
        writeVarintField(10, sched.state.toLong(), out)
        writeVarintField(11, sched.lock.toLong(), out)
        writeStringField(12, sched.password, out)
        for (tk in sched.shootingTasks) {
            writeBytesField(13, encodeShootingTask(tk), out)
        }
        writeVarintField(14, sched.paramMode.toLong(), out)
        writeVarintField(15, sched.paramVersion.toLong(), out)
        writeStringField(16, sched.paramsJson, out)
        writeVarintField(17, sched.scheduleTime, out)
        writeVarintField(18, sched.syncState.toLong(), out)
        return out.toByteArray()
    }

    fun decodeShootingSchedule(buf: ByteArray): WireSchedule {
        var scheduleId = ""
        var scheduleName = ""
        var deviceId = 0
        var macAddress = ""
        var startTime = 0L
        var endTime = 0L
        var result = 0
        var createdTime = 0L
        var updatedTime = 0L
        var state = 0
        var lock = 0
        var password = ""
        val tasks = mutableListOf<WireTask>()
        var paramMode = 0
        var paramVersion = 1
        var paramsJson = "{}"
        var scheduleTime = 0L
        var syncState = 0
        for (f in parseFields(buf)) {
            when {
                f.number == 1 && f.wireType == 2 -> scheduleId = String(f.bytes, Charsets.UTF_8)
                f.number == 2 && f.wireType == 2 -> scheduleName = String(f.bytes, Charsets.UTF_8)
                f.number == 3 && f.wireType == 0 -> deviceId = f.varint.toInt()
                f.number == 4 && f.wireType == 2 -> macAddress = String(f.bytes, Charsets.UTF_8)
                f.number == 5 && f.wireType == 0 -> startTime = f.varint
                f.number == 6 && f.wireType == 0 -> endTime = f.varint
                f.number == 7 && f.wireType == 0 -> result = f.varint.toInt()
                f.number == 8 && f.wireType == 0 -> createdTime = f.varint
                f.number == 9 && f.wireType == 0 -> updatedTime = f.varint
                f.number == 10 && f.wireType == 0 -> state = f.varint.toInt()
                f.number == 11 && f.wireType == 0 -> lock = f.varint.toInt()
                f.number == 12 && f.wireType == 2 -> password = String(f.bytes, Charsets.UTF_8)
                f.number == 13 && f.wireType == 2 -> tasks.add(decodeShootingTask(f.bytes))
                f.number == 14 && f.wireType == 0 -> paramMode = f.varint.toInt()
                f.number == 15 && f.wireType == 0 -> paramVersion = f.varint.toInt()
                f.number == 16 && f.wireType == 2 -> paramsJson = String(f.bytes, Charsets.UTF_8)
                f.number == 17 && f.wireType == 0 -> scheduleTime = f.varint
                f.number == 18 && f.wireType == 0 -> syncState = f.varint.toInt()
            }
        }
        return WireSchedule(
            scheduleId, scheduleName, deviceId, macAddress, startTime, endTime,
            result, createdTime, updatedTime, state, lock, password, tasks,
            paramMode, paramVersion, paramsJson, scheduleTime, syncState
        )
    }

    // ---- Request / Response Wrappers ----

    data class ResSyncSchedule(
        val shootingSchedule: WireSchedule?,
        val conflictIds: List<String>,
        val code: Int,
        val canReplace: Boolean
    )

    data class ResGetAllSchedules(
        val schedules: List<WireSchedule>,
        val code: Int
    )

    data class ReqIdPassword(val id: String, val password: String)
    data class ResIdCode(val id: String, val code: Int)

    fun encodeReqSyncSchedule(sched: WireSchedule): ByteArray {
        val out = ByteArrayOutputStream()
        writeBytesField(1, encodeShootingSchedule(sched), out, force = true)
        return out.toByteArray()
    }

    fun decodeResSyncSchedule(buf: ByteArray): ResSyncSchedule {
        var sched: WireSchedule? = null
        val conflicts = mutableListOf<String>()
        var code = 0
        var canReplace = false
        for (f in parseFields(buf)) {
            when {
                f.number == 1 && f.wireType == 2 -> sched = decodeShootingSchedule(f.bytes)
                f.number == 2 && f.wireType == 2 -> conflicts.add(String(f.bytes, Charsets.UTF_8))
                f.number == 3 && f.wireType == 0 -> code = f.varint.toInt()
                f.number == 4 && f.wireType == 0 -> canReplace = f.varint != 0L
            }
        }
        return ResSyncSchedule(sched, conflicts, code, canReplace)
    }

    fun encodeResSyncSchedule(
        sched: WireSchedule? = null,
        conflictIds: List<String> = emptyList(),
        code: Int = 0,
        canReplace: Boolean = false
    ): ByteArray {
        val out = ByteArrayOutputStream()
        if (sched != null) writeBytesField(1, encodeShootingSchedule(sched), out)
        for (cid in conflictIds) writeStringField(2, cid, out)
        writeVarintField(3, code.toLong(), out)
        writeVarintField(4, if (canReplace) 1L else 0L, out)
        return out.toByteArray()
    }

    fun encodeReqGetAllSchedules(): ByteArray = ByteArray(0)

    fun decodeResGetAllSchedules(buf: ByteArray): ResGetAllSchedules {
        val list = mutableListOf<WireSchedule>()
        var code = 0
        for (f in parseFields(buf)) {
            when {
                f.number == 1 && f.wireType == 2 -> list.add(decodeShootingSchedule(f.bytes))
                f.number == 2 && f.wireType == 0 -> code = f.varint.toInt()
            }
        }
        return ResGetAllSchedules(list, code)
    }

    fun encodeResGetAllSchedules(schedules: List<WireSchedule>, code: Int = 0): ByteArray {
        val out = ByteArrayOutputStream()
        for (s in schedules) writeBytesField(1, encodeShootingSchedule(s), out)
        writeVarintField(2, code.toLong(), out)
        return out.toByteArray()
    }

    fun encodeReqIdPassword(scheduleId: String, password: String = ""): ByteArray {
        val out = ByteArrayOutputStream()
        writeStringField(1, scheduleId, out)
        writeStringField(2, password, out)
        return out.toByteArray()
    }

    fun decodeReqIdPassword(buf: ByteArray): ReqIdPassword {
        var id = ""
        var password = ""
        for (f in parseFields(buf)) {
            when {
                f.number == 1 && f.wireType == 2 -> id = String(f.bytes, Charsets.UTF_8)
                f.number == 2 && f.wireType == 2 -> password = String(f.bytes, Charsets.UTF_8)
            }
        }
        return ReqIdPassword(id, password)
    }

    fun decodeResIdCode(buf: ByteArray): ResIdCode {
        var id = ""
        var code = 0
        for (f in parseFields(buf)) {
            when {
                f.number == 1 && f.wireType == 2 -> id = String(f.bytes, Charsets.UTF_8)
                f.number == 2 && f.wireType == 0 -> code = f.varint.toInt()
            }
        }
        return ResIdCode(id, code)
    }

    fun encodeResIdCode(scheduleId: String, code: Int = 0): ByteArray {
        val out = ByteArrayOutputStream()
        writeStringField(1, scheduleId, out)
        writeVarintField(2, code.toLong(), out)
        return out.toByteArray()
    }

    // ---- Schedule Builder (matches Python client.build_wire_schedule byte-for-byte) ----

    data class TaskInput(
        val name: String,
        val raHours: Double,
        val decDeg: Double,
        val startEpoch: Long,
        val endEpoch: Long,
        val filter: String = "Astro Filter",
        val shutter: String = "15",
        val gain: String = "60",
        val frames: Int = 0,
        val mosaic: Boolean = false,
        val horizontalScale: Int = 100,
        val verticalScale: Int = 100,
        val scheduleTaskId: String? = null
    )

    private fun jsonEscape(s: String): String {
        val sb = StringBuilder(s.length + 2)
        sb.append('"')
        for (ch in s) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append(String.format("\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private fun round6(v: Double): Double = round(v * 1_000_000.0) / 1_000_000.0

    private fun formatPyFloat(v: Double): String {
        val r = round6(v)
        val s = r.toString()
        return s
    }

    /** Formats a JSON object with Python json.dumps(d, ensure_ascii=False) spacing (", " and ": ") & exact key order. */
    private fun pyJsonObject(entries: List<Pair<String, Any>>): String {
        return entries.joinToString(separator = ", ", prefix = "{", postfix = "}") { (k, v) ->
            val encodedVal = when (v) {
                is String -> jsonEscape(v)
                is Boolean -> if (v) "true" else "false"
                is Int -> v.toString()
                is Long -> v.toString()
                is Double -> formatPyFloat(v)
                else -> jsonEscape(v.toString())
            }
            "${jsonEscape(k)}: $encodedVal"
        }
    }

    fun buildWireSchedule(
        scheduleName: String,
        tasks: List<TaskInput>,
        latitude: Double,
        longitude: Double,
        cityName: String = "",
        deviceId: Int = DEFAULT_DWARF3_MODEL_ID,
        macAddress: String = "",
        scheduleId: String? = null,
        nowSeconds: Long = System.currentTimeMillis() / 1000L
    ): WireSchedule {
        require(tasks.isNotEmpty()) { "Schedule must contain at least one target task." }

        val (genSchedId, genTaskIds) = generateDwarfIds(tasks.size, nowSeconds * 1000L)
        val schedId = scheduleId ?: genSchedId

        val wireTasks = mutableListOf<WireTask>()
        val starts = mutableListOf<Long>()
        val ends = mutableListOf<Long>()
        for ((idx, t) in tasks.withIndex()) {
            val (sSnap, eSnap) = snapMinuteWindow(t.startEpoch, t.endEpoch)
            starts.add(sSnap)
            ends.add(eSnap)
            val shRes = DwarfTables.normalizeShutter(t.shutter)
            val gRes = DwarfTables.normalizeGain(t.gain)
            val fRes = DwarfTables.normalizeFilter(t.filter)
            val isMosaic = t.mosaic && !(t.horizontalScale == 100 && t.verticalScale == 100)
            val hScale = if (isMosaic) maxOf(100, minOf(180, t.horizontalScale)) else 100
            val vScale = if (isMosaic) maxOf(100, minOf(180, t.verticalScale)) else 100
            val count = maxOf(0, t.frames)
            val name = if (t.name.isBlank()) "Target " + (idx + 1) else t.name
            val paramsJson = pyJsonObject(
                listOf(
                    "name" to name,
                    "wellknownName" to t.name,
                    "ra" to t.raHours,
                    "dec" to t.decDeg,
                    "startTime" to sSnap,
                    "endTime" to eSnap,
                    "shutterIndex" to shRes.index,
                    "shutterName" to shRes.name,
                    "gainIndex" to gRes.index,
                    "gainName" to gRes.name,
                    "count" to count,
                    "stacked" to 0,
                    "filterModeIndex" to fRes.index,
                    "filterModeName" to fRes.name,
                    "isMosaicMode" to isMosaic,
                    "horizontalScale" to hScale,
                    "verticalScale" to vScale,
                    "rotation" to -1,
                    "atlasSortTypeValue" to 0,
                    "cometQueryName" to ""
                )
            )
            val taskId = t.scheduleTaskId ?: genTaskIds[idx]
            wireTasks.add(
                WireTask(
                    scheduleId = schedId,
                    paramsJson = paramsJson,
                    state = 0,
                    code = 0,
                    createdTime = nowSeconds,
                    updatedTime = nowSeconds,
                    scheduleTaskId = taskId,
                    paramMode = 0,
                    paramVersion = 1,
                    createFrom = 2
                )
            )
        }
        val schedParams = pyJsonObject(
            listOf(
                "longitude" to longitude,
                "latitude" to latitude,
                "cityName" to cityName,
                "focusMode" to 0,
                "calibrationMode" to 0
            )
        )
        val finalName = if (scheduleName.isBlank()) "Tonight's Plan" else scheduleName.trim()
        return WireSchedule(
            scheduleId = schedId,
            scheduleName = finalName,
            deviceId = deviceId,
            macAddress = macAddress,
            startTime = starts.min(),
            endTime = ends.max(),
            result = 0,
            createdTime = nowSeconds,
            updatedTime = nowSeconds,
            state = 1,
            lock = 0,
            password = "",
            shootingTasks = wireTasks,
            paramMode = 0,
            paramVersion = 1,
            paramsJson = schedParams,
            scheduleTime = nowSeconds,
            syncState = 0
        )
    }

    // ---- BLE config frame (restored from the v1.0 release APK) ----

    data class BleConfigResult(
        val cmd: Int,
        val code: Int,
        val wifiMode: Int,
        val ssid: String,
        val ip: String
    )

    fun crc16Modbus(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int {
        var crc = 0xFFFF
        for (i in offset until offset + length) {
            crc = crc xor (data[i].toInt() and 0xFF)
            for (b in 0 until 8) {
                val lsb = crc and 1
                crc = crc ushr 1
                if (lsb != 0) crc = crc xor 0xA001
            }
        }
        return crc and 0xFFFF
    }

    fun buildBleGetConfigFrame(
        blePassword: String = DEFAULT_BLE_PASSWORD,
        clientId: String = BLE_CLIENT_ID
    ): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        writeVarintField(1, 1L, out)
        writeStringField(2, blePassword, out)
        writeStringField(3, clientId, out)
        val payload = out.toByteArray()
        val head = ByteArray(payload.size + 9)
        head[0] = BLE_FRAME_HEADER
        head[1] = BLE_PROTOCOL_ID
        head[2] = BLE_PROTOCOL_ID
        head[3] = 0
        head[4] = BLE_PROTOCOL_ID
        head[5] = 0
        head[6] = 0
        head[7] = ((payload.size ushr 8) and 0xFF).toByte()
        head[8] = (payload.size and 0xFF).toByte()
        System.arraycopy(payload, 0, head, 9, payload.size)
        val crc = crc16Modbus(head, 0, head.size)
        val frame = ByteArray(payload.size + 12)
        System.arraycopy(head, 0, frame, 0, head.size)
        frame[head.size] = ((crc ushr 8) and 0xFF).toByte()
        frame[payload.size + 10] = (crc and 0xFF).toByte()
        frame[payload.size + 11] = BLE_FRAME_END
        return frame
    }

    fun parseBleGetConfigFrame(frame: ByteArray): BleConfigResult? {
        if (frame.size < 12 || frame[0] != BLE_FRAME_HEADER || frame[frame.size - 1] != BLE_FRAME_END) return null
        val len = ((frame[7].toInt() and 0xFF) shl 8) or (frame[8].toInt() and 0xFF)
        val end = len + 9
        if (len + 12 > frame.size) return null
        val got = (frame[len + 10].toInt() and 0xFF) or ((frame[end].toInt() and 0xFF) shl 8)
        if (got != crc16Modbus(frame, 0, end)) return null
        var cmd = 0
        var code = 0
        var wifiMode = 0
        var ssid = ""
        var ip = ""
        for (f in parseFields(frame.copyOfRange(9, end))) {
            when (f.number) {
                1 -> cmd = f.varint.toInt()
                2 -> code = f.varint.toInt()
                4 -> wifiMode = f.varint.toInt()
                8 -> ssid = String(f.bytes, Charsets.UTF_8)
                10 -> ip = String(f.bytes, Charsets.UTF_8)
            }
        }
        return BleConfigResult(cmd, code, wifiMode, ssid, ip)
    }
}
