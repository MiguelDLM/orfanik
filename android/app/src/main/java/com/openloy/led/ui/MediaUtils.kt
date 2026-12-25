package com.openloy.led.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

data class LoadedMedia(
    val rawBytes: ByteArray,
    val isGif: Boolean,
    val previewBitmap: Bitmap?,
    val originalBitmap: Bitmap? = previewBitmap
)

object MediaUtils {

    fun loadFromUri(context: Context, uri: Uri, targetW: Int, targetH: Int): LoadedMedia? {
        val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val isGif = raw.size >= 3 && raw[0] == 'G'.code.toByte() && raw[1] == 'I'.code.toByte() && raw[2] == 'F'.code.toByte()
        val decoded = BitmapFactory.decodeByteArray(raw, 0, raw.size)
        val scaled = decoded?.let { scaleCenterFit(it, targetW, targetH) }
        return LoadedMedia(rawBytes = raw, isGif = isGif, previewBitmap = scaled, originalBitmap = decoded)
    }

    fun rotateBitmap(src: Bitmap, rotationDeg: Int): Bitmap {
        val norm = ((rotationDeg % 360) + 360) % 360
        if (norm == 0) return src
        val m = Matrix().apply { postRotate(norm.toFloat()) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    /**
     * Recorta la región normalizada (`0..1`) sobre la imagen rotada de alta resolución
     * y luego la escala/pixela al tamaño exacto del panel (`targetW × targetH`).
     */
    fun cropNormalizedRect(
        original: Bitmap,
        targetW: Int,
        targetH: Int,
        rotationDeg: Int,
        leftNorm: Float,
        topNorm: Float,
        widthNorm: Float,
        heightNorm: Float
    ): Bitmap {
        val rotated = rotateBitmap(original, rotationDeg)
        val l = (leftNorm.coerceIn(0f, 1f) * rotated.width).toInt().coerceIn(0, (rotated.width - 1).coerceAtLeast(0))
        val t = (topNorm.coerceIn(0f, 1f) * rotated.height).toInt().coerceIn(0, (rotated.height - 1).coerceAtLeast(0))
        val w = (widthNorm.coerceIn(0.01f, 1f) * rotated.width).toInt().coerceIn(1, rotated.width - l)
        val h = (heightNorm.coerceIn(0.01f, 1f) * rotated.height).toInt().coerceIn(1, rotated.height - t)
        val cropped = Bitmap.createBitmap(rotated, l, t, w, h)
        return Bitmap.createScaledBitmap(cropped, targetW, targetH, true)
    }

    /**
     * Recorta la región elegida sobre la imagen rotada de alta resolución y recién entonces
     * la escala/pixela al tamaño exacto del panel (`targetW × targetH`).
     */
    fun cropRotateAndPixelate(
        original: Bitmap,
        targetW: Int,
        targetH: Int,
        rotationDeg: Int = 0,
        offsetNormX: Float = 0f,
        offsetNormY: Float = 0f,
        zoom: Float = 1f
    ): Bitmap {
        val rotated = rotateBitmap(original, rotationDeg)
        val rw = rotated.width.toFloat()
        val rh = rotated.height.toFloat()
        val aspect = targetW.toFloat() / targetH.toFloat().coerceAtLeast(1f)
        val safeZoom = zoom.coerceIn(1f, 5f)
        // Compute largest crop window matching panel aspect inside rotated image
        val baseW: Float
        val baseH: Float
        if (rw / rh > aspect) {
            baseH = rh
            baseW = rh * aspect
        } else {
            baseW = rw
            baseH = rw / aspect
        }
        val cropW = (baseW / safeZoom).coerceIn(1f, rw)
        val cropH = (baseH / safeZoom).coerceIn(1f, rh)
        val maxDx = (rw - cropW) / 2f
        val maxDy = (rh - cropH) / 2f
        val cx = rw / 2f + offsetNormX.coerceIn(-1f, 1f) * maxDx
        val cy = rh / 2f + offsetNormY.coerceIn(-1f, 1f) * maxDy
        val left = (cx - cropW / 2f).toInt().coerceIn(0, (rotated.width - 1).coerceAtLeast(0))
        val top = (cy - cropH / 2f).toInt().coerceIn(0, (rotated.height - 1).coerceAtLeast(0))
        val cw = cropW.toInt().coerceIn(1, rotated.width - left)
        val ch = cropH.toInt().coerceIn(1, rotated.height - top)
        val cropped = Bitmap.createBitmap(rotated, left, top, cw, ch)
        return Bitmap.createScaledBitmap(cropped, targetW, targetH, true)
    }

    /**
     * Renderiza 4 diseños de reloj distintos aprovechando toda la resolución del panel (esp. 64×64).
     *  - style 0/1: Digital grande + fecha (cian / ámbar)
     *  - style 2: Apilado HH arriba / MM abajo (máximo tamaño)
     *  - style 3: Marco neón + hora centrada
     *  - style 4: Analógico con esfera y manecillas reales
     */
    fun renderClockFrame(
        style: Int,
        hour: Int,
        minute: Int,
        day: Int,
        month: Int,
        width: Int,
        height: Int,
        showDate: Boolean = false
    ): IntArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.BLACK)
        val hh = "%02d".format(hour)
        val mm = "%02d".format(minute)
        val timeText = "$hh:$mm"
        val dateText = "%02d/%02d".format(day, month)
        val paint = android.graphics.Paint().apply {
            isAntiAlias = false
            textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        when ((style.coerceAtLeast(1) - 1) % 4) {
            0 -> {
                // Digital grande + fecha/barra inferior
                paint.color = 0xFF00E5FF.toInt()
                var ts = height * 0.50f
                paint.textSize = ts
                while (ts > 6f && paint.measureText(timeText) > width - 2f) {
                    ts -= 1f; paint.textSize = ts
                }
                val yTime = if (height >= 48) height * 0.50f else height * 0.65f
                canvas.drawText(timeText, width / 2f, yTime, paint)
                if (height >= 48) {
                    val accent = android.graphics.Paint().apply { color = 0xFFFFAB00.toInt() }
                    canvas.drawRect(6f, height * 0.60f, width - 6f, height * 0.64f, accent)
                    paint.color = 0xFFFFD54F.toInt()
                    paint.textSize = (height * 0.24f).coerceAtLeast(8f)
                    canvas.drawText(if (showDate) dateText else "%02d/%02d".format(day, month), width / 2f, height * 0.88f, paint)
                }
            }
            1 -> {
                // Apilado HH gigante arriba / MM gigante abajo
                if (height >= 32) {
                    paint.textSize = height * 0.52f
                    paint.color = 0xFFFFFFFF.toInt()
                    canvas.drawText(hh, width / 2f, height * 0.44f, paint)
                    paint.color = 0xFF00E5FF.toInt()
                    canvas.drawText(mm, width / 2f, height * 0.90f, paint)
                } else {
                    paint.color = 0xFFFFEA00.toInt()
                    paint.textSize = height * 0.85f
                    canvas.drawText(timeText, width / 2f, height * 0.80f, paint)
                }
            }
            2 -> {
                // Marco neón brillante + hora centrada
                val border = android.graphics.Paint().apply {
                    color = 0xFF76FF03.toInt()
                    this.style = android.graphics.Paint.Style.STROKE
                    strokeWidth = if (width >= 48) 3f else 1f
                }
                canvas.drawRect(2f, 2f, width - 3f, height - 3f, border)
                paint.color = 0xFF76FF03.toInt()
                var ts = height * 0.48f
                paint.textSize = ts
                while (ts > 6f && paint.measureText(timeText) > width - 10f) {
                    ts -= 1f; paint.textSize = ts
                }
                val fm = paint.fontMetrics
                canvas.drawText(timeText, width / 2f, height / 2f - (fm.ascent + fm.descent) / 2f, paint)
            }
            else -> {
                // Analógico con esfera y manecillas reales
                val cx = width / 2f
                val cy = height / 2f
                val r = minOf(cx, cy) - 3f
                val ring = android.graphics.Paint().apply {
                    color = 0xFF00E5FF.toInt()
                    this.style = android.graphics.Paint.Style.STROKE
                    strokeWidth = if (width >= 48) 2f else 1f
                    isAntiAlias = false
                }
                canvas.drawCircle(cx, cy, r, ring)
                val tick = android.graphics.Paint().apply { color = 0xFFFFFFFF.toInt(); strokeWidth = 2f }
                for (i in 0 until 12) {
                    val ang = Math.toRadians(i * 30.0 - 90.0)
                    val inner = if (i % 3 == 0) r - 5f else r - 2.5f
                    canvas.drawLine(
                        (cx + Math.cos(ang) * inner).toFloat(),
                        (cy + Math.sin(ang) * inner).toFloat(),
                        (cx + Math.cos(ang) * r).toFloat(),
                        (cy + Math.sin(ang) * r).toFloat(),
                        tick
                    )
                }
                val hAng = Math.toRadians(((hour % 12) + minute / 60.0) * 30.0 - 90.0)
                val mAng = Math.toRadians(minute * 6.0 - 90.0)
                val hPaint = android.graphics.Paint().apply { color = 0xFFFF1744.toInt(); strokeWidth = if (width >= 48) 3f else 2f }
                val mPaint = android.graphics.Paint().apply { color = 0xFF76FF03.toInt(); strokeWidth = if (width >= 48) 2f else 1f }
                canvas.drawLine(cx, cy, (cx + Math.cos(hAng) * (r * 0.52f)).toFloat(), (cy + Math.sin(hAng) * (r * 0.52f)).toFloat(), hPaint)
                canvas.drawLine(cx, cy, (cx + Math.cos(mAng) * (r * 0.78f)).toFloat(), (cy + Math.sin(mAng) * (r * 0.78f)).toFloat(), mPaint)
                canvas.drawCircle(cx, cy, 2f, tick)
            }
        }
        return bitmapToRgbArray(bmp)
    }

    /** Marcador deportivo a pantalla completa con nombres y colores personalizables por equipo. */
    fun renderScoreboardFrame(
        red: Int,
        blue: Int,
        width: Int,
        height: Int,
        teamAName: String = "LOC",
        teamBName: String = "VIS",
        teamAColor: Int = 0xFF1744,
        teamBColor: Int = 0x00E5FF
    ): IntArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.BLACK)
        val mid = width / 2f
        val colorA = 0xFF000000.toInt() or (teamAColor and 0xFFFFFF)
        val colorB = 0xFF000000.toInt() or (teamBColor and 0xFFFFFF)
        val topBarH = if (height >= 48) 3f else 2f
        val leftBar = android.graphics.Paint().apply { color = colorA }
        val rightBar = android.graphics.Paint().apply { color = colorB }
        val div = android.graphics.Paint().apply { color = 0xFFFFFFFF.toInt() }
        canvas.drawRect(0f, 0f, mid - 1f, topBarH, leftBar)
        canvas.drawRect(mid + 1f, 0f, width.toFloat(), topBarH, rightBar)
        canvas.drawRect(mid - 1f, 0f, mid + 1f, height.toFloat(), div)
        canvas.drawRect(0f, height - topBarH, mid - 1f, height.toFloat(), leftBar)
        canvas.drawRect(mid + 1f, height - topBarH, width.toFloat(), height.toFloat(), rightBar)

        val paint = android.graphics.Paint().apply {
            isAntiAlias = false
            textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        val showNames = height >= 48 && (teamAName.isNotBlank() || teamBName.isNotBlank())
        if (showNames) {
            val labelA = teamAName.trim().uppercase().take(5)
            val labelB = teamBName.trim().uppercase().take(5)
            var nSize = height * 0.17f
            paint.textSize = nSize
            val maxNameW = maxOf(paint.measureText(labelA), paint.measureText(labelB))
            if (maxNameW > mid - 4f) {
                nSize *= (mid - 4f) / maxNameW
                paint.textSize = nSize
            }
            paint.color = colorA
            canvas.drawText(labelA, mid / 2f, height * 0.24f, paint)
            paint.color = colorB
            canvas.drawText(labelB, mid + mid / 2f, height * 0.24f, paint)
        }

        val redStr = red.toString()
        val blueStr = blue.toString()
        var ts = if (showNames) height * 0.50f else height * 0.62f
        paint.textSize = ts
        val maxSide = maxOf(paint.measureText(redStr), paint.measureText(blueStr))
        if (maxSide > mid - 4f) {
            ts *= (mid - 4f) / maxSide
            paint.textSize = ts
        }
        val fm = paint.fontMetrics
        val centerY = if (showNames) height * 0.62f else height / 2f
        val baseline = centerY - (fm.ascent + fm.descent) / 2f
        paint.color = colorA
        canvas.drawText(redStr, mid / 2f, baseline, paint)
        paint.color = colorB
        canvas.drawText(blueStr, mid + mid / 2f, baseline, paint)
        return bitmapToRgbArray(bmp)
    }

    fun transformForPanel(
        original: Bitmap,
        targetW: Int,
        targetH: Int,
        rotationDeg: Int = 0,
        cropFill: Boolean = false
    ): Bitmap {
        val norm = ((rotationDeg % 360) + 360) % 360
        val rotated = if (norm != 0) {
            val m = Matrix().apply { postRotate(norm.toFloat()) }
            Bitmap.createBitmap(original, 0, 0, original.width, original.height, m, true)
        } else {
            original
        }
        return if (cropFill) scaleCenterCrop(rotated, targetW, targetH) else scaleCenterFit(rotated, targetW, targetH)
    }

    fun scaleCenterCrop(src: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.BLACK)
        val scale = maxOf(targetW.toFloat() / src.width, targetH.toFloat() / src.height)
        val drawW = (src.width * scale).toInt().coerceAtLeast(1)
        val drawH = (src.height * scale).toInt().coerceAtLeast(1)
        val resized = Bitmap.createScaledBitmap(src, drawW, drawH, true)
        val left = (targetW - drawW) / 2f
        val top = (targetH - drawH) / 2f
        canvas.drawBitmap(resized, left, top, null)
        return out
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
