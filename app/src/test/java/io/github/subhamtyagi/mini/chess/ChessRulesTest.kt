package io.github.subhamtyagi.mini.chess

import io.github.subhamtyagi.mini.chess.chess.AnalysisGame
import io.github.subhamtyagi.mini.chess.chess.ArrowColor
import io.github.subhamtyagi.mini.chess.chess.ArrowColorMode
import io.github.subhamtyagi.mini.chess.chess.ChessPosition
import io.github.subhamtyagi.mini.chess.chess.GameStatus
import io.github.subhamtyagi.mini.chess.chess.PgnParser
import io.github.subhamtyagi.mini.chess.chess.PieceColor
import io.github.subhamtyagi.mini.chess.chess.PieceType
import io.github.subhamtyagi.mini.chess.chess.Square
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
        assertEquals("c5", c5.parent!!.children[1].san)

        game.promoteVariation(c5)
        assertEquals("c5", c5.parent!!.children[0].san)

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

        // Invalid moves are rejected
        assertFalse("Pawn cannot push 3 squares", game.toggleArrow(e2, e5, ArrowColor.GREEN))
        assertFalse("Rook cannot jump over pawn", game.toggleArrow(a1, a4, ArrowColor.GREEN))
        assertFalse("Empty square cannot draw move arrow", game.toggleArrow(d4, d5, ArrowColor.BLUE))
        assertFalse("Cannot capture own piece", game.toggleArrow(a1, Square.fromAlgebraic("a2")!!, ArrowColor.GREEN))
        assertFalse("Knight cannot move like bishop", game.toggleArrow(g8, Square.fromAlgebraic("e6")!!, ArrowColor.RED))
        assertEquals(3, game.arrows.size)
    }
}
