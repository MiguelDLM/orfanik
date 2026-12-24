package com.openloy.led.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

data class LoadedMedia(
    val rawBytes: ByteArray,
    val isGif: Boolean,
    val previewBitmap: Bitmap?
)

object MediaUtils {

    fun loadFromUri(context: Context, uri: Uri, targetW: Int, targetH: Int): LoadedMedia? {
        val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val isGif = raw.size >= 3 && raw[0] == 'G'.code.toByte() && raw[1] == 'I'.code.toByte() && raw[2] == 'F'.code.toByte()
        val decoded = BitmapFactory.decodeByteArray(raw, 0, raw.size)
        val scaled = decoded?.let { scaleCenterFit(it, targetW, targetH) }
        return LoadedMedia(rawBytes = raw, isGif = isGif, previewBitmap = scaled)
    }

    fun scaleCenterFit(src: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.BLACK)

        val isPixelArtUpscale = targetW >= src.width &&
            targetH >= src.height &&
            (src.width <= 32 || src.height <= 32)
        val drawW: Int
        val drawH: Int
        val filter: Boolean
        if (isPixelArtUpscale) {
            val intScale = minOf(targetW / src.width, targetH / src.height).coerceAtLeast(1)
            drawW = (src.width * intScale).coerceAtLeast(1)
            drawH = (src.height * intScale).coerceAtLeast(1)
            filter = false
        } else {
            val scale = minOf(targetW.toFloat() / src.width, targetH.toFloat() / src.height)
            drawW = (src.width * scale).toInt().coerceAtLeast(1)
            drawH = (src.height * scale).toInt().coerceAtLeast(1)
            filter = true
        }
        val resized = Bitmap.createScaledBitmap(src, drawW, drawH, filter)
        val left = (targetW - drawW) / 2f
        val top = (targetH - drawH) / 2f
        canvas.drawBitmap(resized, left, top, null)
        return out
    }

    fun bitmapToRgbArray(bitmap: Bitmap): IntArray {
        val w = bitmap.width
        val h = bitmap.height
        val argb = IntArray(w * h)
        bitmap.getPixels(argb, 0, w, 0, 0, w, h)
        return IntArray(argb.size) { i -> argb[i] and 0x00FFFFFF }
    }

    fun generateQrBitmap(content: String, size: Int): Bitmap {
        val hints = mapOf(EncodeHintType.MARGIN to 1)
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        for (y in 0 until size) {
            for (x in 0 until size) {
                bmp.setPixel(x, y, if (matrix.get(x, y)) Color.WHITE else Color.BLACK)
            }
        }
        return bmp
    }

    // Crisp 3x5 bitmap font (each entry = 5 rows of 3 bits)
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
        ' ' to intArrayOf(0b000, 0b000, 0b000, 0b000, 0b000)
    )

    fun renderTextBitmap(
        text: String,
        width: Int,
        height: Int,
        colorRgb: Int,
        bgColorRgb: Int = 0x000000
    ): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bg = 0xFF000000.toInt() or bgColorRgb
        val fg = 0xFF000000.toInt() or colorRgb
        canvas.drawColor(bg)

        val upper = text.uppercase()
        val allSupported = upper.all { FONT_3X5.containsKey(it) }
        if (allSupported && upper.isNotEmpty()) {
            // Try 2x scale (6x10) if it fits, else 1x (3x5) centered
            val needed1x = upper.length * 4 - 1
            val needed2x = upper.length * 7 - 1
            val scale = when {
                needed2x <= width && 10 <= height -> 2
                needed1x <= width && 5 <= height -> 1
                else -> 0
            }
            if (scale > 0) {
                val glyphW = 3 * scale
                val gap = if (scale == 2) 1 else 1
                val totalW = upper.length * glyphW + (upper.length - 1) * gap
                val totalH = 5 * scale
                val startX = (width - totalW) / 2
                val startY = (height - totalH) / 2
                var cursorX = startX
                for (ch in upper) {
                    val rows = FONT_3X5[ch] ?: continue
                    for (ry in 0 until 5) {
                        val rowBits = rows[ry]
                        for (rx in 0 until 3) {
                            if ((rowBits and (1 shl (2 - rx))) != 0) {
                                for (sy in 0 until scale) {
                                    for (sx in 0 until scale) {
                                        val px = cursorX + rx * scale + sx
                                        val py = startY + ry * scale + sy
                                        if (px in 0 until width && py in 0 until height) {
                                            bmp.setPixel(px, py, fg)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    cursorX += glyphW + gap
                }
                return bmp
            }
        }

        // Fallback to Android Canvas font for longer / special text
        val paint = android.graphics.Paint().apply {
            color = fg
            isAntiAlias = false
            textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        var textSize = height.toFloat() * 0.9f
        paint.textSize = textSize
        while (textSize > 6f && paint.measureText(text) > width - 1f) {
            textSize -= 0.5f
            paint.textSize = textSize
        }
        val fm = paint.fontMetrics
        val baseline = height / 2f - (fm.ascent + fm.descent) / 2f
        canvas.drawText(text, width / 2f, baseline, paint)
        return bmp
    }
}
