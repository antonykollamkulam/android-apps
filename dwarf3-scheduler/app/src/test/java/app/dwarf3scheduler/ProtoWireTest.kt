package app.dwarf3scheduler

import app.dwarf3scheduler.core.ProtoWire
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ProtoWireTest {
    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    @Test
    fun testSnapMinuteWindow() {
        val (s, e) = ProtoWire.snapMinuteWindow(1767100025L, 1767103642L)
        assertEquals(0L, s % 60L)
        assertEquals(0L, e % 60L)
        assertTrue(e > s)
    }

    @Test
    fun testWsPacketAndScheduleRoundtrip() {
        val now = System.currentTimeMillis() / 1000L + 3600L
        val wire = ProtoWire.buildWireSchedule(
            scheduleName = "Dec 30 EQ",
            tasks = listOf(
                ProtoWire.TaskInput(
                    name = "Rosette Nebula (NGC 2237)",
                    raHours = 6.531944,
                    decDeg = 4.942778,
                    startEpoch = now + 17,
                    endEpoch = now + 5419,
                    filter = "Duo-Band Filter",
                    shutter = "60",
                    gain = "60",
                    frames = 85,
                    mosaic = true,
                    horizontalScale = 140,
                    verticalScale = 140
                )
            ),
            latitude = 12.9716,
            longitude = 77.5946,
            cityName = "Bengaluru",
            deviceId = 2
        )

        val pktBytes = ProtoWire.encodeWsPacket(
            cmd = ProtoWire.CMD_SYNC_SHOOTING_SCHEDULE,
            data = ProtoWire.encodeReqSyncSchedule(wire),
            moduleId = ProtoWire.MODULE_SHOOTING_SCHEDULE
        )
        val decodedPkt = ProtoWire.decodeWsPacket(pktBytes)
        assertEquals(1, decodedPkt.majorVersion)
        assertEquals(20, decodedPkt.minorVersion)
        assertEquals(4, decodedPkt.deviceId)
        assertEquals(13, decodedPkt.moduleId)
        assertEquals(16100, decodedPkt.cmd)
        assertEquals("0000DAF2-0000-1000-8000-00805F9B34FB", decodedPkt.clientId)

        val schedRt = ProtoWire.decodeShootingSchedule(ProtoWire.encodeShootingSchedule(wire))
        assertEquals("Dec 30 EQ", schedRt.scheduleName)
        assertEquals(2, schedRt.deviceId)
        assertEquals(0L, schedRt.startTime % 60L)
        assertEquals(0L, schedRt.endTime % 60L)
        assertEquals(1, schedRt.shootingTasks.size)

        val tkParams = schedRt.shootingTasks[0].parsedParams()
        assertEquals("Rosette Nebula (NGC 2237)", tkParams.getString("name"))
        assertTrue(abs(tkParams.getDouble("ra") - 6.531944) < 1e-5)
        assertTrue(abs(tkParams.getDouble("dec") - 4.942778) < 1e-5)
        assertEquals(2, tkParams.getInt("filterModeIndex"))
        assertEquals(162, tkParams.getInt("shutterIndex"))
        assertEquals(60, tkParams.getInt("gainIndex"))
        assertEquals(85, tkParams.getInt("count"))
        assertTrue(tkParams.getBoolean("isMosaicMode"))
        assertEquals(140, tkParams.getInt("horizontalScale"))
        assertEquals(-1, tkParams.getInt("rotation"))
    }

    @Test
    fun testNegativeErrorCodesRoundtrip() {
        val raw = ProtoWire.encodeResSyncSchedule(
            conflictIds = listOf("sched-old-1"),
            code = -16302,
            canReplace = true
        )
        val res = ProtoWire.decodeResSyncSchedule(raw)
        assertEquals(-16302, res.code)
        assertEquals(listOf("sched-old-1"), res.conflictIds)
        assertTrue(res.canReplace)

        val rawDel = ProtoWire.encodeResIdCode("sched-old-1", code = -16306)
        val resDel = ProtoWire.decodeResIdCode(rawDel)
        assertEquals("sched-old-1", resDel.id)
        assertEquals(-16306, resDel.code)

        val rawAll = ProtoWire.encodeResGetAllSchedules(emptyList(), code = 0)
        val resAll = ProtoWire.decodeResGetAllSchedules(rawAll)
        assertEquals(0, resAll.code)
        assertTrue(resAll.schedules.isEmpty())
    }

    @Test
    fun testByteForByteMatchWithPythonProtoWire() {
        val schedId = "11111111-2222-3333-4444-5555555555551767100000000.Android"
        val taskId = "11111111-2222-3333-4444-5555555555551767100000001"
        val nowS = 1767100000L

        val wire = ProtoWire.buildWireSchedule(
            scheduleName = "NGC 2264 Tonight",
            tasks = listOf(
                ProtoWire.TaskInput(
                    name = "Christmas Tree & Cone Nebula (NGC 2264)",
                    raHours = 6.6827777778,
                    decDeg = 9.8955555556,
                    startEpoch = 1767103200L,
                    endEpoch = 1767126600L,
                    filter = "Duo-Band",
                    shutter = "60s",
                    gain = "80",
                    frames = 360,
                    scheduleTaskId = taskId
                )
            ),
            latitude = 9.571,
            longitude = 76.776,
            cityName = "Pezhathamavu",
            deviceId = 2,
            macAddress = "D3:00:51:00:1A:2B",
            scheduleId = schedId,
            nowSeconds = nowS
        )

        val pktSyncHex = ProtoWire.encodeWsPacket(
            cmd = ProtoWire.CMD_SYNC_SHOOTING_SCHEDULE,
            data = ProtoWire.encodeReqSyncSchedule(wire)
        ).toHex()
        val pktGetAllHex = ProtoWire.encodeWsPacket(
            cmd = ProtoWire.CMD_GET_ALL_SHOOTING_SCHEDULE,
            data = ProtoWire.encodeReqGetAllSchedules()
        ).toHex()
        val pktCancelHex = ProtoWire.encodeWsPacket(
            cmd = ProtoWire.CMD_CANCEL_SHOOTING_SCHEDULE,
            data = ProtoWire.encodeReqIdPassword(schedId, "")
        ).toHex()
        val pktDeleteHex = ProtoWire.encodeWsPacket(
            cmd = ProtoWire.CMD_DELETE_SHOOTING_SCHEDULE,
            data = ProtoWire.encodeReqIdPassword(schedId, "")
        ).toHex()
        val resConflictHex = ProtoWire.encodeResSyncSchedule(
            conflictIds = listOf("sched-old-1"),
            code = -16302,
            canReplace = true
        ).toHex()

        assertEquals("080110141804200d28e47d3ae1060ade060a3931313131313131312d323232322d333333332d343434342d353535353535353535353535313736373130303030303030302e416e64726f696412104e4743203232363420546f6e696768741802221144333a30303a35313a30303a31413a324228e0b5cfca0630c8ecd0ca0640e09ccfca0648e09ccfca0650016ae9040a3931313131313131312d323232322d333333332d343434342d353535353535353535353535313736373130303030303030302e416e64726f696412e8037b226e616d65223a20224368726973746d61732054726565202620436f6e65204e6562756c6120284e4743203232363429222c202277656c6c6b6e6f776e4e616d65223a20224368726973746d61732054726565202620436f6e65204e6562756c6120284e4743203232363429222c20227261223a20362e3638323737382c2022646563223a20392e3839353535362c2022737461727454696d65223a20313736373130333230302c2022656e6454696d65223a20313736373132363630302c202273687574746572496e646578223a203136322c2022736875747465724e616d65223a20223630222c20226761696e496e646578223a2038302c20226761696e4e616d65223a20223830222c2022636f756e74223a203336302c2022737461636b6564223a20302c202266696c7465724d6f6465496e646578223a20322c202266696c7465724d6f64654e616d65223a202244756f2d42616e642046696c746572222c202269734d6f736169634d6f6465223a2066616c73652c2022686f72697a6f6e74616c5363616c65223a203130302c2022766572746963616c5363616c65223a203130302c2022726f746174696f6e223a202d312c202261746c6173536f72745479706556616c7565223a20302c2022636f6d657451756572794e616d65223a2022227d28e09ccfca0630e09ccfca063a3131313131313131312d323232322d333333332d343434342d3535353535353535353535353137363731303030303030303148015002780182016a7b226c6f6e676974756465223a2037362e3737362c20226c61746974756465223a20392e3537312c2022636974794e616d65223a202250657a68617468616d617675222c2022666f6375734d6f6465223a20302c202263616c6962726174696f6e4d6f6465223a20307d8801e09ccfca06422430303030444146322d303030302d313030302d383030302d303038303546394233344642", pktSyncHex)
        assertEquals("080110141804200d28e67d422430303030444146322d303030302d313030302d383030302d303038303546394233344642", pktGetAllHex)
        assertEquals("080110141804200d28e57d3a3b0a3931313131313131312d323232322d333333332d343434342d353535353535353535353535313736373130303030303030302e416e64726f6964422430303030444146322d303030302d313030302d383030302d303038303546394233344642", pktCancelHex)
        assertEquals("080110141804200d28ec7d3a3b0a3931313131313131312d323232322d333333332d343434342d353535353535353535353535313736373130303030303030302e416e64726f6964422430303030444146322d303030302d313030302d383030302d303038303546394233344642", pktDeleteHex)
        assertEquals("120b73636865642d6f6c642d3118d280ffffffffffffff012001", resConflictHex)
    }

    @Test
    fun testBleGetConfigFrameCrc() {
        val frame = ProtoWire.buildBleGetConfigFrame()
        assertEquals(0xAA.toByte(), frame[0])
        assertEquals(0x0D.toByte(), frame.last())
        val payloadLen = ((frame[7].toInt() and 0xFF) shl 8) or (frame[8].toInt() and 0xFF)
        assertEquals(9 + payloadLen + 3, frame.size)
        val expectedCrc = ((frame[9 + payloadLen].toInt() and 0xFF) shl 8) or (frame[10 + payloadLen].toInt() and 0xFF)
        assertEquals(expectedCrc, ProtoWire.crc16Modbus(frame, 0, 9 + payloadLen))
    }
}
