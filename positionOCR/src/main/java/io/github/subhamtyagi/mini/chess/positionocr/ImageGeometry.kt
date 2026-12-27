package io.github.subhamtyagi.mini.chess.positionocr

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Pure-Kotlin 2D geometry and projective homography helpers for chessboard detection.
 */
internal object ImageGeometry {

    /**
     * Picks the 4 extreme corners from a cloud of feature points:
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
            if (sum < minSum) { minSum = sum; topLeft = pt }
            if (sum > maxSum) { maxSum = sum; bottomRight = pt }
            if (diff < minDiff) { minDiff = diff; bottomLeft = pt }
            if (diff > maxDiff) { maxDiff = diff; topRight = pt }
        }

        val ordered = listOf(
            topLeft ?: return null,
            topRight ?: return null,
            bottomRight ?: return null,
            bottomLeft ?: return null
        )
        return if (polygonArea(ordered) > 100.0) ordered else null
    }

    /**
     * Orders an arbitrary 4-point quad as `[topLeft, topRight, bottomRight, bottomLeft]`.
     */
    fun orderCorners(quad: List<Point2D>): List<Point2D> {
        require(quad.size == 4) { "Expected 4 corners, got ${quad.size}" }
        val indicesBySum = quad.indices.sortedBy { quad[it].x + quad[it].y }
        val tlIdx = indicesBySum.first()
        val brIdx = indicesBySum.last()
        val remaining = quad.indices.filter { it != tlIdx && it != brIdx }
        val (trIdx, blIdx) = if (
            (quad[remaining[0]].y - quad[remaining[0]].x) <= (quad[remaining[1]].y - quad[remaining[1]].x)
        ) {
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

        // Build 8x9 augmented matrix for Ah = b.
        val m = Array(8) { DoubleArray(9) }
        for (i in 0 until 4) {
            val sx = src[i].x.toDouble()
            val sy = src[i].y.toDouble()
            val dx = dst[i].x.toDouble()
            val dy = dst[i].y.toDouble()

            val r1 = 2 * i
            m[r1][0] = sx; m[r1][1] = sy; m[r1][2] = 1.0
            m[r1][6] = -dx * sx; m[r1][7] = -dx * sy; m[r1][8] = dx

            val r2 = r1 + 1
            m[r2][3] = sx; m[r2][4] = sy; m[r2][5] = 1.0
            m[r2][6] = -dy * sx; m[r2][7] = -dy * sy; m[r2][8] = dy
        }

        if (!gaussianEliminate(m)) return null
        return doubleArrayOf(
            m[0][8], m[1][8], m[2][8],
            m[3][8], m[4][8], m[5][8],
            m[6][8], m[7][8], 1.0
        )
    }

    private fun gaussianEliminate(m: Array<DoubleArray>): Boolean {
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
            if (pivotVal < 1e-12) return false

            if (pivotRow != col) {
                val tmp = m[col]
                m[col] = m[pivotRow]
                m[pivotRow] = tmp
            }

            val pivot = m[col][col]
            for (j in col..8) m[col][j] /= pivot
            for (row in 0 until 8) {
                if (row == col) continue
                val factor = m[row][col]
                for (j in col..8) m[row][j] -= factor * m[col][j]
            }
        }
        return true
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
        // Split the closed ring cleanly at the vertex farthest from vertex 0.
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

        val chain1 = polygon.subList(0, idxB + 1).toList()
        val chain2 = ArrayList<Point2D>(polygon.size - idxB + 1).apply {
            for (i in idxB until polygon.size) add(polygon[i])
            add(polygon[0])
        }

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
