package io.github.subhamtyagi.mini.chess.positionocr

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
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

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(imageAspect.coerceIn(0.6f, 1.8f)),
        contentAlignment = Alignment.Center
    ) {
        val boxWidthPx = constraints.maxWidth.toFloat()
        val boxHeightPx = constraints.maxHeight.toFloat()

        // Compute displayed rect matching ContentScale.Fit.
        val fitScale = minOf(boxWidthPx / bitmap.width, boxHeightPx / bitmap.height)
        val offsetX = (boxWidthPx - bitmap.width * fitScale) / 2f
        val offsetY = (boxHeightPx - bitmap.height * fitScale) / 2f

        val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
        val currentCorners by rememberUpdatedState(corners)
        val currentOnCornersChanged by rememberUpdatedState(onCornersChanged)
        var draggingIdx by remember { mutableStateOf<Int?>(null) }

        Image(
            bitmap = imageBitmap,
            contentDescription = stringResource(R.string.ocr_selected_image_cd),
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )

        if (corners != null && corners.size == 4) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(bitmap, fitScale, offsetX, offsetY) {
                        detectDragGestures(
                            onDragStart = { pos ->
                                val pts = currentCorners ?: return@detectDragGestures
                                draggingIdx = findNearestCornerIndex(pos, pts, offsetX, offsetY, fitScale, handleTouchRadiusPx)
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
                                    x = (current.x + dragAmount.x / fitScale).coerceIn(0f, bitmap.width.toFloat()),
                                    y = (current.y + dragAmount.y / fitScale).coerceIn(0f, bitmap.height.toFloat())
                                )
                                currentOnCornersChanged(next)
                            }
                        )
                    }
            ) {
                val screenPts = corners.map {
                    Offset(offsetX + it.x * fitScale, offsetY + it.y * fitScale)
                }
                val path = Path().apply {
                    moveTo(screenPts[0].x, screenPts[0].y)
                    lineTo(screenPts[1].x, screenPts[1].y)
                    lineTo(screenPts[2].x, screenPts[2].y)
                    lineTo(screenPts[3].x, screenPts[3].y)
                    close()
                }
                drawPath(path, color = Color(0xFF00E676), style = Stroke(width = 3f))
                screenPts.forEachIndexed { idx, pt ->
                    drawCircle(
                        color = if (draggingIdx == idx) OcrAccentCyan else Color(0xFFFF5252),
                        radius = handleDrawRadiusPx,
                        center = pt
                    )
                    drawCircle(
                        color = Color.White,
                        radius = handleDrawRadiusPx,
                        center = pt,
                        style = Stroke(width = 2.5f)
                    )
                }
            }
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
