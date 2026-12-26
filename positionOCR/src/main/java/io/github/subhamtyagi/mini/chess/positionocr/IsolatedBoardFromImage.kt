package io.github.subhamtyagi.mini.chess.positionocr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint

/**
 * Output of [IsolatedBoardFromImage.extractChessboard], mirroring the Dart map
 * containing `steps`, `dst`, and `error`.
 */
data class IsolatedBoardResult(
    val steps: List<Bitmap>,
    val boardBitmap: Bitmap?,
    val warpedGray: GrayImage?,
    val corners: List<Point2D>?,
    val error: String?
)

/**
 * Kotlin conversion of `lib/core/isolated_board_from_image.dart`.
 *
 * Isolates a chessboard quadrilateral from a photo using histogram equalization,
 * thresholding, contour/convex-hull approximation, and perspective warping.
 */
object IsolatedBoardFromImage {
    private const val DETECTION_MAX_DIM = 640
    const val WARPED_BOARD_SIZE = 256

    fun extractChessboard(imageBytes: ByteArray): IsolatedBoardResult {
        val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
            ?: return IsolatedBoardResult(
                steps = emptyList(),
                boardBitmap = null,
                warpedGray = null,
                corners = null,
                error = "Image decoding failed"
            )
        return try {
            extractChessboard(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    fun extractChessboard(bitmap: Bitmap): IsolatedBoardResult {
        return try {
            val grayFull = bitmap.toGrayImage()
            val (graySmall, scale) = ImageProcessing.downscaleToMax(grayFull, DETECTION_MAX_DIM)

            val detection = ImageProcessing.findLargestSquareQuad(graySmall)
            val grayPreview = graySmall.toBitmap()
            val equalizedPreview = detection.equalized.toBitmap()

            val smallQuad = detection.quad
            if (smallQuad == null) {
                return IsolatedBoardResult(
                    steps = listOf(grayPreview, equalizedPreview),
                    boardBitmap = null,
                    warpedGray = null,
                    corners = null,
                    error = "Chessboard not detected"
                )
            }

            // Scale detected corners back to full-resolution bitmap coordinates
            val ordered = smallQuad.map { Point2D(it.x / scale, it.y / scale) }
            val warpedGray = ImageProcessing.warpPerspective(grayFull, ordered, WARPED_BOARD_SIZE)
                ?: return IsolatedBoardResult(
                    steps = listOf(grayPreview, equalizedPreview),
                    boardBitmap = null,
                    warpedGray = null,
                    corners = ordered,
                    error = "Perspective transform failed"
                )

            val annotatedSource = drawDetectedQuad(bitmap, ordered)
            val boardBitmap = warpedGray.toBitmap()

            IsolatedBoardResult(
                steps = listOf(annotatedSource, grayPreview, equalizedPreview),
                boardBitmap = boardBitmap,
                warpedGray = warpedGray,
                corners = ordered,
                error = null
            )
        } catch (e: Exception) {
            OcrLogger.e("Board isolation failed", e)
            IsolatedBoardResult(
                steps = emptyList(),
                boardBitmap = null,
                warpedGray = null,
                corners = null,
                error = "Error: ${e.message ?: "unknown"}"
            )
        }
    }

    /**
     * Orders corners as `[topLeft, topRight, bottomRight, bottomLeft]`.
     */
    fun orderCorners(quad: List<Point2D>): List<Point2D> = ImageProcessing.orderCorners(quad)

    private fun drawDetectedQuad(source: Bitmap, quad: List<Point2D>): Bitmap {
        val copy = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(copy)
        val strokeWidth = (maxOf(copy.width, copy.height) / 140f).coerceAtLeast(3f)
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GREEN
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.RED
            style = Paint.Style.FILL
        }
        for (i in 0 until 4) {
            val a = quad[i]
            val b = quad[(i + 1) % 4]
            canvas.drawLine(a.x, a.y, b.x, b.y, linePaint)
        }
        val radius = strokeWidth * 2.2f
        for (p in quad) {
            canvas.drawCircle(p.x, p.y, radius, dotPaint)
        }
        return copy
    }
}

internal fun Bitmap.toArgbArray(): IntArray {
    val swBitmap = if (config == Bitmap.Config.HARDWARE) {
        copy(Bitmap.Config.ARGB_8888, false)
    } else {
        this
    }
    val w = swBitmap.width
    val h = swBitmap.height
    val pixels = IntArray(w * h)
    swBitmap.getPixels(pixels, 0, w, 0, 0, w, h)
    if (swBitmap !== this) {
        swBitmap.recycle()
    }
    return pixels
}

internal fun Bitmap.toGrayImage(): GrayImage {
    val pixels = toArgbArray()
    return ImageProcessing.argbToGray(pixels, width, height)
}

internal fun GrayImage.toBitmap(): Bitmap {
    return Bitmap.createBitmap(toArgbPixels(), width, height, Bitmap.Config.ARGB_8888)
}
