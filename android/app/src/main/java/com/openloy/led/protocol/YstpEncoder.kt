package com.openloy.led.protocol

import kotlin.math.ceil
import kotlin.math.pow

/**
 * Pure-Kotlin encoder for the proprietary LOY YSTP01 image container
 * and GIF pass-through detection.
 *
 * Layout:
 * [0..5]   "YSTP01"
 * [6..7]   width (u16 LE)
 * [8..9]   height (u16 LE)
 * [10..11] frames (u16 LE)
 * [12..13] len_valid (u16 LE)
 * [14]     bpp (1, 2, 4, 8, or 24)
 * [15..]   palette: 3 * (1 << bpp) bytes if bpp <= 8 (R, G, B order)
 * [...]    pixels bottom-to-top:
 *          - bpp <= 8: packed palette indices (LSB-first per byte)
 *          - bpp == 24: R, G, B bytes
 */
object YstpEncoder {

    fun isGif(data: ByteArray): Boolean =
        data.size >= 3 &&
            data[0] == 'G'.code.toByte() &&
            data[1] == 'I'.code.toByte() &&
            data[2] == 'F'.code.toByte()

    fun buildGammaLut(gamma: Float): IntArray {
        val lut = IntArray(256)
        for (i in 0 until 256) {
            val normalized = (i + 0.5) / 256.0
            val corrected = (256.0 * normalized.pow(gamma.toDouble()) - 0.5).toInt()
            lut[i] = corrected.coerceIn(0, 255)
        }
        return lut
    }

    /**
     * Encode a single RGB frame (row-major top-to-bottom, packed 0xRRGGBB ints).
     */
    fun encodeRgbFrame(
        width: Int,
        height: Int,
        rgbPixels: IntArray,
        gamma: Float = 1.0f,
        lenValid: Int = width,
        flipY: Boolean = false
    ): ByteArray {
        require(width > 0 && height > 0) { "Invalid dimensions ${width}x$height" }
        require(rgbPixels.size == width * height) { "Expected ${width * height} pixels" }

        val lut = if (gamma != 1.0f) buildGammaLut(gamma) else null
        val corrected = IntArray(rgbPixels.size)
        val palette = linkedMapOf<Int, Int>()
        var overflow = false

        for (i in rgbPixels.indices) {
            val c = rgbPixels[i]
            var r = (c shr 16) and 0xFF
            var g = (c shr 8) and 0xFF
            var b = c and 0xFF
            if (lut != null) {
                r = lut[r]
                g = lut[g]
                b = lut[b]
            }
            val packed = (r shl 16) or (g shl 8) or b
            corrected[i] = packed
            if (!overflow && !palette.containsKey(packed)) {
                if (palette.size >= 256) {
                    overflow = true
                } else {
                    palette[packed] = palette.size
                }
            }
        }

        val bpp = when {
            overflow -> 24
            palette.size <= 2 -> 1
            palette.size <= 4 -> 2
            palette.size <= 16 -> 4
            else -> 8
        }

        val rowBytes = ceil(width * bpp / 8.0).toInt()
        val paletteBytes = if (bpp <= 8) 3 * (1 shl bpp) else 0
        val out = ByteArray(15 + paletteBytes + rowBytes * height)

        // Header
        out[0] = 'Y'.code.toByte()
        out[1] = 'S'.code.toByte()
        out[2] = 'T'.code.toByte()
        out[3] = 'P'.code.toByte()
        out[4] = '0'.code.toByte()
        out[5] = '1'.code.toByte()
        LoyProtocol.writeU16LE(out, 6, width)
        LoyProtocol.writeU16LE(out, 8, height)
        LoyProtocol.writeU16LE(out, 10, 1) // single frame
        LoyProtocol.writeU16LE(out, 12, lenValid)
        out[14] = bpp.toByte()

        // Palette
        if (bpp <= 8) {
            for ((rgb, idx) in palette) {
                val base = 15 + idx * 3
                out[base] = ((rgb shr 16) and 0xFF).toByte()
                out[base + 1] = ((rgb shr 8) and 0xFF).toByte()
                out[base + 2] = (rgb and 0xFF).toByte()
            }
        }

        // Pixels (bottom-to-top by default; top-to-bottom when flipY = true)
        var pos = 15 + paletteBytes
        val rowIndices = if (flipY) (0 until height) else (height - 1 downTo 0)
        for (y in rowIndices) {
            val rowStart = y * width
            if (bpp == 24) {
                for (x in 0 until width) {
                    val rgb = corrected[rowStart + x]
                    out[pos++] = ((rgb shr 16) and 0xFF).toByte()
                    out[pos++] = ((rgb shr 8) and 0xFF).toByte()
                    out[pos++] = (rgb and 0xFF).toByte()
                }
            } else {
                var acc = 0
                var bitPos = 0
                for (x in 0 until width) {
                    val idx = palette[corrected[rowStart + x]] ?: 0
                    acc = acc or (idx shl bitPos)
                    bitPos += bpp
                    if (bitPos == 8) {
                        out[pos++] = acc.toByte()
                        acc = 0
                        bitPos = 0
                    }
                }
                if (bitPos > 0) {
                    out[pos++] = acc.toByte()
                }
            }
        }

        return out
    }
}
