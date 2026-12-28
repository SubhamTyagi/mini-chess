package io.github.subhamtyagi.mini.chess.ui.views

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import io.github.subhamtyagi.mini.chess.chess.ChessPosition
import io.github.subhamtyagi.mini.chess.chess.Move
import io.github.subhamtyagi.mini.chess.chess.MoveAnimationType
import io.github.subhamtyagi.mini.chess.chess.Piece
import io.github.subhamtyagi.mini.chess.chess.Square
import kotlin.math.PI
import kotlin.math.sin

internal data class PieceMoveAnimation(
    val piece: Piece,
    val from: Square,
    val to: Square,
    val fadeFromPiece: Piece? = null,
    val capturedPiece: Piece? = null,
    val capturedSquare: Square? = null,
    val restoredPiece: Piece? = null,
    val restoredSquare: Square? = null,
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

    val restoredSq = if (oldLastMove.isEnPassant) {
        Square.of(oldLastMove.to.file, oldLastMove.from.rank)
    } else {
        oldLastMove.to
    }
    val restored = newPos[restoredSq]?.takeIf { it.color != pieceAtFromNow.color }
    val (rookFrom, rookTo) = when {
        oldLastMove.isCastleKingSide -> Square.of(5, oldLastMove.from.rank) to Square.of(7, oldLastMove.from.rank)
        oldLastMove.isCastleQueenSide -> Square.of(3, oldLastMove.from.rank) to Square.of(0, oldLastMove.from.rank)
        else -> null to null
    }
    return PieceMoveAnimation(
        piece = pieceAtFromNow,
        from = oldLastMove.to,
        to = oldLastMove.from,
        fadeFromPiece = pieceAtToBefore.takeIf { it != pieceAtFromNow },
        restoredPiece = restored,
        restoredSquare = restoredSq.takeIf { restored != null },
        rookPiece = rookTo?.let { newPos[it] },
        rookFrom = rookFrom,
        rookTo = rookTo,
        type = animationType
    )
}

private fun squareCol(square: Square, isFlipped: Boolean): Int =
    if (isFlipped) 7 - square.file else square.file

private fun squareRow(square: Square, isFlipped: Boolean): Int =
    if (isFlipped) square.rank else 7 - square.rank

@Composable
internal fun AnimatedPiecesOverlay(
    anim: PieceMoveAnimation,
    isFlipped: Boolean,
    progressProvider: () -> Float
) {
    val isFade = anim.type == MoveAnimationType.FADE

    if (anim.capturedPiece != null && anim.capturedSquare != null) {
        val capCol = squareCol(anim.capturedSquare, isFlipped)
        val capRow = squareRow(anim.capturedSquare, isFlipped)
        AnimatedPieceSprite(
            piece = anim.capturedPiece,
            modifier = Modifier.graphicsLayer {
                val clamped = progressProvider().coerceIn(0f, 1f)
                translationX = capCol * size.width
                translationY = capRow * size.height
                alpha = if (isFade) 1f - clamped else (1f - clamped * 1.15f).coerceIn(0f, 1f)
            }
        )
    }

    if (anim.restoredPiece != null && anim.restoredSquare != null) {
        val resCol = squareCol(anim.restoredSquare, isFlipped)
        val resRow = squareRow(anim.restoredSquare, isFlipped)
        AnimatedPieceSprite(
            piece = anim.restoredPiece,
            modifier = Modifier.graphicsLayer {
                val clamped = progressProvider().coerceIn(0f, 1f)
                translationX = resCol * size.width
                translationY = resRow * size.height
                alpha = clamped
            }
        )
    }

    if (anim.rookPiece != null && anim.rookFrom != null && anim.rookTo != null) {
        val r0Col = squareCol(anim.rookFrom, isFlipped)
        val r0Row = squareRow(anim.rookFrom, isFlipped)
        val r1Col = squareCol(anim.rookTo, isFlipped)
        val r1Row = squareRow(anim.rookTo, isFlipped)
        if (isFade) {
            AnimatedPieceSprite(
                piece = anim.rookPiece,
                modifier = Modifier.graphicsLayer {
                    val clamped = progressProvider().coerceIn(0f, 1f)
                    translationX = r0Col * size.width
                    translationY = r0Row * size.height
                    alpha = 1f - clamped
                }
            )
            AnimatedPieceSprite(
                piece = anim.rookPiece,
                modifier = Modifier.graphicsLayer {
                    val clamped = progressProvider().coerceIn(0f, 1f)
                    translationX = r1Col * size.width
                    translationY = r1Row * size.height
                    alpha = clamped
                }
            )
        } else {
            AnimatedPieceSprite(
                piece = anim.rookPiece,
                modifier = Modifier.graphicsLayer {
                    val p = progressProvider()
                    translationX = (r0Col + (r1Col - r0Col) * p) * size.width
                    translationY = (r0Row + (r1Row - r0Row) * p) * size.height
                }
            )
        }
    }

    val fromCol = squareCol(anim.from, isFlipped)
    val fromRow = squareRow(anim.from, isFlipped)
    val toCol = squareCol(anim.to, isFlipped)
    val toRow = squareRow(anim.to, isFlipped)
    if (isFade) {
        AnimatedPieceSprite(
            piece = anim.fadeFromPiece ?: anim.piece,
            modifier = Modifier.graphicsLayer {
                val clamped = progressProvider().coerceIn(0f, 1f)
                translationX = fromCol * size.width
                translationY = fromRow * size.height
                alpha = 1f - clamped
            }
        )
        AnimatedPieceSprite(
            piece = anim.piece,
            modifier = Modifier.graphicsLayer {
                val clamped = progressProvider().coerceIn(0f, 1f)
                translationX = toCol * size.width
                translationY = toRow * size.height
                alpha = clamped
            }
        )
    } else {
        AnimatedPieceSprite(
            piece = anim.piece,
            modifier = Modifier.graphicsLayer {
                val p = progressProvider()
                val clamped = p.coerceIn(0f, 1f)
                val liftScale = if (anim.type == MoveAnimationType.SPRING) {
                    1f + 0.12f * sin(clamped * PI).toFloat()
                } else {
                    1f
                }
                translationX = (fromCol + (toCol - fromCol) * p) * size.width
                translationY = (fromRow + (toRow - fromRow) * p) * size.height
                scaleX = liftScale
                scaleY = liftScale
            }
        )
    }
}

@Composable
private fun AnimatedPieceSprite(
    piece: Piece,
    modifier: Modifier = Modifier
) {
    Image(
        painter = painterResource(id = pieceDrawableRes(piece)),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize(0.125f)
            .then(modifier)
    )
}
