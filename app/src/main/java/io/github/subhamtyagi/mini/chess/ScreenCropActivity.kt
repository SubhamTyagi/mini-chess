package io.github.subhamtyagi.mini.chess

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
 * Captures the current screen once via [ScreenCaptureService], lets the user drag/resize
 * a selection box over the chessboard, crops the image, and forwards it to [PositionOcrActivity].
 */
class ScreenCropActivity : AppCompatActivity() {

    private lateinit var boardSettings: BoardSettings
    private var capturedBitmap by mutableStateOf<Bitmap?>(null)
    private var captureFile: File? = null
    private var isCapturing by mutableStateOf(true)
    private var isCropping by mutableStateOf(false)

    private val captureResultCallback: (Result<File>) -> Unit = { result ->
        result.onSuccess { file ->
            captureFile = file
            lifecycleScope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    BitmapFactory.decodeFile(file.absolutePath)
                }
                if (bmp == null) {
                    Toast.makeText(
                        this@ScreenCropActivity,
                        getString(R.string.screen_capture_error),
                        Toast.LENGTH_SHORT
                    ).show()
                    cancelAndFinish()
                } else {
                    capturedBitmap = bmp
                    isCapturing = false
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "Screen capture failed", err)
            Toast.makeText(
                this@ScreenCropActivity,
                getString(R.string.screen_capture_error),
                Toast.LENGTH_SHORT
            ).show()
            cancelAndFinish()
        }
    }

    private val mediaProjectionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == RESULT_OK && data != null) {
                ScreenCaptureBridge.onCaptureResult = captureResultCallback
                ScreenCaptureService.start(this, result.resultCode, data)
            } else {
                cancelAndFinish()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        boardSettings = BoardSettings(this)

        setContent {
            ChessAnalysisMiniTheme(appTheme = boardSettings.appTheme) {
                val bmp = capturedBitmap
                if (!isCapturing && bmp != null) {
                    ScreenCropSelectorScreen(
                        bitmap = bmp,
                        isBusy = isCropping,
                        onCancel = { cancelAndFinish() },
                        onConfirmCrop = { normRect -> cropAndOpenOcr(bmp, normRect) }
                    )
                }
            }
        }

        if (savedInstanceState == null) {
            requestScreenCapture()
        }
    }

    private fun requestScreenCapture() {
        try {
            val projectionManager =
                getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjectionLauncher.launch(projectionManager.createScreenCaptureIntent())
        } catch (e: Exception) {
            Log.e(TAG, "Could not launch screen capture consent", e)
            Toast.makeText(this, getString(R.string.screen_capture_error), Toast.LENGTH_SHORT).show()
            cancelAndFinish()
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
                    captureFile?.delete()
                    captureFile = null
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
                    addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT)
                }
                startActivity(ocrIntent)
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
                finish()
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

    private fun cancelAndFinish() {
        setResult(RESULT_CANCELED)
        finish()
    }

    override fun onDestroy() {
        if (ScreenCaptureBridge.onCaptureResult === captureResultCallback) {
            ScreenCaptureBridge.onCaptureResult = null
        }
        captureFile?.delete()
        captureFile = null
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
    val currentSelection by rememberUpdatedState(selection)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E0D0C))
            .systemBarsPadding()
    ) {
        // Top hint strip
        Box(
            modifier = Modifier
                .fillMaxWidth()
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
                    .background(Color(0xCC23201C))
                    .border(1.dp, Color(0xFF3E3A34), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            )
        }

        // Captured screenshot + interactive selection box
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 8.dp)
        ) {
            val containerW = with(density) { maxWidth.toPx() }
            val containerH = with(density) { maxHeight.toPx() }
            val handleRadiusPx = with(density) { 26.dp.toPx() }
            val minSizePx = with(density) { 48.dp.toPx() }

            val containerAspect = containerW / containerH.coerceAtLeast(1f)
            val (imgW, imgH) = if (bmpAspect > containerAspect) {
                containerW to (containerW / bmpAspect)
            } else {
                (containerH * bmpAspect) to containerH
            }
            val imgLeft = (containerW - imgW) / 2f
            val imgTop = (containerH - imgH) / 2f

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

            Image(
                bitmap = imageBitmap,
                contentDescription = stringResource(R.string.screen_crop_image_cd),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(imgLeft, imgTop, imgW, imgH) {
                        var dragMode = DragMode.NONE
                        var dragAnchor = Offset.Zero
                        var startRect = Rect.Zero

                        detectDragGestures(
                            onDragStart = { pos ->
                                startRect = normToPx(currentSelection)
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
            ) {
                val rect = normToPx(selection)
                val accent = theme.accent

                // Dim everything outside the selection box using even-odd fill.
                val dimPath = Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(Rect(imgLeft, imgTop, imgLeft + imgW, imgTop + imgH))
                    addRect(rect)
                }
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
                        strokeWidth = 1.dp.toPx()
                    )
                    drawLine(
                        color = gridColor,
                        start = Offset(rect.left, fy),
                        end = Offset(rect.right, fy),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                // Selection border
                drawRect(
                    color = accent,
                    topLeft = Offset(rect.left, rect.top),
                    size = Size(rect.width, rect.height),
                    style = Stroke(width = 2.dp.toPx())
                )

                // Prominent L-shaped corner handles
                val handleLen = 18.dp.toPx().coerceAtMost(minOf(rect.width, rect.height) * 0.35f)
                val handleStroke = 4.dp.toPx()
                val corners = listOf(
                    Triple(Offset(rect.left, rect.top), Offset(rect.left + handleLen, rect.top), Offset(rect.left, rect.top + handleLen)),
                    Triple(Offset(rect.right, rect.top), Offset(rect.right - handleLen, rect.top), Offset(rect.right, rect.top + handleLen)),
                    Triple(Offset(rect.right, rect.bottom), Offset(rect.right - handleLen, rect.bottom), Offset(rect.right, rect.bottom - handleLen)),
                    Triple(Offset(rect.left, rect.bottom), Offset(rect.left + handleLen, rect.bottom), Offset(rect.left, rect.bottom - handleLen))
                )
                corners.forEach { (origin, endH, endV) ->
                    drawLine(color = accent, start = origin, end = endH, strokeWidth = handleStroke)
                    drawLine(color = accent, start = origin, end = endV, strokeWidth = handleStroke)
                }
            }
        }

        // Bottom controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF181613))
                .padding(horizontal = 12.dp, vertical = 10.dp),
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
