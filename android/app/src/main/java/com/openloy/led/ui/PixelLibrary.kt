package com.openloy.led.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.openloy.led.protocol.IPixelProtocol
import com.openloy.led.protocol.TextScrollMode
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class LedFont(val label: String, val subtitle: String) {
    PIXEL_3X5("Pixel 3×5", "Ultra compacta · ideal para frases largas"),
    PIXEL_5X7("Pixel 5×7", "Matriz LED clásica equilibrada"),
    DIGITAL_7SEG("Digital 7-Seg", "Estilo marcador y reloj electrónico"),
    BOLD("Bold Impact", "Trazo grueso de máxima visibilidad"),
    CONDENSED("Condensada Alta", "Estrecha de altura completa"),
    ARCADE("Arcade 8-Bit", "Monoespaciada estilo retro"),
    OUTLINE("Contorno Neón", "Letras huecas con borde luminoso"),
    SERIF("Serif Clásica", "Elegante con remates tradicionales"),
    ITALIC("Cursiva Dinámica", "Inclinada con estilo deportivo"),
    RAINBOW("Multicolor", "Cada carácter con un tono vibrante")
}

enum class LedEffectModifier(val label: String, val subtitle: String) {
    NONE("Normal", "Sin efecto adicional"),
    BLINK("Parpadeo", "Intermitencia rítmica on/off"),
    PULSE("Respiración", "Pulso suave de intensidad"),
    RAINBOW_CYCLE("Ciclo Arcoíris", "Rotación continua de colores"),
    SPARKLE("Destellos", "Chispas blancas aleatorias"),
    INVERT_FLASH("Flash Dúo", "Alterna color principal e inverso")
}

enum class LedBorderStyle(val label: String, val subtitle: String) {
    NONE("Sin borde", "Pantalla completa sin marco"),
    RAINBOW_CHASE("Marco Arcoíris", "Luces perimetrales girando"),
    NEON_PULSE("Marco Neón", "Borde cian/magenta pulsante"),
    CYBER_DASH("Marco Cyber", "Segmentos dinámicos en esquinas"),
    SPARKLE("Marco Destellos", "Chispas doradas en el borde"),
    DUAL_BEAM("Doble Haz", "Líneas superior e inferior")
}

enum class AnimationCategory(val label: String) {
    ALL("Todas"),
    KINETIC("Giro & Zoom"),
    NEON("Neón & Fiesta"),
    RETRO("Arcade & Tech"),
    NATURE("Clima & Cosmos"),
    EXPRESSIONS("Expresiones"),
    EYES("Ojos LED"),
    STICKERS("Stickers")
}

data class PixelEmoji(
    val id: String,
    val name: String,
    val badge: String,
    val grid: List<String>,
    val palette: Map<Char, Int>
)

data class LedAnimationPreset(
    val id: String,
    val name: String,
    val badge: String,
    val category: AnimationCategory,
    val fps: Int,
    val frameCount: Int,
    val minHeight: Int = 16,
    val renderFrame: (frameIndex: Int, width: Int, height: Int) -> IntArray
)

enum class ChainTransition(val label: String) {
    NONE("Directo"),
    FADE("Fundido"),
    WIPE_RIGHT("Barrido →"),
    WIPE_LEFT("Barrido ←"),
    FLASH("Destello")
}

sealed class ChainItem {
    abstract val id: String
    abstract val title: String
    abstract val badge: String
    abstract val durationSec: Int
    abstract val effect: LedEffectModifier
    abstract val transition: ChainTransition

    data class AnimationStep(
        override val id: String,
        val presetId: String,
        override val title: String,
        override val badge: String,
        override val durationSec: Int = 5,
        override val effect: LedEffectModifier = LedEffectModifier.NONE,
        override val transition: ChainTransition = ChainTransition.FADE
    ) : ChainItem()

    data class TextStep(
        override val id: String,
        val text: String,
        val font: LedFont,
        val colorRgb: Int,
        val scrollMode: TextScrollMode = TextScrollMode.LEFT,
        override val durationSec: Int = 6,
        override val effect: LedEffectModifier = LedEffectModifier.NONE,
        override val transition: ChainTransition = ChainTransition.FADE
    ) : ChainItem() {
        override val title: String get() = "\"$text\" (${scrollMode.label})"
        override val badge: String get() = "🔤"
    }

    data class EmojiStep(
        override val id: String,
        val emojiId: String,
        override val title: String,
        override val badge: String,
        override val durationSec: Int = 4,
        override val effect: LedEffectModifier = LedEffectModifier.BLINK,
        override val transition: ChainTransition = ChainTransition.FADE
    ) : ChainItem()
}

object PixelLibrary {

    fun renderTransitionFrame(
        from: IntArray,
        to: IntArray,
        w: Int,
        h: Int,
        transition: ChainTransition,
        progress: Float
    ): IntArray {
        val p = progress.coerceIn(0f, 1f)
        val out = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val idx = y * w + x
                val a = from.getOrElse(idx) { 0 }
                val b = to.getOrElse(idx) { 0 }
                out[idx] = when (transition) {
                    ChainTransition.NONE -> b
                    ChainTransition.WIPE_RIGHT -> if (x < (p * w).toInt()) b else a
                    ChainTransition.WIPE_LEFT -> if (x >= ((1f - p) * w).toInt()) b else a
                    ChainTransition.FLASH -> if (p < 0.4f) 0xFFFFFF else b
                    ChainTransition.FADE -> {
                        val ar = (a shr 16) and 0xFF
                        val ag = (a shr 8) and 0xFF
                        val ab = a and 0xFF
                        val br = (b shr 16) and 0xFF
                        val bg = (b shr 8) and 0xFF
                        val bb = b and 0xFF
                        val r = (ar + (br - ar) * p).toInt().coerceIn(0, 255)
                        val g = (ag + (bg - ag) * p).toInt().coerceIn(0, 255)
                        val bl = (ab + (bb - ab) * p).toInt().coerceIn(0, 255)
                        (r shl 16) or (g shl 8) or bl
                    }
                }
            }
        }
        return out
    }

    fun encodeGif89a(frames: List<IntArray>, w: Int, h: Int, delayMs: Int = 120): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        // Palette: up to 16 colors from frames (index 0 = black)
        val palette = mutableListOf(0x000000)
        for (f in frames) {
            for (px in f) {
                val rgb = px and 0xFFFFFF
                if (rgb != 0 && rgb !in palette && palette.size < 16) palette.add(rgb)
            }
        }
        while (palette.size < 16) palette.add(0x000000)

        fun nearestIdx(rgb: Int): Int {
            val c = rgb and 0xFFFFFF
            val exact = palette.indexOf(c)
            if (exact >= 0) return exact
            val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
            var best = 0; var bestD = Int.MAX_VALUE
            for (i in palette.indices) {
                val p = palette[i]
                val dr = r - ((p shr 16) and 0xFF); val dg = g - ((p shr 8) and 0xFF); val db = b - (p and 0xFF)
                val d = dr * dr + dg * dg + db * db
                if (d < bestD) { bestD = d; best = i }
            }
            return best
        }

        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        out.write(w and 0xFF); out.write((w shr 8) and 0xFF)
        out.write(h and 0xFF); out.write((h shr 8) and 0xFF)
        out.write(0xB3) // GCT present, 4-bit (16 colors)
        out.write(0); out.write(0)
        for (c in palette) {
            out.write((c shr 16) and 0xFF); out.write((c shr 8) and 0xFF); out.write(c and 0xFF)
        }
        // Netscape 2.0 loop extension
        out.write(byteArrayOf(0x21, 0xFF.toByte(), 0x0B))
        out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(0x03, 0x01, 0x00, 0x00, 0x00))

        val delayCs = (delayMs / 10).coerceIn(2, 500)
        for (f in frames) {
            out.write(byteArrayOf(0x21, 0xF9.toByte(), 0x04, 0x00, (delayCs and 0xFF).toByte(), ((delayCs shr 8) and 0xFF).toByte(), 0x00, 0x00))
            out.write(0x2C)
            out.write(byteArrayOf(0, 0, 0, 0))
            out.write(w and 0xFF); out.write((w shr 8) and 0xFF)
            out.write(h and 0xFF); out.write((h shr 8) and 0xFF)
            out.write(0x00)
            // Uncompressed LZW (minCodeSize = 4, 5-bit codes, clear=16, eoi=17)
            out.write(4)
            val codes = mutableListOf(16)
            for (i in 0 until w * h) {
                codes.add(nearestIdx(f.getOrElse(i) { 0 }))
                if (codes.size % 12 == 0) codes.add(16) // periodic clear keeps 5-bit width
            }
            codes.add(17)
            val bytesOut = java.io.ByteArrayOutputStream()
            var bitBuf = 0; var bitCnt = 0
            for (code in codes) {
                bitBuf = bitBuf or (code shl bitCnt)
                bitCnt += 5
                while (bitCnt >= 8) {
                    bytesOut.write(bitBuf and 0xFF)
                    bitBuf = bitBuf ushr 8
                    bitCnt -= 8
                }
            }
            if (bitCnt > 0) bytesOut.write(bitBuf and 0xFF)
            val lzw = bytesOut.toByteArray()
            var off = 0
            while (off < lzw.size) {
                val n = minOf(255, lzw.size - off)
                out.write(n)
                out.write(lzw, off, n)
                off += n
            }
            out.write(0)
        }
        out.write(0x3B)
        return out.toByteArray()
    }

    private val RAINBOW_8 = intArrayOf(
        0xFF1744, 0xFF6D00, 0xFFEA00, 0x76FF03,
        0x00E5FF, 0x2979FF, 0xD500F9, 0xFF4081
    )

    private val VIVID_LED_PALETTE = intArrayOf(
        0xFF1744, 0xFF6D00, 0xFFD600, 0x76FF03,
        0x00C853, 0x00E5FF, 0x2979FF, 0xD500F9,
        0xFF4081, 0xFFCCBC, 0x90A4AE, 0xFFFFFF
    )

    private val FONT_3X5: Map<Char, IntArray> = mapOf(
        'A' to intArrayOf(0b010, 0b101, 0b111, 0b101, 0b101),
        'B' to intArrayOf(0b110, 0b101, 0b110, 0b101, 0b110),
        'C' to intArrayOf(0b011, 0b100, 0b100, 0b100, 0b011),
        'D' to intArrayOf(0b110, 0b101, 0b101, 0b101, 0b110),
        'E' to intArrayOf(0b111, 0b100, 0b110, 0b100, 0b111),
        'F' to intArrayOf(0b111, 0b100, 0b110, 0b100, 0b100),
        'G' to intArrayOf(0b011, 0b100, 0b101, 0b101, 0b011),
        'H' to intArrayOf(0b101, 0b101, 0b111, 0b101, 0b101),
        'I' to intArrayOf(0b111, 0b010, 0b010, 0b010, 0b111),
        'J' to intArrayOf(0b001, 0b001, 0b001, 0b101, 0b010),
        'K' to intArrayOf(0b101, 0b101, 0b110, 0b101, 0b101),
        'L' to intArrayOf(0b100, 0b100, 0b100, 0b100, 0b111),
        'M' to intArrayOf(0b101, 0b111, 0b111, 0b101, 0b101),
        'N' to intArrayOf(0b111, 0b101, 0b101, 0b101, 0b101),
        'O' to intArrayOf(0b111, 0b101, 0b101, 0b101, 0b111),
        'P' to intArrayOf(0b111, 0b101, 0b111, 0b100, 0b100),
        'Q' to intArrayOf(0b111, 0b101, 0b101, 0b111, 0b001),
        'R' to intArrayOf(0b110, 0b101, 0b110, 0b101, 0b101),
        'S' to intArrayOf(0b011, 0b100, 0b010, 0b001, 0b110),
        'T' to intArrayOf(0b111, 0b010, 0b010, 0b010, 0b010),
        'U' to intArrayOf(0b101, 0b101, 0b101, 0b101, 0b111),
        'V' to intArrayOf(0b101, 0b101, 0b101, 0b101, 0b010),
        'W' to intArrayOf(0b101, 0b101, 0b111, 0b111, 0b101),
        'X' to intArrayOf(0b101, 0b101, 0b010, 0b101, 0b101),
        'Y' to intArrayOf(0b101, 0b101, 0b010, 0b010, 0b010),
        'Z' to intArrayOf(0b111, 0b001, 0b010, 0b100, 0b111),
        '0' to intArrayOf(0b111, 0b101, 0b101, 0b101, 0b111),
        '1' to intArrayOf(0b010, 0b110, 0b010, 0b010, 0b111),
        '2' to intArrayOf(0b111, 0b001, 0b111, 0b100, 0b111),
        '3' to intArrayOf(0b111, 0b001, 0b111, 0b001, 0b111),
        '4' to intArrayOf(0b101, 0b101, 0b111, 0b001, 0b001),
        '5' to intArrayOf(0b111, 0b100, 0b111, 0b001, 0b111),
        '6' to intArrayOf(0b111, 0b100, 0b111, 0b101, 0b111),
        '7' to intArrayOf(0b111, 0b001, 0b001, 0b010, 0b010),
        '8' to intArrayOf(0b111, 0b101, 0b111, 0b101, 0b111),
        '9' to intArrayOf(0b111, 0b101, 0b111, 0b001, 0b111),
        '!' to intArrayOf(0b010, 0b010, 0b010, 0b000, 0b010),
        '?' to intArrayOf(0b111, 0b001, 0b010, 0b000, 0b010),
        '-' to intArrayOf(0b000, 0b000, 0b111, 0b000, 0b000),
        ':' to intArrayOf(0b000, 0b010, 0b000, 0b010, 0b000),
        '.' to intArrayOf(0b000, 0b000, 0b000, 0b000, 0b010),
        '+' to intArrayOf(0b000, 0b010, 0b111, 0b010, 0b000),
        ' ' to intArrayOf(0b000, 0b000, 0b000, 0b000, 0b000)
    )

    private val FONT_5X7: Map<Char, IntArray> = mapOf(
        'A' to intArrayOf(0b01110, 0b10001, 0b10001, 0b11111, 0b10001, 0b10001, 0b10001),
        'B' to intArrayOf(0b11110, 0b10001, 0b10001, 0b11110, 0b10001, 0b10001, 0b11110),
        'C' to intArrayOf(0b01110, 0b10001, 0b10000, 0b10000, 0b10000, 0b10001, 0b01110),
        'D' to intArrayOf(0b11100, 0b10010, 0b10001, 0b10001, 0b10001, 0b10010, 0b11100),
        'E' to intArrayOf(0b11111, 0b10000, 0b10000, 0b11110, 0b10000, 0b10000, 0b11111),
        'F' to intArrayOf(0b11111, 0b10000, 0b10000, 0b11110, 0b10000, 0b10000, 0b10000),
        'G' to intArrayOf(0b01110, 0b10001, 0b10000, 0b10111, 0b10001, 0b10001, 0b01110),
        'H' to intArrayOf(0b10001, 0b10001, 0b10001, 0b11111, 0b10001, 0b10001, 0b10001),
        'I' to intArrayOf(0b01110, 0b00100, 0b00100, 0b00100, 0b00100, 0b00100, 0b01110),
        'J' to intArrayOf(0b00111, 0b00010, 0b00010, 0b00010, 0b10010, 0b10010, 0b01100),
        'K' to intArrayOf(0b10001, 0b10010, 0b10100, 0b11000, 0b10100, 0b10010, 0b10001),
        'L' to intArrayOf(0b10000, 0b10000, 0b10000, 0b10000, 0b10000, 0b10000, 0b11111),
        'M' to intArrayOf(0b10001, 0b11011, 0b10101, 0b10101, 0b10001, 0b10001, 0b10001),
        'N' to intArrayOf(0b10001, 0b11001, 0b10101, 0b10011, 0b10001, 0b10001, 0b10001),
        'O' to intArrayOf(0b01110, 0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b01110),
        'P' to intArrayOf(0b11110, 0b10001, 0b10001, 0b11110, 0b10000, 0b10000, 0b10000),
        'Q' to intArrayOf(0b01110, 0b10001, 0b10001, 0b10001, 0b10101, 0b10010, 0b01101),
        'R' to intArrayOf(0b11110, 0b10001, 0b10001, 0b11110, 0b10100, 0b10010, 0b10001),
        'S' to intArrayOf(0b01111, 0b10000, 0b10000, 0b01110, 0b00001, 0b00001, 0b11110),
        'T' to intArrayOf(0b11111, 0b00100, 0b00100, 0b00100, 0b00100, 0b00100, 0b00100),
        'U' to intArrayOf(0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b01110),
        'V' to intArrayOf(0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b01010, 0b00100),
        'W' to intArrayOf(0b10001, 0b10001, 0b10001, 0b10101, 0b10101, 0b11011, 0b10001),
        'X' to intArrayOf(0b10001, 0b10001, 0b01010, 0b00100, 0b01010, 0b10001, 0b10001),
        'Y' to intArrayOf(0b10001, 0b10001, 0b01010, 0b00100, 0b00100, 0b00100, 0b00100),
        'Z' to intArrayOf(0b11111, 0b00001, 0b00010, 0b00100, 0b01000, 0b10000, 0b11111),
        '0' to intArrayOf(0b01110, 0b10001, 0b10011, 0b10101, 0b11001, 0b10001, 0b01110),
        '1' to intArrayOf(0b00100, 0b01100, 0b00100, 0b00100, 0b00100, 0b00100, 0b01110),
        '2' to intArrayOf(0b01110, 0b10001, 0b00001, 0b00110, 0b01000, 0b10000, 0b11111),
        '3' to intArrayOf(0b11110, 0b00001, 0b00001, 0b01110, 0b00001, 0b00001, 0b11110),
        '4' to intArrayOf(0b00010, 0b00110, 0b01010, 0b10010, 0b11111, 0b00010, 0b00010),
        '5' to intArrayOf(0b11111, 0b10000, 0b11110, 0b00001, 0b00001, 0b10001, 0b01110),
        '6' to intArrayOf(0b01110, 0b10000, 0b11110, 0b10001, 0b10001, 0b10001, 0b01110),
        '7' to intArrayOf(0b11111, 0b00001, 0b00010, 0b00100, 0b01000, 0b01000, 0b01000),
        '8' to intArrayOf(0b01110, 0b10001, 0b10001, 0b01110, 0b10001, 0b10001, 0b01110),
        '9' to intArrayOf(0b01110, 0b10001, 0b10001, 0b01111, 0b00001, 0b00001, 0b01110),
        '!' to intArrayOf(0b00100, 0b00100, 0b00100, 0b00100, 0b00100, 0b00000, 0b00100),
        '?' to intArrayOf(0b01110, 0b10001, 0b00010, 0b00100, 0b00100, 0b00000, 0b00100),
        '-' to intArrayOf(0b00000, 0b00000, 0b00000, 0b11111, 0b00000, 0b00000, 0b00000),
        ':' to intArrayOf(0b00000, 0b00100, 0b00000, 0b00000, 0b00000, 0b00100, 0b00000),
        '.' to intArrayOf(0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b00100),
        ' ' to intArrayOf(0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b00000)
    )

    private val FONT_7SEG: Map<Char, IntArray> = mapOf(
        '0' to intArrayOf(0b0110, 0b1001, 0b1001, 0b0000, 0b1001, 0b1001, 0b0110),
        '1' to intArrayOf(0b0000, 0b0001, 0b0001, 0b0000, 0b0001, 0b0001, 0b0000),
        '2' to intArrayOf(0b0110, 0b0001, 0b0001, 0b0110, 0b1000, 0b1000, 0b0110),
        '3' to intArrayOf(0b0110, 0b0001, 0b0001, 0b0110, 0b0001, 0b0001, 0b0110),
        '4' to intArrayOf(0b0000, 0b1001, 0b1001, 0b0110, 0b0001, 0b0001, 0b0000),
        '5' to intArrayOf(0b0110, 0b1000, 0b1000, 0b0110, 0b0001, 0b0001, 0b0110),
        '6' to intArrayOf(0b0110, 0b1000, 0b1000, 0b0110, 0b1001, 0b1001, 0b0110),
        '7' to intArrayOf(0b0110, 0b0001, 0b0001, 0b0000, 0b0001, 0b0001, 0b0000),
        '8' to intArrayOf(0b0110, 0b1001, 0b1001, 0b0110, 0b1001, 0b1001, 0b0110),
        '9' to intArrayOf(0b0110, 0b1001, 0b1001, 0b0110, 0b0001, 0b0001, 0b0110),
        'A' to intArrayOf(0b0110, 0b1001, 0b1001, 0b0110, 0b1001, 0b1001, 0b0000),
        'B' to intArrayOf(0b0000, 0b1000, 0b1000, 0b0110, 0b1001, 0b1001, 0b0110),
        'C' to intArrayOf(0b0110, 0b1000, 0b1000, 0b0000, 0b1000, 0b1000, 0b0110),
        'D' to intArrayOf(0b0000, 0b0001, 0b0001, 0b0110, 0b1001, 0b1001, 0b0110),
        'E' to intArrayOf(0b0110, 0b1000, 0b1000, 0b0110, 0b1000, 0b1000, 0b0110),
        'F' to intArrayOf(0b0110, 0b1000, 0b1000, 0b0110, 0b1000, 0b1000, 0b0000),
        'H' to intArrayOf(0b0000, 0b1001, 0b1001, 0b0110, 0b1001, 0b1001, 0b0000),
        'L' to intArrayOf(0b0000, 0b1000, 0b1000, 0b0000, 0b1000, 0b1000, 0b0110),
        'O' to intArrayOf(0b0110, 0b1001, 0b1001, 0b0000, 0b1001, 0b1001, 0b0110),
        'P' to intArrayOf(0b0110, 0b1001, 0b1001, 0b0110, 0b1000, 0b1000, 0b0000),
        'S' to intArrayOf(0b0110, 0b1000, 0b1000, 0b0110, 0b0001, 0b0001, 0b0110),
        'U' to intArrayOf(0b0000, 0b1001, 0b1001, 0b0000, 0b1001, 0b1001, 0b0110),
        '-' to intArrayOf(0b0000, 0b0000, 0b0000, 0b0110, 0b0000, 0b0000, 0b0000),
        ':' to intArrayOf(0b0000, 0b0010, 0b0000, 0b0000, 0b0000, 0b0010, 0b0000),
        ' ' to intArrayOf(0b0000, 0b0000, 0b0000, 0b0000, 0b0000, 0b0000, 0b0000)
    )

    val EMOJIS: List<PixelEmoji> = listOf(
        PixelEmoji("heart", "Corazón", "❤️", listOf("..RR..RR..", ".RRRRRRRR.", "RRRRRRRRRR", "RRRRRRRRRR", ".RRRRRRRR.", "..RRRRRR..", "...RRRR...", "....RR...."), mapOf('R' to 0xFF1744)),
        PixelEmoji("smile", "Feliz", "😊", listOf("..YYYYYY..", ".YYYYYYYY.", "YYKYYYYKYY", "YYYYYYYYYY", "YYKYYYYKYY", "YYYKKKKYYY", ".YYYYYYYY.", "..YYYYYY.."), mapOf('Y' to 0xFFEA00, 'K' to 0x111111)),
        PixelEmoji("cool", "Cool", "😎", listOf("..YYYYYY..", ".YYYYYYYY.", "KKKKKKKKKK", "YKKKYYKKKY", "YYYYYYYYYY", "YYYKYYKYYY", ".YYYKKYYY.", "..YYYYYY.."), mapOf('Y' to 0xFFEA00, 'K' to 0x00E5FF)),
        PixelEmoji("fire", "Fuego", "🔥", listOf("....OO....", "...OOO....", "..OYYOO...", ".OOYYYOO..", "OOYYYYYOO.", "OYYWWYYOO.", ".OYYYYOO..", "..OOOOO..."), mapOf('O' to 0xFF3D00, 'Y' to 0xFFAB00, 'W' to 0xFFFF8D)),
        PixelEmoji("alien", "Invader", "👾", listOf("..G.....G..", "...G...G...", "..GGGGGGG..", ".GG.GGG.GG.", "GGGGGGGGGGG", "G.GGGGGGG.G", "G.G.....G.G", "...GG.GG..."), mapOf('G' to 0x76FF03)),
        PixelEmoji("bolt", "Rayo", "⚡", listOf("....YYY...", "...YYY....", "..YYY.....", ".YYYYYYY..", "....YYY...", "...YYY....", "..YYY.....", ".YY......."), mapOf('Y' to 0xFFEA00)),
        PixelEmoji("star", "Estrella", "⭐", listOf("....Y....", "...YYY...", "YYYYYYYYY", ".YYYYYYY.", "..YYYYY..", ".YYY.YYY.", "YY.....YY", "........."), mapOf('Y' to 0xFFD600)),
        PixelEmoji("crown", "Corona", "👑", listOf("Y...Y...Y", "YY.YYY.YY", "YYYYYYYYY", "YRYYBYYRY", "YYYYYYYYY", "YYYYYYYYY"), mapOf('Y' to 0xFFD600, 'R' to 0xFF1744, 'B' to 0x00E5FF)),
        PixelEmoji("music", "Música", "🎵", listOf("...CCCCCC", "...C....C", "...C....C", "...C....C", ".CCC..CCC", "CCCC.CCCC", ".CC...CC."), mapOf('C' to 0x00E5FF)),
        PixelEmoji("eyes", "Ojos LED", "👀", listOf(".WWWW..WWWW.", "WWWWWW.WWWWWW", "WWBBWW.WWBBWW", "WWBBWW.WWBBWW", "WWWWWW.WWWWWW", ".WWWW..WWWW."), mapOf('W' to 0xFFFFFF, 'B' to 0x00E5FF)),
        PixelEmoji("skull", "Calavera", "💀", listOf("..WWWWWW..", ".WWWWWWWW.", "WW..WW..WW", "WW..WW..WW", ".WWWWWWWW.", "..WW..WW..", "..W.WW.W.."), mapOf('W' to 0xE0E0E0)),
        PixelEmoji("rocket", "Cohete", "🚀", listOf("....RR....", "...RWRR...", "..RWBBWR..", "..RWWWWR..", ".RRWWWWRR.", "RR.WWWW.RR", "...OYYO...", "....OO...."), mapOf('R' to 0xFF1744, 'W' to 0xFFFFFF, 'B' to 0x00E5FF, 'O' to 0xFF6D00, 'Y' to 0xFFEA00)),
        PixelEmoji("pac", "Pac-Man", "🟡", listOf("..YYYYY..", ".YYYYYYY.", "YYYY..YYY", "YYYY.....", "YYYY.....", "YYYYYYYY.", ".YYYYYYY.", "..YYYYY.."), mapOf('Y' to 0xFFEA00)),
        PixelEmoji("ghost", "Fantasma", "👻", listOf("..CCCCCC..", ".CCCCCCCC.", "CCWWCCWWCC", "CCWBCCWBCC", "CCCCCCCCCC", "CCCCCCCCCC", "CC.CCCC.CC", "C...CC...C"), mapOf('C' to 0xFF4081, 'W' to 0xFFFFFF, 'B' to 0x2979FF)),
        PixelEmoji("mexico", "Tricolor", "🇲🇽", listOf("GGGGWWWWRRRR", "GGGGWWWWRRRR", "GGGGWYYWRRRR", "GGGGWYYWRRRR", "GGGGWWWWRRRR", "GGGGWWWWRRRR"), mapOf('G' to 0x00C853, 'W' to 0xFFFFFF, 'R' to 0xFF1744, 'Y' to 0xFFD600)),
        PixelEmoji("check", "OK Neon", "✅", listOf(".......GG", "......GGG", ".....GGG.", "GG..GGG..", "GGGGGG...", ".GGGG....", "..GG....."), mapOf('G' to 0x76FF03))
    )

    // --- Dedicated Gallery of 12 Animated LED Eyes (LOYEYES style) ---
    val EYE_PRESETS: List<LedAnimationPreset> = listOf(
        LedAnimationPreset("eyes_classic", "Clásicos Cian", "👀", AnimationCategory.EXPRESSIONS, fps = 4, frameCount = 10) { frame, w, h ->
            renderPairEyes(w, h, scleraColor = 0xFFFFFF, pupilColor = 0x00E5FF, blink = frame == 7, shiftX = when (frame) { 2, 3 -> 2; 4, 5 -> -2; else -> 0 })
        },
        LedAnimationPreset("eyes_angry", "Furia Roja", "😠", AnimationCategory.EXPRESSIONS, fps = 5, frameCount = 8) { frame, w, h ->
            val out = renderPairEyes(w, h, scleraColor = 0xFF1744, pupilColor = 0xFFEA00, blink = frame == 6, shiftX = 0)
            // Angry diagonal brow cut from inner center up to outer corners
            val cy = h / 2
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val distCenter = abs(x - w / 2)
                    val browY = (cy - 1) - (distCenter / 3)
                    if (y < browY) out[y * w + x] = 0x000000
                }
            }
            out
        },
        LedAnimationPreset("eyes_happy", "Felices ^ ^", "😄", AnimationCategory.EXPRESSIONS, fps = 4, frameCount = 8) { frame, w, h ->
            val out = IntArray(w * h)
            val bounce = if (frame % 4 < 2) 0 else -1
            val cy = h / 2 + 2 + bounce
            for (cx in listOf(w / 4, (w * 3) / 4)) {
                for (dx in -5..5) {
                    val archY = cy - (5 - abs(dx)).coerceAtLeast(0)
                    for (t in 0..1) {
                        val px = cx + dx
                        val py = archY + t
                        if (px in 0 until w && py in 0 until h) out[py * w + px] = 0x00E5FF
                    }
                }
            }
            out
        },
        LedAnimationPreset("eyes_love", "Enamorados", "😍", AnimationCategory.EXPRESSIONS, fps = 4, frameCount = 6) { frame, w, h ->
            val out = IntArray(w * h)
            val heart = EMOJIS.first { it.id == "heart" }
            val big = frame % 2 == 0
            val yOff = (h - 8) / 2 + if (big) -1 else 0
            stampSprite(out, w, h, heart, w / 4 - 5, yOff, true)
            stampSprite(out, w, h, heart, (w * 3) / 4 - 5, yOff, true)
            out
        },
        LedAnimationPreset("eyes_cyber", "Visor Cyber", "🤖", AnimationCategory.EXPRESSIONS, fps = 6, frameCount = 14) { frame, w, h ->
            val out = IntArray(w * h)
            val cy = h / 2
            val pos = if (frame < 7) frame else 13 - frame
            val scanX = 3 + (pos * (w - 7)) / 6
            for (y in (cy - 2)..(cy + 2)) {
                if (y !in 0 until h) continue
                for (x in 2 until w - 2) {
                    out[y * w + x] = when {
                        abs(x - scanX) <= 2 -> 0xFFFFFF
                        abs(x - scanX) <= 5 -> 0x00E5FF
                        else -> 0x2979FF
                    }
                }
            }
            out
        },
        LedAnimationPreset("eyes_wink", "Guiño", "😉", AnimationCategory.EXPRESSIONS, fps = 4, frameCount = 8) { frame, w, h ->
            val winkRight = frame in 2..5
            val out = renderPairEyes(w, h, scleraColor = 0xFFFFFF, pupilColor = 0x76FF03, blink = false, shiftX = 0)
            if (winkRight) {
                val cy = h / 2
                for (y in 0 until h) {
                    for (x in w / 2 until w) {
                        out[y * w + x] = if (y == cy && x in (w * 3 / 4 - 4)..(w * 3 / 4 + 4)) 0xFFEA00 else 0
                    }
                }
            }
            out
        },
        LedAnimationPreset("eyes_hypno", "Hipnóticos", "🌀", AnimationCategory.EXPRESSIONS, fps = 6, frameCount = 12) { frame, w, h ->
            val out = IntArray(w * h)
            val cy = h / 2.0
            for (cx in listOf(w / 4.0, w * 3 / 4.0)) {
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        val dx = x - cx
                        val dy = y - cy
                        val r = sqrt(dx * dx + dy * dy)
                        if (r <= h * 0.42) {
                            val angle = atan2(dy, dx)
                            val ring = ((r * 0.9 + angle * 1.5 - frame * 0.8).roundToInt()) and 1
                            out[y * w + x] = if (ring == 0) 0xD500F9 else 0x00E5FF
                        }
                    }
                }
            }
            out
        },
        LedAnimationPreset("eyes_cat", "Felinos", "🐱", AnimationCategory.EXPRESSIONS, fps = 4, frameCount = 8) { frame, w, h ->
            val out = IntArray(w * h)
            val pupilHalfW = if (frame in 3..5) 2 else 0
            val cy = h / 2
            for (cx in listOf(w / 4, (w * 3) / 4)) {
                for (y in 2 until h - 2) {
                    val maxDx = (5 - abs(y - cy)).coerceAtLeast(1)
                    for (dx in -maxDx..maxDx) {
                        val px = cx + dx
                        if (px in 0 until w) {
                            out[y * w + px] = if (abs(dx) <= pupilHalfW) 0x000000 else 0x76FF03
                        }
                    }
                }
            }
            out
        },
        LedAnimationPreset("eyes_sleepy", "Dormilones", "😴", AnimationCategory.EXPRESSIONS, fps = 3, frameCount = 8) { frame, w, h ->
            val lid = h / 2 + (frame % 3) - 1
            val out = renderPairEyes(w, h, scleraColor = 0x90A4AE, pupilColor = 0x2979FF, blink = frame == 7, shiftX = 0)
            for (y in 0 until lid.coerceIn(0, h)) {
                for (x in 0 until w) out[y * w + x] = 0x000000
            }
            out
        },
        LedAnimationPreset("eyes_zoom", "Sorpresa Zoom", "😳", AnimationCategory.EXPRESSIONS, fps = 5, frameCount = 8) { frame, w, h ->
            val radius = when (frame % 4) { 0 -> 2; 1, 3 -> 4; else -> 6 }
            val out = IntArray(w * h)
            val cy = h / 2
            for (cx in listOf(w / 4, (w * 3) / 4)) {
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        val d2 = (x - cx) * (x - cx) + (y - cy) * (y - cy)
                        if (d2 <= radius * radius) {
                            out[y * w + x] = if (d2 <= 2) 0xFF1744 else 0xFFFFFF
                        }
                    }
                }
            }
            out
        },
        LedAnimationPreset("eyes_demon", "Neón Demonio", "😈", AnimationCategory.EXPRESSIONS, fps = 5, frameCount = 8) { frame, w, h ->
            val c = if (frame % 2 == 0) 0xFF1744 else 0xD500F9
            val out = renderPairEyes(w, h, scleraColor = c, pupilColor = 0xFFFFFF, blink = false, shiftX = 0)
            val cy = h / 2
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val browY = (cy - 1) - (abs(x - w / 2) / 3)
                    if (y < browY) out[y * w + x] = 0
                }
            }
            out
        },
        LedAnimationPreset("eyes_stars", "Ojos Estrella", "🤩", AnimationCategory.EXPRESSIONS, fps = 5, frameCount = 12) { frame, w, h ->
            val out = IntArray(w * h)
            val angleOffset = frame * (Math.PI / 6.0)
            val cy = h / 2.0
            for (cx in listOf(w / 4.0, w * 3 / 4.0)) {
                drawRotatedPolygon(out, w, h, cx, cy, outerR = h * 0.42, sides = 5, star = true, angle = angleOffset, color = 0xFFD600)
            }
            out
        },
        LedAnimationPreset("cyber_scanner_eyes", "Visor Escáner", "🤖", AnimationCategory.EXPRESSIONS, fps = 8, frameCount = 16) { frame, w, h ->
            val out = IntArray(w * h)
            val pos = if (frame < 8) frame else 15 - frame
            val beamX = (pos * (w - 4) / 7).coerceIn(2, w - 3)
            for (y in 4 until h - 4) {
                for (dx in -2..2) {
                    val x = beamX + dx
                    if (x in 1 until w - 1) {
                        val color = when (abs(dx)) {
                            0 -> 0xFF1744
                            1 -> 0xD50000
                            else -> 0x4A0000
                        }
                        out[y * w + x] = color
                    }
                }
            }
            out
        },
        LedAnimationPreset("heart_eyes", "Ojos Corazón", "😍", AnimationCategory.EXPRESSIONS, fps = 5, frameCount = 8) { frame, w, h ->
            val out = IntArray(w * h)
            val scale = if (frame % 4 < 2) 1.0 else 0.78
            val color = if (frame % 2 == 0) 0xFF1744 else 0xFF4081
            for (cx in listOf(w / 4.0, w * 3 / 4.0)) {
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        val nx = (x - cx) / (h * 0.28 * scale)
                        val ny = -(y - h * 0.52) / (h * 0.28 * scale)
                        val eq = (nx * nx + ny * ny - 1.0)
                        if (eq * eq * eq - nx * nx * ny * ny * ny <= 0.0) {
                            out[y * w + x] = color
                        }
                    }
                }
            }
            out
        }
    )

    // --- 24 Main Animations (including 8 new Kinetic Spin / Zoom / PowerPoint animations!) ---
    val ANIMATIONS: List<LedAnimationPreset> = listOf(
        // GIRO & ZOOM (PowerPoint / Kinetic 3D)
        LedAnimationPreset("spin_diamond", "Rombo Spin 360°", "💠", AnimationCategory.KINETIC, fps = 6, frameCount = 16) { frame, w, h ->
            val out = IntArray(w * h)
            val angle = frame * (Math.PI / 8.0)
            val zoom = 0.25 + 0.20 * ((sin(frame * 0.4) + 1.0) * 0.5)
            drawRotatedPolygon(out, w, h, w / 2.0, h / 2.0, minOf(w, h) * zoom * 1.4, sides = 4, star = false, angle = angle, color = 0x00E5FF)
            drawRotatedPolygon(out, w, h, w / 2.0, h / 2.0, minOf(w, h) * zoom * 0.7, sides = 4, star = false, angle = -angle, color = 0xFF4081)
            out
        },
        LedAnimationPreset("zoom_star_spin", "Estrella Zoom & Spin", "🌟", AnimationCategory.KINETIC, fps = 6, frameCount = 16) { frame, w, h ->
            val out = IntArray(w * h)
            val angle = frame * (Math.PI / 8.0)
            val pulse = 0.22 + 0.28 * ((sin(frame * 0.5) + 1.0) * 0.5)
            val color = RAINBOW_8[frame % RAINBOW_8.size]
            drawRotatedPolygon(out, w, h, w / 2.0, h / 2.0, minOf(w, h) * pulse * 1.3, sides = 5, star = true, angle = angle, color = color)
            out
        },
        LedAnimationPreset("pinwheel_spin", "Molinete Giratorio", "🎡", AnimationCategory.KINETIC, fps = 6, frameCount = 16) { frame, w, h ->
            val out = IntArray(w * h)
            val cx = w / 2.0
            val cy = h / 2.0
            val rot = frame * (Math.PI / 8.0)
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val dx = x - cx
                    val dy = y - cy
                    val r = sqrt(dx * dx + dy * dy)
                    if (r in 1.0..(minOf(w, h) * 0.65)) {
                        var ang = atan2(dy, dx) + rot + r * 0.08
                        while (ang < 0) ang += Math.PI * 2
                        val sector = ((ang / (Math.PI * 2)) * 8).toInt() and 7
                        out[y * w + x] = if (sector % 2 == 0) RAINBOW_8[sector] else 0x000000
                    }
                }
            }
            out
        },
        LedAnimationPreset("zoom_tunnel", "Túnel Zoom 3D", "🔲", AnimationCategory.KINETIC, fps = 6, frameCount = 12) { frame, w, h ->
            val out = IntArray(w * h)
            val cx = w / 2
            val cy = h / 2
            for (ring in 0..3) {
                val step = (frame + ring * 3) % 12
                val rx = (step * cx) / 11
                val ry = (step * cy) / 11
                val color = RAINBOW_8[(ring * 2 + frame / 3) and 7]
                for (x in (cx - rx)..(cx + rx)) {
                    if (x in 0 until w) {
                        if (cy - ry in 0 until h) out[(cy - ry) * w + x] = color
                        if (cy + ry in 0 until h) out[(cy + ry) * w + x] = color
                    }
                }
                for (y in (cy - ry)..(cy + ry)) {
                    if (y in 0 until h) {
                        if (cx - rx in 0 until w) out[y * w + (cx - rx)] = color
                        if (cx + rx in 0 until w) out[y * w + (cx + rx)] = color
                    }
                }
            }
            out
        },
        LedAnimationPreset("flip_card_3d", "Tarjeta Flip 3D", "🔄", AnimationCategory.KINETIC, fps = 6, frameCount = 16) { frame, w, h ->
            val out = IntArray(w * h)
            val theta = frame * (Math.PI / 8.0)
            val scaleX = cos(theta)
            val frontSide = scaleX >= 0
            val baseEmoji = EMOJIS.first { it.id == if (frontSide) "crown" else "heart" }
            val base = renderEmojiPixels(baseEmoji, w, h)
            val absScale = abs(scaleX).coerceAtLeast(0.08)
            val cx = w / 2.0
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val srcX = (cx + (x - cx) / absScale).roundToInt()
                    if (srcX in 0 until w) {
                        out[y * w + x] = base[y * w + srcX]
                    }
                }
            }
            out
        },
        LedAnimationPreset("dvd_bounce", "Rebote Neón", "🏀", AnimationCategory.KINETIC, fps = 6, frameCount = 24) { frame, w, h ->
            val out = IntArray(w * h)
            val boxW = 6
            val boxH = 5
            val spanX = (w - boxW).coerceAtLeast(1)
            val spanY = (h - boxH).coerceAtLeast(1)
            val tx = (frame * 3) % (spanX * 2)
            val ty = (frame * 2) % (spanY * 2)
            val bx = if (tx <= spanX) tx else spanX * 2 - tx
            val by = if (ty <= spanY) ty else spanY * 2 - ty
            val color = RAINBOW_8[((frame * 3) / spanX) and 7]
            for (dy in 0 until boxH) {
                for (dx in 0 until boxW) {
                    val px = bx + dx
                    val py = by + dy
                    if (px in 0 until w && py in 0 until h) {
                        val border = dx == 0 || dx == boxW - 1 || dy == 0 || dy == boxH - 1
                        out[py * w + px] = if (border) color else 0xFFFFFF
                    }
                }
            }
            out
        },
        LedAnimationPreset("curtain_blinds", "Cortina / Persiana", "🎬", AnimationCategory.KINETIC, fps = 5, frameCount = 14) { frame, w, h ->
            val out = IntArray(w * h)
            val openProgress = if (frame < 7) frame else 13 - frame
            val halfOpen = (openProgress * (w / 2)) / 6
            val cx = w / 2
            val c1 = RAINBOW_8[(frame) and 7]
            val c2 = 0x00E5FF
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val dist = abs(x - cx)
                    out[y * w + x] = if (dist <= halfOpen) {
                        if ((x + y) % 3 == 0) c2 else 0x000000
                    } else {
                        c1
                    }
                }
            }
            out
        },
        LedAnimationPreset("orbit_planets", "Órbita Solar", "🪐", AnimationCategory.KINETIC, fps = 6, frameCount = 16) { frame, w, h ->
            val out = IntArray(w * h)
            val cx = w / 2.0
            val cy = h / 2.0
            // Sun
            for (dy in -2..2) for (dx in -2..2) {
                if (dx * dx + dy * dy <= 4) {
                    val px = (cx + dx).toInt()
                    val py = (cy + dy).toInt()
                    if (px in 0 until w && py in 0 until h) out[py * w + px] = 0xFFD600
                }
            }
            // 2 orbiting planets
            val a1 = frame * (Math.PI / 8.0)
            val a2 = -frame * (Math.PI / 4.0)
            drawDot(out, w, h, (cx + cos(a1) * (w * 0.36)).toInt(), (cy + sin(a1) * (h * 0.36)).toInt(), 1, 0x00E5FF)
            drawDot(out, w, h, (cx + cos(a2) * (w * 0.22)).toInt(), (cy + sin(a2) * (h * 0.28)).toInt(), 1, 0xFF4081)
            out
        },

        // NEON & FIESTA
        LedAnimationPreset("rainbow_wave", "Onda Arcoíris", "🌈", AnimationCategory.NEON, fps = 5, frameCount = 16) { frame, w, h ->
            IntArray(w * h) { idx ->
                val x = idx % w
                val y = idx / w
                RAINBOW_8[((x + y + frame * 2) / 3) and 7]
            }
        },
        LedAnimationPreset("strobe_party", "Fiesta Estrobo", "🪩", AnimationCategory.NEON, fps = 6, frameCount = 12) { frame, w, h ->
            val out = IntArray(w * h)
            val c1 = RAINBOW_8[frame % RAINBOW_8.size]
            val c2 = RAINBOW_8[(frame + 4) % RAINBOW_8.size]
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val block = ((x / 4) + (y / 4) + frame) % 3
                    out[y * w + x] = when (block) {
                        0 -> c1
                        1 -> c2
                        else -> 0x000000
                    }
                }
            }
            out
        },
        LedAnimationPreset("plasma_spiral", "Plasma Neón", "🌀", AnimationCategory.NEON, fps = 5, frameCount = 16) { frame, w, h ->
            val out = IntArray(w * h)
            val cx = w / 2.0
            val cy = h / 2.0
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val dx = x - cx
                    val dy = y - cy
                    val dist = sqrt(dx * dx + dy * dy)
                    val v = (sin(dist * 0.6 - frame * 0.7) + cos(dx * 0.35 + frame * 0.4))
                    val idx = (((v + 2.0) / 4.0) * 7.99).toInt().coerceIn(0, 7)
                    out[y * w + x] = if (idx % 2 == 0) RAINBOW_8[idx] else 0x000000
                }
            }
            out
        },
        LedAnimationPreset("dna_helix", "Hélice ADN", "🧬", AnimationCategory.NEON, fps = 5, frameCount = 16) { frame, w, h ->
            val out = IntArray(w * h)
            val mid = h / 2.0
            val amp = (h / 2.0 - 2.0).coerceAtLeast(3.0)
            for (x in 0 until w) {
                val angle = x * 0.4 + frame * 0.5
                val y1 = (mid + sin(angle) * amp).toInt().coerceIn(0, h - 1)
                val y2 = (mid - sin(angle) * amp).toInt().coerceIn(0, h - 1)
                if (x % 3 == 0) {
                    for (ry in minOf(y1, y2)..maxOf(y1, y2)) out[ry * w + x] = 0x2979FF
                }
                out[y1 * w + x] = 0x00E5FF
                out[y2 * w + x] = 0xFF4081
            }
            out
        },

        // ARCADE & TECH
        LedAnimationPreset("pac_chase", "Pac-Chase", "👾", AnimationCategory.RETRO, fps = 5, frameCount = 20) { frame, w, h ->
            val out = IntArray(w * h)
            val pac = EMOJIS.first { it.id == "pac" }
            val ghost = EMOJIS.first { it.id == "ghost" }
            val cy = (h - 8) / 2
            val baseX = ((frame * 2) % (w + 22)) - 18
            for (dx in 0 until w step 4) {
                if (dx > baseX + 8 && h / 2 in 0 until h) out[(h / 2) * w + dx] = 0xFFFFFF
            }
            stampSprite(out, w, h, pac, baseX + 10, cy, mouthOpen = frame % 2 == 0)
            stampSprite(out, w, h, ghost, baseX - 2, cy, mouthOpen = true)
            out
        },
        LedAnimationPreset("matrix_rain", "Matrix", "🟢", AnimationCategory.RETRO, fps = 5, frameCount = 16) { frame, w, h ->
            val out = IntArray(w * h)
            for (x in 0 until w step 2) {
                val headY = (frame * 2 + x * 5) % (h + 6)
                for (tail in 0..4) {
                    val y = headY - tail
                    if (y in 0 until h) {
                        out[y * w + x] = when (tail) {
                            0 -> 0xFFFFFF
                            1 -> 0x76FF03
                            else -> 0x00C853
                        }
                    }
                }
            }
            out
        },
        LedAnimationPreset("radar_scan", "Escáner KITT", "🚨", AnimationCategory.RETRO, fps = 6, frameCount = 16) { frame, w, h ->
            val out = IntArray(w * h)
            val cycle = if (frame < 8) frame else 15 - frame
            val headX = (cycle * (w - 1)) / 7
            for (y in (h / 4)..(h * 3 / 4)) {
                for (dx in -4..4) {
                    val x = headX + dx
                    if (x in 0 until w) {
                        out[y * w + x] = when (abs(dx)) {
                            0, 1 -> 0xFF1744
                            2 -> 0xFF6D00
                            else -> 0x550000
                        }
                    }
                }
            }
            out
        },
        LedAnimationPreset("equalizer", "Ecualizador", "🎛️", AnimationCategory.RETRO, fps = 5, frameCount = 12) { frame, w, h ->
            val out = IntArray(w * h)
            val bars = 8
            val barW = (w / bars).coerceAtLeast(2)
            for (b in 0 until bars) {
                val barH = (((sin(frame * 0.9 + b * 1.1) + 1.0) * 0.5) * (h - 2)).toInt() + 2
                val xStart = b * barW
                for (x in xStart until (xStart + barW - 1).coerceAtMost(w)) {
                    for (y in (h - barH) until h) {
                        out[y * w + x] = when {
                            y < h / 3 -> 0xFF1744
                            y < (h * 2) / 3 -> 0xFFEA00
                            else -> 0x76FF03
                        }
                    }
                }
            }
            out
        },

        // CLIMA & COSMOS
        LedAnimationPreset("fire_pulse", "Llamas", "🔥", AnimationCategory.NATURE, fps = 5, frameCount = 12) { frame, w, h ->
            val out = IntArray(w * h)
            for (x in 0 until w) {
                val wave = ((sin((x * 0.45) + frame * 0.8) + 1.0) * 0.5 * (h * 0.7)).toInt() + 3
                for (y in (h - wave).coerceAtLeast(0) until h) {
                    val ratio = (h - 1 - y).toFloat() / h.toFloat()
                    out[y * w + x] = when {
                        ratio < 0.25f -> 0xFFFFFF
                        ratio < 0.55f -> 0xFFEA00
                        else -> 0xFF1744
                    }
                }
            }
            out
        },
        LedAnimationPreset("ocean_wave", "Olas Océano", "🌊", AnimationCategory.NATURE, fps = 5, frameCount = 16) { frame, w, h ->
            val out = IntArray(w * h)
            for (x in 0 until w) {
                val crest = (h * 0.45 + sin(x * 0.35 + frame * 0.55) * (h * 0.25)).toInt()
                for (y in crest.coerceIn(0, h - 1) until h) {
                    out[y * w + x] = when {
                        y == crest -> 0xFFFFFF
                        y < crest + 3 -> 0x00E5FF
                        else -> 0x2979FF
                    }
                }
            }
            out
        },
        LedAnimationPreset("starry_night", "Estrellas", "✨", AnimationCategory.NATURE, fps = 4, frameCount = 12) { frame, w, h ->
            val out = IntArray(w * h)
            for (i in 0 until 22) {
                val sx = (i * 13 + 5) % w
                val sy = (i * 7 + 3) % h
                val phase = (i + frame) % 4
                out[sy * w + sx] = when (phase) {
                    0 -> 0xFFFFFF
                    1 -> 0x00E5FF
                    2 -> 0xFFD600
                    else -> 0x000000
                }
            }
            out
        },
        LedAnimationPreset("neon_rain", "Lluvia Neón", "🌧️", AnimationCategory.NATURE, fps = 5, frameCount = 12) { frame, w, h ->
            val out = IntArray(w * h)
            for (col in 0 until w step 3) {
                val y = (frame * 2 + col * 3) % h
                val c = if (col % 2 == 0) 0x00E5FF else 0xD500F9
                out[y * w + col] = c
                if (y > 0) out[(y - 1) * w + col] = 0x2979FF
            }
            out
        },

        // EXPRESIONES & ALERTAS
        LedAnimationPreset("heartbeat", "Latido", "💓", AnimationCategory.EXPRESSIONS, fps = 4, frameCount = 6) { frame, w, h ->
            val big = frame == 1 || frame == 3
            val heart = EMOJIS.first { it.id == "heart" }
            renderEmojiPixels(heart, w, h, scale = if (big) 2 else 1)
        },
        LedAnimationPreset("fireworks", "Pirotecnia", "🎆", AnimationCategory.EXPRESSIONS, fps = 5, frameCount = 12) { frame, w, h ->
            val out = IntArray(w * h)
            val burst = frame % 6
            val cx = if (frame < 6) w / 3 else (w * 2) / 3
            val cy = h / 2
            val color = RAINBOW_8[(frame * 2) % RAINBOW_8.size]
            val radius = burst * 2
            for (a in 0 until 12) {
                val rad = a * (Math.PI / 6.0)
                val px = (cx + cos(rad) * radius).toInt()
                val py = (cy + sin(rad) * radius).toInt()
                if (px in 0 until w && py in 0 until h) {
                    out[py * w + px] = if (burst == 0) 0xFFFFFF else color
                }
            }
            out
        },
        LedAnimationPreset("police_siren", "Sirena Dúo", "🚓", AnimationCategory.EXPRESSIONS, fps = 6, frameCount = 8) { frame, w, h ->
            val out = IntArray(w * h)
            val leftOn = (frame % 4) < 2
            for (y in 1 until h - 1) {
                for (x in 1 until w / 2 - 1) out[y * w + x] = if (leftOn) 0xFF1744 else 0x000000
                for (x in w / 2 + 1 until w - 1) out[y * w + x] = if (!leftOn) 0x2979FF else 0x000000
            }
            out
        },
        LedAnimationPreset("cyber_visor", "Visor Ciberpunk", "🕶️", AnimationCategory.RETRO, fps = 8, frameCount = 16) { frame, w, h ->
            val out = IntArray(w * h)
            val shift = (frame * 2) % w
            for (y in 2 until h - 2) {
                for (x in 1 until w - 1) {
                    val isFrame = y == 2 || y == h - 3 || x == 1 || x == w - 2
                    val diag = (x + y + shift) % 8 < 2
                    out[y * w + x] = when {
                        isFrame -> 0x00E5FF
                        diag -> 0xFF4081
                        else -> 0x0D1B2A
                    }
                }
            }
            out
        },
        LedAnimationPreset("equalizer_bars", "Ecualizador DJ", "🎚️", AnimationCategory.NEON, fps = 8, frameCount = 16) { frame, w, h ->
            val out = IntArray(w * h)
            val bands = (w / 3).coerceAtLeast(4)
            for (b in 0 until bands) {
                val lvl = ((sin(frame * 0.7 + b * 1.1) + 1.0) * 0.5 * (h - 2)).roundToInt().coerceIn(1, h - 1)
                val x0 = b * 3
                for (dy in 0 until lvl) {
                    val y = h - 1 - dy
                    val ratio = dy.toFloat() / h
                    val color = when {
                        ratio > 0.72f -> 0xFF1744
                        ratio > 0.42f -> 0xFFD600
                        else -> 0x00E676
                    }
                    for (dx in 0..1) {
                        if (x0 + dx < w) out[y * w + x0 + dx] = color
                    }
                }
            }
            out
        },
        LedAnimationPreset("turn_left", "Giro Izquierda", "⬅️", AnimationCategory.KINETIC, fps = 6, frameCount = 8) { frame, w, h ->
            val out = IntArray(w * h)
            val offset = (frame % 4) * 2
            val cy = h / 2
            for (arrow in 0 until 2) {
                val tipX = 4 + arrow * 12 - offset
                for (d in 0 until (h / 2 - 2)) {
                    val x = tipX + d
                    if (x in 0 until w) {
                        out[(cy - d) * w + x] = 0xFFAB00
                        out[(cy + d) * w + x] = 0xFFAB00
                        if (x + 1 < w) {
                            out[(cy - d) * w + x + 1] = 0xFFAB00
                            out[(cy + d) * w + x + 1] = 0xFFAB00
                        }
                    }
                }
            }
            out
        },
        LedAnimationPreset("turn_right", "Giro Derecha", "➡️", AnimationCategory.KINETIC, fps = 6, frameCount = 8) { frame, w, h ->
            val out = IntArray(w * h)
            val offset = (frame % 4) * 2
            val cy = h / 2
            for (arrow in 0 until 2) {
                val tipX = w - 5 - arrow * 12 + offset
                for (d in 0 until (h / 2 - 2)) {
                    val x = tipX - d
                    if (x in 0 until w) {
                        out[(cy - d) * w + x] = 0xFFAB00
                        out[(cy + d) * w + x] = 0xFFAB00
                        if (x - 1 >= 0) {
                            out[(cy - d) * w + x - 1] = 0xFFAB00
                            out[(cy + d) * w + x - 1] = 0xFFAB00
                        }
                    }
                }
            }
            out
        },
        LedAnimationPreset("dj_turntable", "Tornamesa Neon", "💿", AnimationCategory.NEON, fps = 8, frameCount = 16) { frame, w, h ->
            val out = IntArray(w * h)
            val cx1 = w / 4.0
            val cx2 = w * 3 / 4.0
            val cy = h / 2.0
            val r = minOf(w / 4.0, h / 2.0) - 1.0
            val angle = frame * (Math.PI / 8.0)
            for (cx in listOf(cx1, cx2)) {
                drawRotatedPolygon(out, w, h, cx, cy, r, sides = 6, star = false, angle = angle, color = 0x00E5FF)
                drawRotatedPolygon(out, w, h, cx, cy, r * 0.5, sides = 3, star = false, angle = -angle, color = 0xFF4081)
            }
            out
        },
        LedAnimationPreset("pixel_fireworks", "Fuegos Artificiales", "🎆", AnimationCategory.NEON, fps = 7, frameCount = 14) { frame, w, h ->
            val out = IntArray(w * h)
            val burst = frame % 7
            val cx = if (frame < 7) w / 3.0 else w * 2 / 3.0
            val cy = h / 2.0
            val color = if (frame < 7) 0xFF4081 else 0x00E5FF
            val radius = burst * 1.15
            for (ray in 0 until 10) {
                val a = ray * (2.0 * Math.PI / 10.0)
                val px = (cx + cos(a) * radius).roundToInt()
                val py = (cy + sin(a) * radius).roundToInt()
                if (px in 0 until w && py in 0 until h) {
                    out[py * w + px] = if (burst == 0) 0xFFFFFF else color
                }
            }
            out
        },
        LedAnimationPreset("cyber_portal_hd", "Portal Ciberpunk HD", "🌀", AnimationCategory.KINETIC, fps = 8, frameCount = 16, minHeight = 32) { frame, w, h ->
            val out = IntArray(w * h)
            val cx = (w - 1) / 2.0
            val cy = (h - 1) / 2.0
            val maxR = minOf(w, h) / 2.0
            val phase = frame * (Math.PI / 8.0)
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val dx = x - cx
                    val dy = y - cy
                    val r = sqrt(dx * dx + dy * dy)
                    if (r <= maxR) {
                        val a = atan2(dy, dx)
                        val wave = sin(r * 0.45 - phase * 2.0) + cos(a * 4.0 + phase)
                        if (wave > 0.35) {
                            val hue = (((a + Math.PI) / (2.0 * Math.PI)) * 360.0 + frame * 22.0) % 360.0
                            out[y * w + x] = hsvToRgb(hue.toFloat(), 0.95f, ((r / maxR).toFloat()).coerceIn(0.3f, 1f))
                        }
                    }
                }
            }
            out
        },
        LedAnimationPreset("mandala_neon_hd", "Mandala Neón 64", "💠", AnimationCategory.NEON, fps = 6, frameCount = 16, minHeight = 32) { frame, w, h ->
            val out = IntArray(w * h)
            val cx = (w - 1) / 2.0
            val cy = (h - 1) / 2.0
            val angle = frame * (Math.PI / 8.0)
            val maxR = minOf(w, h) * 0.46
            for (ring in 0..3) {
                val r = maxR * (0.3 + ring * 0.23)
                val color = RAINBOW_8[(ring * 2 + frame / 2) % RAINBOW_8.size]
                val sides = if (ring % 2 == 0) 6 else 8
                drawRotatedPolygon(out, w, h, cx, cy, r, sides = sides, star = ring == 2, angle = angle * if (ring % 2 == 0) 1 else -1, color = color)
            }
            out
        },
        LedAnimationPreset("radar_tactical_hd", "Radar Táctico 64", "📡", AnimationCategory.RETRO, fps = 8, frameCount = 16, minHeight = 32) { frame, w, h ->
            val out = IntArray(w * h)
            val cx = (w - 1) / 2.0
            val cy = (h - 1) / 2.0
            val maxR = minOf(w, h) / 2.0 - 1.0
            val sweep = frame * (2.0 * Math.PI / 16.0)
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val dx = x - cx
                    val dy = y - cy
                    val r = sqrt(dx * dx + dy * dy)
                    if (r > maxR) continue
                    val onRing = abs(r - maxR) < 0.8 || abs(r - maxR * 0.66) < 0.6 || abs(r - maxR * 0.33) < 0.6
                    val onAxis = abs(dx) < 0.5 || abs(dy) < 0.5
                    var diff = (atan2(dy, dx) - sweep) % (2.0 * Math.PI)
                    if (diff < 0) diff += 2.0 * Math.PI
                    when {
                        diff < 0.14 -> out[y * w + x] = 0x76FF03
                        diff < 0.9 -> out[y * w + x] = if (onRing) 0x00C853 else 0x004D20
                        onRing -> out[y * w + x] = 0x003D18
                        onAxis -> out[y * w + x] = 0x002410
                    }
                }
            }
            // Blips
            val bx = (cx + maxR * 0.55 * cos(1.1)).roundToInt()
            val by = (cy + maxR * 0.55 * sin(1.1)).roundToInt()
            if (bx in 0 until w && by in 0 until h) out[by * w + bx] = 0xFF1744
            out
        },
        LedAnimationPreset("equalizer_spectrum_hd", "Matriz Espectral HD", "🎛️", AnimationCategory.NEON, fps = 8, frameCount = 16, minHeight = 32) { frame, w, h ->
            val out = IntArray(w * h)
            val cols = 16
            val colW = (w / cols).coerceAtLeast(1)
            for (c in 0 until cols) {
                val lvl = ((sin(frame * 0.65 + c * 0.85) * 0.5 + 0.5) * (h - 2)).roundToInt().coerceIn(2, h - 1)
                val x0 = c * colW
                for (y in (h - lvl) until h) {
                    val ratio = (h - y).toFloat() / h.toFloat()
                    val color = when {
                        ratio > 0.78f -> 0xFF1744
                        ratio > 0.50f -> 0xFFEA00
                        else -> 0x00E5FF
                    }
                    if ((h - y) % 2 == 0) continue
                    for (dx in 0 until (colW - 1).coerceAtLeast(1)) {
                        val px = x0 + dx
                        if (px in 0 until w) out[y * w + px] = color
                    }
                }
            }
            out
        }
    )

    val ALL_PRESETS_BY_ID: Map<String, LedAnimationPreset> by lazy {
        (ANIMATIONS + EYE_PRESETS).associateBy { it.id }
    }

    private fun renderPairEyes(
        w: Int,
        h: Int,
        scleraColor: Int,
        pupilColor: Int,
        blink: Boolean,
        shiftX: Int
    ): IntArray {
        val out = IntArray(w * h)
        val eyeW = (w / 3).coerceAtLeast(6)
        val eyeH = if (blink) 2 else (h * 2 / 3).coerceAtLeast(6)
        val cy = h / 2
        for (cx in listOf(w / 4, (w * 3) / 4)) {
            for (y in (cy - eyeH / 2)..(cy + eyeH / 2)) {
                for (x in (cx - eyeW / 2)..(cx + eyeW / 2)) {
                    if (x in 0 until w && y in 0 until h) {
                        val corner = (abs(x - cx) == eyeW / 2) && (abs(y - cy) == eyeH / 2) && !blink
                        if (!corner) {
                            val isPupil = !blink && abs(x - (cx + shiftX)) <= 1 && abs(y - cy) <= 2
                            out[y * w + x] = if (isPupil) pupilColor else scleraColor
                        }
                    }
                }
            }
        }
        return out
    }

    private fun drawDot(out: IntArray, w: Int, h: Int, cx: Int, cy: Int, r: Int, color: Int) {
        for (dy in -r..r) {
            for (dx in -r..r) {
                val px = cx + dx
                val py = cy + dy
                if (px in 0 until w && py in 0 until h) out[py * w + px] = color
            }
        }
    }

    private fun drawRotatedPolygon(
        out: IntArray,
        w: Int,
        h: Int,
        cx: Double,
        cy: Double,
        outerR: Double,
        sides: Int,
        star: Boolean,
        angle: Double,
        color: Int
    ) {
        val count = if (star) sides * 2 else sides
        val xs = DoubleArray(count)
        val ys = DoubleArray(count)
        for (i in 0 until count) {
            val r = if (star && i % 2 == 1) outerR * 0.42 else outerR
            val a = angle + i * (2.0 * Math.PI / count)
            xs[i] = cx + cos(a) * r
            ys[i] = cy + sin(a) * r
        }
        for (i in 0 until count) {
            val j = (i + 1) % count
            drawLinePixels(out, w, h, xs[i].roundToInt(), ys[i].roundToInt(), xs[j].roundToInt(), ys[j].roundToInt(), color)
        }
    }

    private fun drawLinePixels(out: IntArray, w: Int, h: Int, x0: Int, y0: Int, x1: Int, y1: Int, color: Int) {
        var cx = x0
        var cy = y0
        val dx = abs(x1 - x0)
        val dy = -abs(y1 - y0)
        val sx = if (x0 < x1) 1 else -1
        val sy = if (y0 < y1) 1 else -1
        var err = dx + dy
        while (true) {
            if (cx in 0 until w && cy in 0 until h) out[cy * w + cx] = color
            if (cx == x1 && cy == y1) break
            val e2 = 2 * err
            if (e2 >= dy) {
                err += dy
                cx += sx
            }
            if (e2 <= dx) {
                err += dx
                cy += sy
            }
        }
    }

    private fun stampSprite(
        out: IntArray,
        w: Int,
        h: Int,
        sprite: PixelEmoji,
        ox: Int,
        oy: Int,
        mouthOpen: Boolean
    ) {
        for (gy in sprite.grid.indices) {
            val row = sprite.grid[gy]
            for (gx in row.indices) {
                val ch = row[gx]
                val color = if (!mouthOpen && sprite.id == "pac" && gy in 3..4 && gx >= 4) {
                    0xFFEA00
                } else {
                    sprite.palette[ch] ?: continue
                }
                val px = ox + gx
                val py = oy + gy
                if (px in 0 until w && py in 0 until h) {
                    out[py * w + px] = color
                }
            }
        }
    }

    /**
     * Renders a single viewport frame for ANY TextScrollMode:
     * - Horizontal (LEFT, RIGHT)
     * - Vertical (TOP = bottom->up, DOWN = top->down)
     * - PowerPoint Kinetic Transitions (ZOOM_IN, ZOOM_OUT, SPIN_3D, CURTAIN, BOUNCE, TYPEWRITER)
     */
    fun renderTextTransitionFrame(
        stripW: Int,
        stripPixels: IntArray,
        viewW: Int,
        viewH: Int,
        mode: TextScrollMode,
        step: Int,
        bgColorRgb: Int = 0x000000
    ): IntArray {
        val centered = sliceWindow(stripW, stripPixels, viewW, viewH, (stripW - viewW) / 2, bgColorRgb)
        return when (mode) {
            TextScrollMode.STATIC -> centered

            TextScrollMode.LEFT -> {
                val span = (stripW + viewW).coerceAtLeast(1)
                val scrollX = (step % span) - viewW
                sliceWindow(stripW, stripPixels, viewW, viewH, scrollX, bgColorRgb)
            }

            TextScrollMode.RIGHT -> {
                val span = (stripW + viewW).coerceAtLeast(1)
                val scrollX = stripW - (step % span)
                sliceWindow(stripW, stripPixels, viewW, viewH, scrollX, bgColorRgb)
            }

            TextScrollMode.TOP -> {
                // Moves upward (from bottom to top)
                val span = (viewH * 2).coerceAtLeast(1)
                val offsetY = viewH - (step % span)
                shiftVertical(centered, viewW, viewH, offsetY, bgColorRgb)
            }

            TextScrollMode.DOWN -> {
                // Moves downward (from top to bottom)
                val span = (viewH * 2).coerceAtLeast(1)
                val offsetY = (step % span) - viewH
                shiftVertical(centered, viewW, viewH, offsetY, bgColorRgb)
            }

            TextScrollMode.ZOOM_IN -> {
                val cycle = step % 18
                val scale = if (cycle < 10) 0.15 + (cycle / 10.0) * 0.85 else 1.0
                scaleAroundCenter(centered, viewW, viewH, scale, scale, bgColorRgb)
            }

            TextScrollMode.ZOOM_OUT -> {
                val cycle = step % 18
                val scale = if (cycle < 10) 2.2 - (cycle / 10.0) * 1.2 else 1.0
                scaleAroundCenter(centered, viewW, viewH, scale, scale, bgColorRgb)
            }

            TextScrollMode.SPIN_3D -> {
                val theta = (step % 20) * (2.0 * Math.PI / 20.0)
                val sx = abs(cos(theta)).coerceAtLeast(0.08)
                scaleAroundCenter(centered, viewW, viewH, sx, 1.0, bgColorRgb)
            }

            TextScrollMode.CURTAIN -> {
                val cycle = step % 18
                val openHalf = if (cycle < 10) ((cycle * (viewW / 2)) / 9) else viewW
                val cx = viewW / 2
                IntArray(viewW * viewH) { idx ->
                    val x = idx % viewW
                    if (abs(x - cx) <= openHalf) centered[idx] else bgColorRgb
                }
            }

            TextScrollMode.BOUNCE -> {
                val bounceOffsets = intArrayOf(-14, -10, -5, 0, -4, -2, 0, -1, 0, 0, 0, 0, 0, 0)
                val dy = bounceOffsets[step % bounceOffsets.size]
                shiftVertical(centered, viewW, viewH, dy, bgColorRgb)
            }

            TextScrollMode.TYPEWRITER -> {
                val revealCols = ((step * 2) % (viewW + 10)).coerceAtMost(viewW)
                IntArray(viewW * viewH) { idx ->
                    val x = idx % viewW
                    if (x < revealCols) centered[idx] else bgColorRgb
                }
            }
        }
    }

    private fun shiftVertical(src: IntArray, w: Int, h: Int, dy: Int, bg: Int): IntArray {
        val out = IntArray(w * h) { bg }
        for (y in 0 until h) {
            val srcY = y - dy
            if (srcY in 0 until h) {
                System.arraycopy(src, srcY * w, out, y * w, w)
            }
        }
        return out
    }

    private fun scaleAroundCenter(src: IntArray, w: Int, h: Int, sx: Double, sy: Double, bg: Int): IntArray {
        val out = IntArray(w * h) { bg }
        val cx = w / 2.0
        val cy = h / 2.0
        for (y in 0 until h) {
            val srcY = (cy + (y - cy) / sy).roundToInt()
            if (srcY !in 0 until h) continue
            for (x in 0 until w) {
                val srcX = (cx + (x - cx) / sx).roundToInt()
                if (srcX in 0 until w) {
                    out[y * w + x] = src[srcY * w + srcX]
                }
            }
        }
        return out
    }

    fun applyEffectModifier(
        base: IntArray,
        width: Int,
        height: Int,
        effect: LedEffectModifier,
        tick: Int,
        accentColor: Int = 0x00E5FF
    ): IntArray {
        return when (effect) {
            LedEffectModifier.NONE -> base
            LedEffectModifier.BLINK -> if (tick % 2 == 1) IntArray(base.size) else base
            LedEffectModifier.PULSE -> {
                val factor = when (tick % 6) {
                    0, 5 -> 1.0f
                    1, 4 -> 0.55f
                    else -> 0.22f
                }
                IntArray(base.size) { i ->
                    val c = base[i]
                    if (c == 0) 0 else scaleRgb(c, factor)
                }
            }
            LedEffectModifier.RAINBOW_CYCLE -> {
                val shiftColor = RAINBOW_8[tick % RAINBOW_8.size]
                IntArray(base.size) { i -> if (base[i] == 0) 0 else shiftColor }
            }
            LedEffectModifier.SPARKLE -> {
                val copy = base.copyOf()
                for (s in 0 until 6) {
                    val idx = ((tick * 37 + s * 73) and 0x7FFFFFFF) % copy.size.coerceAtLeast(1)
                    copy[idx] = 0xFFFFFF
                }
                copy
            }
            LedEffectModifier.INVERT_FLASH -> {
                if (tick % 2 == 0) base else IntArray(base.size) { i -> if (base[i] == 0) accentColor else 0 }
            }
        }
    }

    private fun scaleRgb(rgb: Int, factor: Float): Int {
        val r = (((rgb shr 16) and 0xFF) * factor).toInt().coerceIn(0, 255)
        val g = (((rgb shr 8) and 0xFF) * factor).toInt().coerceIn(0, 255)
        val b = ((rgb and 0xFF) * factor).toInt().coerceIn(0, 255)
        return (r shl 16) or (g shl 8) or b
    }

    private fun lerpColor(c1: Int, c2: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        val r1 = (c1 shr 16) and 0xFF
        val g1 = (c1 shr 8) and 0xFF
        val b1 = c1 and 0xFF
        val r2 = (c2 shr 16) and 0xFF
        val g2 = (c2 shr 8) and 0xFF
        val b2 = c2 and 0xFF
        val r = (r1 + ((r2 - r1) * f).toInt()).coerceIn(0, 255)
        val g = (g1 + ((g2 - g1) * f).toInt()).coerceIn(0, 255)
        val b = (b1 + ((b2 - b1) * f).toInt()).coerceIn(0, 255)
        return (r shl 16) or (g shl 8) or b
    }

    fun renderEmojiPixels(emoji: PixelEmoji, width: Int, height: Int, scale: Int = 0): IntArray {
        val out = IntArray(width * height)
        val gridH = emoji.grid.size
        val gridW = emoji.grid.maxOfOrNull { it.length } ?: 0
        if (gridW == 0 || gridH == 0) return out

        val effectiveScale = if (scale > 0) scale else minOf(width / gridW, height / gridH).coerceAtLeast(1)
        val drawW = gridW * effectiveScale
        val drawH = gridH * effectiveScale
        val startX = (width - drawW) / 2
        val startY = (height - drawH) / 2

        for (gy in 0 until gridH) {
            val row = emoji.grid[gy]
            for (gx in row.indices) {
                val color = emoji.palette[row[gx]] ?: continue
                for (sy in 0 until effectiveScale) {
                    for (sx in 0 until effectiveScale) {
                        val px = startX + gx * effectiveScale + sx
                        val py = startY + gy * effectiveScale + sy
                        if (px in 0 until width && py in 0 until height) {
                            out[py * width + px] = color
                        }
                    }
                }
            }
        }
        return out
    }

    private fun containsUnicodeEmoji(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (cp >= 0x2000) return true
            i += Character.charCount(cp)
        }
        return false
    }

    /**
     * Renders text into a solid-color strip by default, or an optional 2-color horizontal gradient
     * when endColorRgb != null.
     */
    fun renderTextStrip(
        text: String,
        height: Int,
        font: LedFont,
        colorRgb: Int,
        bgColorRgb: Int = 0x000000,
        endColorRgb: Int? = null
    ): Pair<Int, IntArray> {
        val clean = text.ifBlank { " " }
        val upper = clean.uppercase()
        val hasEmoji = containsUnicodeEmoji(clean)

        if (!hasEmoji && (font == LedFont.PIXEL_3X5 || font == LedFont.PIXEL_5X7 || font == LedFont.DIGITAL_7SEG || font == LedFont.RAINBOW)) {
            val (map, gw, gh) = when {
                font == LedFont.DIGITAL_7SEG && height >= 7 && upper.all { FONT_7SEG.containsKey(it) } ->
                    Triple(FONT_7SEG, 4, 7)
                font == LedFont.PIXEL_5X7 && height >= 7 && upper.all { FONT_5X7.containsKey(it) } ->
                    Triple(FONT_5X7, 5, 7)
                upper.all { FONT_3X5.containsKey(it) } ->
                    Triple(FONT_3X5, 3, 5)
                else -> Triple(null, 0, 0)
            }
            if (map != null) {
                val scale = if (height >= gh * 2) 2 else 1
                val charW = gw * scale
                val gap = scale
                val stripW = (upper.length * (charW + gap) - gap).coerceAtLeast(1)
                val pixels = IntArray(stripW * height) { bgColorRgb }
                val startY = ((height - gh * scale) / 2).coerceAtLeast(0)
                var cursorX = 0

                for ((charIdx, ch) in upper.withIndex()) {
                    val rows = map[ch] ?: continue
                    val fg = when {
                        font == LedFont.RAINBOW -> RAINBOW_8[charIdx % RAINBOW_8.size]
                        endColorRgb != null && upper.length > 1 ->
                            lerpColor(colorRgb, endColorRgb, charIdx.toFloat() / (upper.length - 1).toFloat())
                        else -> colorRgb
                    }
                    for (ry in 0 until gh) {
                        val bits = rows[ry]
                        for (rx in 0 until gw) {
                            if ((bits and (1 shl (gw - 1 - rx))) != 0) {
                                for (sy in 0 until scale) {
                                    for (sx in 0 until scale) {
                                        val px = cursorX + rx * scale + sx
                                        val py = startY + ry * scale + sy
                                        if (px in 0 until stripW && py in 0 until height) {
                                            pixels[py * stripW + px] = fg
                                        }
                                    }
                                }
                            }
                        }
                    }
                    cursorX += charW + gap
                }
                return stripW to pixels
            }
        }

        val paint = Paint().apply {
            color = 0xFF000000.toInt() or colorRgb
            isAntiAlias = hasEmoji
            typeface = when (font) {
                LedFont.ARCADE, LedFont.DIGITAL_7SEG -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                LedFont.SERIF -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
                LedFont.ITALIC -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
                else -> Typeface.DEFAULT_BOLD
            }
            textScaleX = when (font) {
                LedFont.CONDENSED, LedFont.PIXEL_3X5 -> 0.72f
                LedFont.BOLD -> 1.12f
                else -> 1.0f
            }
            if (font == LedFont.OUTLINE && !hasEmoji) {
                style = Paint.Style.STROKE
                strokeWidth = 1.1f
            }
            textSize = (height * 0.86f).coerceAtLeast(9f)
        }

        val measuredW = paint.measureText(clean).toInt().coerceAtLeast(1) + 3
        val bmp = Bitmap.createBitmap(measuredW, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(0xFF000000.toInt() or bgColorRgb)
        val fm = paint.fontMetrics
        val baseline = height / 2f - (fm.ascent + fm.descent) / 2f

        if (font == LedFont.RAINBOW && !hasEmoji) {
            var xPos = 1f
            clean.forEachIndexed { idx, c ->
                paint.color = 0xFF000000.toInt() or RAINBOW_8[idx % RAINBOW_8.size]
                val s = c.toString()
                canvas.drawText(s, xPos, baseline, paint)
                xPos += paint.measureText(s)
            }
        } else {
            canvas.drawText(clean, 1f, baseline, paint)
        }

        val argb = IntArray(measuredW * height)
        bmp.getPixels(argb, 0, measuredW, 0, 0, measuredW, height)

        val quantized = IntArray(argb.size) { i ->
            val raw = argb[i] and 0x00FFFFFF
            if (raw == bgColorRgb) {
                bgColorRgb
            } else {
                val r = (raw shr 16) and 0xFF
                val g = (raw shr 8) and 0xFF
                val b = raw and 0xFF
                if (maxOf(r, g, b) < 48) {
                    bgColorRgb
                } else if (!hasEmoji && font != LedFont.RAINBOW) {
                    if (endColorRgb != null && measuredW > 1) {
                        val x = i % measuredW
                        nearestVividColorRgb(lerpColor(colorRgb, endColorRgb, x.toFloat() / measuredW.toFloat()))
                    } else {
                        colorRgb
                    }
                } else {
                    nearestVividColor(r, g, b)
                }
            }
        }
        return measuredW to quantized
    }

    private fun nearestVividColorRgb(rgb: Int): Int =
        nearestVividColor((rgb shr 16) and 0xFF, (rgb shr 8) and 0xFF, rgb and 0xFF)

    fun nearestVividColor(r: Int, g: Int, b: Int): Int {
        var best = VIVID_LED_PALETTE[0]
        var bestDist = Int.MAX_VALUE
        for (cand in VIVID_LED_PALETTE) {
            val cr = (cand shr 16) and 0xFF
            val cg = (cand shr 8) and 0xFF
            val cb = cand and 0xFF
            val dr = r - cr
            val dg = g - cg
            val db = b - cb
            val dist = dr * dr * 2 + dg * dg * 4 + db * db * 3
            if (dist < bestDist) {
                bestDist = dist
                best = cand
            }
        }
        return best
    }

    /**
     * Renders [text] centered and guaranteed to fit inside [width]×[height] without horizontal clipping.
     * Ideal for timers, stopwatches, clocks, and scoreboards on compact matrices like 32×16 or 16×16.
     */
    fun renderFittedText(
        text: String,
        width: Int,
        height: Int,
        colorRgb: Int,
        bgColorRgb: Int = 0x000000
    ): IntArray {
        val upper = text.ifBlank { " " }.uppercase()
        val candidates = listOf(
            Triple(FONT_7SEG, 4, 7),
            Triple(FONT_3X5, 3, 5)
        )
        for ((map, gw, gh) in candidates) {
            if (!upper.all { map.containsKey(it) }) continue
            val maxScaleX = if (upper.length * (gw * 2 + 2) - 2 <= width) 2 else 1
            val scaleX = maxScaleX
            val scaleY = if (height >= gh * 2) 2 else 1
            val gap = if (scaleX >= 2) 2 else if (upper.length * (gw + 2) - 2 <= width) 2 else 1
            val stripW = (upper.length * (gw * scaleX + gap) - gap).coerceAtLeast(1)
            if (stripW <= width || map === FONT_3X5) {
                val strip = IntArray(stripW * height) { bgColorRgb }
                val startY = ((height - gh * scaleY) / 2).coerceAtLeast(0)
                var cursorX = 0
                for (ch in upper) {
                    val rows = map[ch] ?: continue
                    for (ry in 0 until gh) {
                        val bits = rows[ry]
                        for (rx in 0 until gw) {
                            if ((bits and (1 shl (gw - 1 - rx))) != 0) {
                                for (sy in 0 until scaleY) {
                                    for (sx in 0 until scaleX) {
                                        val px = cursorX + rx * scaleX + sx
                                        val py = startY + ry * scaleY + sy
                                        if (px in 0 until stripW && py in 0 until height) {
                                            strip[py * stripW + px] = colorRgb
                                        }
                                    }
                                }
                            }
                        }
                    }
                    cursorX += gw * scaleX + gap
                }
                if (stripW <= width) {
                    return sliceWindow(stripW, strip, width, height, (stripW - width) / 2, bgColorRgb)
                }
                // Nearest-neighbor horizontal fit if matrix is narrower than even 3x5 (e.g. 16px wide)
                val out = IntArray(width * height) { bgColorRgb }
                for (y in 0 until height) {
                    for (x in 0 until width) {
                        val sx = (x * stripW) / width
                        out[y * width + x] = strip[y * stripW + sx.coerceIn(0, stripW - 1)]
                    }
                }
                return out
            }
        }
        val (sw, sp) = renderTextStrip(upper, height, LedFont.CONDENSED, colorRgb, bgColorRgb)
        if (sw <= width) return sliceWindow(sw, sp, width, height, (sw - width) / 2, bgColorRgb)
        val out = IntArray(width * height) { bgColorRgb }
        for (y in 0 until height) {
            for (x in 0 until width) {
                val sx = (x * sw) / width
                out[y * width + x] = sp[y * sw + sx.coerceIn(0, sw - 1)]
            }
        }
        return out
    }

    fun sliceWindow(
        stripWidth: Int,
        stripPixels: IntArray,
        viewWidth: Int,
        height: Int,
        scrollX: Int,
        bgColorRgb: Int = 0x000000
    ): IntArray {
        val out = IntArray(viewWidth * height) { bgColorRgb }
        for (y in 0 until height) {
            for (x in 0 until viewWidth) {
                val sx = x + scrollX
                if (sx in 0 until stripWidth) {
                    out[y * viewWidth + x] = stripPixels[y * stripWidth + sx]
                }
            }
        }
        return out
    }

    fun pixelsToBitmap(pixels: IntArray, width: Int, height: Int): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val argb = IntArray(pixels.size) { 0xFF000000.toInt() or pixels[it] }
        bmp.setPixels(argb, 0, width, 0, 0, width, height)
        return bmp
    }

    fun hsvToRgb(hue: Float, sat: Float, value: Float): Int {
        val argb = Color.HSVToColor(floatArrayOf(hue, sat, value))
        return argb and 0x00FFFFFF
    }

    fun quantizeForBatch(pixels: IntArray): IntArray = IntArray(pixels.size) { i ->
        val c = pixels[i] and 0x00FFFFFF
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        if (maxOf(r, g, b) < 32) 0 else nearestVividColor(r, g, b)
    }

    /**
     * Overlay an animated perimeter border on [pixels] for frame [tick].
     */
    fun applyBorderFrame(
        pixels: IntArray,
        width: Int,
        height: Int,
        border: LedBorderStyle,
        tick: Int
    ): IntArray {
        if (border == LedBorderStyle.NONE || width < 4 || height < 4) return pixels
        val out = pixels.copyOf()
        val perim = (width * 2 + height * 2 - 4).coerceAtLeast(1)

        fun setIfEdge(x: Int, y: Int, pos: Int) {
            val c = when (border) {
                LedBorderStyle.NONE -> return
                LedBorderStyle.RAINBOW_CHASE -> hsvToRgb(((pos + tick * 2) * 360f / perim) % 360f, 1f, 1f)
                LedBorderStyle.NEON_PULSE -> {
                    val phase = (tick % 6)
                    if (phase < 3) 0x00E5FF else 0xFF4081
                }
                LedBorderStyle.CYBER_DASH -> if ((pos + tick) % 4 < 2) 0x00E5FF else 0x000000
                LedBorderStyle.SPARKLE -> if ((pos * 7 + tick * 5) % 9 == 0) 0xFFD600 else 0x2979FF
                LedBorderStyle.DUAL_BEAM -> if (y == 0 || y == height - 1) {
                    if ((x + tick) % 6 < 3) 0x00E676 else 0x000000
                } else return
            }
            out[y * width + x] = c
        }

        var pos = 0
        for (x in 0 until width) setIfEdge(x, 0, pos++)
        for (y in 1 until height - 1) setIfEdge(width - 1, y, pos++)
        for (x in width - 1 downTo 0) setIfEdge(x, height - 1, pos++)
        for (y in height - 2 downTo 1) setIfEdge(0, y, pos++)
        return out
    }

    /**
     * Render each character of [text] into individual [IPixelProtocol.NativeTextGlyph] bitmaps
     * for native hardware `TYPE_TEXT` transmission on iPixel devices.
     */
    fun renderNativeGlyphs(
        text: String,
        height: Int,
        font: LedFont,
        colorRgb: Int,
        endColorRgb: Int? = null
    ): List<IPixelProtocol.NativeTextGlyph> {
        val clean = text.replace("\n", " ")
        if (clean.isEmpty()) return emptyList()

        val glyphs = mutableListOf<IPixelProtocol.NativeTextGlyph>()
        for ((idx, ch) in clean.withIndex()) {
            val t = if (clean.length > 1) idx.toFloat() / (clean.length - 1) else 0f
            val charColor = when {
                font == LedFont.RAINBOW -> RAINBOW_8[idx % RAINBOW_8.size]
                endColorRgb != null -> lerpColor(colorRgb, endColorRgb, t)
                else -> colorRgb
            }
            val (cw, strip) = renderTextStrip(
                text = ch.toString(),
                height = height,
                font = font,
                colorRgb = charColor,
                bgColorRgb = 0x000000,
                endColorRgb = null
            )
            // Trim trailing 1px spacer if width > 4 so hardware spacing stays tight
            val glyphW = cw.coerceAtLeast(3).coerceAtMost(height * 2)
            val cropped = IntArray(glyphW * height)
            for (y in 0 until height) {
                for (x in 0 until glyphW) {
                    if (x < cw) {
                        cropped[y * glyphW + x] = strip[y * cw + x]
                    }
                }
            }
            glyphs.add(
                IPixelProtocol.NativeTextGlyph(
                    width = glyphW,
                    height = height,
                    colorRgb = charColor,
                    pixels = cropped
                )
            )
        }
        return glyphs
    }
}
