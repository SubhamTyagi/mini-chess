package io.github.subhamtyagi.mini.chess.positionocr

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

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

/**
 * Pure-Kotlin computer vision primitives for chessboard detection and warping.
 *
 * Keeping these routines free of Android/OpenCV native dependencies keeps the APK small,
 * avoids native initialization boilerplate, and enables direct JVM unit testing.
 */
object ImageProcessing {

    /**
     * Converts packed ARGB pixels into grayscale using standard luma weights
     * matching OpenCV's `COLOR_BGR2GRAY` (`0.299 R + 0.587 G + 0.114 B`).
     */
    fun argbToGray(argb: IntArray, width: Int, height: Int): GrayImage {
        val count = width * height
        val gray = ByteArray(count)
        for (i in 0 until count) {
            val px = argb[i]
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            val y = (0.299 * r + 0.587 * g + 0.114 * b).roundToInt().coerceIn(0, 255)
            gray[i] = y.toByte()
        }
        return GrayImage(width, height, gray)
    }

    /**
     * Bilinear resize of a grayscale image.
     */
    fun resizeBilinear(src: GrayImage, dstWidth: Int, dstHeight: Int): GrayImage {
        if (src.width == dstWidth && src.height == dstHeight) {
            return GrayImage(dstWidth, dstHeight, src.pixels.copyOf())
        }
        val out = ByteArray(dstWidth * dstHeight)
        val scaleX = if (dstWidth > 1) (src.width - 1).toDouble() / (dstWidth - 1) else 0.0
        val scaleY = if (dstHeight > 1) (src.height - 1).toDouble() / (dstHeight - 1) else 0.0

        for (dy in 0 until dstHeight) {
            val sy = dy * scaleY
            val y0 = floor(sy).toInt().coerceIn(0, src.height - 1)
            val y1 = min(y0 + 1, src.height - 1)
            val wy = sy - y0
            val row0 = y0 * src.width
            val row1 = y1 * src.width
            val outRow = dy * dstWidth
            for (dx in 0 until dstWidth) {
                val sx = dx * scaleX
                val x0 = floor(sx).toInt().coerceIn(0, src.width - 1)
                val x1 = min(x0 + 1, src.width - 1)
                val wx = sx - x0

                val v00 = src.pixels[row0 + x0].toInt() and 0xFF
                val v10 = src.pixels[row0 + x1].toInt() and 0xFF
                val v01 = src.pixels[row1 + x0].toInt() and 0xFF
                val v11 = src.pixels[row1 + x1].toInt() and 0xFF

                val top = v00 + (v10 - v00) * wx
                val bottom = v01 + (v11 - v01) * wx
                val value = (top + (bottom - top) * wy).roundToInt().coerceIn(0, 255)
                out[outRow + dx] = value.toByte()
            }
        }
        return GrayImage(dstWidth, dstHeight, out)
    }

    /**
     * Downscales [src] so its longest side is at most [maxDimension], returning the resized image
     * and the scale factor needed to map coordinates back to [src] (`original = resized / scale`).
     */
    fun downscaleToMax(src: GrayImage, maxDimension: Int): Pair<GrayImage, Float> {
        val longest = max(src.width, src.height)
        if (longest <= maxDimension) return src to 1f
        val scale = maxDimension.toFloat() / longest.toFloat()
        val dstW = (src.width * scale).roundToInt().coerceAtLeast(1)
        val dstH = (src.height * scale).roundToInt().coerceAtLeast(1)
        return resizeBilinear(src, dstW, dstH) to scale
    }

    /**
     * Global histogram equalization matching OpenCV's `equalizeHist`.
     */
    fun equalizeHist(gray: GrayImage): GrayImage {
        val hist = IntArray(256)
        for (p in gray.pixels) {
            hist[p.toInt() and 0xFF]++
        }
        val cdf = IntArray(256)
        var running = 0
        var cdfMin = -1
        for (i in 0 until 256) {
            running += hist[i]
            cdf[i] = running
            if (cdfMin == -1 && running > 0) {
                cdfMin = running
            }
        }
        val total = gray.pixels.size
        val denom = total - cdfMin
        if (denom <= 0) {
            return GrayImage(gray.width, gray.height, gray.pixels.copyOf())
        }
        val lut = ByteArray(256)
        for (i in 0 until 256) {
            lut[i] = (((cdf[i] - cdfMin).toDouble() / denom) * 255.0)
                .roundToInt()
                .coerceIn(0, 255)
                .toByte()
        }
        val out = ByteArray(total)
        for (i in 0 until total) {
            out[i] = lut[gray.pixels[i].toInt() and 0xFF]
        }
        return GrayImage(gray.width, gray.height, out)
    }

    /**
     * Shi-Tomasi corner detector mirroring `cv.goodFeaturesToTrack(gray, maxCorners, qualityLevel, minDistance)`.
     */
    fun goodFeaturesToTrack(
        gray: GrayImage,
        maxCorners: Int = 1200,
        qualityLevel: Double = 0.01,
        minDistance: Double = 10.0
    ): List<Point2D> {
        val w = gray.width
        val h = gray.height
        if (w < 5 || h < 5 || maxCorners <= 0) return emptyList()

        val size = w * h
        val ixx = FloatArray(size)
        val ixy = FloatArray(size)
        val iyy = FloatArray(size)

        // Sobel 3x3 gradients
        for (y in 1 until h - 1) {
            val row = y * w
            val prevRow = row - w
            val nextRow = row + w
            for (x in 1 until w - 1) {
                val p00 = gray.pixels[prevRow + x - 1].toInt() and 0xFF
                val p01 = gray.pixels[prevRow + x].toInt() and 0xFF
                val p02 = gray.pixels[prevRow + x + 1].toInt() and 0xFF
                val p10 = gray.pixels[row + x - 1].toInt() and 0xFF
                val p12 = gray.pixels[row + x + 1].toInt() and 0xFF
                val p20 = gray.pixels[nextRow + x - 1].toInt() and 0xFF
                val p21 = gray.pixels[nextRow + x].toInt() and 0xFF
                val p22 = gray.pixels[nextRow + x + 1].toInt() and 0xFF

                val gx = ((p02 + 2 * p12 + p22) - (p00 + 2 * p10 + p20)).toFloat()
                val gy = ((p20 + 2 * p21 + p22) - (p00 + 2 * p01 + p02)).toFloat()

                val idx = row + x
                ixx[idx] = gx * gx
                ixy[idx] = gx * gy
                iyy[idx] = gy * gy
            }
        }

        // 3x3 structure tensor sum and Shi-Tomasi minimum eigenvalue
        val eig = FloatArray(size)
        var maxEig = 0f
        for (y in 2 until h - 2) {
            for (x in 2 until w - 2) {
                var sxx = 0f
                var sxy = 0f
                var syy = 0f
                for (ky in -1..1) {
                    val kRow = (y + ky) * w
                    for (kx in -1..1) {
                        val kIdx = kRow + (x + kx)
                        sxx += ixx[kIdx]
                        sxy += ixy[kIdx]
                        syy += iyy[kIdx]
                    }
                }
                val diff = sxx - syy
                val disc = sqrt((diff * diff + 4f * sxy * sxy).toDouble()).toFloat()
                val lambdaMin = 0.5f * (sxx + syy - disc)
                eig[y * w + x] = lambdaMin
                if (lambdaMin > maxEig) {
                    maxEig = lambdaMin
                }
            }
        }

        if (maxEig <= 0f) return emptyList()
        val threshold = (maxEig * qualityLevel).toFloat()

        // 3x3 non-maximum suppression
        data class Candidate(val x: Int, val y: Int, val score: Float)

        val candidates = ArrayList<Candidate>()
        for (y in 2 until h - 2) {
            val row = y * w
            for (x in 2 until w - 2) {
                val v = eig[row + x]
                if (v < threshold) continue
                var isMax = true
                outer@ for (ky in -1..1) {
                    val kRow = (y + ky) * w
                    for (kx in -1..1) {
                        if (kx == 0 && ky == 0) continue
                        if (eig[kRow + x + kx] > v) {
                            isMax = false
                            break@outer
                        }
                    }
                }
                if (isMax) {
                    candidates.add(Candidate(x, y, v))
                }
            }
        }

        candidates.sortByDescending { it.score }

        if (minDistance <= 0.0) {
            return candidates.take(maxCorners).map { Point2D(it.x.toFloat(), it.y.toFloat()) }
        }

        // Spatial grid for fast minDistance enforcement
        val cellSize = minDistance.coerceAtLeast(1.0)
        val gridW = ceil(w / cellSize).toInt().coerceAtLeast(1)
        val gridH = ceil(h / cellSize).toInt().coerceAtLeast(1)
        val grid = arrayOfNulls<MutableList<Point2D>>(gridW * gridH)
        val minDistSq = (minDistance * minDistance).toFloat()

        val result = ArrayList<Point2D>(min(maxCorners, candidates.size))
        for (c in candidates) {
            if (result.size >= maxCorners) break
            val gx = (c.x / cellSize).toInt().coerceIn(0, gridW - 1)
            val gy = (c.y / cellSize).toInt().coerceIn(0, gridH - 1)

            var tooClose = false
            val x0 = max(0, gx - 1)
            val x1 = min(gridW - 1, gx + 1)
            val y0 = max(0, gy - 1)
            val y1 = min(gridH - 1, gy + 1)

            search@ for (ny in y0..y1) {
                for (nx in x0..x1) {
                    val bucket = grid[ny * gridW + nx] ?: continue
                    for (pt in bucket) {
                        val dx = c.x - pt.x
                        val dy = c.y - pt.y
                        if (dx * dx + dy * dy < minDistSq) {
                            tooClose = true
                            break@search
                        }
                    }
                }
            }

            if (!tooClose) {
                val pt = Point2D(c.x.toFloat(), c.y.toFloat())
                result.add(pt)
                val gIdx = gy * gridW + gx
                val bucket = grid[gIdx] ?: ArrayList<Point2D>(2).also { grid[gIdx] = it }
                bucket.add(pt)
            }
        }
        return result
    }

    /**
     * Picks the 4 extreme corners from a cloud of feature points, mirroring `fen_from_image.dart`:
     * - topLeft: min(x + y)
     * - bottomRight: max(x + y)
     * - bottomLeft: min(x - y)
     * - topRight: max(x - y)
     *
     * Returns `[topLeft, topRight, bottomRight, bottomLeft]`, or null if degenerate.
     */
    fun findExtremeCorners(corners: List<Point2D>): List<Point2D>? {
        if (corners.size < 4) return null
        var topLeft: Point2D? = null
        var topRight: Point2D? = null
        var bottomLeft: Point2D? = null
        var bottomRight: Point2D? = null

        var minSum = Double.POSITIVE_INFINITY
        var maxSum = Double.NEGATIVE_INFINITY
        var minDiff = Double.POSITIVE_INFINITY
        var maxDiff = Double.NEGATIVE_INFINITY

        for (pt in corners) {
            val sum = pt.x.toDouble() + pt.y.toDouble()
            val diff = pt.x.toDouble() - pt.y.toDouble()
            if (sum < minSum) {
                minSum = sum
                topLeft = pt
            }
            if (sum > maxSum) {
                maxSum = sum
                bottomRight = pt
            }
            if (diff < minDiff) {
                minDiff = diff
                bottomLeft = pt
            }
            if (diff > maxDiff) {
                maxDiff = diff
                topRight = pt
            }
        }

        val tl = topLeft ?: return null
        val tr = topRight ?: return null
        val br = bottomRight ?: return null
        val bl = bottomLeft ?: return null

        val ordered = listOf(tl, tr, br, bl)
        return if (polygonArea(ordered) > 100.0) ordered else null
    }

    /**
     * Orders an arbitrary 4-point quad as `[topLeft, topRight, bottomRight, bottomLeft]`.
     * Mirrors `_orderCorners` from `isolated_board_from_image.dart`.
     */
    fun orderCorners(quad: List<Point2D>): List<Point2D> {
        require(quad.size == 4) { "Expected 4 corners, got ${quad.size}" }
        val indicesBySum = quad.indices.sortedBy { quad[it].x + quad[it].y }
        val tlIdx = indicesBySum.first()
        val brIdx = indicesBySum.last()
        val remaining = quad.indices.filter { it != tlIdx && it != brIdx }
        val (trIdx, blIdx) = if ((quad[remaining[0]].y - quad[remaining[0]].x) <= (quad[remaining[1]].y - quad[remaining[1]].x)) {
            remaining[0] to remaining[1]
        } else {
            remaining[1] to remaining[0]
        }
        return listOf(quad[tlIdx], quad[trIdx], quad[brIdx], quad[blIdx])
    }

    /**
     * Computes the 3x3 projective homography mapping 4 [src] points to 4 [dst] points
     * (`H` returned as row-major 9-element array with `H[8] = 1.0`).
     */
    fun computeHomography(src: List<Point2D>, dst: List<Point2D>): DoubleArray? {
        if (src.size != 4 || dst.size != 4) return null

        // Build 8x9 augmented matrix for Ah = b
        val m = Array(8) { DoubleArray(9) }
        for (i in 0 until 4) {
            val sx = src[i].x.toDouble()
            val sy = src[i].y.toDouble()
            val dx = dst[i].x.toDouble()
            val dy = dst[i].y.toDouble()

            val r1 = 2 * i
            m[r1][0] = sx
            m[r1][1] = sy
            m[r1][2] = 1.0
            m[r1][6] = -dx * sx
            m[r1][7] = -dx * sy
            m[r1][8] = dx

            val r2 = r1 + 1
            m[r2][3] = sx
            m[r2][4] = sy
            m[r2][5] = 1.0
            m[r2][6] = -dy * sx
            m[r2][7] = -dy * sy
            m[r2][8] = dy
        }

        // Gaussian elimination with partial pivoting
        for (col in 0 until 8) {
            var pivotRow = col
            var pivotVal = abs(m[col][col])
            for (row in col + 1 until 8) {
                val candidate = abs(m[row][col])
                if (candidate > pivotVal) {
                    pivotVal = candidate
                    pivotRow = row
                }
            }
            if (pivotVal < 1e-12) return null

            if (pivotRow != col) {
                val tmp = m[col]
                m[col] = m[pivotRow]
                m[pivotRow] = tmp
            }

            val pivot = m[col][col]
            for (j in col..8) {
                m[col][j] /= pivot
            }
            for (row in 0 until 8) {
                if (row == col) continue
                val factor = m[row][col]
                for (j in col..8) {
                    m[row][j] -= factor * m[col][j]
                }
            }
        }

        return doubleArrayOf(
            m[0][8], m[1][8], m[2][8],
            m[3][8], m[4][8], m[5][8],
            m[6][8], m[7][8], 1.0
        )
    }

    /**
     * Warps the quadrilateral defined by [srcCorners] (`[TL, TR, BR, BL]`) into a square
     * grayscale image of size `[dstSize] x [dstSize]` using inverse homography and bilinear sampling.
     */
    fun warpPerspective(
        src: GrayImage,
        srcCorners: List<Point2D>,
        dstSize: Int = 256
    ): GrayImage? {
        val maxCoord = (dstSize - 1).toFloat()
        val dstCorners = listOf(
            Point2D(0f, 0f),
            Point2D(maxCoord, 0f),
            Point2D(maxCoord, maxCoord),
            Point2D(0f, maxCoord)
        )
        // Compute inverse mapping (dst -> src) directly to avoid matrix inversion.
        val hInv = computeHomography(dstCorners, srcCorners) ?: return null
        val out = ByteArray(dstSize * dstSize)

        for (dy in 0 until dstSize) {
            val outRow = dy * dstSize
            for (dx in 0 until dstSize) {
                val denom = hInv[6] * dx + hInv[7] * dy + hInv[8]
                if (abs(denom) < 1e-12) continue
                val sx = (hInv[0] * dx + hInv[1] * dy + hInv[2]) / denom
                val sy = (hInv[3] * dx + hInv[4] * dy + hInv[5]) / denom

                val x0 = floor(sx).toInt()
                val y0 = floor(sy).toInt()
                val wx = sx - x0
                val wy = sy - y0

                val v00 = src.atClamped(x0, y0)
                val v10 = src.atClamped(x0 + 1, y0)
                val v01 = src.atClamped(x0, y0 + 1)
                val v11 = src.atClamped(x0 + 1, y0 + 1)

                val top = v00 + (v10 - v00) * wx
                val bottom = v01 + (v11 - v01) * wx
                val value = (top + (bottom - top) * wy).roundToInt().coerceIn(0, 255)
                out[outRow + dx] = value.toByte()
            }
        }
        return GrayImage(dstSize, dstSize, out)
    }

    /**
     * Extracts a square tile `(col * tileSize, row * tileSize, tileSize, tileSize)` from [warped].
     */
    fun extractTile(warped: GrayImage, col: Int, row: Int, tileSize: Int = 32): GrayImage {
        val out = ByteArray(tileSize * tileSize)
        val startX = col * tileSize
        val startY = row * tileSize
        for (y in 0 until tileSize) {
            val srcOffset = (startY + y) * warped.width + startX
            val dstOffset = y * tileSize
            System.arraycopy(warped.pixels, srcOffset, out, dstOffset, tileSize)
        }
        return GrayImage(tileSize, tileSize, out)
    }

    /**
     * Bilinear resize of a packed ARGB pixel array.
     */
    fun resizeBilinearArgb(src: IntArray, srcWidth: Int, srcHeight: Int, dstWidth: Int, dstHeight: Int): IntArray {
        if (srcWidth == dstWidth && srcHeight == dstHeight) {
            return src.copyOf()
        }
        val out = IntArray(dstWidth * dstHeight)
        val scaleX = if (dstWidth > 1) (srcWidth - 1).toDouble() / (dstWidth - 1) else 0.0
        val scaleY = if (dstHeight > 1) (srcHeight - 1).toDouble() / (dstHeight - 1) else 0.0

        for (dy in 0 until dstHeight) {
            val sy = dy * scaleY
            val y0 = floor(sy).toInt().coerceIn(0, srcHeight - 1)
            val y1 = min(y0 + 1, srcHeight - 1)
            val wy = sy - y0
            val row0 = y0 * srcWidth
            val row1 = y1 * srcWidth
            val outRow = dy * dstWidth
            for (dx in 0 until dstWidth) {
                val sx = dx * scaleX
                val x0 = floor(sx).toInt().coerceIn(0, srcWidth - 1)
                val x1 = min(x0 + 1, srcWidth - 1)
                val wx = sx - x0

                val p00 = src[row0 + x0]
                val p10 = src[row0 + x1]
                val p01 = src[row1 + x0]
                val p11 = src[row1 + x1]

                val r = bilinearChannel((p00 ushr 16) and 0xFF, (p10 ushr 16) and 0xFF, (p01 ushr 16) and 0xFF, (p11 ushr 16) and 0xFF, wx, wy)
                val g = bilinearChannel((p00 ushr 8) and 0xFF, (p10 ushr 8) and 0xFF, (p01 ushr 8) and 0xFF, (p11 ushr 8) and 0xFF, wx, wy)
                val b = bilinearChannel(p00 and 0xFF, p10 and 0xFF, p01 and 0xFF, p11 and 0xFF, wx, wy)
                out[outRow + dx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }

    /**
     * Perspective-warps a packed ARGB color image defined by [srcCorners] (`[TL, TR, BR, BL]`)
     * into a square `[dstSize] x [dstSize]` ARGB array using inverse homography and bilinear sampling.
     */
    fun warpPerspectiveArgb(
        srcArgb: IntArray,
        srcWidth: Int,
        srcHeight: Int,
        srcCorners: List<Point2D>,
        dstSize: Int = 640
    ): IntArray? {
        if (srcWidth <= 0 || srcHeight <= 0 || srcArgb.size != srcWidth * srcHeight) return null
        val maxCoord = (dstSize - 1).toFloat()
        val dstCorners = listOf(
            Point2D(0f, 0f),
            Point2D(maxCoord, 0f),
            Point2D(maxCoord, maxCoord),
            Point2D(0f, maxCoord)
        )
        val hInv = computeHomography(dstCorners, srcCorners) ?: return null
        val out = IntArray(dstSize * dstSize)

        for (dy in 0 until dstSize) {
            val outRow = dy * dstSize
            for (dx in 0 until dstSize) {
                val denom = hInv[6] * dx + hInv[7] * dy + hInv[8]
                if (abs(denom) < 1e-12) continue
                val sx = (hInv[0] * dx + hInv[1] * dy + hInv[2]) / denom
                val sy = (hInv[3] * dx + hInv[4] * dy + hInv[5]) / denom

                val x0 = floor(sx).toInt()
                val y0 = floor(sy).toInt()
                val wx = sx - x0
                val wy = sy - y0

                val cx0 = x0.coerceIn(0, srcWidth - 1)
                val cx1 = (x0 + 1).coerceIn(0, srcWidth - 1)
                val cy0 = y0.coerceIn(0, srcHeight - 1)
                val cy1 = (y0 + 1).coerceIn(0, srcHeight - 1)

                val p00 = srcArgb[cy0 * srcWidth + cx0]
                val p10 = srcArgb[cy0 * srcWidth + cx1]
                val p01 = srcArgb[cy1 * srcWidth + cx0]
                val p11 = srcArgb[cy1 * srcWidth + cx1]

                val r = bilinearChannel((p00 ushr 16) and 0xFF, (p10 ushr 16) and 0xFF, (p01 ushr 16) and 0xFF, (p11 ushr 16) and 0xFF, wx, wy)
                val g = bilinearChannel((p00 ushr 8) and 0xFF, (p10 ushr 8) and 0xFF, (p01 ushr 8) and 0xFF, (p11 ushr 8) and 0xFF, wx, wy)
                val b = bilinearChannel(p00 and 0xFF, p10 and 0xFF, p01 and 0xFF, p11 and 0xFF, wx, wy)
                out[outRow + dx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }

    /**
     * Extracts a square ARGB tile `(col * tileSize, row * tileSize, tileSize, tileSize)` from [warpedArgb].
     */
    fun extractTileArgb(
        warpedArgb: IntArray,
        warpedWidth: Int,
        col: Int,
        row: Int,
        tileSize: Int = 80
    ): IntArray {
        val out = IntArray(tileSize * tileSize)
        val startX = col * tileSize
        val startY = row * tileSize
        for (y in 0 until tileSize) {
            val srcOffset = (startY + y) * warpedWidth + startX
            val dstOffset = y * tileSize
            System.arraycopy(warpedArgb, srcOffset, out, dstOffset, tileSize)
        }
        return out
    }

    private fun bilinearChannel(v00: Int, v10: Int, v01: Int, v11: Int, wx: Double, wy: Double): Int {
        val top = v00 + (v10 - v00) * wx
        val bottom = v01 + (v11 - v01) * wx
        return (top + (bottom - top) * wy).roundToInt().coerceIn(0, 255)
    }

    /**
     * Otsu threshold value separating foreground and background intensities.
     */
    fun otsuThreshold(gray: GrayImage): Int {
        val hist = IntArray(256)
        for (p in gray.pixels) {
            hist[p.toInt() and 0xFF]++
        }
        val total = gray.pixels.size
        var sumAll = 0.0
        for (t in 0 until 256) {
            sumAll += t * hist[t]
        }
        var sumBg = 0.0
        var weightBg = 0
        var maxVar = -1.0
        var bestThreshold = 127

        for (t in 0 until 256) {
            weightBg += hist[t]
            if (weightBg == 0) continue
            val weightFg = total - weightBg
            if (weightFg == 0) break

            sumBg += t * hist[t]
            val meanBg = sumBg / weightBg
            val meanFg = (sumAll - sumBg) / weightFg
            val diff = meanBg - meanFg
            val between = weightBg.toDouble() * weightFg.toDouble() * diff * diff
            if (between > maxVar) {
                maxVar = between
                bestThreshold = t
            }
        }
        return bestThreshold
    }

    /**
     * Detects the largest roughly-square convex quadrilateral contour from [gray].
     * Mirrors the contour extraction step in `isolated_board_from_image.dart`.
     */
    fun findLargestSquareQuad(
        gray: GrayImage,
        aspectRatioLimit: Double = 1.25
    ): QuadDetectionResult {
        val equalized = equalizeHist(gray)
        val threshold = otsuThreshold(equalized)
        val binary = ByteArray(equalized.pixels.size)
        for (i in equalized.pixels.indices) {
            val v = equalized.pixels[i].toInt() and 0xFF
            binary[i] = if (v > threshold) 255.toByte() else 0.toByte()
        }
        val thresholded = GrayImage(equalized.width, equalized.height, binary)

        val imageArea = (gray.width * gray.height).toDouble()
        val bestDirect = findBestQuadInBinary(thresholded, imageArea, aspectRatioLimit, foregroundValue = 255)
        if (bestDirect != null) {
            return QuadDetectionResult(bestDirect, equalized, thresholded)
        }

        // Fallback: check dark foreground regions (e.g., dark board on a light page).
        val bestInverted = findBestQuadInBinary(thresholded, imageArea, aspectRatioLimit, foregroundValue = 0)
        return QuadDetectionResult(bestInverted, equalized, thresholded)
    }

    private fun findBestQuadInBinary(
        binary: GrayImage,
        imageArea: Double,
        aspectRatioLimit: Double,
        foregroundValue: Int
    ): List<Point2D>? {
        val w = binary.width
        val h = binary.height
        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)
        val minArea = imageArea * 0.05
        val maxArea = imageArea * 0.98

        var bestArea = 0.0
        var bestQuad: List<Point2D>? = null

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val startIdx = row + x
                if (visited[startIdx]) continue
                if ((binary.pixels[startIdx].toInt() and 0xFF) != foregroundValue) continue

                // BFS to extract connected component boundary points
                var head = 0
                var tail = 0
                queue[tail++] = startIdx
                visited[startIdx] = true

                var count = 0
                var minX = x
                var maxX = x
                var minY = y
                var maxY = y
                val boundary = ArrayList<Point2D>()

                while (head < tail) {
                    val idx = queue[head++]
                    val cy = idx / w
                    val cx = idx - cy * w
                    count++

                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy

                    var isBoundary = cx == 0 || cx == w - 1 || cy == 0 || cy == h - 1
                    if (!isBoundary) {
                        val up = (binary.pixels[idx - w].toInt() and 0xFF) == foregroundValue
                        val down = (binary.pixels[idx + w].toInt() and 0xFF) == foregroundValue
                        val left = (binary.pixels[idx - 1].toInt() and 0xFF) == foregroundValue
                        val right = (binary.pixels[idx + 1].toInt() and 0xFF) == foregroundValue
                        isBoundary = !(up && down && left && right)
                    }
                    if (isBoundary) {
                        boundary.add(Point2D(cx.toFloat(), cy.toFloat()))
                    }

                    if (cx > 0) {
                        val n = idx - 1
                        if (!visited[n] && (binary.pixels[n].toInt() and 0xFF) == foregroundValue) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    }
                    if (cx < w - 1) {
                        val n = idx + 1
                        if (!visited[n] && (binary.pixels[n].toInt() and 0xFF) == foregroundValue) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    }
                    if (cy > 0) {
                        val n = idx - w
                        if (!visited[n] && (binary.pixels[n].toInt() and 0xFF) == foregroundValue) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    }
                    if (cy < h - 1) {
                        val n = idx + w
                        if (!visited[n] && (binary.pixels[n].toInt() and 0xFF) == foregroundValue) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    }
                }

                val bboxArea = ((maxX - minX + 1).toDouble() * (maxY - minY + 1).toDouble())
                if (count < 100 || bboxArea < minArea || bboxArea > maxArea) continue

                val hull = convexHull(boundary)
                if (hull.size < 4) continue

                val perimeter = polygonPerimeter(hull)
                val approx = approxPolyDPClosed(hull, 0.02 * perimeter)
                if (approx.size != 4 || !isConvex(approx)) continue

                val area = polygonArea(approx)
                if (area < minArea || area > maxArea || area <= bestArea) continue

                val bboxW = (maxX - minX).toDouble().coerceAtLeast(1.0)
                val bboxH = (maxY - minY).toDouble().coerceAtLeast(1.0)
                val ratio = bboxW / bboxH
                val aspectRatio = if (ratio < 1.0) 1.0 / ratio else ratio
                if (aspectRatio < aspectRatioLimit) {
                    bestArea = area
                    bestQuad = orderCorners(approx)
                }
            }
        }
        return bestQuad
    }

    /**
     * Andrew's monotone chain convex hull in counter-clockwise / clockwise order.
     */
    fun convexHull(points: List<Point2D>): List<Point2D> {
        if (points.size <= 3) return points.distinct()
        val sorted = points.sortedWith(compareBy<Point2D> { it.x }.thenBy { it.y })
        val lower = ArrayList<Point2D>()
        for (p in sorted) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0.0) {
                lower.removeAt(lower.lastIndex)
            }
            lower.add(p)
        }
        val upper = ArrayList<Point2D>()
        for (i in sorted.lastIndex downTo 0) {
            val p = sorted[i]
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0.0) {
                upper.removeAt(upper.lastIndex)
            }
            upper.add(p)
        }
        lower.removeAt(lower.lastIndex)
        upper.removeAt(upper.lastIndex)
        lower.addAll(upper)
        return lower
    }

    /**
     * Closed-polygon Douglas-Peucker simplification approximating `cv.approxPolyDP`.
     */
    fun approxPolyDPClosed(polygon: List<Point2D>, epsilon: Double): List<Point2D> {
        if (polygon.size <= 4) return polygon
        // Find the two farthest vertices to split the closed ring cleanly.
        var idxA = 0
        var idxB = polygon.size / 2
        var maxDist = -1.0
        for (i in polygon.indices) {
            val p = polygon[i]
            val d = hypot((p.x - polygon[0].x).toDouble(), (p.y - polygon[0].y).toDouble())
            if (d > maxDist) {
                maxDist = d
                idxB = i
            }
        }
        if (idxB == 0) return polygon

        val chain1 = ArrayList<Point2D>()
        for (i in idxA..idxB) chain1.add(polygon[i])
        val chain2 = ArrayList<Point2D>()
        for (i in idxB until polygon.size) chain2.add(polygon[i])
        chain2.add(polygon[idxA])

        val simp1 = douglasPeucker(chain1, epsilon)
        val simp2 = douglasPeucker(chain2, epsilon)

        val merged = ArrayList<Point2D>(simp1.size + simp2.size)
        for (i in 0 until simp1.lastIndex) merged.add(simp1[i])
        for (i in 0 until simp2.lastIndex) merged.add(simp2[i])
        return merged
    }

    private fun douglasPeucker(points: List<Point2D>, epsilon: Double): List<Point2D> {
        if (points.size <= 2) return points
        val start = points.first()
        val end = points.last()
        var maxDist = -1.0
        var index = 0
        for (i in 1 until points.lastIndex) {
            val d = perpendicularDistance(points[i], start, end)
            if (d > maxDist) {
                maxDist = d
                index = i
            }
        }
        return if (maxDist > epsilon) {
            val left = douglasPeucker(points.subList(0, index + 1), epsilon)
            val right = douglasPeucker(points.subList(index, points.size), epsilon)
            left.dropLast(1) + right
        } else {
            listOf(start, end)
        }
    }

    private fun perpendicularDistance(p: Point2D, a: Point2D, b: Point2D): Double {
        val dx = (b.x - a.x).toDouble()
        val dy = (b.y - a.y).toDouble()
        val len = hypot(dx, dy)
        if (len < 1e-12) {
            return hypot((p.x - a.x).toDouble(), (p.y - a.y).toDouble())
        }
        return abs(dy * p.x - dx * p.y + b.x * a.y - b.y * a.x) / len
    }

    private fun cross(o: Point2D, a: Point2D, b: Point2D): Double =
        (a.x - o.x).toDouble() * (b.y - o.y).toDouble() -
            (a.y - o.y).toDouble() * (b.x - o.x).toDouble()

    fun isConvex(polygon: List<Point2D>): Boolean {
        val n = polygon.size
        if (n < 3) return false
        var sign = 0
        for (i in 0 until n) {
            val c = cross(polygon[i], polygon[(i + 1) % n], polygon[(i + 2) % n])
            if (abs(c) < 1e-9) continue
            val currentSign = if (c > 0) 1 else -1
            if (sign == 0) {
                sign = currentSign
            } else if (sign != currentSign) {
                return false
            }
        }
        return sign != 0
    }

    fun polygonArea(polygon: List<Point2D>): Double {
        val n = polygon.size
        if (n < 3) return 0.0
        var sum = 0.0
        for (i in 0 until n) {
            val a = polygon[i]
            val b = polygon[(i + 1) % n]
            sum += a.x.toDouble() * b.y.toDouble() - b.x.toDouble() * a.y.toDouble()
        }
        return abs(sum) * 0.5
    }

    fun polygonPerimeter(polygon: List<Point2D>): Double {
        val n = polygon.size
        if (n < 2) return 0.0
        var sum = 0.0
        for (i in 0 until n) {
            val a = polygon[i]
            val b = polygon[(i + 1) % n]
            sum += hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble())
        }
        return sum
    }
}
