package io.github.subhamtyagi.mini.chess

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import androidx.core.view.WindowCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import io.github.subhamtyagi.mini.chess.positionocr.PositionOcrActivity
import io.github.subhamtyagi.mini.chess.ui.theme.ChessAnalysisMiniTheme
import io.github.subhamtyagi.mini.chess.ui.theme.LocalAppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Displays the captured screenshot saved by [ScreenCaptureService], lets the user drag/resize
 * a selection box over the chessboard, crops the image, opens [PositionOcrActivity], and
 * restores [MainActivity] when done or cancelled.
 */
class ScreenCropActivity : AppCompatActivity() {

    private lateinit var boardSettings: BoardSettings
    private var capturedBitmap by mutableStateOf<Bitmap?>(null)
    private var isCropping by mutableStateOf(false)

    private val ocrLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            // PositionOcrActivity persists the FEN + orientation in HANDOFF_PREFS.
            reopenMainAndFinish()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        boardSettings = BoardSettings(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = AndroidColor.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = AndroidColor.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                reopenMainAndFinish()
            }
        })

        // Consume synchronously from memory so the screenshot + selection box render on frame 1.
        val initialBitmap = ScreenCaptureHolder.consume()
        if (initialBitmap == null) {
            Toast.makeText(this, getString(R.string.screen_capture_error), Toast.LENGTH_SHORT).show()
            reopenMainAndFinish()
            return
        }
        capturedBitmap = initialBitmap

        setContent {
            ChessAnalysisMiniTheme(appTheme = boardSettings.appTheme) {
                val bmp = capturedBitmap
                if (bmp != null) {
                    ScreenCropSelectorScreen(
                        bitmap = bmp,
                        isBusy = isCropping,
                        onCancel = { reopenMainAndFinish() },
                        onConfirmCrop = { normRect -> cropAndOpenOcr(bmp, normRect) }
                    )
                }
            }
        }
    }

    private fun cropAndOpenOcr(bitmap: Bitmap, normRect: NormRect) {
        if (isCropping) return
        isCropping = true
        lifecycleScope.launch {
            val croppedFile = withContext(Dispatchers.IO) {
                try {
                    val left = (normRect.left * bitmap.width).roundToInt().coerceIn(0, bitmap.width - 1)
                    val top = (normRect.top * bitmap.height).roundToInt().coerceIn(0, bitmap.height - 1)
                    val right = (normRect.right * bitmap.width).roundToInt().coerceIn(left + 1, bitmap.width)
                    val bottom = (normRect.bottom * bitmap.height).roundToInt().coerceIn(top + 1, bitmap.height)
                    val cropW = (right - left).coerceAtLeast(1)
                    val cropH = (bottom - top).coerceAtLeast(1)

                    val cropped = Bitmap.createBitmap(bitmap, left, top, cropW, cropH)
                    val outDir = File(cacheDir, ScreenCaptureService.OCR_CACHE_DIR).apply { mkdirs() }
                    val outFile = File(outDir, ScreenCaptureService.CROP_FILE_NAME)
                    FileOutputStream(outFile).use { fos ->
                        cropped.compress(Bitmap.CompressFormat.JPEG, 95, fos)
                    }
                    if (cropped !== bitmap) {
                        cropped.recycle()
                    }
                    outFile
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to crop screenshot", e)
                    null
                }
            }

            if (croppedFile == null) {
                isCropping = false
                Toast.makeText(
                    this@ScreenCropActivity,
                    getString(R.string.screen_crop_error),
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }

            try {
                val authority = "$packageName.positionocr.fileprovider"
                val uri = FileProvider.getUriForFile(this@ScreenCropActivity, authority, croppedFile)
                val ocrIntent = Intent(this@ScreenCropActivity, PositionOcrActivity::class.java).apply {
                    data = uri
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                ocrLauncher.launch(ocrIntent)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    overrideActivityTransition(
                        OVERRIDE_TRANSITION_OPEN,
                        R.anim.slide_in_right,
                        R.anim.slide_out_left
                    )
                } else {
                    @Suppress("DEPRECATION")
                    overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to open PositionOcrActivity", e)
                isCropping = false
                Toast.makeText(
                    this@ScreenCropActivity,
                    getString(R.string.screen_crop_error),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun reopenMainAndFinish() {
        FloatingWindowService.show(applicationContext, animateFromOrigin = true)
        finish()
    }

    override fun onDestroy() {
        capturedBitmap = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ScreenCropActivity"
    }
}

/** Normalized rectangle in [0f, 1f] coordinates relative to the captured bitmap. */
private data class NormRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

private enum class DragMode {
    NONE,
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_RIGHT,
    BOTTOM_LEFT,
    MOVE,
    DRAW_NEW
}

@Composable
private fun ScreenCropSelectorScreen(
    bitmap: Bitmap,
    isBusy: Boolean,
    onCancel: () -> Unit,
    onConfirmCrop: (NormRect) -> Unit
) {
    val theme = LocalAppTheme.current
    val density = LocalDensity.current
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val bmpAspect = bitmap.width.toFloat() / bitmap.height.toFloat().coerceAtLeast(1f)

    // Default centered square covering ~80% of the shorter bitmap side.
    val initialRect = remember(bitmap.width, bitmap.height) {
        val side = minOf(bitmap.width, bitmap.height) * 0.80f
        val nw = (side / bitmap.width).coerceIn(0.2f, 1f)
        val nh = (side / bitmap.height).coerceIn(0.2f, 1f)
        NormRect(
            left = (1f - nw) / 2f,
            top = (1f - nh) / 2f,
            right = (1f + nw) / 2f,
            bottom = (1f + nh) / 2f
        )
    }

    var selection by remember(bitmap) { mutableStateOf(initialRect) }
    val dimPath = remember { Path().apply { fillType = PathFillType.EvenOdd } }
    val handleRadiusPx = with(density) { 26.dp.toPx() }
    val minSizePx = with(density) { 48.dp.toPx() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E0D0C))
    ) {
        // Full edge-to-edge captured screenshot + interactive selection box
        Image(
            bitmap = imageBitmap,
            contentDescription = stringResource(R.string.screen_crop_image_cd),
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )

        val accent = theme.accent
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(bmpAspect, handleRadiusPx, minSizePx) {
                    var dragMode = DragMode.NONE
                    var dragAnchor = Offset.Zero
                    var startRect = Rect.Zero
                    var imgW = 1f
                    var imgH = 1f
                    var imgLeft = 0f
                    var imgTop = 0f

                    fun refreshImageBounds() {
                        val containerW = size.width.toFloat()
                        val containerH = size.height.toFloat()
                        val containerAspect = containerW / containerH.coerceAtLeast(1f)
                        if (bmpAspect > containerAspect) {
                            imgW = containerW
                            imgH = containerW / bmpAspect
                        } else {
                            imgW = containerH * bmpAspect
                            imgH = containerH
                        }
                        imgLeft = (containerW - imgW) / 2f
                        imgTop = (containerH - imgH) / 2f
                    }

                    fun normToPx(r: NormRect): Rect = Rect(
                        left = imgLeft + r.left * imgW,
                        top = imgTop + r.top * imgH,
                        right = imgLeft + r.right * imgW,
                        bottom = imgTop + r.bottom * imgH
                    )

                    fun pxToNorm(left: Float, top: Float, right: Float, bottom: Float): NormRect {
                        val l = ((left - imgLeft) / imgW).coerceIn(0f, 1f)
                        val t = ((top - imgTop) / imgH).coerceIn(0f, 1f)
                        val r = ((right - imgLeft) / imgW).coerceIn(0f, 1f)
                        val b = ((bottom - imgTop) / imgH).coerceIn(0f, 1f)
                        return NormRect(
                            left = minOf(l, r),
                            top = minOf(t, b),
                            right = maxOf(l, r),
                            bottom = maxOf(t, b)
                        )
                    }

                    detectDragGestures(
                        onDragStart = { pos ->
                            refreshImageBounds()
                            startRect = normToPx(selection)
                            val dTL = hypot(pos.x - startRect.left, pos.y - startRect.top)
                            val dTR = hypot(pos.x - startRect.right, pos.y - startRect.top)
                            val dBR = hypot(pos.x - startRect.right, pos.y - startRect.bottom)
                            val dBL = hypot(pos.x - startRect.left, pos.y - startRect.bottom)
                            val minDist = minOf(dTL, dTR, dBR, dBL)

                            dragAnchor = pos
                            dragMode = when {
                                minDist <= handleRadiusPx -> when (minDist) {
                                    dTL -> DragMode.TOP_LEFT
                                    dTR -> DragMode.TOP_RIGHT
                                    dBR -> DragMode.BOTTOM_RIGHT
                                    else -> DragMode.BOTTOM_LEFT
                                }
                                startRect.contains(pos) -> DragMode.MOVE
                                else -> DragMode.DRAW_NEW
                            }
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val pos = change.position
                            val maxRight = imgLeft + imgW
                            val maxBottom = imgTop + imgH
                            val cx = pos.x.coerceIn(imgLeft, maxRight)
                            val cy = pos.y.coerceIn(imgTop, maxBottom)

                            val updated = when (dragMode) {
                                DragMode.TOP_LEFT -> Rect(
                                    left = cx.coerceAtMost(startRect.right - minSizePx),
                                    top = cy.coerceAtMost(startRect.bottom - minSizePx),
                                    right = startRect.right,
                                    bottom = startRect.bottom
                                )
                                DragMode.TOP_RIGHT -> Rect(
                                    left = startRect.left,
                                    top = cy.coerceAtMost(startRect.bottom - minSizePx),
                                    right = cx.coerceAtLeast(startRect.left + minSizePx),
                                    bottom = startRect.bottom
                                )
                                DragMode.BOTTOM_RIGHT -> Rect(
                                    left = startRect.left,
                                    top = startRect.top,
                                    right = cx.coerceAtLeast(startRect.left + minSizePx),
                                    bottom = cy.coerceAtLeast(startRect.top + minSizePx)
                                )
                                DragMode.BOTTOM_LEFT -> Rect(
                                    left = cx.coerceAtMost(startRect.right - minSizePx),
                                    top = startRect.top,
                                    right = startRect.right,
                                    bottom = cy.coerceAtLeast(startRect.top + minSizePx)
                                )
                                DragMode.MOVE -> {
                                    val dx = pos.x - dragAnchor.x
                                    val dy = pos.y - dragAnchor.y
                                    val w = startRect.width
                                    val h = startRect.height
                                    val nl = (startRect.left + dx).coerceIn(imgLeft, maxRight - w)
                                    val nt = (startRect.top + dy).coerceIn(imgTop, maxBottom - h)
                                    Rect(nl, nt, nl + w, nt + h)
                                }
                                DragMode.DRAW_NEW -> {
                                    val ax = dragAnchor.x.coerceIn(imgLeft, maxRight)
                                    val ay = dragAnchor.y.coerceIn(imgTop, maxBottom)
                                    val l = minOf(ax, cx)
                                    val t = minOf(ay, cy)
                                    val r = maxOf(ax, cx)
                                    val b = maxOf(ay, cy)
                                    if (r - l < minSizePx || b - t < minSizePx) {
                                        return@detectDragGestures
                                    }
                                    Rect(l, t, r, b)
                                }
                                DragMode.NONE -> startRect
                            }
                            selection = pxToNorm(updated.left, updated.top, updated.right, updated.bottom)
                        },
                        onDragEnd = { dragMode = DragMode.NONE },
                        onDragCancel = { dragMode = DragMode.NONE }
                    )
                }
                .drawWithCache {
                    val containerW = size.width
                    val containerH = size.height
                    val containerAspect = containerW / containerH.coerceAtLeast(1f)
                    val imgW = if (bmpAspect > containerAspect) containerW else containerH * bmpAspect
                    val imgH = if (bmpAspect > containerAspect) containerW / bmpAspect else containerH
                    val imgLeft = (containerW - imgW) / 2f
                    val imgTop = (containerH - imgH) / 2f
                    val imgRect = Rect(imgLeft, imgTop, imgLeft + imgW, imgTop + imgH)
                    val gridStroke = 1.dp.toPx()
                    val borderStroke = 2.dp.toPx()
                    val maxHandleLen = 18.dp.toPx()
                    val handleStroke = 4.dp.toPx()
                    onDrawBehind {
                        val current = selection
                        val rect = Rect(
                            left = imgLeft + current.left * imgW,
                            top = imgTop + current.top * imgH,
                            right = imgLeft + current.right * imgW,
                            bottom = imgTop + current.bottom * imgH
                        )

                        // Dim everything outside the selection box using even-odd fill.
                        dimPath.rewind()
                        dimPath.fillType = PathFillType.EvenOdd
                        dimPath.addRect(imgRect)
                        dimPath.addRect(rect)
                        drawPath(dimPath, color = Color(0x99000000))

                        // Subtle 8x8 alignment grid inside the box to help align chessboard ranks/files.
                        val gridColor = Color(0x55FFFFFF)
                        for (i in 1 until 8) {
                            val fx = rect.left + rect.width * (i / 8f)
                            val fy = rect.top + rect.height * (i / 8f)
                            drawLine(
                                color = gridColor,
                                start = Offset(fx, rect.top),
                                end = Offset(fx, rect.bottom),
                                strokeWidth = gridStroke
                            )
                            drawLine(
                                color = gridColor,
                                start = Offset(rect.left, fy),
                                end = Offset(rect.right, fy),
                                strokeWidth = gridStroke
                            )
                        }

                        // Selection border
                        drawRect(
                            color = accent,
                            topLeft = Offset(rect.left, rect.top),
                            size = Size(rect.width, rect.height),
                            style = Stroke(width = borderStroke)
                        )

                        // Prominent L-shaped corner handles
                        val handleLen = maxHandleLen.coerceAtMost(minOf(rect.width, rect.height) * 0.35f)
                        drawLine(accent, Offset(rect.left, rect.top), Offset(rect.left + handleLen, rect.top), handleStroke)
                        drawLine(accent, Offset(rect.left, rect.top), Offset(rect.left, rect.top + handleLen), handleStroke)
                        drawLine(accent, Offset(rect.right, rect.top), Offset(rect.right - handleLen, rect.top), handleStroke)
                        drawLine(accent, Offset(rect.right, rect.top), Offset(rect.right, rect.top + handleLen), handleStroke)
                        drawLine(accent, Offset(rect.right, rect.bottom), Offset(rect.right - handleLen, rect.bottom), handleStroke)
                        drawLine(accent, Offset(rect.right, rect.bottom), Offset(rect.right, rect.bottom - handleLen), handleStroke)
                        drawLine(accent, Offset(rect.left, rect.bottom), Offset(rect.left + handleLen, rect.bottom), handleStroke)
                        drawLine(accent, Offset(rect.left, rect.bottom), Offset(rect.left, rect.bottom - handleLen), handleStroke)
                    }
                }
        )

        // Floating top hint strip overlaid on top of the full-screen screenshot
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.screen_crop_hint),
                color = Color(0xFFEEEEEE),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xCC181613))
                    .border(1.dp, Color(0x66FFFFFF), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            )
        }

        // Floating bottom controls overlaid on top of the full-screen screenshot
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xD9181613))
                .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(12.dp))
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CropActionButton(
                label = stringResource(R.string.common_cancel),
                background = Color(0xFF2E2A25),
                textColor = Color(0xFFEEEEEE),
                enabled = !isBusy,
                onClick = onCancel
            )
            CropActionButton(
                label = stringResource(R.string.screen_crop_square),
                background = Color(0xFF2E2A25),
                textColor = Color(0xFFEEEEEE),
                enabled = !isBusy,
                onClick = {
                    val cur = selection
                    val pxW = (cur.right - cur.left) * bitmap.width
                    val pxH = (cur.bottom - cur.top) * bitmap.height
                    val side = minOf(maxOf(pxW, pxH), minOf(bitmap.width, bitmap.height).toFloat())
                    val cx = ((cur.left + cur.right) / 2f) * bitmap.width
                    val cy = ((cur.top + cur.bottom) / 2f) * bitmap.height
                    val left = (cx - side / 2f).coerceIn(0f, bitmap.width - side)
                    val top = (cy - side / 2f).coerceIn(0f, bitmap.height - side)
                    selection = NormRect(
                        left = left / bitmap.width,
                        top = top / bitmap.height,
                        right = (left + side) / bitmap.width,
                        bottom = (top + side) / bitmap.height
                    )
                }
            )
            CropActionButton(
                label = stringResource(R.string.screen_crop_full),
                background = Color(0xFF2E2A25),
                textColor = Color(0xFFEEEEEE),
                enabled = !isBusy,
                onClick = {
                    selection = NormRect(0f, 0f, 1f, 1f)
                }
            )
            CropActionButton(
                label = stringResource(R.string.screen_crop_scan),
                background = theme.accent,
                textColor = theme.onAccent,
                bold = true,
                enabled = !isBusy,
                modifier = Modifier.weight(1f),
                onClick = { onConfirmCrop(selection) }
            )
        }
    }
}

@Composable
private fun CropActionButton(
    label: String,
    background: Color,
    textColor: Color,
    bold: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (enabled) background else background.copy(alpha = 0.4f))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 13.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}
