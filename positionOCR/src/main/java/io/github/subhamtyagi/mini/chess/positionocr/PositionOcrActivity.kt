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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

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
            if (uri != null) loadImageFromUri(uri)
        }

    private val cameraLauncher =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
            val uri = pendingCameraUri
            if (success && uri != null) loadImageFromUri(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fenRecognizer = FenFromImage(applicationContext)
        intent?.data?.let { loadImageFromUri(it) }

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = OcrAccentCyan,
                    onPrimary = Color.Black,
                    background = OcrBgColor,
                    surface = OcrSurfaceColor,
                    onBackground = OcrTextPrimary,
                    onSurface = OcrTextPrimary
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
                    onTakePhoto = ::launchCamera,
                    onChangeMode = { mode ->
                        detectionMode = mode
                        sourceBitmap?.let { runOcr(it, mode) }
                    },
                    onCornersChanged = { corners = it },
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
                    onUseFen = ::returnFenResult,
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
            val uri = FileProvider.getUriForFile(this, "$packageName.positionocr.fileprovider", photoFile)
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
        runOcrTask(fallbackCorners = defaultCorners(bitmap)) {
            fenRecognizer.predictFen(bitmap, mode)
        }
    }

    private fun runOcrWithCorners(bitmap: Bitmap, adjustedCorners: List<Point2D>) {
        runOcrTask(fallbackCorners = adjustedCorners) {
            fenRecognizer.predictFenFromCorners(bitmap, adjustedCorners)
        }
    }

    private fun runOcrTask(
        fallbackCorners: List<Point2D>,
        block: suspend () -> FenPredictionResult
    ) {
        ocrJob?.cancel()
        isProcessing = true
        errorMessage = null
        ocrJob = lifecycleScope.launch {
            val result = block()
            isProcessing = false
            warpedBoard = result.warpedBoard
            corners = result.corners ?: fallbackCorners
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
