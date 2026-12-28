package io.github.subhamtyagi.mini.chess.chess

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.subhamtyagi.mini.chess.chess.engine.EngineHelpers
import io.github.subhamtyagi.mini.chess.chess.engine.EngineLine
import io.github.subhamtyagi.mini.chess.chess.engine.EngineState
import io.github.subhamtyagi.mini.chess.chess.engine.GameMode
import io.github.subhamtyagi.mini.chess.chess.engine.MoveEvalResult
import io.github.subhamtyagi.mini.chess.chess.engine.MoveEvaluator
import io.github.subhamtyagi.mini.chess.chess.engine.NodeEval
import io.github.subhamtyagi.mini.chess.chess.engine.PlaySideChoice
import kotlin.random.Random

data class PendingPromotion(
    val from: Square,
    val to: Square,
    val color: PieceColor
)

enum class OverlayPanel {
    NONE,
    IMPORT_EXPORT,
    EDITOR,
    SETTINGS,
    PLAY_SETUP,
    RESOURCE_STATS
}

class AnalysisGame {
    private var nextNodeId = 1
    private var nextTempNodeId = -1
    private val preferredNextByNodeId = mutableMapOf<Int, Int>()
    private val annotations = BoardAnnotationsController()

    var headers by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    var rootNode by mutableStateOf(MoveNode(id = 0, position = ChessPosition.startingPosition()))
        private set

    var currentNode by mutableStateOf(rootNode)
        private set

    /**
     * When true (used in full-screen Game Analyzing Mode), board moves are recorded in a
     * temporary scratch list instead of mutating the loaded PGN tree.
     */
    var tempMovesEnabled by mutableStateOf(false)

    var tempNodes by mutableStateOf<List<MoveNode>>(emptyList())
        private set

    /** Index into [tempNodes] currently shown on the board; -1 means showing [currentNode]. */
    var tempIndex by mutableIntStateOf(-1)
        private set

    val hasTempMoves: Boolean
        get() = tempMovesEnabled && tempNodes.isNotEmpty()

    /** The node currently displayed on the board (temporary exploration move if active, else [currentNode]). */
    val activeNode: MoveNode
        get() = if (tempMovesEnabled && tempIndex in tempNodes.indices) tempNodes[tempIndex] else currentNode

    /** Monotonically incremented whenever the variation tree mutates (for Compose recomposition). */
    var treeVersion by mutableIntStateOf(0)
        private set

    var isFlipped by mutableStateOf(false)
    var arrowDrawMode: ArrowDrawMode
        get() = annotations.arrowDrawMode
        set(value) { annotations.arrowDrawMode = value }
    val isArrowMode: Boolean get() = annotations.isArrowMode
    val arrows: List<BoardArrow> get() = annotations.arrows
    val circles: List<BoardCircle> get() = annotations.circles

    var selectedSquare by mutableStateOf<Square?>(null)
    var legalTargets by mutableStateOf<List<Move>>(emptyList())
    var pendingPromotion by mutableStateOf<PendingPromotion?>(null)
    var activePanel by mutableStateOf(OverlayPanel.NONE)
    var pendingImportedFen by mutableStateOf<String?>(null)
    var pendingImportedFenError by mutableStateOf<String?>(null)

    // Stockfish Engine & Play vs Engine state
    var gameMode by mutableStateOf(GameMode.ANALYSIS)
        private set
    var playerColor by mutableStateOf(PieceColor.WHITE)
        private set
    var engineState by mutableStateOf(EngineState.STOPPED)
    var engineLines by mutableStateOf<List<EngineLine>>(emptyList())
    var engineArrow by mutableStateOf<BoardArrow?>(null)
    var hintArrow: BoardArrow?
        get() = annotations.hintArrow
        set(value) { annotations.hintArrow = value }
    var engineError by mutableStateOf<String?>(null)
    var whiteClockMs by mutableStateOf<Long?>(null)
    var blackClockMs by mutableStateOf<Long?>(null)
    var resignedBy by mutableStateOf<PieceColor?>(null)
        private set

    // Per-node engine evaluation cache (used for interactive move eval badges; never mutates PGN).
    var nodeEvals by mutableStateOf<Map<Int, NodeEval>>(emptyMap())
        private set
    var isScanningGame by mutableStateOf(false)
    var scanProgress by mutableStateOf<Pair<Int, Int>?>(null)

    // Board Editor state
    var editorPosition by mutableStateOf(ChessPosition.startingPosition())
    var editorBrush by mutableStateOf<Piece?>(Piece(PieceColor.WHITE, PieceType.PAWN))
    var editorError by mutableStateOf<String?>(null)

    val isUserTurn: Boolean
        get() = !gameStatus().isGameOver &&
            (gameMode != GameMode.PLAY_VS_ENGINE || currentPosition.sideToMove == playerColor)

    val currentPosition: ChessPosition get() = activeNode.position
    val lastMove: Move? get() = activeNode.move?.takeUnless { it.isNullMove }
    val canGoBack: Boolean
        get() = if (hasTempMoves) tempIndex >= 0 || currentNode.parent != null else currentNode.parent != null
    val canGoForward: Boolean
        get() = if (hasTempMoves) tempIndex < tempNodes.lastIndex else currentNode.children.isNotEmpty()

    // --- Evaluation cache ---

    fun recordNodeEval(nodeId: Int, eval: NodeEval) {
        val existing = nodeEvals[nodeId]
        if (existing == null || eval.depth >= existing.depth) {
            nodeEvals = nodeEvals + (nodeId to eval)
        }
    }

    fun clearNodeEvals() {
        if (nodeEvals.isNotEmpty()) nodeEvals = emptyMap()
        isScanningGame = false
        scanProgress = null
    }

    fun evalResultFor(node: MoveNode): MoveEvalResult? {
        val parent = node.parent ?: return null
        return MoveEvaluator.evaluateMove(
            parentEval = nodeEvals[parent.id],
            currentEval = nodeEvals[node.id],
            parentPos = parent.position,
            playedMove = node.move
        )
    }

    // --- Status & queries ---

    fun gameStatus(): GameStatus {
        resignedBy?.let { loser ->
            return if (loser == PieceColor.WHITE) GameStatus.RESIGNED_WHITE
            else GameStatus.RESIGNED_BLACK
        }
        val displayed = activeNode
        val currentKey = displayed.position.positionKey()
        val count = displayed.pathFromRoot().count { it.position.positionKey() == currentKey }
        return displayed.position.gameStatus(count)
    }

    fun capturedSummary(): CapturedSummary = activeNode.position.capturedSummary()

    fun checkSquare(): Square? {
        val pos = activeNode.position
        return if (pos.isInCheck()) pos.findKing(pos.sideToMove) else null
    }

    fun flipBoard() {
        isFlipped = !isFlipped
    }

    // --- Arrows & circles (delegated to BoardAnnotationsController) ---

    fun toggleArrowMode() {
        if (annotations.cycleArrowMode() != ArrowDrawMode.OFF) {
            clearSelection()
            if (activePanel == OverlayPanel.EDITOR) activePanel = OverlayPanel.NONE
        }
    }

    fun disableArrowMode() = annotations.disableArrowMode()

    fun drawUserArrow(from: Square, to: Square, colorMode: ArrowColorMode): Boolean =
        annotations.drawUserArrow(currentPosition, from, to, colorMode)

    fun effectiveArrowPosition(): ChessPosition = annotations.projectedPosition(currentPosition)

    fun arrowRuleSnapshot(): ArrowRuleSnapshot = annotations.arrowRuleSnapshot(currentPosition)

    fun resolveArrowColor(originSquare: Square, mode: ArrowColorMode): ArrowColor =
        annotations.resolveArrowColor(effectiveArrowPosition(), originSquare, mode)

    fun toggleArrow(from: Square, to: Square, color: ArrowColor, number: Int? = null): Boolean =
        annotations.toggleArrow(currentPosition, from, to, color, number)

    fun toggleCircle(square: Square, color: ArrowColor) = annotations.toggleCircle(square, color)

    fun clearAnnotations() = annotations.clear()

    // --- Play vs Stockfish mode ---

    fun startPlayVsEngine(sideChoice: PlaySideChoice, fromCurrentPosition: Boolean) {
        val chosenColor = when (sideChoice) {
            PlaySideChoice.WHITE -> PieceColor.WHITE
            PlaySideChoice.BLACK -> PieceColor.BLACK
            PlaySideChoice.RANDOM -> if (Random.nextBoolean()) PieceColor.WHITE else PieceColor.BLACK
        }
        val startPos = if (fromCurrentPosition) currentPosition else ChessPosition.startingPosition()
        val startPly = startingPlyOf(startPos)
        playerColor = chosenColor
        isFlipped = chosenColor == PieceColor.BLACK
        arrowDrawMode = ArrowDrawMode.OFF
        replaceGameTree(
            newRoot = MoveNode(id = 0, position = startPos, ply = startPly),
            newHeaders = mapOf(
                "White" to if (chosenColor == PieceColor.WHITE) "You" else "Stockfish",
                "Black" to if (chosenColor == PieceColor.BLACK) "You" else "Stockfish"
            ),
            newNextNodeId = 1,
            newMode = GameMode.PLAY_VS_ENGINE
        )
    }

    fun resignPlayGame() {
        if (gameMode != GameMode.PLAY_VS_ENGINE || gameStatus().isGameOver) return
        resignedBy = playerColor
        hintArrow = null
        engineArrow = null
        clearSelection()
        treeVersion++
    }

    fun exitPlayMode() {
        gameMode = GameMode.ANALYSIS
        resignedBy = null
        whiteClockMs = null
        blackClockMs = null
        hintArrow = null
        engineError = null
        if (activePanel == OverlayPanel.RESOURCE_STATS) activePanel = OverlayPanel.NONE
        clearSelection()
        treeVersion++
    }

    fun takebackInPlayMode(): Boolean {
        if (gameMode != GameMode.PLAY_VS_ENGINE) return false
        if (resignedBy != null) {
            resignedBy = null
            clearSelection()
            treeVersion++
            return true
        }
        // Undo engine's reply + user's move if it's the user's turn, else just user's move.
        val target = if (currentPosition.sideToMove == playerColor) {
            currentNode.parent?.parent ?: currentNode.parent
        } else {
            currentNode.parent
        } ?: return false

        var branch = currentNode
        while (branch.parent != null && branch.parent != target) {
            branch = branch.parent
        }
        branch.parent?.children?.remove(branch)
        currentNode = target
        resignedBy = null
        clearAnnotations()
        clearSelection()
        treeVersion++
        return true
    }

    // --- Moves & selection ---

    fun playMoveFromUci(uci: String): Boolean {
        val move = EngineHelpers.parseUciMove(currentPosition, uci) ?: return false
        return playMove(move)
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
        if (!isUserTurn) {
            clearSelection()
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

        val pos = activeNode.position
        val piece = pos[square]
        if (piece != null && piece.color == pos.sideToMove) {
            selectedSquare = square
            legalTargets = pos.legalMovesFrom(square)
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
        if (!isUserTurn) {
            clearSelection()
            return
        }
        if (from == to) return
        val moves = activeNode.position.legalMovesFrom(from).filter { it.to == to }
        if (moves.isNotEmpty()) attemptMove(from, to, moves) else clearSelection()
    }

    private fun attemptMove(from: Square, to: Square, matchingMoves: List<Move>) {
        if (matchingMoves.any { it.promotion != null }) {
            pendingPromotion = PendingPromotion(from, to, activeNode.position.sideToMove)
            selectedSquare = null
            legalTargets = emptyList()
        } else {
            playMove(matchingMoves.first())
        }
    }

    fun completePromotion(pieceType: PieceType) {
        val pending = pendingPromotion ?: return
        val move = activeNode.position.legalMovesFrom(pending.from)
            .firstOrNull { it.to == pending.to && it.promotion == pieceType }
        pendingPromotion = null
        if (move != null) playMove(move)
    }

    fun cancelPromotion() {
        pendingPromotion = null
    }

    fun playMove(move: Move): Boolean {
        if (tempMovesEnabled && gameMode == GameMode.ANALYSIS) {
            return playTempMove(move)
        }
        val existing = currentNode.findChildByMove(move)
        if (existing != null) {
            currentNode = existing
            clearAnnotations()
            clearSelection()
            return true
        }
        val nextPos = currentNode.position.applyMove(move) ?: return false
        val node = MoveNode(
            id = nextNodeId++,
            position = nextPos,
            move = move,
            san = currentNode.position.toSan(move),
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

    private fun playTempMove(move: Move): Boolean {
        val baseNode = activeNode
        val nextPos = baseNode.position.applyMove(move) ?: return false
        val prefixList = if (tempIndex in tempNodes.indices) tempNodes.take(tempIndex + 1) else emptyList()
        val tempNode = MoveNode(
            id = nextTempNodeId--,
            position = nextPos,
            move = move,
            san = baseNode.position.toSan(move),
            ply = baseNode.ply + 1,
            parent = baseNode
        )
        val updated = prefixList + tempNode
        tempNodes = updated
        tempIndex = updated.lastIndex
        clearAnnotations()
        clearSelection()
        return true
    }

    // --- Navigation & tree edits ---

    private fun clearTempState() {
        if (tempNodes.isNotEmpty()) tempNodes = emptyList()
        tempIndex = -1
    }

    private fun activatePgnLine(node: MoveNode) {
        preferredNextByNodeId.remove(node.id)
        var child = node
        while (child.parent != null) {
            val parent = child.parent
            preferredNextByNodeId[parent.id] = child.id
            child = parent
        }
    }

    fun jumpToTempMove(index: Int) {
        if (!tempMovesEnabled || index !in tempNodes.indices) return
        tempIndex = index
        clearAnnotations()
        clearSelection()
    }

    fun deleteCurrentTempMove() {
        if (tempNodes.isEmpty()) return
        if (tempIndex >= 0) {
            val remaining = tempNodes.take(tempIndex)
            tempNodes = remaining
            tempIndex = remaining.lastIndex
        } else {
            tempNodes = tempNodes.dropLast(1)
        }
        clearAnnotations()
        clearSelection()
    }

    fun clearTempMoves() {
        clearTempState()
        clearAnnotations()
        clearSelection()
    }

    fun jumpToNode(node: MoveNode) {
        clearTempState()
        activatePgnLine(node)
        currentNode = node
        clearAnnotations()
        clearSelection()
    }

    fun goToStart() {
        clearTempState()
        currentNode = rootNode
        clearAnnotations()
        clearSelection()
    }

    fun goBack() {
        if (hasTempMoves) {
            if (tempIndex >= 0) {
                tempIndex--
                clearAnnotations()
                clearSelection()
                return
            }
            clearTempState()
        }
        currentNode.parent?.let {
            currentNode = it
            clearAnnotations()
            clearSelection()
        }
    }

    fun goForward() {
        if (hasTempMoves) {
            if (tempIndex < tempNodes.lastIndex) {
                tempIndex++
                clearAnnotations()
                clearSelection()
            }
            return
        }
        val preferredId = preferredNextByNodeId[currentNode.id]
        val next = currentNode.children.firstOrNull { it.id == preferredId }
            ?: currentNode.children.firstOrNull()
        next?.let {
            currentNode = it
            clearAnnotations()
            clearSelection()
        }
    }

    fun goToEnd() {
        clearTempState()
        var cur = currentNode
        while (cur.children.isNotEmpty()) {
            val preferredId = preferredNextByNodeId[cur.id]
            cur = cur.children.firstOrNull { it.id == preferredId } ?: cur.children.first()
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
        if (node in currentPath) currentNode = parent
        treeVersion++
        clearSelection()
    }

    // --- Import / Export / Session persistence ---

    private fun replaceGameTree(
        newRoot: MoveNode,
        newHeaders: Map<String, String>,
        newNextNodeId: Int,
        newMode: GameMode
    ) {
        headers = newHeaders
        rootNode = newRoot
        currentNode = newRoot
        nextNodeId = newNextNodeId
        gameMode = newMode
        resignedBy = null
        engineLines = emptyList()
        engineArrow = null
        engineError = null
        clearNodeEvals()
        clearTempState()
        preferredNextByNodeId.clear()
        clearAnnotations()
        clearSelection()
        activePanel = OverlayPanel.NONE
        treeVersion++
    }

    private fun startingPlyOf(pos: ChessPosition): Int =
        (pos.fullMoveNumber - 1) * 2 + if (pos.sideToMove == PieceColor.BLACK) 1 else 0

    fun resetGame() {
        arrowDrawMode = ArrowDrawMode.OFF
        replaceGameTree(
            newRoot = MoveNode(id = 0, position = ChessPosition.startingPosition()),
            newHeaders = emptyMap(),
            newNextNodeId = 1,
            newMode = GameMode.ANALYSIS
        )
    }

    fun importFen(fen: String): Result<Unit> {
        val pos = ChessPosition.fromFen(fen).getOrElse { return Result.failure(it) }
        val validationError = pos.isValidForAnalysis()
        if (validationError != null) {
            return Result.failure(IllegalArgumentException(validationError))
        }
        replaceGameTree(
            newRoot = MoveNode(id = 0, position = pos, ply = startingPlyOf(pos)),
            newHeaders = emptyMap(),
            newNextNodeId = 1,
            newMode = GameMode.ANALYSIS
        )
        return Result.success(Unit)
    }

    fun applyParsedPgn(parsed: ParsedPgnGame) {
        replaceGameTree(
            newRoot = parsed.root,
            newHeaders = parsed.headers,
            newNextNodeId = parsed.nextNodeId,
            newMode = GameMode.ANALYSIS
        )
    }

    fun importPgn(pgn: String): Result<Unit> {
        val parsed = PgnParser.parse(pgn).getOrElse { return Result.failure(it) }
        applyParsedPgn(parsed)
        return Result.success(Unit)
    }

    fun exportFen(): String = activeNode.position.toFen()
    fun exportNodePath(): List<Int> = MoveTreePaths.computePath(currentNode)

    fun restoreNodePath(path: List<Int>) {
        val target = if (path.isEmpty()) rootNode else MoveTreePaths.resolvePath(rootNode, path)
        jumpToNode(target)
    }

    fun exportTempMovesUci(): List<String> = tempNodes.mapNotNull { it.move?.uci }

    fun restoreTempMoves(uciMoves: List<String>, activeIndex: Int) {
        if (!tempMovesEnabled || uciMoves.isEmpty()) {
            clearTempState()
            return
        }
        val built = mutableListOf<MoveNode>()
        var base = currentNode
        for (uci in uciMoves) {
            val move = EngineHelpers.parseUciMove(base.position, uci) ?: break
            val nextPos = base.position.applyMove(move) ?: break
            val node = MoveNode(
                id = nextTempNodeId--,
                position = nextPos,
                move = move,
                san = base.position.toSan(move),
                ply = base.ply + 1,
                parent = base
            )
            built.add(node)
            base = node
        }
        tempNodes = built
        tempIndex = if (built.isEmpty()) -1 else activeIndex.coerceIn(-1, built.lastIndex)
        clearAnnotations()
        clearSelection()
    }

    fun restorePlayState(
        mode: GameMode,
        color: PieceColor,
        resigned: PieceColor?,
        whiteClock: Long?,
        blackClock: Long?
    ) {
        gameMode = mode
        playerColor = color
        resignedBy = if (mode == GameMode.PLAY_VS_ENGINE) resigned else null
        whiteClockMs = if (mode == GameMode.PLAY_VS_ENGINE) whiteClock else null
        blackClockMs = if (mode == GameMode.PLAY_VS_ENGINE) blackClock else null
        treeVersion++
    }

    fun exportPgn(): String {
        val status = gameStatus()
        val result = when (status) {
            GameStatus.CHECKMATE_WHITE, GameStatus.RESIGNED_BLACK -> "1-0"
            GameStatus.CHECKMATE_BLACK, GameStatus.RESIGNED_WHITE -> "0-1"
            GameStatus.STALEMATE,
            GameStatus.DRAW_FIFTY_MOVE,
            GameStatus.DRAW_INSUFFICIENT_MATERIAL,
            GameStatus.DRAW_REPETITION -> "1/2-1/2"
            else -> "*"
        }
        return PgnParser.export(rootNode, headers, result, overrideResult = status.isGameOver)
    }

    // --- Board Editor ---

    fun openEditor() {
        editorPosition = activeNode.position
        editorError = null
        arrowDrawMode = ArrowDrawMode.OFF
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
