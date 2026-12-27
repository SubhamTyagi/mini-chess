package io.github.subhamtyagi.mini.chess.positionocr

/**
 * 2D point in image pixel coordinates.
 */
data class Point2D(val x: Float, val y: Float)

/**
 * Single-channel 8-bit grayscale image (`0..255` stored in unsigned byte form).
 */
class GrayImage(
    val width: Int,
    val height: Int,
    val pixels: ByteArray
) {
    init {
        require(width > 0 && height > 0) { "Image dimensions must be positive: ${width}x$height" }
        require(pixels.size == width * height) {
            "Pixel buffer size ${pixels.size} does not match ${width}x$height"
        }
    }

    fun at(x: Int, y: Int): Int = pixels[y * width + x].toInt() and 0xFF

    fun atClamped(x: Int, y: Int): Int {
        val cx = x.coerceIn(0, width - 1)
        val cy = y.coerceIn(0, height - 1)
        return pixels[cy * width + cx].toInt() and 0xFF
    }

    fun toArgbPixels(): IntArray {
        val out = IntArray(pixels.size)
        for (i in pixels.indices) {
            val g = pixels[i].toInt() and 0xFF
            out[i] = (0xFF shl 24) or (g shl 16) or (g shl 8) or g
        }
        return out
    }
}

/**
 * Result of contour-based chessboard quadrilateral detection.
 */
data class QuadDetectionResult(
    val quad: List<Point2D>?,
    val equalized: GrayImage,
    val thresholded: GrayImage
)
