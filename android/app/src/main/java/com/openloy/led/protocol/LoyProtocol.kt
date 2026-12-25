package com.openloy.led.protocol

import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.ceil

/**
 * Encoder for the LOY LED BLE/TLV binary protocol.
 *
 * Frame layout (little-endian):
 * [0..1]   0xAA 0x55   magic header
 * [2..3]   0xFF 0xFF   reserved/broadcast
 * [4..5]   length      len(tlv) + 4 + crcSize
 * [6..7]   sno         sequence number (u16 LE)
 * [8]      flags       0xC1 (bit7=checksum, bit6=ack), 0x81 when unack
 * [9]      opcode      0x02=SET, 0x03=GET, 0x07=DOWNLOAD
 * [10..]   tlv payload
 * [end-2]  checksum    sum(frame[0..end-3]) & 0xFFFF (u16 LE) if bit7 set
 */
class LoyProtocol(initialSno: Int = 1) {

    private val snoCounter = AtomicInteger(initialSno)

    fun nextSno(): Int {
        val current = snoCounter.getAndIncrement() and 0xFFFF
        return if (current == 0) {
            snoCounter.set(2)
            1
        } else {
            current
        }
    }

    fun buildFrame(
        tlvPayload: ByteArray,
        opcode: Int = LoyOpcodes.SET,
        sno: Int = nextSno(),
        expectAck: Boolean = true,
        includeChecksum: Boolean = true
    ): ByteArray {
        val flags = (if (includeChecksum) 0x80 else 0x00) or
            (if (expectAck) 0x40 else 0x00) or 0x01
        val crcSize = if (includeChecksum) 2 else 0
        val lengthField = tlvPayload.size + 4 + crcSize
        val totalSize = 6 + lengthField
        val frame = ByteArray(totalSize)

        frame[0] = 0xAA.toByte()
        frame[1] = 0x55.toByte()
        frame[2] = 0xFF.toByte()
        frame[3] = 0xFF.toByte()
        writeU16LE(frame, 4, lengthField)
        writeU16LE(frame, 6, sno and 0xFFFF)
        frame[8] = flags.toByte()
        frame[9] = opcode.toByte()
        System.arraycopy(tlvPayload, 0, frame, 10, tlvPayload.size)

        if (includeChecksum) {
            val cs = computeChecksum(frame, totalSize - 2)
            writeU16LE(frame, totalSize - 2, cs)
        }
        return frame
    }

    fun encodeTlv(tag: Int, value: ByteArray = ByteArray(0)): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag and 0xFF)
        when {
            value.size < 128 -> out.write(value.size)
            value.size < 256 -> {
                out.write(129)
                out.write(value.size)
            }
            else -> {
                out.write(130)
                out.write(value.size and 0xFF)
                out.write((value.size shr 8) and 0xFF)
            }
        }
        out.write(value)
        return out.toByteArray()
    }

    fun getDevInfoAll(sno: Int = nextSno()): ByteArray {
        val payload = ByteArrayOutputStream().apply {
            write(encodeTlv(LoyTags.DEV_INFO))
            write(encodeTlv(LoyTags.PARAM_DEV))
            write(encodeTlv(LoyTags.POWER))
            write(encodeTlv(LoyTags.LIGHT))
        }.toByteArray()
        return buildFrame(payload, opcode = LoyOpcodes.GET, sno = sno)
    }

    fun getPower(): ByteArray = buildFrame(encodeTlv(LoyTags.POWER), LoyOpcodes.GET)
    fun getLight(): ByteArray = buildFrame(encodeTlv(LoyTags.LIGHT), LoyOpcodes.GET)
    fun getRotate(): ByteArray = buildFrame(encodeTlv(LoyTags.ROTATE), LoyOpcodes.GET)

    /** Tag 4: power on/off (type=0 off, type=1 on). */
    fun setPower(on: Boolean): ByteArray {
        val value = byteArrayOf((if (on) 1 else 0).toByte(), 1)
        return buildFrame(encodeTlv(LoyTags.POWER, value), LoyOpcodes.SET)
    }

    /** Tag 6: fixed brightness (type=0, value_fix 1..15). Firmware treats 0 as 15. */
    fun setLight(level: Int): ByteArray {
        val clamped = level.coerceIn(1, 15)
        val value = byteArrayOf(0, clamped.toByte())
        return buildFrame(encodeTlv(LoyTags.LIGHT, value), LoyOpcodes.SET)
    }

    /** Tag 47: rotate 0 / 90 / 180 / 270 degrees. */
    fun setRotate(degrees: Int): ByteArray {
        val code = ((degrees % 360 + 360) % 360) / 90
        return buildFrame(encodeTlv(LoyTags.ROTATE, byteArrayOf(code.toByte())), LoyOpcodes.SET)
    }

    /** Tag 58: horizontal mirror. */
    fun setMirror(enabled: Boolean): ByteArray {
        val v = if (enabled) 1 else 0
        return buildFrame(encodeTlv(LoyTags.MIRROR, byteArrayOf(v.toByte())), LoyOpcodes.SET)
    }

    /** Tag 37: sync flag. */
    fun setSync(value: Int = 0): ByteArray =
        buildFrame(encodeTlv(LoyTags.SYNC, byteArrayOf(value.toByte())), LoyOpcodes.SET)

    /** Tag 5: set hardware RTC date/time (year u16 LE, month, day, hour, minute, second, 0, 0). */
    fun setTime(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int
    ): ByteArray {
        val buf = ByteArray(9)
        writeU16LE(buf, 0, year)
        buf[2] = month.coerceIn(1, 12).toByte()
        buf[3] = day.coerceIn(1, 31).toByte()
        buf[4] = hour.coerceIn(0, 23).toByte()
        buf[5] = minute.coerceIn(0, 59).toByte()
        buf[6] = second.coerceIn(0, 59).toByte()
        buf[7] = 0
        buf[8] = 0
        return buildFrame(encodeTlv(5, buf), LoyOpcodes.SET)
    }

    /** Tag 48: enter a game or interactive mode (id + 128). */
    fun setGameEnter(gameId: Int): ByteArray =
        buildFrame(encodeTlv(LoyTags.GAME, byteArrayOf((gameId + 128).toByte())), LoyOpcodes.SET)

    /** Tag 48: send directional or lifecycle command to active game/timer/graffiti mode. */
    fun setGameOpt(opt: GameOpt, expectAck: Boolean = false): ByteArray =
        buildFrame(
            encodeTlv(LoyTags.GAME, byteArrayOf(opt.code.toByte())),
            opcode = LoyOpcodes.SET,
            expectAck = expectAck
        )

    /** Tag 50 (type=1): fill rectangle in real-time draw mode. */
    fun setRtDrawRect(
        colorRgb: Int,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        expectAck: Boolean = false
    ): ByteArray {
        val buf = ByteArray(13)
        buf[0] = 1 // type = rect
        writeRgb(buf, 1, colorRgb)
        buf[4] = 0 // type_rect = 0
        writeU16LE(buf, 5, x0)
        writeU16LE(buf, 7, y0)
        writeU16LE(buf, 9, x1)
        writeU16LE(buf, 11, y1)
        return buildFrame(encodeTlv(LoyTags.RT_DRAW, buf), LoyOpcodes.SET, expectAck = expectAck)
    }

    /**
     * Tag 50 (type=0): draw a single-color 1bpp bitmap region (MSB-first per row).
     * pixels length must equal (x1 - x0 + 1) * (y1 - y0 + 1).
     */
    fun setRtDrawBitmap(
        colorRgb: Int,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        pixels: BooleanArray,
        expectAck: Boolean = false
    ): ByteArray {
        val width = x1 - x0 + 1
        val height = y1 - y0 + 1
        require(width > 0 && height > 0) { "Invalid bitmap bounds" }
        require(pixels.size == width * height) { "Expected ${width * height} pixels, got ${pixels.size}" }

        val rowBytes = ceil(width / 8.0).toInt()
        val buf = ByteArray(12 + height * rowBytes)
        buf[0] = 0 // type = bitmap
        writeRgb(buf, 1, colorRgb)
        writeU16LE(buf, 4, x0)
        writeU16LE(buf, 6, y0)
        writeU16LE(buf, 8, x1)
        writeU16LE(buf, 10, y1)

        var pos = 12
        for (y in 0 until height) {
            var acc = 0
            var bit = 7
            val rowOffset = y * width
            for (x in 0 until width) {
                if (pixels[rowOffset + x]) {
                    acc = acc or (1 shl bit)
                }
                if (bit == 0) {
                    buf[pos++] = acc.toByte()
                    acc = 0
                    bit = 7
                } else {
                    bit--
                }
            }
            if (bit < 7) {
                buf[pos++] = acc.toByte()
            }
        }
        return buildFrame(encodeTlv(LoyTags.RT_DRAW, buf), LoyOpcodes.SET, expectAck = expectAck)
    }

    /** Tag 50 (type=16 semantics): compact bounding box for a set of drawn points. */
    fun setRtDrawPoints(colorRgb: Int, points: List<Pair<Int, Int>>, expectAck: Boolean = false): ByteArray {
        require(points.isNotEmpty()) { "Points list cannot be empty" }
        val minX = points.minOf { it.first }
        val maxX = points.maxOf { it.first }
        val minY = points.minOf { it.second }
        val maxY = points.maxOf { it.second }
        val w = maxX - minX + 1
        val h = maxY - minY + 1
        val mask = BooleanArray(w * h)
        for ((x, y) in points) {
            mask[(x - minX) + (y - minY) * w] = true
        }
        return setRtDrawBitmap(colorRgb, minX, minY, maxX, maxY, mask, expectAck)
    }

    /** Tag 51 (type=0): clock mode. */
    fun setAniNumClock(fmt: Int = 0): ByteArray =
        buildFrame(encodeTlv(LoyTags.ANI_NUM, byteArrayOf(0, fmt.toByte())), LoyOpcodes.SET)

    /** Tag 51 (type=1): countdown timer mode. */
    fun setAniNumTimer(h: Int, m: Int, s: Int, fmt: Int = 0): ByteArray =
        buildFrame(
            encodeTlv(
                LoyTags.ANI_NUM,
                byteArrayOf(1, fmt.toByte(), h.toByte(), m.toByte(), s.toByte())
            ),
            LoyOpcodes.SET
        )

    /** Tag 51 (type=2): stopwatch mode. */
    fun setAniNumStopwatch(fmt: Int = 0): ByteArray =
        buildFrame(encodeTlv(LoyTags.ANI_NUM, byteArrayOf(2, fmt.toByte())), LoyOpcodes.SET)

    /** Tag 51 (type=3): scoreboard mode. */
    fun setAniNumScore(scoreRed: Int, scoreBlue: Int, fmt: Int = 0): ByteArray {
        val buf = ByteArray(6)
        buf[0] = 3
        buf[1] = fmt.toByte()
        writeU16LE(buf, 2, scoreRed)
        writeU16LE(buf, 4, scoreBlue)
        return buildFrame(encodeTlv(LoyTags.ANI_NUM, buf), LoyOpcodes.SET)
    }

    /** Tag 51 (type=5, style_light=1): solid ambient color mode. */
    fun setAniNumSolidColor(colorRgb: Int): ByteArray {
        val buf = ByteArray(6)
        buf[0] = 5
        buf[1] = 1
        buf[2] = 0
        writeU24LE(buf, 3, colorRgb)
        return buildFrame(encodeTlv(LoyTags.ANI_NUM, buf), LoyOpcodes.SET)
    }

    companion object {
        fun computeChecksum(data: ByteArray, lengthWithoutCrc: Int): Int {
            var sum = 0
            for (i in 0 until lengthWithoutCrc) {
                sum += data[i].toInt() and 0xFF
            }
            return sum and 0xFFFF
        }

        fun writeU16LE(buf: ByteArray, offset: Int, value: Int) {
            buf[offset] = (value and 0xFF).toByte()
            buf[offset + 1] = ((value shr 8) and 0xFF).toByte()
        }

        fun writeU24LE(buf: ByteArray, offset: Int, value: Int) {
            buf[offset] = (value and 0xFF).toByte()
            buf[offset + 1] = ((value shr 8) and 0xFF).toByte()
            buf[offset + 2] = ((value shr 16) and 0xFF).toByte()
        }

        /** Writes 24-bit color in R, G, B byte order (used by RT_DRAW on LOY backpacks). */
        fun writeRgb(buf: ByteArray, offset: Int, colorRgb: Int) {
            buf[offset] = ((colorRgb shr 16) and 0xFF).toByte()
            buf[offset + 1] = ((colorRgb shr 8) and 0xFF).toByte()
            buf[offset + 2] = (colorRgb and 0xFF).toByte()
        }

        fun readU16LE(buf: ByteArray, offset: Int): Int =
            (buf[offset].toInt() and 0xFF) or ((buf[offset + 1].toInt() and 0xFF) shl 8)

        fun readU32LE(buf: ByteArray, offset: Int): Long =
            (buf[offset].toLong() and 0xFFL) or
                ((buf[offset + 1].toLong() and 0xFFL) shl 8) or
                ((buf[offset + 2].toLong() and 0xFFL) shl 16) or
                ((buf[offset + 3].toLong() and 0xFFL) shl 24)
    }
}
