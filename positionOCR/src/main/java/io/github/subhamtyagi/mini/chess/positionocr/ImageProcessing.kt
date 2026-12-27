package io.github.subhamtyagi.mini.chess.positionocr

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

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
            gray[i] = (0.299 * r + 0.587 * g + 0.114 * b).roundToInt().coerceIn(0, 255).toByte()
        }
        return GrayImage(width, height, gray)
    }

    /** Bilinear resize of a grayscale image. */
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

                val v = bilinearChannel(
                    src.pixels[row0 + x0].toInt() and 0xFF,
                    src.pixels[row0 + x1].toInt() and 0xFF,
                    src.pixels[row1 + x0].toInt() and 0xFF,
                    src.pixels[row1 + x1].toInt() and 0xFF,
                    wx,
                    wy
                )
                out[outRow + dx] = v.toByte()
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

    /** Global histogram equalization matching OpenCV's `equalizeHist`. */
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
            if (cdfMin == -1 && running > 0) cdfMin = running
        }
        val total = gray.pixels.size
        val denom = total - cdfMin
        if (denom <= 0) {
            return GrayImage(gray.width, gray.height, gray.pixels.copyOf())
        }
        val lut = ByteArray(256) { i ->
            (((cdf[i] - cdfMin).toDouble() / denom) * 255.0).roundToInt().coerceIn(0, 255).toByte()
        }
        return GrayImage(gray.width, gray.height, ByteArray(total) { i -> lut[gray.pixels[i].toInt() and 0xFF] })
    }

    private data class CornerCandidate(val x: Int, val y: Int, val score: Float)
    private class StructureTensor(val ixx: FloatArray, val ixy: FloatArray, val iyy: FloatArray)

    /**
     * Shi-Tomasi corner detector mirroring `cv.goodFeaturesToTrack(gray, maxCorners, qualityLevel, minDistance)`.
     */
    fun goodFeaturesToTrack(
        gray: GrayImage,
        maxCorners: Int = 1200,
        qualityLevel: Double = 0.01,
        minDistance: Double = 10.0
    ): List<Point2D> {
        if (gray.width < 5 || gray.height < 5 || maxCorners <= 0) return emptyList()
        val tensor = computeStructureTensor(gray)
        val (eig, maxEig) = computeShiTomasiScores(gray.width, gray.height, tensor)
        if (maxEig <= 0f) return emptyList()

        val candidates = findLocalMaxima(gray.width, gray.height, eig, (maxEig * qualityLevel).toFloat())
        candidates.sortByDescending { it.score }
        return filterByMinDistance(candidates, gray.width, gray.height, maxCorners, minDistance)
    }

    private fun computeStructureTensor(gray: GrayImage): StructureTensor {
        val w = gray.width
        val h = gray.height
        val size = w * h
        val ixx = FloatArray(size)
        val ixy = FloatArray(size)
        val iyy = FloatArray(size)
        val pixels = gray.pixels

        for (y in 1 until h - 1) {
            val row = y * w
            val prevRow = row - w
            val nextRow = row + w
            for (x in 1 until w - 1) {
                val p00 = pixels[prevRow + x - 1].toInt() and 0xFF
                val p01 = pixels[prevRow + x].toInt() and 0xFF
                val p02 = pixels[prevRow + x + 1].toInt() and 0xFF
                val p10 = pixels[row + x - 1].toInt() and 0xFF
                val p12 = pixels[row + x + 1].toInt() and 0xFF
                val p20 = pixels[nextRow + x - 1].toInt() and 0xFF
                val p21 = pixels[nextRow + x].toInt() and 0xFF
                val p22 = pixels[nextRow + x + 1].toInt() and 0xFF

                val gx = ((p02 + 2 * p12 + p22) - (p00 + 2 * p10 + p20)).toFloat()
                val gy = ((p20 + 2 * p21 + p22) - (p00 + 2 * p01 + p02)).toFloat()
                val idx = row + x
                ixx[idx] = gx * gx
                ixy[idx] = gx * gy
                iyy[idx] = gy * gy
            }
        }
        return StructureTensor(ixx, ixy, iyy)
    }

    private fun computeShiTomasiScores(w: Int, h: Int, tensor: StructureTensor): Pair<FloatArray, Float> {
        val eig = FloatArray(w * h)
        var maxEig = 0f
        for (y in 2 until h - 2) {
            for (x in 2 until w - 2) {
                var sxx = 0f
                var sxy = 0f
                var syy = 0f
                for (ky in -1..1) {
                    val kRow = (y + ky) * w
                    for (kx in -1..1) {
                        val kIdx = kRow + x + kx
                        sxx += tensor.ixx[kIdx]
                        sxy += tensor.ixy[kIdx]
                        syy += tensor.iyy[kIdx]
                    }
                }
                val diff = sxx - syy
                val disc = sqrt((diff * diff + 4f * sxy * sxy).toDouble()).toFloat()
                val lambdaMin = 0.5f * (sxx + syy - disc)
                eig[y * w + x] = lambdaMin
                if (lambdaMin > maxEig) maxEig = lambdaMin
            }
        }
        return eig to maxEig
    }

    private fun findLocalMaxima(w: Int, h: Int, eig: FloatArray, threshold: Float): ArrayList<CornerCandidate> {
        val candidates = ArrayList<CornerCandidate>()
        for (y in 2 until h - 2) {
            val row = y * w
            for (x in 2 until w - 2) {
                val v = eig[row + x]
                if (v < threshold) continue
                var isMax = true
                outer@ for (ky in -1..1) {
                    val kRow = (y + ky) * w
                    for (kx in -1..1) {
                        if ((kx != 0 || ky != 0) && eig[kRow + x + kx] > v) {
                            isMax = false
                            break@outer
                        }
                    }
                }
                if (isMax) candidates.add(CornerCandidate(x, y, v))
            }
        }
        return candidates
    }

    private fun filterByMinDistance(
        candidates: List<CornerCandidate>,
        w: Int,
        h: Int,
        maxCorners: Int,
        minDistance: Double
    ): List<Point2D> {
        if (minDistance <= 0.0) {
            return candidates.take(maxCorners).map { Point2D(it.x.toFloat(), it.y.toFloat()) }
        }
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
            search@ for (ny in max(0, gy - 1)..min(gridH - 1, gy + 1)) {
                for (nx in max(0, gx - 1)..min(gridW - 1, gx + 1)) {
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
     * Warps the quadrilateral defined by [srcCorners] (`[TL, TR, BR, BL]`) into a square
     * grayscale image of size `[dstSize] x [dstSize]` using inverse homography and bilinear sampling.
     */
    fun warpPerspective(src: GrayImage, srcCorners: List<Point2D>, dstSize: Int = 256): GrayImage? {
        val maxCoord = (dstSize - 1).toFloat()
        val dstCorners = listOf(
            Point2D(0f, 0f), Point2D(maxCoord, 0f), Point2D(maxCoord, maxCoord), Point2D(0f, maxCoord)
        )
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
                val value = bilinearChannel(
                    src.atClamped(x0, y0), src.atClamped(x0 + 1, y0),
                    src.atClamped(x0, y0 + 1), src.atClamped(x0 + 1, y0 + 1),
                    sx - x0, sy - y0
                )
                out[outRow + dx] = value.toByte()
            }
        }
        return GrayImage(dstSize, dstSize, out)
    }

    /** Extracts a square tile `(col * tileSize, row * tileSize, tileSize, tileSize)` from [warped]. */
    fun extractTile(warped: GrayImage, col: Int, row: Int, tileSize: Int = 32): GrayImage {
        val out = ByteArray(tileSize * tileSize)
        val startX = col * tileSize
        val startY = row * tileSize
        for (y in 0 until tileSize) {
            System.arraycopy(warped.pixels, (startY + y) * warped.width + startX, out, y * tileSize, tileSize)
        }
        return GrayImage(tileSize, tileSize, out)
    }

    /** Bilinear resize of a packed ARGB pixel array. */
    fun resizeBilinearArgb(src: IntArray, srcWidth: Int, srcHeight: Int, dstWidth: Int, dstHeight: Int): IntArray {
        if (srcWidth == dstWidth && srcHeight == dstHeight) return src.copyOf()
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
                out[outRow + dx] = sampleArgbBilinear(
                    src[row0 + x0], src[row0 + x1], src[row1 + x0], src[row1 + x1], sx - x0, wy
                )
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
            Point2D(0f, 0f), Point2D(maxCoord, 0f), Point2D(maxCoord, maxCoord), Point2D(0f, maxCoord)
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
                val cx0 = x0.coerceIn(0, srcWidth - 1)
                val cx1 = (x0 + 1).coerceIn(0, srcWidth - 1)
                val cy0 = y0.coerceIn(0, srcHeight - 1)
                val cy1 = (y0 + 1).coerceIn(0, srcHeight - 1)
                out[outRow + dx] = sampleArgbBilinear(
                    srcArgb[cy0 * srcWidth + cx0], srcArgb[cy0 * srcWidth + cx1],
                    srcArgb[cy1 * srcWidth + cx0], srcArgb[cy1 * srcWidth + cx1],
                    sx - x0, sy - y0
                )
            }
        }
        return out
    }

    /** Extracts a square ARGB tile `(col * tileSize, row * tileSize, tileSize, tileSize)` from [warpedArgb]. */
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
            System.arraycopy(warpedArgb, (startY + y) * warpedWidth + startX, out, y * tileSize, tileSize)
        }
        return out
    }

    private fun sampleArgbBilinear(p00: Int, p10: Int, p01: Int, p11: Int, wx: Double, wy: Double): Int {
        val r = bilinearChannel((p00 ushr 16) and 0xFF, (p10 ushr 16) and 0xFF, (p01 ushr 16) and 0xFF, (p11 ushr 16) and 0xFF, wx, wy)
        val g = bilinearChannel((p00 ushr 8) and 0xFF, (p10 ushr 8) and 0xFF, (p01 ushr 8) and 0xFF, (p11 ushr 8) and 0xFF, wx, wy)
        val b = bilinearChannel(p00 and 0xFF, p10 and 0xFF, p01 and 0xFF, p11 and 0xFF, wx, wy)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun bilinearChannel(v00: Int, v10: Int, v01: Int, v11: Int, wx: Double, wy: Double): Int {
        val top = v00 + (v10 - v00) * wx
        val bottom = v01 + (v11 - v01) * wx
        return (top + (bottom - top) * wy).roundToInt().coerceIn(0, 255)
    }

    // --- Delegated geometry & contour-detection entry points (keeps existing API intact) ---

    fun findExtremeCorners(corners: List<Point2D>): List<Point2D>? = ImageGeometry.findExtremeCorners(corners)
    fun orderCorners(quad: List<Point2D>): List<Point2D> = ImageGeometry.orderCorners(quad)
    fun computeHomography(src: List<Point2D>, dst: List<Point2D>): DoubleArray? = ImageGeometry.computeHomography(src, dst)
    fun otsuThreshold(gray: GrayImage): Int = QuadDetector.otsuThreshold(gray)
    fun findLargestSquareQuad(gray: GrayImage, aspectRatioLimit: Double = 1.25): QuadDetectionResult =
        QuadDetector.findLargestSquareQuad(gray, aspectRatioLimit)
    fun convexHull(points: List<Point2D>): List<Point2D> = ImageGeometry.convexHull(points)
    fun approxPolyDPClosed(polygon: List<Point2D>, epsilon: Double): List<Point2D> =
        ImageGeometry.approxPolyDPClosed(polygon, epsilon)
    fun isConvex(polygon: List<Point2D>): Boolean = ImageGeometry.isConvex(polygon)
    fun polygonArea(polygon: List<Point2D>): Double = ImageGeometry.polygonArea(polygon)
    fun polygonPerimeter(polygon: List<Point2D>): Double = ImageGeometry.polygonPerimeter(polygon)
}
