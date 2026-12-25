package io.github.subhamtyagi.mini.chess.chess

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

data class PendingPromotion(
    val from: Square,
    val to: Square,
    val color: PieceColor
)

enum class OverlayPanel {
    NONE,
    IMPORT_EXPORT,
    EDITOR,
    SETTINGS
}

class AnalysisGame {
    private var nextNodeId = 1

    var headers by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    var rootNode by mutableStateOf(
        MoveNode(id = 0, position = ChessPosition.startingPosition())
    )
        private set

    var currentNode by mutableStateOf(rootNode)
        private set

    /** Monotonically incremented whenever the variation tree mutates (for Compose recomposition). */
    var treeVersion by mutableIntStateOf(0)
        private set

    var isFlipped by mutableStateOf(false)
    var isArrowMode by mutableStateOf(false)
    var arrows by mutableStateOf<List<BoardArrow>>(emptyList())
        private set
    var circles by mutableStateOf<List<BoardCircle>>(emptyList())
        private set
    var selectedSquare by mutableStateOf<Square?>(null)
    var legalTargets by mutableStateOf<List<Move>>(emptyList())
    var pendingPromotion by mutableStateOf<PendingPromotion?>(null)
    var activePanel by mutableStateOf(OverlayPanel.NONE)

    // Board Editor state
    var editorPosition by mutableStateOf(ChessPosition.startingPosition())
    var editorBrush by mutableStateOf<Piece?>(Piece(PieceColor.WHITE, PieceType.PAWN))
    var editorError by mutableStateOf<String?>(null)

    val currentPosition: ChessPosition
        get() = currentNode.position

    val lastMove: Move?
        get() = currentNode.move

    val canGoBack: Boolean
        get() = currentNode.parent != null

    val canGoForward: Boolean
        get() = currentNode.children.isNotEmpty()

    fun gameStatus(): GameStatus {
        val currentKey = currentNode.position.positionKey()
        val count = currentNode.pathFromRoot().count { it.position.positionKey() == currentKey }
        return currentNode.position.gameStatus(count)
    }

    fun capturedSummary(): CapturedSummary = currentNode.position.capturedSummary()

    fun checkSquare(): Square? =
        if (currentNode.position.isInCheck()) currentNode.position.findKing(currentNode.position.sideToMove)
        else null

    fun flipBoard() {
        isFlipped = !isFlipped
    }

    fun toggleArrowMode() {
        isArrowMode = !isArrowMode
        if (isArrowMode) {
            clearSelection()
            if (activePanel == OverlayPanel.EDITOR) {
                activePanel = OverlayPanel.NONE
            }
        }
    }

    fun resolveArrowColor(originSquare: Square, mode: ArrowColorMode): ArrowColor = when (mode) {
        ArrowColorMode.AUTO -> when (currentPosition[originSquare]?.color) {
            PieceColor.WHITE -> ArrowColor.GREEN
            PieceColor.BLACK -> ArrowColor.RED
            null -> ArrowColor.BLUE
        }
        ArrowColorMode.GREEN -> ArrowColor.GREEN
        ArrowColorMode.RED -> ArrowColor.RED
        ArrowColorMode.BLUE -> ArrowColor.BLUE
        ArrowColorMode.ORANGE -> ArrowColor.ORANGE
    }

    fun toggleArrow(from: Square, to: Square, color: ArrowColor): Boolean {
        if (from == to) return false
        val existing = arrows.firstOrNull { it.from == from && it.to == to }
        if (existing != null) {
            arrows = if (existing.color == color) {
                arrows.filterNot { it.from == from && it.to == to }
            } else {
                arrows.map { if (it.from == from && it.to == to) BoardArrow(from, to, color) else it }
            }
            return true
        }
        if (!currentPosition.isValidArrowMove(from, to)) {
            return false
        }
        arrows = arrows + BoardArrow(from, to, color)
        return true
    }

    fun toggleCircle(square: Square, color: ArrowColor) {
        val existing = circles.firstOrNull { it.square == square }
        circles = if (existing != null) {
            if (existing.color == color) {
                circles.filterNot { it.square == square }
            } else {
                circles.map { if (it.square == square) BoardCircle(square, color) else it }
            }
        } else {
            circles + BoardCircle(square, color)
        }
    }

    fun clearAnnotations() {
        if (arrows.isNotEmpty()) arrows = emptyList()
        if (circles.isNotEmpty()) circles = emptyList()
    }

    fun clearSelection() {
        selectedSquare = null
        legalTargets = emptyList()
        pendingPromotion = null
    }

    fun onSquareTap(square: Square) {
        if (activePanel == OverlayPanel.EDITOR) {
            applyEditorBrush(square)
            return
        }
        if (pendingPromotion != null) {
            pendingPromotion = null
            return
        }

        val selected = selectedSquare
        if (selected != null) {
            if (selected == square) {
                clearSelection()
                return
            }
            val matchingMoves = legalTargets.filter { it.to == square }
            if (matchingMoves.isNotEmpty()) {
                attemptMove(selected, square, matchingMoves)
                return
            }
        }

        val piece = currentNode.position[square]
        if (piece != null && piece.color == currentNode.position.sideToMove) {
            selectedSquare = square
            legalTargets = currentNode.position.legalMovesFrom(square)
        } else {
            clearSelection()
        }
    }

    fun onPieceDrop(from: Square, to: Square) {
        if (activePanel == OverlayPanel.EDITOR) {
            val piece = editorPosition[from] ?: return
            if (from != to) {
                editorPosition = editorPosition.withPiece(from, null).withPiece(to, piece)
                editorError = null
            }
            return
        }
        if (from == to) return
        val moves = currentNode.position.legalMovesFrom(from).filter { it.to == to }
        if (moves.isNotEmpty()) {
            attemptMove(from, to, moves)
        } else {
            clearSelection()
        }
    }

    private fun attemptMove(from: Square, to: Square, matchingMoves: List<Move>) {
        if (matchingMoves.any { it.promotion != null }) {
            pendingPromotion = PendingPromotion(from, to, currentNode.position.sideToMove)
            selectedSquare = null
            legalTargets = emptyList()
        } else {
            playMove(matchingMoves.first())
        }
    }

    fun completePromotion(pieceType: PieceType) {
        val pending = pendingPromotion ?: return
        val move = currentNode.position.legalMovesFrom(pending.from)
            .firstOrNull { it.to == pending.to && it.promotion == pieceType }
        pendingPromotion = null
        if (move != null) {
            playMove(move)
        }
    }

    fun cancelPromotion() {
        pendingPromotion = null
    }

    fun playMove(move: Move): Boolean {
        val existing = currentNode.findChildByMove(move)
        if (existing != null) {
            currentNode = existing
            clearAnnotations()
            clearSelection()
            return true
        }
        val nextPos = currentNode.position.applyMove(move) ?: return false
        val san = currentNode.position.toSan(move)
        val node = MoveNode(
            id = nextNodeId++,
            position = nextPos,
            move = move,
            san = san,
            ply = currentNode.ply + 1,
            parent = currentNode
        )
        currentNode.children.add(node)
        currentNode = node
        treeVersion++
        clearAnnotations()
        clearSelection()
        return true
    }

    fun jumpToNode(node: MoveNode) {
        currentNode = node
        clearAnnotations()
        clearSelection()
    }

    fun goToStart() {
        currentNode = rootNode
        clearAnnotations()
        clearSelection()
    }

    fun goBack() {
        currentNode.parent?.let {
            currentNode = it
            clearAnnotations()
            clearSelection()
        }
    }

    fun goForward() {
        currentNode.children.firstOrNull()?.let {
            currentNode = it
            clearAnnotations()
            clearSelection()
        }
    }

    fun goToEnd() {
        var cur = currentNode
        while (cur.children.isNotEmpty()) {
            cur = cur.children.first()
        }
        currentNode = cur
        clearAnnotations()
        clearSelection()
    }

    fun promoteVariation(node: MoveNode) {
        val parent = node.parent ?: return
        val idx = parent.children.indexOf(node)
        if (idx > 0) {
            parent.children.removeAt(idx)
            parent.children.add(0, node)
            treeVersion++
        }
    }

    fun deleteFromNode(node: MoveNode) {
        val parent = node.parent ?: return
        val currentPath = currentNode.pathFromRoot()
        parent.children.remove(node)
        if (node in currentPath) {
            currentNode = parent
        }
        treeVersion++
        clearSelection()
    }

    fun resetGame() {
        headers = emptyMap()
        nextNodeId = 1
        val root = MoveNode(id = 0, position = ChessPosition.startingPosition())
        rootNode = root
        currentNode = root
        treeVersion++
        isArrowMode = false
        clearAnnotations()
        clearSelection()
        activePanel = OverlayPanel.NONE
    }

    fun importFen(fen: String): Result<Unit> {
        val pos = ChessPosition.fromFen(fen).getOrElse { return Result.failure(it) }
        val validationError = pos.isValidForAnalysis()
        if (validationError != null) {
            return Result.failure(IllegalArgumentException(validationError))
        }
        val startPly = (pos.fullMoveNumber - 1) * 2 +
            if (pos.sideToMove == PieceColor.BLACK) 1 else 0
        headers = emptyMap()
        nextNodeId = 1
        val root = MoveNode(id = 0, position = pos, ply = startPly)
        rootNode = root
        currentNode = root
        treeVersion++
        clearAnnotations()
        clearSelection()
        activePanel = OverlayPanel.NONE
        return Result.success(Unit)
    }

    fun importPgn(pgn: String): Result<Unit> {
        val parsed = PgnParser.parse(pgn).getOrElse { return Result.failure(it) }
        headers = parsed.headers
        rootNode = parsed.root
        nextNodeId = parsed.nextNodeId
        // Start at the beginning of the imported game so the user can step through it like a book!
        currentNode = parsed.root
        treeVersion++
        clearAnnotations()
        clearSelection()
        activePanel = OverlayPanel.NONE
        return Result.success(Unit)
    }

    fun exportFen(): String = currentNode.position.toFen()

    fun exportPgn(): String {
        val result = when (gameStatus()) {
            GameStatus.CHECKMATE_WHITE -> "1-0"
            GameStatus.CHECKMATE_BLACK -> "0-1"
            GameStatus.STALEMATE,
            GameStatus.DRAW_FIFTY_MOVE,
            GameStatus.DRAW_INSUFFICIENT_MATERIAL,
            GameStatus.DRAW_REPETITION -> "1/2-1/2"
            else -> "*"
        }
        return PgnParser.export(rootNode, headers, result)
    }

    // --- Board Editor ---

    fun openEditor() {
        editorPosition = currentNode.position
        editorError = null
        isArrowMode = false
        clearAnnotations()
        clearSelection()
        activePanel = OverlayPanel.EDITOR
    }

    fun closeEditor() {
        activePanel = OverlayPanel.NONE
        editorError = null
    }

    fun applyEditorBrush(square: Square) {
        editorPosition = editorPosition.withPiece(square, editorBrush)
        editorError = null
    }

    fun editorLoadStart() {
        editorPosition = ChessPosition.startingPosition()
        editorError = null
    }

    fun editorClearBoard() {
        editorPosition = ChessPosition.emptyPosition()
        editorError = null
    }

    fun editorSetSideToMove(color: PieceColor) {
        editorPosition = editorPosition.withEditorSettings(sideToMove = color)
        editorError = null
    }

    fun editorToggleCastling(
        wk: Boolean = editorPosition.castlingRights.whiteKingSide,
        wq: Boolean = editorPosition.castlingRights.whiteQueenSide,
        bk: Boolean = editorPosition.castlingRights.blackKingSide,
        bq: Boolean = editorPosition.castlingRights.blackQueenSide
    ) {
        editorPosition = editorPosition.withEditorSettings(
            castlingRights = CastlingRights(wk, wq, bk, bq)
        )
        editorError = null
    }

    fun applyEditorPosition(): Boolean {
        val err = editorPosition.isValidForAnalysis()
        if (err != null) {
            editorError = err
            return false
        }
        return importFen(editorPosition.toFen()).isSuccess
    }
}
