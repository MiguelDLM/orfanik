package com.openloy.led.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Calendar
import java.util.UUID
import java.util.zip.CRC32

object IPixelUuids {
    val SERVICE: UUID = UUID.fromString("000000FA-0000-1000-8000-00805F9B34FB")
    val WRITE: UUID = UUID.fromString("0000FA02-0000-1000-8000-00805F9B34FB")
    val NOTIFY: UUID = UUID.fromString("0000FA03-0000-1000-8000-00805F9B34FB")
}

/**
 * Encoder for iPixel Color / LED_BLE_* devices (service 000000FA, write FA02, notify FA03).
 * Verified against go-ipxl and ipixel-ctrl specifications.
 */
object IPixelProtocol {

    const val DIY_QUIT_NOSAVE = 0
    const val DIY_ENTER_CLEAR = 1
    const val DIY_QUIT_KEEP = 2
    const val DIY_ENTER_NO_CLEAR = 3

    private const val MAX_POSITIONS_PER_PACKET = 120

    /** Map device type byte (byte[4] of 0x8001 response) to (width, height). */
    fun dimensionsForDeviceByte(deviceByte: Int): Pair<Int, Int> = when (deviceByte and 0xFF) {
        128 -> 64 to 64
        129 -> 32 to 32
        130 -> 32 to 16
        131 -> 64 to 16
        132 -> 96 to 16
        133 -> 64 to 20
        134 -> 128 to 32
        135 -> 144 to 16
        136 -> 192 to 16
        137 -> 48 to 24
        138 -> 64 to 32
        139 -> 96 to 32
        140 -> 128 to 32
        141 -> 96 to 32
        142 -> 160 to 32
        143 -> 192 to 32
        144 -> 256 to 32
        145 -> 320 to 32
        146 -> 384 to 32
        147 -> 448 to 32
        else -> 32 to 16
    }

    /** Send current time; also acts as init handshake triggering device info on FA03. */
    fun setTime(calendar: Calendar = Calendar.getInstance()): ByteArray {
        val h = calendar.get(Calendar.HOUR_OF_DAY)
        val m = calendar.get(Calendar.MINUTE)
        val s = calendar.get(Calendar.SECOND)
        return byteArrayOf(8, 0, 0x01, 0x80.toByte(), h.toByte(), m.toByte(), s.toByte(), 0)
    }

    /** Power on/off (0x0107). */
    fun setPower(on: Boolean): ByteArray =
        byteArrayOf(5, 0, 0x07, 0x01, (if (on) 1 else 0).toByte())

    /** Brightness 1..100 (0x8004). */
    fun setBrightness(percent: Int): ByteArray {
        val p = percent.coerceIn(1, 100)
        return byteArrayOf(5, 0, 0x04, 0x80.toByte(), p.toByte())
    }

    /** Upside-down orientation (0x8006): 0 = normal (0°), 1 = upside down (180°). */
    fun setUpsideDown(upsideDown: Boolean): ByteArray =
        byteArrayOf(5, 0, 0x06, 0x80.toByte(), (if (upsideDown) 1 else 0).toByte())

    /** Return to factory default display mode (0x8003). */
    fun setDefaultMode(): ByteArray =
        byteArrayOf(4, 0, 0x03, 0x80.toByte())

    /**
     * Switch DIY mode (0x0104):
     * - 1 (DIY_ENTER_CLEAR): enter DIY and clear screen immediately
     * - 3 (DIY_ENTER_NO_CLEAR): enter DIY keeping current pixels
     * - 2 (DIY_QUIT_KEEP): quit DIY keeping current image
     * - 0 (DIY_QUIT_NOSAVE): quit DIY discarding image
     */
    fun setDiyMode(mode: Int = DIY_ENTER_CLEAR): ByteArray =
        byteArrayOf(5, 0, 0x04, 0x01, (mode and 0xFF).toByte())

    /** Draw a single pixel (R, G, B at X, Y). */
    fun setPixel(x: Int, y: Int, colorRgb: Int): ByteArray =
        setPixelsBatch(colorRgb, listOf(x to y)).first()

    /**
     * Batch up to 120 pixels sharing the same RGB color into a single BLE command (0x0105):
     * [lenLo, lenHi, 0x05, 0x01, 0x00, R, G, B, x0, y0, x1, y1, ...]
     *
     * Eliminates row-by-row scanning by updating up to 120 pixels per BLE packet!
     */
    fun setPixelsBatch(colorRgb: Int, positions: List<Pair<Int, Int>>): List<ByteArray> {
        if (positions.isEmpty()) return emptyList()
        val r = ((colorRgb shr 16) and 0xFF).toByte()
        val g = ((colorRgb shr 8) and 0xFF).toByte()
        val b = (colorRgb and 0xFF).toByte()

        return positions.chunked(MAX_POSITIONS_PER_PACKET).map { chunk ->
            val totalLen = 8 + chunk.size * 2
            val pkt = ByteArray(totalLen)
            pkt[0] = (totalLen and 0xFF).toByte()
            pkt[1] = ((totalLen shr 8) and 0xFF).toByte()
            pkt[2] = 0x05
            pkt[3] = 0x01
            pkt[4] = 0x00
            pkt[5] = r
            pkt[6] = g
            pkt[7] = b
            var pos = 8
            for ((x, y) in chunk) {
                pkt[pos++] = (x and 0xFF).toByte()
                pkt[pos++] = (y and 0xFF).toByte()
            }
            pkt
        }
    }

    /**
     * Encode an entire width×height frame into minimal color-grouped batch packets.
     * If clearFirst is true, prepends DIY_ENTER_CLEAR (clearing black pixels in 1 command)
     * and only transmits non-black colors.
     * If prevPixels is supplied, transmits ONLY changed pixels grouped by target color (including black)!
     */
    fun buildFrameBatchPackets(
        pixels: IntArray,
        width: Int,
        height: Int,
        prevPixels: IntArray? = null,
        enterAndClearFirst: Boolean = false
    ): List<ByteArray> {
        val packets = mutableListOf<ByteArray>()
        if (enterAndClearFirst) {
            packets.add(setDiyMode(DIY_ENTER_CLEAR))
        }

        val byColor = linkedMapOf<Int, MutableList<Pair<Int, Int>>>()
        for (y in 0 until height) {
            val rowOff = y * width
            for (x in 0 until width) {
                val idx = rowOff + x
                val rgb = pixels[idx] and 0x00FFFFFF
                if (prevPixels != null && prevPixels.size == pixels.size) {
                    val old = prevPixels[idx] and 0x00FFFFFF
                    if (rgb != old) {
                        byColor.getOrPut(rgb) { mutableListOf() }.add(x to y)
                    }
                } else if (rgb != 0) {
                    byColor.getOrPut(rgb) { mutableListOf() }.add(x to y)
                }
            }
        }

        for ((rgb, coords) in byColor) {
            packets.addAll(setPixelsBatch(rgb, coords))
        }
        return packets
    }

    /** Switch to built-in clock mode (0x0106). */
    fun setClockMode(
        style: Int = 1,
        is24h: Boolean = true,
        showDate: Boolean = false,
        calendar: Calendar = Calendar.getInstance()
    ): ByteArray {
        val year = (calendar.get(Calendar.YEAR) % 100)
        val month = calendar.get(Calendar.MONTH) + 1
        val day = calendar.get(Calendar.DAY_OF_MONTH)
        val dow = when (calendar.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            Calendar.SATURDAY -> 6
            else -> 7
        }
        return byteArrayOf(
            11, 0,
            0x06, 0x01,
            style.toByte(),
            (if (is24h) 1 else 0).toByte(),
            (if (showDate) 1 else 0).toByte(),
            year.toByte(),
            month.toByte(),
            day.toByte(),
            dow.toByte()
        )
    }

    const val TYPE_IMAGE = 2
    const val TYPE_GIF = 3
    const val TYPE_TEXT = 4

    /** Channel slot value used when previewing without persisting to a device channel. */
    const val PREVIEW_NO_SAVE_SLOT = 0x65

    /**
     * Build chunked PNG (TYPE_IMAGE=2), GIF (TYPE_GIF=3), or native Text (TYPE_TEXT=4) frames
     * using the verified 15-byte `payloadChannel` header from `com.wifiled.ipixels.core.SendCore`:
     * [lenLo, lenHi, type0, type1, option, frameLen(4B LE), crc32(4B LE), tailFlag, slotByte, ...data]
     */
    fun buildChannelMediaFrames(
        mediaBytes: ByteArray,
        type: Int,
        slot: Int = 1,
        saveToChannel: Boolean = false,
        maxBlockBytes: Int = 4096
    ): List<ByteArray> {
        val (type0, type1) = when (type) {
            TYPE_IMAGE -> 0x02.toByte() to 0x00.toByte()
            TYPE_GIF -> 0x03.toByte() to 0x00.toByte()
            TYPE_TEXT -> 0x00.toByte() to 0x01.toByte()
            else -> 0x02.toByte() to 0x00.toByte()
        }
        val tailFlag: Byte = if (type == TYPE_GIF) 0x02 else 0x00
        val slotByte: Byte = if (saveToChannel) slot.coerceIn(1, 99).toByte() else PREVIEW_NO_SAVE_SLOT.toByte()
        val totalCrc = CRC32().apply { update(mediaBytes) }.value.toInt()
        val frames = mutableListOf<ByteArray>()
        var offset = 0
        var first = true

        while (offset < mediaBytes.size) {
            val len = (mediaBytes.size - offset).coerceAtMost(maxBlockBytes)
            val slice = mediaBytes.copyOfRange(offset, offset + len)
            val totalFrameLen = 15 + len
            val buf = ByteBuffer.allocate(totalFrameLen).order(ByteOrder.LITTLE_ENDIAN)
            buf.putShort(totalFrameLen.toShort())
            buf.put(type0)
            buf.put(type1)
            buf.put(if (first) 0x00 else 0x02)
            buf.putInt(mediaBytes.size)
            buf.putInt(totalCrc)
            buf.put(tailFlag)
            buf.put(slotByte)
            buf.put(slice)
            frames.add(buf.array())
            offset += len
            first = false
        }
        return frames
    }

    /**
     * Backward-compatible helper for PNG/GIF upload.
     */
    fun buildMediaFrames(
        mediaBytes: ByteArray,
        isGif: Boolean,
        maxChunkBytes: Int = 4096,
        slot: Int = 1,
        saveToChannel: Boolean = false
    ): List<ByteArray> = buildChannelMediaFrames(
        mediaBytes = mediaBytes,
        type = if (isGif) TYPE_GIF else TYPE_IMAGE,
        slot = slot,
        saveToChannel = saveToChannel,
        maxBlockBytes = maxChunkBytes
    )

    data class NativeTextGlyph(
        val width: Int,
        val height: Int,
        val colorRgb: Int,
        val pixels: IntArray
    )

    /**
     * Encode a single glyph's non-black pixels into 1bpp rows padded to multiples of 8 pixels,
     * LSB = first pixel in each 8-pixel byte (matching `TextAgreement.getTextData`).
     */
    fun encodeGlyph1bppLsb(pixels: IntArray, width: Int, height: Int): ByteArray {
        val paddedW = ((width + 7) / 8) * 8
        val bytesPerRow = paddedW / 8
        val out = ByteArray(bytesPerRow * height)
        for (y in 0 until height) {
            val rowOut = y * bytesPerRow
            val rowIn = y * width
            for (x in 0 until width) {
                val rgb = pixels[rowIn + x] and 0x00FFFFFF
                if (rgb != 0) {
                    val byteIdx = rowOut + (x ushr 3)
                    val bit = x and 7
                    out[byteIdx] = (out[byteIdx].toInt() or (1 shl bit)).toByte()
                }
            }
        }
        return out
    }

    /**
     * Build the native iPixel `TYPE_TEXT` payload (`textHead` 14B + optional 3B border + glyph records).
     *
     * Header layout (`ITextProcess.getTextHead`):
     * `[nCharsLo, nCharsHi, alignH, alignV, effect, speed, colorMode, R, G, B, bgActive, bgR, bgG, bgB]`
     * Each glyph: `[0x80, R, G, B, charW, charH, ...1bppLsbBytes]`
     */
    fun buildNativeTextData(
        glyphs: List<NativeTextGlyph>,
        textColorRgb: Int,
        bgColorRgb: Int = 0x000000,
        alignH: Int = 1,
        alignV: Int = 1,
        effect: Int = 1,
        speed: Int = 50,
        reverseDirection: Boolean = false,
        colorMode: Int = 1,
        borderType: Int? = null,
        borderSpeed: Int = 50,
        borderEffect: Int = 0
    ): ByteArray {
        val out = ByteBuffer.allocate(14 + (if (borderType != null) 3 else 0) + glyphs.sumOf {
            6 + ((it.width + 7) / 8) * it.height
        }).order(ByteOrder.LITTLE_ENDIAN)

        val effectiveEffect = if (reverseDirection) (effect + 128) else effect
        val bgActive = if ((bgColorRgb and 0x00FFFFFF) != 0) 1 else 0

        out.putShort(glyphs.size.toShort())
        out.put(alignH.toByte())
        out.put(alignV.toByte())
        out.put((effectiveEffect and 0xFF).toByte())
        out.put(speed.coerceIn(1, 100).toByte())
        out.put(colorMode.toByte())
        out.put(((textColorRgb shr 16) and 0xFF).toByte())
        out.put(((textColorRgb shr 8) and 0xFF).toByte())
        out.put((textColorRgb and 0xFF).toByte())
        out.put(bgActive.toByte())
        out.put(((bgColorRgb shr 16) and 0xFF).toByte())
        out.put(((bgColorRgb shr 8) and 0xFF).toByte())
        out.put((bgColorRgb and 0xFF).toByte())

        if (borderType != null) {
            out.put(borderType.toByte())
            out.put(borderSpeed.toByte())
            out.put(borderEffect.toByte())
        }

        for (g in glyphs) {
            out.put(0x80.toByte())
            out.put(((g.colorRgb shr 16) and 0xFF).toByte())
            out.put(((g.colorRgb shr 8) and 0xFF).toByte())
            out.put((g.colorRgb and 0xFF).toByte())
            out.put(g.width.coerceIn(1, 255).toByte())
            out.put(g.height.coerceIn(1, 255).toByte())
            out.put(encodeGlyph1bppLsb(g.pixels, g.width, g.height))
        }

        return out.array()
    }

    /** Delete all stored programs on device (`0x8003`). */
    fun deleteAllData(): ByteArray = byteArrayOf(4, 0, 0x03, 0x80.toByte())

    /** Exit current mode (`0x0101`). */
    fun sendExitCmd(): ByteArray = byteArrayOf(4, 0, 0x01, 0x01)

    /** Set hardware text scroll speed (`0x0103`, 1..100). */
    fun setTextSpeed(speed: Int): ByteArray =
        byteArrayOf(5, 0, 0x03, 0x01, speed.coerceIn(1, 100).toByte())

    /** Set rhythm mode (`0x0100`): [mode, style]. */
    fun setRhythmMode(mode: Int, style: Int = 0): ByteArray =
        byteArrayOf(6, 0, 0x00, 0x01, mode.toByte(), style.toByte())

    /**
     * Send 11-band equalizer levels (each 0..15) for rhythm visualizer (`0x0201`).
     */
    fun setRhythmChart(style: Int, levels: IntArray): ByteArray {
        val pkt = ByteArray(16)
        pkt[0] = 16
        pkt[1] = 0
        pkt[2] = 0x01
        pkt[3] = 0x02
        pkt[4] = style.toByte()
        for (i in 0 until 11) {
            val v = if (i < levels.size) levels[i].coerceIn(0, 15) else 0
            pkt[5 + i] = v.toByte()
        }
        return pkt
    }

    /** Hardware countdown (`0x800D`): mode (0=stop,1=start,2=pause), min, sec. */
    fun setCountdown(mode: Int, minutes: Int, seconds: Int): ByteArray =
        byteArrayOf(
            7, 0, 0x0D, 0x80.toByte(),
            mode.toByte(),
            minutes.coerceIn(0, 99).toByte(),
            seconds.coerceIn(0, 59).toByte()
        )

    /** Hardware stopwatch / chronograph (`0x8009`): 0=reset, 1=start, 2=pause. */
    fun setChronograph(mode: Int): ByteArray =
        byteArrayOf(5, 0, 0x09, 0x80.toByte(), mode.toByte())

    /** Hardware scoreboard (`0x800A`): two 16-bit big-endian scores. */
    fun setScoreboard(scoreA: Int, scoreB: Int): ByteArray {
        val a = scoreA.coerceIn(0, 9999)
        val b = scoreB.coerceIn(0, 9999)
        return byteArrayOf(
            8, 0, 0x0A, 0x80.toByte(),
            ((a shr 8) and 0xFF).toByte(), (a and 0xFF).toByte(),
            ((b shr 8) and 0xFF).toByte(), (b and 0xFF).toByte()
        )
    }

    /** Select active channel slot (`0x8008`, 1..99). */
    fun selectChannelSlot(slot: Int): ByteArray =
        byteArrayOf(7, 0, 0x08, 0x80.toByte(), 1, 0, slot.coerceIn(1, 99).toByte())

    /** Delete stored channel slot indices (`0x0102`). */
    fun deleteChannelSlots(indices: List<Int>): ByteArray {
        val totalLen = 6 + indices.size
        val pkt = ByteArray(totalLen)
        pkt[0] = (totalLen and 0xFF).toByte()
        pkt[1] = ((totalLen shr 8) and 0xFF).toByte()
        pkt[2] = 0x02
        pkt[3] = 0x01
        pkt[4] = (indices.size and 0xFF).toByte()
        pkt[5] = ((indices.size shr 8) and 0xFF).toByte()
        indices.forEachIndexed { idx, slot ->
            pkt[6 + idx] = slot.coerceIn(0, 255).toByte()
        }
        return pkt
    }

    data class IPixelDeviceInfo(
        val sizeCode: Int,
        val width: Int,
        val height: Int,
        val mcuVersionCode: Int?,
        val mcuVersionLabel: String?,
        val bleVersionLabel: String?,
        val boardModel: String?,
        val rawHex: String
    )

    fun mapMcuModelCode(mcuVersion: Int): String? = when {
        mcuVersion in 200..299 -> "TR2104R003_02"
        mcuVersion in 300..399 -> "TR2204R009_03"
        mcuVersion in 400..499 -> "TR2104R003_04"
        mcuVersion == 508 -> "TR2304R004-16"
        mcuVersion in 500..599 -> "TR2304R004-05"
        mcuVersion in 700..799 -> "TR2104R003-07"
        mcuVersion in 800..899 -> "R2305R021_08"
        mcuVersion in 1000..1099 -> "TR2304R009-10"
        mcuVersion in 1300..1399 -> "R2305R021_13"
        mcuVersion in 1600..1699 -> "TR2304R004-16"
        mcuVersion in 2800..2899 -> "TR2408R015_28"
        mcuVersion in 2900..2999 -> "TR2408R015_29"
        mcuVersion in 3000..3099 -> "TR2504R005_30"
        mcuVersion in 3100..3199 -> "TR2504R006_31"
        mcuVersion in 3200..3299 -> "TR2504R007_32"
        mcuVersion in 3300..3399 -> "TR2504R008_33"
        mcuVersion in 3600..3699 -> "TR2509R024_36"
        mcuVersion in 4000..4099 -> "TR2601R025_40"
        mcuVersion in 4100..4199 -> "TR2601R019_41"
        mcuVersion in 4200..4299 -> "TR2601R026_42"
        mcuVersion in 4300..4399 -> "TR2601R027_43"
        mcuVersion in 4500..4599 -> "TR2512R013_45"
        else -> null
    }

    /** Query MCU and BLE firmware versions (`0x8005`). */
    fun getDeviceVersion(): ByteArray = byteArrayOf(4, 0, 0x05, 0x80.toByte())

    fun parseDeviceInfoResponse(data: ByteArray): IPixelDeviceInfo? {
        if (data.size < 5) return null
        val cmd = data[2].toInt() and 0xFF
        val sub = data[3].toInt() and 0xFF
        if (sub != 0x80 || (cmd != 0x01 && cmd != 0x05)) return null

        val hex = data.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
        if (cmd == 0x01) {
            val sizeCode = data[4].toInt() and 0xFF
            val (w, h) = dimensionsForDeviceByte(sizeCode)
            return IPixelDeviceInfo(
                sizeCode = sizeCode,
                width = w,
                height = h,
                mcuVersionCode = null,
                mcuVersionLabel = null,
                bleVersionLabel = null,
                boardModel = null,
                rawHex = hex
            )
        } else {
            val mcuMaj = data[4].toInt() and 0xFF
            val mcuMin = if (data.size >= 6) (data[5].toInt() and 0xFF) else 0
            val mcuCode = mcuMaj * 100 + mcuMin
            val bleVer = if (data.size >= 8) "${data[6].toInt() and 0xFF}.%02d".format(data[7].toInt() and 0xFF) else null
            return IPixelDeviceInfo(
                sizeCode = 0,
                width = 0,
                height = 0,
                mcuVersionCode = mcuCode,
                mcuVersionLabel = "$mcuMaj.%02d".format(mcuMin),
                bleVersionLabel = bleVer,
                boardModel = mapMcuModelCode(mcuCode),
                rawHex = hex
            )
        }
    }
}
