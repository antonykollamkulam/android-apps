package com.example.dwarf

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DwarfProtocolTest {

    @Test
    fun wsPacket_roundTripPreservesAllFields() {
        val inner = DwarfProtocol.encodeStartEqSolving(lon = 76.2673, lat = 9.9312)
        val pkt = DwarfProtocol.WsPacket(
            majorVersion = 1,
            minorVersion = 2,
            deviceId = 1,
            moduleId = DwarfProtocol.MODULE_ASTRO,
            cmd = DwarfProtocol.CMD_ASTRO_START_EQ_SOLVING,
            type = DwarfProtocol.TYPE_REQUEST,
            data = inner,
            clientId = DwarfProtocol.DEFAULT_CLIENT_ID
        )
        val decoded = DwarfProtocol.WsPacket.decode(pkt.encode())
        assertEquals(1, decoded.majorVersion)
        assertEquals(2, decoded.minorVersion)
        assertEquals(1, decoded.deviceId)
        assertEquals(DwarfProtocol.MODULE_ASTRO, decoded.moduleId)
        assertEquals(DwarfProtocol.CMD_ASTRO_START_EQ_SOLVING, decoded.cmd)
        assertEquals(DwarfProtocol.TYPE_REQUEST, decoded.type)
        assertEquals(DwarfProtocol.DEFAULT_CLIENT_ID, decoded.clientId)
        assertArrayEquals(inner, decoded.data)
    }

    @Test
    fun startEqSolving_encodesLonLatAndDecodesAziAltErr() {
        val reqBytes = DwarfProtocol.encodeStartEqSolving(lon = 76.30, lat = 10.02)
        val reqFields = ProtoWire.decode(reqBytes)
        assertEquals(76.30, reqFields.first { it.number == 1 }.asDouble(), 1e-6)
        assertEquals(10.02, reqFields.first { it.number == 2 }.asDouble(), 1e-6)

        val respBytes = ProtoWire.Encoder().apply {
            writeDoubleField(1, -1.35)
            writeDoubleField(2, 0.42)
            writeVarintField(3, 0L)
        }.toByteArray()
        val resp = DwarfProtocol.decodeStartEqSolvingResponse(respBytes)
        assertTrue(resp.isSuccess)
        assertEquals(-1.35, resp.aziErrDeg, 1e-6)
        assertEquals(0.42, resp.altErrDeg, 1e-6)
    }

    @Test
    fun oneClickGotoDso_encodesRaHoursDecTargetAndDecodesResponse() {
        val reqBytes = DwarfProtocol.encodeOneClickGotoDso(
            raHours = 5.588,
            decDeg = -5.391,
            targetName = "Orion Nebula",
            lon = 76.3,
            lat = 10.0,
            gotoOnly = true
        )
        val fields = ProtoWire.decode(reqBytes).associateBy { it.number }
        assertEquals(5.588, fields[1]!!.asDouble(), 1e-6)
        assertEquals(-5.391, fields[2]!!.asDouble(), 1e-6)
        assertEquals("Orion Nebula", fields[3]!!.asString())
        assertEquals(76.3, fields[4]!!.asDouble(), 1e-6)
        assertEquals(10.0, fields[5]!!.asDouble(), 1e-6)
        assertEquals(2, fields[6]!!.asInt())
        assertTrue(fields[7]!!.asBool())

        val respBytes = ProtoWire.Encoder().apply {
            writeVarintField(1, 3L)
            writeVarintField(2, 0L)
            writeBoolField(3, true)
        }.toByteArray()
        val res = DwarfProtocol.decodeOneClickGotoResponse(respBytes)
        assertEquals(3, res.step)
        assertEquals(0, res.code)
        assertTrue(res.allEnd)
    }

    @Test
    fun bleGetConfigFrame_crc16AndResGetconfigRoundTrip() {
        // Known Modbus CRC16 test vector: "123456789" -> 0x4B37
        assertEquals(0x4B37, ProtoWire.crc16Modbus("123456789".toByteArray()))

        val reqFrame = DwarfProtocol.buildBleGetConfigFrame()
        assertEquals(0xAA.toByte(), reqFrame.first())
        assertEquals(0x0D.toByte(), reqFrame.last())

        // Build a synthetic ResGetconfig BLE frame from Dwarf 3
        val resPayload = ProtoWire.Encoder().apply {
            writeVarintField(1, 1L) // cmd=1
            writeVarintField(2, 0L) // code=0
            writeVarintField(4, 2L) // wifi_mode=2 (STA)
            writeStringField(8, "HomeWiFi")
            writeStringField(10, "192.168.1.42")
        }.toByteArray()
        val resFrame = DwarfProtocol.buildBleFrame(cmd = 1, payload = resPayload)

        val parsed = DwarfProtocol.parseBleGetConfigFrame(resFrame)
        assertNotNull(parsed)
        assertEquals(0, parsed!!.code)
        assertEquals("HomeWiFi", parsed.ssid)
        assertEquals("192.168.1.42", parsed.ip)
        assertEquals("STA Mode", parsed.modeLabel)

        // Corrupt a byte -> CRC check must reject it
        val corrupted = resFrame.copyOf()
        corrupted[10] = (corrupted[10].toInt() xor 0xFF).toByte()
        assertNull(DwarfProtocol.parseBleGetConfigFrame(corrupted))
    }

    @Test
    fun notifications_decodeBatteryAndBodyMode() {
        val batBytes = ProtoWire.Encoder().apply { writeVarintField(1, 87L) }.toByteArray()
        assertEquals(87, DwarfProtocol.decodeBatteryNotify(batBytes))

        val bodyEq = ProtoWire.Encoder().apply { writeVarintField(1, 1L) }.toByteArray()
        assertEquals(DwarfProtocol.BodyMode.EQ_MODE, DwarfProtocol.decodeBodyStatus(bodyEq))

        val eqRun = ProtoWire.Encoder().apply { writeVarintField(1, 1L) }.toByteArray()
        assertEquals(DwarfProtocol.OpState.RUNNING, DwarfProtocol.decodeEqSolvingState(eqRun))
    }
}
