package io.github.subhamtyagi.mini.chess.ui.views

import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.subhamtyagi.mini.chess.R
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
import kotlin.math.floor
import kotlin.math.roundToInt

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
    onToggleCircle: (Square) -> Unit = {},
    onLongPress: (() -> Unit)? = null
) {
    val hapticFeedback = LocalHapticFeedback.current
    val currentPosition by rememberUpdatedState(position)
    val currentFlipped by rememberUpdatedState(isFlipped)
    val currentOnTap by rememberUpdatedState(onSquareTap)
    val currentOnDrop by rememberUpdatedState(onPieceDrop)
    val currentEditorMode by rememberUpdatedState(isEditorMode)
    val currentArrowMode by rememberUpdatedState(isArrowMode)
    val currentOnToggleArrow by rememberUpdatedState(onToggleArrow)
    val currentOnToggleCircle by rememberUpdatedState(onToggleCircle)
    val currentOnLongPress by rememberUpdatedState(onLongPress)

    var draggingFrom by remember { mutableStateOf<Square?>(null) }
    var draggingPiece by remember { mutableStateOf<Piece?>(null) }
    var dragPointerOffset by remember { mutableStateOf(Offset.Zero) }
    var arrowDragFrom by remember { mutableStateOf<Square?>(null) }
    var arrowDragTo by remember { mutableStateOf<Square?>(null) }

    var prevPosition by remember { mutableStateOf<ChessPosition?>(null) }
    var prevLastMove by remember { mutableStateOf<Move?>(null) }
    var suppressAnimTarget by remember { mutableStateOf<Square?>(null) }
    var activeAnim by remember { mutableStateOf<PieceMoveAnimation?>(null) }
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

        val chosen = detectPieceMoveAnimation(oldPos, position, oldLast, lastMove, moveAnimation)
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
            Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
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
                        val boardW = size.width.toFloat()
                        val boardH = size.height.toFloat()
                        val startSquare = pointerOffsetToSquare(
                            down.position.x, down.position.y, boardW, boardH, currentFlipped
                        ) ?: return@awaitEachGesture
                        val arrowMode = currentArrowMode
                        val startPiece = currentPosition[startSquare]
                        val canDragPiece = !arrowMode && startPiece != null && (
                            currentEditorMode || startPiece.color == currentPosition.sideToMove
                            )

                        var isDragging = false
                        var longPressTriggered = false
                        var lastPos = down.position
                        var pointerReleased = false
                        val longPressDeadlineMs = down.uptimeMillis + viewConfiguration.longPressTimeoutMillis
                        val canLongPress = !arrowMode && !currentEditorMode && currentOnLongPress != null

                        try {
                            while (true) {
                                val event = if (canLongPress && !isDragging && !longPressTriggered) {
                                    val remainingMs = longPressDeadlineMs - SystemClock.uptimeMillis()
                                    if (remainingMs <= 0L) {
                                        null
                                    } else {
                                        withTimeoutOrNull(remainingMs) { awaitPointerEvent() }
                                    }
                                } else {
                                    awaitPointerEvent()
                                }
                                if (event == null) {
                                    longPressTriggered = true
                                    draggingFrom = null
                                    draggingPiece = null
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                    currentOnLongPress?.invoke()
                                    continue
                                }
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                lastPos = change.position
                                if (!change.pressed) {
                                    pointerReleased = true
                                    change.consume()
                                    break
                                }
                                if (longPressTriggered) {
                                    change.consume()
                                    continue
                                }
                                val dist = (change.position - down.position).getDistance()
                                if (arrowMode) {
                                    if (!isDragging && dist > dragThresholdPx) {
                                        isDragging = true
                                        arrowDragFrom = startSquare
                                    }
                                    if (isDragging) {
                                        arrowDragTo = pointerOffsetToSquare(
                                            change.position.x, change.position.y, boardW, boardH, currentFlipped
                                        )
                                        change.consume()
                                    }
                                } else {
                                    if (canDragPiece && !isDragging && dist > dragThresholdPx) {
                                        isDragging = true
                                        draggingFrom = startSquare
                                        draggingPiece = startPiece
                                        dragPointerOffset = change.position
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

                        if (!pointerReleased || longPressTriggered) return@awaitEachGesture
                        val endSquare = pointerOffsetToSquare(
                            lastPos.x, lastPos.y, boardW, boardH, currentFlipped
                        )
                        if (arrowMode) {
                            if (isDragging && endSquare != null && endSquare != startSquare) {
                                currentOnToggleArrow(startSquare, endSquare)
                            } else {
                                currentOnToggleCircle(startSquare)
                            }
                        } else if (isDragging && endSquare != null && endSquare != startSquare) {
                            suppressAnimTarget = endSquare
                            currentOnDrop(startSquare, endSquare)
                        } else {
                            currentOnTap(startSquare)
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawBoardSquares(
                    position = position,
                    isFlipped = isFlipped,
                    boardTheme = boardTheme,
                    lastMove = lastMove,
                    highlightLastMove = highlightLastMove,
                    selectedSquare = selectedSquare,
                    draggingFrom = draggingFrom,
                    checkSquare = checkSquare,
                    showLegalMoves = showLegalMoves,
                    legalTargetSet = legalTargetSet
                )
                if (showCoordinates) {
                    drawBoardCoordinates(
                        isFlipped = isFlipped,
                        boardTheme = boardTheme,
                        coordPaint = coordPaint
                    )
                }
            }

            // Static pieces (skip squares currently dragged or animated)
            val anim = activeAnim
            for (i in 0 until 64) {
                val square = Square(i)
                val piece = position[square] ?: continue
                if (square == draggingFrom) continue
                if (anim != null && (square == anim.to || square == anim.rookTo)) continue
                val (x, y) = squareToTopLeft(square)
                Image(
                    painter = painterResource(id = pieceDrawableRes(piece)),
                    contentDescription = "${piece.color.name} ${piece.type.name} on ${square.algebraic}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(squareSizeDp)
                        .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                )
            }

            if (anim != null) {
                AnimatedPiecesOverlay(
                    anim = anim,
                    rawProgress = animProgress.value,
                    squareSizeDp = squareSizeDp,
                    squareToTopLeft = ::squareToTopLeft
                )
            }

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

            val previewFrom = arrowDragFrom
            val previewTo = arrowDragTo
            val hasAnnotations = circles.isNotEmpty() || arrows.isNotEmpty() || engineArrow != null ||
                (previewFrom != null && previewTo != null && previewFrom != previewTo)
            if (hasAnnotations) {
                BoardAnnotationsCanvas(
                    position = position,
                    isFlipped = isFlipped,
                    arrowColorMode = arrowColorMode,
                    engineArrow = engineArrow,
                    arrows = arrows,
                    circles = circles,
                    previewFrom = previewFrom,
                    previewTo = previewTo
                )
            }

            if (pendingPromotion != null) {
                PromotionPickerOverlay(
                    pendingPromotion = pendingPromotion,
                    squareSizeDp = squareSizeDp,
                    onSelect = onPromotionSelect,
                    onCancel = onPromotionCancel
                )
            }
        }
    }
}

@Composable
private fun PromotionPickerOverlay(
    pendingPromotion: PendingPromotion,
    squareSizeDp: Dp,
    onSelect: (PieceType) -> Unit,
    onCancel: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .clickable { onCancel() },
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
                        .clickable { onSelect(type) }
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
