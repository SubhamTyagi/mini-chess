package io.github.subhamtyagi.mini.chess

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import io.github.subhamtyagi.mini.chess.chess.AnalysisGame
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import io.github.subhamtyagi.mini.chess.chess.GameSessionStore
import io.github.subhamtyagi.mini.chess.chess.OpeningBook
import io.github.subhamtyagi.mini.chess.chess.PgnGameEntry
import io.github.subhamtyagi.mini.chess.chess.PgnParser
import io.github.subhamtyagi.mini.chess.chess.engine.EngineActivityMode
import io.github.subhamtyagi.mini.chess.chess.engine.EngineNotificationController
import io.github.subhamtyagi.mini.chess.chess.engine.ResourceMonitor
import io.github.subhamtyagi.mini.chess.chess.engine.StockfishController
import io.github.subhamtyagi.mini.chess.ui.theme.ChessAnalysisMiniTheme
import io.github.subhamtyagi.mini.chess.ui.views.GameAnalyzerScreen
import io.github.subhamtyagi.mini.chess.ui.views.ImportFormat
import io.github.subhamtyagi.mini.chess.ui.views.KeyedSideEffect
import io.github.subhamtyagi.mini.chess.ui.views.detectImportFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GameAnalyzerActivity : AppCompatActivity() {
    private lateinit var boardSettings: BoardSettings
    private lateinit var sessionStore: GameSessionStore
    private lateinit var stockfishController: StockfishController
    private lateinit var engineNotificationController: EngineNotificationController
    private val resourceMonitor = ResourceMonitor()
    private val analysisGame = AnalysisGame().apply { tempMovesEnabled = true }

    private var pgnGames by mutableStateOf<List<PgnGameEntry>>(emptyList())
    private var currentGameIndex by mutableIntStateOf(-1)
    private var sourceName by mutableStateOf<String?>(null)
    private var loadError by mutableStateOf<String?>(null)
    private var showGamesPicker by mutableStateOf(false)
    private var hasRestoredOrLoaded = false
    private var loadJob: Job? = null

    private val openPgnLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri == null) return@registerForActivityResult
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
                // Provider may not support persistable permissions; still works for current session.
            }
            val displayName = resolveDisplayName(uri) ?: getString(R.string.analyzer_pgn_file)
            loadPgnFromUriAsync(
                uri = uri,
                labelOverride = displayName,
                restorePosition = false,
                persistUriOnSuccess = true
            )
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        boardSettings = BoardSettings(this)
        sessionStore = GameSessionStore(this)
        stockfishController = StockfishController(analysisGame, boardSettings)
        engineNotificationController = EngineNotificationController(
            context = this,
            resourceMonitor = resourceMonitor,
            targetActivityClass = GameAnalyzerActivity::class.java
        )
        lifecycleScope.launch(Dispatchers.Default) {
            OpeningBook.warmUp()
        }

        val initialPgn = intent?.getStringExtra(EXTRA_INITIAL_PGN)
        if (!initialPgn.isNullOrBlank()) {
            val label = getString(R.string.analyzer_imported_pgn)
            loadPgnTextAsync(
                rawInput = initialPgn,
                label = label,
                restorePosition = false,
                persistCopyOnSuccess = true
            )
        } else {
            restoreLastAnalyzerSessionAsync()
        }

        setContent {
            ChessAnalysisMiniTheme(appTheme = boardSettings.appTheme) {
                AnalyzerSideEffects(
                    analysisGame = analysisGame,
                    boardSettings = boardSettings,
                    stockfishController = stockfishController,
                    engineNotificationController = engineNotificationController,
                    sessionStore = sessionStore,
                    currentGameIndex = currentGameIndex,
                    sourceName = sourceName,
                    hasRestoredOrLoaded = hasRestoredOrLoaded
                )

                GameAnalyzerScreen(
                    game = analysisGame,
                    settings = boardSettings,
                    games = pgnGames,
                    currentGameIndex = currentGameIndex,
                    sourceName = sourceName,
                    loadError = loadError,
                    showGamesPicker = showGamesPicker,
                    onToggleGamesPicker = { showGamesPicker = it },
                    onOpenPgnFile = {
                        openPgnLauncher.launch(arrayOf("*/*"))
                    },
                    onSelectGame = { entry ->
                        if (loadGameEntry(entry, restorePosition = false)) {
                            sessionStore.saveAnalyzerPosition(currentGameIndex, analysisGame, sourceName)
                        }
                    },
                    onPastePgn = { pasted ->
                        val label = getString(R.string.analyzer_pasted_pgn)
                        loadPgnTextAsync(
                            rawInput = pasted,
                            label = label,
                            restorePosition = false,
                            persistCopyOnSuccess = true
                        )
                    },
                    onToggleEngine = {
                        boardSettings.updateEngineEnabled(!boardSettings.engineEnabled)
                    },
                    onScanGame = {
                        stockfishController.scanCurrentGame()
                    },
                    onBack = {
                        saveAnalyzerPositionNow(commit = true)
                        finishWithAnimation()
                    }
                )
            }
        }
    }

    override fun onPause() {
        saveAnalyzerPositionNow(commit = false)
        super.onPause()
        stockfishController.pause()
        if (::engineNotificationController.isInitialized) {
            engineNotificationController.stop()
        }
    }

    override fun onResume() {
        super.onResume()
        stockfishController.resume()
        if (::engineNotificationController.isInitialized && ::boardSettings.isInitialized) {
            val mode = when {
                analysisGame.isScanningGame -> EngineActivityMode.SCANNING
                boardSettings.engineEnabled -> EngineActivityMode.ANALYZING
                else -> EngineActivityMode.NONE
            }
            engineNotificationController.update(mode)
        }
    }

    override fun onDestroy() {
        saveAnalyzerPositionNow(commit = true)
        if (::engineNotificationController.isInitialized) {
            engineNotificationController.stop()
        }
        stockfishController.shutdown()
        super.onDestroy()
    }

    override fun finish() {
        FloatingWindowService.show(applicationContext, animateFromOrigin = true)
        super.finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, R.anim.slide_in_left, R.anim.slide_out_right)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right)
        }
    }

    private fun finishWithAnimation() {
        finish()
    }

    private fun saveAnalyzerPositionNow(commit: Boolean) {
        if (!hasRestoredOrLoaded || !::sessionStore.isInitialized || currentGameIndex < 0) return
        sessionStore.saveAnalyzerPosition(currentGameIndex, analysisGame, sourceName, commit = commit)
    }

    private fun normalizeAnalyzerInput(raw: String): String {
        val trimmed = raw.removePrefix("\uFEFF").trim()
        return if (detectImportFormat(trimmed) == ImportFormat.FEN) {
            "[SetUp \"1\"]\n[FEN \"$trimmed\"]\n\n*"
        } else {
            raw
        }
    }

    private fun restoreLastAnalyzerSessionAsync() {
        loadJob?.cancel()
        loadJob = lifecycleScope.launch {
            val saved = sessionStore.loadAnalyzerPosition()
            val uriRaw = saved.uriString
            if (!uriRaw.isNullOrBlank()) {
                val loadedFromUri = loadPgnFromUriSuspend(
                    uri = uriRaw.toUri(),
                    labelOverride = saved.sourceLabel,
                    restorePosition = true,
                    silent = true,
                    persistUriOnSuccess = false
                )
                if (loadedFromUri) {
                    hasRestoredOrLoaded = true
                    return@launch
                }
            }
            val copy = withContext(Dispatchers.IO) { sessionStore.loadAnalyzerPgnCopy() }
            if (copy != null) {
                loadPgnTextSuspend(
                    rawInput = copy.first,
                    label = copy.second,
                    restorePosition = true,
                    persistCopyOnSuccess = false
                )
            }
            hasRestoredOrLoaded = true
        }
    }

    private fun loadPgnFromUriAsync(
        uri: Uri,
        labelOverride: String? = null,
        restorePosition: Boolean = false,
        persistUriOnSuccess: Boolean = false
    ) {
        loadJob?.cancel()
        loadJob = lifecycleScope.launch {
            loadPgnFromUriSuspend(
                uri = uri,
                labelOverride = labelOverride,
                restorePosition = restorePosition,
                silent = false,
                persistUriOnSuccess = persistUriOnSuccess
            )
            hasRestoredOrLoaded = true
        }
    }

    private fun loadPgnTextAsync(
        rawInput: String,
        label: String,
        restorePosition: Boolean,
        persistCopyOnSuccess: Boolean
    ) {
        loadJob?.cancel()
        loadJob = lifecycleScope.launch {
            loadPgnTextSuspend(
                rawInput = rawInput,
                label = label,
                restorePosition = restorePosition,
                persistCopyOnSuccess = persistCopyOnSuccess
            )
            hasRestoredOrLoaded = true
        }
    }

    private suspend fun loadPgnFromUriSuspend(
        uri: Uri,
        labelOverride: String? = null,
        restorePosition: Boolean = false,
        silent: Boolean = false,
        persistUriOnSuccess: Boolean = false
    ): Boolean {
        return try {
            val content = withContext(Dispatchers.IO) {
                contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }
            if (content.isNullOrBlank()) {
                if (!silent) {
                    loadError = getString(R.string.analyzer_error_empty_file)
                }
                return false
            }
            val displayName = labelOverride ?: resolveDisplayName(uri) ?: getString(R.string.analyzer_pgn_file)
            val loaded = loadPgnTextSuspend(
                rawInput = content,
                label = displayName,
                restorePosition = restorePosition,
                persistCopyOnSuccess = false
            )
            if (loaded && persistUriOnSuccess) {
                sessionStore.saveAnalyzerUri(uri.toString(), displayName)
            }
            loaded
        } catch (e: Exception) {
            if (!silent) {
                loadError = getString(
                    R.string.analyzer_error_read_file,
                    e.message ?: getString(R.string.common_unknown)
                )
                Toast.makeText(this, getString(R.string.analyzer_toast_read_failed), Toast.LENGTH_SHORT).show()
            }
            false
        }
    }

    private suspend fun loadPgnTextSuspend(
        rawInput: String,
        label: String,
        restorePosition: Boolean,
        persistCopyOnSuccess: Boolean
    ): Boolean {
        val normalized = normalizeAnalyzerInput(rawInput)
        val entries = withContext(Dispatchers.IO) {
            PgnParser.splitGames(normalized)
        }
        if (entries.isEmpty()) {
            loadError = getString(R.string.analyzer_error_no_valid_games)
            return false
        }
        val targetIndex = if (restorePosition) {
            sessionStore.loadAnalyzerPosition().gameIndex.coerceIn(0, entries.lastIndex)
        } else {
            0
        }
        val targetEntry = entries[targetIndex]
        val parsed = withContext(Dispatchers.IO) {
            PgnParser.parse(targetEntry.rawPgn)
        }
        if (parsed.isFailure) {
            val err = parsed.exceptionOrNull()
            loadError = getString(
                R.string.analyzer_error_game_invalid,
                targetEntry.index + 1,
                err?.message ?: getString(R.string.import_invalid_pgn)
            )
            return false
        }

        pgnGames = entries
        sourceName = label
        loadError = null
        val loaded = loadGameEntry(targetEntry, restorePosition = restorePosition)
        if (!loaded) return false

        showGamesPicker = false
        if (persistCopyOnSuccess) {
            withContext(Dispatchers.IO) {
                sessionStore.saveAnalyzerPgnCopy(normalized, label)
            }
        }
        if (!restorePosition) {
            sessionStore.saveAnalyzerPosition(currentGameIndex, analysisGame, sourceName)
        }
        return true
    }

    private fun loadGameEntry(entry: PgnGameEntry, restorePosition: Boolean): Boolean {
        val result = analysisGame.importPgn(entry.rawPgn)
        return result.fold(
            onSuccess = {
                currentGameIndex = entry.index
                loadError = null
                if (restorePosition) {
                    val saved = sessionStore.loadAnalyzerPosition()
                    analysisGame.restoreNodePath(saved.nodePath)
                    analysisGame.restoreTempMoves(saved.tempUciMoves, saved.tempIndex)
                    analysisGame.isFlipped = saved.isFlipped
                }
                true
            },
            onFailure = { err ->
                loadError = getString(
                    R.string.analyzer_error_game_invalid,
                    entry.index + 1,
                    err.message ?: getString(R.string.import_invalid_pgn)
                )
                false
            }
        )
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val EXTRA_INITIAL_PGN = "EXTRA_INITIAL_PGN"
    }
}

@androidx.compose.runtime.Composable
private fun AnalyzerSideEffects(
    analysisGame: AnalysisGame,
    boardSettings: BoardSettings,
    stockfishController: StockfishController,
    engineNotificationController: EngineNotificationController,
    sessionStore: GameSessionStore,
    currentGameIndex: Int,
    sourceName: String?,
    hasRestoredOrLoaded: Boolean
) {
    val node = analysisGame.activeNode
    val pgnNode = analysisGame.currentNode
    val version = analysisGame.treeVersion
    val tempCount = analysisGame.tempNodes.size
    val tempIdx = analysisGame.tempIndex
    val flipped = analysisGame.isFlipped
    val engineEnabled = boardSettings.engineEnabled
    val engineDepth = boardSettings.engineDepth
    val engineMultiPv = boardSettings.engineMultiPv
    val engineThreads = boardSettings.engineThreads
    val engineHashMb = boardSettings.engineHashMb
    val isScanning = analysisGame.isScanningGame

    KeyedSideEffect(engineEnabled, isScanning) {
        val mode = when {
            isScanning -> EngineActivityMode.SCANNING
            engineEnabled -> EngineActivityMode.ANALYZING
            else -> EngineActivityMode.NONE
        }
        engineNotificationController.update(mode)
    }

    LaunchedEffect(pgnNode, currentGameIndex, tempCount, tempIdx, flipped, hasRestoredOrLoaded) {
        if (!hasRestoredOrLoaded || currentGameIndex < 0) return@LaunchedEffect
        delay(150L)
        sessionStore.saveAnalyzerPosition(currentGameIndex, analysisGame, sourceName)
    }

    KeyedSideEffect(
        node,
        version,
        engineEnabled,
        engineDepth,
        engineMultiPv,
        engineThreads,
        engineHashMb
    ) {
        stockfishController.onStateChanged()
    }
}
