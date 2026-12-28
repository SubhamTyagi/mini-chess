package io.github.subhamtyagi.mini.chess.ui.views

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import io.github.subhamtyagi.mini.chess.chess.ArrowColor
import io.github.subhamtyagi.mini.chess.chess.ArrowColorMode
import io.github.subhamtyagi.mini.chess.chess.ArrowRuleSnapshot
import io.github.subhamtyagi.mini.chess.chess.BoardArrow
import io.github.subhamtyagi.mini.chess.chess.BoardCircle
import io.github.subhamtyagi.mini.chess.chess.BoardTheme
import io.github.subhamtyagi.mini.chess.chess.ChessPosition
import io.github.subhamtyagi.mini.chess.chess.Move
import io.github.subhamtyagi.mini.chess.chess.PieceColor
import io.github.subhamtyagi.mini.chess.chess.Square
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private val SelectedSquareColor = Color(0x9914551E)
private val LegalIndicatorColor = Color(0x6614551E)
private val CheckHighlightColor = Color(0xFFEB0000)
private val CheckGradientColors = listOf(
    CheckHighlightColor.copy(alpha = 0.9f),
    CheckHighlightColor.copy(alpha = 0.45f),
    Color.Transparent
)

internal fun createCheckSquareBrush(
    checkSquare: Square,
    isFlipped: Boolean,
    cellSize: Float
): Brush {
    val col = if (isFlipped) 7 - checkSquare.file else checkSquare.file
    val row = if (isFlipped) checkSquare.rank else 7 - checkSquare.rank
    val center = Offset((col + 0.5f) * cellSize, (row + 0.5f) * cellSize)
    return Brush.radialGradient(
        colors = CheckGradientColors,
        center = center,
        radius = (cellSize * 0.65f).coerceAtLeast(1f)
    )
}

internal fun DrawScope.drawBoardSquares(
    position: ChessPosition,
    isFlipped: Boolean,
    boardTheme: BoardTheme,
    lastMove: Move?,
    highlightLastMove: Boolean,
    selectedSquare: Square?,
    draggingFrom: Square?,
    checkSquare: Square?,
    checkBrush: Brush?,
    showLegalMoves: Boolean,
    legalTargetSet: Set<Square>
) {
    val cellSize = size.width / 8f
    for (row in 0..7) {
        for (col in 0..7) {
            val file = if (isFlipped) 7 - col else col
            val rank = if (isFlipped) row else 7 - row
            val square = Square.of(file, rank)
            val isLight = square.isLight
            val isLastMove = highlightLastMove && lastMove != null &&
                (square == lastMove.from || square == lastMove.to)

            val background = when {
                isLastMove -> if (isLight) boardTheme.lastMoveLight else boardTheme.lastMoveDark
                isLight -> boardTheme.lightSquare
                else -> boardTheme.darkSquare
            }
            val topLeft = Offset(col * cellSize, row * cellSize)
            drawRect(color = background, topLeft = topLeft, size = Size(cellSize, cellSize))

            if (square == selectedSquare || square == draggingFrom) {
                drawRect(color = SelectedSquareColor, topLeft = topLeft, size = Size(cellSize, cellSize))
            }

            if (square == checkSquare && checkBrush != null) {
                drawRect(
                    brush = checkBrush,
                    topLeft = topLeft,
                    size = Size(cellSize, cellSize)
                )
            }

            if (showLegalMoves && square in legalTargetSet) {
                val center = Offset(topLeft.x + cellSize / 2f, topLeft.y + cellSize / 2f)
                if (position[square] != null) {
                    drawCircle(
                        color = LegalIndicatorColor,
                        radius = cellSize * 0.45f,
                        center = center,
                        style = Stroke(width = cellSize * 0.1f)
                    )
                } else {
                    drawCircle(
                        color = LegalIndicatorColor,
                        radius = cellSize * 0.155f,
                        center = center
                    )
                }
            }
        }
    }
}

/** Draw rank & file coordinates strictly inside each edge square (zero overflow). */
internal fun DrawScope.drawBoardCoordinates(
    isFlipped: Boolean,
    boardTheme: BoardTheme,
    coordPaint: Paint
) {
    val cellSize = size.width / 8f
    coordPaint.textSize = (cellSize * 0.23f).coerceIn(10f, 36f)
    val padPx = (cellSize * 0.06f).coerceAtLeast(2f)
    val fm = coordPaint.fontMetrics
    val nativeCanvas = drawContext.canvas.nativeCanvas

    for (i in 0..7) {
        val rankLabel = if (isFlipped) (i + 1).toString() else (8 - i).toString()
        coordPaint.textAlign = Paint.Align.LEFT
        coordPaint.color = (if (i % 2 == 0) boardTheme.darkSquare else boardTheme.lightSquare).toArgb()
        nativeCanvas.drawText(rankLabel, padPx, i * cellSize + padPx - fm.ascent, coordPaint)

        val fileLabel = if (isFlipped) ('h' - i).toString() else ('a' + i).toString()
        coordPaint.textAlign = Paint.Align.RIGHT
        coordPaint.color = (if (i % 2 == 1) boardTheme.darkSquare else boardTheme.lightSquare).toArgb()
        nativeCanvas.drawText(fileLabel, (i + 1) * cellSize - padPx, size.height - padPx - fm.descent, coordPaint)
    }
}

@Composable
internal fun BoardAnnotationsCanvas(
    position: ChessPosition,
    isFlipped: Boolean,
    arrowColorMode: ArrowColorMode,
    arrowRuleSnapshot: ArrowRuleSnapshot?,
    engineArrow: BoardArrow?,
    arrows: List<BoardArrow>,
    circles: List<BoardCircle>,
    previewFromProvider: () -> Square?,
    previewToProvider: () -> Square?
) {
    val arrowPath = remember { Path() }
    val badgePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
    }

    Spacer(
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                onDrawBehind {
                    val cellSize = minOf(size.width, size.height) / 8f

                    fun squareCenter(square: Square): Offset {
                        val col = if (isFlipped) 7 - square.file else square.file
                        val row = if (isFlipped) square.rank else 7 - square.rank
                        return Offset((col + 0.5f) * cellSize, (row + 0.5f) * cellSize)
                    }

                    // Draw engine best-move/hint arrow underneath user arrows.
                    if (engineArrow != null) {
                        drawChessArrow(
                            from = squareCenter(engineArrow.from),
                            to = squareCenter(engineArrow.to),
                            cellSize = cellSize,
                            color = Color(engineArrow.color.argb),
                            arrowPath = arrowPath,
                            badgePaint = badgePaint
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
                            arrowPath = arrowPath,
                            badgePaint = badgePaint,
                            number = arrow.number
                        )
                    }

                    val previewFrom = previewFromProvider()
                    val previewTo = previewToProvider()
                    val isPreviewValid = if (previewFrom != null && previewTo != null && previewFrom != previewTo) {
                        arrowRuleSnapshot?.isValid(previewFrom, previewTo)
                            ?: position.isValidArrowMove(previewFrom, previewTo)
                    } else false
                    if (isPreviewValid && previewFrom != null && previewTo != null) {
                        val originColor = arrowRuleSnapshot?.originColor(previewFrom)
                            ?: position[previewFrom]?.color
                        val previewColor = resolvePreviewArrowColor(arrowColorMode, originColor)
                        drawChessArrow(
                            from = squareCenter(previewFrom),
                            to = squareCenter(previewTo),
                            cellSize = cellSize,
                            color = Color(previewColor.argb).copy(alpha = 0.55f),
                            arrowPath = arrowPath,
                            badgePaint = badgePaint
                        )
                    }
                }
            }
    )
}

private fun resolvePreviewArrowColor(mode: ArrowColorMode, pieceColor: PieceColor?): ArrowColor =
    when (mode) {
        ArrowColorMode.AUTO -> when (pieceColor) {
            PieceColor.WHITE -> ArrowColor.GREEN
            PieceColor.BLACK -> ArrowColor.RED
            null -> ArrowColor.BLUE
        }
        ArrowColorMode.GREEN -> ArrowColor.GREEN
        ArrowColorMode.RED -> ArrowColor.RED
        ArrowColorMode.BLUE -> ArrowColor.BLUE
        ArrowColorMode.ORANGE -> ArrowColor.ORANGE
    }

private fun DrawScope.drawChessArrow(
    from: Offset,
    to: Offset,
    cellSize: Float,
    color: Color,
    arrowPath: Path,
    badgePaint: Paint,
    number: Int? = null
) {
    val dx = to.x - from.x
    val dy = to.y - from.y
    val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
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
    arrowPath.rewind()
    arrowPath.apply {
        moveTo(sx + perpX * shaftHalfWidth, sy + perpY * shaftHalfWidth)
        lineTo(baseX + perpX * shaftHalfWidth, baseY + perpY * shaftHalfWidth)
        lineTo(baseX + perpX * headHalfWidth, baseY + perpY * headHalfWidth)
        lineTo(tipX, tipY)
        lineTo(baseX - perpX * headHalfWidth, baseY - perpY * headHalfWidth)
        lineTo(baseX - perpX * shaftHalfWidth, baseY - perpY * shaftHalfWidth)
        lineTo(sx - perpX * shaftHalfWidth, sy - perpY * shaftHalfWidth)
        close()
    }
    drawPath(path = arrowPath, color = color)

    if (number != null) {
        drawArrowNumberBadge(
            center = Offset(sx + (baseX - sx) * 0.45f, sy + (baseY - sy) * 0.45f),
            cellSize = cellSize,
            color = color,
            badgePaint = badgePaint,
            number = number
        )
    }
}

private fun DrawScope.drawArrowNumberBadge(
    center: Offset,
    cellSize: Float,
    color: Color,
    badgePaint: Paint,
    number: Int
) {
    val badgeRadius = cellSize * 0.165f
    drawCircle(color = color.copy(alpha = 0.96f), radius = badgeRadius, center = center)
    drawCircle(
        color = Color.White,
        radius = badgeRadius,
        center = center,
        style = Stroke(width = (cellSize * 0.028f).coerceAtLeast(1.5f))
    )
    val label = number.toString()
    badgePaint.textSize = if (label.length >= 2) cellSize * 0.19f else cellSize * 0.23f
    val fm = badgePaint.fontMetrics
    drawContext.canvas.nativeCanvas.drawText(
        label,
        center.x,
        center.y - (fm.ascent + fm.descent) / 2f,
        badgePaint
    )
}
