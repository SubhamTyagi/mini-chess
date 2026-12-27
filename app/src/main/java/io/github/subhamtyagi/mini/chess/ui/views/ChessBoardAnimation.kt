package io.github.subhamtyagi.mini.chess.ui.views

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import io.github.subhamtyagi.mini.chess.chess.ChessPosition
import io.github.subhamtyagi.mini.chess.chess.Move
import io.github.subhamtyagi.mini.chess.chess.MoveAnimationType
import io.github.subhamtyagi.mini.chess.chess.Piece
import io.github.subhamtyagi.mini.chess.chess.Square
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

internal data class PieceMoveAnimation(
    val piece: Piece,
    val from: Square,
    val to: Square,
    val capturedPiece: Piece? = null,
    val capturedSquare: Square? = null,
    val rookPiece: Piece? = null,
    val rookFrom: Square? = null,
    val rookTo: Square? = null,
    val type: MoveAnimationType
)

/** Detects forward moves (with captures/castling) or backward steps between consecutive positions. */
internal fun detectPieceMoveAnimation(
    oldPos: ChessPosition,
    newPos: ChessPosition,
    oldLastMove: Move?,
    newLastMove: Move?,
    animationType: MoveAnimationType
): PieceMoveAnimation? {
    detectForwardMoveAnimation(oldPos, newPos, newLastMove, animationType)?.let { return it }
    return detectBackwardMoveAnimation(oldPos, newPos, oldLastMove, animationType)
}

private fun detectForwardMoveAnimation(
    oldPos: ChessPosition,
    newPos: ChessPosition,
    lastMove: Move?,
    animationType: MoveAnimationType
): PieceMoveAnimation? {
    if (lastMove == null) return null
    val movingAtTo = newPos[lastMove.to] ?: return null
    val pieceAtFromBefore = oldPos[lastMove.from] ?: return null
    val isForwardMove = pieceAtFromBefore.color == movingAtTo.color &&
        (pieceAtFromBefore.type == movingAtTo.type || lastMove.promotion != null) &&
        oldPos[lastMove.to]?.let { it.color != movingAtTo.color } != false
    if (!isForwardMove) return null

    val capSq = if (lastMove.isEnPassant) {
        Square.of(lastMove.to.file, lastMove.from.rank)
    } else {
        lastMove.to
    }
    val capPiece = oldPos[capSq]
    val (rookFrom, rookTo) = when {
        lastMove.isCastleKingSide -> Square.of(7, lastMove.from.rank) to Square.of(5, lastMove.from.rank)
        lastMove.isCastleQueenSide -> Square.of(0, lastMove.from.rank) to Square.of(3, lastMove.from.rank)
        else -> null to null
    }
    return PieceMoveAnimation(
        piece = movingAtTo,
        from = lastMove.from,
        to = lastMove.to,
        capturedPiece = capPiece,
        capturedSquare = capSq.takeIf { capPiece != null },
        rookPiece = rookTo?.let { newPos[it] },
        rookFrom = rookFrom,
        rookTo = rookTo,
        type = animationType
    )
}

private fun detectBackwardMoveAnimation(
    oldPos: ChessPosition,
    newPos: ChessPosition,
    oldLastMove: Move?,
    animationType: MoveAnimationType
): PieceMoveAnimation? {
    if (oldLastMove == null) return null
    val pieceAtToBefore = oldPos[oldLastMove.to] ?: return null
    val pieceAtFromNow = newPos[oldLastMove.from] ?: return null
    val isBackwardStep = pieceAtToBefore.color == pieceAtFromNow.color &&
        (pieceAtToBefore.type == pieceAtFromNow.type || oldLastMove.promotion != null) &&
        newPos[oldLastMove.to]?.let { it.color != pieceAtFromNow.color } != false
    if (!isBackwardStep) return null

    val (rookFrom, rookTo) = when {
        oldLastMove.isCastleKingSide -> Square.of(5, oldLastMove.from.rank) to Square.of(7, oldLastMove.from.rank)
        oldLastMove.isCastleQueenSide -> Square.of(3, oldLastMove.from.rank) to Square.of(0, oldLastMove.from.rank)
        else -> null to null
    }
    return PieceMoveAnimation(
        piece = pieceAtFromNow,
        from = oldLastMove.to,
        to = oldLastMove.from,
        rookPiece = rookTo?.let { newPos[it] },
        rookFrom = rookFrom,
        rookTo = rookTo,
        type = animationType
    )
}

@Composable
internal fun AnimatedPiecesOverlay(
    anim: PieceMoveAnimation,
    rawProgress: Float,
    squareSizeDp: Dp,
    squareToTopLeft: (Square) -> Pair<Float, Float>
) {
    val clampedP = rawProgress.coerceIn(0f, 1f)
    val isFade = anim.type == MoveAnimationType.FADE

    if (anim.capturedPiece != null && anim.capturedSquare != null) {
        val (cx, cy) = squareToTopLeft(anim.capturedSquare)
        val capAlpha = if (isFade) 1f - clampedP else (1f - clampedP * 1.15f).coerceIn(0f, 1f)
        if (capAlpha > 0.02f) {
            AnimatedPieceSprite(anim.capturedPiece, squareSizeDp, cx, cy, Modifier.alpha(capAlpha))
        }
    }

    if (anim.rookPiece != null && anim.rookFrom != null && anim.rookTo != null) {
        val (rx0, ry0) = squareToTopLeft(anim.rookFrom)
        val (rx1, ry1) = squareToTopLeft(anim.rookTo)
        if (isFade) {
            AnimatedPieceSprite(anim.rookPiece, squareSizeDp, rx1, ry1, Modifier.alpha(clampedP))
        } else {
            AnimatedPieceSprite(
                piece = anim.rookPiece,
                squareSizeDp = squareSizeDp,
                x = rx0 + (rx1 - rx0) * rawProgress,
                y = ry0 + (ry1 - ry0) * rawProgress
            )
        }
    }

    val (fx, fy) = squareToTopLeft(anim.from)
    val (tx, ty) = squareToTopLeft(anim.to)
    if (isFade) {
        AnimatedPieceSprite(anim.piece, squareSizeDp, fx, fy, Modifier.alpha(1f - clampedP))
        AnimatedPieceSprite(anim.piece, squareSizeDp, tx, ty, Modifier.alpha(clampedP))
    } else {
        val liftScale = if (anim.type == MoveAnimationType.SPRING) {
            1f + 0.12f * sin(clampedP * PI).toFloat()
        } else {
            1f
        }
        AnimatedPieceSprite(
            piece = anim.piece,
            squareSizeDp = squareSizeDp,
            x = fx + (tx - fx) * rawProgress,
            y = fy + (ty - fy) * rawProgress,
            extraModifier = Modifier.graphicsLayer {
                scaleX = liftScale
                scaleY = liftScale
            }
        )
    }
}

@Composable
private fun AnimatedPieceSprite(
    piece: Piece,
    squareSizeDp: Dp,
    x: Float,
    y: Float,
    extraModifier: Modifier = Modifier
) {
    Image(
        painter = painterResource(id = pieceDrawableRes(piece)),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .size(squareSizeDp)
            .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
            .then(extraModifier)
    )
}
