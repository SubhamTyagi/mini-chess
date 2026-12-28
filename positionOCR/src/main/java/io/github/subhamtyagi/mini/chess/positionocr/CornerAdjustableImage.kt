package io.github.subhamtyagi.mini.chess.positionocr

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlin.math.hypot

@Composable
internal fun CornerAdjustableImage(
    bitmap: Bitmap,
    corners: List<Point2D>?,
    onCornersChanged: (List<Point2D>) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val handleTouchRadiusPx = with(density) { 28.dp.toPx() }
    val handleDrawRadiusPx = with(density) { 8.dp.toPx() }
    val imageAspect = bitmap.width.toFloat() / bitmap.height.toFloat().coerceAtLeast(1f)
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val currentCorners by rememberUpdatedState(corners)
    val currentOnCornersChanged by rememberUpdatedState(onCornersChanged)
    val borderPath = remember { Path() }
    var draggingIdx by remember { mutableStateOf<Int?>(null) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(imageAspect.coerceIn(0.6f, 1.8f)),
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap = imageBitmap,
            contentDescription = stringResource(R.string.ocr_selected_image_cd),
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )

        if (corners != null && corners.size == 4) {
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(bitmap, handleTouchRadiusPx) {
                        var activeFitScale = 1f
                        var activeOffsetX = 0f
                        var activeOffsetY = 0f

                        fun refreshTransform() {
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            activeFitScale = minOf(w / bitmap.width, h / bitmap.height)
                            activeOffsetX = (w - bitmap.width * activeFitScale) / 2f
                            activeOffsetY = (h - bitmap.height * activeFitScale) / 2f
                        }

                        detectDragGestures(
                            onDragStart = { pos ->
                                val pts = currentCorners ?: return@detectDragGestures
                                refreshTransform()
                                draggingIdx = findNearestCornerIndex(
                                    pos,
                                    pts,
                                    activeOffsetX,
                                    activeOffsetY,
                                    activeFitScale,
                                    handleTouchRadiusPx
                                )
                            },
                            onDragEnd = { draggingIdx = null },
                            onDragCancel = { draggingIdx = null },
                            onDrag = { change, dragAmount ->
                                val idx = draggingIdx ?: return@detectDragGestures
                                val pts = currentCorners ?: return@detectDragGestures
                                if (idx !in pts.indices) return@detectDragGestures
                                change.consume()
                                val current = pts[idx]
                                val next = pts.toMutableList()
                                next[idx] = Point2D(
                                    x = (current.x + dragAmount.x / activeFitScale).coerceIn(0f, bitmap.width.toFloat()),
                                    y = (current.y + dragAmount.y / activeFitScale).coerceIn(0f, bitmap.height.toFloat())
                                )
                                currentOnCornersChanged(next)
                            }
                        )
                    }
                    .drawWithCache {
                        val fitScale = minOf(size.width / bitmap.width, size.height / bitmap.height)
                        val offsetX = (size.width - bitmap.width * fitScale) / 2f
                        val offsetY = (size.height - bitmap.height * fitScale) / 2f
                        onDrawBehind {
                            borderPath.rewind()
                            val p0x = offsetX + corners[0].x * fitScale
                            val p0y = offsetY + corners[0].y * fitScale
                            borderPath.moveTo(p0x, p0y)
                            for (idx in 1 until 4) {
                                borderPath.lineTo(
                                    offsetX + corners[idx].x * fitScale,
                                    offsetY + corners[idx].y * fitScale
                                )
                            }
                            borderPath.close()
                            drawPath(borderPath, color = Color(0xFF00E676), style = Stroke(width = 3f))
                            for (idx in 0 until 4) {
                                val center = Offset(
                                    offsetX + corners[idx].x * fitScale,
                                    offsetY + corners[idx].y * fitScale
                                )
                                drawCircle(
                                    color = if (draggingIdx == idx) OcrAccentCyan else Color(0xFFFF5252),
                                    radius = handleDrawRadiusPx,
                                    center = center
                                )
                                drawCircle(
                                    color = Color.White,
                                    radius = handleDrawRadiusPx,
                                    center = center,
                                    style = Stroke(width = 2.5f)
                                )
                            }
                        }
                    }
            )
        }
    }
}

private fun findNearestCornerIndex(
    touchPos: Offset,
    corners: List<Point2D>,
    offsetX: Float,
    offsetY: Float,
    fitScale: Float,
    maxRadiusPx: Float
): Int? {
    var bestIdx: Int? = null
    var bestDist = maxRadiusPx
    corners.forEachIndexed { idx, pt ->
        val dist = hypot(touchPos.x - (offsetX + pt.x * fitScale), touchPos.y - (offsetY + pt.y * fitScale))
        if (dist <= bestDist) {
            bestDist = dist
            bestIdx = idx
        }
    }
    return bestIdx
}
