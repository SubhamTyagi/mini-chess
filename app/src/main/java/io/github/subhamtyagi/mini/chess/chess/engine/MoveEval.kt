package io.github.subhamtyagi.mini.chess.chess.engine

import io.github.subhamtyagi.mini.chess.chess.ChessPosition
import io.github.subhamtyagi.mini.chess.chess.Move
import io.github.subhamtyagi.mini.chess.chess.PieceColor
import kotlin.math.abs
import kotlin.math.exp

data class NodeEval(
    val whiteCp: Int?,
    val whiteMate: Int?,
    val bestMoveUci: String?,
    val depth: Int
) {
    val evalText: String
        get() = EngineHelpers.formatEval(whiteCp, whiteMate)

    /**
     * Single comparable centipawn value from White's perspective (mates mapped to ±10000).
     */
    fun whiteScoreCp(): Int? = when {
        whiteMate != null -> {
            val isWhiteMate = whiteMate > 0 || (whiteMate == 0 && (whiteCp ?: 0) >= 0)
            val dist = abs(whiteMate).coerceAtMost(50)
            if (isWhiteMate) 10_000 - dist * 100 else -10_000 + dist * 100
        }
        else -> whiteCp
    }

    /**
     * Expected win percentage for White (0.0..100.0) using the same logistic curve as the eval bar.
     */
    fun whiteWinPercent(): Double? {
        if (whiteMate != null) {
            val isWhiteMate = whiteMate > 0 || (whiteMate == 0 && (whiteCp ?: 0) >= 0)
            return if (isWhiteMate) 100.0 else 0.0
        }
        val cp = whiteCp ?: return null
        val clamped = cp.coerceIn(-1200, 1200)
        return 100.0 / (1.0 + exp(-0.00368208 * clamped))
    }

    val isForcedMateForWhite: Boolean
        get() = whiteMate != null && (whiteMate > 0 || (whiteMate == 0 && (whiteCp ?: 0) > 0))

    val isForcedMateForBlack: Boolean
        get() = whiteMate != null && (whiteMate < 0 || (whiteMate == 0 && (whiteCp ?: 0) < 0))
}

enum class MoveQuality(
    val symbol: String,
    val label: String,
    val colorArgb: Long
) {
    BEST("★", "Best", 0xFF4ADE80),
    GOOD("", "Good", 0xFF94A3B8),
    INACCURACY("?!", "Inaccuracy", 0xFFFACC15),
    MISTAKE("?", "Mistake", 0xFFFB923C),
    BLUNDER("??", "Blunder", 0xFFF87171)
}

data class MoveEvalResult(
    val quality: MoveQuality,
    val cpLoss: Int,
    val evalText: String,
    val bestMoveUci: String?,
    val bestMoveSan: String?
)

object MoveEvaluator {
    fun evaluateMove(
        parentEval: NodeEval?,
        currentEval: NodeEval?,
        parentPos: ChessPosition?,
        playedMove: Move?
    ): MoveEvalResult? {
        if (parentEval == null || currentEval == null || parentPos == null || playedMove == null || playedMove.isNullMove) {
            return null
        }
        val beforeWhite = parentEval.whiteScoreCp() ?: return null
        val afterWhite = currentEval.whiteScoreCp() ?: return null
        val beforeWinWhite = parentEval.whiteWinPercent() ?: return null
        val afterWinWhite = currentEval.whiteWinPercent() ?: return null

        val moverIsWhite = parentPos.sideToMove == PieceColor.WHITE
        val cpLoss = (if (moverIsWhite) beforeWhite - afterWhite else afterWhite - beforeWhite)
            .coerceAtLeast(0)
        val winLoss = (if (moverIsWhite) beforeWinWhite - afterWinWhite else afterWinWhite - beforeWinWhite)
            .coerceAtLeast(0.0)

        val matchedBest = parentEval.bestMoveUci != null &&
            parentEval.bestMoveUci.equals(playedMove.uci, ignoreCase = true)

        val stayedWinningMate = if (moverIsWhite) {
            parentEval.isForcedMateForWhite && currentEval.isForcedMateForWhite
        } else {
            parentEval.isForcedMateForBlack && currentEval.isForcedMateForBlack
        }

        val quality = when {
            matchedBest || (winLoss <= 1.0 && cpLoss <= 15) -> MoveQuality.BEST
            stayedWinningMate -> MoveQuality.GOOD
            winLoss >= 20.0 -> MoveQuality.BLUNDER
            winLoss >= 10.0 -> MoveQuality.MISTAKE
            winLoss >= 5.0 -> MoveQuality.INACCURACY
            else -> MoveQuality.GOOD
        }

        val bestUci = if (matchedBest) null else parentEval.bestMoveUci
        val bestSan = bestUci?.let { uci ->
            EngineHelpers.parseUciMove(parentPos, uci)?.let { parentPos.toSan(it) }
        }

        return MoveEvalResult(
            quality = quality,
            cpLoss = cpLoss,
            evalText = currentEval.evalText,
            bestMoveUci = bestUci,
            bestMoveSan = bestSan
        )
    }
}
