package com.example.dwarf

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Minimal, self-contained proto3 binary wire codec (wire types 0=varint, 1=64-bit, 2=bytes, 5=32-bit)
 * and Modbus CRC16 framing for Dwarf 3 WebSocket and BLE packets.
 */
object ProtoWire {

    class Encoder {
        private val out = ByteArrayOutputStream()

        fun writeVarintField(fieldNumber: Int, value: Long) {
            if (value == 0L) return
            writeTag(fieldNumber, 0)
            writeRawVarint(value)
        }

        fun writeVarintFieldAlways(fieldNumber: Int, value: Long) {
            writeTag(fieldNumber, 0)
            writeRawVarint(value)
        }

        fun writeBoolField(fieldNumber: Int, value: Boolean) {
            if (!value) return
            writeTag(fieldNumber, 0)
            out.write(1)
        }

        fun writeDoubleField(fieldNumber: Int, value: Double) {
            if (value == 0.0) return
            writeTag(fieldNumber, 1)
            val bits = java.lang.Double.doubleToRawLongBits(value)
            val buf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(bits).array()
            out.write(buf)
        }

        fun writeDoubleFieldAlways(fieldNumber: Int, value: Double) {
            writeTag(fieldNumber, 1)
            val bits = java.lang.Double.doubleToRawLongBits(value)
            val buf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(bits).array()
            out.write(buf)
        }

        fun writeBytesField(fieldNumber: Int, bytes: ByteArray) {
            if (bytes.isEmpty()) return
            writeTag(fieldNumber, 2)
            writeRawVarint(bytes.size.toLong())
            out.write(bytes)
        }

        fun writeStringField(fieldNumber: Int, value: String) {
            if (value.isEmpty()) return
            writeBytesField(fieldNumber, value.toByteArray(Charsets.UTF_8))
        }

        private fun writeTag(fieldNumber: Int, wireType: Int) {
            writeRawVarint(((fieldNumber shl 3) or wireType).toLong())
        }

        private fun writeRawVarint(v: Long) {
            var x = v
            while (true) {
                if ((x and 0x7FL.inv()) == 0L) {
                    out.write(x.toInt())
                    return
                }
                out.write(((x and 0x7FL) or 0x80L).toInt())
                x = x ushr 7
            }
        }

        fun toByteArray(): ByteArray = out.toByteArray()
    }

    data class Field(
        val number: Int,
        val wireType: Int,
        val varint: Long = 0L,
        val fixed64: Long = 0L,
        val fixed32: Int = 0,
        val bytes: ByteArray = ByteArray(0)
    ) {
        fun asInt(): Int = varint.toInt()
        fun asLong(): Long = varint
        fun asBool(): Boolean = varint != 0L
        fun asDouble(): Double = java.lang.Double.longBitsToDouble(fixed64)
        fun asString(): String = bytes.toString(Charsets.UTF_8)
    }

    fun decode(data: ByteArray): List<Field> {
        val result = mutableListOf<Field>()
        var pos = 0
        while (pos < data.size) {
            val (tag, nextPos) = readVarint(data, pos)
            pos = nextPos
            val fieldNumber = (tag ushr 3).toInt()
            val wireType = (tag and 0x07L).toInt()
            if (fieldNumber <= 0) break
            when (wireType) {
                0 -> {
                    val (v, np) = readVarint(data, pos)
                    pos = np
                    result.add(Field(fieldNumber, wireType, varint = v))
                }
                1 -> {
                    if (pos + 8 > data.size) return result
                    val v = ByteBuffer.wrap(data, pos, 8).order(ByteOrder.LITTLE_ENDIAN).long
                    pos += 8
                    result.add(Field(fieldNumber, wireType, fixed64 = v))
                }
                2 -> {
                    val (len, np) = readVarint(data, pos)
                    pos = np
                    val l = len.toInt()
                    if (l < 0 || pos + l > data.size) return result
                    val slice = data.copyOfRange(pos, pos + l)
                    pos += l
                    result.add(Field(fieldNumber, wireType, bytes = slice))
                }
                5 -> {
                    if (pos + 4 > data.size) return result
                    val v = ByteBuffer.wrap(data, pos, 4).order(ByteOrder.LITTLE_ENDIAN).int
                    pos += 4
                    result.add(Field(fieldNumber, wireType, fixed32 = v))
                }
                else -> return result
            }
        }
        return result
    }

    private fun readVarint(data: ByteArray, start: Int): Pair<Long, Int> {
        var shift = 0
        var value = 0L
        var pos = start
        while (pos < data.size && shift < 64) {
            val b = data[pos++].toInt() and 0xFF
            value = value or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) return value to pos
            shift += 7
        }
        return value to pos
    }

    /** Modbus CRC16 used by Dwarf 3 BLE frame envelopes. */
    fun crc16Modbus(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int {
        var crc = 0xFFFF
        for (i in offset until offset + length) {
            crc = crc xor (data[i].toInt() and 0xFF)
            repeat(8) {
                val odd = (crc and 0x0001) != 0
                crc = crc ushr 1
                if (odd) crc = crc xor 0xA001
            }
        }
        return crc and 0xFFFF
    }
}
