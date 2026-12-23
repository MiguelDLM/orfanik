package com.openloy.led.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val LED_PALETTE = listOf(
    0x00E5FF, // Cyan
    0xFF1744, // Red
    0x76FF03, // Neon Green
    0xFFEA00, // Yellow
    0xFF6D00, // Orange
    0xD500F9, // Magenta
    0x2979FF, // Electric Blue
    0xFF4081, // Pink
    0xFFFFFF, // White
    0x000000  // Off / Eraser
)

/**
 * Realistic LED dot-matrix bezel preview (and optional interactive touch canvas).
 */
@Composable
fun LedMatrixPreview(
    width: Int,
    height: Int,
    pixels: IntArray,
    modifier: Modifier = Modifier,
    interactive: Boolean = false,
    onPixelTouched: ((x: Int, y: Int) -> Unit)? = null
) {
    val safeW = width.coerceAtLeast(1)
    val safeH = height.coerceAtLeast(1)
    val touchModifier = if (interactive && onPixelTouched != null) {
        Modifier
            .pointerInput(safeW, safeH, onPixelTouched) {
                detectTapGestures { offset ->
                    val x = ((offset.x / size.width) * safeW).toInt().coerceIn(0, safeW - 1)
                    val y = ((offset.y / size.height) * safeH).toInt().coerceIn(0, safeH - 1)
                    onPixelTouched(x, y)
                }
            }
            .pointerInput(safeW, safeH, onPixelTouched) {
                detectDragGestures { change, _ ->
                    val x = ((change.position.x / size.width) * safeW).toInt().coerceIn(0, safeW - 1)
                    val y = ((change.position.y / size.height) * safeH).toInt().coerceIn(0, safeH - 1)
                    onPixelTouched(x, y)
                }
            }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF06080D))
            .border(1.5.dp, Color(0xFF232E42), RoundedCornerShape(16.dp))
            .padding(8.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(safeW.toFloat() / safeH.toFloat())
                .then(touchModifier)
        ) {
            val cellW = size.width / safeW
            val cellH = size.height / safeH
            val radius = minOf(cellW, cellH) * 0.40f
            val glowRadius = minOf(cellW, cellH) * 0.56f
            val offLedColor = Color(0xFF161C27)

            for (y in 0 until safeH) {
                val cy = y * cellH + cellH / 2f
                val rowOffset = y * safeW
                for (x in 0 until safeW) {
                    val idx = rowOffset + x
                    val rgb = if (idx < pixels.size) pixels[idx] else 0
                    val cx = x * cellW + cellW / 2f
                    if (rgb == 0) {
                        drawCircle(
                            color = offLedColor,
                            radius = radius * 0.85f,
                            center = Offset(cx, cy)
                        )
                    } else {
                        val lit = Color(0xFF000000L or rgb.toLong())
                        drawCircle(
                            color = lit.copy(alpha = 0.28f),
                            radius = glowRadius,
                            center = Offset(cx, cy)
                        )
                        drawCircle(
                            color = lit,
                            radius = radius,
                            center = Offset(cx, cy)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ColorSwatchRow(
    selectedColor: Int,
    onColorSelected: (Int) -> Unit,
    colors: List<Int> = LED_PALETTE,
    swatchSize: Dp = 32.dp
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        colors.forEach { rgb ->
            val isSelected = selectedColor == rgb
            Box(
                modifier = Modifier
                    .size(swatchSize)
                    .clip(CircleShape)
                    .background(Color(0xFF000000L or rgb.toLong()))
                    .border(
                        width = if (isSelected) 3.dp else 1.dp,
                        color = if (isSelected) Color.White else MaterialTheme.colorScheme.outline,
                        shape = CircleShape
                    )
                    .clickable { onColorSelected(rgb) }
            )
        }
    }
}
