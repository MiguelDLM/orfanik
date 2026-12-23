package com.openloy.led.protocol

import java.io.ByteArrayOutputStream

/**
 * Pure-Kotlin GIF89a encoder optimized for small LED matrix frames (e.g. 32×16, 32×32, 64×64).
 *
 * Encodes multi-frame RGB pixel arrays into a standard looping GIF89a stream so the LED
 * device's MCU can play animations natively at hardware FPS without continuous BLE streaming.
 */
object Gif89Encoder {

    data class Frame(
        val pixels: IntArray,
        val delayMs: Int = 100
    )

    /**
     * Encode [frames] of size [width]×[height] into a looping GIF89a byte array.
     * Uses a shared global color table (up to 256 colors; quantizes to 3-3-2 RGB if > 256 distinct colors).
     */
    fun encode(
        width: Int,
        height: Int,
        frames: List<Frame>,
        loopForever: Boolean = true
    ): ByteArray {
        require(width in 1..65535 && height in 1..65535) { "Invalid dimensions: ${width}x${height}" }
        require(frames.isNotEmpty()) { "At least one frame is required" }

        val (palette, colorBits, indexedFrames) = buildGlobalPalette(frames, width * height)
        val tableSizeCode = colorBits - 1 // 2^(code+1) entries

        val out = ByteArrayOutputStream(1024)

        // Header
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))

        // Logical Screen Descriptor
        writeLe16(out, width)
        writeLe16(out, height)
        // packed: global color table flag (1) | color res (colorBits-1 << 4) | sort (0) | size (tableSizeCode)
        val packedLsd = 0x80 or ((tableSizeCode and 0x07) shl 4) or (tableSizeCode and 0x07)
        out.write(packedLsd)
        out.write(0) // background color index
        out.write(0) // pixel aspect ratio

        // Global Color Table
        val tableEntries = 1 shl colorBits
        for (i in 0 until tableEntries) {
            val rgb = if (i < palette.size) palette[i] else 0
            out.write((rgb shr 16) and 0xFF)
            out.write((rgb shr 8) and 0xFF)
            out.write(rgb and 0xFF)
        }

        // Netscape 2.0 Application Extension for infinite looping
        if (loopForever && frames.size > 1) {
            out.write(0x21) // Extension Introducer
            out.write(0xFF) // Application Extension Label
            out.write(11)   // Block Size
            out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
            out.write(3)    // Sub-block size
            out.write(1)    // Loop sub-block ID
            writeLe16(out, 0) // 0 = loop forever
            out.write(0)    // Block terminator
        }

        for (i in frames.indices) {
            val delayCs = (frames[i].delayMs / 10).coerceIn(2, 65535)
            // Graphic Control Extension
            out.write(0x21)
            out.write(0xF9)
            out.write(4)    // Block size
            out.write(0x04) // Disposal method 1 (do not dispose / overwrite), no transparency
            writeLe16(out, delayCs)
            out.write(0)    // Transparent color index
            out.write(0)    // Block terminator

            // Image Descriptor
            out.write(0x2C)
            writeLe16(out, 0) // left
            writeLe16(out, 0) // top
            writeLe16(out, width)
            writeLe16(out, height)
            out.write(0) // no local color table

            // LZW Image Data
            val minCodeSize = colorBits.coerceAtLeast(2)
            out.write(minCodeSize)
            writeLzwSubBlocks(out, indexedFrames[i], minCodeSize)
            out.write(0) // Block terminator
        }

        // GIF Trailer
        out.write(0x3B)
        return out.toByteArray()
    }

    private data class PaletteResult(
        val palette: IntArray,
        val colorBits: Int,
        val indexedFrames: List<ByteArray>
    )

    private fun buildGlobalPalette(frames: List<Frame>, pixelCount: Int): PaletteResult {
        val colorMap = LinkedHashMap<Int, Int>(64)
        colorMap[0] = 0 // Keep black at index 0

        for (f in frames) {
            for (p in f.pixels) {
                val rgb = p and 0x00FFFFFF
                if (!colorMap.containsKey(rgb)) {
                    colorMap[rgb] = colorMap.size
                    if (colorMap.size > 256) break
                }
            }
            if (colorMap.size > 256) break
        }

        if (colorMap.size <= 256) {
            val palette = colorMap.keys.toIntArray()
            val bits = bitsForCount(palette.size)
            val indexed = frames.map { f ->
                ByteArray(pixelCount) { idx ->
                    val rgb = if (idx < f.pixels.size) (f.pixels[idx] and 0x00FFFFFF) else 0
                    (colorMap[rgb] ?: 0).toByte()
                }
            }
            return PaletteResult(palette, bits, indexed)
        }

        // Fallback: uniform 3-3-2 RGB256 palette
        val palette = IntArray(256) { idx ->
            val r3 = (idx shr 5) and 0x07
            val g3 = (idx shr 2) and 0x07
            val b2 = idx and 0x03
            val r = (r3 * 255) / 7
            val g = (g3 * 255) / 7
            val b = (b2 * 255) / 3
            (r shl 16) or (g shl 8) or b
        }
        val indexed = frames.map { f ->
            ByteArray(pixelCount) { idx ->
                val rgb = if (idx < f.pixels.size) (f.pixels[idx] and 0x00FFFFFF) else 0
                val r3 = ((rgb shr 16) and 0xFF) shr 5
                val g3 = ((rgb shr 8) and 0xFF) shr 5
                val b2 = (rgb and 0xFF) shr 6
                ((r3 shl 5) or (g3 shl 2) or b2).toByte()
            }
        }
        return PaletteResult(palette, 8, indexed)
    }

    private fun bitsForCount(count: Int): Int {
        var bits = 2
        while ((1 shl bits) < count && bits < 8) bits++
        return bits
    }

    private fun writeLe16(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value shr 8) and 0xFF)
    }

    /**
     * Standard GIF LZW encoder with variable-width codes (up to 12 bits) and sub-block chunking.
     */
    private fun writeLzwSubBlocks(out: ByteArrayOutputStream, indices: ByteArray, minCodeSize: Int) {
        val clearCode = 1 shl minCodeSize
        val eofCode = clearCode + 1
        var codeSize = minCodeSize + 1
        var nextCode = eofCode + 1
        var maxCodeForSize = (1 shl codeSize) - 1

        val dict = HashMap<Long, Int>(4096)
        val subBlock = ByteArray(255)
        var subLen = 0
        var bitBuf = 0
        var bitCount = 0

        fun flushSubBlock() {
            if (subLen > 0) {
                out.write(subLen)
                out.write(subBlock, 0, subLen)
                subLen = 0
            }
        }

        fun writeCode(code: Int) {
            bitBuf = bitBuf or (code shl bitCount)
            bitCount += codeSize
            while (bitCount >= 8) {
                subBlock[subLen++] = (bitBuf and 0xFF).toByte()
                if (subLen == 255) flushSubBlock()
                bitBuf = bitBuf ushr 8
                bitCount -= 8
            }
        }

        fun resetTable() {
            dict.clear()
            codeSize = minCodeSize + 1
            nextCode = eofCode + 1
            maxCodeForSize = (1 shl codeSize) - 1
        }

        writeCode(clearCode)
        var prefix = indices[0].toInt() and 0xFF

        for (i in 1 until indices.size) {
            val k = indices[i].toInt() and 0xFF
            val key = (prefix.toLong() shl 12) or k.toLong()
            val existing = dict[key]
            if (existing != null) {
                prefix = existing
            } else {
                writeCode(prefix)
                if (nextCode < 4096) {
                    dict[key] = nextCode++
                    if (nextCode > maxCodeForSize + 1 && codeSize < 12) {
                        codeSize++
                        maxCodeForSize = (1 shl codeSize) - 1
                    }
                } else {
                    writeCode(clearCode)
                    resetTable()
                }
                prefix = k
            }
        }

        writeCode(prefix)
        writeCode(eofCode)

        if (bitCount > 0) {
            subBlock[subLen++] = (bitBuf and 0xFF).toByte()
        }
        flushSubBlock()
    }
}
