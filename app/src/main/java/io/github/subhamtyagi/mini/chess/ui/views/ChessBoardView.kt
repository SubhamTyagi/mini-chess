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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.subhamtyagi.mini.chess.R
import io.github.subhamtyagi.mini.chess.chess.ArrowColorMode
import io.github.subhamtyagi.mini.chess.chess.ArrowRuleSnapshot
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

private val BOARD_SLOT_IDS: Array<Int> = Array(64) { it }

private class BoardAnimTracker {
    var committedPos: ChessPosition? = null
    var committedLastMove: Move? = null
    var committedAnim: PieceMoveAnimation? = null
    var committedAnimKey: Int = 0
    var suppressAnimTarget: Square? = null
}

private data class AnimSnapshot(
    val anim: PieceMoveAnimation?,
    val key: Int,
    val clearSuppress: Boolean
)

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
    arrowRuleSnapshot: ArrowRuleSnapshot? = null,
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

    val animTracker = remember { BoardAnimTracker() }
    var completedAnimKey by remember { mutableIntStateOf(0) }

    val animSnapshot = remember(position, lastMove, moveAnimation, isEditorMode) {
        val oldPos = animTracker.committedPos
        val oldLast = animTracker.committedLastMove
        val samePosition = oldPos != null && oldPos.isSameFenState(position)
        val draggedTo = animTracker.suppressAnimTarget

        when {
            isEditorMode || moveAnimation == MoveAnimationType.NONE || oldPos == null ->
                AnimSnapshot(null, animTracker.committedAnimKey + 1, clearSuppress = !samePosition)
            samePosition ->
                AnimSnapshot(animTracker.committedAnim, animTracker.committedAnimKey, clearSuppress = false)
            draggedTo != null && lastMove?.to == draggedTo ->
                AnimSnapshot(null, animTracker.committedAnimKey + 1, clearSuppress = true)
            else -> {
                val detected = detectPieceMoveAnimation(oldPos, position, oldLast, lastMove, moveAnimation)
                AnimSnapshot(detected, animTracker.committedAnimKey + 1, clearSuppress = true)
            }
        }
    }

    SideEffect {
        animTracker.committedPos = position
        animTracker.committedLastMove = lastMove
        animTracker.committedAnim = animSnapshot.anim
        animTracker.committedAnimKey = animSnapshot.key
        if (animSnapshot.clearSuppress) {
            animTracker.suppressAnimTarget = null
        }
    }

    val currentAnim = animSnapshot.anim
    val currentAnimKey = animSnapshot.key
    val activeAnim = if (currentAnim != null && completedAnimKey != currentAnimKey) currentAnim else null
    val animProgress = remember(currentAnimKey) { Animatable(0f) }

    LaunchedEffect(currentAnimKey, currentAnim) {
        if (currentAnim == null) {
            completedAnimKey = currentAnimKey
            return@LaunchedEffect
        }
        when (currentAnim.type) {
            MoveAnimationType.SLIDE -> animProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = currentAnim.type.durationMs, easing = FastOutSlowInEasing)
            )
            MoveAnimationType.SPRING -> animProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMedium)
            )
            MoveAnimationType.FADE -> animProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = currentAnim.type.durationMs)
            )
            MoveAnimationType.NONE -> Unit
        }
        completedAnimKey = currentAnimKey
    }

    val legalTargetSet = remember(legalMoves) { legalMoves.map { it.to }.toSet() }
    val coordPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clipToBounds()
            .drawWithCache {
                val cellSize = size.width / 8f
                val checkBrush = if (checkSquare != null) {
                    createCheckSquareBrush(checkSquare, isFlipped, cellSize)
                } else {
                    null
                }
                onDrawBehind {
                    drawBoardSquares(
                        position = position,
                        isFlipped = isFlipped,
                        boardTheme = boardTheme,
                        lastMove = lastMove,
                        highlightLastMove = highlightLastMove,
                        selectedSquare = selectedSquare,
                        draggingFrom = draggingFrom,
                        checkSquare = checkSquare,
                        checkBrush = checkBrush,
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
            }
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
                            val isLegalDrop = !currentEditorMode &&
                                currentPosition.legalMovesFrom(startSquare).any { it.to == endSquare }
                            animTracker.suppressAnimTarget = if (isLegalDrop) endSquare else null
                            currentOnDrop(startSquare, endSquare)
                        } else {
                            animTracker.suppressAnimTarget = null
                            currentOnTap(startSquare)
                        }
                    }
                }
        ) {
        StaticPiecesLayer(
            position = position,
            isFlipped = isFlipped,
            draggingFrom = draggingFrom,
            hiddenTo = activeAnim?.to,
            hiddenRookTo = activeAnim?.rookTo,
            hiddenRestored = activeAnim?.restoredSquare
        )

        if (activeAnim != null) {
            AnimatedPiecesOverlay(
                anim = activeAnim,
                isFlipped = isFlipped,
                progressProvider = { animProgress.value }
            )
        }

        val activeDragPiece = draggingPiece
        if (activeDragPiece != null) {
            DraggedPieceLayer(
                piece = activeDragPiece,
                offsetProvider = { dragPointerOffset }
            )
        }

        if (circles.isNotEmpty() || arrows.isNotEmpty() || engineArrow != null || isArrowMode) {
            BoardAnnotationsCanvas(
                position = position,
                isFlipped = isFlipped,
                arrowColorMode = arrowColorMode,
                arrowRuleSnapshot = arrowRuleSnapshot,
                engineArrow = engineArrow,
                arrows = arrows,
                circles = circles,
                previewFromProvider = { arrowDragFrom },
                previewToProvider = { arrowDragTo }
            )
        }

        if (pendingPromotion != null) {
            PromotionPickerOverlay(
                pendingPromotion = pendingPromotion,
                onSelect = onPromotionSelect,
                onCancel = {
                    animTracker.suppressAnimTarget = null
                    onPromotionCancel()
                }
            )
        }
    }
}

@Composable
private fun StaticPiecesLayer(
    position: ChessPosition,
    isFlipped: Boolean,
    draggingFrom: Square?,
    hiddenTo: Square?,
    hiddenRookTo: Square?,
    hiddenRestored: Square?
) {
    Layout(
        modifier = Modifier.fillMaxSize(),
        content = {
            for (i in 0 until 64) {
                val square = Square(i)
                val piece = position[square] ?: continue
                if (square == draggingFrom || square == hiddenTo || square == hiddenRookTo || square == hiddenRestored) {
                    continue
                }
                key(i) {
                    val col = if (isFlipped) 7 - square.file else square.file
                    val row = if (isFlipped) square.rank else 7 - square.rank
                    Image(
                        painter = painterResource(id = pieceDrawableRes(piece)),
                        contentDescription = "${piece.color.name} ${piece.type.name} on ${square.algebraic}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.layoutId(BOARD_SLOT_IDS[(row shl 3) or col])
                    )
                }
            }
        }
    ) { measurables, constraints ->
        val boardPx = minOf(constraints.maxWidth, constraints.maxHeight)
        val cellStep = boardPx / 8f
        val squarePx = cellStep.roundToInt().coerceAtLeast(1)
        val cellConstraints = Constraints.fixed(squarePx, squarePx)
        val placeables = arrayOfNulls<Placeable>(measurables.size)
        val xs = IntArray(measurables.size)
        val ys = IntArray(measurables.size)
        for (idx in measurables.indices) {
            val measurable = measurables[idx]
            val slot = measurable.layoutId as Int
            val col = slot and 7
            val row = slot ushr 3
            placeables[idx] = measurable.measure(cellConstraints)
            xs[idx] = (col * cellStep).roundToInt()
            ys[idx] = (row * cellStep).roundToInt()
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            for (idx in placeables.indices) {
                placeables[idx]?.place(xs[idx], ys[idx])
            }
        }
    }
}

@Composable
private fun DraggedPieceLayer(
    piece: Piece,
    offsetProvider: () -> Offset
) {
    Image(
        painter = painterResource(id = pieceDrawableRes(piece)),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize(0.125f * 1.15f)
            .graphicsLayer {
                val ptr = offsetProvider()
                translationX = ptr.x - size.width / 2f
                translationY = ptr.y - size.height / 2f
            }
    )
}

@Composable
private fun PromotionPickerOverlay(
    pendingPromotion: PendingPromotion,
    onSelect: (PieceType) -> Unit,
    onCancel: () -> Unit
) {
    Layout(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .clickable { onCancel() },
        content = {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF2B2926))
                    .border(1.dp, Color(0xFF00B8D4), RoundedCornerShape(10.dp))
            )
            for (type in PieceType.PROMOTION_TYPES) {
                val promoPiece = Piece(pendingPromotion.color, type)
                Box(
                    modifier = Modifier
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
    ) { measurables, constraints ->
        val boardPx = minOf(constraints.maxWidth, constraints.maxHeight)
        val btnPx = (boardPx / 8f).roundToInt().coerceIn(36.dp.roundToPx(), 56.dp.roundToPx())
        val gapPx = 8.dp.roundToPx()
        val padPx = 8.dp.roundToPx()
        val pieceCount = measurables.size - 1
        val cardWidth = pieceCount * btnPx + (pieceCount - 1).coerceAtLeast(0) * gapPx + padPx * 2
        val cardHeight = btnPx + padPx * 2
        val cardPlaceable = measurables[0].measure(Constraints.fixed(cardWidth, cardHeight))
        val pieceConstraints = Constraints.fixed(btnPx, btnPx)
        val piecePlaceables = Array(pieceCount) { i ->
            measurables[i + 1].measure(pieceConstraints)
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            val cardX = (constraints.maxWidth - cardWidth) / 2
            val cardY = (constraints.maxHeight - cardHeight) / 2
            cardPlaceable.place(cardX, cardY)
            for (i in piecePlaceables.indices) {
                piecePlaceables[i].place(cardX + padPx + i * (btnPx + gapPx), cardY + padPx)
            }
        }
    }
}
