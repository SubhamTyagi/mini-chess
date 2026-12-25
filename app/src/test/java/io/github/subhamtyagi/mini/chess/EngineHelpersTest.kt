package io.github.subhamtyagi.mini.chess

import fr.axl_lvy.stockfish_multiplatform.Score
import io.github.subhamtyagi.mini.chess.chess.AnalysisGame
import io.github.subhamtyagi.mini.chess.chess.ChessPosition
import io.github.subhamtyagi.mini.chess.chess.GameStatus
import io.github.subhamtyagi.mini.chess.chess.PieceColor
import io.github.subhamtyagi.mini.chess.chess.PieceType
import io.github.subhamtyagi.mini.chess.chess.Square
import io.github.subhamtyagi.mini.chess.chess.engine.EngineHelpers
import io.github.subhamtyagi.mini.chess.chess.engine.GameMode
import io.github.subhamtyagi.mini.chess.chess.engine.PlaySideChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineHelpersTest {

    @Test
    fun normalizeScoreConvertsToWhitePerspective() {
        assertEquals(150 to null, EngineHelpers.normalizeScoreForWhite(Score.Cp(150), PieceColor.WHITE))
        assertEquals(-150 to null, EngineHelpers.normalizeScoreForWhite(Score.Cp(150), PieceColor.BLACK))
        assertEquals(null to 3, EngineHelpers.normalizeScoreForWhite(Score.Mate(3), PieceColor.WHITE))
        assertEquals(null to -3, EngineHelpers.normalizeScoreForWhite(Score.Mate(3), PieceColor.BLACK))
        assertEquals(null to null, EngineHelpers.normalizeScoreForWhite(null, PieceColor.WHITE))
    }

    @Test
    fun formatEvalAndBarFraction() {
        assertEquals("+1.5", EngineHelpers.formatEval(150, null))
        assertEquals("-0.4", EngineHelpers.formatEval(-40, null))
        assertEquals("0.0", EngineHelpers.formatEval(0, null))
        assertEquals("+M3", EngineHelpers.formatEval(null, 3))
        assertEquals("-M2", EngineHelpers.formatEval(null, -2))

        assertEquals(1f, EngineHelpers.evalBarFraction(null, 1), 0.001f)
        assertEquals(0f, EngineHelpers.evalBarFraction(null, -1), 0.001f)
        assertEquals(0.5f, EngineHelpers.evalBarFraction(0, null), 0.01f)
        assertTrue(EngineHelpers.evalBarFraction(400, null) > 0.75f)
        assertTrue(EngineHelpers.evalBarFraction(-400, null) < 0.25f)
    }

    @Test
    fun parseUciMoveAndPvToSan() {
        val start = ChessPosition.startingPosition()
        val e4 = EngineHelpers.parseUciMove(start, "e2e4")
        assertNotNull(e4)
        assertEquals("e4", start.toSan(e4!!))
        assertNull(EngineHelpers.parseUciMove(start, "(none)"))
        assertNull(EngineHelpers.parseUciMove(start, "e2e5"))

        val pvSan = EngineHelpers.pvUciToSan(start, listOf("e2e4", "e7e5", "g1f3", "b8c6"))
        assertEquals(listOf("e4", "e5", "Nf3", "Nc6"), pvSan)

        // Promotion UCI move
        val promoPos = ChessPosition.fromFen("4k3/P7/8/8/8/8/8/4K3 w - - 0 1").getOrThrow()
        val promoMove = EngineHelpers.parseUciMove(promoPos, "a7a8n")
        assertNotNull(promoMove)
        assertEquals(PieceType.KNIGHT, promoMove!!.promotion)
    }

    @Test
    fun playModeLocksTurnsAndSupportsTakeback() {
        val game = AnalysisGame()
        game.startPlayVsEngine(PlaySideChoice.WHITE, fromCurrentPosition = false)
        assertEquals(GameMode.PLAY_VS_ENGINE, game.gameMode)
        assertEquals(PieceColor.WHITE, game.playerColor)
        assertTrue(game.isUserTurn)

        // User plays e2-e4
        game.onSquareTap(Square.fromAlgebraic("e2")!!)
        game.onSquareTap(Square.fromAlgebraic("e4")!!)
        assertEquals("e4", game.currentNode.san)
        assertFalse("After White moves, user cannot move Black pieces", game.isUserTurn)

        // Tapping Black pawn does nothing while waiting for engine
        game.onSquareTap(Square.fromAlgebraic("e7")!!)
        assertNull(game.selectedSquare)

        // Simulated engine reply e7-e5
        assertTrue(game.playMoveFromUci("e7e5"))
        assertTrue(game.isUserTurn)

        // Takeback removes both engine reply and user move
        assertTrue(game.takebackInPlayMode())
        assertTrue(game.currentNode.isRoot)
        assertTrue(game.isUserTurn)

        game.exitPlayMode()
        assertEquals(GameMode.ANALYSIS, game.gameMode)
    }

    @Test
    fun resignEndsPlayGameAndExportsResult() {
        val game = AnalysisGame()
        game.startPlayVsEngine(PlaySideChoice.WHITE, fromCurrentPosition = false)
        game.onSquareTap(Square.fromAlgebraic("e2")!!)
        game.onSquareTap(Square.fromAlgebraic("e4")!!)

        game.resignPlayGame()
        assertEquals(GameStatus.RESIGNED_WHITE, game.gameStatus())
        assertTrue(game.gameStatus().isGameOver)
        assertFalse(game.isUserTurn)
        assertTrue(game.exportPgn().contains("[Result \"0-1\"]"))

        game.exitPlayMode()
        assertEquals(GameMode.ANALYSIS, game.gameMode)
        assertNull(game.resignedBy)
    }

    @Test
    fun clockTimeAllocationAndFormatting() {
        assertEquals("∞", EngineHelpers.depthLabel(0))
        assertEquals("20", EngineHelpers.depthLabel(20))
        assertEquals("500ms", EngineHelpers.moveTimeLabel(500L))
        assertEquals("2s", EngineHelpers.moveTimeLabel(2000L))
        assertEquals("1.5s", EngineHelpers.moveTimeLabel(1500L))
        assertEquals("5:00", EngineHelpers.formatClock(300_000L))
        assertEquals("0:45", EngineHelpers.formatClock(45_000L))
        assertEquals("0:00", EngineHelpers.formatClock(0L))

        val moveTime = EngineHelpers.computeClockMoveTimeMs(300_000L, 3_000L)
        assertTrue(moveTime in 10_000L..15_000L)
        val lowTime = EngineHelpers.computeClockMoveTimeMs(1_000L, 0L)
        assertTrue(lowTime in 150L..250L)
    }
}
