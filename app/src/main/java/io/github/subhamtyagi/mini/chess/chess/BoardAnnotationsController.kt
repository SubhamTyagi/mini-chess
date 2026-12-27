package io.github.subhamtyagi.mini.chess.chess

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Manages user-drawn arrows, numbered tactic arrow sequencing, square circles, and engine hints.
 */
internal class BoardAnnotationsController {
    var arrowDrawMode by mutableStateOf(ArrowDrawMode.OFF)
    val isArrowMode: Boolean get() = arrowDrawMode != ArrowDrawMode.OFF

    var arrows by mutableStateOf<List<BoardArrow>>(emptyList())
        private set
    var circles by mutableStateOf<List<BoardCircle>>(emptyList())
        private set
    var hintArrow by mutableStateOf<BoardArrow?>(null)

    private var lastNumberedSide: PieceColor? = null
    private var currentArrowStep: Int = 0
    private var sameStepSideCount: Int = 0

    fun cycleArrowMode(): ArrowDrawMode {
        arrowDrawMode = when (arrowDrawMode) {
            ArrowDrawMode.OFF -> ArrowDrawMode.NORMAL
            ArrowDrawMode.NORMAL -> ArrowDrawMode.NUMBERED
            ArrowDrawMode.NUMBERED -> ArrowDrawMode.OFF
        }
        return arrowDrawMode
    }

    fun disableArrowMode() {
        arrowDrawMode = ArrowDrawMode.OFF
    }

    /**
     * Handles a user arrow drag gesture according to [arrowDrawMode]:
     * - [ArrowDrawMode.NORMAL]: draws/toggles an unnumbered arrow using [colorMode].
     * - [ArrowDrawMode.NUMBERED]: assigns a sequence number (1, 2, 3...) that increments
     *   whenever the side changes (White <-> Black). Additional arrows for the same side
     *   before switching keep the same number and cycle through distinct colors.
     */
    fun drawUserArrow(
        position: ChessPosition,
        from: Square,
        to: Square,
        colorMode: ArrowColorMode
    ): Boolean {
        if (from == to) return false
        if (arrowDrawMode != ArrowDrawMode.NUMBERED) {
            return toggleArrow(position, from, to, resolveArrowColor(position, from, colorMode))
        }
        val existing = arrows.firstOrNull { it.from == from && it.to == to }
        if (existing != null) {
            arrows = arrows.filterNot { it.from == from && it.to == to }
            if (arrows.none { it.number != null }) resetNumbering()
            return true
        }
        if (!position.isValidArrowMove(from, to)) return false

        val side = position[from]?.color
        if (currentArrowStep == 0 || lastNumberedSide == null) {
            currentArrowStep = 1
            sameStepSideCount = 0
            lastNumberedSide = side
        } else if (side != null && side != lastNumberedSide) {
            currentArrowStep += 1
            sameStepSideCount = 0
            lastNumberedSide = side
        } else {
            sameStepSideCount += 1
        }
        val palette = if (side == PieceColor.BLACK) BLACK_NUMBERED_PALETTE else WHITE_NUMBERED_PALETTE
        val color = palette[sameStepSideCount % palette.size]
        arrows = arrows + BoardArrow(from, to, color, number = currentArrowStep)
        return true
    }

    fun resolveArrowColor(
        position: ChessPosition,
        originSquare: Square,
        mode: ArrowColorMode
    ): ArrowColor = when (mode) {
        ArrowColorMode.AUTO -> when (position[originSquare]?.color) {
            PieceColor.WHITE -> ArrowColor.GREEN
            PieceColor.BLACK -> ArrowColor.RED
            null -> ArrowColor.BLUE
        }
        ArrowColorMode.GREEN -> ArrowColor.GREEN
        ArrowColorMode.RED -> ArrowColor.RED
        ArrowColorMode.BLUE -> ArrowColor.BLUE
        ArrowColorMode.ORANGE -> ArrowColor.ORANGE
    }

    fun toggleArrow(
        position: ChessPosition,
        from: Square,
        to: Square,
        color: ArrowColor,
        number: Int? = null
    ): Boolean {
        if (from == to) return false
        val existing = arrows.firstOrNull { it.from == from && it.to == to }
        if (existing != null) {
            arrows = if (existing.color == color) {
                arrows.filterNot { it.from == from && it.to == to }
            } else {
                arrows.map {
                    if (it.from == from && it.to == to) BoardArrow(from, to, color, number ?: it.number)
                    else it
                }
            }
            if (arrows.none { it.number != null }) resetNumbering()
            return true
        }
        if (!position.isValidArrowMove(from, to)) return false
        arrows = arrows + BoardArrow(from, to, color, number)
        return true
    }

    fun toggleCircle(square: Square, color: ArrowColor) {
        val existing = circles.firstOrNull { it.square == square }
        circles = when {
            existing == null -> circles + BoardCircle(square, color)
            existing.color == color -> circles.filterNot { it.square == square }
            else -> circles.map { if (it.square == square) BoardCircle(square, color) else it }
        }
    }

    fun clear() {
        if (arrows.isNotEmpty()) arrows = emptyList()
        if (circles.isNotEmpty()) circles = emptyList()
        if (hintArrow != null) hintArrow = null
        resetNumbering()
    }

    private fun resetNumbering() {
        lastNumberedSide = null
        currentArrowStep = 0
        sameStepSideCount = 0
    }

    companion object {
        private val WHITE_NUMBERED_PALETTE = listOf(
            ArrowColor.GREEN, ArrowColor.BLUE, ArrowColor.TEAL, ArrowColor.ORANGE,
            ArrowColor.PURPLE, ArrowColor.YELLOW, ArrowColor.PINK, ArrowColor.RED
        )
        private val BLACK_NUMBERED_PALETTE = listOf(
            ArrowColor.RED, ArrowColor.ORANGE, ArrowColor.PURPLE, ArrowColor.PINK,
            ArrowColor.YELLOW, ArrowColor.TEAL, ArrowColor.BLUE, ArrowColor.GREEN
        )
    }
}
