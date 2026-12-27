package io.github.subhamtyagi.mini.chess.positionocr

/**
 * Thresholding and connected-component contour extraction for locating chessboard quads.
 */
internal object QuadDetector {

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
     */
    fun findLargestSquareQuad(
        gray: GrayImage,
        aspectRatioLimit: Double = 1.25
    ): QuadDetectionResult {
        val equalized = ImageProcessing.equalizeHist(gray)
        val threshold = otsuThreshold(equalized)
        val binary = ByteArray(equalized.pixels.size) { i ->
            if ((equalized.pixels[i].toInt() and 0xFF) > threshold) 255.toByte() else 0.toByte()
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

    private class ComponentStats(
        val pixelCount: Int,
        val minX: Int,
        val maxX: Int,
        val minY: Int,
        val maxY: Int,
        val boundary: List<Point2D>
    ) {
        val bboxArea: Double get() = (maxX - minX + 1).toDouble() * (maxY - minY + 1).toDouble()
        val aspectRatio: Double
            get() {
                val ratio = (maxX - minX).toDouble().coerceAtLeast(1.0) /
                    (maxY - minY).toDouble().coerceAtLeast(1.0)
                return if (ratio < 1.0) 1.0 / ratio else ratio
            }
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
                if (visited[startIdx] || (binary.pixels[startIdx].toInt() and 0xFF) != foregroundValue) {
                    continue
                }

                val comp = traceComponent(binary, visited, queue, x, y, foregroundValue)
                if (comp.pixelCount < 100 || comp.bboxArea < minArea || comp.bboxArea > maxArea) continue

                val hull = ImageGeometry.convexHull(comp.boundary)
                if (hull.size < 4) continue

                val approx = ImageGeometry.approxPolyDPClosed(hull, 0.02 * ImageGeometry.polygonPerimeter(hull))
                if (approx.size != 4 || !ImageGeometry.isConvex(approx)) continue

                val area = ImageGeometry.polygonArea(approx)
                if (area < minArea || area > maxArea || area <= bestArea) continue

                if (comp.aspectRatio < aspectRatioLimit) {
                    bestArea = area
                    bestQuad = ImageGeometry.orderCorners(approx)
                }
            }
        }
        return bestQuad
    }

    private fun traceComponent(
        binary: GrayImage,
        visited: BooleanArray,
        queue: IntArray,
        startX: Int,
        startY: Int,
        foregroundValue: Int
    ): ComponentStats {
        val w = binary.width
        val h = binary.height
        val pixels = binary.pixels
        var head = 0
        var tail = 0
        val startIdx = startY * w + startX
        queue[tail++] = startIdx
        visited[startIdx] = true

        var count = 0
        var minX = startX
        var maxX = startX
        var minY = startY
        var maxY = startY
        val boundary = ArrayList<Point2D>()

        fun matches(idx: Int): Boolean = (pixels[idx].toInt() and 0xFF) == foregroundValue
        fun enqueueIfMatch(idx: Int) {
            if (!visited[idx] && matches(idx)) {
                visited[idx] = true
                queue[tail++] = idx
            }
        }

        while (head < tail) {
            val idx = queue[head++]
            val cy = idx / w
            val cx = idx - cy * w
            count++

            if (cx < minX) minX = cx
            if (cx > maxX) maxX = cx
            if (cy < minY) minY = cy
            if (cy > maxY) maxY = cy

            val isEdge = cx == 0 || cx == w - 1 || cy == 0 || cy == h - 1
            val isBoundary = isEdge || !(matches(idx - w) && matches(idx + w) && matches(idx - 1) && matches(idx + 1))
            if (isBoundary) {
                boundary.add(Point2D(cx.toFloat(), cy.toFloat()))
            }

            if (cx > 0) enqueueIfMatch(idx - 1)
            if (cx < w - 1) enqueueIfMatch(idx + 1)
            if (cy > 0) enqueueIfMatch(idx - w)
            if (cy < h - 1) enqueueIfMatch(idx + w)
        }
        return ComponentStats(count, minX, maxX, minY, maxY, boundary)
    }
}
