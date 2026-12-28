package io.github.subhamtyagi.mini.chess.chess

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs

internal class ArrowSequenceState(
    val preStepPosition: ChessPosition,
    val postStepPosition: ChessPosition,
    val lastSide: PieceColor?,
    val currentStep: Int,
    val sameStepCount: Int,
    val currentStepDestinations: Set<Square>
) {
    /**
     * Resolves the effective board for a drag starting at [from]:
     * - If continuing from a square reached inside the current step, or switching sides/stepping
     *   onto post-step state, use [postStepPosition] (so moved pieces act from their destinations).
     * - If drawing another alternative candidate for the current step's side from an untouched
     *   origin, use [preStepPosition] (allowing multiple branches from the same piece with the same number).
     */
    fun evaluationPositionFor(from: Square): ChessPosition {
        if (currentStep == 0 || lastSide == null) return preStepPosition
        if (from in currentStepDestinations) return postStepPosition
        val prePiece = preStepPosition[from]
        if (prePiece != null && prePiece.color == lastSide) return preStepPosition
        return postStepPosition
    }
}

class ArrowRuleSnapshot internal constructor(
    private val isNumbered: Boolean,
    private val basePosition: ChessPosition,
    private val state: ArrowSequenceState?
) {
    fun isValid(from: Square, to: Square): Boolean =
        evaluationPosition(from).isValidArrowMove(from, to)

    fun originColor(from: Square): PieceColor? =
        evaluationPosition(from)[from]?.color

    private fun evaluationPosition(from: Square): ChessPosition =
        if (isNumbered && state != null) state.evaluationPositionFor(from) else basePosition
}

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

    fun arrowRuleSnapshot(position: ChessPosition): ArrowRuleSnapshot =
        if (arrowDrawMode == ArrowDrawMode.NUMBERED) {
            ArrowRuleSnapshot(isNumbered = true, basePosition = position, state = computeSequenceState(position))
        } else {
            ArrowRuleSnapshot(isNumbered = false, basePosition = position, state = null)
        }

    fun projectedPosition(position: ChessPosition): ChessPosition =
        if (arrowDrawMode == ArrowDrawMode.NUMBERED) computeSequenceState(position).postStepPosition
        else position

    /**
     * Handles a user arrow drag gesture according to [arrowDrawMode]:
     * - [ArrowDrawMode.NORMAL]: draws/toggles an unnumbered arrow using [colorMode].
     * - [ArrowDrawMode.NUMBERED]: replays completed steps onto [position] while preserving
     *   same-step branching (e.g. Nf6->g5 and Nf6->e5 share the step number in distinct colors),
     *   and advances pieces onto their destination squares for subsequent steps/continuations.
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
            return true
        }

        val state = computeSequenceState(position)
        val evalPos = state.evaluationPositionFor(from)
        if (!evalPos.isValidArrowMove(from, to)) return false

        val side = evalPos[from]?.color
        val nextStep: Int
        val nextSameStepCount: Int
        if (state.currentStep == 0 || state.lastSide == null) {
            nextStep = 1
            nextSameStepCount = 0
        } else if ((side != null && side != state.lastSide) || from in state.currentStepDestinations) {
            nextStep = state.currentStep + 1
            nextSameStepCount = 0
        } else {
            nextStep = state.currentStep
            nextSameStepCount = state.sameStepCount + 1
        }
        val palette = if (side == PieceColor.BLACK) BLACK_NUMBERED_PALETTE else WHITE_NUMBERED_PALETTE
        val color = palette[nextSameStepCount % palette.size]
        arrows = arrows + BoardArrow(from, to, color, number = nextStep)
        return true
    }

    private fun computeSequenceState(basePosition: ChessPosition): ArrowSequenceState {
        val numbered = arrows.filter { it.number != null }
        if (numbered.isEmpty()) {
            return ArrowSequenceState(
                preStepPosition = basePosition,
                postStepPosition = basePosition,
                lastSide = null,
                currentStep = 0,
                sameStepCount = 0,
                currentStepDestinations = emptySet()
            )
        }

        // Partition numbered arrows into consecutive step groups so all same-step branches evaluate on preStepPos.
        val stepGroups = mutableListOf<Pair<Int, List<BoardArrow>>>()
        for (arrow in numbered) {
            val step = arrow.number!!
            val last = stepGroups.lastOrNull()
            if (last != null && last.first == step) {
                stepGroups[stepGroups.lastIndex] = step to (last.second + arrow)
            } else {
                stepGroups.add(step to listOf(arrow))
            }
        }

        var preStepPos = basePosition
        var doublePushTargets = emptySet<Square>()
        for (i in 0 until stepGroups.lastIndex) {
            val (nextPos, nextDoublePushes) = preStepPos.applyArrowStep(stepGroups[i].second, doublePushTargets)
            preStepPos = nextPos
            doublePushTargets = nextDoublePushes
        }

        val (lastStepNum, lastStepArrows) = stepGroups.last()
        val (postStepPos, _) = preStepPos.applyArrowStep(lastStepArrows, doublePushTargets)
        val stepDestinations = mutableSetOf<Square>()
        var lastSide: PieceColor? = null
        for (arrow in lastStepArrows) {
            val moving = preStepPos[arrow.from]
            if (moving != null) lastSide = moving.color
            stepDestinations.add(arrow.to)
            addCastledRookDestination(moving, arrow.from, arrow.to, stepDestinations)
        }

        return ArrowSequenceState(
            preStepPosition = preStepPos,
            postStepPosition = postStepPos,
            lastSide = lastSide,
            currentStep = lastStepNum,
            sameStepCount = (lastStepArrows.size - 1).coerceAtLeast(0),
            currentStepDestinations = stepDestinations
        )
    }

    private fun addCastledRookDestination(
        moving: Piece?,
        from: Square,
        to: Square,
        destinations: MutableSet<Square>
    ) {
        if (moving?.type != PieceType.KING || abs(to.file - from.file) != 2 || from.rank != to.rank) return
        when {
            moving.color == PieceColor.WHITE && from == Square.E1 && to == Square.G1 -> destinations.add(Square.F1)
            moving.color == PieceColor.WHITE && from == Square.E1 && to == Square.C1 -> destinations.add(Square.D1)
            moving.color == PieceColor.BLACK && from == Square.E8 && to == Square.G8 -> destinations.add(Square.F8)
            moving.color == PieceColor.BLACK && from == Square.E8 && to == Square.C8 -> destinations.add(Square.D8)
        }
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
