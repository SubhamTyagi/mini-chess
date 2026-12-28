package io.github.subhamtyagi.mini.chess.chess.engine

import android.util.Log
import fr.axl_lvy.stockfish_multiplatform.StockfishEngine
import fr.axl_lvy.stockfish_multiplatform.getStockfish
import io.github.subhamtyagi.mini.chess.chess.AnalysisGame
import io.github.subhamtyagi.mini.chess.chess.ArrowColor
import io.github.subhamtyagi.mini.chess.chess.BoardArrow
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import io.github.subhamtyagi.mini.chess.chess.ChessPosition
import io.github.subhamtyagi.mini.chess.chess.OpeningBook
import io.github.subhamtyagi.mini.chess.chess.OverlayPanel
import io.github.subhamtyagi.mini.chess.chess.PieceColor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException

class StockfishController(
    private val game: AnalysisGame,
    private val settings: BoardSettings
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var engine: StockfishEngine? = null
    private var searchJob: Job? = null
    private var scanJob: Job? = null
    private var clockJob: Job? = null
    private var isPaused = false
    private var lastAppliedConfig: String? = null
    private var needsNewGameReset = false
    private var lastUserTurnNodeId: Int? = null
    private val lineCache = ConcurrentHashMap<Int, EngineLine>()
    // Tracks the last book move chosen per position key so consecutive games vary openings.
    private val lastBookMoveByKey = ConcurrentHashMap<String, String>()

    fun prepareNewPlayGame() {
        stopCurrentSearch()
        stopClockTicker()
        needsNewGameReset = true
        lastUserTurnNodeId = null
        if (settings.playTimeControlMode == PlayTimeControlMode.CLOCK) {
            val preset = EngineHelpers.CLOCK_PRESETS[
                settings.engineClockPresetIndex.coerceIn(0, EngineHelpers.CLOCK_PRESETS.lastIndex)
            ]
            game.whiteClockMs = preset.baseMs
            game.blackClockMs = preset.baseMs
        } else {
            game.whiteClockMs = null
            game.blackClockMs = null
        }
    }

    fun onStateChanged() {
        if (isPaused || game.isScanningGame) return
        if (game.activePanel == OverlayPanel.EDITOR) {
            stopCurrentSearch()
            stopClockTicker()
            return
        }

        val status = game.gameStatus()
        if (status.isGameOver) {
            stopCurrentSearch()
            stopClockTicker()
            game.engineLines = emptyList()
            game.engineArrow = null
            game.engineState = if (engine != null) EngineState.READY else EngineState.STOPPED
            return
        }

        if (game.gameMode == GameMode.PLAY_VS_ENGINE) {
            if (settings.playTimeControlMode == PlayTimeControlMode.CLOCK) {
                startClockTicker()
            } else {
                stopClockTicker()
            }
            if (game.currentPosition.sideToMove != game.playerColor) {
                // Award Fischer increment to the user when their move just completed.
                if (settings.playTimeControlMode == PlayTimeControlMode.CLOCK &&
                    lastUserTurnNodeId != null &&
                    game.currentNode.parent?.id == lastUserTurnNodeId
                ) {
                    val inc = EngineHelpers.CLOCK_PRESETS[
                        settings.engineClockPresetIndex.coerceIn(0, EngineHelpers.CLOCK_PRESETS.lastIndex)
                    ].incrementMs
                    if (inc > 0L) {
                        if (game.playerColor == PieceColor.WHITE) {
                            game.whiteClockMs = (game.whiteClockMs ?: 0L) + inc
                        } else {
                            game.blackClockMs = (game.blackClockMs ?: 0L) + inc
                        }
                    }
                    lastUserTurnNodeId = null
                }
                startPlayMoveSearch()
            } else {
                lastUserTurnNodeId = game.currentNode.id
                stopCurrentSearch()
            }
            return
        }

        stopClockTicker()

        // ANALYSIS mode
        if (!settings.engineEnabled) {
            stopCurrentSearch()
            game.engineLines = emptyList()
            game.engineArrow = null
            game.engineState = EngineState.STOPPED
            return
        }

        startAnalysisSearch()
    }

    fun requestHint() {
        if (isPaused) return
        if (game.gameStatus().isGameOver) return
        stopCurrentSearch()

        val targetNodeId = game.activeNode.id
        val position = game.currentPosition
        val fen = position.toFen()
        val hintDepth = (if (settings.engineDepth <= 0) 16 else settings.engineDepth).coerceIn(10, 18)

        searchJob = scope.launch {
            try {
                val sf = ensureEngine() ?: return@launch
                applyOptions(
                    sf = sf,
                    threads = settings.engineThreads,
                    hashMb = settings.engineHashMb,
                    multiPv = 1,
                    strengthMode = EngineStrengthMode.MAX,
                    elo = settings.engineElo,
                    skillLevel = 20
                )
                game.engineState = EngineState.THINKING
                val result = withContext(Dispatchers.IO) {
                    sf.setPosition(fen = fen)
                    sf.search(depth = hintDepth, moveTime = 1500L)
                }
                if (game.activeNode.id == targetNodeId) {
                    val move = EngineHelpers.parseUciMove(position, result.bestMove)
                    if (move != null) {
                        game.hintArrow = BoardArrow(move.from, move.to, ArrowColor.TEAL)
                    }
                }
                game.engineState = EngineState.READY
            } catch (_: CancellationException) {
                // Cancelled cleanly
            } catch (t: Throwable) {
                Log.e(TAG, "Hint search failed", t)
                game.engineError = t.message ?: "Stockfish error"
                game.engineState = EngineState.ERROR
            }
        }
    }

    private fun startAnalysisSearch() {
        stopCurrentSearch()
        val targetNodeId = game.activeNode.id
        val position = game.currentPosition
        val fen = position.toFen()
        val depthLimit: Int? = if (settings.engineDepth <= 0) null else settings.engineDepth
        val multiPv = settings.engineMultiPv
        val threads = settings.engineThreads
        val hashMb = settings.engineHashMb

        lineCache.clear()
        game.engineLines = emptyList()
        game.engineArrow = null
        game.engineError = null

        searchJob = scope.launch {
            delay(180L)
            if (isPaused || !settings.engineEnabled || game.activeNode.id != targetNodeId) return@launch

            try {
                val sf = ensureEngine() ?: return@launch
                applyOptions(
                    sf = sf,
                    threads = threads,
                    hashMb = hashMb,
                    multiPv = multiPv,
                    strengthMode = EngineStrengthMode.MAX,
                    elo = settings.engineElo,
                    skillLevel = 20
                )

                game.engineState = EngineState.THINKING
                val result = withContext(Dispatchers.IO) {
                    sf.setPosition(fen = fen)
                    sf.search(depth = depthLimit) { info ->
                        if (info.pv.isEmpty() || info.depth == null || info.bound != null) return@search
                        val pvIndex = info.multiPV ?: 1
                        val (whiteCp, whiteMate) = EngineHelpers.normalizeScoreForWhite(
                            info.score,
                            position.sideToMove
                        )
                        val pvSan = EngineHelpers.pvUciToSan(position, info.pv, maxMoves = 8)
                        val line = EngineLine(
                            multiPv = pvIndex,
                            depth = info.depth ?: 0,
                            whiteCp = whiteCp,
                            whiteMate = whiteMate,
                            pvUci = info.pv,
                            pvSan = pvSan
                        )
                        lineCache[pvIndex] = line
                        val snapshot = lineCache.values.sortedBy { it.multiPv }
                        scope.launch {
                            if (game.activeNode.id == targetNodeId &&
                                game.gameMode == GameMode.ANALYSIS &&
                                settings.engineEnabled
                            ) {
                                game.engineLines = snapshot
                                val topMoveUci = snapshot.firstOrNull()?.bestMoveUci
                                val bestMove = topMoveUci?.let { EngineHelpers.parseUciMove(position, it) }
                                game.engineArrow = bestMove?.let {
                                    BoardArrow(it.from, it.to, ArrowColor.TEAL)
                                }
                            }
                        }
                    }
                }

                if (game.activeNode.id == targetNodeId &&
                    game.gameMode == GameMode.ANALYSIS &&
                    settings.engineEnabled
                ) {
                    val topLine = lineCache.values.minByOrNull { it.multiPv }
                    if (topLine != null) {
                        game.recordNodeEval(
                            targetNodeId,
                            NodeEval(
                                whiteCp = topLine.whiteCp,
                                whiteMate = topLine.whiteMate,
                                bestMoveUci = result.bestMove.ifBlank { topLine.bestMoveUci },
                                depth = topLine.depth
                            )
                        )
                    }
                    val bestMove = EngineHelpers.parseUciMove(position, result.bestMove)
                    if (bestMove != null) {
                        game.engineArrow = BoardArrow(bestMove.from, bestMove.to, ArrowColor.TEAL)
                    }
                    game.engineState = EngineState.READY
                }
            } catch (_: CancellationException) {
                // Expected when user steps to another move or stops engine
            } catch (t: Throwable) {
                Log.e(TAG, "Analysis search failed", t)
                game.engineError = t.message ?: "Stockfish error"
                game.engineState = EngineState.ERROR
            }
        }
    }

    private fun startPlayMoveSearch() {
        stopCurrentSearch()
        val targetNodeId = game.currentNode.id
        val position = game.currentPosition
        val engineColor = position.sideToMove
        val path = game.currentNode.pathFromRoot()
        val pathMoves = path.drop(1)
        val hasNullMove = pathMoves.any { it.move?.isNullMove == true }
        val rootFen = if (hasNullMove) position.toFen() else game.rootNode.position.toFen()
        val movesUci = if (hasNullMove) emptyList() else pathMoves.mapNotNull { it.move?.uci }

        val strengthMode = settings.engineStrengthMode
        val elo = settings.engineElo
        val skillLevel = settings.engineSkillLevel
        val threads = settings.engineThreads
        val hashMb = settings.engineHashMb
        val tcMode = settings.playTimeControlMode
        val clockPreset = EngineHelpers.CLOCK_PRESETS[
            settings.engineClockPresetIndex.coerceIn(0, EngineHelpers.CLOCK_PRESETS.lastIndex)
        ]

        val searchDepth: Int?
        val searchMoveTime: Long?
        when (tcMode) {
            PlayTimeControlMode.MOVE_TIME -> {
                searchDepth = null
                searchMoveTime = settings.engineMoveTimeMs
            }
            PlayTimeControlMode.DEPTH -> {
                searchDepth = settings.enginePlayDepth
                searchMoveTime = null
            }
            PlayTimeControlMode.CLOCK -> {
                val remaining = (if (engineColor == PieceColor.WHITE) game.whiteClockMs else game.blackClockMs)
                    ?: clockPreset.baseMs
                searchDepth = null
                searchMoveTime = EngineHelpers.computeClockMoveTimeMs(remaining, clockPreset.incrementMs)
            }
        }

        game.engineLines = emptyList()
        game.engineArrow = null
        game.hintArrow = null
        game.engineError = null

        // Use the offline ECO opening book for instant, varied replies without CPU/battery cost.
        if (game.currentNode.ply < MAX_BOOK_PLY) {
            val posKey = position.positionKey()
            val bookMove = OpeningBook.pickPlayMove(
                position = position,
                avoidUci = lastBookMoveByKey[posKey]
            )
            if (bookMove != null) {
                lastBookMoveByKey[posKey] = bookMove.uci
                searchJob = scope.launch {
                    delay(BOOK_REPLY_DELAY_MS)
                    if (isPaused || game.gameMode != GameMode.PLAY_VS_ENGINE ||
                        game.currentNode.id != targetNodeId ||
                        game.currentPosition.sideToMove == game.playerColor
                    ) return@launch
                    if (tcMode == PlayTimeControlMode.CLOCK && clockPreset.incrementMs > 0L) {
                        if (engineColor == PieceColor.WHITE) {
                            game.whiteClockMs = (game.whiteClockMs ?: 0L) + clockPreset.incrementMs
                        } else {
                            game.blackClockMs = (game.blackClockMs ?: 0L) + clockPreset.incrementMs
                        }
                    }
                    game.playMove(bookMove)
                    game.engineState = if (engine != null) EngineState.READY else EngineState.STOPPED
                }
                return
            }
        }

        searchJob = scope.launch {
            delay(180L)
            if (isPaused || game.gameMode != GameMode.PLAY_VS_ENGINE ||
                game.currentNode.id != targetNodeId
            ) return@launch

            try {
                val sf = ensureEngine() ?: return@launch
                if (needsNewGameReset) {
                    needsNewGameReset = false
                    withContext(Dispatchers.IO) {
                        sf.postMessage("ucinewgame")
                    }
                    lastAppliedConfig = null
                }
                applyOptions(
                    sf = sf,
                    threads = threads,
                    hashMb = hashMb,
                    multiPv = 1,
                    strengthMode = strengthMode,
                    elo = elo,
                    skillLevel = skillLevel
                )

                game.engineState = EngineState.THINKING
                val result = withContext(Dispatchers.IO) {
                    sf.setPosition(
                        fen = if (rootFen == ChessPosition.STARTING_FEN) null else rootFen,
                        moves = movesUci
                    )
                    sf.search(depth = searchDepth, moveTime = searchMoveTime)
                }

                if (game.gameMode == GameMode.PLAY_VS_ENGINE &&
                    game.currentNode.id == targetNodeId &&
                    game.currentPosition.sideToMove != game.playerColor
                ) {
                    // Add Fischer increment after engine completes its move in Clock mode
                    if (tcMode == PlayTimeControlMode.CLOCK && clockPreset.incrementMs > 0L) {
                        if (engineColor == PieceColor.WHITE) {
                            game.whiteClockMs = (game.whiteClockMs ?: 0L) + clockPreset.incrementMs
                        } else {
                            game.blackClockMs = (game.blackClockMs ?: 0L) + clockPreset.incrementMs
                        }
                    }
                    val move = EngineHelpers.parseUciMove(position, result.bestMove)
                    if (move != null) {
                        game.playMove(move)
                    }
                }
                game.engineState = EngineState.READY
            } catch (_: CancellationException) {
                // Cancelled cleanly
            } catch (t: Throwable) {
                Log.e(TAG, "Play search failed", t)
                game.engineError = t.message ?: "Stockfish error"
                game.engineState = EngineState.ERROR
            }
        }
    }

    private fun startClockTicker() {
        if (clockJob?.isActive == true) return
        clockJob = scope.launch {
            var lastTick = System.currentTimeMillis()
            while (game.gameMode == GameMode.PLAY_VS_ENGINE &&
                settings.playTimeControlMode == PlayTimeControlMode.CLOCK &&
                !game.gameStatus().isGameOver &&
                !isPaused
            ) {
                delay(250L)
                val now = System.currentTimeMillis()
                val elapsed = (now - lastTick).coerceAtLeast(0L)
                lastTick = now
                if (game.currentPosition.sideToMove == PieceColor.WHITE) {
                    val cur = game.whiteClockMs ?: continue
                    game.whiteClockMs = (cur - elapsed).coerceAtLeast(0L)
                } else {
                    val cur = game.blackClockMs ?: continue
                    game.blackClockMs = (cur - elapsed).coerceAtLeast(0L)
                }
            }
        }
    }

    private fun stopClockTicker() {
        clockJob?.cancel()
        clockJob = null
    }

    private suspend fun ensureEngine(): StockfishEngine? {
        engine?.takeUnless { it.isClosed }?.let { return it }
        game.engineState = EngineState.STARTING
        return try {
            val sf = withContext(Dispatchers.IO) {
                getStockfish()
            }
            engine = sf
            lastAppliedConfig = null
            game.engineState = EngineState.READY
            sf
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to start Stockfish", t)
            game.engineError = t.message ?: "Could not start Stockfish"
            game.engineState = EngineState.ERROR
            null
        }
    }

    private suspend fun applyOptions(
        sf: StockfishEngine,
        threads: Int,
        hashMb: Int,
        multiPv: Int,
        strengthMode: EngineStrengthMode,
        elo: Int,
        skillLevel: Int
    ) {
        val signature = "$threads|$hashMb|$multiPv|$strengthMode|$elo|$skillLevel"
        if (signature == lastAppliedConfig) return
        withContext(Dispatchers.IO) {
            sf.setOption("Threads", threads.coerceIn(1, 8).toString())
            sf.setOption("Hash", hashMb.coerceIn(8, 512).toString())
            sf.setOption("MultiPV", multiPv.coerceIn(1, 5).toString())
            when (strengthMode) {
                EngineStrengthMode.MAX -> {
                    sf.setOption("UCI_LimitStrength", "false")
                    sf.setOption("Skill Level", "20")
                }
                EngineStrengthMode.ELO -> {
                    sf.setOption("Skill Level", "20")
                    sf.setOption("UCI_LimitStrength", "true")
                    sf.setOption("UCI_Elo", elo.coerceIn(1320, 3190).toString())
                }
                EngineStrengthMode.SKILL -> {
                    sf.setOption("UCI_LimitStrength", "false")
                    sf.setOption("Skill Level", skillLevel.coerceIn(0, 20).toString())
                }
            }
        }
        lastAppliedConfig = signature
    }

    /**
     * Runs a Stockfish pass across the mainline of the current game to populate
     * interactive move evaluation badges (★, ?!, ?, ??) without modifying the PGN.
     */
    fun scanCurrentGame() {
        if (isPaused) return
        if (game.isScanningGame) {
            stopScan()
            return
        }
        val nodes = mutableListOf<io.github.subhamtyagi.mini.chess.chess.MoveNode>()
        var cur: io.github.subhamtyagi.mini.chess.chess.MoveNode? = game.rootNode
        while (cur != null && nodes.size < MAX_SCAN_PLIES) {
            nodes.add(cur)
            cur = cur.children.firstOrNull()
        }
        if (nodes.size < 2) return

        val previousSearchJob = searchJob
        stopCurrentSearch()
        game.clearNodeEvals()
        game.isScanningGame = true
        game.scanProgress = 0 to nodes.size

        val rootFen = game.rootNode.position.toFen()
        val scanRootFen = rootFen.takeUnless { it == ChessPosition.STARTING_FEN }
        val scanDepth = (if (settings.engineDepth <= 0) DEFAULT_SCAN_DEPTH else settings.engineDepth)
            .coerceIn(MIN_SCAN_DEPTH, MAX_SCAN_DEPTH)

        scanJob = scope.launch {
            try {
                // Wait for any cancelled analysis search to finish unwinding before scanning.
                previousSearchJob?.join()

                val sf = ensureEngine() ?: run {
                    game.isScanningGame = false
                    game.scanProgress = null
                    return@launch
                }
                withContext(Dispatchers.IO) {
                    sf.postMessage("ucinewgame")
                }
                lastAppliedConfig = null
                applyOptions(
                    sf = sf,
                    threads = settings.engineThreads,
                    hashMb = settings.engineHashMb.coerceAtMost(64),
                    multiPv = 1,
                    strengthMode = EngineStrengthMode.MAX,
                    elo = settings.engineElo,
                    skillLevel = 20
                )
                game.engineState = EngineState.THINKING

                val movesUci = ArrayList<String>(nodes.size)
                var currentScanRootFen = scanRootFen
                val seenPositionCounts = mutableMapOf<String, Int>()
                for ((index, node) in nodes.withIndex()) {
                    if (isPaused || !game.isScanningGame) break
                    val pos = node.position
                    if (index > 0) {
                        val move = node.move
                        if (move?.isNullMove == true) {
                            currentScanRootFen = pos.toFen()
                            movesUci.clear()
                        } else {
                            move?.uci?.let { movesUci.add(it) }
                        }
                    }
                    game.scanProgress = (index + 1) to nodes.size
                    val posKey = pos.positionKey()
                    val repCount = (seenPositionCounts[posKey] ?: 0) + 1
                    seenPositionCounts[posKey] = repCount
                    val status = pos.gameStatus(repCount)
                    if (status.isGameOver) {
                        val mateScore = when (status) {
                            io.github.subhamtyagi.mini.chess.chess.GameStatus.CHECKMATE_WHITE,
                            io.github.subhamtyagi.mini.chess.chess.GameStatus.CHECKMATE_BLACK -> 0
                            else -> null
                        }
                        val whiteCp = when (status) {
                            io.github.subhamtyagi.mini.chess.chess.GameStatus.CHECKMATE_WHITE -> 10_000
                            io.github.subhamtyagi.mini.chess.chess.GameStatus.CHECKMATE_BLACK -> -10_000
                            else -> 0
                        }
                        game.recordNodeEval(
                            node.id,
                            NodeEval(whiteCp = whiteCp, whiteMate = mateScore, bestMoveUci = null, depth = 99)
                        )
                        continue
                    }

                    var exactCp: Int? = null
                    var exactMate: Int? = null
                    var exactDepth = -1
                    var exactPvBest: String? = null

                    var fallbackCp: Int? = null
                    var fallbackMate: Int? = null
                    var fallbackDepth = -1

                    val result = withContext(Dispatchers.IO) {
                        // Pass full move history so Stockfish evaluates repetitions and 50-move rule correctly.
                        sf.setPosition(fen = currentScanRootFen, moves = movesUci)
                        sf.search(depth = scanDepth, moveTime = SCAN_MOVE_TIME_MS) { info ->
                            if ((info.multiPV ?: 1) != 1 || info.depth == null) return@search
                            val d = info.depth ?: return@search
                            val (wc, wm) = EngineHelpers.normalizeScoreForWhite(info.score, pos.sideToMove)
                            if (wc == null && wm == null) return@search

                            if (info.bound == null && info.pv.isNotEmpty() && d >= exactDepth) {
                                exactCp = wc
                                exactMate = wm
                                exactDepth = d
                                exactPvBest = info.pv.firstOrNull()
                            } else if (d >= fallbackDepth) {
                                fallbackCp = wc
                                fallbackMate = wm
                                fallbackDepth = d
                            }
                        }
                    }

                    val chosenCp = if (exactDepth >= 0) exactCp else fallbackCp
                    val chosenMate = if (exactDepth >= 0) exactMate else fallbackMate
                    val chosenDepth = if (exactDepth >= 0) exactDepth else fallbackDepth
                    val bestMove = result.bestMove
                        .takeIf { it.isNotBlank() && it != "(none)" }
                        ?: exactPvBest

                    game.recordNodeEval(
                        node.id,
                        NodeEval(
                            whiteCp = chosenCp,
                            whiteMate = chosenMate,
                            bestMoveUci = bestMove,
                            depth = chosenDepth.coerceAtLeast(1)
                        )
                    )
                }
            } catch (_: CancellationException) {
                // Cancelled cleanly
            } catch (t: Throwable) {
                Log.e(TAG, "Game scan failed", t)
                game.engineError = t.message ?: "Scan error"
                game.engineState = EngineState.ERROR
            } finally {
                game.isScanningGame = false
                game.scanProgress = null
                if (!isPaused && engine != null && game.engineState != EngineState.ERROR) {
                    game.engineState = EngineState.READY
                    onStateChanged()
                }
            }
        }
    }

    fun stopScan() {
        val job = scanJob
        scanJob = null
        game.isScanningGame = false
        game.scanProgress = null
        if (job != null && job.isActive) {
            try {
                engine?.takeUnless { it.isClosed }?.stop()
            } catch (_: Throwable) {
                // Ignore
            }
            job.cancel()
        }
    }

    fun stopCurrentSearch() {
        val activeJob = searchJob
        searchJob = null
        if (activeJob != null && activeJob.isActive) {
            try {
                engine?.takeUnless { it.isClosed }?.stop()
            } catch (_: Throwable) {
                // Ignore if already stopped
            }
            activeJob.cancel()
        }
    }

    fun pause() {
        isPaused = true
        stopScan()
        stopCurrentSearch()
        stopClockTicker()
        if (game.engineState == EngineState.THINKING) {
            game.engineState = if (engine != null) EngineState.READY else EngineState.STOPPED
        }
    }

    fun resume(triggerSearch: Boolean = true) {
        isPaused = false
        if (triggerSearch) {
            onStateChanged()
        }
    }

    fun shutdown() {
        isPaused = true
        stopScan()
        stopCurrentSearch()
        stopClockTicker()
        val sf = engine
        engine = null
        lastAppliedConfig = null
        game.engineLines = emptyList()
        game.engineArrow = null
        game.hintArrow = null
        game.engineState = EngineState.STOPPED
        if (sf != null) {
            try {
                sf.close()
            } catch (_: Throwable) {
                // Ignore teardown error
            }
        }
        scope.cancel()
    }

    companion object {
        private const val TAG = "StockfishController"
        private const val MAX_BOOK_PLY = 16
        private const val BOOK_REPLY_DELAY_MS = 220L
        private const val MAX_SCAN_PLIES = 300
        private const val MIN_SCAN_DEPTH = 10
        private const val DEFAULT_SCAN_DEPTH = 12
        private const val MAX_SCAN_DEPTH = 14
        private const val SCAN_MOVE_TIME_MS = 500L
    }
}
