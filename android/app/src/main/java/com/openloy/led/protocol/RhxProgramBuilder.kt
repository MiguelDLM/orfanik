package com.openloy.led.protocol

import java.io.ByteArrayOutputStream
import java.util.Calendar

/**
 * Serializador exacto de programas RHXPlus verificado en hardware real (`RHX8-Q1C`, 64×64,
 * `ScanF code=321`, `grey = 0`, 1 plano por canal).
 *
 * El payload de `78 E1` comienza con `0x00 0xFF` y termina en `0x04 + sum(payload[1..-4]):u32_BE`,
 * cumpliendo `payload.size == totalPlus1`.
 */
object RhxProgramBuilder {

    /** Firma del bloque de proyecto antes del JSON (`ProPhoneMsg`). */
    private const val PROJECT_MAGIC = "ProPhoneMsg-R)HPHMSG(X-S-R)HPHMSG(X-"

    /** Bloque `readSetting` de 92 bytes verificado para `ScanF code=321` (`1/32`, `64×64`). */
    val DEFAULT_SCREEN_SETTING_321: ByteArray = byteArrayOf(
        0x00, 0x59, 0x01, 0x01, 0x41, 0x00, 0x40, 0x00, 0x40, 0x00, 0x00, 0x00, 0x00, 0x01, 0x03, 0x00,
        0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x01,
        0x02, 0x20, 0x00, 0x40, 0x00, 0x20, 0x08, 0x01, 0x00, 0x01, 0x02, 0x00, 0x01, 0x02, 0x03, 0x04,
        0x05, 0x06, 0x07, 0x08, 0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F, 0x10, 0x11, 0x12, 0x13, 0x14,
        0x15, 0x16, 0x17, 0x18, 0x19, 0x1A, 0x1B, 0x1C, 0x1D, 0x1E, 0x1F, 0x07, 0x06, 0x05, 0x04, 0x03,
        0x02, 0x01, 0x00, 0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x7F
    )

    /** Efectos oficiales de entrada/transición para imágenes (`ImageProperty.qml`). */
    val IMAGE_EFFECTS: List<Pair<Int, String>> = listOf(
        1 to "Estática",
        0 to "Brillo",
        2 to "Aleatorio",
        3 to "Cortina arriba",
        4 to "Cortina abajo",
        5 to "Cortina izq.",
        6 to "Cortina der.",
        7 to "Cerrar vertical",
        8 to "Abrir vertical",
        9 to "Cerrar horizontal",
        10 to "Abrir horizontal",
        11 to "Persiana vertical",
        12 to "Persiana horizontal",
        13 to "Subir",
        14 to "Bajar",
        15 to "Entrar izquierda",
        16 to "Entrar derecha",
        17 to "Scroll arriba",
        18 to "Scroll abajo",
        19 to "Scroll izquierda",
        20 to "Scroll derecha",
        21 to "Láser abajo",
        22 to "Láser arriba",
        23 to "Láser izquierda",
        24 to "Láser derecha"
    )

    /** Orden físico de canales verificado en hardware `RHX8-Q1C` (P0=B, P1=R, P2=G). */
    val DEFAULT_CHANNEL_SHIFTS: IntArray = intArrayOf(0, 16, 8)

    /** Separador de 11 bytes + 8 ceros antes de `0x04` (verificado en volcado real). */
    private val TRAILER_PREFIX = byteArrayOf(
        0x00,
        0xA5.toByte(), 0xFF.toByte(),
        0xA5.toByte(), 0xFF.toByte(),
        0xA5.toByte(), 0xFF.toByte(),
        0xA5.toByte(), 0xFF.toByte(),
        0xA5.toByte(), 0xFF.toByte(),
        0x00, 0x00, 0x00, 0x00,
        0x00, 0x00, 0x00, 0x00,
        0x04
    )

    private fun ByteArrayOutputStream.writeBe(value: Int, byteCount: Int) {
        for (shift in (byteCount - 1) * 8 downTo 0 step 8) {
            write((value ushr shift) and 0xFF)
        }
    }

    private fun replaceBe(buf: ByteArray, pos: Int, value: Int, byteCount: Int) {
        for (i in 0 until byteCount) {
            val shift = (byteCount - 1 - i) * 8
            buf[pos + i] = ((value ushr shift) and 0xFF).toByte()
        }
    }

    private fun sumUnsigned(data: ByteArray, from: Int = 0, to: Int = data.size): Int {
        var sum = 0
        for (i in from until to.coerceAtMost(data.size)) {
            sum += data[i].toInt() and 0xFF
        }
        return sum
    }

    /** Conservado por compatibilidad con tests existentes: alinea el ancho RGB24 a múltiplo de 8. */
    fun encodeRgbFrameAligned8(pixels: IntArray, width: Int, height: Int): ByteArray {
        val safeW = width.coerceAtLeast(1)
        val safeH = height.coerceAtLeast(1)
        val alignedW = if ((safeW and 7) == 0) safeW else (safeW + 7) and -8
        val out = ByteArray(alignedW * safeH * 3)
        var dst = 0
        for (y in 0 until safeH) {
            val rowOffset = y * safeW
            for (x in 0 until alignedW) {
                val rgb = if (x < safeW && rowOffset + x < pixels.size) pixels[rowOffset + x] else 0
                out[dst++] = ((rgb ushr 16) and 0xFF).toByte()
                out[dst++] = ((rgb ushr 8) and 0xFF).toByte()
                out[dst++] = (rgb and 0xFF).toByte()
            }
        }
        return out
    }

    /**
     * Empaquetado exacto de `GenerateData::getBmpData` (`0x43d260c`):
     *   `for chan in channelShifts` → `for bit in 7 downTo (8 - planes)` → `y` → `x` (8 px/byte MSB-first).
     */
    fun encodeBitplanes(
        pixels: IntArray,
        width: Int,
        height: Int,
        colorCount: Int = 2,
        grey: Int = 0,
        channelShifts: IntArray = DEFAULT_CHANNEL_SHIFTS
    ): ByteArray {
        val safeW = width.coerceAtLeast(1)
        val safeH = height.coerceAtLeast(1)
        val alignedW = if ((safeW and 7) == 0) safeW else (safeW + 7) and -8
        val channels = (colorCount + 1).coerceIn(1, 3)
        val planes = (grey + 1).coerceIn(1, 8)
        val bytesPerRow = alignedW ushr 3
        val out = ByteArray(channels * planes * safeH * bytesPerRow)
        var dst = 0

        for (chan in 0 until channels) {
            val shift = channelShifts.getOrElse(chan) {
                when (chan) {
                    0 -> 16
                    1 -> 8
                    else -> 0
                }
            }
            for (bit in 7 downTo (8 - planes)) {
                val mask = 1 shl bit
                for (y in 0 until safeH) {
                    val rowOffset = y * safeW
                    for (xByte in 0 until bytesPerRow) {
                        var packed = 0
                        val xBase = xByte shl 3
                        for (b in 0..7) {
                            val x = xBase + b
                            val rgb = if (x < safeW && rowOffset + x < pixels.size) {
                                pixels[rowOffset + x]
                            } else {
                                0
                            }
                            val c = (rgb ushr shift) and 0xFF
                            if ((c and mask) != 0) {
                                packed = packed or (0x80 ushr b)
                            }
                        }
                        out[dst++] = packed.toByte()
                    }
                }
            }
        }
        return out
    }

    /**
     * Construye un programa RHXPlus verificado en `RHX8-Q1C` (`64×64`).
     */
    fun buildProgramPayload(
        frames: List<IntArray>,
        width: Int,
        height: Int,
        delayMs: Int = 100,
        grey: Int = 0,
        colorCount: Int = 2,
        now: Calendar = Calendar.getInstance(),
        screenSetting: ByteArray = DEFAULT_SCREEN_SETTING_321,
        channelShifts: IntArray = DEFAULT_CHANNEL_SHIFTS,
        scrollLeft: Boolean = false,
        showStyleOverride: Int? = null
    ): ByteArray {
        val safeW = width.coerceAtLeast(1)
        val safeH = height.coerceAtLeast(1)
        val safeDelay = delayMs.coerceIn(20, 5000)
        val safeFrames = if (frames.isEmpty()) listOf(IntArray(safeW * safeH)) else frames
        val isAnim = safeFrames.size > 1

        val out = ByteArrayOutputStream()
        out.write(0x00)                  // [0] byte inicial obligatorio para 78 E1
        out.write(0xFF)                  // [1] magic
        out.writeBe(0, 4)                // [2..5] progTableOffset
        out.writeBe(safeW, 2)            // [6..7] width
        out.writeBe(safeH, 2)            // [8..9] height
        out.write(0x00)                  // [10]
        out.writeBe(0, 4)                // [11..14] jsonEnd
        out.writeBe(0, 4)                // [15..18] totalPlus1
        out.write(0x03); out.write(0x03) // [19..20]
        out.write(0xFC); out.write(0xFC) // [21..22]
        out.writeBe(0, 4)                // [23..26] scrWrite
        out.writeBe(0x0C, 4)             // [27..30] tblSize = 0x0C
        out.writeBe(0, 4)                // [31..34] bpEnd
        repeat(8) { out.write(0x00) }    // [35..42] reservado

        val scrWrite = out.size() + 2
        out.write(screenSetting)

        val programTableOffset = out.size() + 2
        out.write(0x01)
        val progPosSlot = out.size()
        out.writeBe(0, 4)

        val prog0Offset = out.size() + 2
        out.write(0x01)
        out.write(0x00)
        val rectPosSlot = out.size()
        out.writeBe(0, 4)
        repeat(8) { out.write(0x00) }
        out.write(0x0A)
        repeat(10) { out.write(0x00) }

        val rect0Offset = out.size() + 2
        out.write(0x01)
        out.write(0x00); out.write(safeW and 0xFF)
        out.write(0x00); out.write(safeH and 0xFF)
        out.write(0x00); out.write(safeW and 0xFF)
        out.write(0x00); out.write(0x00)
        out.write(0x01); out.write(0x00); out.write(0x00); out.write(0x05)
        val infoPosSlot = out.size()
        out.writeBe(0, 4)
        repeat(13) { out.write(0x00) }

        val info0Offset = out.size() + 2
        val showStyle = showStyleOverride ?: when {
            isAnim -> 0x19
            scrollLeft -> 0x13
            else -> 0x01
        }
        out.write(showStyle and 0xFF)
        out.write((safeDelay / 20).coerceIn(1, 255))
        out.write(if (isAnim || showStyle != 0x01) 0x00 else 0x01)
        out.writeBe(safeFrames.size, 2)
        out.writeBe(safeW, 2)
        out.writeBe(safeH, 2)
        out.write(0x00)
        out.writeBe(out.size() + 6, 4)
        for (frame in safeFrames) {
            out.write(encodeBitplanes(frame, safeW, safeH, colorCount, grey, channelShifts))
        }
        val bpEnd = out.size() + 2

        out.write(0x00)
        val json = """{"Name":"Orfanik","Width":$safeW,"Height":$safeH,"Frames":${safeFrames.size},"Delay":$safeDelay}"""
            .toByteArray(Charsets.UTF_8)
        val magicBytes = PROJECT_MAGIC.toByteArray(Charsets.US_ASCII)
        out.write(0x01)
        out.writeBe(magicBytes.size + json.size, 4)
        out.write(magicBytes)
        out.write(json)
        out.writeBe(sumUnsigned(json), 4)
        val jsonEnd = out.size() + 2

        out.write(TRAILER_PREFIX)
        val preSum = out.toByteArray()
        val totalPlus1 = preSum.size + 4

        replaceBe(preSum, 2, programTableOffset, 4)
        replaceBe(preSum, 11, jsonEnd, 4)
        replaceBe(preSum, 15, totalPlus1, 4)
        replaceBe(preSum, 23, scrWrite, 4)
        replaceBe(preSum, 31, bpEnd, 4)
        replaceBe(preSum, progPosSlot, prog0Offset, 4)
        replaceBe(preSum, rectPosSlot, rect0Offset, 4)
        replaceBe(preSum, infoPosSlot, info0Offset, 4)

        val fileSum = sumUnsigned(preSum, from = 1, to = preSum.size)
        return ByteArrayOutputStream(totalPlus1).apply {
            write(preSum)
            writeBe(fileSum, 4)
        }.toByteArray()
    }

    private fun decodeBase64(s: String): ByteArray {
        val tbl = IntArray(128) { -1 }
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        for (i in chars.indices) tbl[chars[i].code] = i
        val out = ByteArrayOutputStream(s.length * 3 / 4)
        var acc = 0
        var bits = 0
        for (ch in s) {
            val c = ch.code
            if (c >= 128) continue
            val v = tbl[c]
            if (v < 0) continue
            acc = (acc shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((acc ushr bits) and 0xFF)
            }
        }
        return out.toByteArray()
    }

    /** Atlas de dígitos 11×23 `Helvetica 19` (sin punto final, 1,812 B) para `rectType = 5`. */
    private val NATIVE_TIMER_GLYPHS: ByteArray by lazy {
        decodeBase64(
            "AAcABwAAABQACwAXAAABVQALABQABQAXAAAHOwAQABQACwAXAAAHlgAbABQACwAXAAAHngAmABQABQAXAAAHpgArABQACwAXAAAI" +
            "AQA2ABQACwAXAAAICQAAAB4AAAFdAAoAAAGHAAACGQAAAqsAAAM9AAADzwAABGEAAATzAAAFhQAABhcAAAapAAsAFwAAAAAAAAAA" +
            "AAAAAA4APwAxgGCAYMBgwGDAYMBgwGDAYIAhgDGAHwAAAAAAAAAAAAAAAAAAAAAAAAAOAD8AMYBggGDAYMBgwGDAYMBgwGCAIYAx" +
            "gB8AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAACwAXAAAAAAAAAAAAAAAA" +
            "AgAOAD4ABgAGAAYABgAGAAYABgAGAAYABgAGAAAAAAAAAAAAAAAAAAAAAAAAAAIADgA+AAYABgAGAAYABgAGAAYABgAGAAYABgAA" +
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAALABcAAAAAAAAAAAAAAAAOAD8A" +
            "YYBggACAAYABAAMABgAMABgAMABgAH/AAAAAAAAAAAAAAAAAAAAAAAAADgA/AGGAYIAAgAGAAQADAAYADAAYADAAYAB/wAAAAAAA" +
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAsAFwAAAAAAAAAAAAAAAA4APwBhgGGA" +
            "AYABgA8ADwABgACAYIBhgHGAHwAAAAAAAAAAAAAAAAAAAAAAAAAOAD8AYYBhgAGAAYAPAA8AAYAAgGCAYYBxgB8AAAAAAAAAAAAA" +
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAACwAXAAAAAAAAAAAAAAAAAQADAAcABQANABkA" +
            "EQAxAGEAf8D/wAEAAQABAAAAAAAAAAAAAAAAAAAAAAAAAAEAAwAHAAUADQAZABEAMQBhAH/A/8ABAAEAAQAAAAAAAAAAAAAAAAAA" +
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAALABcAAAAAAAAAAAAAAAAfwD/AMAAwADAAPwA/gAHA" +
            "AMAAwGDAIMAxgB8AAAAAAAAAAAAAAAAAAAAAAAAAH8A/wDAAMAAwAD8AP4ABwADAAMBgwCDAMYAfAAAAAAAAAAAAAAAAAAAAAAAA" +
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAsAFwAAAAAAAAAAAAAAAAEADwAYADAAIAAvAH+AcYBgwGDA" +
            "YMAwgDmAHwAAAAAAAAAAAAAAAAAAAAAAAAABAA8AGAAwACAALwB/gHGAYMBgwGDAMIA5gB8AAAAAAAAAAAAAAAAAAAAAAAAAAAAA" +
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAACwAXAAAAAAAAAAAAAAAAf8B/wACAAYABgAMAAwAGAAYABAAMAAgA" +
            "GAAQAAAAAAAAAAAAAAAAAAAAAAAAAH/Af8AAgAGAAYADAAMABgAGAAQADAAIABgAEAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA" +
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAALABcAAAAAAAAAAAAAAAAOAD8AMYBggGCAMYA/AD8AIYBgwGDAYIAxgB8A" +
            "AAAAAAAAAAAAAAAAAAAAAAAADgA/ADGAYIBggDGAPwA/ACGAYMBgwGCAMYAfAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA" +
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAsAFwAAAAAAAAAAAAAAAAwAPwBhgGGAYIBggGCAMYA+gACAAYADAA8AHAAAAAAA" +
            "AAAAAAAAAAAAAAAAAAAMAD8AYYBhgGCAYIBggDGAPoAAgAGAAwAPABwAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA" +
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAHQwABAAAHSQAFABcAAAAAAAAAAAAAAABgYAAAAAAAAGBgAAAAAAAAAAAAAAAA" +
            "AGBgAAAAAAAAYGAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAHQAAAV0AAAAcAAABXQAAAAAAAAeuAAEAAAe0AAUAFwAA" +
            "AAAAAAAAAAAAAGBgAAAAAAAAYGAAAAAAAAAAAAAAAAAAYGAAAAAAAABgYAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAb" +
            "AAABXQAAABoAAAFd"
        )
    }

    /**
     * Construye un programa nativo `rectType = 5` (Sequential = cronómetro / Countdown = cuenta atrás)
     * que corre de forma autónoma dentro del chip de la mochila RHX8-Q1C con cero parpadeo BLE.
     */
    fun buildNativeTimerPayload(
        target: Calendar,
        isCountdown: Boolean,
        width: Int = 64,
        height: Int = 64,
        screenSetting: ByteArray = DEFAULT_SCREEN_SETTING_321,
        colorRgb: Int = 0xFFFF00,
        bgFrame: IntArray? = null,
        labelOnTop: Boolean = true,
        labelHeight: Int = 30
    ): ByteArray {
        val safeW = width.coerceAtLeast(1)
        val safeH = height.coerceAtLeast(1)
        val safeLabelH = labelHeight.coerceIn(12, safeH / 2)
        val hasLabel = bgFrame != null && bgFrame.size >= safeW * safeLabelH
        val out = ByteArrayOutputStream()

        out.write(0x00)
        out.write(0xFF)
        out.writeBe(0, 4)
        out.writeBe(safeW, 2)
        out.writeBe(safeH, 2)
        out.write(0x00)
        out.writeBe(0, 4)
        out.writeBe(0, 4)
        out.write(0x03); out.write(0x03)
        out.write(0xFC); out.write(0xFC)
        out.writeBe(0, 4)
        out.writeBe(0x0C, 4)
        out.writeBe(0, 4)
        repeat(8) { out.write(0x00) }

        val scrWrite = out.size() + 2
        out.write(screenSetting)

        val programTableOffset = out.size() + 2
        out.write(0x01)
        val progPosSlot = out.size()
        out.writeBe(0, 4)

        val prog0Offset = out.size() + 2
        out.write(if (hasLabel) 0x02 else 0x01) // rectCount = 2 when optional label is present
        out.write(0x00)
        val rectPosSlot = out.size()
        out.writeBe(0, 4)
        val rect1PosSlot = if (hasLabel) {
            val s = out.size()
            out.writeBe(0, 4)
            s
        } else {
            -1
        }
        repeat(if (hasLabel) 4 else 8) { out.write(0x00) }
        out.write(0x0A)
        repeat(10) { out.write(0x00) }

        // Rect 0 (rectType = 5) con 0x20 bytes reservados para mantener offsets exactos de glifos
        val timerRectH = if (hasLabel) 31 else safeH
        val timerYTop = if (hasLabel && labelOnTop) 33 else 0
        val timerRectW = if (hasLabel) 63 else safeW
        val rect0Offset = out.size() + 2
        out.write(0x05)
        out.write(0x00); out.write(timerRectW and 0xFF)
        out.write(0x00); out.write(timerRectH and 0xFF)
        out.write(0x00); out.write(safeW and 0xFF)
        out.write(0x00); out.write(timerYTop and 0xFF)
        out.write(0x01); out.write(0x00); out.write(0x00); out.write(0x05)
        val infoPosSlot = out.size()
        out.writeBe(0, 4)
        repeat(13 + 0x20) { out.write(0x00) }

        // Info 0 (0xE3..0xF0) + timestamp (0xF1..0xFA) + tabla grande recolorable BRG (0xFB..)
        val info0Offset = out.size() + 2
        out.write(0x00)
        out.write(0x01)
        out.writeBe(0, 4)
        out.write(0x3F); out.write(0x00)
        out.write(0x17); out.write(0x00)
        out.write(0x00); out.write(0x00)
        out.write(0x00); out.write(0xF3)
        val dow = when (target.get(Calendar.DAY_OF_WEEK)) {
            Calendar.SUNDAY -> 0
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            else -> 6
        }
        out.write(0x00)
        out.write(0x0A)
        out.write(0x01)
        out.write(target.get(Calendar.SECOND) and 0xFF)
        out.write(target.get(Calendar.MINUTE) and 0xFF)
        out.write(target.get(Calendar.HOUR_OF_DAY) and 0xFF)
        out.write(target.get(Calendar.DAY_OF_MONTH) and 0xFF)
        out.write((target.get(Calendar.MONTH) + 1) and 0xFF)
        out.write(dow and 0xFF)
        out.write((target.get(Calendar.YEAR) % 100) and 0xFF)

        val glyphs = NATIVE_TIMER_GLYPHS.copyOf()
        glyphs[0] = if (isCountdown) 0x01 else 0x00
        if (hasLabel) {
            // Center all 7 glyphs (H, :, M1, M2, :, S1, S2) vertically inside the 31px half-screen rect
            val innerY = ((timerRectH - 23) / 2).coerceAtLeast(0)
            for (k in 0..6) {
                glyphs[6 + k * 12] = 0
                glyphs[7 + k * 12] = innerY.toByte()
            }
        }
        val useR = ((colorRgb ushr 16) and 0xFF) >= 0x40
        val useG = ((colorRgb ushr 8) and 0xFF) >= 0x40
        val useB = (colorRgb and 0xFF) >= 0x40
        val planeSize = 46
        for (k in 0 until 10) {
            val base = (0x187 - 0xFD) + k * 0x92 + 4
            if (base + planeSize * 3 <= glyphs.size) {
                for (i in 0 until planeSize) {
                    val m = (glyphs[base + i].toInt() or glyphs[base + planeSize + i].toInt() or glyphs[base + planeSize * 2 + i].toInt()) and 0xFF
                    glyphs[base + i] = if (useB) m.toByte() else 0
                    glyphs[base + planeSize + i] = if (useR) m.toByte() else 0
                    glyphs[base + planeSize * 2 + i] = if (useG) m.toByte() else 0
                }
            }
        }
        out.write(glyphs)
        var rect1Offset = 0
        if (hasLabel && bgFrame != null) {
            // Rect 1: independent static text bitmap (rectType = 1, showStyle = 0x01)
            rect1Offset = out.size() + 2
            val labelYTop = if (labelOnTop) 0 else (safeH - safeLabelH)
            out.write(0x01)
            out.write(0x00); out.write(safeW and 0xFF)
            out.write(0x00); out.write(safeLabelH and 0xFF)
            out.write(0x00); out.write(safeW and 0xFF)
            out.write(0x00); out.write(labelYTop and 0xFF)
            out.write(0x01); out.write(0x00); out.write(0x00); out.write(0x05)
            val labelInfoOff = out.size() + 2 + 4 + 13
            out.writeBe(labelInfoOff, 4)
            repeat(13) { out.write(0x00) }
            out.write(0x01) // showStyle = Static (no scroll!)
            out.write(0x02) // speed
            out.write(0x01) // stop
            out.writeBe(1, 2)
            out.writeBe(safeW, 2)
            out.writeBe(safeLabelH, 2)
            out.write(0x00)
            out.writeBe(out.size() + 6, 4)
            out.write(encodeBitplanes(bgFrame, safeW, safeLabelH, colorCount = 2, grey = 0))
        }
        val bpEnd = out.size() + 2

        out.write(0x00)
        val json = """{"Name":"Orfanik","Timer":true,"Countdown":$isCountdown}""".toByteArray(Charsets.UTF_8)
        val magicBytes = PROJECT_MAGIC.toByteArray(Charsets.US_ASCII)
        out.write(0x01)
        out.writeBe(magicBytes.size + json.size, 4)
        out.write(magicBytes)
        out.write(json)
        out.writeBe(sumUnsigned(json), 4)
        val jsonEnd = out.size() + 2

        out.write(TRAILER_PREFIX)
        val preSum = out.toByteArray()
        val totalPlus1 = preSum.size + 4

        replaceBe(preSum, 2, programTableOffset, 4)
        replaceBe(preSum, 11, jsonEnd, 4)
        replaceBe(preSum, 15, totalPlus1, 4)
        replaceBe(preSum, 23, scrWrite, 4)
        replaceBe(preSum, 31, bpEnd, 4)
        replaceBe(preSum, progPosSlot, prog0Offset, 4)
        replaceBe(preSum, rectPosSlot, rect0Offset, 4)
        if (rect1PosSlot >= 0) {
            replaceBe(preSum, rect1PosSlot, rect1Offset, 4)
        }
        replaceBe(preSum, infoPosSlot, info0Offset, 4)

        val fileSum = sumUnsigned(preSum, from = 1, to = preSum.size)
        return ByteArrayOutputStream(totalPlus1).apply {
            write(preSum)
            writeBe(fileSum, 4)
        }.toByteArray()
    }

    /**
     * Renderiza el estado pausado usando los mismos glifos 11×23 `Helvetica 19`
     * de `NATIVE_TIMER_GLYPHS` para que coincidan en tamaño, forma y color.
     */
    fun renderNativeTimerStaticFrame(
        sec: Long,
        colorRgb: Int,
        width: Int = 64,
        height: Int = 64,
        hasLabel: Boolean = false,
        labelOnTop: Boolean = true
    ): IntArray {
        val pixels = IntArray(width * height)
        val h1 = ((sec / 3600L) % 10L).toInt()
        val mm = ((sec / 60L) % 60L).toInt()
        val ss = (sec % 60L).toInt()
        val chars = "$h1:%02d:%02d".format(mm, ss)
        val glyphs = NATIVE_TIMER_GLYPHS
        // Exact X positions matching the 7-entry table inside NATIVE_TIMER_GLYPHS:
        // H=0 (w=11), :=11 (w=5), M1=16 (w=11), M2=27 (w=11), :=38 (w=5), S1=43 (w=11), S2=54 (w=11)
        val xs = intArrayOf(0, 11, 16, 27, 38, 43, 54)
        val yStart = if (hasLabel) {
            if (labelOnTop) 33 + 4 else 4
        } else {
            20
        }
        val planeSize = 46
        val color = colorRgb and 0xFFFFFF

        for (ci in chars.indices) {
            val ch = chars[ci]
            val x0 = xs[ci]
            if (ch == ':') {
                val cx = x0 + 2
                if (cx in 0 until width) {
                    for (dy in listOf(6, 7, 15, 16)) {
                        val y = yStart + dy
                        if (y in 0 until height) {
                            pixels[y * width + cx] = color
                            if (cx + 1 < width) pixels[y * width + cx + 1] = color
                        }
                    }
                }
                continue
            }
            val digit = (ch - '0').coerceIn(0, 9)
            val base = (0x187 - 0xFD) + digit * 0x92 + 4
            if (base + planeSize * 3 <= glyphs.size) {
                for (row in 0 until 23) {
                    val y = yStart + row
                    if (y !in 0 until height) continue
                    val b0 = (glyphs[base + row * 2].toInt() or glyphs[base + planeSize + row * 2].toInt() or glyphs[base + planeSize * 2 + row * 2].toInt()) and 0xFF
                    val b1 = (glyphs[base + row * 2 + 1].toInt() or glyphs[base + planeSize + row * 2 + 1].toInt() or glyphs[base + planeSize * 2 + row * 2 + 1].toInt()) and 0xFF
                    val bits = (b0 shl 8) or b1
                    for (col in 0 until 11) {
                        val x = x0 + col
                        if (x in 0 until width && (bits and (0x8000 ushr col)) != 0) {
                            pixels[y * width + x] = color
                        }
                    }
                }
            }
        }
        return pixels
    }
}
