package io.github.subhamtyagi.mini.chess.positionocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter
import java.io.Closeable
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * Corner detection strategy used before perspective warping and TFLite classification.
 */
enum class DetectionMode(val label: String) {
    /** Shi-Tomasi `goodFeaturesToTrack` extreme corners. */
    CORNERS("Corners"),

    /** Largest convex square contour. */
    CONTOUR("Contour")
}

/**
 * Result returned by [FenFromImage].
 *
 * [fenBoard] contains only the piece-placement field (e.g. `rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR`).
 * Use [FenFromImage.toFullFen] to append side to move and default castling/en-passant fields.
 */
data class FenPredictionResult(
    val fenBoard: String?,
    val pieces: List<String> = emptyList(),
    val confidences: FloatArray = FloatArray(0),
    val corners: List<Point2D>? = null,
    val warpedBoard: Bitmap? = null,
    val isBlackPerspective: Boolean = false,
    val error: String? = null
)

/**
 * Chessboard position recognizer backed by TensorFlow Lite.
 *
 * Uses `chess_piece_recognition_model.tflite` (`[1, 80, 80, 3]` FLOAT32 RGB input normalized
 * to `0.0..1.0`, `[1, 13]` FLOAT32 output across
 * `['b', 'k', 'n', 'p', 'q', 'r', 'B', 'K', 'N', 'P', 'Q', 'R', '1']`).
 */
class FenFromImage(
    private val context: Context,
    private val modelAssetPath: String = DEFAULT_MODEL_ASSET
) : Closeable {

    private val interpreterLock = Any()
    private var interpreter: Interpreter? = null
    private var inputSize: Int = DEFAULT_INPUT_SIZE
    private var inputChannels: Int = DEFAULT_INPUT_CHANNELS
    private var inputBuffer: ByteBuffer? = null
    private val outputBuffer = Array(1) { FloatArray(LABELS.size) }

    /**
     * Predicts the board FEN from encoded image bytes on a background dispatcher.
     */
    suspend fun predictFen(
        imageBytes: ByteArray,
        mode: DetectionMode = DetectionMode.CORNERS
    ): FenPredictionResult = withContext(Dispatchers.Default) {
        val bitmap = decodeBitmap(imageBytes)
            ?: return@withContext FenPredictionResult(
                fenBoard = null,
                error = "Failed to decode image"
            )
        try {
            predictFenBlocking(bitmap, mode)
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * Predicts the board FEN from a [Bitmap] on a background dispatcher.
     */
    suspend fun predictFen(
        bitmap: Bitmap,
        mode: DetectionMode = DetectionMode.CORNERS
    ): FenPredictionResult = withContext(Dispatchers.Default) {
        predictFenBlocking(bitmap, mode)
    }

    /**
     * Re-runs perspective warp and TFLite piece classification using user-adjusted corners
     * ordered as `[topLeft, topRight, bottomRight, bottomLeft]`.
     */
    suspend fun predictFenFromCorners(
        bitmap: Bitmap,
        corners: List<Point2D>
    ): FenPredictionResult = withContext(Dispatchers.Default) {
        if (corners.size != 4) {
            return@withContext FenPredictionResult(
                fenBoard = null,
                error = "Exactly 4 board corners are required"
            )
        }
        try {
            val ordered = ImageProcessing.orderCorners(corners)
            predictWithOrderedCorners(bitmap, ordered)
        } catch (e: Exception) {
            OcrLogger.e("predictFenFromCorners failed", e)
            FenPredictionResult(
                fenBoard = null,
                corners = corners,
                error = e.message ?: "OCR prediction failed"
            )
        }
    }

    private fun predictFenBlocking(bitmap: Bitmap, mode: DetectionMode): FenPredictionResult {
        return try {
            val grayFull = bitmap.toGrayImage()
            val (graySmall, scale) = ImageProcessing.downscaleToMax(grayFull, DETECTION_MAX_DIM)

            val smallCorners = when (mode) {
                DetectionMode.CORNERS -> {
                    val features = ImageProcessing.goodFeaturesToTrack(
                        gray = graySmall,
                        maxCorners = 1200,
                        qualityLevel = 0.01,
                        minDistance = 10.0
                    )
                    ImageProcessing.findExtremeCorners(features)
                }

                DetectionMode.CONTOUR -> {
                    ImageProcessing.findLargestSquareQuad(graySmall).quad
                }
            }

            if (smallCorners == null) {
                return FenPredictionResult(
                    fenBoard = null,
                    error = if (mode == DetectionMode.CORNERS) {
                        "Failed to find chessboard corners"
                    } else {
                        "Chessboard contour not detected"
                    }
                )
            }

            val fullCorners = smallCorners.map { Point2D(it.x / scale, it.y / scale) }
            predictWithOrderedCorners(bitmap, fullCorners)
        } catch (e: Exception) {
            OcrLogger.e("predictFen failed", e)
            FenPredictionResult(
                fenBoard = null,
                error = e.message ?: "OCR prediction failed"
            )
        }
    }

    private fun predictWithOrderedCorners(
        bitmap: Bitmap,
        orderedCorners: List<Point2D>
    ): FenPredictionResult {
        val argbFull = bitmap.toArgbArray()
        val warpedArgb = ImageProcessing.warpPerspectiveArgb(
            srcArgb = argbFull,
            srcWidth = bitmap.width,
            srcHeight = bitmap.height,
            srcCorners = orderedCorners,
            dstSize = WARPED_BOARD_SIZE
        ) ?: return FenPredictionResult(
            fenBoard = null,
            corners = orderedCorners,
            error = "Failed to warp chessboard perspective"
        )

        val pieces = ArrayList<String>(64)
        val confidences = FloatArray(64)

        synchronized(interpreterLock) {
            val activeInterpreter = ensureInterpreterLocked()
            val size = inputSize
            val channels = inputChannels
            val buffer = inputBuffer ?: ByteBuffer
                .allocateDirect(size * size * channels * Float.SIZE_BYTES)
                .order(ByteOrder.nativeOrder())
                .also { inputBuffer = it }

            for (row in 0 until 8) {
                for (col in 0 until 8) {
                    val tile = ImageProcessing.extractTileArgb(
                        warpedArgb = warpedArgb,
                        warpedWidth = WARPED_BOARD_SIZE,
                        col = col,
                        row = row,
                        tileSize = TILE_SIZE
                    )
                    val (piece, confidence) = predictTileLocked(
                        interpreter = activeInterpreter,
                        buffer = buffer,
                        modelInputSize = size,
                        modelInputChannels = channels,
                        tileArgb = tile
                    )
                    val idx = row * 8 + col
                    pieces.add(piece)
                    confidences[idx] = confidence
                }
            }
        }

        val blackPerspective = detectBlackPerspective(pieces)
        val orientedPieces = if (blackPerspective) pieces.asReversed() else pieces
        val orientedConfidences = if (blackPerspective) confidences.reversedArray() else confidences
        val fenBoard = buildFenBoard(orientedPieces)
        val warpedBitmap = Bitmap.createBitmap(
            warpedArgb,
            WARPED_BOARD_SIZE,
            WARPED_BOARD_SIZE,
            Bitmap.Config.ARGB_8888
        )
        return FenPredictionResult(
            fenBoard = fenBoard,
            pieces = orientedPieces,
            confidences = orientedConfidences,
            corners = orderedCorners,
            warpedBoard = warpedBitmap,
            isBlackPerspective = blackPerspective,
            error = null
        )
    }

    /**
     * Classifies a single ARGB square tile using the TFLite interpreter.
     *
     * For the 3-channel RGB model (`chess_piece_recognition_model.tflite`), feeds normalized
     * `[0.0..1.0]` floats in NHWC `[1, H, W, 3]` order.
     */
    private fun predictTileLocked(
        interpreter: Interpreter,
        buffer: ByteBuffer,
        modelInputSize: Int,
        modelInputChannels: Int,
        tileArgb: IntArray
    ): Pair<String, Float> {
        val resized = if (TILE_SIZE == modelInputSize) {
            tileArgb
        } else {
            ImageProcessing.resizeBilinearArgb(tileArgb, TILE_SIZE, TILE_SIZE, modelInputSize, modelInputSize)
        }

        buffer.rewind()
        val pixelCount = modelInputSize * modelInputSize
        if (modelInputChannels == 3) {
            for (i in 0 until pixelCount) {
                val px = resized[i]
                buffer.putFloat(((px ushr 16) and 0xFF) / 255.0f) // R
                buffer.putFloat(((px ushr 8) and 0xFF) / 255.0f)  // G
                buffer.putFloat((px and 0xFF) / 255.0f)           // B
            }
        } else {
            for (i in 0 until pixelCount) {
                val px = resized[i]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                buffer.putFloat((0.299f * r + 0.587f * g + 0.114f * b))
            }
        }
        buffer.rewind()

        val scores = outputBuffer[0]
        scores.fill(0f)
        interpreter.run(buffer, outputBuffer)

        var bestIdx = 0
        var bestScore = scores[0]
        for (i in 1 until scores.size) {
            if (scores[i] > bestScore) {
                bestScore = scores[i]
                bestIdx = i
            }
        }
        return LABELS[bestIdx] to bestScore
    }

    private fun ensureInterpreterLocked(): Interpreter {
        interpreter?.let { return it }

        val modelBuffer = loadModelBuffer(context, modelAssetPath)
        val options = Interpreter.Options().apply {
            setNumThreads(2)
        }
        val created = Interpreter(modelBuffer, options)
        val inputShape = created.getInputTensor(0).shape()
        if (inputShape.size >= 3 && inputShape[1] > 0) {
            inputSize = inputShape[1]
        }
        if (inputShape.size >= 4 && inputShape[3] > 0) {
            inputChannels = inputShape[3]
        }
        inputBuffer = ByteBuffer
            .allocateDirect(inputSize * inputSize * inputChannels * Float.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        interpreter = created
        return created
    }

    private fun loadModelBuffer(context: Context, assetPath: String): ByteBuffer {
        return try {
            context.assets.openFd(assetPath).use { afd ->
                FileInputStream(afd.fileDescriptor).use { fis ->
                    val channel = fis.channel
                    channel.map(FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.declaredLength)
                }
            }
        } catch (_: Exception) {
            // Fallback for compressed/virtual asset streams.
            val bytes = context.assets.open(assetPath).use { it.readBytes() }
            ByteBuffer.allocateDirect(bytes.size)
                .order(ByteOrder.nativeOrder())
                .apply {
                    put(bytes)
                    rewind()
                }
        }
    }

    override fun close() {
        synchronized(interpreterLock) {
            try {
                interpreter?.close()
            } catch (_: Exception) {
            } finally {
                interpreter = null
                inputBuffer = null
            }
        }
    }

    companion object {
        const val DEFAULT_MODEL_ASSET = "models/chess_piece_recognition_model.tflite"
        const val WARPED_BOARD_SIZE = 640
        const val TILE_SIZE = 80
        private const val DEFAULT_INPUT_SIZE = 80
        private const val DEFAULT_INPUT_CHANNELS = 3
        private const val DETECTION_MAX_DIM = 800

        /**
         * Exact class order expected by `chess_piece_recognition_model.tflite`:
         * 0..5 = Black (b, k, n, p, q, r), 6..11 = White (B, K, N, P, Q, R), 12 = empty ("1").
         */
        val LABELS = listOf(
            "b", "k", "n", "p", "q", "r",
            "B", "K", "N", "P", "Q", "R",
            "1"
        )

        /**
         * Converts a flat list of 64 piece strings (`row 0 = rank 8`, `col 0 = file a`)
         * into the FEN piece-placement string.
         */
        fun buildFenBoard(pieces: List<String>): String {
            require(pieces.size == 64) { "Expected 64 squares, got ${pieces.size}" }
            val sb = StringBuilder(64)
            for (row in 0 until 8) {
                var emptyCount = 0
                for (col in 0 until 8) {
                    val piece = pieces[row * 8 + col]
                    if (piece.isEmpty() || piece == " " || piece == "1") {
                        emptyCount++
                    } else {
                        if (emptyCount > 0) {
                            sb.append(emptyCount)
                            emptyCount = 0
                        }
                        sb.append(piece)
                    }
                }
                if (emptyCount > 0) {
                    sb.append(emptyCount)
                }
                if (row < 7) {
                    sb.append('/')
                }
            }
            return sb.toString()
        }

        /**
         * Heuristically detects whether a raw 64-square OCR classification (`row 0 = image top`,
         * `row 7 = image bottom`) was photographed/rendered from **Black's perspective** (rotated
         * 180°, where White pieces start near the top and Black pieces near the bottom).
         */
        fun detectBlackPerspective(pieces: List<String>): Boolean {
            if (pieces.size != 64) return false
            val whitePawnRows = ArrayList<Int>(8)
            val blackPawnRows = ArrayList<Int>(8)
            val whitePieceRows = ArrayList<Int>(16)
            val blackPieceRows = ArrayList<Int>(16)
            var whiteKingRow: Int? = null
            var blackKingRow: Int? = null

            for (idx in 0 until 64) {
                val p = pieces[idx]
                if (p.length != 1) continue
                val ch = p[0]
                if (ch == '1' || ch == ' ') continue
                val row = idx / 8
                when (ch) {
                    'P' -> {
                        whitePawnRows.add(row)
                        whitePieceRows.add(row)
                    }
                    'p' -> {
                        blackPawnRows.add(row)
                        blackPieceRows.add(row)
                    }
                    'K' -> {
                        whiteKingRow = row
                        whitePieceRows.add(row)
                    }
                    'k' -> {
                        blackKingRow = row
                        blackPieceRows.add(row)
                    }
                    in 'A'..'Z' -> whitePieceRows.add(row)
                    in 'a'..'z' -> blackPieceRows.add(row)
                }
            }

            // Positive score => White at bottom (standard); Negative => Black at bottom (rotated 180°).
            var score = 0.0
            if (whitePawnRows.isNotEmpty() && blackPawnRows.isNotEmpty()) {
                score += (whitePawnRows.average() - blackPawnRows.average()) * 2.0
            } else if (whitePawnRows.isNotEmpty()) {
                score += (whitePawnRows.average() - 3.5) * 1.5
            } else if (blackPawnRows.isNotEmpty()) {
                score += (3.5 - blackPawnRows.average()) * 1.5
            }
            if (whiteKingRow != null && blackKingRow != null) {
                score += (whiteKingRow - blackKingRow) * 0.6
            }
            if (whitePieceRows.isNotEmpty() && blackPieceRows.isNotEmpty()) {
                score += (whitePieceRows.average() - blackPieceRows.average()) * 0.4
            }
            return score < -1.2
        }

        /**
         * Rotates a FEN piece-placement string 180° (equivalent to flipping between White and
         * Black board perspectives). Preserves any trailing FEN fields if present.
         */
        fun rotateFen180(fen: String): String {
            val trimmed = fen.trim()
            if (trimmed.isEmpty()) return ""
            val parts = trimmed.split(Regex("\\s+"))
            val rotatedPlacement = parts[0].reversed()
            return if (parts.size > 1) {
                (listOf(rotatedPlacement) + parts.drop(1)).joinToString(" ")
            } else {
                rotatedPlacement
            }
        }

        /**
         * Appends active color and default castling/en-passant/clock fields so the returned
         * string is a valid full FEN accepted by chess parsers.
         */
        fun toFullFen(boardFen: String, whiteToMove: Boolean = true): String {
            val trimmed = boardFen.trim()
            if (trimmed.isEmpty()) return ""
            val parts = trimmed.split(Regex("\\s+"))
            val placement = parts[0]
            val side = if (whiteToMove) "w" else "b"
            return if (parts.size >= 6) {
                "$placement $side ${parts[2]} ${parts[3]} ${parts[4]} ${parts[5]}"
            } else {
                "$placement $side - - 0 1"
            }
        }

        /**
         * Decodes an encoded image byte array into an ARGB_8888 software [Bitmap].
         */
        fun decodeBitmap(imageBytes: ByteArray): Bitmap? {
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val source = ImageDecoder.createSource(ByteBuffer.wrap(imageBytes))
                    ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                } else {
                    BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                }
            } catch (e: Exception) {
                OcrLogger.e("Failed to decode image bytes", e)
                null
            }
        }

        /**
         * Decodes a content/file [Uri] into an ARGB_8888 software [Bitmap], respecting EXIF orientation
         * and downscaling oversized camera images to keep memory usage bounded.
         */
        fun decodeBitmap(context: Context, uri: Uri, maxDimension: Int = 1600): Bitmap? {
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        val w = info.size.width
                        val h = info.size.height
                        val longest = maxOf(w, h)
                        if (longest > maxDimension) {
                            val scale = maxDimension.toFloat() / longest.toFloat()
                            decoder.setTargetSize(
                                (w * scale).toInt().coerceAtLeast(1),
                                (h * scale).toInt().coerceAtLeast(1)
                            )
                        }
                    }
                } else {
                    // Two-pass decode with inSampleSize on API 26-27 to avoid OOM on large camera photos.
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it, null, bounds)
                    }
                    var sampleSize = 1
                    val longest = maxOf(bounds.outWidth, bounds.outHeight)
                    while (longest / (sampleSize * 2) >= maxDimension) {
                        sampleSize *= 2
                    }
                    val opts = BitmapFactory.Options().apply {
                        inSampleSize = sampleSize
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    context.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it, null, opts)
                    }
                }
            } catch (e: Exception) {
                OcrLogger.e("Failed to decode image URI: $uri", e)
                null
            }
        }
    }
}
