package io.github.subhamtyagi.mini.chess.positionocr

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.hypot

/**
 * Activity providing the chessboard image-scanning flow inside the `:positionOCR` module.
 *
 * Detects the board corners (corner or contour mode), warps the board to a square RGB image,
 * classifies all 64 squares with TensorFlow Lite, auto-detects White vs Black perspective,
 * and returns the resulting FEN via [EXTRA_FEN] and [EXTRA_BLACK_AT_BOTTOM].
 */
class PositionOcrActivity : AppCompatActivity() {

    private lateinit var fenRecognizer: FenFromImage

    private var sourceBitmap by mutableStateOf<Bitmap?>(null)
    private var warpedBoard by mutableStateOf<Bitmap?>(null)
    private var corners by mutableStateOf<List<Point2D>?>(null)
    private var detectionMode by mutableStateOf(DetectionMode.CORNERS)
    private var fenBoard by mutableStateOf("")
    private var whiteToMove by mutableStateOf(true)
    private var blackAtBottom by mutableStateOf(false)
    private var isProcessing by mutableStateOf(false)
    private var errorMessage by mutableStateOf<String?>(null)

    private var pendingCameraUri: Uri? = null
    private var loadJob: Job? = null
    private var ocrJob: Job? = null

    private val galleryLauncher =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) {
                loadImageFromUri(uri)
            }
        }

    private val cameraLauncher =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
            val uri = pendingCameraUri
            if (success && uri != null) {
                loadImageFromUri(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fenRecognizer = FenFromImage(applicationContext)

        val initialUri = intent?.data
        if (initialUri != null) {
            loadImageFromUri(initialUri)
        }

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = AccentCyan,
                    onPrimary = Color.Black,
                    background = BgColor,
                    surface = SurfaceColor,
                    onBackground = TextPrimary,
                    onSurface = TextPrimary
                )
            ) {
                PositionOcrScreen(
                    sourceBitmap = sourceBitmap,
                    warpedBoard = warpedBoard,
                    corners = corners,
                    detectionMode = detectionMode,
                    fenBoard = fenBoard,
                    whiteToMove = whiteToMove,
                    blackAtBottom = blackAtBottom,
                    isProcessing = isProcessing,
                    errorMessage = errorMessage,
                    onPickGallery = {
                        galleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onTakePhoto = { launchCamera() },
                    onChangeMode = { mode ->
                        detectionMode = mode
                        sourceBitmap?.let { runOcr(it, mode) }
                    },
                    onCornersChanged = { updated ->
                        corners = updated
                    },
                    onReRunWithCorners = {
                        val bmp = sourceBitmap ?: return@PositionOcrScreen
                        val pts = corners ?: return@PositionOcrScreen
                        runOcrWithCorners(bmp, pts)
                    },
                    onFenChanged = { fenBoard = it },
                    onSideChanged = { whiteToMove = it },
                    onBoardFacingChanged = { wantBlackAtBottom ->
                        if (wantBlackAtBottom != blackAtBottom) {
                            blackAtBottom = wantBlackAtBottom
                            if (fenBoard.isNotBlank()) {
                                fenBoard = FenFromImage.rotateFen180(fenBoard)
                            }
                        }
                    },
                    onUseFen = { returnFenResult() },
                    onBack = {
                        setResult(RESULT_CANCELED)
                        finish()
                    }
                )
            }
        }
    }

    private fun launchCamera() {
        try {
            val cacheDir = File(cacheDir, "ocr_images").apply { mkdirs() }
            val photoFile = File(cacheDir, "board_capture.jpg")
            val authority = "$packageName.positionocr.fileprovider"
            val uri = FileProvider.getUriForFile(this, authority, photoFile)
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        } catch (e: Exception) {
            OcrLogger.e("Failed to launch camera", e)
            Toast.makeText(this, getString(R.string.ocr_error_open_camera, e.message ?: ""), Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadImageFromUri(uri: Uri) {
        loadJob?.cancel()
        ocrJob?.cancel()
        isProcessing = true
        errorMessage = null
        loadJob = lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                FenFromImage.decodeBitmap(this@PositionOcrActivity, uri, maxDimension = 1600)
            }
            if (bitmap == null) {
                isProcessing = false
                errorMessage = getString(R.string.ocr_error_load_image)
                return@launch
            }
            sourceBitmap = bitmap
            runOcr(bitmap, detectionMode)
        }
    }

    private fun runOcr(bitmap: Bitmap, mode: DetectionMode) {
        ocrJob?.cancel()
        isProcessing = true
        errorMessage = null
        ocrJob = lifecycleScope.launch {
            val result = fenRecognizer.predictFen(bitmap, mode)
            isProcessing = false
            warpedBoard = result.warpedBoard
            corners = result.corners ?: defaultCorners(bitmap)
            if (result.error != null) {
                errorMessage = result.error
            } else {
                errorMessage = null
                blackAtBottom = result.isBlackPerspective
                fenBoard = result.fenBoard.orEmpty()
            }
        }
    }

    private fun runOcrWithCorners(bitmap: Bitmap, adjustedCorners: List<Point2D>) {
        ocrJob?.cancel()
        isProcessing = true
        errorMessage = null
        ocrJob = lifecycleScope.launch {
            val result = fenRecognizer.predictFenFromCorners(bitmap, adjustedCorners)
            isProcessing = false
            warpedBoard = result.warpedBoard
            corners = result.corners ?: adjustedCorners
            if (result.error != null) {
                errorMessage = result.error
            } else {
                errorMessage = null
                blackAtBottom = result.isBlackPerspective
                fenBoard = result.fenBoard.orEmpty()
            }
        }
    }

    private fun defaultCorners(bitmap: Bitmap): List<Point2D> {
        val marginX = bitmap.width * 0.08f
        val marginY = bitmap.height * 0.08f
        return listOf(
            Point2D(marginX, marginY),
            Point2D(bitmap.width - marginX, marginY),
            Point2D(bitmap.width - marginX, bitmap.height - marginY),
            Point2D(marginX, bitmap.height - marginY)
        )
    }

    private fun returnFenResult() {
        val placement = fenBoard.trim()
        if (placement.isEmpty()) {
            errorMessage = getString(R.string.ocr_error_no_fen)
            return
        }
        val fullFen = FenFromImage.toFullFen(placement, whiteToMove)
        // Persist in app-private handoff prefs so MainActivity always receives the scanned FEN
        // and orientation, even if Android drops the ActivityResult or recreates MainActivity.
        applicationContext.getSharedPreferences(HANDOFF_PREFS, MODE_PRIVATE)
            .edit()
            .putString(KEY_PENDING_FEN, fullFen)
            .putBoolean(KEY_PENDING_BLACK_AT_BOTTOM, blackAtBottom)
            .commit()
        setResult(
            RESULT_OK,
            Intent()
                .putExtra(EXTRA_FEN, fullFen)
                .putExtra(EXTRA_BLACK_AT_BOTTOM, blackAtBottom)
        )
        finish()
    }

    override fun onDestroy() {
        fenRecognizer.close()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_FEN = "EXTRA_OCR_FEN"
        const val EXTRA_BLACK_AT_BOTTOM = "EXTRA_OCR_BLACK_AT_BOTTOM"
        const val HANDOFF_PREFS = "mini_chess_ocr_handoff"
        const val KEY_PENDING_FEN = "pending_fen"
        const val KEY_PENDING_BLACK_AT_BOTTOM = "pending_black_at_bottom"
    }
}

private val BgColor = Color(0xFF181613)
private val SurfaceColor = Color(0xFF23201C)
private val CardColor = Color(0xFF2E2A25)
private val BorderColor = Color(0xFF3E3A34)
private val AccentCyan = Color(0xFF00B8D4)
private val TextPrimary = Color(0xFFEEEEEE)
private val TextMuted = Color(0xFF9E9890)
private val ErrorRed = Color(0xFFFF6B6B)

@Composable
private fun PositionOcrScreen(
    sourceBitmap: Bitmap?,
    warpedBoard: Bitmap?,
    corners: List<Point2D>?,
    detectionMode: DetectionMode,
    fenBoard: String,
    whiteToMove: Boolean,
    blackAtBottom: Boolean,
    isProcessing: Boolean,
    errorMessage: String?,
    onPickGallery: () -> Unit,
    onTakePhoto: () -> Unit,
    onChangeMode: (DetectionMode) -> Unit,
    onCornersChanged: (List<Point2D>) -> Unit,
    onReRunWithCorners: () -> Unit,
    onFenChanged: (String) -> Unit,
    onSideChanged: (Boolean) -> Unit,
    onBoardFacingChanged: (Boolean) -> Unit,
    onUseFen: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgColor)
            .systemBarsPadding()
    ) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .background(SurfaceColor)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "←",
                color = TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onBack() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
            Text(
                text = stringResource(R.string.ocr_title),
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (isProcessing) {
                CircularProgressIndicator(
                    color = AccentCyan,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Scrollable content
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Source selection actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OcrButton(
                    label = stringResource(R.string.ocr_choose_image),
                    primary = sourceBitmap == null,
                    onClick = onPickGallery,
                    modifier = Modifier.weight(1f)
                )
                OcrButton(
                    label = stringResource(R.string.ocr_take_photo),
                    primary = false,
                    onClick = onTakePhoto,
                    modifier = Modifier.weight(1f)
                )
            }

            // Detection mode row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.ocr_mode_label),
                    color = TextMuted,
                    fontSize = 11.sp
                )
                DetectionMode.entries.forEach { mode ->
                    OcrChip(
                        label = stringResource(
                            if (mode == DetectionMode.CORNERS) R.string.ocr_mode_corners else R.string.ocr_mode_contour
                        ),
                        active = detectionMode == mode,
                        onClick = { onChangeMode(mode) }
                    )
                }
            }

            errorMessage?.let { msg ->
                Text(
                    text = msg,
                    color = ErrorRed,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0x33FF6B6B))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            if (sourceBitmap == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(SurfaceColor)
                        .border(1.dp, BorderColor, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.ocr_empty_hint),
                        color = TextMuted,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.ocr_drag_corners_hint),
                    color = TextMuted,
                    fontSize = 11.sp
                )

                CornerAdjustableImage(
                    bitmap = sourceBitmap,
                    corners = corners,
                    onCornersChanged = onCornersChanged,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(SurfaceColor)
                        .border(1.dp, BorderColor, RoundedCornerShape(8.dp))
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    OcrChip(
                        label = stringResource(R.string.ocr_scan_again),
                        active = true,
                        onClick = onReRunWithCorners
                    )
                }

                // Side-by-side cropped board + detected board preview
                if (warpedBoard != null || fenBoard.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.ocr_cropped_board),
                                color = TextMuted,
                                fontSize = 11.sp
                            )
                            if (warpedBoard != null) {
                                Image(
                                    bitmap = warpedBoard.asImageBitmap(),
                                    contentDescription = stringResource(R.string.ocr_cropped_board_cd),
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .border(1.dp, BorderColor, RoundedCornerShape(6.dp))
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.ocr_detected_board),
                                color = TextMuted,
                                fontSize = 11.sp
                            )
                            OcrChessboardPreview(
                                fen = fenBoard.ifBlank { "8/8/8/8/8/8/8/8" },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                // Editable FEN + side to move
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(SurfaceColor)
                        .border(1.dp, BorderColor, RoundedCornerShape(8.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.ocr_detected_fen_label),
                        color = TextMuted,
                        fontSize = 11.sp
                    )
                    BasicTextField(
                        value = fenBoard,
                        onValueChange = onFenChanged,
                        textStyle = TextStyle(
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        ),
                        cursorBrush = SolidColor(AccentCyan),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(BgColor)
                            .border(1.dp, BorderColor, RoundedCornerShape(6.dp))
                            .padding(8.dp)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.ocr_side_to_move),
                            color = TextMuted,
                            fontSize = 11.sp
                        )
                        OcrChip(
                            label = stringResource(R.string.ocr_white),
                            active = whiteToMove,
                            onClick = { onSideChanged(true) }
                        )
                        OcrChip(
                            label = stringResource(R.string.ocr_black),
                            active = !whiteToMove,
                            onClick = { onSideChanged(false) }
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.ocr_image_bottom),
                            color = TextMuted,
                            fontSize = 11.sp
                        )
                        OcrChip(
                            label = stringResource(R.string.ocr_white),
                            active = !blackAtBottom,
                            onClick = { onBoardFacingChanged(false) }
                        )
                        OcrChip(
                            label = stringResource(R.string.ocr_black_rotated),
                            active = blackAtBottom,
                            onClick = { onBoardFacingChanged(true) }
                        )
                    }
                    if (blackAtBottom) {
                        Text(
                            text = stringResource(R.string.ocr_rotated_hint),
                            color = AccentCyan,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }

        // Bottom commit bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceColor)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OcrButton(
                label = stringResource(R.string.ocr_cancel),
                primary = false,
                onClick = onBack,
                modifier = Modifier.weight(1f)
            )
            OcrButton(
                label = stringResource(R.string.ocr_use_fen),
                primary = true,
                enabled = fenBoard.isNotBlank() && !isProcessing,
                onClick = onUseFen,
                modifier = Modifier.weight(1.5f)
            )
        }
    }
}

@Composable
private fun CornerAdjustableImage(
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

        // Compute displayed rect matching ContentScale.Fit
        val fitScale = minOf(boxWidthPx / bitmap.width, boxHeightPx / bitmap.height)
        val drawW = bitmap.width * fitScale
        val drawH = bitmap.height * fitScale
        val offsetX = (boxWidthPx - drawW) / 2f
        val offsetY = (boxHeightPx - drawH) / 2f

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
                                var bestIdx: Int? = null
                                var bestDist = handleTouchRadiusPx
                                pts.forEachIndexed { idx, pt ->
                                    val sx = offsetX + pt.x * fitScale
                                    val sy = offsetY + pt.y * fitScale
                                    val d = hypot(pos.x - sx, pos.y - sy)
                                    if (d <= bestDist) {
                                        bestDist = d
                                        bestIdx = idx
                                    }
                                }
                                draggingIdx = bestIdx
                            },
                            onDragEnd = { draggingIdx = null },
                            onDragCancel = { draggingIdx = null },
                            onDrag = { change, dragAmount ->
                                val idx = draggingIdx ?: return@detectDragGestures
                                val pts = currentCorners ?: return@detectDragGestures
                                if (idx !in pts.indices) return@detectDragGestures
                                change.consume()
                                val current = pts[idx]
                                val nx = (current.x + dragAmount.x / fitScale)
                                    .coerceIn(0f, bitmap.width.toFloat())
                                val ny = (current.y + dragAmount.y / fitScale)
                                    .coerceIn(0f, bitmap.height.toFloat())
                                val next = pts.toMutableList()
                                next[idx] = Point2D(nx, ny)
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
                        color = if (draggingIdx == idx) AccentCyan else Color(0xFFFF5252),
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

@Composable
private fun OcrButton(
    label: String,
    primary: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = when {
        !enabled -> CardColor.copy(alpha = 0.45f)
        primary -> AccentCyan
        else -> CardColor
    }
    val fg = when {
        !enabled -> TextMuted
        primary -> Color.Black
        else -> TextPrimary
    }
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, if (primary && enabled) AccentCyan else BorderColor, RoundedCornerShape(8.dp))
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun OcrChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Text(
        text = label,
        color = if (active) Color.Black else TextPrimary,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(if (active) AccentCyan else CardColor)
            .border(1.dp, if (active) AccentCyan else BorderColor, RoundedCornerShape(5.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 5.dp)
    )
}
