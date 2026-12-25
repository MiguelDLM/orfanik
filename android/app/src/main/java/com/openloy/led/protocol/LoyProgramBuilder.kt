package com.openloy.led.protocol

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import kotlin.math.ceil

enum class TextScrollMode(val typeAni: Int, val label: String, val subtitle: String) {
    STATIC(1, "Fijo", "Centrado estático en pantalla"),
    LEFT(0, "← Izquierda", "Desplazamiento clásico derecha a izquierda"),
    RIGHT(27, "→ Derecha", "Desplazamiento de izquierda a derecha"),
    TOP(4, "↑ Arriba", "Sube verticalmente de abajo hacia arriba"),
    DOWN(5, "↓ Abajo", "Baja verticalmente de arriba hacia abajo"),
    ZOOM_IN(1, "Zoom In", "Crece desde el centro (estilo presentación)"),
    ZOOM_OUT(1, "Zoom Out", "Encoge suavemente hacia el centro"),
    SPIN_3D(1, "Giro 3D", "Rotación en eje vertical tipo tarjeta"),
    CURTAIN(1, "Cortina", "Apertura horizontal desde el centro"),
    BOUNCE(1, "Rebote", "Cae desde arriba con efecto rebote"),
    TYPEWRITER(1, "Escritura", "Revelado progresivo de izquierda a derecha")
}

/**
 * Builds complete pkts_program BLE frames for images (YSTP01), GIFs (pass-through),
 * and animated GB2312 text, matching docs/encoding.md.
 */
class LoyProgramBuilder(
    private val protocol: LoyProtocol,
    private val chunkSize: Int = 960
) {
    private val maxSinglePkt = chunkSize + 37

    /** Tag 54: select / play program playlist. */
    fun setPgmPlay(model: Int = 0, index: Int = 0, idsPro: List<Int> = emptyList()): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(model and 0xFF)
        out.write(index and 0xFF)
        for (id in idsPro) {
            out.write(((id - 1).coerceAtLeast(0)) and 0xFF)
        }
        return protocol.buildFrame(protocol.encodeTlv(LoyTags.PGM_PLAY, out.toByteArray()), LoyOpcodes.SET)
    }

    /**
     * Build frames to display a YSTP01 image or raw GIF on the LED screen.
     */
    fun buildImageProgram(
        mediaBytes: ByteArray,
        width: Int,
        height: Int,
        idPro: Int = 1,
        saveToFlash: Boolean = true,
        typeAni: Int = 1,
        speed: Int = 10,
        timeStay: Int = 3,
        timeSync: Int = 3,
        showNow: Boolean = true,
        cover: Boolean = true
    ): List<ByteArray> {
        val proIdx = (idPro - 1).coerceAtLeast(0)
        val dataSave = if (saveToFlash) 1 else 0
        val blocks = mutableListOf<ByteArray>()

        // Program header (Tag 8/25, 9, 12, 28, 13, 29)
        blocks.add(buildProgramHeader(proIdx, width, height, dataSave, cover, timeSync))

        // Item header (Tag 9, 12, 13, 14, 20, 17 type=10)
        val itemHdr = ByteArrayOutputStream().apply {
            write(tlvU8(9, 1 - dataSave))
            write(tlvU8(12, proIdx))
            write(tlvU8(13, 0))
            write(tlvU8(14, 0))
            write(byteArrayOf(20, 3, typeAni.toByte(), (speed - 1).coerceIn(0, 255).toByte(), timeStay.toByte()))
            write(byteArrayOf(17, 4, 0, 1, 0, 10))
        }.toByteArray()
        blocks.add(itemHdr)

        // Chunked resource data (Tag 18 + Tag 19)
        blocks.addAll(buildResourceChunks(mediaBytes, proIdx, dataSave))

        if (showNow) {
            blocks.add(byteArrayOf(24, 6, 2, proIdx.toByte(), 0, 0, 1, 0))
        }

        return packBlocks(blocks)
    }

    /**
     * Build frames to display animated text (GB2312 with ASCII fallback).
     */
    fun buildTextProgram(
        text: String,
        width: Int,
        height: Int,
        colorRgb: Int = 0x00E5FF,
        bgColorRgb: Int = 0x000000,
        fontSize: Int = 16,
        scrollMode: TextScrollMode = TextScrollMode.LEFT,
        speed: Int = 10,
        timeStay: Int = 3,
        idPro: Int = 1,
        saveToFlash: Boolean = true,
        showNow: Boolean = true,
        cover: Boolean = true
    ): List<ByteArray> {
        val proIdx = (idPro - 1).coerceAtLeast(0)
        val dataSave = if (saveToFlash) 1 else 0

        val textBytes = encodeTextBytes(text)
        val styled = ByteArrayOutputStream().apply {
            // Alignment: vertical center (1), horizontal center (1)
            write(byteArrayOf(3, 0, 1, 3, 1, 1))
            // Color control (0x00, fg 3B RGB, bg 3B RGB)
            val colorBuf = ByteArray(7)
            colorBuf[0] = 0
            LoyProtocol.writeRgb(colorBuf, 1, colorRgb)
            LoyProtocol.writeRgb(colorBuf, 4, bgColorRgb)
            write(colorBuf)
            // Font control (0x01, code=1, font=0, size)
            write(byteArrayOf(1, 1, 0, fontSize.coerceIn(8, 64).toByte()))
            write(textBytes)
        }.toByteArray()

        val interval = if (scrollMode == TextScrollMode.TOP) height else width
        val blocks = mutableListOf<ByteArray>()
        blocks.add(buildProgramHeader(proIdx, width, height, dataSave, cover))

        val itemHdr = ByteArrayOutputStream().apply {
            write(tlvU8(9, 1 - dataSave))
            write(tlvU8(12, proIdx))
            write(tlvU8(13, 0))
            write(tlvU8(14, 0))
            write(
                byteArrayOf(
                    20, 3,
                    scrollMode.typeAni.toByte(),
                    (speed - 1).coerceIn(0, 255).toByte(),
                    timeStay.toByte()
                )
            )
            val tag17 = ByteArray(12)
            tag17[0] = 17
            tag17[1] = 10
            tag17[2] = 0 // play_loop mode
            tag17[3] = 1
            tag17[4] = 0
            tag17[5] = 6 // text item descriptor
            tag17[6] = 1 // code = 1 (GB2312)
            tag17[7] = 0 // font = 0
            tag17[8] = fontSize.coerceIn(8, 64).toByte()
            tag17[9] = 0 // rotate = 0
            LoyProtocol.writeU16LE(tag17, 10, interval)
            write(tag17)
        }.toByteArray()
        blocks.add(itemHdr)
        blocks.addAll(buildResourceChunks(styled, proIdx, dataSave))

        if (showNow) {
            blocks.add(byteArrayOf(24, 6, 2, proIdx.toByte(), 0, 0, 1, 0))
        }

        return packBlocks(blocks)
    }

    private fun buildProgramHeader(
        proIdx: Int,
        width: Int,
        height: Int,
        dataSave: Int,
        cover: Boolean,
        timeSync: Int = 3
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf((if (cover) 25 else 8).toByte(), 2, 0, proIdx.toByte()))
        out.write(tlvU8(9, 1 - dataSave))
        out.write(tlvU8(12, proIdx))
        // Tag 28: pgm_prop (type_bg=0, mode=0 loop, count=1, time_sync)
        val prop = ByteArray(8)
        prop[0] = 28
        prop[1] = 6
        prop[2] = 0
        prop[3] = 0
        LoyProtocol.writeU16LE(prop, 4, 1)
        LoyProtocol.writeU16LE(prop, 6, timeSync.coerceIn(1, 3600))
        out.write(prop)
        // Region 0 full screen (Tag 13 + Tag 29)
        out.write(tlvU8(13, 0))
        val rect = ByteArray(11)
        rect[0] = 29
        rect[1] = 9
        LoyProtocol.writeU16LE(rect, 2, 0)
        LoyProtocol.writeU16LE(rect, 4, 0)
        LoyProtocol.writeU16LE(rect, 6, width)
        LoyProtocol.writeU16LE(rect, 8, height)
        rect[10] = 0 // not background
        out.write(rect)
        return out.toByteArray()
    }

    private fun buildResourceChunks(data: ByteArray, proIdx: Int, dataSave: Int): List<ByteArray> {
        val totalChunks = ceil(data.size / chunkSize.toDouble()).toInt().coerceAtLeast(1)
        val chunks = mutableListOf<ByteArray>()
        var offset = 0
        for (i in 0 until totalChunks) {
            val len = (data.size - offset).coerceAtMost(chunkSize)
            val slice = if (len > 0) data.copyOfRange(offset, offset + len) else ByteArray(0)
            offset += len

            val info = ByteArray(7)
            LoyProtocol.writeU16LE(info, 0, totalChunks)
            LoyProtocol.writeU16LE(info, 2, i)
            LoyProtocol.writeU16LE(info, 4, chunkSize)
            info[6] = 0 // type_flag = 0 (program resource)

            val block = ByteArrayOutputStream().apply {
                write(tlvU8(9, 1 - dataSave))
                write(tlvU8(12, proIdx))
                write(tlvU8(13, 0))
                write(tlvU8(14, 0))
                write(protocol.encodeTlv(18, info))
                write(protocol.encodeTlv(19, slice))
            }.toByteArray()
            chunks.add(block)
        }
        return chunks
    }

    private fun packBlocks(blocks: List<ByteArray>): List<ByteArray> {
        val totalLen = blocks.sumOf { it.size }
        return if (totalLen <= maxSinglePkt) {
            val merged = ByteArrayOutputStream(totalLen)
            blocks.forEach { merged.write(it) }
            listOf(protocol.buildFrame(merged.toByteArray(), opcode = LoyOpcodes.SET))
        } else {
            blocks.map { protocol.buildFrame(it, opcode = LoyOpcodes.SET) }
        }
    }

    private fun tlvU8(tag: Int, value: Int): ByteArray =
        byteArrayOf(tag.toByte(), 1, value.toByte())

    private fun encodeTextBytes(text: String): ByteArray = try {
        text.toByteArray(Charset.forName("GB2312"))
    } catch (_: Exception) {
        text.toByteArray(Charsets.US_ASCII)
    }
}
