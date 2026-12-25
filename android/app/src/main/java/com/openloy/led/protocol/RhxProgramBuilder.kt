package com.openloy.led.protocol

import java.io.ByteArrayOutputStream
import java.util.Calendar

/**
 * Serializador exacto de programas RHXPlus (`GenerateData::generate` + `GenerateData::getBmpData`)
 * para controladores `cardF` a todo color (`RHX8-Q1C`, 64×64, `colorCount = 2`, `grey = 5`).
 */
object RhxProgramBuilder {

    /** Firma del bloque de proyecto `cardF` antes del JSON (`0x43ebbc0..0x43ebbe8`). */
    private const val PROJECT_MAGIC = "P-R)HPHMSG(X-"

    /** Separador de 11 bytes tras `screenHdr` (`0x43ebd1c..0x43ebd98`). */
    private val BITPLANE_SEPARATOR = byteArrayOf(
        0x00,
        0xA5.toByte(), 0xFF.toByte(),
        0xA5.toByte(), 0xFF.toByte(),
        0xA5.toByte(), 0xFF.toByte(),
        0xA5.toByte(), 0xFF.toByte(),
        0xA5.toByte(), 0xFF.toByte()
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
     * Empaquetado exacto de `GenerateData::getBmpData` (`0x43d260c`) para `cardF` (`RHX8-Q1C`):
     *   `for chan in [R, G, B]` → `for bit in 7 downTo (7 - grey)` → `y` → `x` (8 px/byte MSB-first).
     *
     * Para 64×64 con `grey = 5` (6 planos/canal): 3 × 6 × 512 = 9,216 bytes por frame.
     */
    fun encodeBitplanes(
        pixels: IntArray,
        width: Int,
        height: Int,
        colorCount: Int = 2,
        grey: Int = 5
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
            val shift = when (chan) {
                0 -> 16 // R
                1 -> 8  // G
                else -> 0 // B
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
     * Construye un programa RHXPlus exacto (`GenerateData::generate`, `0x43e48b8..0x43ed530`):
     *   Cabecera (`0..29`) → Tabla de secciones (`0x0C`, sin sobreescribir scan) → `RHXScreen::write` (7B)
     *   → Tabla de programas (`out[5..8]`) → Programa 0 → Rect 0 (`0,0,w,h`) → Info 0 (bitplanes inline `0x00`)
     *   → Bloque JSON (`out[14..17]`) → `screenHdr` + separador → `0x04` → Tráiler checksum + fecha/hora.
     */
    fun buildProgramPayload(
        frames: List<IntArray>,
        width: Int,
        height: Int,
        delayMs: Int = 100,
        grey: Int = 5,
        colorCount: Int = 2,
        now: Calendar = Calendar.getInstance()
    ): ByteArray {
        val safeW = width.coerceAtLeast(1)
        val safeH = height.coerceAtLeast(1)
        val safeDelay = delayMs.coerceIn(20, 5000)
        val safeFrames = if (frames.isEmpty()) listOf(IntArray(safeW * safeH)) else frames
        val isAnim = safeFrames.size > 1

        val out = ByteArrayOutputStream()

        // 1. Cabecera inicial (`0x43e48b8..0x43e4a34`, bytes 0..29)
        out.write(0x00); out.write(0x00); out.write(0x00) // [0..2] parcheado al final: totalPlus1 (3B BE)
        out.write(0x00)                                    // [3]
        out.write(0xFF)                                    // [4]
        out.writeBe(0, 4)                                  // [5..8] parcheado con programTableOffset (0x43e4d3c)
        out.writeBe(safeW, 2)                              // [9..10]
        out.writeBe(safeH, 2)                              // [11..12]
        out.write(0x00)                                    // [13]
        out.writeBe(0, 4)                                  // [14..17] parcheado con jsonEnd (0x43ebce4)
        out.writeBe(0, 4)                                  // [18..21] parcheado con totalPlus1 (0x43ed2f4)
        out.write(0x03); out.write(0x03)                   // [22..23]
        out.write(0xFC); out.write(0xFC)                   // [24..25]
        out.writeBe(0, 4)                                  // [26..29] parcheado con screenWriteOffset (0x43e4b08)

        // 2. Tabla de secciones (`0x43e4a68..0x43e4b08`): `isSpecial = 0` → tamaño 0x0C (sin alterar scan de fábrica)
        out.writeBe(0x0C, 4) // [30..33]
        out.writeBe(0, 4)    // [34..37]
        out.writeBe(0, 4)    // [38..41]
        out.writeBe(0, 4)    // [42..45]
        val screenWriteOffset = out.size() - 1

        // 3. `RHXScreen::write` (`0x4525f70`, 7 bytes para `RHX8-Q1C` sin `rebuildType`)
        val screenHdr = ByteArrayOutputStream().apply {
            writeBe(safeW, 2)
            writeBe(safeH, 2)
            write(0x03)
            write(colorCount and 0xFF)
            write(0x00)
        }.toByteArray()
        out.write(screenHdr)

        // 4. Tabla de programas (`0x43e4d24..0x43e4df0`)
        val programTableOffset = out.size() - 1
        out.write(0x01) // programCount = 1
        val progPosSlot = out.size()
        out.writeBe(0, 4) // offset de Programa 0

        // 5. Programa 0 (`0x43e501c..0x43e5630`)
        val prog0Offset = out.size() - 1
        out.write(0x01) // rectCount = 1
        out.write(0x00) // bgFlag = 0 (sin fondo)
        val rectPosSlot = out.size()
        out.writeBe(0, 4) // offset de Rect 0
        out.writeBe(0, 4) // borderOffset = 0
        out.writeBe(0, 4) // bgOffset = 0
        out.write(0x0A)   // constante 10 (0x43e5384)
        out.write(0x00)   // playType = 0
        out.writeBe(0, 4)
        out.write(0x00)
        out.writeBe(0, 4)

        // 6. Rect 0 (`0x43e7080..0x43e7e14`): región a pantalla completa `(0, 0, w, h)`
        val rect0Offset = out.size() - 1
        out.write(0x01)        // rectTypeByte = 1 (imagen/texto/animación)
        out.writeBe(0, 2)      // x = 0
        out.writeBe(0, 2)      // y = 0
        out.writeBe(safeW, 2)  // w = 64
        out.writeBe(safeH, 2)  // h = 64
        out.write(0x01)        // infoCount = 1
        out.write(0x00)        // rectBgFlag = 0
        out.write(0x00)        // rectBorderFlag = 0 (0x43e7c0c)
        out.write(0x05)        // constante 5 (0x43e7c1c)
        val infoPosSlot = out.size()
        out.writeBe(0, 4)      // offset de Info 0
        out.writeBe(0, 4)      // rectBorderOffset = 0
        out.writeBe(0, 4)      // rectBgOffset = 0
        out.write(0x00)        // 0x43e7dfc
        out.writeBe(0, 4)      // 0x43e7e14

        // 7. Info 0 (`0x43e9508..0x43e9c98`): bitplanes inline sin compresión (`compressedFlag = 0x00`)
        val info0Offset = out.size() - 1
        out.write(if (isAnim) 0x19 else 0x02) // showStyle: 25=GIF/anim, 2=mostrar inmediato
        out.write((safeDelay / 20).coerceIn(1, 25)) // speed
        out.write(if (isAnim) 0x00 else 0x03) // stop (seg)
        out.writeBe(safeFrames.size, 2)       // frameCount (0x43e99b8)
        out.writeBe(safeW, 2)                 // unitWidth (0x43e9aec)
        out.writeBe(safeH, 2)                 // unitHeight (0x43e9b2c)
        out.write(0x00)                       // compressedFlag = 0 (inline, 0x43e9b98)
        out.writeBe(out.size() + 3, 4)        // dataOffset = out.size + 3 (0x43e9bb0)
        for (frame in safeFrames) {
            out.write(encodeBitplanes(frame, safeW, safeH, colorCount, grey))
        }

        // 8. Bloque JSON de proyecto (`0x43ebba8..0x43ebce4`)
        val json = """{"Name":"Orfanik","Width":$safeW,"Height":$safeH,"Frames":${safeFrames.size},"Delay":$safeDelay}"""
            .toByteArray(Charsets.UTF_8)
        out.writeBe(json.size + PROJECT_MAGIC.length, 4)
        out.write(PROJECT_MAGIC.toByteArray(Charsets.US_ASCII))
        out.write(json)
        out.writeBe(sumUnsigned(json), 4)
        val jsonEnd = out.size() - 1

        // 9. Bloque `screenHdr` + separador de 11 bytes + pies vacíos de zip (`0x43ebd00..0x43ec3fc`)
        out.writeBe(screenHdr.size + 4, 4)
        out.write(screenHdr)
        out.write(BITPLANE_SEPARATOR)
        out.writeBe(0, 4) // rawSum (sin planos comprimidos aparte)
        out.writeBe(0, 4) // zippedSize

        // 10. Terminador `0x04` y parches de offsets (`0x43ed2ac..0x43ed2f4`)
        out.write(0x04)
        val preTrailer = out.toByteArray()
        val totalPlus1 = preTrailer.size + 1

        replaceBe(preTrailer, 0, totalPlus1, 3)
        replaceBe(preTrailer, 5, programTableOffset, 4)
        replaceBe(preTrailer, 14, jsonEnd, 4)
        replaceBe(preTrailer, 18, totalPlus1, 4)
        replaceBe(preTrailer, 26, screenWriteOffset, 4)
        replaceBe(preTrailer, progPosSlot, prog0Offset, 4)
        replaceBe(preTrailer, rectPosSlot, rect0Offset, 4)
        replaceBe(preTrailer, infoPosSlot, info0Offset, 4)

        // 11. Tráiler exacto (`0x43ed2f8..0x43ed52c`): sum1 + fecha/hora + lowByte + (fullSum + lowByte)
        val finalOut = ByteArrayOutputStream(preTrailer.size + 16)
        finalOut.write(preTrailer)
        val sum1 = sumUnsigned(preTrailer, from = 3, to = preTrailer.size)
        finalOut.writeBe(sum1, 4)
        finalOut.write((now.get(Calendar.MONTH) + 1) and 0xFF)
        finalOut.write(now.get(Calendar.DAY_OF_MONTH) and 0xFF)
        finalOut.write(now.get(Calendar.HOUR_OF_DAY) and 0xFF)
        finalOut.write(now.get(Calendar.MINUTE) and 0xFF)
        finalOut.write(now.get(Calendar.SECOND) and 0xFF)
        finalOut.writeBe(now.get(Calendar.MILLISECOND) and 0xFFFF, 2)

        val beforeFinalSum = finalOut.toByteArray()
        val fullSum = sum1 + sumUnsigned(beforeFinalSum, from = preTrailer.size, to = beforeFinalSum.size)
        val lowByte = fullSum and 0xFF
        finalOut.write(lowByte)
        finalOut.writeBe(fullSum + lowByte, 4)

        return finalOut.toByteArray()
    }
}
