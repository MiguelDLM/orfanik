package com.openloy.led.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Implementación exacta de RHXCrypto (RC5-32/12) extraída de libLED_CP_arm64-v8a.so
 * (0x450c328 - 0x450c4cc, tabla de 26 subclaves en .rodata 0x4045f50).
 *
 * Los bloques de 8 bytes se procesan como dos uint32_t Little-Endian.
 */
object RhxCrypto {

    private const val ROUNDS = 12

    private val SUBKEYS: IntArray = intArrayOf(
        0x8C546EC0.toInt(), 0xEFC58278.toInt(),
        0xF75565D0.toInt(), 0x344F5F35,
        0xE89B90AE.toInt(), 0xC0B223A2.toInt(),
        0x974C46FB.toInt(), 0x485F5F8C,
        0xF3190670.toInt(), 0xF25EEE6C.toInt(),
        0x1F3266C1, 0xFDE17066.toInt(),
        0x607ED91D, 0xFA70780A.toInt(),
        0xC2D2D368.toInt(), 0x50AC4C1E,
        0x0837C948, 0x4A48351C,
        0xF96E2CB7.toInt(), 0xB558E569.toInt(),
        0x476EC9B0, 0x0029931A,
        0x4A7A3661, 0x4FA86F35,
        0x056DE029, 0x4FF13261
    )

    fun encipherBlock(v0: Int, v1: Int): Pair<Int, Int> {
        var a = v0 + SUBKEYS[0]
        var b = v1 + SUBKEYS[1]
        for (i in 1..ROUNDS) {
            a = (a xor b).rotateLeft(b and 31) + SUBKEYS[2 * i]
            b = (b xor a).rotateLeft(a and 31) + SUBKEYS[2 * i + 1]
        }
        return a to b
    }

    fun decipherBlock(v0: Int, v1: Int): Pair<Int, Int> {
        var a = v0
        var b = v1
        for (i in ROUNDS downTo 1) {
            b = (b - SUBKEYS[2 * i + 1]).rotateRight(a and 31) xor a
            a = (a - SUBKEYS[2 * i]).rotateRight(b and 31) xor b
        }
        a -= SUBKEYS[0]
        b -= SUBKEYS[1]
        return a to b
    }

    fun padTo8(data: ByteArray): ByteArray {
        val rem = data.size % 8
        return if (rem == 0) data.copyOf() else data.copyOf(data.size + (8 - rem))
    }

    fun encrypt(data: ByteArray): ByteArray {
        val padded = padTo8(data)
        val inBuf = ByteBuffer.wrap(padded).order(ByteOrder.LITTLE_ENDIAN)
        val out = ByteArray(padded.size)
        val outBuf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        repeat(padded.size / 8) {
            val v0 = inBuf.int
            val v1 = inBuf.int
            val (c0, c1) = encipherBlock(v0, v1)
            outBuf.putInt(c0)
            outBuf.putInt(c1)
        }
        return out
    }

    fun decrypt(data: ByteArray): ByteArray {
        val padded = padTo8(data)
        val inBuf = ByteBuffer.wrap(padded).order(ByteOrder.LITTLE_ENDIAN)
        val out = ByteArray(padded.size)
        val outBuf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        repeat(padded.size / 8) {
            val c0 = inBuf.int
            val c1 = inBuf.int
            val (v0, v1) = decipherBlock(c0, c1)
            outBuf.putInt(v0)
            outBuf.putInt(v1)
        }
        return out
    }
}
