package io.github.subhamtyagi.mini.chess.ui.views

import android.graphics.Paint
import android.graphics.Typeface
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.subhamtyagi.mini.chess.R
import io.github.subhamtyagi.mini.chess.chess.ArrowColor
import io.github.subhamtyagi.mini.chess.chess.ArrowColorMode
import io.github.subhamtyagi.mini.chess.chess.BoardArrow
import io.github.subhamtyagi.mini.chess.chess.BoardCircle
import io.github.subhamtyagi.mini.chess.chess.BoardTheme
import io.github.subhamtyagi.mini.chess.chess.ChessPosition
import io.github.subhamtyagi.mini.chess.chess.Move
import io.github.subhamtyagi.mini.chess.chess.MoveAnimationType
import io.github.subhamtyagi.mini.chess.chess.PendingPromotion
import io.github.subhamtyagi.mini.chess.chess.Piece
import io.github.subhamtyagi.mini.chess.chess.PieceColor
import io.github.subhamtyagi.mini.chess.chess.PieceType
import io.github.subhamtyagi.mini.chess.chess.Square
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

private val SelectedColor = Color(0x9914551E)
private val LegalDotColor = Color(0x6614551E)
private val CheckRed = Color(0xFFEB0000)

internal fun pointerOffsetToSquare(
    offsetX: Float,
    offsetY: Float,
    boardWidthPx: Float,
    boardHeightPx: Float,
    isFlipped: Boolean
): Square? {
    val boardSide = minOf(boardWidthPx, boardHeightPx)
    if (boardSide <= 0f || offsetX < 0f || offsetY < 0f) return null
    val cellSize = boardSide / 8f
    val col = floor(offsetX / cellSize).toInt()
    val row = floor(offsetY / cellSize).toInt()
    if (col !in 0..7 || row !in 0..7) return null
    val file = if (isFlipped) 7 - col else col
    val rank = if (isFlipped) row else 7 - row
    return Square.of(file, rank)
}

@DrawableRes
fun pieceDrawableRes(piece: Piece): Int = when (piece.color) {
    PieceColor.WHITE -> when (piece.type) {
        PieceType.PAWN -> R.drawable.piece_wp
        PieceType.KNIGHT -> R.drawable.piece_wn
        PieceType.BISHOP -> R.drawable.piece_wb
        PieceType.ROOK -> R.drawable.piece_wr
        PieceType.QUEEN -> R.drawable.piece_wq
        PieceType.KING -> R.drawable.piece_wk
    }
    PieceColor.BLACK -> when (piece.type) {
        PieceType.PAWN -> R.drawable.piece_bp
        PieceType.KNIGHT -> R.drawable.piece_bn
        PieceType.BISHOP -> R.drawable.piece_bb
        PieceType.ROOK -> R.drawable.piece_br
        PieceType.QUEEN -> R.drawable.piece_bq
        PieceType.KING -> R.drawable.piece_bk
    }
}

@Composable
fun ChessBoardView(
    position: ChessPosition,
    isFlipped: Boolean,
    selectedSquare: Square?,
    legalMoves: List<Move>,
    lastMove: Move?,
    checkSquare: Square?,
    pendingPromotion: PendingPromotion?,
    isEditorMode: Boolean,
    onSquareTap: (Square) -> Unit,
    onPieceDrop: (Square, Square) -> Unit,
    onPromotionSelect: (PieceType) -> Unit,
    onPromotionCancel: () -> Unit,
    modifier: Modifier = Modifier,
    boardTheme: BoardTheme = BoardTheme.BROWN,
    moveAnimation: MoveAnimationType = MoveAnimationType.SLIDE,
    showCoordinates: Boolean = true,
    highlightLastMove: Boolean = true,
    showLegalMoves: Boolean = true,
    isArrowMode: Boolean = false,
    arrowColorMode: ArrowColorMode = ArrowColorMode.AUTO,
    arrows: List<BoardArrow> = emptyList(),
    circles: List<BoardCircle> = emptyList(),
    engineArrow: BoardArrow? = null,
    onToggleArrow: (Square, Square) -> Unit = { _, _ -> },
    onToggleCircle: (Square) -> Unit = {}
) {
    val currentPosition by rememberUpdatedState(position)
    val currentFlipped by rememberUpdatedState(isFlipped)
    val currentOnTap by rememberUpdatedState(onSquareTap)
    val currentOnDrop by rememberUpdatedState(onPieceDrop)
    val currentEditorMode by rememberUpdatedState(isEditorMode)
    val currentArrowMode by rememberUpdatedState(isArrowMode)
    val currentOnToggleArrow by rememberUpdatedState(onToggleArrow)
    val currentOnToggleCircle by rememberUpdatedState(onToggleCircle)

    var draggingFrom by remember { mutableStateOf<Square?>(null) }
    var draggingPiece by remember { mutableStateOf<Piece?>(null) }
    var dragPointerOffset by remember { mutableStateOf(Offset.Zero) }
    var arrowDragFrom by remember { mutableStateOf<Square?>(null) }
    var arrowDragTo by remember { mutableStateOf<Square?>(null) }

    // Move animation state: detects forward moves, castling rooks, captures, and backward steps.
    data class PieceAnim(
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

    var prevPosition by remember { mutableStateOf<ChessPosition?>(null) }
    var prevLastMove by remember { mutableStateOf<Move?>(null) }
    var suppressAnimTarget by remember { mutableStateOf<Square?>(null) }
    var activeAnim by remember { mutableStateOf<PieceAnim?>(null) }
    val animProgress = remember { Animatable(1f) }

    LaunchedEffect(position, lastMove, moveAnimation, isEditorMode) {
        val oldPos = prevPosition
        val oldLast = prevLastMove
        prevPosition = position
        prevLastMove = lastMove

        val draggedTo = suppressAnimTarget
        suppressAnimTarget = null

        if (isEditorMode || moveAnimation == MoveAnimationType.NONE || oldPos == null) {
            activeAnim = null
            animProgress.snapTo(1f)
            return@LaunchedEffect
        }
        if (oldPos.toFen() == position.toFen()) return@LaunchedEffect

        // Skip re-animating a piece the user just dragged and dropped manually.
        if (draggedTo != null && lastMove?.to == draggedTo) {
            activeAnim = null
            animProgress.snapTo(1f)
            return@LaunchedEffect
        }

        // Case 1: Forward move matching lastMove
        val fwdAnim = if (lastMove != null) {
            val movingAtTo = position[lastMove.to]
            val pieceAtFromBefore = oldPos[lastMove.from]
            val isForwardMove = movingAtTo != null &&
                pieceAtFromBefore != null &&
                pieceAtFromBefore.color == movingAtTo.color &&
                (pieceAtFromBefore.type == movingAtTo.type || lastMove.promotion != null) &&
                oldPos[lastMove.to]?.let { it.color != movingAtTo.color } != false
            if (isForwardMove) {
                val capSq = if (lastMove.isEnPassant) {
                    Square.of(lastMove.to.file, lastMove.from.rank)
                } else {
                    lastMove.to
                }
                val capPiece = oldPos[capSq]
                val (rFrom, rTo) = when {
                    lastMove.isCastleKingSide -> Square.of(7, lastMove.from.rank) to Square.of(5, lastMove.from.rank)
                    lastMove.isCastleQueenSide -> Square.of(0, lastMove.from.rank) to Square.of(3, lastMove.from.rank)
                    else -> null to null
                }
                PieceAnim(
                    piece = movingAtTo,
                    from = lastMove.from,
                    to = lastMove.to,
                    capturedPiece = capPiece,
                    capturedSquare = capSq.takeIf { capPiece != null },
                    rookPiece = rTo?.let { position[it] },
                    rookFrom = rFrom,
                    rookTo = rTo,
                    type = moveAnimation
                )
            } else null
        } else null

        // Case 2: Stepping backward (<) undoing oldLast
        val backAnim = if (fwdAnim == null && oldLast != null) {
            val pieceAtToBefore = oldPos[oldLast.to]
            val pieceAtFromNow = position[oldLast.from]
            val isBackwardStep = pieceAtToBefore != null &&
                pieceAtFromNow != null &&
                pieceAtToBefore.color == pieceAtFromNow.color &&
                (pieceAtToBefore.type == pieceAtFromNow.type || oldLast.promotion != null) &&
                position[oldLast.to]?.let { it.color != pieceAtFromNow.color } != false
            if (isBackwardStep) {
                val (rFrom, rTo) = when {
                    oldLast.isCastleKingSide -> Square.of(5, oldLast.from.rank) to Square.of(7, oldLast.from.rank)
                    oldLast.isCastleQueenSide -> Square.of(3, oldLast.from.rank) to Square.of(0, oldLast.from.rank)
                    else -> null to null
                }
                PieceAnim(
                    piece = pieceAtFromNow,
                    from = oldLast.to,
                    to = oldLast.from,
                    rookPiece = rTo?.let { position[it] },
                    rookFrom = rFrom,
                    rookTo = rTo,
                    type = moveAnimation
                )
            } else null
        } else null

        val chosen = fwdAnim ?: backAnim
        if (chosen == null) {
            activeAnim = null
            animProgress.snapTo(1f)
            return@LaunchedEffect
        }

        activeAnim = chosen
        animProgress.snapTo(0f)
        when (chosen.type) {
            MoveAnimationType.SLIDE -> animProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = chosen.type.durationMs, easing = FastOutSlowInEasing)
            )
            MoveAnimationType.SPRING -> animProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMedium)
            )
            MoveAnimationType.FADE -> animProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = chosen.type.durationMs)
            )
            MoveAnimationType.NONE -> Unit
        }
        activeAnim = null
    }

    val legalTargetSet = remember(legalMoves) { legalMoves.map { it.to }.toSet() }

    BoxWithConstraints(
        modifier = modifier
            .aspectRatio(1f)
            .clipToBounds()
    ) {
        val density = LocalDensity.current
        val boardSizePx = with(density) { minOf(maxWidth, maxHeight).toPx() }
        val squareSizePx = boardSizePx / 8f
        val squareSizeDp = with(density) { squareSizePx.toDp() }
        val coordPaint = remember {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.DEFAULT_BOLD
            }
        }

        fun squareToTopLeft(square: Square): Pair<Float, Float> {
            val col = if (currentFlipped) 7 - square.file else square.file
            val row = if (currentFlipped) square.rank else 7 - square.rank
            return (col * squareSizePx) to (row * squareSizePx)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    val dragThresholdPx = maxOf(viewConfiguration.touchSlop, 8.dp.toPx())
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startSquare = pointerOffsetToSquare(
                            offsetX = down.position.x,
                            offsetY = down.position.y,
                            boardWidthPx = size.width.toFloat(),
                            boardHeightPx = size.height.toFloat(),
                            isFlipped = currentFlipped
                        ) ?: return@awaitEachGesture
                        val arrowMode = currentArrowMode
                        val startPiece = currentPosition[startSquare]
                        val canDragPiece = !arrowMode && startPiece != null && (
                            currentEditorMode || startPiece.color == currentPosition.sideToMove
                            )

                        var isDragging = false
                        var lastPos = down.position
                        var pointerReleased = false

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                lastPos = change.position
                                if (!change.pressed) {
                                    pointerReleased = true
                                    change.consume()
                                    break
                                }
                                if (arrowMode) {
                                    val hoverSq = pointerOffsetToSquare(
                                        offsetX = change.position.x,
                                        offsetY = change.position.y,
                                        boardWidthPx = size.width.toFloat(),
                                        boardHeightPx = size.height.toFloat(),
                                        isFlipped = currentFlipped
                                    )
                                    val dist = (change.position - down.position).getDistance()
                                    if (!isDragging && dist > dragThresholdPx) {
                                        isDragging = true
                                        arrowDragFrom = startSquare
                                    }
                                    if (isDragging) {
                                        arrowDragTo = hoverSq
                                        change.consume()
                                    }
                                } else {
                                    if (canDragPiece && !isDragging) {
                                        val dist = (change.position - down.position).getDistance()
                                        if (dist > dragThresholdPx) {
                                            isDragging = true
                                            draggingFrom = startSquare
                                            draggingPiece = startPiece
                                            dragPointerOffset = change.position
                                        }
                                    }
                                    if (isDragging) {
                                        dragPointerOffset = change.position
                                        change.consume()
                                    }
                                }
                            }
                        } finally {
                            draggingFrom = null
                            draggingPiece = null
                            arrowDragFrom = null
                            arrowDragTo = null
                        }

                        if (!pointerReleased) return@awaitEachGesture
                        val endSquare = pointerOffsetToSquare(
                            offsetX = lastPos.x,
                            offsetY = lastPos.y,
                            boardWidthPx = size.width.toFloat(),
                            boardHeightPx = size.height.toFloat(),
                            isFlipped = currentFlipped
                        )
                        if (arrowMode) {
                            if (isDragging && endSquare != null && endSquare != startSquare) {
                                currentOnToggleArrow(startSquare, endSquare)
                            } else {
                                currentOnToggleCircle(startSquare)
                            }
                        } else if (isDragging) {
                            if (endSquare != null && endSquare != startSquare) {
                                suppressAnimTarget = endSquare
                                currentOnDrop(startSquare, endSquare)
                            } else if (endSquare == startSquare) {
                                currentOnTap(startSquare)
                            }
                        } else {
                            currentOnTap(startSquare)
                        }
                    }
                }
        ) {
            // Board squares + highlights + legal indicators
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cellSize = size.width / 8f
                for (row in 0..7) {
                    for (col in 0..7) {
                        val file = if (isFlipped) 7 - col else col
                        val rank = if (isFlipped) row else 7 - row
                        val sq = Square.of(file, rank)
                        val isLight = sq.isLight
                        val isLastMove = highlightLastMove && lastMove != null &&
                            (sq == lastMove.from || sq == lastMove.to)

                        val bg = when {
                            isLastMove -> if (isLight) boardTheme.lastMoveLight else boardTheme.lastMoveDark
                            isLight -> boardTheme.lightSquare
                            else -> boardTheme.darkSquare
                        }

                        val topLeft = Offset(col * cellSize, row * cellSize)
                        drawRect(
                            color = bg,
                            topLeft = topLeft,
                            size = Size(cellSize, cellSize)
                        )

                        if (sq == selectedSquare || sq == draggingFrom) {
                            drawRect(
                                color = SelectedColor,
                                topLeft = topLeft,
                                size = Size(cellSize, cellSize)
                            )
                        }

                        if (sq == checkSquare) {
                            val center = Offset(topLeft.x + cellSize / 2f, topLeft.y + cellSize / 2f)
                            drawRect(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        CheckRed.copy(alpha = 0.9f),
                                        CheckRed.copy(alpha = 0.45f),
                                        Color.Transparent
                                    ),
                                    center = center,
                                    radius = cellSize * 0.65f
                                ),
                                topLeft = topLeft,
                                size = Size(cellSize, cellSize)
                            )
                        }

                        if (showLegalMoves && sq in legalTargetSet) {
                            val center = Offset(topLeft.x + cellSize / 2f, topLeft.y + cellSize / 2f)
                            val hasPiece = position[sq] != null
                            if (hasPiece) {
                                drawCircle(
                                    color = LegalDotColor,
                                    radius = cellSize * 0.45f,
                                    center = center,
                                    style = Stroke(width = cellSize * 0.1f)
                                )
                            } else {
                                drawCircle(
                                    color = LegalDotColor,
                                    radius = cellSize * 0.155f,
                                    center = center
                                )
                            }
                        }
                    }
                }

                // Draw rank & file coordinates strictly inside each edge square (zero overflow).
                if (showCoordinates) {
                    val textSizePx = (cellSize * 0.23f).coerceIn(10f, 36f)
                    val padPx = (cellSize * 0.06f).coerceAtLeast(2f)
                    coordPaint.textSize = textSizePx
                    val fm = coordPaint.fontMetrics
                    val nativeCanvas = drawContext.canvas.nativeCanvas

                    for (i in 0..7) {
                        val rankLabel = if (isFlipped) (i + 1).toString() else (8 - i).toString()
                        val rankColor = if (i % 2 == 0) boardTheme.darkSquare else boardTheme.lightSquare
                        coordPaint.textAlign = Paint.Align.LEFT
                        coordPaint.color = rankColor.toArgb()
                        val rankBaseline = i * cellSize + padPx - fm.ascent
                        nativeCanvas.drawText(rankLabel, padPx, rankBaseline, coordPaint)

                        val fileLabel = if (isFlipped) ('h' - i).toString() else ('a' + i).toString()
                        val fileColor = if (i % 2 == 1) boardTheme.darkSquare else boardTheme.lightSquare
                        coordPaint.textAlign = Paint.Align.RIGHT
                        coordPaint.color = fileColor.toArgb()
                        val fileX = (i + 1) * cellSize - padPx
                        val fileBaseline = size.height - padPx - fm.descent
                        nativeCanvas.drawText(fileLabel, fileX, fileBaseline, coordPaint)
                    }
                }
            }

            // Pieces (skip static squares currently animated)
            val anim = activeAnim
            val rawP = animProgress.value
            val clampedP = rawP.coerceIn(0f, 1f)
            for (i in 0 until 64) {
                val sq = Square(i)
                val piece = position[sq] ?: continue
                if (sq == draggingFrom) continue
                if (anim != null && (sq == anim.to || sq == anim.rookTo)) continue
                val (x, y) = squareToTopLeft(sq)
                Image(
                    painter = painterResource(id = pieceDrawableRes(piece)),
                    contentDescription = "${piece.color.name} ${piece.type.name} on ${sq.algebraic}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(squareSizeDp)
                        .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                )
            }

            // Animated piece overlay (captured piece + castling rook + moving piece)
            if (anim != null) {
                if (anim.capturedPiece != null && anim.capturedSquare != null) {
                    val (cx, cy) = squareToTopLeft(anim.capturedSquare)
                    val capAlpha = if (anim.type == MoveAnimationType.FADE) 1f - clampedP else (1f - clampedP * 1.15f).coerceIn(0f, 1f)
                    if (capAlpha > 0.02f) {
                        Image(
                            painter = painterResource(id = pieceDrawableRes(anim.capturedPiece)),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(squareSizeDp)
                                .offset { IntOffset(cx.roundToInt(), cy.roundToInt()) }
                                .alpha(capAlpha)
                        )
                    }
                }

                if (anim.rookPiece != null && anim.rookFrom != null && anim.rookTo != null) {
                    val (rx0, ry0) = squareToTopLeft(anim.rookFrom)
                    val (rx1, ry1) = squareToTopLeft(anim.rookTo)
                    if (anim.type == MoveAnimationType.FADE) {
                        Image(
                            painter = painterResource(id = pieceDrawableRes(anim.rookPiece)),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(squareSizeDp)
                                .offset { IntOffset(rx1.roundToInt(), ry1.roundToInt()) }
                                .alpha(clampedP)
                        )
                    } else {
                        val rx = rx0 + (rx1 - rx0) * rawP
                        val ry = ry0 + (ry1 - ry0) * rawP
                        Image(
                            painter = painterResource(id = pieceDrawableRes(anim.rookPiece)),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(squareSizeDp)
                                .offset { IntOffset(rx.roundToInt(), ry.roundToInt()) }
                        )
                    }
                }

                val (fx, fy) = squareToTopLeft(anim.from)
                val (tx, ty) = squareToTopLeft(anim.to)
                if (anim.type == MoveAnimationType.FADE) {
                    Image(
                        painter = painterResource(id = pieceDrawableRes(anim.piece)),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(squareSizeDp)
                            .offset { IntOffset(fx.roundToInt(), fy.roundToInt()) }
                            .alpha(1f - clampedP)
                    )
                    Image(
                        painter = painterResource(id = pieceDrawableRes(anim.piece)),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(squareSizeDp)
                            .offset { IntOffset(tx.roundToInt(), ty.roundToInt()) }
                            .alpha(clampedP)
                    )
                } else {
                    val mx = fx + (tx - fx) * rawP
                    val my = fy + (ty - fy) * rawP
                    val liftScale = if (anim.type == MoveAnimationType.SPRING) {
                        1f + 0.12f * sin(clampedP * PI).toFloat()
                    } else {
                        1f
                    }
                    Image(
                        painter = painterResource(id = pieceDrawableRes(anim.piece)),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(squareSizeDp)
                            .offset { IntOffset(mx.roundToInt(), my.roundToInt()) }
                            .graphicsLayer {
                                scaleX = liftScale
                                scaleY = liftScale
                            }
                    )
                }
            }

            // Actively dragged piece
            val activeDragPiece = draggingPiece
            if (activeDragPiece != null) {
                val dragSizePx = squareSizePx * 1.15f
                val dragSizeDp = with(density) { dragSizePx.toDp() }
                Image(
                    painter = painterResource(id = pieceDrawableRes(activeDragPiece)),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(dragSizeDp)
                        .offset {
                            IntOffset(
                                (dragPointerOffset.x - dragSizePx / 2f).roundToInt(),
                                (dragPointerOffset.y - dragSizePx / 2f).roundToInt()
                            )
                        }
                )
            }

            // Lichess-style circles, engine best-move arrow, & user visualization arrows above pieces
            val previewFrom = arrowDragFrom
            val previewTo = arrowDragTo
            if (circles.isNotEmpty() || arrows.isNotEmpty() || engineArrow != null ||
                (previewFrom != null && previewTo != null && previewFrom != previewTo)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cellSize = minOf(size.width, size.height) / 8f

                    fun squareCenter(sq: Square): Offset {
                        val col = if (isFlipped) 7 - sq.file else sq.file
                        val row = if (isFlipped) sq.rank else 7 - sq.rank
                        return Offset((col + 0.5f) * cellSize, (row + 0.5f) * cellSize)
                    }

                    // Draw engine best-move/hint arrow underneath user arrows
                    if (engineArrow != null) {
                        drawChessArrow(
                            from = squareCenter(engineArrow.from),
                            to = squareCenter(engineArrow.to),
                            cellSize = cellSize,
                            color = Color(engineArrow.color.argb)
                        )
                    }

                    for (circle in circles) {
                        drawCircle(
                            color = Color(circle.color.argb),
                            radius = cellSize * 0.44f,
                            center = squareCenter(circle.square),
                            style = Stroke(width = cellSize * 0.085f)
                        )
                    }

                    for (arrow in arrows) {
                        drawChessArrow(
                            from = squareCenter(arrow.from),
                            to = squareCenter(arrow.to),
                            cellSize = cellSize,
                            color = Color(arrow.color.argb),
                            number = arrow.number
                        )
                    }

                    if (previewFrom != null && previewTo != null && previewFrom != previewTo &&
                        position.isValidArrowMove(previewFrom, previewTo)
                    ) {
                        val previewColor = when (arrowColorMode) {
                            ArrowColorMode.AUTO -> when (position[previewFrom]?.color) {
                                PieceColor.WHITE -> ArrowColor.GREEN
                                PieceColor.BLACK -> ArrowColor.RED
                                null -> ArrowColor.BLUE
                            }
                            ArrowColorMode.GREEN -> ArrowColor.GREEN
                            ArrowColorMode.RED -> ArrowColor.RED
                            ArrowColorMode.BLUE -> ArrowColor.BLUE
                            ArrowColorMode.ORANGE -> ArrowColor.ORANGE
                        }
                        drawChessArrow(
                            from = squareCenter(previewFrom),
                            to = squareCenter(previewTo),
                            cellSize = cellSize,
                            color = Color(previewColor.argb).copy(alpha = 0.55f)
                        )
                    }
                }
            }

            // Inline promotion picker
            if (pendingPromotion != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x99000000))
                        .clickable { onPromotionCancel() },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF2B2926))
                            .border(1.dp, Color(0xFF00B8D4), RoundedCornerShape(10.dp))
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        for (type in PieceType.PROMOTION_TYPES) {
                            val promoPiece = Piece(pendingPromotion.color, type)
                            Box(
                                modifier = Modifier
                                    .size(squareSizeDp.coerceIn(36.dp, 56.dp))
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF3E3B37))
                                    .clickable { onPromotionSelect(type) }
                                    .padding(4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = painterResource(id = pieceDrawableRes(promoPiece)),
                                    contentDescription = type.name,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawChessArrow(
    from: Offset,
    to: Offset,
    cellSize: Float,
    color: Color,
    number: Int? = null
) {
    val dx = to.x - from.x
    val dy = to.y - from.y
    val dist = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
    if (dist < cellSize * 0.25f) return

    val angle = atan2(dy, dx)
    val cosA = cos(angle)
    val sinA = sin(angle)
    val perpX = -sinA
    val perpY = cosA

    val startOffset = cellSize * 0.20f
    val headLength = cellSize * 0.36f
    val shaftHalfWidth = cellSize * 0.08f
    val headHalfWidth = cellSize * 0.21f

    val sx = from.x + cosA * startOffset
    val sy = from.y + sinA * startOffset
    val tipX = to.x - cosA * (cellSize * 0.08f)
    val tipY = to.y - sinA * (cellSize * 0.08f)
    val baseX = tipX - cosA * headLength
    val baseY = tipY - sinA * headLength

    // Single seamless filled polygon prevents translucent alpha overlap seam at arrowhead base.
    val path = Path().apply {
        moveTo(sx + perpX * shaftHalfWidth, sy + perpY * shaftHalfWidth)
        lineTo(baseX + perpX * shaftHalfWidth, baseY + perpY * shaftHalfWidth)
        lineTo(baseX + perpX * headHalfWidth, baseY + perpY * headHalfWidth)
        lineTo(tipX, tipY)
        lineTo(baseX - perpX * headHalfWidth, baseY - perpY * headHalfWidth)
        lineTo(baseX - perpX * shaftHalfWidth, baseY - perpY * shaftHalfWidth)
        lineTo(sx - perpX * shaftHalfWidth, sy - perpY * shaftHalfWidth)
        close()
    }
    drawPath(path = path, color = color)

    if (number != null) {
        val badgeCenter = Offset(
            x = sx + (baseX - sx) * 0.45f,
            y = sy + (baseY - sy) * 0.45f
        )
        val badgeRadius = cellSize * 0.165f
        drawCircle(
            color = color.copy(alpha = 0.96f),
            radius = badgeRadius,
            center = badgeCenter
        )
        drawCircle(
            color = Color.White,
            radius = badgeRadius,
            center = badgeCenter,
            style = Stroke(width = (cellSize * 0.028f).coerceAtLeast(1.5f))
        )
        val label = number.toString()
        val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            this.color = android.graphics.Color.WHITE
            textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            textSize = if (label.length >= 2) cellSize * 0.19f else cellSize * 0.23f
        }
        val fm = textPaint.fontMetrics
        val baseline = badgeCenter.y - (fm.ascent + fm.descent) / 2f
        drawContext.canvas.nativeCanvas.drawText(label, badgeCenter.x, baseline, textPaint)
    }
}
