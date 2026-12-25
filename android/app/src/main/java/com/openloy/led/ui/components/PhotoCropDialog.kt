package com.openloy.led.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.openloy.led.ui.MediaUtils
import kotlin.math.hypot

private enum class CropGrip { MOVE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

data class NormalizedCropRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val width: Float = 1f,
    val height: Float = 1f
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height

    fun clamped(minSize: Float = 0.08f): NormalizedCropRect {
        val w = width.coerceIn(minSize, 1f)
        val h = height.coerceIn(minSize, 1f)
        val l = left.coerceIn(0f, 1f - w)
        val t = top.coerceIn(0f, 1f - h)
        return NormalizedCropRect(l, t, w, h)
    }

    companion object {
        val FULL = NormalizedCropRect(0f, 0f, 1f, 1f)

        fun centred(targetAspect: Float, imageAspect: Float): NormalizedCropRect {
            val r = targetAspect / imageAspect.coerceAtLeast(0.01f)
            val w: Float
            val h: Float
            if (r >= 1f) {
                w = 1f
                h = (1f / r).coerceIn(0.08f, 1f)
            } else {
                h = 1f
                w = r.coerceIn(0.08f, 1f)
            }
            return NormalizedCropRect((1f - w) / 2f, (1f - h) / 2f, w, h)
        }
    }
}

/**
 * Full-screen interactive corner-drag cropper modeled after Cars Collector's `PhotoCropScreen`:
 *   - Drag any of the 4 circular handles to resize (opposite corner stays anchored)
 *   - Drag inside the box to pan
 *   - Uniform EvenOdd dimmed mask + rule-of-thirds grid
 *   - Ratio chips (Libre / Panel / 1:1 / 4:3 / 3:4) + Rotate 90° + Reset
 */
@Composable
fun PhotoCropDialog(
    originalBitmap: Bitmap,
    panelWidth: Int,
    panelHeight: Int,
    initialRotationDeg: Int = 0,
    onDismiss: () -> Unit,
    onApply: (croppedBitmap: Bitmap, rotationDeg: Int) -> Unit
) {
    val accent = Color(0xFF00E5FF)
    var rotationDeg by remember { mutableIntStateOf(((initialRotationDeg % 360) + 360) % 360) }
    val rotatedBitmap = remember(originalBitmap, rotationDeg) {
        MediaUtils.rotateBitmap(originalBitmap, rotationDeg)
    }
    val imageAspect = remember(rotatedBitmap) {
        rotatedBitmap.width.toFloat() / rotatedBitmap.height.toFloat().coerceAtLeast(1f)
    }
    val panelAspect = remember(panelWidth, panelHeight) {
        panelWidth.toFloat() / panelHeight.toFloat().coerceAtLeast(1f)
    }

    var rect by remember(rotationDeg) {
        mutableStateOf(NormalizedCropRect.centred(panelAspect, imageAspect))
    }
    var lockedRatio by remember { mutableStateOf<Float?>(panelAspect) }
    var ratioId by remember { mutableStateOf("panel") }

    val density = LocalDensity.current
    val handleTouchPx = with(density) { 36.dp.toPx() }
    val handleRadiusPx = with(density) { 9.dp.toPx() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black)
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Cancelar", tint = Color.White)
                }
                Text(
                    "Recortar imagen",
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    rotationDeg = (rotationDeg + 90) % 360
                }) {
                    Icon(Icons.Default.RotateRight, contentDescription = "Rotar 90°", tint = Color.White)
                }
                IconButton(onClick = {
                    rect = NormalizedCropRect.FULL
                    lockedRatio = null
                    ratioId = "libre"
                }) {
                    Icon(Icons.Default.CropFree, contentDescription = "Toda la imagen", tint = Color.White)
                }
                TextButton(onClick = {
                    val out = MediaUtils.cropNormalizedRect(
                        original = originalBitmap,
                        targetW = panelWidth,
                        targetH = panelHeight,
                        rotationDeg = rotationDeg,
                        leftNorm = rect.left,
                        topNorm = rect.top,
                        widthNorm = rect.width,
                        heightNorm = rect.height
                    )
                    onApply(out, rotationDeg)
                }) {
                    Text("Usar", color = accent, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }
            }

            // Interactive crop canvas
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                val boxW = constraints.maxWidth.toFloat()
                val boxH = constraints.maxHeight.toFloat()
                val viewW: Float
                val viewH: Float
                if (boxW / imageAspect <= boxH) {
                    viewW = boxW
                    viewH = boxW / imageAspect
                } else {
                    viewH = boxH
                    viewW = boxH * imageAspect
                }
                val viewLeft = (boxW - viewW) / 2f
                val viewTop = (boxH - viewH) / 2f
                val viewRect = Rect(viewLeft, viewTop, viewLeft + viewW, viewTop + viewH)

                var activeGrip by remember { mutableStateOf(CropGrip.MOVE) }
                var startRect by remember { mutableStateOf(rect) }
                var startPoint by remember { mutableStateOf(Offset.Zero) }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(viewRect, lockedRatio, imageAspect) {
                            detectDragGestures(
                                onDragStart = { p ->
                                    startRect = rect
                                    startPoint = p
                                    fun corner(fx: Float, fy: Float) = Offset(
                                        viewRect.left + fx * viewRect.width,
                                        viewRect.top + fy * viewRect.height
                                    )
                                    activeGrip = when {
                                        hypot(p.x - corner(rect.left, rect.top).x, p.y - corner(rect.left, rect.top).y) <= handleTouchPx -> CropGrip.TOP_LEFT
                                        hypot(p.x - corner(rect.right, rect.top).x, p.y - corner(rect.right, rect.top).y) <= handleTouchPx -> CropGrip.TOP_RIGHT
                                        hypot(p.x - corner(rect.left, rect.bottom).x, p.y - corner(rect.left, rect.bottom).y) <= handleTouchPx -> CropGrip.BOTTOM_LEFT
                                        hypot(p.x - corner(rect.right, rect.bottom).x, p.y - corner(rect.right, rect.bottom).y) <= handleTouchPx -> CropGrip.BOTTOM_RIGHT
                                        else -> CropGrip.MOVE
                                    }
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    if (viewRect.width <= 0f || viewRect.height <= 0f) return@detectDragGestures
                                    val dx = (change.position.x - startPoint.x) / viewRect.width
                                    val dy = (change.position.y - startPoint.y) / viewRect.height
                                    if (activeGrip == CropGrip.MOVE) {
                                        rect = startRect.copy(
                                            left = startRect.left + dx,
                                            top = startRect.top + dy
                                        ).clamped()
                                        return@detectDragGestures
                                    }
                                    var l = startRect.left
                                    var t = startRect.top
                                    var r = startRect.right
                                    var b = startRect.bottom
                                    when (activeGrip) {
                                        CropGrip.TOP_LEFT -> { l += dx; t += dy }
                                        CropGrip.TOP_RIGHT -> { r += dx; t += dy }
                                        CropGrip.BOTTOM_LEFT -> { l += dx; b += dy }
                                        CropGrip.BOTTOM_RIGHT -> { r += dx; b += dy }
                                        CropGrip.MOVE -> {}
                                    }
                                    val min = 0.08f
                                    l = l.coerceIn(0f, 1f)
                                    t = t.coerceIn(0f, 1f)
                                    r = r.coerceIn(0f, 1f)
                                    b = b.coerceIn(0f, 1f)
                                    var w = (r - l).coerceIn(min, 1f)
                                    var h = (b - t).coerceIn(min, 1f)
                                    val lr = lockedRatio
                                    if (lr != null) {
                                        val normRatio = lr / imageAspect
                                        h = (w / normRatio).coerceIn(min, 1f)
                                        w = (h * normRatio).coerceIn(min, 1f)
                                    }
                                    val anchorLeft = activeGrip == CropGrip.TOP_LEFT || activeGrip == CropGrip.BOTTOM_LEFT
                                    val anchorTop = activeGrip == CropGrip.TOP_LEFT || activeGrip == CropGrip.TOP_RIGHT
                                    val x = if (anchorLeft) startRect.right - w else startRect.left
                                    val y = if (anchorTop) startRect.bottom - h else startRect.top
                                    rect = NormalizedCropRect(x, y, w, h).clamped(min)
                                }
                            )
                        }
                ) {
                    val img = remember(rotatedBitmap) { rotatedBitmap.asImageBitmap() }
                    Image(
                        bitmap = img,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val selLeft = viewRect.left + rect.left * viewRect.width
                        val selTop = viewRect.top + rect.top * viewRect.height
                        val selW = rect.width * viewRect.width
                        val selH = rect.height * viewRect.height
                        val selRect = Rect(selLeft, selTop, selLeft + selW, selTop + selH)

                        // Uniform dimmed mask (EvenOdd)
                        val mask = Path().apply {
                            fillType = PathFillType.EvenOdd
                            addRect(Rect(Offset.Zero, size))
                            addRect(selRect)
                        }
                        drawPath(mask, color = Color.Black.copy(alpha = 0.62f))

                        // Rule-of-thirds grid
                        val gridColor = Color.White.copy(alpha = 0.28f)
                        for (i in 1..2) {
                            val gx = selLeft + selW * i / 3f
                            val gy = selTop + selH * i / 3f
                            drawLine(gridColor, Offset(gx, selTop), Offset(gx, selTop + selH), strokeWidth = 1f)
                            drawLine(gridColor, Offset(selLeft, gy), Offset(selLeft + selW, gy), strokeWidth = 1f)
                        }

                        // Selection border
                        drawRect(
                            color = Color.White.copy(alpha = 0.92f),
                            topLeft = Offset(selLeft, selTop),
                            size = Size(selW, selH),
                            style = Stroke(width = 2.5f)
                        )

                        // 4 circular corner handles
                        val corners = listOf(
                            Offset(selLeft, selTop),
                            Offset(selLeft + selW, selTop),
                            Offset(selLeft, selTop + selH),
                            Offset(selLeft + selW, selTop + selH)
                        )
                        corners.forEach { c ->
                            drawCircle(color = accent, radius = handleRadiusPx, center = c)
                            drawCircle(color = Color.White, radius = handleRadiusPx, center = c, style = Stroke(width = 2.5f))
                        }
                    }
                }
            }

            // Footer controls
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF141821))
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Arrastra las esquinas o el centro para encuadrar antes de pixelar (${panelWidth}×${panelHeight}).",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.65f)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val ratios = listOf(
                        Triple("libre", "Libre", null),
                        Triple("panel", "Panel", panelAspect),
                        Triple("1:1", "1:1", 1f),
                        Triple("4:3", "4:3", 4f / 3f),
                        Triple("3:4", "3:4", 3f / 4f)
                    )
                    ratios.forEach { (id, label, value) ->
                        FilterChip(
                            selected = ratioId == id,
                            onClick = {
                                ratioId = id
                                lockedRatio = value
                                if (value != null) {
                                    rect = NormalizedCropRect.centred(value, imageAspect).clamped()
                                }
                            },
                            label = { Text(label, fontSize = 11.sp) }
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}
