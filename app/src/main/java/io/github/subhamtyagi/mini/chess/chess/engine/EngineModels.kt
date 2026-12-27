package io.github.subhamtyagi.mini.chess.chess.engine

import fr.axl_lvy.stockfish_multiplatform.Score
import io.github.subhamtyagi.mini.chess.chess.ChessPosition
import io.github.subhamtyagi.mini.chess.chess.Move
import io.github.subhamtyagi.mini.chess.chess.PieceColor
import io.github.subhamtyagi.mini.chess.chess.PieceType
import io.github.subhamtyagi.mini.chess.chess.Square
import kotlin.math.exp

enum class GameMode {
    ANALYSIS,
    PLAY_VS_ENGINE
}

enum class EngineState {
    STOPPED,
    STARTING,
    READY,
    THINKING,
    ERROR
}

enum class PlaySideChoice(val label: String) {
    WHITE("White"),
    RANDOM("Random"),
    BLACK("Black")
}

enum class EngineStrengthMode(val label: String) {
    ELO("Elo"),
    SKILL("Skill"),
    MAX("Max");

    companion object {
        fun fromName(name: String?): EngineStrengthMode =
            entries.firstOrNull { it.name == name } ?: ELO
    }
}

enum class PlayTimeControlMode(val label: String) {
    MOVE_TIME("Move Time"),
    DEPTH("Depth"),
    CLOCK("Clock");

    companion object {
        fun fromName(name: String?): PlayTimeControlMode =
            entries.firstOrNull { it.name == name } ?: MOVE_TIME
    }
}

data class ClockPreset(
    val label: String,
    val baseMs: Long,
    val incrementMs: Long
)

data class EngineLine(
    val multiPv: Int,
    val depth: Int,
    val whiteCp: Int?,
    val whiteMate: Int?,
    val pvUci: List<String>,
    val pvSan: List<String>
) {
    val evalText: String
        get() = EngineHelpers.formatEval(whiteCp, whiteMate)

    val bestMoveUci: String?
        get() = pvUci.firstOrNull()

    val lineText: String
        get() = pvSan.take(6).joinToString(" ")
}

object EngineHelpers {
    /**
     * Converts a UCI [Score] (which is always relative to [sideToMove]) into White's perspective.
     * Positive = White better, negative = Black better.
     */
    fun normalizeScoreForWhite(score: Score?, sideToMove: PieceColor): Pair<Int?, Int?> {
        if (score == null) return null to null
        val sign = if (sideToMove == PieceColor.WHITE) 1 else -1
        return when (score) {
            is Score.Cp -> (score.centipawns * sign) to null
            is Score.Mate -> null to (score.moves * sign)
        }
    }

    fun formatEval(whiteCp: Int?, whiteMate: Int?): String {
        if (whiteMate != null) {
            return when {
                whiteMate > 0 -> "+M$whiteMate"
                whiteMate < 0 -> "-M${-whiteMate}"
                whiteCp != null && whiteCp > 0 -> "1-0"
                whiteCp != null && whiteCp < 0 -> "0-1"
                else -> "M0"
            }
        }
        if (whiteCp == null) return "0.0"
        val pawns = whiteCp / 100.0
        val sign = if (pawns > 0.0) "+" else ""
        return "$sign${String.format(java.util.Locale.US, "%.1f", pawns)}"
    }

    /**
     * Maps evaluation from White's perspective to the White portion (0f..1f) of the eval bar.
     */
    fun evalBarFraction(whiteCp: Int?, whiteMate: Int?): Float {
        if (whiteMate != null) {
            return when {
                whiteMate > 0 -> 1f
                whiteMate < 0 -> 0f
                else -> 0.5f
            }
        }
        if (whiteCp == null) return 0.5f
        val clamped = whiteCp.coerceIn(-1200, 1200)
        // Smooth logistic curve matching Lichess-style eval bar feel (~400cp ≈ 0.78).
        val winProb = 1.0 / (1.0 + exp(-0.00368208 * clamped))
        return winProb.toFloat().coerceIn(0.03f, 0.97f)
    }

    fun parseUciMove(position: ChessPosition, uci: String): Move? {
        val clean = uci.trim().lowercase()
        if (clean.length !in 4..5 || clean == "(none)" || clean == "0000") return null
        val from = Square.fromAlgebraic(clean.substring(0, 2)) ?: return null
        val to = Square.fromAlgebraic(clean.substring(2, 4)) ?: return null
        val promo = if (clean.length == 5) PieceType.fromChar(clean[4]) else null
        return position.legalMovesFrom(from).firstOrNull {
            it.to == to && (promo == null || it.promotion == promo)
        }
    }

    fun pvUciToSan(startPosition: ChessPosition, pvUci: List<String>, maxMoves: Int = 8): List<String> {
        val result = ArrayList<String>(minOf(pvUci.size, maxMoves))
        var pos = startPosition
        for (uci in pvUci) {
            if (result.size >= maxMoves) break
            val move = parseUciMove(pos, uci) ?: break
            result.add(pos.toSan(move))
            pos = pos.applyMoveUnchecked(move)
        }
        return result
    }

    fun eloLabel(elo: Int): String = if (elo >= 3200) "Max" else elo.toString()

    fun depthLabel(depth: Int): String = if (depth <= 0) "∞" else "$depth"

    fun moveTimeLabel(ms: Long): String = when {
        ms >= 1000L && ms % 1000L == 0L -> "${ms / 1000L}s"
        ms >= 1000L -> "${String.format(java.util.Locale.US, "%.1f", ms / 1000.0)}s"
        else -> "${ms}ms"
    }

    fun formatClock(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L) + 999L) / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format(java.util.Locale.US, "%d:%02d", minutes, seconds)
    }

    fun computeClockMoveTimeMs(remainingMs: Long, incrementMs: Long): Long {
        if (remainingMs <= 0L) return 150L
        val baseAlloc = (remainingMs / 28L) + (incrementMs * 3L / 4L)
        val maxAlloc = (remainingMs / 4L).coerceAtLeast(150L)
        return baseAlloc.coerceIn(150L, maxAlloc)
    }

    val CLOCK_PRESETS = listOf(
        ClockPreset("1+0", 60_000L, 0L),
        ClockPreset("3+2", 180_000L, 2_000L),
        ClockPreset("5+3", 300_000L, 3_000L),
        ClockPreset("10+0", 600_000L, 0L),
        ClockPreset("15+10", 900_000L, 10_000L),
        ClockPreset("30+0", 1_800_000L, 0L)
    )

    val ANALYSIS_DEPTH_OPTIONS = listOf(8, 10, 12, 14, 16, 18, 20, 22, 24, 26, 28, 0)
    val MULTIPV_OPTIONS = listOf(1, 2, 3, 4, 5)
    val HASH_OPTIONS = listOf(16, 32, 64, 128, 256, 512)
    val ELO_OPTIONS = listOf(1320, 1500, 1700, 1800, 2000, 2200, 2400, 2600, 2800, 3000)
    val SKILL_OPTIONS = listOf(0, 3, 6, 9, 12, 15, 18, 20)
    val MOVE_TIME_OPTIONS = listOf(200L, 500L, 1000L, 1500L, 2000L, 3000L, 5000L, 10000L)
    val PLAY_DEPTH_OPTIONS = listOf(6, 8, 10, 12, 14, 16, 18, 20, 22)

    fun availableThreadOptions(): List<Int> {
        val maxCores = Runtime.getRuntime().availableProcessors().coerceIn(1, 8)
        return (1..maxCores).toList()
    }
}
