package io.github.subhamtyagi.mini.chess.ui.views

import android.graphics.Paint
import android.graphics.Typeface
import androidx.annotation.DrawableRes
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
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
import io.github.subhamtyagi.mini.chess.chess.PendingPromotion
import io.github.subhamtyagi.mini.chess.chess.Piece
import io.github.subhamtyagi.mini.chess.chess.PieceColor
import io.github.subhamtyagi.mini.chess.chess.PieceType
import io.github.subhamtyagi.mini.chess.chess.Square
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
    showCoordinates: Boolean = true,
    highlightLastMove: Boolean = true,
    showLegalMoves: Boolean = true,
    isArrowMode: Boolean = false,
    arrowColorMode: ArrowColorMode = ArrowColorMode.AUTO,
    arrows: List<BoardArrow> = emptyList(),
    circles: List<BoardCircle> = emptyList(),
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

            // Pieces
            for (i in 0 until 64) {
                val sq = Square(i)
                val piece = position[sq] ?: continue
                if (sq == draggingFrom) continue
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

            // Lichess-style circles & move visualization arrows above pieces
            val previewFrom = arrowDragFrom
            val previewTo = arrowDragTo
            if (circles.isNotEmpty() || arrows.isNotEmpty() || (previewFrom != null && previewTo != null && previewFrom != previewTo)) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cellSize = minOf(size.width, size.height) / 8f

                    fun squareCenter(sq: Square): Offset {
                        val col = if (isFlipped) 7 - sq.file else sq.file
                        val row = if (isFlipped) sq.rank else 7 - sq.rank
                        return Offset((col + 0.5f) * cellSize, (row + 0.5f) * cellSize)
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
                            color = Color(arrow.color.argb)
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
    color: Color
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
}
