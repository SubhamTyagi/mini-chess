package io.github.subhamtyagi.mini.chess.positionocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PositionOcrTest {

    @Test
    fun buildFenBoard_startingPosition() {
        val pieces = listOf(
            "r", "n", "b", "q", "k", "b", "n", "r",
            "p", "p", "p", "p", "p", "p", "p", "p",
            "1", "1", "1", "1", "1", "1", "1", "1",
            " ", " ", " ", " ", " ", " ", " ", " ",
            "", "", "", "", "", "", "", "",
            "1", " ", "", "1", " ", "", "1", " ",
            "P", "P", "P", "P", "P", "P", "P", "P",
            "R", "N", "B", "Q", "K", "B", "N", "R"
        )
        assertEquals(
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR",
            FenFromImage.buildFenBoard(pieces)
        )
    }

    @Test
    fun buildFenBoard_mixedEmptyAndPieces() {
        val pieces = MutableList(64) { "1" }
        pieces[0] = "k"
        pieces[7] = "R"
        pieces[27] = "Q"
        pieces[63] = "K"
        assertEquals(
            "k6R/8/8/3Q4/8/8/8/7K",
            FenFromImage.buildFenBoard(pieces)
        )
    }

    @Test
    fun toFullFen_appendsDefaultsAndRespectsSide() {
        val placement = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR"
        assertEquals("$placement w - - 0 1", FenFromImage.toFullFen(placement, whiteToMove = true))
        assertEquals("$placement b - - 0 1", FenFromImage.toFullFen(placement, whiteToMove = false))
        assertEquals(
            "$placement b KQkq e3 0 1",
            FenFromImage.toFullFen("$placement w KQkq e3 0 1", whiteToMove = false)
        )
    }

    @Test
    fun orderCorners_sortsArbitraryQuadToTlTrBrBl() {
        val shuffled = listOf(
            Point2D(220f, 190f), // BR
            Point2D(25f, 185f),  // BL
            Point2D(210f, 20f),  // TR
            Point2D(30f, 15f)    // TL
        )
        val ordered = ImageProcessing.orderCorners(shuffled)
        assertEquals(Point2D(30f, 15f), ordered[0])
        assertEquals(Point2D(210f, 20f), ordered[1])
        assertEquals(Point2D(220f, 190f), ordered[2])
        assertEquals(Point2D(25f, 185f), ordered[3])
    }

    @Test
    fun orderCorners_stronglyRotatedQuadProducesFourDistinctCorners() {
        // Rotated ~40° diamond where the topmost corner could otherwise tie on min(x+y) and min(y-x)
        val rotated = listOf(
            Point2D(100f, 10f),  // top (TL/TR candidate)
            Point2D(190f, 100f), // right
            Point2D(100f, 190f), // bottom
            Point2D(10f, 100f)   // left
        )
        val ordered = ImageProcessing.orderCorners(rotated)
        assertEquals(4, ordered.distinct().size)
    }

    @Test
    fun findExtremeCorners_returnsOuterBounds() {
        val cloud = listOf(
            Point2D(10f, 10f),
            Point2D(110f, 12f),
            Point2D(55f, 55f),
            Point2D(12f, 112f),
            Point2D(112f, 114f),
            Point2D(60f, 20f)
        )
        val corners = ImageProcessing.findExtremeCorners(cloud)
        assertNotNull(corners)
        assertEquals(Point2D(10f, 10f), corners!![0])
        assertEquals(Point2D(110f, 12f), corners[1])
        assertEquals(Point2D(112f, 114f), corners[2])
        assertEquals(Point2D(12f, 112f), corners[3])
    }

    @Test
    fun findExtremeCorners_rejectsTooFewPoints() {
        assertNull(ImageProcessing.findExtremeCorners(listOf(Point2D(0f, 0f), Point2D(10f, 10f))))
    }

    @Test
    fun warpPerspective_mapsAxisAlignedBoardAccurately() {
        val size = 160
        val pixels = ByteArray(size * size)
        // Paint top-left quadrant dark (0), bottom-right quadrant bright (255), others mid (128)
        for (y in 0 until size) {
            for (x in 0 until size) {
                val value = when {
                    x < 40 || x >= 120 || y < 40 || y >= 120 -> 200
                    x < 80 && y < 80 -> 0
                    x >= 80 && y >= 80 -> 255
                    else -> 128
                }
                pixels[y * size + x] = value.toByte()
            }
        }
        val src = GrayImage(size, size, pixels)
        val quad = listOf(
            Point2D(40f, 40f),
            Point2D(119f, 40f),
            Point2D(119f, 119f),
            Point2D(40f, 119f)
        )
        val warped = ImageProcessing.warpPerspective(src, quad, dstSize = 256)
        assertNotNull(warped)
        assertEquals(256, warped!!.width)
        assertEquals(256, warped.height)
        assertTrue(warped.at(32, 32) < 15)
        assertTrue(warped.at(224, 224) > 240)
        assertTrue(abs(warped.at(224, 32) - 128) < 10)
        assertTrue(abs(warped.at(32, 224) - 128) < 10)
    }

    @Test
    fun goodFeaturesToTrack_detectsSyntheticChessboardCorners() {
        val w = 240
        val h = 240
        val pixels = ByteArray(w * h)
        val start = 40
        val cell = 20
        val end = start + cell * 8
        for (y in 0 until h) {
            for (x in 0 until w) {
                val inside = x in start until end && y in start until end
                val value = if (inside) {
                    val col = (x - start) / cell
                    val row = (y - start) / cell
                    if ((col + row) % 2 == 0) 240 else 15
                } else {
                    128
                }
                pixels[y * w + x] = value.toByte()
            }
        }
        val gray = GrayImage(w, h, pixels)
        val corners = ImageProcessing.goodFeaturesToTrack(gray, maxCorners = 500, qualityLevel = 0.01, minDistance = 10.0)
        assertTrue("Expected >= 40 chessboard corners, got ${corners.size}", corners.size >= 40)
        val extreme = ImageProcessing.findExtremeCorners(corners)
        assertNotNull(extreme)
        assertTrue("TL x=${extreme!![0].x}", abs(extreme[0].x - start) <= 6f)
        assertTrue("TL y=${extreme[0].y}", abs(extreme[0].y - start) <= 6f)
        assertTrue("BR x=${extreme[2].x}", abs(extreme[2].x - end) <= 6f)
        assertTrue("BR y=${extreme[2].y}", abs(extreme[2].y - end) <= 6f)
    }

    @Test
    fun findLargestSquareQuad_detectsBrightSquareOnDarkBackground() {
        val w = 200
        val h = 200
        val pixels = ByteArray(w * h) { 20.toByte() }
        for (y in 40 until 160) {
            for (x in 50 until 170) {
                pixels[y * w + x] = 230.toByte()
            }
        }
        val gray = GrayImage(w, h, pixels)
        val result = ImageProcessing.findLargestSquareQuad(gray)
        val quad = result.quad
        assertNotNull("Expected square quad to be detected", quad)
        assertTrue(abs(quad!![0].x - 50f) <= 5f)
        assertTrue(abs(quad[0].y - 40f) <= 5f)
        assertTrue(abs(quad[2].x - 169f) <= 5f)
        assertTrue(abs(quad[2].y - 159f) <= 5f)
    }

    @Test
    fun findLargestSquareQuad_detectsDarkSquareOnLightBackground() {
        val w = 200
        val h = 200
        val pixels = ByteArray(w * h) { 240.toByte() }
        for (y in 35 until 155) {
            for (x in 35 until 155) {
                pixels[y * w + x] = 15.toByte()
            }
        }
        val gray = GrayImage(w, h, pixels)
        val result = ImageProcessing.findLargestSquareQuad(gray)
        val quad = result.quad
        assertNotNull("Expected dark square quad to be detected via fallback", quad)
        assertTrue(abs(quad!![0].x - 35f) <= 5f)
        assertTrue(abs(quad[0].y - 35f) <= 5f)
        assertTrue(abs(quad[2].x - 154f) <= 5f)
        assertTrue(abs(quad[2].y - 154f) <= 5f)
    }

    @Test
    fun extractTile_cropsExactRegion() {
        val size = 256
        val pixels = ByteArray(size * size)
        for (y in 0 until size) {
            for (x in 0 until size) {
                pixels[y * size + x] = (((x / 32) * 16) + (y / 32)).toByte()
            }
        }
        val warped = GrayImage(size, size, pixels)
        val tile = ImageProcessing.extractTile(warped, col = 3, row = 5, tileSize = 32)
        assertEquals(32, tile.width)
        assertEquals(32, tile.height)
        assertEquals(3 * 16 + 5, tile.at(0, 0))
        assertEquals(3 * 16 + 5, tile.at(31, 31))
    }

    @Test
    fun labelsMatchChessPieceRecognitionModelOrder() {
        assertEquals(
            listOf("b", "k", "n", "p", "q", "r", "B", "K", "N", "P", "Q", "R", "1"),
            FenFromImage.LABELS
        )
    }

    @Test
    fun warpPerspectiveArgbAndExtractTileArgb_preserveRgbChannels() {
        val size = 160
        val argb = IntArray(size * size)
        for (y in 0 until size) {
            for (x in 0 until size) {
                argb[y * size + x] = when {
                    x < 80 && y < 80 -> 0xFFFF0000.toInt() // Red TL
                    x >= 80 && y < 80 -> 0xFF00FF00.toInt() // Green TR
                    x < 80 && y >= 80 -> 0xFF0000FF.toInt() // Blue BL
                    else -> 0xFFFFFFFF.toInt() // White BR
                }
            }
        }
        val quad = listOf(
            Point2D(0f, 0f),
            Point2D(159f, 0f),
            Point2D(159f, 159f),
            Point2D(0f, 159f)
        )
        val warped = ImageProcessing.warpPerspectiveArgb(argb, size, size, quad, dstSize = 640)
        assertNotNull(warped)
        val tlTile = ImageProcessing.extractTileArgb(warped!!, warpedWidth = 640, col = 1, row = 1, tileSize = 80)
        val trTile = ImageProcessing.extractTileArgb(warped, warpedWidth = 640, col = 6, row = 1, tileSize = 80)
        val blTile = ImageProcessing.extractTileArgb(warped, warpedWidth = 640, col = 1, row = 6, tileSize = 80)
        val brTile = ImageProcessing.extractTileArgb(warped, warpedWidth = 640, col = 6, row = 6, tileSize = 80)
        assertEquals(0xFFFF0000.toInt(), tlTile[40 * 80 + 40])
        assertEquals(0xFF00FF00.toInt(), trTile[40 * 80 + 40])
        assertEquals(0xFF0000FF.toInt(), blTile[40 * 80 + 40])
        assertEquals(0xFFFFFFFF.toInt(), brTile[40 * 80 + 40])
    }

    @Test
    fun detectBlackPerspectiveAndRotateFen180() {
        val whiteBottomPieces = listOf(
            "r", "n", "b", "q", "k", "b", "n", "r",
            "p", "p", "p", "p", "p", "p", "p", "p",
            "1", "1", "1", "1", "1", "1", "1", "1",
            "1", "1", "1", "1", "1", "1", "1", "1",
            "1", "1", "1", "1", "1", "1", "1", "1",
            "1", "1", "1", "1", "1", "1", "1", "1",
            "P", "P", "P", "P", "P", "P", "P", "P",
            "R", "N", "B", "Q", "K", "B", "N", "R"
        )
        assertTrue(!FenFromImage.detectBlackPerspective(whiteBottomPieces))

        val blackBottomPieces = whiteBottomPieces.asReversed()
        assertTrue(FenFromImage.detectBlackPerspective(blackBottomPieces))
        assertEquals(
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR",
            FenFromImage.buildFenBoard(blackBottomPieces.asReversed())
        )

        // Pawnless endgame rotated 180° (White king on top, Black king on bottom)
        val pawnlessBlackBottom = MutableList(64) { "1" }
        pawnlessBlackBottom[3] = "K"
        pawnlessBlackBottom[60] = "k"
        assertTrue(FenFromImage.detectBlackPerspective(pawnlessBlackBottom))

        // rotateFen180 exact check and involution
        val fen = "k6R/8/8/3Q4/8/8/8/7K"
        val rotated = FenFromImage.rotateFen180(fen)
        assertEquals("K7/8/8/8/4Q3/8/8/R6k", rotated)
        assertEquals(fen, FenFromImage.rotateFen180(rotated))
        assertEquals("K7/8/8/8/4Q3/8/8/R6k b - - 0 1", FenFromImage.rotateFen180("$fen b - - 0 1"))
    }
}
