package io.github.subhamtyagi.mini.chess

import android.Manifest
import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Outline
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.content.ContextCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.subhamtyagi.mini.chess.chess.AnalysisGame
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import io.github.subhamtyagi.mini.chess.chess.ChessPosition
import io.github.subhamtyagi.mini.chess.chess.GameSessionStore
import io.github.subhamtyagi.mini.chess.chess.OpeningBook
import io.github.subhamtyagi.mini.chess.chess.OverlayPanel
import io.github.subhamtyagi.mini.chess.chess.engine.EngineActivityMode
import io.github.subhamtyagi.mini.chess.chess.engine.EngineNotificationController
import io.github.subhamtyagi.mini.chess.chess.engine.GameMode
import io.github.subhamtyagi.mini.chess.chess.engine.ResourceMonitor
import io.github.subhamtyagi.mini.chess.chess.engine.StockfishController
import io.github.subhamtyagi.mini.chess.positionocr.PositionOcrActivity
import io.github.subhamtyagi.mini.chess.ui.theme.ChessAnalysisMiniTheme
import io.github.subhamtyagi.mini.chess.ui.views.ChessAnalysisView
import io.github.subhamtyagi.mini.chess.ui.views.KeyedSideEffect
import io.github.subhamtyagi.mini.chess.utils.FLOATING_CHROME_HEIGHT_DP
import io.github.subhamtyagi.mini.chess.utils.FLOATING_ENGINE_BAR_DP
import io.github.subhamtyagi.mini.chess.utils.FLOATING_MOVE_LIST_DP
import io.github.subhamtyagi.mini.chess.utils.FloatingBubble
import io.github.subhamtyagi.mini.chess.utils.MIN_FLOATING_BOARD_SIDE_DP
import io.github.subhamtyagi.mini.chess.utils.OverlayLifecycleOwner
import io.github.subhamtyagi.mini.chess.utils.createLayoutParams
import io.github.subhamtyagi.mini.chess.utils.dpToPx
import io.github.subhamtyagi.mini.chess.utils.updateWindowFocusability
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Owns the floating chessboard overlay window, [FloatingBubble], [StockfishController],
 * and persistent CPU notification independently of any Activity task.
 *
 * Launching via [LaunchActivity] (`Theme.NoDisplay`) starts this service directly with
 * zero black starting window or splash screen flash.
 */
class FloatingWindowService : Service() {
    private lateinit var windowManager: WindowManager
    private lateinit var boardSettings: BoardSettings
    private lateinit var sessionStore: GameSessionStore
    private lateinit var stockfishController: StockfishController
    private lateinit var engineNotificationController: EngineNotificationController
    private lateinit var floatingBubble: FloatingBubble
    private lateinit var themedInflater: LayoutInflater
    private val resourceMonitor = ResourceMonitor()
    private val analysisGame = AnalysisGame()
    private var overlayLifecycleOwner: OverlayLifecycleOwner? = null
    private var floatingView: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var isFloatingViewAttached = false
    private var isWindowHidden = false
    private var isMinimizeAnimating = false
    private var isOpenAnimating by mutableStateOf(false)
    private var openAnimActive = false
    private var openingWarmUpScheduled = false
    private var deferredSessionSnapshot: io.github.subhamtyagi.mini.chess.chess.WindowSessionSnapshot? = null
    private var minimizeGeneration = 0
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sessionRestoreJob: Job? = null
    private var isInitialSessionRestorePending by mutableStateOf(true)
    private var isFocusMode by mutableStateOf(false)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        boardSettings = BoardSettings(this)
        sessionStore = GameSessionStore(this)
        stockfishController = StockfishController(analysisGame, boardSettings)
        themedInflater = LayoutInflater.from(ContextThemeWrapper(this, R.style.Theme_ChessAnalysisMini))
        engineNotificationController = EngineNotificationController(
            context = this,
            resourceMonitor = resourceMonitor,
            targetActivityClass = LaunchActivity::class.java
        )
        floatingBubble = FloatingBubble(
            context = this,
            windowManager = windowManager,
            settings = boardSettings,
            onTap = {
                openOrRestoreFloatingWindow(
                    animateFromOrigin = true,
                    originCenter = floatingBubble.getCenterPosition()
                )
            }
        )
        sessionRestoreJob = serviceScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                sessionStore.loadWindowSessionSnapshot()
            }
            if (isInitialSessionRestorePending && analysisGame.treeVersion == 0 && snapshot != null) {
                if (openAnimActive) {
                    deferredSessionSnapshot = snapshot
                    return@launch
                }
                sessionStore.applyWindowSessionSnapshot(analysisGame, snapshot)
            }
            isInitialSessionRestorePending = false
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    putExtra(MainActivity.EXTRA_ACTION, MainActivity.ACTION_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
            )
            stopSelf()
            return START_NOT_STICKY
        }

        consumePendingOcrFen()

        if (intent?.hasExtra(EXTRA_OCR_FEN) == true) {
            val fen = intent.getStringExtra(EXTRA_OCR_FEN)
            val blackAtBottom = intent.getBooleanExtra(EXTRA_OCR_BLACK_AT_BOTTOM, false)
            if (!fen.isNullOrBlank()) {
                importOcrFen(fen, blackAtBottom)
            }
        }

        val animateFromOrigin = intent?.getBooleanExtra(EXTRA_ANIMATE_FROM_ORIGIN, false) ?: false
        val originCenter = if (intent != null && intent.hasExtra(EXTRA_ORIGIN_X) && intent.hasExtra(EXTRA_ORIGIN_Y)) {
            intent.getFloatExtra(EXTRA_ORIGIN_X, 0f) to intent.getFloatExtra(EXTRA_ORIGIN_Y, 0f)
        } else {
            null
        }

        if (!isFloatingViewAttached || floatingView == null) {
            openOrRestoreFloatingWindow(
                animateFromOrigin = animateFromOrigin,
                originCenter = originCenter
            )
        }
        return START_NOT_STICKY
    }

    private fun consumePendingOcrFen() {
        val prefs = getSharedPreferences(PositionOcrActivity.HANDOFF_PREFS, MODE_PRIVATE)
        val handedOff = prefs.getString(PositionOcrActivity.KEY_PENDING_FEN, null)
        if (!handedOff.isNullOrBlank()) {
            val blackAtBottom = prefs.getBoolean(PositionOcrActivity.KEY_PENDING_BLACK_AT_BOTTOM, false)
            prefs.edit()
                .remove(PositionOcrActivity.KEY_PENDING_FEN)
                .remove(PositionOcrActivity.KEY_PENDING_BLACK_AT_BOTTOM)
                .apply()
            importOcrFen(handedOff, blackAtBottom)
        }
    }

    private fun importOcrFen(rawFen: String, blackAtBottom: Boolean) {
        isInitialSessionRestorePending = false
        sessionRestoreJob?.cancel()
        val fen = rawFen.trim()
        if (fen.isEmpty()) return

        val firstAttempt = analysisGame.importFen(fen)
        if (firstAttempt.isSuccess) {
            analysisGame.isFlipped = blackAtBottom
            sessionStore.saveWindowSession(analysisGame, commit = true)
            Toast.makeText(this, getString(R.string.toast_fen_loaded), Toast.LENGTH_SHORT).show()
            return
        }

        // If the only issue is wrong side to move (opponent already in check), auto-switch w <-> b.
        val parts = fen.split(Regex("\\s+"))
        if (parts.size >= 2 && (parts[1] == "w" || parts[1] == "b")) {
            val flippedSide = if (parts[1] == "w") "b" else "w"
            val altFen = (listOf(parts[0], flippedSide) + parts.drop(2)).joinToString(" ")
            if (analysisGame.importFen(altFen).isSuccess) {
                analysisGame.isFlipped = blackAtBottom
                sessionStore.saveWindowSession(analysisGame, commit = true)
                val sideLabel = getString(
                    if (flippedSide == "w") R.string.common_white else R.string.common_black
                )
                Toast.makeText(
                    this,
                    getString(R.string.toast_fen_loaded_side, sideLabel),
                    Toast.LENGTH_SHORT
                ).show()
                return
            }
        }

        // If OCR produced a parseable board that fails rule checks (e.g. missing king or pawn on rank 1/8),
        // load it directly into the Board Editor so the user can see the pieces and fix it in one tap.
        val errMsg = firstAttempt.exceptionOrNull()?.message ?: "Invalid position"
        val parsedPos = ChessPosition.fromFen(fen).getOrNull()
        if (parsedPos != null) {
            analysisGame.isFlipped = blackAtBottom
            analysisGame.editorPosition = parsedPos
            analysisGame.editorError = errMsg
            analysisGame.disableArrowMode()
            analysisGame.clearAnnotations()
            analysisGame.clearSelection()
            analysisGame.activePanel = OverlayPanel.EDITOR
            Toast.makeText(this, getString(R.string.toast_check_board, errMsg), Toast.LENGTH_LONG).show()
        } else {
            analysisGame.pendingImportedFen = fen
            analysisGame.pendingImportedFenError = errMsg
            analysisGame.activePanel = OverlayPanel.IMPORT_EXPORT
            Toast.makeText(this, getString(R.string.toast_review_fen, errMsg), Toast.LENGTH_LONG).show()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::floatingBubble.isInitialized && floatingBubble.isShowing) {
            floatingBubble.reclampToScreen()
        }
        val view = floatingView ?: return
        val lp = params ?: return
        if (!isFloatingViewAttached) return

        clampLayoutParams(lp)
        updateViewLayoutSafe(view, lp)
    }

    @SuppressLint("ClickableViewAccessibility", "InflateParams")
    private fun openOrRestoreFloatingWindow(
        animateFromOrigin: Boolean = false,
        originCenter: Pair<Float, Float>? = null
    ): Boolean {
        minimizeGeneration++
        isMinimizeAnimating = false
        val effectiveOrigin = originCenter ?: if (::floatingBubble.isInitialized && floatingBubble.isShowing) {
            floatingBubble.getCenterPosition()
        } else null
        if (::floatingBubble.isInitialized) {
            floatingBubble.hide()
        }

        // Always start from a fresh View + OverlayLifecycleOwner so Compose's WindowRecomposer
        // and input dispatcher are never stale after minimizing/restoring via the bubble.
        if (floatingView != null) {
            detachAndDestroyFloatingView()
        }

        val owner = OverlayLifecycleOwner()
        val view = themedInflater.inflate(R.layout.floating_activity, null)
        val cornerRadiusPx = dpToPx(10).toFloat()
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, cornerRadiusPx)
            }
        }
        view.clipToOutline = true
        view.setViewTreeLifecycleOwner(owner)
        view.setViewTreeViewModelStoreOwner(owner)
        view.setViewTreeSavedStateRegistryOwner(owner)

        val views = FloatingWindowViews(view)
        views.gameView.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent { FloatingWindowContent(views) }
        }

        val lp = createLayoutParams(
            context = this,
            savedBoardSidePx = boardSettings.savedBoardSidePx,
            savedX = boardSettings.savedWindowX,
            savedY = boardSettings.savedWindowY,
            showMoveList = boardSettings.showMoveList,
            showEngineBar = shouldShowEngineBar(analysisGame.gameMode, boardSettings.engineEnabled, boardSettings.showEngineLines),
            fullScreenWindow = boardSettings.fullScreenWindow
        )
        clampLayoutParams(lp)

        val focusActive = boardSettings.fullScreenWindow && isFocusMode
        views.applyChromeModeLayout(this, boardSettings.fullScreenWindow, focusActive)
        views.applyWindowTheme(this, boardSettings.appTheme, analysisGame, boardSettings)

        if (animateFromOrigin) {
            // Keep invisible until Compose finishes its first layout pass so bloom starts cleanly.
            isOpenAnimating = true
            openAnimActive = false
            view.alpha = 0f
            view.scaleX = WINDOW_COLLAPSE_SCALE
            view.scaleY = WINDOW_COLLAPSE_SCALE
        } else {
            isOpenAnimating = false
            openAnimActive = false
        }

        if (!addViewSafe(view, lp)) {
            isOpenAnimating = false
            openAnimActive = false
            owner.onDestroy()
            return false
        }

        overlayLifecycleOwner = owner
        owner.onShow()
        floatingView = view
        params = lp
        isWindowHidden = false

        if (animateFromOrigin) {
            scheduleOpenBloomAnimation(view, views, lp, effectiveOrigin)
        } else {
            stockfishController.resume()
            syncEngineNotification()
            scheduleOpeningBookWarmUp()
        }

        attachWindowListeners(views)
        return true
    }

    @Composable
    private fun FloatingWindowContent(views: FloatingWindowViews) {
        val appTheme = boardSettings.appTheme
        ChessAnalysisMiniTheme(appTheme = appTheme) {
            FloatingWindowSideEffects(views = views, appTheme = appTheme)

            val focusActive = boardSettings.fullScreenWindow && isFocusMode
            ChessAnalysisView(
                game = analysisGame,
                settings = boardSettings,
                onRequestFocus = { focusable -> setOverlayFocusable(focusable) },
                onStartPlay = { sideChoice, fromCurrent ->
                    resourceMonitor.resetSession(this@FloatingWindowService)
                    stockfishController.prepareNewPlayGame()
                    analysisGame.startPlayVsEngine(sideChoice, fromCurrent)
                },
                onOpenGameAnalyzer = ::openGameAnalyzer,
                onImportFenFromImage = ::openPositionOcr,
                onScanGame = stockfishController::scanCurrentGame,
                resourceMonitor = resourceMonitor,
                isFocusMode = focusActive,
                onExitFocus = { isFocusMode = false }
            )
        }
    }

    @Composable
    private fun FloatingWindowSideEffects(
        views: FloatingWindowViews,
        appTheme: io.github.subhamtyagi.mini.chess.chess.AppTheme
    ) {
        val node = analysisGame.currentNode
        val version = analysisGame.treeVersion
        val panel = analysisGame.activePanel
        val flipped = analysisGame.isFlipped
        val arrowDrawMode = analysisGame.arrowDrawMode
        val gameMode = analysisGame.gameMode
        val engineEnabled = boardSettings.engineEnabled
        val showEngineLines = boardSettings.showEngineLines
        val showTurn = boardSettings.showTurnIndicator
        val showMoveList = boardSettings.showMoveList
        val fullScreenWindow = boardSettings.fullScreenWindow
        val windowOpacity = boardSettings.windowOpacity
        val bubbleOpacity = boardSettings.bubbleOpacity
        val isScanningGame = analysisGame.isScanningGame
        val isGameOver = remember(node, version, analysisGame.resignedBy) {
            analysisGame.gameStatus().isGameOver
        }
        val focusActive = fullScreenWindow && isFocusMode
        val editorSide = analysisGame.editorPosition.sideToMove
        val animatingOpen = isOpenAnimating

        KeyedSideEffect(windowOpacity, fullScreenWindow, animatingOpen) {
            if (!animatingOpen) {
                views.root.alpha = if (fullScreenWindow) 1f else windowOpacity
            }
        }
        KeyedSideEffect(bubbleOpacity, appTheme) {
            floatingBubble.updateAppearance()
        }
        KeyedSideEffect(gameMode, isGameOver, engineEnabled, isScanningGame, animatingOpen) {
            if (!animatingOpen) {
                syncEngineNotification()
            }
        }
        KeyedSideEffect(fullScreenWindow, panel) {
            if (!fullScreenWindow || panel != OverlayPanel.NONE) {
                isFocusMode = false
            }
        }
        KeyedSideEffect(fullScreenWindow, focusActive) {
            views.applyChromeModeLayout(this@FloatingWindowService, fullScreenWindow, focusActive)
        }
        LaunchedEffect(node, version, flipped, gameMode, analysisGame.resignedBy, isInitialSessionRestorePending) {
            if (isInitialSessionRestorePending) return@LaunchedEffect
            delay(150L)
            sessionStore.saveWindowSession(analysisGame)
        }
        KeyedSideEffect(
            node, version, panel, gameMode, engineEnabled,
            boardSettings.engineDepth, boardSettings.engineMultiPv,
            boardSettings.engineThreads, boardSettings.engineHashMb,
            boardSettings.engineStrengthMode, boardSettings.engineElo,
            boardSettings.engineSkillLevel, boardSettings.playTimeControlMode,
            boardSettings.engineMoveTimeMs, boardSettings.enginePlayDepth,
            boardSettings.engineClockPresetIndex, animatingOpen
        ) {
            if (!animatingOpen) {
                stockfishController.onStateChanged()
            }
        }
        KeyedSideEffect(fullScreenWindow, showMoveList, showEngineLines, engineEnabled, gameMode, panel, animatingOpen) {
            if (!animatingOpen) {
                syncWindowBoundsForState(fullScreenWindow, showMoveList, showEngineLines, engineEnabled, gameMode, panel)
            }
        }
        KeyedSideEffect(appTheme) {
            views.applyWindowTheme(this@FloatingWindowService, appTheme, analysisGame, boardSettings)
        }
        KeyedSideEffect(
            node, version, panel, flipped, arrowDrawMode,
            gameMode, engineEnabled, showTurn, editorSide, appTheme
        ) {
            views.syncControlsAndStatus(
                context = this@FloatingWindowService,
                analysisGame = analysisGame,
                appTheme = appTheme,
                panel = panel,
                flipped = flipped,
                arrowDrawMode = arrowDrawMode,
                gameMode = gameMode,
                engineEnabled = engineEnabled,
                showTurn = showTurn,
                fullScreenWindow = fullScreenWindow
            )
        }
    }

    private fun syncWindowBoundsForState(
        fullScreenWindow: Boolean,
        showMoveList: Boolean,
        showEngineLines: Boolean,
        engineEnabled: Boolean,
        gameMode: GameMode,
        panel: OverlayPanel
    ) {
        val lp = params ?: return
        val root = floatingView ?: return
        if (!isFloatingViewAttached) return
        val prevX = lp.x
        val prevY = lp.y
        val prevW = lp.width
        val prevH = lp.height
        if (fullScreenWindow) {
            applyFullScreenBounds(lp)
            if (lp.x != prevX || lp.y != prevY || lp.width != prevW || lp.height != prevH) {
                updateViewLayoutSafe(root, lp)
            }
            return
        }
        val chromeH = dpToPx(FLOATING_CHROME_HEIGHT_DP)
        when (panel) {
            OverlayPanel.EDITOR -> {
                val minEditorH = lp.width + chromeH + dpToPx(132)
                if (lp.height < minEditorH) {
                    lp.height = minEditorH
                    clampLayoutParams(lp)
                }
            }
            OverlayPanel.NONE -> {
                restoreMiniWindowBounds(lp, showMoveList, showEngineLines, engineEnabled, gameMode)
            }
            OverlayPanel.IMPORT_EXPORT,
            OverlayPanel.SETTINGS,
            OverlayPanel.PLAY_SETUP,
            OverlayPanel.RESOURCE_STATS -> {
                // Restore mini window bounds if user just toggled fullScreenWindow OFF while in Settings.
                if (lp.width >= resources.displayMetrics.widthPixels) {
                    restoreMiniWindowBounds(lp, showMoveList, showEngineLines, engineEnabled, gameMode)
                }
            }
        }
        if (lp.x != prevX || lp.y != prevY || lp.width != prevW || lp.height != prevH) {
            updateViewLayoutSafe(root, lp)
        }
    }

    private fun restoreMiniWindowBounds(
        lp: WindowManager.LayoutParams,
        showMoveList: Boolean,
        showEngineLines: Boolean,
        engineEnabled: Boolean,
        gameMode: GameMode
    ) {
        val screenW = resources.displayMetrics.widthPixels
        lp.width = if (boardSettings.savedBoardSidePx > 0) {
            boardSettings.savedBoardSidePx
        } else {
            (screenW * 0.84f).toInt()
        }
        if (boardSettings.savedWindowX >= 0) lp.x = boardSettings.savedWindowX
        if (boardSettings.savedWindowY >= 0) lp.y = boardSettings.savedWindowY
        val chromeH = dpToPx(FLOATING_CHROME_HEIGHT_DP)
        val listH = if (showMoveList) dpToPx(FLOATING_MOVE_LIST_DP) else 0
        val engineH = if (shouldShowEngineBar(gameMode, engineEnabled, showEngineLines)) {
            dpToPx(FLOATING_ENGINE_BAR_DP)
        } else 0
        lp.height = lp.width + chromeH + listH + engineH
        clampLayoutParams(lp)
    }

    private fun scheduleOpeningBookWarmUp() {
        if (openingWarmUpScheduled || OpeningBook.isReady) return
        openingWarmUpScheduled = true
        serviceScope.launch(Dispatchers.Default) {
            delay(350L)
            OpeningBook.warmUp()
        }
    }

    private fun applyDeferredSessionSnapshotIfPending() {
        val pendingSnapshot = deferredSessionSnapshot ?: return
        deferredSessionSnapshot = null
        if (isInitialSessionRestorePending && analysisGame.treeVersion == 0) {
            sessionStore.applyWindowSessionSnapshot(analysisGame, pendingSnapshot)
            isInitialSessionRestorePending = false
        }
    }

    private fun finishOpenAnimation(view: View, animGen: Int) {
        if (animGen != minimizeGeneration) return
        openAnimActive = false
        view.scaleX = 1f
        view.scaleY = 1f
        view.alpha = if (boardSettings.fullScreenWindow) 1f else boardSettings.windowOpacity

        applyDeferredSessionSnapshotIfPending()
        stockfishController.resume(triggerSearch = false)
        isOpenAnimating = false
        scheduleOpeningBookWarmUp()
    }

    private fun scheduleOpenBloomAnimation(
        view: View,
        views: FloatingWindowViews,
        lp: WindowManager.LayoutParams,
        effectiveOrigin: Pair<Float, Float>?
    ) {
        val animGen = minimizeGeneration
        var started = false
        val startBloom = {
            if (!started && animGen == minimizeGeneration && view === floatingView && isFloatingViewAttached) {
                started = true
                openAnimActive = true
                val targetAlpha = if (boardSettings.fullScreenWindow) 1f else boardSettings.windowOpacity
                val (pivotX, pivotY) = if (effectiveOrigin != null) {
                    computeBubblePivot(lp, effectiveOrigin)
                } else {
                    (lp.width / 2f) to (lp.height / 2f)
                }
                view.pivotX = pivotX
                view.pivotY = pivotY
                view.scaleX = WINDOW_COLLAPSE_SCALE
                view.scaleY = WINDOW_COLLAPSE_SCALE
                view.alpha = 0.15f
                view.animate().cancel()
                view.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(targetAlpha)
                    .setDuration(OPEN_ANIM_DURATION_MS)
                    .setInterpolator(IOS_OPEN_INTERPOLATOR)
                    .withLayer()
                    .withEndAction { finishOpenAnimation(view, animGen) }
                    .start()
            }
        }
        view.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (view.width <= 0 || view.height <= 0 || views.gameView.height <= 0) return true
                if (view.viewTreeObserver.isAlive) {
                    view.viewTreeObserver.removeOnPreDrawListener(this)
                }
                startBloom()
                return true
            }
        })
        // Safety fallback in case pre-draw is delayed or skipped.
        view.postDelayed({ startBloom() }, 350L)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachWindowListeners(views: FloatingWindowViews) {
        // Keep overlay non-focusable when tapping outside so the chess book app keeps Back/keyboard focus.
        views.root.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE) {
                setOverlayFocusable(false)
            }
            false
        }

        views.flipButton.setOnClickListener { analysisGame.flipBoard() }
        views.arrowButton.setOnClickListener { analysisGame.toggleArrowMode() }
        views.arrowButton.setOnLongClickListener {
            if (analysisGame.arrows.isNotEmpty() || analysisGame.circles.isNotEmpty()) {
                analysisGame.clearAnnotations()
                Toast.makeText(this, getString(R.string.toast_arrows_cleared), Toast.LENGTH_SHORT).show()
            } else {
                analysisGame.toggleArrowMode()
            }
            true
        }
        views.engineButton.setOnClickListener {
            if (analysisGame.gameMode == GameMode.PLAY_VS_ENGINE) {
                stockfishController.stopCurrentSearch()
                analysisGame.exitPlayMode()
                boardSettings.updateEngineEnabled(true)
            } else {
                boardSettings.updateEngineEnabled(!boardSettings.engineEnabled)
            }
        }
        views.playSfButton.setOnClickListener { toggleOverlayPanel(OverlayPanel.PLAY_SETUP) }
        views.statsButton.setOnClickListener { toggleOverlayPanel(OverlayPanel.RESOURCE_STATS) }
        views.settingsButton.setOnClickListener { toggleOverlayPanel(OverlayPanel.SETTINGS) }
        views.hintButton.setOnClickListener { stockfishController.requestHint() }
        views.takebackButton.setOnClickListener {
            stockfishController.stopCurrentSearch()
            analysisGame.takebackInPlayMode()
        }
        views.resignButton.setOnClickListener {
            stockfishController.stopCurrentSearch()
            analysisGame.resignPlayGame()
        }
        views.exitPlayButton.setOnClickListener {
            stockfishController.stopCurrentSearch()
            analysisGame.exitPlayMode()
        }
        views.fullscreenButton.setOnClickListener {
            setOverlayFocusable(false)
            boardSettings.updateFullScreenWindow(!boardSettings.fullScreenWindow)
        }
        views.editButton.setOnClickListener {
            setOverlayFocusable(false)
            if (analysisGame.activePanel == OverlayPanel.EDITOR) {
                analysisGame.applyEditorPosition()
            } else {
                analysisGame.openEditor()
            }
        }
        views.fenPgnButton.setOnClickListener {
            analysisGame.clearSelection()
            if (analysisGame.activePanel == OverlayPanel.IMPORT_EXPORT) {
                setOverlayFocusable(false)
                analysisGame.activePanel = OverlayPanel.NONE
            } else {
                analysisGame.activePanel = OverlayPanel.IMPORT_EXPORT
            }
        }
        views.analyzeGameButton.setOnClickListener { openGameAnalyzer(null) }
        views.scanScreenButton.setOnClickListener { openScreenScanner() }
        views.focusButton.setOnClickListener {
            setOverlayFocusable(false)
            analysisGame.clearSelection()
            analysisGame.activePanel = OverlayPanel.NONE
            isFocusMode = true
        }
        views.resetButton.setOnClickListener {
            setOverlayFocusable(false)
            analysisGame.resetGame()
        }
        views.navFirstButton.setOnClickListener { analysisGame.goToStart() }
        views.navPrevButton.setOnClickListener { analysisGame.goBack() }
        views.navNextButton.setOnClickListener { analysisGame.goForward() }
        views.navLastButton.setOnClickListener { analysisGame.goToEnd() }
        views.closeButton.setOnClickListener {
            closeFloatingWindow()
            stopSelf()
        }
        views.hideButton.setOnClickListener { hideFloatingWindow() }

        attachFloatingDragListeners(
            context = this,
            viewHandler = views.moveHandler,
            headerButtons = views.headerButtons,
            minimizeButton = views.hideButton,
            boardSettings = boardSettings,
            getRootView = { floatingView },
            getParams = { params },
            clampLayoutParams = ::clampLayoutParams,
            onLayoutChanged = { view, lp ->
                if (isFloatingViewAttached) updateViewLayoutSafe(view, lp)
            }
        )
        attachFloatingResizeListener(
            context = this,
            resizeHandle = views.resizeHandler,
            rootView = views.root,
            boardSettings = boardSettings,
            isEditing = { analysisGame.activePanel == OverlayPanel.EDITOR },
            minPanelHeightPx = ::minPanelHeightPx,
            getParams = { params },
            clampLayoutParams = ::clampLayoutParams,
            onLayoutChanged = { view, lp ->
                if (isFloatingViewAttached) updateViewLayoutSafe(view, lp)
            }
        )
    }

    private fun toggleOverlayPanel(target: OverlayPanel) {
        setOverlayFocusable(false)
        analysisGame.clearSelection()
        analysisGame.activePanel = if (analysisGame.activePanel == target) OverlayPanel.NONE else target
    }

    private fun setOverlayFocusable(focusable: Boolean) {
        val view = floatingView ?: return
        val lp = params ?: return
        updateWindowFocusability(windowManager, view, lp, focusable)
    }

    private fun prepareForExternalActivity(clearPendingFen: Boolean) {
        minimizeGeneration++
        isMinimizeAnimating = false
        floatingBubble.hide()
        stockfishController.pause()
        engineNotificationController.update(EngineActivityMode.NONE)
        detachAndDestroyFloatingView()
        isWindowHidden = true
        if (clearPendingFen) {
            getSharedPreferences(PositionOcrActivity.HANDOFF_PREFS, MODE_PRIVATE)
                .edit()
                .remove(PositionOcrActivity.KEY_PENDING_FEN)
                .remove(PositionOcrActivity.KEY_PENDING_BLACK_AT_BOTTOM)
                .apply()
        }
    }

    private fun openPositionOcr() {
        prepareForExternalActivity(clearPendingFen = true)
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_ACTION, MainActivity.ACTION_OPEN_OCR)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
        )
    }

    private fun openScreenScanner() {
        prepareForExternalActivity(clearPendingFen = true)
        startActivity(
            Intent(this, ScreenCapturePermissionActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }

    private fun openGameAnalyzer(initialPgn: String?) {
        prepareForExternalActivity(clearPendingFen = false)
        startActivity(
            Intent(this, GameAnalyzerActivity::class.java).apply {
                if (!initialPgn.isNullOrBlank()) {
                    putExtra(GameAnalyzerActivity.EXTRA_INITIAL_PGN, initialPgn)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }

    private fun hideFloatingWindow() {
        if (isMinimizeAnimating) return
        val view = floatingView
        val lp = params
        val isPlayingActive = analysisGame.gameMode == GameMode.PLAY_VS_ENGINE &&
            !analysisGame.gameStatus().isGameOver
        stockfishController.pause()
        isWindowHidden = true
        // Keep the single Play vs Stockfish notification alive until the game finishes;
        // pause analysis CPU notification while minimized.
        engineNotificationController.update(
            if (isPlayingActive) EngineActivityMode.PLAYING else EngineActivityMode.NONE
        )

        if (view == null || lp == null || !isFloatingViewAttached) {
            detachAndDestroyFloatingView()
            floatingBubble.show(animatePop = true)
            return
        }

        val currentGen = ++minimizeGeneration
        isMinimizeAnimating = true
        updateWindowFocusability(windowManager, view, lp, focusable = false)
        val (pivotX, pivotY) = computeBubblePivot(lp, floatingBubble.getCenterPosition())
        view.pivotX = pivotX
        view.pivotY = pivotY

        // Pop the bubble in slightly before the shrink finishes for a continuous iOS-like handoff.
        view.postDelayed({
            if (currentGen == minimizeGeneration && isWindowHidden) {
                floatingBubble.show(animatePop = true)
            }
        }, BUBBLE_POP_LEAD_MS)

        view.animate().cancel()
        view.animate()
            .scaleX(WINDOW_COLLAPSE_SCALE)
            .scaleY(WINDOW_COLLAPSE_SCALE)
            .alpha(0f)
            .setDuration(CLOSE_ANIM_DURATION_MS)
            .setInterpolator(IOS_CLOSE_INTERPOLATOR)
            .withLayer()
            .withEndAction {
                if (currentGen != minimizeGeneration) return@withEndAction
                isMinimizeAnimating = false
                detachAndDestroyFloatingView()
                if (isWindowHidden && !floatingBubble.isShowing) {
                    floatingBubble.show(animatePop = true)
                }
            }
            .start()
    }

    private fun closeFloatingWindow() {
        minimizeGeneration++
        isMinimizeAnimating = false
        isOpenAnimating = false
        openAnimActive = false
        deferredSessionSnapshot = null
        if (::floatingBubble.isInitialized) floatingBubble.hide()
        if (::engineNotificationController.isInitialized) engineNotificationController.stop()
        stockfishController.shutdown()
        detachAndDestroyFloatingView()
        isWindowHidden = false
    }

    private fun computeBubblePivot(
        lp: WindowManager.LayoutParams,
        bubbleCenter: Pair<Float, Float>
    ): Pair<Float, Float> {
        val px = (bubbleCenter.first - lp.x).coerceIn(0f, lp.width.coerceAtLeast(1).toFloat())
        val py = (bubbleCenter.second - lp.y).coerceIn(0f, lp.height.coerceAtLeast(1).toFloat())
        return px to py
    }

    private fun currentEngineActivityMode(): EngineActivityMode {
        val isPlayingActive = analysisGame.gameMode == GameMode.PLAY_VS_ENGINE &&
            !analysisGame.gameStatus().isGameOver
        return when {
            isPlayingActive -> EngineActivityMode.PLAYING
            analysisGame.isScanningGame -> EngineActivityMode.SCANNING
            boardSettings.engineEnabled && analysisGame.gameMode == GameMode.ANALYSIS ->
                EngineActivityMode.ANALYZING
            else -> EngineActivityMode.NONE
        }
    }

    private fun syncEngineNotification() {
        if (!::engineNotificationController.isInitialized) return
        val mode = currentEngineActivityMode()
        if (mode != EngineActivityMode.NONE &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        engineNotificationController.update(mode)
    }

    private fun detachAndDestroyFloatingView() {
        openAnimActive = false
        isOpenAnimating = false
        applyDeferredSessionSnapshotIfPending()
        if (!isInitialSessionRestorePending && ::sessionStore.isInitialized) {
            sessionStore.saveWindowSession(analysisGame, commit = false)
        }
        val view = floatingView
        val lp = params
        view?.animate()?.cancel()
        if (view != null && lp != null) {
            updateWindowFocusability(windowManager, view, lp, focusable = false)
            if (!boardSettings.fullScreenWindow) {
                boardSettings.saveWindowSize(lp.width)
                boardSettings.saveWindowPosition(lp.x, lp.y)
            }
        }
        if (view != null && isFloatingViewAttached) {
            removeViewSafe(view, immediate = true)
        }
        overlayLifecycleOwner?.onDestroy()
        overlayLifecycleOwner = null
        floatingView = null
        params = null
        isFloatingViewAttached = false
    }

    private fun addViewSafe(view: View, lp: WindowManager.LayoutParams): Boolean =
        try {
            windowManager.addView(view, lp)
            isFloatingViewAttached = true
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to add floating view", e)
            isFloatingViewAttached = false
            Toast.makeText(this, getString(R.string.toast_open_window_failed), Toast.LENGTH_SHORT).show()
            false
        }

    private fun removeViewSafe(view: View, immediate: Boolean) {
        try {
            if (immediate) windowManager.removeViewImmediate(view) else windowManager.removeView(view)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Floating view was not attached when removing", e)
        } finally {
            isFloatingViewAttached = false
        }
    }

    private fun updateViewLayoutSafe(view: View, lp: WindowManager.LayoutParams) {
        try {
            windowManager.updateViewLayout(view, lp)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Floating view was not attached when updating layout", e)
            isFloatingViewAttached = false
        }
    }

    private fun minPanelHeightPx(): Int = when {
        analysisGame.activePanel == OverlayPanel.EDITOR -> dpToPx(132)
        else -> (if (boardSettings.showMoveList) dpToPx(FLOATING_MOVE_LIST_DP) else 0) +
            (if (shouldShowEngineBar(analysisGame.gameMode, boardSettings.engineEnabled, boardSettings.showEngineLines)) {
                dpToPx(FLOATING_ENGINE_BAR_DP)
            } else 0)
    }

    private fun shouldShowEngineBar(gameMode: GameMode, engineEnabled: Boolean, showEngineLines: Boolean): Boolean =
        gameMode == GameMode.PLAY_VS_ENGINE || (engineEnabled && showEngineLines)

    private fun applyFullScreenBounds(lp: WindowManager.LayoutParams) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager.currentWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            lp.x = insets.left
            lp.y = insets.top
            lp.width = (metrics.bounds.width() - insets.left - insets.right).coerceAtLeast(1)
            lp.height = (metrics.bounds.height() - insets.top - insets.bottom).coerceAtLeast(1)
        } else {
            lp.x = 0
            lp.y = 0
            lp.width = resources.displayMetrics.widthPixels
            lp.height = resources.displayMetrics.heightPixels
        }
    }

    private fun clampLayoutParams(lp: WindowManager.LayoutParams) {
        if (boardSettings.fullScreenWindow) {
            applyFullScreenBounds(lp)
            return
        }
        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels
        val chromeH = dpToPx(FLOATING_CHROME_HEIGHT_DP)
        val isEditing = analysisGame.activePanel == OverlayPanel.EDITOR
        val minPanelH = minPanelHeightPx()
        val maxBoardSide = minOf(screenWidth, (screenHeight - chromeH - minPanelH).coerceAtLeast(1))
        val minBoardSide = dpToPx(MIN_FLOATING_BOARD_SIDE_DP).coerceAtMost(maxBoardSide)

        // Width always equals the square board side (zero side black space).
        lp.width = lp.width.coerceIn(minBoardSide, maxBoardSide)
        lp.height = if (!isEditing) {
            lp.width + chromeH + minPanelH
        } else {
            val minH = (lp.width + chromeH + minPanelH).coerceAtMost(screenHeight)
            lp.height.coerceIn(minH, screenHeight)
        }

        lp.x = lp.x.coerceIn(0, (screenWidth - lp.width).coerceAtLeast(0))
        lp.y = lp.y.coerceIn(0, (screenHeight - lp.height).coerceAtLeast(0))
    }

    override fun onDestroy() {
        sessionRestoreJob?.cancel()
        if (!isInitialSessionRestorePending && ::sessionStore.isInitialized) {
            sessionStore.saveWindowSession(analysisGame, commit = true)
        }
        serviceScope.cancel()
        closeFloatingWindow()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "FloatingWindowService"
        private const val WINDOW_COLLAPSE_SCALE = 0.08f
        private const val OPEN_ANIM_DURATION_MS = 260L
        private const val CLOSE_ANIM_DURATION_MS = 230L
        private const val BUBBLE_POP_LEAD_MS = 120L
        private val IOS_OPEN_INTERPOLATOR = PathInterpolator(0.22f, 1f, 0.36f, 1f)
        private val IOS_CLOSE_INTERPOLATOR = PathInterpolator(0.32f, 0.72f, 0f, 1f)

        const val EXTRA_ANIMATE_FROM_ORIGIN = "EXTRA_ANIMATE_FROM_ORIGIN"
        const val EXTRA_ORIGIN_X = "EXTRA_ORIGIN_X"
        const val EXTRA_ORIGIN_Y = "EXTRA_ORIGIN_Y"
        const val EXTRA_OCR_FEN = "EXTRA_OCR_FEN"
        const val EXTRA_OCR_BLACK_AT_BOTTOM = "EXTRA_OCR_BLACK_AT_BOTTOM"

        fun show(
            context: Context,
            animateFromOrigin: Boolean = false,
            originX: Float? = null,
            originY: Float? = null,
            ocrFen: String? = null,
            ocrBlackAtBottom: Boolean = false
        ) {
            val intent = Intent(context, FloatingWindowService::class.java).apply {
                putExtra(EXTRA_ANIMATE_FROM_ORIGIN, animateFromOrigin)
                if (originX != null && originY != null) {
                    putExtra(EXTRA_ORIGIN_X, originX)
                    putExtra(EXTRA_ORIGIN_Y, originY)
                }
                if (!ocrFen.isNullOrBlank()) {
                    putExtra(EXTRA_OCR_FEN, ocrFen)
                    putExtra(EXTRA_OCR_BLACK_AT_BOTTOM, ocrBlackAtBottom)
                }
            }
            context.startService(intent)
        }
    }
}
