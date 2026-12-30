package app.dwarf3scheduler

import app.dwarf3scheduler.core.ProtoWire
import app.dwarf3scheduler.net.Dwarf3Client
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * Live WebSocket wire round-trip test against a local RFC6455 fake DWARF 3 server,
 * porting tests/test_sync_e2e.py and exercising OkHttp WebSocket + ProtoWire Module 13.
 */
class WebSocketE2eTest {
    private class FakeDwarfWsServer : AutoCloseable {
        val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val port: Int get() = server.localPort
        val schedules = CopyOnWriteArrayList<ProtoWire.WireSchedule>()
        @Volatile private var running = true

        private val acceptThread = thread(isDaemon = true) {
            while (running) {
                val sock = try { server.accept() } catch (_: Exception) { break }
                thread(isDaemon = true) {
                    sock.use { handleClient(it.getInputStream(), it.getOutputStream()) }
                }
            }
        }

        private fun handleClient(rawIn: InputStream, out: OutputStream) {
            val input = BufferedInputStream(rawIn)
            // Read HTTP Upgrade request headers
            val headerBytes = ByteArrayOutputStream()
            var prev = 0
            var matched = 0
            while (true) {
                val b = input.read()
                if (b == -1) return
                headerBytes.write(b)
                matched = when {
                    matched == 0 && b == '\r'.code -> 1
                    matched == 1 && b == '\n'.code -> 2
                    matched == 2 && b == '\r'.code -> 3
                    matched == 3 && b == '\n'.code -> 4
                    else -> if (b == '\r'.code) 1 else 0
                }
                if (matched == 4) break
            }
            val headerStr = headerBytes.toString("UTF-8")
            val keyLine = headerStr.lines().firstOrNull { it.startsWith("Sec-WebSocket-Key:", ignoreCase = true) } ?: return
            val wsKey = keyLine.substringAfter(":").trim()
            val accept = Base64.getEncoder().encodeToString(
                MessageDigest.getInstance("SHA-1")
                    .digest((wsKey + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray(Charsets.US_ASCII))
            )
            val handshake = "HTTP/1.1 101 Switching Protocols\r\n" +
                "Upgrade: websocket\r\n" +
                "Connection: Upgrade\r\n" +
                "Sec-WebSocket-Accept: $accept\r\n\r\n"
            out.write(handshake.toByteArray(Charsets.US_ASCII))
            out.flush()

            // Read binary frames until close
            while (running) {
                val b0 = input.read()
                if (b0 == -1) break
                val opcode = b0 and 0x0F
                val b1 = input.read()
                if (b1 == -1) break
                val masked = (b1 and 0x80) != 0
                var payloadLen = (b1 and 0x7F).toLong()
                if (payloadLen == 126L) {
                    payloadLen = ((input.read() shl 8) or input.read()).toLong()
                } else if (payloadLen == 127L) {
                    payloadLen = 0L
                    for (i in 0 until 8) payloadLen = (payloadLen shl 8) or input.read().toLong()
                }
                val maskKey = if (masked) ByteArray(4) { input.read().toByte() } else null
                val payload = ByteArray(payloadLen.toInt())
                var read = 0
                while (read < payload.size) {
                    val r = input.read(payload, read, payload.size - read)
                    if (r == -1) break
                    read += r
                }
                if (maskKey != null) {
                    for (i in payload.indices) {
                        payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
                    }
                }
                if (opcode == 0x8) break // close frame
                if (opcode == 0x2) { // binary frame
                    val reply = handlePacket(payload)
                    writeBinaryFrame(out, reply)
                }
            }
        }

        private fun writeBinaryFrame(out: OutputStream, data: ByteArray) {
            out.write(0x82) // FIN + binary opcode
            when {
                data.size <= 125 -> out.write(data.size)
                data.size <= 65535 -> {
                    out.write(126)
                    out.write((data.size ushr 8) and 0xFF)
                    out.write(data.size and 0xFF)
                }
                else -> {
                    out.write(127)
                    val len = data.size.toLong()
                    for (shift in 56 downTo 0 step 8) out.write(((len ushr shift) and 0xFFL).toInt())
                }
            }
            out.write(data)
            out.flush()
        }

        private fun handlePacket(raw: ByteArray): ByteArray {
            val pkt = ProtoWire.decodeWsPacket(raw)
            assertEquals(1, pkt.majorVersion)
            assertEquals(20, pkt.minorVersion)
            assertEquals(4, pkt.deviceId)
            assertEquals(ProtoWire.MODULE_SHOOTING_SCHEDULE, pkt.moduleId)

            val respData = when (pkt.cmd) {
                ProtoWire.CMD_GET_ALL_SHOOTING_SCHEDULE -> {
                    ProtoWire.encodeResGetAllSchedules(schedules.toList(), code = 0)
                }
                ProtoWire.CMD_SYNC_SHOOTING_SCHEDULE, ProtoWire.CMD_REPLACE_SHOOTING_SCHEDULE -> {
                    val req = ProtoWire.decodeResSyncSchedule(pkt.data) // field 1 is ShootingScheduleMsg
                    val incoming = req.shootingSchedule!!
                    val conflicts = schedules.filter { s ->
                        s.scheduleId != incoming.scheduleId &&
                            s.startTime < incoming.endTime + 300L &&
                            incoming.startTime < s.endTime + 300L
                    }.map { it.scheduleId }

                    if (conflicts.isNotEmpty() && pkt.cmd == ProtoWire.CMD_SYNC_SHOOTING_SCHEDULE) {
                        ProtoWire.encodeResSyncSchedule(conflictIds = conflicts, code = -16302, canReplace = true)
                    } else {
                        schedules.removeAll { it.scheduleId == incoming.scheduleId || it.scheduleId in conflicts }
                        schedules.add(incoming)
                        ProtoWire.encodeResSyncSchedule(sched = incoming, code = 0)
                    }
                }
                ProtoWire.CMD_DELETE_SHOOTING_SCHEDULE, ProtoWire.CMD_CANCEL_SHOOTING_SCHEDULE -> {
                    val req = ProtoWire.decodeReqIdPassword(pkt.data)
                    schedules.removeAll { it.scheduleId == req.id }
                    ProtoWire.encodeResIdCode(req.id, code = 0)
                }
                else -> ByteArray(0)
            }

            return ProtoWire.encodeWsPacket(
                cmd = pkt.cmd,
                data = respData,
                moduleId = pkt.moduleId,
                typeId = ProtoWire.TYPE_REPLY,
                clientId = pkt.clientId
            )
        }

        override fun close() {
            running = false
            try { server.close() } catch (_: Exception) {}
        }
    }

    @Test
    fun testWebSocketRoundTripE2e() = runBlocking {
        FakeDwarfWsServer().use { mockDwarf ->
            val client = Dwarf3Client()
            val start = (System.currentTimeMillis() / 1000L + 3600L).let { it - (it % 60L) }

            val wire1 = ProtoWire.buildWireSchedule(
                scheduleName = "Winter DSO Run",
                tasks = listOf(
                    ProtoWire.TaskInput(
                        name = "Christmas Tree & Cone Nebula (NGC 2264)",
                        raHours = 6.682778,
                        decDeg = 9.895556,
                        startEpoch = start,
                        endEpoch = start + 7200L,
                        filter = "Duo-Band",
                        shutter = "60s",
                        gain = "80",
                        frames = 360
                    )
                ),
                latitude = 9.571,
                longitude = 76.776,
                cityName = "Pezhathamavu"
            )

            // 1. Sync first schedule over live WebSocket
            val res1 = client.syncSchedule("127.0.0.1", mockDwarf.port, wire1, replace = false)
            assertTrue("Sync failed: ${res1.error}", res1.ok)
            assertEquals(0, res1.code)

            // 2. Read back schedules
            val allRes = client.getAllSchedules("127.0.0.1", mockDwarf.port)
            assertTrue(allRes.ok)
            assertEquals(1, allRes.schedules.size)
            assertEquals("Winter DSO Run", allRes.schedules[0].scheduleName)

            // 3. Overlapping schedule triggers -16302 conflict
            val wire2 = ProtoWire.buildWireSchedule(
                scheduleName = "Replacement Run",
                tasks = listOf(
                    ProtoWire.TaskInput(
                        name = "Rosette Nebula (NGC 2237)",
                        raHours = 6.5319,
                        decDeg = 4.9428,
                        startEpoch = start + 600L,
                        endEpoch = start + 5400L,
                        filter = "Duo-Band Filter",
                        shutter = "60",
                        gain = "60",
                        frames = 85
                    )
                ),
                latitude = 9.571,
                longitude = 76.776
            )
            val conflictRes = client.syncSchedule("127.0.0.1", mockDwarf.port, wire2, replace = false)
            assertFalse(conflictRes.ok)
            assertEquals(-16302, conflictRes.code)
            assertTrue(conflictRes.canReplace)

            // 4. Replace succeeds (cmd 16105)
            val repRes = client.syncSchedule("127.0.0.1", mockDwarf.port, wire2, replace = true)
            assertTrue(repRes.ok)

            // 5. Cancel (cmd 16101)
            val cancelRes = client.cancelSchedule("127.0.0.1", mockDwarf.port, wire2.scheduleId)
            assertTrue(cancelRes.ok)

            // 6. Verify empty
            val afterCancel = client.getAllSchedules("127.0.0.1", mockDwarf.port)
            assertTrue(afterCancel.ok)
            assertEquals(0, afterCancel.schedules.size)

            // 7. Re-sync and Delete (cmd 16108)
            assertTrue(client.syncSchedule("127.0.0.1", mockDwarf.port, wire1).ok)
            val delRes = client.deleteSchedule("127.0.0.1", mockDwarf.port, wire1.scheduleId)
            assertTrue(delRes.ok)
            assertEquals(0, client.getAllSchedules("127.0.0.1", mockDwarf.port).schedules.size)
        }
    }
}
