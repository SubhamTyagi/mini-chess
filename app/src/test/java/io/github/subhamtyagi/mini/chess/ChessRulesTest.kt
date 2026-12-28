package io.github.subhamtyagi.mini.chess

import io.github.subhamtyagi.mini.chess.chess.AnalysisGame
import io.github.subhamtyagi.mini.chess.chess.AppTheme
import io.github.subhamtyagi.mini.chess.chess.ArrowColor
import io.github.subhamtyagi.mini.chess.chess.ArrowColorMode
import io.github.subhamtyagi.mini.chess.chess.ArrowDrawMode
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import io.github.subhamtyagi.mini.chess.chess.ChessPosition
import io.github.subhamtyagi.mini.chess.chess.GameStatus
import io.github.subhamtyagi.mini.chess.chess.MoveAnimationType
import io.github.subhamtyagi.mini.chess.chess.MoveTreePaths
import io.github.subhamtyagi.mini.chess.chess.OpeningBook
import io.github.subhamtyagi.mini.chess.chess.PgnColorPalette
import io.github.subhamtyagi.mini.chess.chess.PgnParser
import io.github.subhamtyagi.mini.chess.chess.engine.MoveEvaluator
import io.github.subhamtyagi.mini.chess.chess.engine.MoveQuality
import io.github.subhamtyagi.mini.chess.chess.engine.NodeEval
import io.github.subhamtyagi.mini.chess.chess.PieceColor
import io.github.subhamtyagi.mini.chess.chess.PieceType
import io.github.subhamtyagi.mini.chess.chess.Square
import io.github.subhamtyagi.mini.chess.ui.views.ImportFormat
import io.github.subhamtyagi.mini.chess.ui.views.detectImportFormat
import io.github.subhamtyagi.mini.chess.ui.views.detectPieceMoveAnimation
import io.github.subhamtyagi.mini.chess.ui.views.pointerOffsetToSquare
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChessRulesTest {

    private fun perft(pos: ChessPosition, depth: Int): Long {
        if (depth == 0) return 1L
        val moves = pos.legalMoves()
        if (depth == 1) return moves.size.toLong()
        var nodes = 0L
        for (move in moves) {
            nodes += perft(pos.applyMoveUnchecked(move), depth - 1)
        }
        return nodes
    }

    @Test
    fun startingPositionPerft() {
        val pos = ChessPosition.startingPosition()
        assertEquals(20L, perft(pos, 1))
        assertEquals(400L, perft(pos, 2))
        assertEquals(8902L, perft(pos, 3))
    }

    @Test
    fun kiwipetePerft() {
        val fen = "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1"
        val pos = ChessPosition.fromFen(fen).getOrThrow()
        assertEquals(48L, perft(pos, 1))
        assertEquals(2039L, perft(pos, 2))
    }

    @Test
    fun pinnedEnPassantIsIllegal() {
        // White king on a5, Black rook on h5, White pawn on d5, Black pawn just pushed c7-c5.
        val pos = ChessPosition.fromFen("4k3/8/8/K1pP3r/8/8/8/8 w - c6 0 1").getOrThrow()
        val epMoves = pos.legalMoves().filter { it.isEnPassant }
        assertTrue("Horizontally pinned en passant must be illegal", epMoves.isEmpty())
    }

    @Test
    fun normalEnPassantIsLegalAndRemovesCapturedPawn() {
        val pos = ChessPosition.fromFen("4k3/8/8/2pP4/8/8/8/4K3 w - c6 0 1").getOrThrow()
        val ep = pos.parseSan("dxc6")
        assertNotNull(ep)
        assertTrue(ep!!.isEnPassant)
        val after = pos.applyMove(ep)!!
        assertNull(after[Square.fromAlgebraic("c5")!!])
        assertEquals(PieceType.PAWN, after[Square.fromAlgebraic("c6")!!]?.type)
    }

    @Test
    fun castlingRules() {
        // Can castle both ways
        val pos = ChessPosition.fromFen("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1").getOrThrow()
        assertNotNull(pos.parseSan("O-O"))
        assertNotNull(pos.parseSan("O-O-O"))

        // Cannot castle through attacked f1
        val attackedF1 = ChessPosition.fromFen("4k3/8/8/8/8/5r2/8/R3K2R w KQ - 0 1").getOrThrow()
        assertNull(attackedF1.parseSan("O-O"))
        assertNotNull(attackedF1.parseSan("O-O-O"))

        // Cannot castle while in check
        val inCheck = ChessPosition.fromFen("4r2k/8/8/8/8/8/8/R3K2R w KQ - 0 1").getOrThrow()
        assertNull(inCheck.parseSan("O-O"))
        assertNull(inCheck.parseSan("O-O-O"))
    }

    @Test
    fun promotionGeneratesFourPieces() {
        val pos = ChessPosition.fromFen("4k3/P7/8/8/8/8/8/4K3 w - - 0 1").getOrThrow()
        val promos = pos.legalMovesFrom(Square.fromAlgebraic("a7")!!)
        assertEquals(4, promos.size)
        assertEquals(
            setOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT),
            promos.mapNotNull { it.promotion }.toSet()
        )
        assertEquals("a8=Q+", pos.toSan(pos.parseSan("a8=Q")!!))
    }

    @Test
    fun foolsMateAndStalemateAndDraws() {
        val game = AnalysisGame()
        assertTrue(game.playMove(game.currentPosition.parseSan("f3")!!))
        assertTrue(game.playMove(game.currentPosition.parseSan("e5")!!))
        assertTrue(game.playMove(game.currentPosition.parseSan("g4")!!))
        assertTrue(game.playMove(game.currentPosition.parseSan("Qh4")!!))
        assertEquals("Qh4#", game.currentNode.san)
        assertEquals(GameStatus.CHECKMATE_BLACK, game.gameStatus())

        val stalemate = ChessPosition.fromFen("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1").getOrThrow()
        assertEquals(GameStatus.STALEMATE, stalemate.gameStatus())

        val sameColorBishops = ChessPosition.fromFen("4k3/8/8/3b4/4B3/8/8/4K3 w - - 0 1").getOrThrow()
        assertEquals(GameStatus.DRAW_INSUFFICIENT_MATERIAL, sameColorBishops.gameStatus())

        val oppColorBishops = ChessPosition.fromFen("4k3/8/8/3b4/3B4/8/8/4K3 w - - 0 1").getOrThrow()
        assertEquals(GameStatus.ONGOING, oppColorBishops.gameStatus())

        val fiftyMove = ChessPosition.fromFen("4k3/8/8/8/8/8/R7/4K3 w - - 100 60").getOrThrow()
        assertEquals(GameStatus.DRAW_FIFTY_MOVE, fiftyMove.gameStatus())
    }

    @Test
    fun threefoldRepetitionDetected() {
        val game = AnalysisGame()
        val moves = listOf("Nf3", "Nf6", "Ng1", "Ng8", "Nf3", "Nf6", "Ng1", "Ng8")
        for (san in moves) {
            val m = game.currentPosition.parseSan(san)!!
            assertTrue(game.playMove(m))
        }
        assertEquals(GameStatus.DRAW_REPETITION, game.gameStatus())
    }

    @Test
    fun fenRoundTripAndFourFieldImport() {
        val fen = "r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 2 3"
        val pos = ChessPosition.fromFen(fen).getOrThrow()
        assertEquals(fen, pos.toFen())

        val shortFen = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq"
        val shortPos = ChessPosition.fromFen(shortFen).getOrThrow()
        assertEquals(PieceColor.BLACK, shortPos.sideToMove)
        assertEquals(1, shortPos.fullMoveNumber)

        assertTrue(ChessPosition.fromFen("invalid fen").isFailure)
    }

    @Test
    fun pgnImportExportWithVariationsAndComments() {
        val pgn = """
            [Event "Test Study"]
            [White "White Player"]
            [Black "Black Player"]
            [Result "*"]

            1. e4 e5 (1... c5 {Sicilian Defense} 2. Nf3) 2. Nf3! Nc6 3. Bb5 {Ruy Lopez} a6 *
        """.trimIndent()

        val parsed = PgnParser.parse(pgn).getOrThrow()
        assertEquals("Test Study", parsed.headers["Event"])
        val e4 = parsed.root.children.single()
        assertEquals("e4", e4.san)
        assertEquals(2, e4.children.size) // e5 mainline, c5 variation
        assertEquals("e5", e4.children[0].san)
        assertEquals("c5", e4.children[1].san)
        assertEquals("Sicilian Defense", e4.children[1].comment)
        assertEquals("Nf3", e4.children[0].children[0].san)
        assertEquals(listOf(1), e4.children[0].children[0].nags)

        val exported = PgnParser.export(parsed.root, parsed.headers)
        assertTrue(exported.contains("(1... c5 {Sicilian Defense} 2. Nf3)"))
        assertTrue(exported.contains("{Ruy Lopez}"))

        // Round-trip re-parse
        val reparsed = PgnParser.parse(exported).getOrThrow()
        assertEquals("e4", reparsed.root.children[0].san)
        assertEquals(2, reparsed.root.children[0].children.size)
    }

    @Test
    fun pgnWithCustomFenHeader() {
        val pgn = """
            [SetUp "1"]
            [FEN "4k3/8/8/8/8/8/4P3/4K3 w - - 0 10"]

            10. e4 Ke7 11. e5 *
        """.trimIndent()
        val game = AnalysisGame()
        assertTrue(game.importPgn(pgn).isSuccess)
        game.goToEnd()
        assertEquals("e5", game.currentNode.san)
        assertEquals(PieceType.PAWN, game.currentPosition[Square.fromAlgebraic("e5")!!]?.type)
    }

    @Test
    fun variationPromotionAndDeletion() {
        val game = AnalysisGame()
        game.playMove(game.currentPosition.parseSan("e4")!!)
        game.playMove(game.currentPosition.parseSan("e5")!!)
        game.goBack()
        game.playMove(game.currentPosition.parseSan("c5")!!)
        val c5 = game.currentNode
        assertEquals("e5", c5.parent!!.children[0].san)
        assertEquals("c5", c5.parent.children[1].san)

        game.promoteVariation(c5)
        assertEquals("c5", c5.parent.children[0].san)

        game.deleteFromNode(c5)
        assertEquals("e4", game.currentNode.san)
        assertEquals(1, game.currentNode.children.size)
        assertFalse(game.currentNode.children.contains(c5))
    }

    @Test
    fun sanDisambiguation() {
        // Two knights can reach d2: Nb1 and Nf3
        val pos = ChessPosition.fromFen("4k3/8/8/8/8/5N2/8/1N2K3 w - - 0 1").getOrThrow()
        val fromB1 = pos.parseSan("Nbd2")
        val fromF3 = pos.parseSan("Nfd2")
        assertNotNull(fromB1)
        assertNotNull(fromF3)
        assertEquals("Nbd2", pos.toSan(fromB1!!))
        assertEquals("Nfd2", pos.toSan(fromF3!!))
    }

    @Test
    fun pointerOffsetToSquareHandlesResizeFlipAndBounds() {
        // Initial 400x400 board (50px squares)
        assertEquals(Square.fromAlgebraic("a8"), pointerOffsetToSquare(10f, 10f, 400f, 400f, isFlipped = false))
        assertEquals(Square.fromAlgebraic("h1"), pointerOffsetToSquare(390f, 390f, 400f, 400f, isFlipped = false))
        assertEquals(Square.fromAlgebraic("e2"), pointerOffsetToSquare(225f, 325f, 400f, 400f, isFlipped = false))

        // Resized larger to 800x800 (100px squares)
        assertEquals(Square.fromAlgebraic("h1"), pointerOffsetToSquare(750f, 750f, 800f, 800f, isFlipped = false))
        assertEquals(Square.fromAlgebraic("e2"), pointerOffsetToSquare(450f, 650f, 800f, 800f, isFlipped = false))

        // Resized smaller to 240x240 (30px squares)
        assertEquals(Square.fromAlgebraic("e2"), pointerOffsetToSquare(135f, 195f, 240f, 240f, isFlipped = false))

        // Flipped orientation
        assertEquals(Square.fromAlgebraic("h1"), pointerOffsetToSquare(10f, 10f, 400f, 400f, isFlipped = true))
        assertEquals(Square.fromAlgebraic("a8"), pointerOffsetToSquare(390f, 390f, 400f, 400f, isFlipped = true))

        // Out-of-bounds (including small negative coordinates) must return null
        assertNull(pointerOffsetToSquare(-1f, 10f, 400f, 400f, isFlipped = false))
        assertNull(pointerOffsetToSquare(10f, -5f, 400f, 400f, isFlipped = false))
        assertNull(pointerOffsetToSquare(400f, 10f, 400f, 400f, isFlipped = false))
        assertNull(pointerOffsetToSquare(10f, 405f, 400f, 400f, isFlipped = false))
    }

    @Test
    fun arrowsAndCirclesSupportBothSidesAndClearOnMove() {
        val game = AnalysisGame()
        val e2 = Square.fromAlgebraic("e2")!!
        val e4 = Square.fromAlgebraic("e4")!!
        val e7 = Square.fromAlgebraic("e7")!!
        val e5 = Square.fromAlgebraic("e5")!!
        val d4 = Square.fromAlgebraic("d4")!!

        // Auto color distinguishes White, Black, and empty origin squares
        assertEquals(ArrowColor.GREEN, game.resolveArrowColor(e2, ArrowColorMode.AUTO))
        assertEquals(ArrowColor.RED, game.resolveArrowColor(e7, ArrowColorMode.AUTO))
        assertEquals(ArrowColor.BLUE, game.resolveArrowColor(d4, ArrowColorMode.AUTO))
        assertEquals(ArrowColor.ORANGE, game.resolveArrowColor(e2, ArrowColorMode.ORANGE))

        // Add arrows for both sides simultaneously
        game.toggleArrow(e2, e4, game.resolveArrowColor(e2, ArrowColorMode.AUTO))
        game.toggleArrow(e7, e5, game.resolveArrowColor(e7, ArrowColorMode.AUTO))
        assertEquals(2, game.arrows.size)

        // Toggle same arrow off removes it
        game.toggleArrow(e2, e4, ArrowColor.GREEN)
        assertEquals(1, game.arrows.size)
        assertEquals(e7, game.arrows[0].from)

        // Toggle circle on/off
        game.toggleCircle(d4, ArrowColor.BLUE)
        assertEquals(1, game.circles.size)
        game.toggleCircle(d4, ArrowColor.BLUE)
        assertTrue(game.circles.isEmpty())

        // Playing a move clears annotations
        game.toggleCircle(e5, ArrowColor.RED)
        game.playMove(game.currentPosition.parseSan("e4")!!)
        assertTrue(game.arrows.isEmpty())
        assertTrue(game.circles.isEmpty())
    }

    @Test
    fun arrowValidationChecksLegalMovesForBothSides() {
        val game = AnalysisGame()
        val e2 = Square.fromAlgebraic("e2")!!
        val e4 = Square.fromAlgebraic("e4")!!
        val e5 = Square.fromAlgebraic("e5")!!
        val e7 = Square.fromAlgebraic("e7")!!
        val a1 = Square.fromAlgebraic("a1")!!
        val a4 = Square.fromAlgebraic("a4")!!
        val d4 = Square.fromAlgebraic("d4")!!
        val d5 = Square.fromAlgebraic("d5")!!
        val g8 = Square.fromAlgebraic("g8")!!
        val f6 = Square.fromAlgebraic("f6")!!

        // Valid moves for BOTH White (e2-e4) and Black (e7-e5, g8-f6) on White's turn
        assertTrue(game.toggleArrow(e2, e4, ArrowColor.GREEN))
        assertTrue(game.toggleArrow(e7, e5, ArrowColor.RED))
        assertTrue(game.toggleArrow(g8, f6, ArrowColor.RED))
        assertEquals(3, game.arrows.size)

        // Invalid geometry / empty origin are rejected
        assertFalse("Pawn cannot push 3 squares", game.toggleArrow(e2, e5, ArrowColor.GREEN))
        assertFalse("Empty square cannot draw move arrow", game.toggleArrow(d4, d5, ArrowColor.BLUE))
        assertFalse("Knight cannot move like bishop", game.toggleArrow(g8, Square.fromAlgebraic("e6")!!, ArrowColor.RED))
        assertEquals(3, game.arrows.size)

        // X-ray arrow through a friendly/blocking piece is allowed
        assertTrue("Rook can draw x-ray arrow through pawn", game.toggleArrow(a1, a4, ArrowColor.GREEN))
        assertEquals(4, game.arrows.size)

        // Defending / recapture arrow onto a friendly piece is allowed
        val a2 = Square.fromAlgebraic("a2")!!
        assertTrue("Rook can defend friendly pawn", game.toggleArrow(a1, a2, ArrowColor.GREEN))
        assertEquals(5, game.arrows.size)

        // Pawn diagonal defense/attack arrow onto an empty square is allowed
        val d3 = Square.fromAlgebraic("d3")!!
        assertTrue("Pawn can show diagonal control", game.toggleArrow(e2, d3, ArrowColor.GREEN))
        assertEquals(6, game.arrows.size)
    }

    @Test
    fun arrowAllowsXRayTacticalSequenceThroughBlockers() {
        // Bp f6, Br g6, Bq e8, Wq h5, Wb g5 (Bk c8, Wk e1)
        val game = AnalysisGame()
        assertTrue(game.importFen("2k1q3/8/5pr1/6BQ/8/8/8/4K3 w - - 0 1").isSuccess)

        val h5 = Square.fromAlgebraic("h5")!!
        val e8 = Square.fromAlgebraic("e8")!!
        val g5 = Square.fromAlgebraic("g5")!!
        val f6 = Square.fromAlgebraic("f6")!!
        val g6 = Square.fromAlgebraic("g6")!!

        // Full tactical visualization: Bg5 -> f6, Rg6 -> f6, and x-ray Qh5 -> e8 through g6
        assertTrue(game.toggleArrow(g5, f6, ArrowColor.GREEN))
        assertTrue(game.toggleArrow(g6, f6, ArrowColor.RED))
        assertTrue(game.toggleArrow(h5, e8, ArrowColor.GREEN))
        assertFalse("Queen cannot move like a knight", game.toggleArrow(h5, f6, ArrowColor.GREEN))
        assertEquals(3, game.arrows.size)
    }

    @Test
    fun arrowModeCyclesAndNumbersAlternatingSidesWithDistinctSameStepColors() {
        val game = AnalysisGame()
        assertEquals(ArrowDrawMode.OFF, game.arrowDrawMode)

        // 1st tap -> NORMAL, 2nd tap -> NUMBERED, 3rd tap -> OFF
        game.toggleArrowMode()
        assertEquals(ArrowDrawMode.NORMAL, game.arrowDrawMode)
        game.toggleArrowMode()
        assertEquals(ArrowDrawMode.NUMBERED, game.arrowDrawMode)

        val e2 = Square.fromAlgebraic("e2")!!
        val e4 = Square.fromAlgebraic("e4")!!
        val d2 = Square.fromAlgebraic("d2")!!
        val d4 = Square.fromAlgebraic("d4")!!
        val e7 = Square.fromAlgebraic("e7")!!
        val e5 = Square.fromAlgebraic("e5")!!
        val c7 = Square.fromAlgebraic("c7")!!
        val c5 = Square.fromAlgebraic("c5")!!
        val g8 = Square.fromAlgebraic("g8")!!
        val f6 = Square.fromAlgebraic("f6")!!
        val g1 = Square.fromAlgebraic("g1")!!
        val f3 = Square.fromAlgebraic("f3")!!

        // White first -> #1
        assertTrue(game.drawUserArrow(e2, e4, ArrowColorMode.AUTO))
        // Black next -> #2 (color 1)
        assertTrue(game.drawUserArrow(e7, e5, ArrowColorMode.AUTO))
        // Another Black -> still #2, different color!
        assertTrue(game.drawUserArrow(c7, c5, ArrowColorMode.AUTO))
        // Third Black -> still #2, different color from first two!
        assertTrue(game.drawUserArrow(g8, f6, ArrowColorMode.AUTO))
        // White next -> #3 (color 1)
        assertTrue(game.drawUserArrow(g1, f3, ArrowColorMode.AUTO))
        // Another White -> still #3, different color!
        assertTrue(game.drawUserArrow(d2, d4, ArrowColorMode.AUTO))

        assertEquals(listOf(1, 2, 2, 2, 3, 3), game.arrows.map { it.number })
        // All three #2 Black arrows have distinct colors
        val blackColors = game.arrows.filter { it.number == 2 }.map { it.color }.toSet()
        assertEquals(3, blackColors.size)
        // Both #3 White arrows have distinct colors
        val white3Colors = game.arrows.filter { it.number == 3 }.map { it.color }.toSet()
        assertEquals(2, white3Colors.size)

        // Invalid arrow in numbered mode does not consume a step or color
        assertFalse(game.drawUserArrow(e2, e5, ArrowColorMode.AUTO))
        assertEquals(6, game.arrows.size)

        // 3rd tap -> OFF
        game.toggleArrowMode()
        assertEquals(ArrowDrawMode.OFF, game.arrowDrawMode)
    }

    @Test
    fun arrowAllowsRecaptureOntoFriendlyKingScenario() {
        // White Bishop on g5, Black King on f6, Black Rook on g6
        val game = AnalysisGame()
        assertTrue(game.importFen("8/8/5kr1/6B1/8/8/8/4K3 b - - 0 1").isSuccess)

        val g5 = Square.fromAlgebraic("g5")!!
        val g6 = Square.fromAlgebraic("g6")!!
        val f6 = Square.fromAlgebraic("f6")!!

        // Both the capture threat (Bg5 -> f6) and conditional recapture (Rg6 -> f6) are allowed in either order
        assertTrue(game.toggleArrow(g6, f6, ArrowColor.RED))
        assertTrue(game.toggleArrow(g5, f6, ArrowColor.GREEN))
        // Rook still cannot move diagonally
        assertFalse(game.toggleArrow(g6, g5.offset(-1, 0)!!, ArrowColor.RED))
        assertEquals(2, game.arrows.size)
    }

    @Test
    fun numberedArrowsTrackMovedPiecesAcrossSubsequentDraws() {
        val game = AnalysisGame()
        // Activate NUMBERED arrow mode (1st -> NORMAL, 2nd -> NUMBERED)
        game.toggleArrowMode()
        game.toggleArrowMode()
        assertEquals(ArrowDrawMode.NUMBERED, game.arrowDrawMode)

        val d1 = Square.fromAlgebraic("d1")!!
        val d3 = Square.fromAlgebraic("d3")!!
        val g6 = Square.fromAlgebraic("g6")!!
        val h5 = Square.fromAlgebraic("h5")!!
        val e5 = Square.fromAlgebraic("e5")!!
        val a1 = Square.fromAlgebraic("a1")!!
        val d2 = Square.fromAlgebraic("d2")!!
        val e2 = Square.fromAlgebraic("e2")!!
        val e4 = Square.fromAlgebraic("e4")!!
        val e6 = Square.fromAlgebraic("e6")!!
        val d5 = Square.fromAlgebraic("d5")!!
        val g1 = Square.fromAlgebraic("g1")!!
        val f3 = Square.fromAlgebraic("f3")!!

        // Step 1: Queen moves d1 -> d3
        assertTrue(game.drawUserArrow(d1, d3, ArrowColorMode.AUTO))
        assertEquals(listOf(1), game.arrows.map { it.number })

        // While on #1, invalid knight-jump from d3 is rejected, while continuation d3 -> g6 advances to #2
        assertFalse("Queen at d3 cannot jump like a knight", game.drawUserArrow(d3, e5, ArrowColorMode.AUTO))
        assertTrue(game.drawUserArrow(d3, g6, ArrowColorMode.AUTO))
        assertEquals(listOf(1, 2), game.arrows.map { it.number })
        assertEquals(ArrowColor.GREEN, game.resolveArrowColor(g6, ArrowColorMode.AUTO))

        // After #1 committed (because #2 started), original square d1 is empty so Queen cannot move from d1
        assertFalse("Queen already moved off d1 in #1", game.drawUserArrow(d1, h5, ArrowColorMode.AUTO))

        // Live rule snapshot allows a second #2 branch from d3 (d3 -> a3) in a distinct color
        val a3 = Square.fromAlgebraic("a3")!!
        val snapshot = game.arrowRuleSnapshot()
        assertTrue("Queen can branch d3 -> a3 with same #2", snapshot.isValid(d3, a3))
        assertFalse("Queen left d1 before #2", snapshot.isValid(d1, h5))
        assertTrue(game.drawUserArrow(d3, a3, ArrowColorMode.AUTO))
        assertEquals(listOf(1, 2, 2), game.arrows.map { it.number })
        assertEquals(2, game.arrows.filter { it.number == 2 }.map { it.color }.toSet().size)

        // Toggling off d3 -> a3 and d3 -> g6 puts Queen back at d3 cleanly
        assertTrue(game.drawUserArrow(d3, a3, ArrowColorMode.AUTO))
        assertTrue(game.drawUserArrow(d3, g6, ArrowColorMode.AUTO))
        assertEquals(listOf(1), game.arrows.map { it.number })
        assertEquals(ArrowColor.GREEN, game.resolveArrowColor(d3, ArrowColorMode.AUTO))

        // Rook moves onto vacated d1; subsequent arrows from d1 use Rook rules (allow d1->d2, reject diagonal d1->e2)
        assertTrue(game.drawUserArrow(a1, d1, ArrowColorMode.AUTO))
        assertTrue("Rook on d1 can move vertically to d2", game.drawUserArrow(d1, d2, ArrowColorMode.AUTO))
        assertTrue(game.drawUserArrow(d1, d2, ArrowColorMode.AUTO)) // toggle back off -> Rook remains on d1
        assertFalse("Rook on d1 cannot move diagonally", game.drawUserArrow(d1, e2, ArrowColorMode.AUTO))

        // Other pieces also move cleanly: Pawn e2->e4 can push 1 or capture diagonally, not double-push again
        assertTrue(game.drawUserArrow(e2, e4, ArrowColorMode.AUTO))
        assertFalse("Pawn at e4 cannot push 2 squares", game.drawUserArrow(e4, e6, ArrowColorMode.AUTO))
        assertTrue("Pawn at e4 can capture diagonally", game.drawUserArrow(e4, d5, ArrowColorMode.AUTO))

        // Knight moves g1 -> f3 -> e5 cleanly; once step from f3 starts, g1 is vacated
        assertTrue(game.drawUserArrow(g1, f3, ArrowColorMode.AUTO))
        assertTrue("Knight at f3 can jump to e5", game.drawUserArrow(f3, e5, ArrowColorMode.AUTO))
        assertFalse("Knight moved off g1 in prior step", game.drawUserArrow(g1, e2, ArrowColorMode.AUTO))
    }

    @Test
    fun numberedArrowsAllowMultipleBranchesFromSameKnightAndContinueFromBoth() {
        val game = AnalysisGame()
        // Position with Black Knight on f6 after 1. e4 (and White pieces ready)
        assertTrue(game.importFen("rnbqkb1r/pppppppp/5n2/8/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 1").isSuccess)
        game.toggleArrowMode()
        game.toggleArrowMode()

        val d1 = Square.fromAlgebraic("d1")!!
        val h5 = Square.fromAlgebraic("h5")!!
        val f6 = Square.fromAlgebraic("f6")!!
        val g4 = Square.fromAlgebraic("g4")!!
        val e4 = Square.fromAlgebraic("e4")!!
        val h2 = Square.fromAlgebraic("h2")!!
        val h3 = Square.fromAlgebraic("h3")!!
        val f2 = Square.fromAlgebraic("f2")!!
        val c3 = Square.fromAlgebraic("c3")!!
        val b1 = Square.fromAlgebraic("b1")!!

        // #1: White plays Qh5
        assertTrue(game.drawUserArrow(d1, h5, ArrowColorMode.AUTO))

        // #2: Black Knight on f6 draws TWO alternative branches (Ng4 and Ne4) with same #2 & distinct colors!
        assertTrue(game.drawUserArrow(f6, g4, ArrowColorMode.AUTO))
        val previewSnapshot = game.arrowRuleSnapshot()
        assertTrue("Preview must allow second branch from f6", previewSnapshot.isValid(f6, e4))
        assertEquals(PieceColor.BLACK, previewSnapshot.originColor(f6))
        assertTrue(game.drawUserArrow(f6, e4, ArrowColorMode.AUTO))

        val step2Arrows = game.arrows.filter { it.number == 2 }
        assertEquals(2, step2Arrows.size)
        assertEquals(2, step2Arrows.map { it.color }.toSet().size)

        // #3: White plays h2 -> h3 (commits #2 so f6 is vacated while both g4 and e4 hold Black Knight)
        assertTrue(game.drawUserArrow(h2, h3, ArrowColorMode.AUTO))
        // #4: Black can continue either Knight branch (Ng4->f2 AND Ne4->c3) with #4 and distinct colors, while f6 is empty
        assertFalse("Knight left f6 when #2 committed", game.drawUserArrow(f6, g4.offset(1, 0)!!, ArrowColorMode.AUTO))
        assertTrue("Can continue branch 1 from g4", game.drawUserArrow(g4, f2, ArrowColorMode.AUTO))
        assertTrue("Can continue branch 2 from e4", game.drawUserArrow(e4, c3, ArrowColorMode.AUTO))
        val step4Arrows = game.arrows.filter { it.number == 4 }
        assertEquals(2, step4Arrows.size)
        assertEquals(2, step4Arrows.map { it.color }.toSet().size)
        assertTrue(game.drawUserArrow(b1, c3, ArrowColorMode.AUTO))
    }

    @Test
    fun numberedArrowsTrackCastlingRookAndEnPassantAndEnemyCapture() {
        val game = AnalysisGame()
        assertTrue(game.importFen("r3k2r/8/8/8/3p4/8/4P3/R3K2R w KQkq - 0 1").isSuccess)
        game.toggleArrowMode()
        game.toggleArrowMode()

        val e1 = Square.fromAlgebraic("e1")!!
        val g1 = Square.fromAlgebraic("g1")!!
        val h1 = Square.fromAlgebraic("h1")!!
        val f1 = Square.fromAlgebraic("f1")!!
        val h3 = Square.fromAlgebraic("h3")!!
        val a3 = Square.fromAlgebraic("a3")!!
        val e2 = Square.fromAlgebraic("e2")!!
        val e4 = Square.fromAlgebraic("e4")!!
        val d4 = Square.fromAlgebraic("d4")!!
        val e3 = Square.fromAlgebraic("e3")!!

        // 1. White castles kingside (e1 -> g1): Rook moves from h1 to f1
        assertTrue(game.drawUserArrow(e1, g1, ArrowColorMode.AUTO))
        assertTrue("Castled rook at f1 moves orthogonally to e1", game.drawUserArrow(f1, e1, ArrowColorMode.AUTO))
        assertFalse("After castling committed, h1 is empty", game.drawUserArrow(h1, h3, ArrowColorMode.AUTO))
        assertFalse("Rook now on e1 cannot move diagonally to a3", game.drawUserArrow(e1, a3, ArrowColorMode.AUTO))

        // Verify pawn double-push + en passant visual removal + capture changing square occupant
        assertTrue(game.drawUserArrow(e2, e4, ArrowColorMode.AUTO))
        assertTrue("Black pawn captures en passant d4 -> e3", game.drawUserArrow(d4, e3, ArrowColorMode.AUTO))
        assertEquals(ArrowColor.BLUE, game.resolveArrowColor(e4, ArrowColorMode.AUTO))

        // Black Rook at h8 captures White Rook on e1 across sequential moves -> e1 now holds Black Rook
        val h8 = Square.fromAlgebraic("h8")!!
        val e8 = Square.fromAlgebraic("e8")!!
        assertTrue(game.drawUserArrow(h8, e8, ArrowColorMode.AUTO))
        assertTrue(game.drawUserArrow(e8, e1, ArrowColorMode.AUTO))
        assertEquals(ArrowColor.RED, game.resolveArrowColor(e1, ArrowColorMode.AUTO))
    }

    @Test
    fun splitGamesParsesMultipleAnnotatedGamesSafely() {
        val multiPgn = """
            [Event "Game One"]
            [White "Kasparov"]
            [Black "Karpov"]
            [Date "1985.11.09"]
            [Result "0-1"]

            1. e4 c5 {Sicilian
            [Not a header inside comment]
            Defense} 2. Nf3 e6 0-1

            [Event "Game Two"]
            [White "Fischer"]
            [Black "Spassky"]
            [Result "1-0"]

            1. c4 e6 2. Nf3 {Reti / QGD setup} 1-0
            [Event "Game Three"]
            [White "Carlsen"]
            [Black "Anand"]
            [Result "1/2-1/2"]

            1. d4 d5 1/2-1/2
        """.trimIndent()

        val entries = PgnParser.splitGames(multiPgn)
        assertEquals(3, entries.size)
        assertEquals("Kasparov – Karpov", entries[0].title)
        assertTrue(entries[0].hasComments)
        assertEquals("Fischer – Spassky", entries[1].title)
        assertTrue(entries[1].hasComments)
        assertEquals("Carlsen – Anand", entries[2].title)
        assertFalse(entries[2].hasComments)

        // Parsing individual game entries preserves comments cleanly
        val game1 = PgnParser.parse(entries[0].rawPgn).getOrThrow()
        assertEquals("Sicilian\n[Not a header inside comment]\nDefense", game1.root.children[0].children[0].comment)
    }

    @Test
    fun tempMovesDoNotMutatePgnAndCanBeDeletedOrCleared() {
        val pgn = """
            [Event "Test"]
            [White "White"]
            [Black "Black"]
            [Result "*"]

            1. e4 e5 2. Nf3 Nc6 *
        """.trimIndent()
        val game = AnalysisGame().apply { tempMovesEnabled = true }
        assertTrue(game.importPgn(pgn).isSuccess)
        val originalExport = game.exportPgn()
        val originalTreeVersion = game.treeVersion

        // Step to 1. e4 and play temporary exploration moves 1...d5 2. exd5
        game.goForward()
        assertEquals("e4", game.activeNode.san)
        assertTrue(game.playMove(game.currentPosition.parseSan("d5")!!))
        assertTrue(game.playMove(game.currentPosition.parseSan("exd5")!!))

        // PGN tree and export must remain completely untouched
        assertEquals(originalTreeVersion, game.treeVersion)
        assertEquals(originalExport, game.exportPgn())
        assertEquals(listOf("d5", "exd5"), game.tempNodes.map { it.san })
        assertEquals(1, game.tempIndex)
        assertEquals("exd5", game.activeNode.san)

        // Prev / Next steps inside the temp list
        game.goBack()
        assertEquals(0, game.tempIndex)
        assertEquals("d5", game.activeNode.san)
        game.goForward()
        assertEquals(1, game.tempIndex)
        assertEquals("exd5", game.activeNode.san)

        // Delete removes current temp move and returns to previous temp move
        game.deleteCurrentTempMove()
        assertEquals(listOf("d5"), game.tempNodes.map { it.san })
        assertEquals(0, game.tempIndex)
        assertEquals("d5", game.activeNode.san)

        // Delete last remaining temp move returns cleanly to the PGN anchor
        game.deleteCurrentTempMove()
        assertFalse(game.hasTempMoves)
        assertEquals(-1, game.tempIndex)
        assertEquals("e4", game.activeNode.san)

        // Clear removes an entire multi-move temp line
        assertTrue(game.playMove(game.currentPosition.parseSan("c5")!!))
        assertTrue(game.playMove(game.currentPosition.parseSan("Nf3")!!))
        assertTrue(game.hasTempMoves)
        game.clearTempMoves()
        assertFalse(game.hasTempMoves)
        assertEquals("e4", game.activeNode.san)
    }

    @Test
    fun selectingPgnMoveClearsTempAndActivatesVariationLine() {
        val pgn = """
            [Event "Variations"]
            [White "White"]
            [Black "Black"]
            [Result "*"]

            1. e4 e5 (1... c5 2. Nf3 d6) 2. Nf3 Nc6 *
        """.trimIndent()
        val game = AnalysisGame().apply { tempMovesEnabled = true }
        assertTrue(game.importPgn(pgn).isSuccess)

        val e4 = game.rootNode.children[0]
        val e5 = e4.children[0]
        val c5 = e4.children[1]
        val varNf3 = c5.children[0]
        val varD6 = varNf3.children[0]

        // Create temporary moves from 1. e4
        game.jumpToNode(e4)
        assertTrue(game.playMove(game.currentPosition.parseSan("d5")!!))
        assertTrue(game.hasTempMoves)

        // Selecting the PGN alternative variation clears temp moves and activates that line
        game.jumpToNode(c5)
        assertFalse(game.hasTempMoves)
        assertEquals(c5.id, game.activeNode.id)

        // Stepping forward follows the variation line
        game.goForward()
        assertEquals(varNf3.id, game.activeNode.id)
        game.goForward()
        assertEquals(varD6.id, game.activeNode.id)

        // Stepping back to the branch point and forward again stays on the activated variation line
        game.jumpToNode(c5)
        game.goBack()
        assertEquals(e4.id, game.activeNode.id)
        game.goForward()
        assertEquals(c5.id, game.activeNode.id)

        // Selecting the mainline move switches the active PGN line back to mainline
        game.jumpToNode(e5)
        game.goBack()
        assertEquals(e4.id, game.activeNode.id)
        game.goForward()
        assertEquals(e5.id, game.activeNode.id)
    }

    @Test
    fun nodePathAndTempMovesRoundTripRestoreExactPosition() {
        val pgn = """
            [Event "Session Save"]
            [White "W"]
            [Black "B"]
            [Result "*"]

            1. e4 e5 (1... c5 2. Nf3 d6) 2. Nf3 Nc6 *
        """.trimIndent()

        // Navigate deep into variation and make 2 temporary moves
        val original = AnalysisGame().apply { tempMovesEnabled = true }
        assertTrue(original.importPgn(pgn).isSuccess)
        val varD6 = original.rootNode.children[0].children[1].children[0].children[0]
        original.jumpToNode(varD6)
        assertTrue(original.playMove(original.currentPosition.parseSan("d4")!!))
        assertTrue(original.playMove(original.currentPosition.parseSan("cxd4")!!))
        original.goBack() // Stop at index 0 (4. d4) inside the 2-move temp line

        val encodedPath = MoveTreePaths.encodePath(original.exportNodePath())
        val encodedTemp = MoveTreePaths.encodeUciMoves(original.exportTempMovesUci())
        val savedTempIndex = original.tempIndex
        val expectedFen = original.currentPosition.toFen()
        val exportedPgn = original.exportPgn()

        // Restore into a fresh AnalysisGame
        val restored = AnalysisGame().apply { tempMovesEnabled = true }
        assertTrue(restored.importPgn(exportedPgn).isSuccess)
        restored.restoreNodePath(MoveTreePaths.decodePath(encodedPath))
        restored.restoreTempMoves(MoveTreePaths.decodeUciMoves(encodedTemp), savedTempIndex)

        assertEquals(listOf(0, 1, 0, 0), restored.exportNodePath())
        assertEquals("d6", restored.currentNode.san)
        assertEquals(listOf("d4", "cxd4"), restored.tempNodes.map { it.san })
        assertEquals(0, restored.tempIndex)
        assertEquals(expectedFen, restored.currentPosition.toFen())
    }

    @Test
    fun openingBookRecognizesOpeningsTranspositionsAndExplorerMoves() {
        val game = AnalysisGame()
        assertTrue(game.importPgn("1. e4 c5 2. Nf3 d6 3. d4 cxd4 4. Nxd4 Nf6 5. Nc3 a6 *").isSuccess)
        game.goToEnd()
        val najdorf = OpeningBook.findOpening(game.currentNode)
        assertNotNull(najdorf)
        assertEquals("B90", najdorf!!.eco)
        assertTrue(najdorf.name.contains("Najdorf"))

        // Explorer from starting position returns e4, d4, c4, Nf3 etc. sorted by book line count
        val startMoves = OpeningBook.exploreFrom(ChessPosition.startingPosition())
        assertTrue(startMoves.isNotEmpty())
        assertTrue(startMoves.any { it.san == "e4" })
        assertTrue(startMoves.any { it.san == "d4" })
        assertTrue(startMoves.first().lineCount >= startMoves.last().lineCount)

        // Transposition check: QGD reached via 1.d4 Nf6 2.c4 e6 3.Nf3 d5
        val trans = AnalysisGame()
        assertTrue(trans.importPgn("1. d4 Nf6 2. c4 e6 3. Nf3 d5 *").isSuccess)
        trans.goToEnd()
        assertNotNull(OpeningBook.findOpening(trans.currentNode))
    }

    @Test
    fun openingBookPickPlayMoveAvoidsImmediateRepeatAndStaysVaried() {
        val startPos = ChessPosition.startingPosition()
        val first = OpeningBook.pickPlayMove(startPos, random = kotlin.random.Random(42))
        assertNotNull(first)
        assertTrue(startPos.legalMoves().any { it.uci == first!!.uci })

        // Excluding the previous choice guarantees a different book move
        val second = OpeningBook.pickPlayMove(
            position = startPos,
            avoidUci = first!!.uci,
            random = kotlin.random.Random(42)
        )
        assertNotNull(second)
        assertTrue(second!!.uci != first.uci)
        assertTrue(startPos.legalMoves().any { it.uci == second.uci })

        // Out of book returns null
        val endgame = AnalysisGame()
        assertTrue(endgame.importFen("4k3/8/8/8/8/8/8/4K3 w - - 0 1").isSuccess)
        assertNull(OpeningBook.pickPlayMove(endgame.currentPosition))

        // Across many picks from the starting position, multiple distinct openings appear
        val rng = kotlin.random.Random(7)
        val seen = mutableSetOf<String>()
        var last: String? = null
        repeat(20) {
            val pick = OpeningBook.pickPlayMove(startPos, avoidUci = last, random = rng)
            assertNotNull(pick)
            seen.add(pick!!.uci)
            last = pick.uci
        }
        assertTrue("Expected at least 3 distinct opening moves, got $seen", seen.size >= 3)
    }

    @Test
    fun moveEvaluatorClassifiesWhiteAndBlackMovesAccurately() {
        val start = ChessPosition.startingPosition()
        val e4Move = start.parseSan("e4")!!
        val afterE4 = start.applyMoveUnchecked(e4Move)

        // Best move matching top engine move
        val best = MoveEvaluator.evaluateMove(
            parentEval = NodeEval(whiteCp = 30, whiteMate = null, bestMoveUci = "e2e4", depth = 12),
            currentEval = NodeEval(whiteCp = 28, whiteMate = null, bestMoveUci = "e7e5", depth = 12),
            parentPos = start,
            playedMove = e4Move
        )
        assertEquals(MoveQuality.BEST, best?.quality)

        // White blunder dropping 350cp
        val blunder = MoveEvaluator.evaluateMove(
            parentEval = NodeEval(whiteCp = 100, whiteMate = null, bestMoveUci = "d2d4", depth = 12),
            currentEval = NodeEval(whiteCp = -250, whiteMate = null, bestMoveUci = "e7e5", depth = 12),
            parentPos = start,
            playedMove = e4Move
        )
        assertEquals(MoveQuality.BLUNDER, blunder?.quality)
        assertEquals("d4", blunder?.bestMoveSan)

        // Black mistake allowing White eval to jump +180cp
        val e5Move = afterE4.parseSan("e5")!!
        val blackMistake = MoveEvaluator.evaluateMove(
            parentEval = NodeEval(whiteCp = 20, whiteMate = null, bestMoveUci = "c7c5", depth = 12),
            currentEval = NodeEval(whiteCp = 200, whiteMate = null, bestMoveUci = "d2d4", depth = 12),
            parentPos = afterE4,
            playedMove = e5Move
        )
        assertEquals(MoveQuality.MISTAKE, blackMistake?.quality)
        assertEquals("c5", blackMistake?.bestMoveSan)

        // Still-winning move (+9.0 -> +6.5) should not be flagged as a blunder
        val stillWinning = MoveEvaluator.evaluateMove(
            parentEval = NodeEval(whiteCp = 900, whiteMate = null, bestMoveUci = "d2d4", depth = 12),
            currentEval = NodeEval(whiteCp = 650, whiteMate = null, bestMoveUci = "e7e5", depth = 12),
            parentPos = start,
            playedMove = e4Move
        )
        assertEquals(MoveQuality.GOOD, stillWinning?.quality)

        // Slower forced mate (+M2 -> +M5) is not a blunder
        val slowerMate = MoveEvaluator.evaluateMove(
            parentEval = NodeEval(whiteCp = null, whiteMate = 2, bestMoveUci = "d2d4", depth = 12),
            currentEval = NodeEval(whiteCp = null, whiteMate = 5, bestMoveUci = "e7e5", depth = 12),
            parentPos = start,
            playedMove = e4Move
        )
        assertEquals(MoveQuality.GOOD, slowerMate?.quality)

        // Dropping a forced mate to a losing position is a blunder
        val lostMate = MoveEvaluator.evaluateMove(
            parentEval = NodeEval(whiteCp = null, whiteMate = 2, bestMoveUci = "d2d4", depth = 12),
            currentEval = NodeEval(whiteCp = -150, whiteMate = null, bestMoveUci = "e7e5", depth = 12),
            parentPos = start,
            playedMove = e4Move
        )
        assertEquals(MoveQuality.BLUNDER, lostMate?.quality)
    }

    @Test
    fun detectImportFormatAutoDetectsFenPgnAndEmpty() {
        assertEquals(ImportFormat.EMPTY, detectImportFormat("   "))
        assertEquals(
            ImportFormat.FEN,
            detectImportFormat("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1")
        )
        assertEquals(
            ImportFormat.FEN,
            detectImportFormat("k6R/8/8/3Q4/8/8/8/7K w - - 0 1")
        )
        assertEquals(
            ImportFormat.PGN,
            detectImportFormat("1. e4 e5 2. Nf3 Nc6 *")
        )
        assertEquals(
            ImportFormat.PGN,
            detectImportFormat("[Event \"Test\"]\n[White \"A\"]\n[Black \"B\"]\n\n1. d4 d5 1/2-1/2")
        )
    }

    @Test
    fun pgnHandlesNullMovesProperly() {
        val pgn = "1. e4 -- 2. d4 -- 3. e5 *"
        val game = AnalysisGame()
        assertTrue(game.importPgn(pgn).isSuccess)
        game.goForward() // 1. e4
        assertEquals("e4", game.activeNode.san)
        assertNotNull(game.lastMove)

        game.goForward() // 1... --
        assertEquals("--", game.activeNode.san)
        assertTrue(game.activeNode.move?.isNullMove == true)
        assertNull(game.lastMove)
        assertEquals(PieceColor.WHITE, game.currentPosition.sideToMove)
        assertNull(game.currentPosition.enPassantSquare)
        assertEquals(2, game.currentPosition.fullMoveNumber)

        val exported = game.exportPgn()
        assertTrue(exported.contains("1. e4 --"))
        val reparsed = PgnParser.parse(exported).getOrThrow()
        assertEquals("--", reparsed.root.children[0].children[0].san)

        // Null move while in check must be rejected
        val inCheckPgn = """
            [SetUp "1"]
            [FEN "4k3/8/8/8/8/8/4Q3/4K3 b - - 0 1"]

            1... -- *
        """.trimIndent()
        assertTrue(PgnParser.parse(inCheckPgn).isFailure)
    }

    @Test
    fun pgnParserFixesGluedNagsBomVariationCommentsAndErrors() {
        // UTF-8 BOM + glued NAGs + % escape line + inline headers + legacy e.p.
        val pgn = "\uFEFF% generated header comment\n" +
            "[Event \"Test\"][Site \"Local\"]\n" +
            "[Result \"*\"]\n\n" +
            "1. e4\$1 e5\$14 ({Better is} 1... c5\$10) 2. Nf3 Nc6 3. d4 d5 4. e5 d4 5. c4 dxc3 e.p. *"
        val parsed = PgnParser.parse(pgn).getOrThrow()
        assertEquals("Test", parsed.headers["Event"])
        assertEquals("Local", parsed.headers["Site"])

        val e4 = parsed.root.children[0]
        assertEquals(listOf(1), e4.nags)
        val e5 = e4.children[0]
        assertEquals(listOf(14), e5.nags)
        assertEquals("", e4.comment) // Pre-move variation comment must NOT attach to e4

        val c5 = e4.children[1]
        assertEquals("Better is", c5.comment)
        assertEquals(listOf(10), c5.nags)
        assertEquals("=", c5.nagSymbols)

        // Unmatched parentheses must fail
        assertTrue(PgnParser.parse("1. e4 (1. d4 *").isFailure)
        assertTrue(PgnParser.parse("1. e4 ) *").isFailure)

        // Invalid board position in FEN header must fail
        val badFenPgn = """
            [SetUp "1"]
            [FEN "4k3/4K3/8/8/8/8/8/8 w - - 0 1"]

            *
        """.trimIndent()
        assertTrue(PgnParser.parse(badFenPgn).isFailure)
    }

    @Test
    fun pgnSplitGamesHandlesHeaderlessGamesAndHeaderPunctuation() {
        val headerless = """
            1. e4 e5 1-0

            1. d4 d5 0-1
        """.trimIndent()
        val entries = PgnParser.splitGames(headerless)
        assertEquals(2, entries.size)
        assertEquals("e4", PgnParser.parse(entries[0].rawPgn).getOrThrow().root.children[0].san)
        assertEquals("d4", PgnParser.parse(entries[1].rawPgn).getOrThrow().root.children[0].san)

        val headerWithSemicolon = """
            [Event "Semi; Final {A}"]
            [Result "*"]

            1. e4 e5 *
        """.trimIndent()
        val single = PgnParser.splitGames(headerWithSemicolon)
        assertEquals(1, single.size)
        assertFalse(single[0].hasComments)
    }

    @Test
    fun pgnExportStrSetupCommentSanitizationResultOverrideAndWrapping() {
        // Check stale Result "*" overridden when game ends in checkmate
        val scholarsMate = """
            [Result "*"]

            1. e4 e5 2. Qh5 Nc6 3. Bc4 Nf6 4. Qxf7# *
        """.trimIndent()
        val game = AnalysisGame()
        assertTrue(game.importPgn(scholarsMate).isSuccess)
        game.goToEnd()
        val exported = game.exportPgn()
        assertTrue(exported.contains("[Event \"?\"]"))
        assertTrue(exported.contains("[Site \"?\"]"))
        assertTrue(exported.contains("[Date \"????.??.??\"]"))
        assertTrue(exported.contains("[Round \"?\"]"))
        assertTrue(exported.contains("[White \"?\"]"))
        assertTrue(exported.contains("[Black \"?\"]"))
        assertTrue(exported.contains("[Result \"1-0\"]"))
        assertTrue(exported.trimEnd().endsWith("1-0"))

        // Existing FEN without SetUp gets SetUp "1", and '}' in comment is sanitized
        val fenPgn = """
            [FEN "4k3/8/8/8/8/8/4P3/4K3 w - - 0 1"]
            [Result "*"]

            1. e4 *
        """.trimIndent()
        val fenGame = AnalysisGame()
        assertTrue(fenGame.importPgn(fenPgn).isSuccess)
        fenGame.rootNode.children[0].comment = "close } brace"
        val fenExport = fenGame.exportPgn()
        assertTrue(fenExport.contains("[SetUp \"1\"]"))
        val reparsedFen = PgnParser.parse(fenExport).getOrThrow()
        assertEquals("close ) brace", reparsedFen.root.children[0].comment)

        // Long movetext wraps cleanly
        val longPgn = "1. e4 e5 2. Nf3 Nc6 3. Bb5 a6 4. Ba4 Nf6 5. O-O Be7 6. Re1 b5 7. Bb3 d6 " +
            "8. c3 O-O 9. h3 Nb8 10. d4 Nbd7 11. Nbd2 Bb7 12. Bc2 Re8 13. Nf1 Bf8 14. Ng3 g6 *"
        val longParsed = PgnParser.parse(longPgn).getOrThrow()
        val longExport = PgnParser.export(longParsed.root, longParsed.headers)
        val movetextLines = longExport.substringAfter("\n\n").lines()
        assertTrue(movetextLines.size > 1)
        assertTrue(movetextLines.all { it.length <= 80 })
        assertTrue(PgnParser.parse(longExport).isSuccess)
    }

    @Test
    fun sanRejectsIncompletePromotionMixedCastlingAndDuplicateDisambiguation() {
        val promoPos = ChessPosition.fromFen("k7/4P3/8/8/8/8/8/4K3 w - - 0 1").getOrThrow()
        assertNull(promoPos.parseSan("e8"))
        assertNotNull(promoPos.parseSan("e8=Q"))

        val castlePos = ChessPosition.fromFen("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1").getOrThrow()
        assertNotNull(castlePos.parseSan("O-O"))
        assertNotNull(castlePos.parseSan("0-0"))
        assertNull(castlePos.parseSan("0-O"))

        val knightsPos = ChessPosition.fromFen("4k3/8/8/8/8/5N2/8/1N2K3 w - - 0 1").getOrThrow()
        assertNull(knightsPos.parseSan("NNd2"))
        assertNull(knightsPos.parseSan("Nxxd2"))
    }

    @Test
    fun pgnHandlesLichessEvalClockArrowsMultilineBracketsNagsAndQuirks() {
        val lichessPgn = """
            ; exported from lichess.org
            [Event "Rated Blitz
            Tournament"] ; round 1
            [Site "https://lichess.org/abcd1234"]
            [Result "½-½"]

            1. e4 { [%eval 0.25] [%clk 0:03:00]
            [%cal Gg1f3,Re2e4]
            % win prob note inside comment
            Opening move } ... e5 { [%eval 0.22] }
            2. Nf3 ! Nc6 !! 3. Bb5 ‼ a6 +- 4. Ba4 ± Nf6 = 5. O-O ∞ Be7 N
            6. Re1 [engine +0.35/20
            depth 20] b5!+-
            (6... d6 $0 7. c3 o-o { [%eval #3] })
            7. Bb3 Z0 8. c3*
        """.trimIndent()

        val parsed = PgnParser.parse(lichessPgn).getOrThrow()
        assertEquals("Rated Blitz\nTournament", parsed.headers["Event"])

        val e4 = parsed.root.children[0]
        assertTrue(e4.comment.contains("% win prob note inside comment"))
        val e4Ann = PgnParser.parseCommentAnnotations(e4.comment)
        assertEquals("0.25", e4Ann.evalText)
        assertEquals("0:03:00", e4Ann.clockText)
        assertEquals("% win prob note inside comment\nOpening move", e4Ann.humanText)

        val e5 = e4.children[0]
        val e5Ann = PgnParser.parseCommentAnnotations(e5.comment)
        assertEquals("0.22", e5Ann.evalText)
        assertEquals("", e5Ann.humanText)

        val nf3 = e5.children[0]
        assertEquals(listOf(1), nf3.nags) // standalone "!"
        val nc6 = nf3.children[0]
        assertEquals(listOf(3), nc6.nags) // standalone "!!"
        val bb5 = nc6.children[0]
        assertEquals(listOf(3), bb5.nags) // standalone "‼"
        val a6 = bb5.children[0]
        assertEquals(listOf(18), a6.nags) // standalone "+-"
        val ba4 = a6.children[0]
        assertEquals(listOf(16), ba4.nags) // standalone "±"
        val nf6 = ba4.children[0]
        assertEquals(listOf(10), nf6.nags) // standalone "="
        val oo = nf6.children[0]
        assertEquals(listOf(13), oo.nags) // standalone "∞"
        val be7 = oo.children[0]
        assertEquals(listOf(146), be7.nags) // standalone "N"

        // Sideline with lowercase o-o and [$0] check + mainline $0 check
        val re1 = be7.children[0]
        assertEquals("engine +0.35/20\ndepth 20", re1.comment)
        val b5 = re1.children[0]
        assertEquals(listOf(1, 18), b5.nags)

        val d6Var = re1.children[1]
        assertTrue(d6Var.nags.isEmpty())
        val blackCastle = d6Var.children[0].children[0]
        assertEquals("O-O", blackCastle.san)
        assertEquals("#3", PgnParser.parseCommentAnnotations(blackCastle.comment).evalText)

        // Null move alias Z0 + glued '*' result token
        val bb3 = b5.children[0]
        val nullNode = bb3.children[0]
        assertEquals("--", nullNode.san)
        assertTrue(nullNode.move?.isNullMove == true)
        val c3 = nullNode.children[0]
        assertEquals("c3", c3.san)
    }

    @Test
    fun pgnSplitGamesHandlesHeaderOnlyEmptyGamesAndGluedAsterisk() {
        val multi = """
            [Event "Bye Game"]
            [Result "*"]

            [Event "Short"]
            [Result "*"]

            1. e4 e5*

            [Event "Third"]
            [Result "1-0"]

            1. d4 d5 1-0
        """.trimIndent()
        val entries = PgnParser.splitGames(multi)
        assertEquals(3, entries.size)
        assertEquals("Bye Game", entries[0].headers["Event"])
        assertEquals("Short", entries[1].headers["Event"])
        assertEquals("Third", entries[2].headers["Event"])
        assertEquals("e5", PgnParser.parse(entries[1].rawPgn).getOrThrow().root.children[0].children[0].san)
    }

    @Test
    fun pgnAppearanceSettingsClampFontSizeAndResolvePalettes() {
        val settings = BoardSettings()
        assertEquals(BoardSettings.DEFAULT_PGN_FONT_SIZE_SP, settings.pgnFontSizeSp)
        assertEquals(PgnColorPalette.AUTO, settings.pgnColorPalette)

        settings.updatePgnFontSizeSp(2)
        assertEquals(BoardSettings.MIN_PGN_FONT_SIZE_SP, settings.pgnFontSizeSp)
        settings.updatePgnFontSizeSp(99)
        assertEquals(BoardSettings.MAX_PGN_FONT_SIZE_SP, settings.pgnFontSizeSp)
        settings.updatePgnFontSizeSp(18)
        assertEquals(18, settings.pgnFontSizeSp)

        settings.updatePgnColorPalette(PgnColorPalette.PAPER)
        assertEquals(PgnColorPalette.PAPER, settings.pgnColorPalette)
        assertEquals(PgnColorPalette.AUTO, PgnColorPalette.fromName("UNKNOWN"))

        settings.updateAppTheme(AppTheme.OCEAN)
        assertEquals(AppTheme.OCEAN, settings.appTheme)
    }

    @Test
    fun detectPieceMoveAnimationHandlesForwardAndBackwardCapturesEpCastleAndPromo() {
        // 1. Forward capture & backward capture restore
        val beforeCap = ChessPosition.fromFen("4k3/8/8/4p3/8/5N2/8/4K3 w - - 0 1").getOrThrow()
        val capMove = beforeCap.parseSan("Nxe5")!!
        val afterCap = beforeCap.applyMoveUnchecked(capMove)

        val fwdCap = detectPieceMoveAnimation(beforeCap, afterCap, null, capMove, MoveAnimationType.SLIDE)
        assertNotNull(fwdCap)
        assertEquals(Square.fromAlgebraic("f3"), fwdCap!!.from)
        assertEquals(Square.fromAlgebraic("e5"), fwdCap.to)
        assertEquals(PieceType.PAWN, fwdCap.capturedPiece?.type)
        assertEquals(Square.fromAlgebraic("e5"), fwdCap.capturedSquare)

        val bwdCap = detectPieceMoveAnimation(afterCap, beforeCap, capMove, null, MoveAnimationType.FADE)
        assertNotNull(bwdCap)
        assertEquals(Square.fromAlgebraic("e5"), bwdCap!!.from)
        assertEquals(Square.fromAlgebraic("f3"), bwdCap.to)
        assertEquals(PieceType.PAWN, bwdCap.restoredPiece?.type)
        assertEquals(Square.fromAlgebraic("e5"), bwdCap.restoredSquare)

        // 2. En passant forward & backward
        val beforeEp = ChessPosition.fromFen("4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1").getOrThrow()
        val epMove = beforeEp.parseSan("exd6")!!
        val afterEp = beforeEp.applyMoveUnchecked(epMove)

        val fwdEp = detectPieceMoveAnimation(beforeEp, afterEp, null, epMove, MoveAnimationType.SLIDE)
        assertNotNull(fwdEp)
        assertEquals(Square.fromAlgebraic("d5"), fwdEp!!.capturedSquare)

        val bwdEp = detectPieceMoveAnimation(afterEp, beforeEp, epMove, null, MoveAnimationType.SLIDE)
        assertNotNull(bwdEp)
        assertEquals(Square.fromAlgebraic("d5"), bwdEp!!.restoredSquare)
        assertEquals(PieceType.PAWN, bwdEp.restoredPiece?.type)

        // 3. Castling forward & backward (rook coordinates included for FADE/SLIDE)
        val beforeCastle = ChessPosition.fromFen("4k3/8/8/8/8/8/8/4K2R w K - 0 1").getOrThrow()
        val castleMove = beforeCastle.parseSan("O-O")!!
        val afterCastle = beforeCastle.applyMoveUnchecked(castleMove)

        val fwdCastle = detectPieceMoveAnimation(beforeCastle, afterCastle, null, castleMove, MoveAnimationType.FADE)
        assertNotNull(fwdCastle)
        assertEquals(Square.H1, fwdCastle!!.rookFrom)
        assertEquals(Square.F1, fwdCastle.rookTo)

        val bwdCastle = detectPieceMoveAnimation(afterCastle, beforeCastle, castleMove, null, MoveAnimationType.FADE)
        assertNotNull(bwdCastle)
        assertEquals(Square.F1, bwdCastle!!.rookFrom)
        assertEquals(Square.H1, bwdCastle.rookTo)

        // 4. Backward promotion tracks fadeFromPiece (Queen -> Pawn)
        val beforePromo = ChessPosition.fromFen("k7/4P3/8/8/8/8/8/4K3 w - - 0 1").getOrThrow()
        val promoMove = beforePromo.parseSan("e8=Q")!!
        val afterPromo = beforePromo.applyMoveUnchecked(promoMove)
        val bwdPromo = detectPieceMoveAnimation(afterPromo, beforePromo, promoMove, null, MoveAnimationType.FADE)
        assertNotNull(bwdPromo)
        assertEquals(PieceType.QUEEN, bwdPromo!!.fadeFromPiece?.type)
        assertEquals(PieceType.PAWN, bwdPromo.piece.type)
    }

    @Test
    fun positionKeyFastEpAndOpeningWarmUpWorkAccurately() {
        // Legal en passant includes ep square in key; pinned en passant excludes it
        val legalEp = ChessPosition.fromFen("4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1").getOrThrow()
        assertTrue(legalEp.positionKey().endsWith(" d6"))

        val pinnedEp = ChessPosition.fromFen("4k3/8/8/r2pP2K/8/8/8/8 w - d6 0 1").getOrThrow()
        assertTrue(pinnedEp.positionKey().endsWith(" -"))

        OpeningBook.warmUp()
        assertTrue(OpeningBook.isReady)
        val parsed = PgnParser.parse("1. e4 c5 2. Nf3 d6 *").getOrThrow()
        val game = AnalysisGame()
        game.applyParsedPgn(parsed)
        game.goToEnd()
        val info = OpeningBook.findOpeningIfReady(game.currentNode)
        assertNotNull(info)
        assertEquals("B50", info?.eco)
    }
}
