package io.github.subhamtyagi.mini.chess.chess.engine

import io.github.subhamtyagi.mini.chess.chess.ChessPosition
import io.github.subhamtyagi.mini.chess.chess.Move
import io.github.subhamtyagi.mini.chess.chess.PieceColor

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
            val dist = kotlin.math.abs(whiteMate).coerceAtMost(50)
            if (whiteMate > 0) 10_000 - dist * 100 else -10_000 + dist * 100
        }
        else -> whiteCp
    }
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
        if (parentEval == null || currentEval == null || parentPos == null || playedMove == null) {
            return null
        }
        val beforeWhite = parentEval.whiteScoreCp() ?: return null
        val afterWhite = currentEval.whiteScoreCp() ?: return null
        val moverIsWhite = parentPos.sideToMove == PieceColor.WHITE

        val rawLoss = if (moverIsWhite) beforeWhite - afterWhite else afterWhite - beforeWhite
        val cpLoss = rawLoss.coerceAtLeast(0)
        val matchedBest = parentEval.bestMoveUci != null && parentEval.bestMoveUci == playedMove.uci

        val quality = when {
            matchedBest || cpLoss <= 10 -> MoveQuality.BEST
            cpLoss >= 250 -> MoveQuality.BLUNDER
            cpLoss >= 120 -> MoveQuality.MISTAKE
            cpLoss >= 50 -> MoveQuality.INACCURACY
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
