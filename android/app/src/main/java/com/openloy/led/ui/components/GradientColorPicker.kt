package com.openloy.led.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val HUE_STOPS = listOf(
    Color(0xFFFF0000),
    Color(0xFFFFFF00),
    Color(0xFF00FF00),
    Color(0xFF00FFFF),
    Color(0xFF0000FF),
    Color(0xFFFF00FF),
    Color(0xFFFF0000)
)

val QUICK_SWATCHES = listOf(
    0x00E5FF, // Cyan
    0xFF1744, // Red
    0x76FF03, // Neon Green
    0xFFEA00, // Yellow
    0xFF6D00, // Orange
    0xD500F9, // Magenta
    0x2979FF, // Blue
    0xFF4081, // Pink
    0xFFFFFF  // White
)

/**
 * Clean solid-swatch color selector by default, with an OPTIONAL expandable
 * continuous HSV gradient slider when the user wants fine custom tones.
 */
@Composable
fun GradientColorPicker(
    selectedColor: Int,
    onColorSelected: (Int) -> Unit,
    allowBlack: Boolean = false,
    defaultExpandedGradient: Boolean = false
) {
    var showCustomGradient by remember { mutableStateOf(defaultExpandedGradient) }

    val initialHsv = remember(selectedColor) {
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(0xFF000000.toInt() or selectedColor, hsv)
        hsv
    }

    var hue by remember { mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember { mutableFloatStateOf(if (selectedColor == 0) 1f else initialHsv[1]) }
    var value by remember { mutableFloatStateOf(if (selectedColor == 0) 0f else initialHsv[2].coerceAtLeast(0.2f)) }

    LaunchedEffect(selectedColor) {
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(0xFF000000.toInt() or selectedColor, hsv)
        if (selectedColor != 0) {
            if (hsv[1] > 0.05f) hue = hsv[0]
            saturation = hsv[1]
            value = hsv[2]
        } else if (allowBlack) {
            value = 0f
        }
    }

    fun emitHsv(h: Float, s: Float, v: Float) {
        val argb = AndroidColor.HSVToColor(
            floatArrayOf(h.coerceIn(0f, 360f), s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))
        )
        onColorSelected(argb and 0x00FFFFFF)
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Default clean row: solid color swatches + optional "Ajuste fino" button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val swatches = if (allowBlack) listOf(0x000000) + QUICK_SWATCHES else QUICK_SWATCHES
                swatches.forEach { rgb ->
                    val isSel = (selectedColor and 0xFFFFFF) == rgb
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF000000L or rgb.toLong()))
                            .border(
                                width = if (isSel) 2.5.dp else 1.dp,
                                color = if (isSel) Color.White else MaterialTheme.colorScheme.outline,
                                shape = CircleShape
                            )
                            .clickable { onColorSelected(rgb) }
                    )
                }
            }

            FilterChip(
                selected = showCustomGradient,
                onClick = { showCustomGradient = !showCustomGradient },
                leadingIcon = { Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(15.dp)) },
                label = { Text("Gradiente", fontSize = 11.sp) }
            )
        }

        AnimatedVisibility(visible = showCustomGradient) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF000000L or selectedColor.toLong()))
                            .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                    )
                    Text(
                        text = "#%06X".format(selectedColor and 0xFFFFFF),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                GradientTrack(
                    brush = Brush.horizontalGradient(HUE_STOPS),
                    fraction = (hue / 360f).coerceIn(0f, 1f),
                    thumbColor = Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f))),
                    heightDp = 24,
                    onFractionChanged = { frac ->
                        hue = frac * 360f
                        if (value < 0.15f) value = 1f
                        if (saturation < 0.1f) saturation = 1f
                        emitHsv(hue, saturation, value)
                    }
                )

                val pureHue = Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f)))
                val toneBrush = Brush.horizontalGradient(
                    listOf(
                        Color.White,
                        pureHue,
                        if (allowBlack) Color.Black else pureHue.copy(
                            red = pureHue.red * 0.25f,
                            green = pureHue.green * 0.25f,
                            blue = pureHue.blue * 0.25f
                        )
                    )
                )
                val toneFraction = remember(saturation, value) {
                    if (value >= 0.95f) {
                        (saturation * 0.5f).coerceIn(0f, 0.5f)
                    } else {
                        (0.5f + (1f - value) * 0.5f).coerceIn(0.5f, 1f)
                    }
                }
                GradientTrack(
                    brush = toneBrush,
                    fraction = toneFraction,
                    thumbColor = Color(0xFF000000L or selectedColor.toLong()),
                    heightDp = 20,
                    onFractionChanged = { frac ->
                        if (frac <= 0.5f) {
                            saturation = (frac / 0.5f).coerceIn(0f, 1f)
                            value = 1f
                        } else {
                            saturation = 1f
                            val darkSpan = (frac - 0.5f) / 0.5f
                            val minV = if (allowBlack) 0f else 0.22f
                            value = (1f - darkSpan * (1f - minV)).coerceIn(minV, 1f)
                        }
                        emitHsv(hue, saturation, value)
                    }
                )
            }
        }
    }
}

@Composable
private fun GradientTrack(
    brush: Brush,
    fraction: Float,
    thumbColor: Color,
    heightDp: Int,
    onFractionChanged: (Float) -> Unit
) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(heightDp.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val f = (offset.x / size.width).coerceIn(0f, 1f)
                    onFractionChanged(f)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    val f = (change.position.x / size.width).coerceIn(0f, 1f)
                    onFractionChanged(f)
                }
            }
    ) {
        val trackHeight = size.height * 0.62f
        val top = (size.height - trackHeight) / 2f
        drawRoundRect(
            brush = brush,
            topLeft = Offset(0f, top),
            size = androidx.compose.ui.geometry.Size(size.width, trackHeight),
            cornerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f)
        )
        val cx = (fraction.coerceIn(0f, 1f) * size.width).coerceIn(size.height / 2f, size.width - size.height / 2f)
        val cy = size.height / 2f
        val r = size.height * 0.44f
        drawCircle(color = Color.Black.copy(alpha = 0.45f), radius = r + 2f, center = Offset(cx, cy))
        drawCircle(color = thumbColor, radius = r, center = Offset(cx, cy))
        drawCircle(color = Color.White, radius = r, center = Offset(cx, cy), style = Stroke(width = 2.5.dp.toPx()))
    }
}
