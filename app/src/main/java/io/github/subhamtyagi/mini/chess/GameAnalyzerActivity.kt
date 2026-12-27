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
import io.github.subhamtyagi.mini.chess.chess.AnalysisGame
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import io.github.subhamtyagi.mini.chess.chess.GameSessionStore
import io.github.subhamtyagi.mini.chess.chess.PgnGameEntry
import io.github.subhamtyagi.mini.chess.chess.PgnParser
import io.github.subhamtyagi.mini.chess.chess.engine.EngineActivityMode
import io.github.subhamtyagi.mini.chess.chess.engine.EngineNotificationController
import io.github.subhamtyagi.mini.chess.chess.engine.ResourceMonitor
import io.github.subhamtyagi.mini.chess.chess.engine.StockfishController
import io.github.subhamtyagi.mini.chess.ui.theme.ChessAnalysisMiniTheme
import io.github.subhamtyagi.mini.chess.ui.views.GameAnalyzerScreen
import kotlinx.coroutines.delay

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
            sessionStore.saveAnalyzerUri(uri.toString(), displayName)
            loadPgnFromUri(uri, labelOverride = displayName, restorePosition = false)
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

        val initialPgn = intent?.getStringExtra(EXTRA_INITIAL_PGN)
        if (!initialPgn.isNullOrBlank()) {
            val label = getString(R.string.analyzer_imported_pgn)
            sessionStore.saveAnalyzerPgnCopy(initialPgn, label)
            loadPgnText(initialPgn, label = label, restorePosition = false)
        } else {
            restoreLastAnalyzerSession()
        }
        hasRestoredOrLoaded = true

        setContent {
            ChessAnalysisMiniTheme(appTheme = boardSettings.appTheme) {
                val node = analysisGame.activeNode
                val pgnNode = analysisGame.currentNode
                val version = analysisGame.treeVersion
                val tempCount = analysisGame.tempNodes.size
                val tempIdx = analysisGame.tempIndex
                val flipped = analysisGame.isFlipped
                val gameIdx = currentGameIndex
                val engineEnabled = boardSettings.engineEnabled
                val engineDepth = boardSettings.engineDepth
                val engineMultiPv = boardSettings.engineMultiPv
                val engineThreads = boardSettings.engineThreads
                val engineHashMb = boardSettings.engineHashMb
                val isScanning = analysisGame.isScanningGame

                LaunchedEffect(engineEnabled, isScanning) {
                    val mode = when {
                        isScanning -> EngineActivityMode.SCANNING
                        engineEnabled -> EngineActivityMode.ANALYZING
                        else -> EngineActivityMode.NONE
                    }
                    engineNotificationController.update(mode)
                }

                LaunchedEffect(pgnNode, gameIdx, tempCount, tempIdx, flipped) {
                    if (!hasRestoredOrLoaded || currentGameIndex < 0) return@LaunchedEffect
                    delay(150L)
                    sessionStore.saveAnalyzerPosition(currentGameIndex, analysisGame, sourceName)
                }

                LaunchedEffect(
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
                        loadGameEntry(entry, restorePosition = false)
                        sessionStore.saveAnalyzerPosition(currentGameIndex, analysisGame, sourceName)
                    },
                    onPastePgn = { pasted ->
                        val label = getString(R.string.analyzer_pasted_pgn)
                        sessionStore.saveAnalyzerPgnCopy(pasted, label)
                        loadPgnText(pasted, label = label, restorePosition = false)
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

    private fun restoreLastAnalyzerSession() {
        val saved = sessionStore.loadAnalyzerPosition()
        val uriRaw = saved.uriString
        if (!uriRaw.isNullOrBlank()) {
            val loadedFromUri = loadPgnFromUri(
                uri = uriRaw.toUri(),
                labelOverride = saved.sourceLabel,
                restorePosition = true,
                silent = true
            )
            if (loadedFromUri) return
        }
        val copy = sessionStore.loadAnalyzerPgnCopy() ?: return
        loadPgnText(copy.first, label = copy.second, restorePosition = true)
    }

    private fun loadPgnFromUri(
        uri: Uri,
        labelOverride: String? = null,
        restorePosition: Boolean = false,
        silent: Boolean = false
    ): Boolean {
        return try {
            val content = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            if (content.isNullOrBlank()) {
                if (!silent) {
                    loadError = getString(R.string.analyzer_error_empty_file)
                }
                return false
            }
            val displayName = labelOverride ?: resolveDisplayName(uri) ?: getString(R.string.analyzer_pgn_file)
            loadPgnText(content, label = displayName, restorePosition = restorePosition)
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

    private fun loadPgnText(rawPgn: String, label: String, restorePosition: Boolean): Boolean {
        val entries = PgnParser.splitGames(rawPgn)
        if (entries.isEmpty()) {
            loadError = getString(R.string.analyzer_error_no_valid_games)
            return false
        }
        pgnGames = entries
        sourceName = label
        loadError = null
        val targetIndex = if (restorePosition) {
            sessionStore.loadAnalyzerPosition().gameIndex.coerceIn(0, entries.lastIndex)
        } else {
            0
        }
        loadGameEntry(entries[targetIndex], restorePosition = restorePosition)
        showGamesPicker = false
        if (!restorePosition) {
            sessionStore.saveAnalyzerPosition(currentGameIndex, analysisGame, sourceName)
        }
        return true
    }

    private fun loadGameEntry(entry: PgnGameEntry, restorePosition: Boolean) {
        val result = analysisGame.importPgn(entry.rawPgn)
        result.onSuccess {
            currentGameIndex = entry.index
            loadError = null
            if (restorePosition) {
                val saved = sessionStore.loadAnalyzerPosition()
                analysisGame.restoreNodePath(saved.nodePath)
                analysisGame.restoreTempMoves(saved.tempUciMoves, saved.tempIndex)
                analysisGame.isFlipped = saved.isFlipped
            }
        }.onFailure { err ->
            currentGameIndex = entry.index
            loadError = getString(
                R.string.analyzer_error_game_invalid,
                entry.index + 1,
                err.message ?: getString(R.string.import_invalid_pgn)
            )
        }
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
