package com.openloy.led.protocol

import java.io.ByteArrayOutputStream

/**
 * Pipeline Fase 5 para empaquetar imágenes, GIFs, texto y códigos QR hacia mochilas RHXPlus (64×64).
 */
object RhxProgramBuilder {

    /**
     * Serializa un frame RGB24 alineando el ancho a múltiplo de 8 píxeles según
     * `GenerateData::getBmpData` (0x43d260c), rellenando columnas extra con 0x00.
     */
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
     * Fase 5: ajustar bytes de cabecera RHXScreen tras captura HCI/TCP en hardware real 64x64.
     */
    private fun buildContainerHeader(
        width: Int,
        height: Int,
        frameCount: Int,
        delayMs: Int
    ): ByteArray = ByteArrayOutputStream().apply {
        write('R'.code)
        write('H'.code)
        write('X'.code)
        write(0x01) // versión contenedor
        write((width ushr 8) and 0xFF)
        write(width and 0xFF)
        write((height ushr 8) and 0xFF)
        write(height and 0xFF)
        write((frameCount ushr 8) and 0xFF)
        write(frameCount and 0xFF)
        write((delayMs ushr 8) and 0xFF)
        write(delayMs and 0xFF)
    }.toByteArray()

    fun buildProgramPayload(
        frames: List<IntArray>,
        width: Int,
        height: Int,
        delayMs: Int = 100
    ): ByteArray {
        val safeFrames = if (frames.isEmpty()) listOf(IntArray(width * height)) else frames
        val body = ByteArrayOutputStream()
        body.write(buildContainerHeader(width, height, safeFrames.size, delayMs.coerceIn(20, 5000)))
        for (frame in safeFrames) {
            val rgb = encodeRgbFrameAligned8(frame, width, height)
            val compressed = RhxProtocol.zipData(rgb)
            val len = compressed.size
            body.write((len ushr 24) and 0xFF)
            body.write((len ushr 16) and 0xFF)
            body.write((len ushr 8) and 0xFF)
            body.write(len and 0xFF)
            body.write(compressed)
        }
        val payloadBytes = body.toByteArray()
        val crc = RhxProtocol.crc16Modbus(payloadBytes)
        return ByteArrayOutputStream(payloadBytes.size + 2).apply {
            write(payloadBytes)
            write(crc and 0xFF)
            write((crc ushr 8) and 0xFF)
        }.toByteArray()
    }
}
