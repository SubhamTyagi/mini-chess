package io.github.subhamtyagi.mini.chess

import android.Manifest
import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.ImageView
import android.widget.RelativeLayout
import android.widget.TextView
import android.widget.Toast
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.subhamtyagi.mini.chess.chess.AnalysisGame
import io.github.subhamtyagi.mini.chess.chess.ArrowDrawMode
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import io.github.subhamtyagi.mini.chess.chess.ChessPosition
import io.github.subhamtyagi.mini.chess.chess.GameSessionStore
import io.github.subhamtyagi.mini.chess.chess.GameStatus
import io.github.subhamtyagi.mini.chess.chess.OverlayPanel
import io.github.subhamtyagi.mini.chess.chess.PieceColor
import io.github.subhamtyagi.mini.chess.chess.engine.EngineActivityMode
import io.github.subhamtyagi.mini.chess.chess.engine.EngineNotificationController
import io.github.subhamtyagi.mini.chess.chess.engine.GameMode
import io.github.subhamtyagi.mini.chess.chess.engine.ResourceMonitor
import io.github.subhamtyagi.mini.chess.chess.engine.StockfishController
import io.github.subhamtyagi.mini.chess.positionocr.PositionOcrActivity
import io.github.subhamtyagi.mini.chess.ui.theme.ChessAnalysisMiniTheme
import io.github.subhamtyagi.mini.chess.ui.views.ChessAnalysisView
import io.github.subhamtyagi.mini.chess.utils.FLOATING_CHROME_HEIGHT_DP
import io.github.subhamtyagi.mini.chess.utils.FLOATING_ENGINE_BAR_DP
import io.github.subhamtyagi.mini.chess.utils.FLOATING_MOVE_LIST_DP
import io.github.subhamtyagi.mini.chess.utils.FloatingBubble
import io.github.subhamtyagi.mini.chess.utils.MIN_FLOATING_BOARD_SIDE_DP
import io.github.subhamtyagi.mini.chess.utils.OverlayLifecycleOwner
import io.github.subhamtyagi.mini.chess.utils.createLayoutParams
import io.github.subhamtyagi.mini.chess.utils.dpToPx
import io.github.subhamtyagi.mini.chess.utils.updateWindowFocusability
import kotlinx.coroutines.delay
import kotlin.math.abs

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
    private var isOpenAnimating = false
    private var minimizeGeneration = 0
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
        sessionStore.restoreWindowSession(analysisGame)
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
                .commit()
            importOcrFen(handedOff, blackAtBottom)
        }
    }

    private fun importOcrFen(rawFen: String, blackAtBottom: Boolean) {
        val fen = rawFen.trim()
        if (fen.isEmpty()) return

        // Try direct import first.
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

        val closeButton = view.findViewById<ImageView>(R.id.close_window)
        val hideButton = view.findViewById<ImageView>(R.id.hide_window)
        val flipButton = view.findViewById<ImageView>(R.id.btn_flip)
        val arrowButton = view.findViewById<ImageView>(R.id.btn_arrow)
        val editButton = view.findViewById<ImageView>(R.id.btn_edit)
        val fenPgnButton = view.findViewById<ImageView>(R.id.btn_fen_pgn)
        val scanScreenButton = view.findViewById<ImageView>(R.id.btn_scan_screen)
        val analyzeGameButton = view.findViewById<ImageView>(R.id.btn_analyze_game)
        val resetButton = view.findViewById<ImageView>(R.id.btn_reset)
        val settingsButton = view.findViewById<ImageView>(R.id.btn_settings)

        val navButtonsGroup = view.findViewById<View>(R.id.nav_buttons)
        val navFirstButton = view.findViewById<ImageView>(R.id.btn_nav_first)
        val navPrevButton = view.findViewById<ImageView>(R.id.btn_nav_prev)
        val navNextButton = view.findViewById<ImageView>(R.id.btn_nav_next)
        val navLastButton = view.findViewById<ImageView>(R.id.btn_nav_last)
        val engineButton = view.findViewById<ImageView>(R.id.btn_engine)
        val playSfButton = view.findViewById<ImageView>(R.id.btn_play_sf)

        val playButtonsGroup = view.findViewById<View>(R.id.play_buttons)
        val hintButton = view.findViewById<ImageView>(R.id.btn_hint)
        val takebackButton = view.findViewById<ImageView>(R.id.btn_takeback)
        val statsButton = view.findViewById<ImageView>(R.id.btn_stats)
        val resignButton = view.findViewById<ImageView>(R.id.btn_resign)
        val exitPlayButton = view.findViewById<ImageView>(R.id.btn_exit_play)

        val turnIndicator = view.findViewById<View>(R.id.turn_indicator)
        val statusBadge = view.findViewById<TextView>(R.id.status_badge)

        val fullscreenButton = view.findViewById<ImageView>(R.id.btn_fullscreen)
        val resizeHandler = view.findViewById<ImageView>(R.id.resizeHandler)
        val focusButton = view.findViewById<ImageView>(R.id.btn_focus)
        val footer = view.findViewById<View>(R.id.footer)
        val moveHandler = view.findViewById<RelativeLayout>(R.id.floating_view_header)
        val gameView = view.findViewById<ComposeView>(R.id.game_view)

        val headerButtons = listOf(
            hideButton, flipButton, arrowButton, editButton,
            fenPgnButton, scanScreenButton, analyzeGameButton, resetButton, settingsButton, closeButton
        )
        val footerActionButtons = listOf(
            engineButton, playSfButton, navFirstButton, navLastButton,
            hintButton, takebackButton, statsButton, resignButton, exitPlayButton
        )
        val footerBigNavButtons = listOf(navPrevButton, navNextButton)

        val resignTint = ColorStateList.valueOf(Color.parseColor("#FF6B6B"))

        gameView.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                val appTheme = boardSettings.appTheme
                val themedActiveTint = ColorStateList.valueOf(appTheme.accent.toArgb())
                val themedNormalTint = ColorStateList.valueOf(appTheme.textPrimary.toArgb())
                ChessAnalysisMiniTheme(appTheme = appTheme) {
                    val node = analysisGame.currentNode
                    val version = analysisGame.treeVersion
                    val panel = analysisGame.activePanel
                    val flipped = analysisGame.isFlipped
                    val arrowDrawMode = analysisGame.arrowDrawMode
                    val gameMode = analysisGame.gameMode
                    val engineEnabled = boardSettings.engineEnabled
                    val showEngineLines = boardSettings.showEngineLines
                    val engineDepth = boardSettings.engineDepth
                    val engineMultiPv = boardSettings.engineMultiPv
                    val engineThreads = boardSettings.engineThreads
                    val engineHashMb = boardSettings.engineHashMb
                    val engineStrengthMode = boardSettings.engineStrengthMode
                    val engineElo = boardSettings.engineElo
                    val engineSkillLevel = boardSettings.engineSkillLevel
                    val playTcMode = boardSettings.playTimeControlMode
                    val engineMoveTimeMs = boardSettings.engineMoveTimeMs
                    val enginePlayDepth = boardSettings.enginePlayDepth
                    val engineClockIdx = boardSettings.engineClockPresetIndex
                    val showTurn = boardSettings.showTurnIndicator
                    val showMoveList = boardSettings.showMoveList
                    val fullScreenWindow = boardSettings.fullScreenWindow
                    val windowOpacity = boardSettings.windowOpacity
                    val bubbleOpacity = boardSettings.bubbleOpacity
                    val isScanningGame = analysisGame.isScanningGame
                    val currentGameStatus = analysisGame.gameStatus()
                    val focusActive = fullScreenWindow && isFocusMode
                    val editorSide = analysisGame.editorPosition.sideToMove

                    LaunchedEffect(windowOpacity, fullScreenWindow) {
                        if (!isOpenAnimating) {
                            view.alpha = if (fullScreenWindow) 1f else windowOpacity
                        }
                    }

                    LaunchedEffect(bubbleOpacity, appTheme) {
                        floatingBubble.updateAppearance()
                    }

                    LaunchedEffect(gameMode, currentGameStatus.isGameOver, engineEnabled, isScanningGame) {
                        syncEngineNotification()
                    }

                    LaunchedEffect(fullScreenWindow, panel) {
                        if (!fullScreenWindow || panel != OverlayPanel.NONE) {
                            isFocusMode = false
                        }
                    }

                    LaunchedEffect(fullScreenWindow, focusActive) {
                        if (focusActive) {
                            moveHandler.visibility = View.GONE
                            footer.visibility = View.GONE
                        } else if (fullScreenWindow) {
                            moveHandler.visibility = View.VISIBLE
                            footer.visibility = View.VISIBLE
                            moveHandler.layoutParams = moveHandler.layoutParams.apply {
                                height = dpToPx(48)
                            }
                            footer.layoutParams = footer.layoutParams.apply {
                                height = dpToPx(56)
                            }
                            val hBtnSize = dpToPx(40)
                            val hPad = dpToPx(7)
                            hideButton.layoutParams = hideButton.layoutParams.apply {
                                width = dpToPx(38)
                                height = hBtnSize
                            }
                            closeButton.layoutParams = closeButton.layoutParams.apply {
                                width = dpToPx(38)
                                height = hBtnSize
                            }
                            headerButtons.forEach { btn ->
                                btn.layoutParams = btn.layoutParams.apply { height = hBtnSize }
                                btn.setPadding(hPad, hPad, hPad, hPad)
                                btn.scaleType = ImageView.ScaleType.FIT_CENTER
                            }
                            val fBtnSize = dpToPx(46)
                            val fPad = dpToPx(8)
                            footerActionButtons.forEach { btn ->
                                btn.layoutParams = btn.layoutParams.apply { height = fBtnSize }
                                btn.setPadding(fPad, fPad, fPad, fPad)
                                btn.scaleType = ImageView.ScaleType.FIT_CENTER
                            }
                            val bigPad = dpToPx(3)
                            footerBigNavButtons.forEach { btn ->
                                btn.layoutParams = btn.layoutParams.apply { height = dpToPx(48) }
                                btn.setPadding(bigPad, bigPad, bigPad, bigPad)
                                btn.scaleType = ImageView.ScaleType.FIT_CENTER
                            }
                            fullscreenButton.layoutParams = fullscreenButton.layoutParams.apply {
                                width = dpToPx(40)
                                height = dpToPx(44)
                            }
                            fullscreenButton.setPadding(dpToPx(8), dpToPx(8), dpToPx(8), dpToPx(8))
                            fullscreenButton.scaleType = ImageView.ScaleType.FIT_CENTER
                            fullscreenButton.setImageResource(R.drawable.ic_fullscreen_exit)
                            fullscreenButton.contentDescription = getString(R.string.cd_exit_fullscreen)
                            resizeHandler.visibility = View.GONE
                            focusButton.visibility = View.VISIBLE
                        } else {
                            moveHandler.visibility = View.VISIBLE
                            footer.visibility = View.VISIBLE
                            moveHandler.layoutParams = moveHandler.layoutParams.apply {
                                height = dpToPx(34)
                            }
                            footer.layoutParams = footer.layoutParams.apply {
                                height = dpToPx(32)
                            }
                            val hBtnSize = dpToPx(30)
                            val hPadX = dpToPx(2)
                            val hPadY = dpToPx(5)
                            hideButton.layoutParams = hideButton.layoutParams.apply {
                                width = dpToPx(22)
                                height = hBtnSize
                            }
                            closeButton.layoutParams = closeButton.layoutParams.apply {
                                width = dpToPx(22)
                                height = hBtnSize
                            }
                            headerButtons.forEach { btn ->
                                btn.layoutParams = btn.layoutParams.apply { height = hBtnSize }
                                btn.setPadding(hPadX, hPadY, hPadX, hPadY)
                                btn.scaleType = ImageView.ScaleType.CENTER_INSIDE
                            }
                            val fBtnSize = dpToPx(30)
                            val fPadX = dpToPx(2)
                            val fPadY = dpToPx(4)
                            footerActionButtons.forEach { btn ->
                                btn.layoutParams = btn.layoutParams.apply { height = fBtnSize }
                                btn.setPadding(fPadX, fPadY, fPadX, fPadY)
                                btn.scaleType = ImageView.ScaleType.CENTER_INSIDE
                            }
                            footerBigNavButtons.forEach { btn ->
                                btn.layoutParams = btn.layoutParams.apply { height = dpToPx(32) }
                                btn.setPadding(dpToPx(2), dpToPx(2), dpToPx(2), dpToPx(2))
                                btn.scaleType = ImageView.ScaleType.FIT_CENTER
                            }
                            fullscreenButton.layoutParams = fullscreenButton.layoutParams.apply {
                                width = dpToPx(20)
                                height = dpToPx(30)
                            }
                            fullscreenButton.setPadding(dpToPx(2), dpToPx(2), dpToPx(2), dpToPx(2))
                            fullscreenButton.scaleType = ImageView.ScaleType.CENTER_INSIDE
                            fullscreenButton.setImageResource(R.drawable.ic_fullscreen)
                            fullscreenButton.contentDescription = getString(R.string.cd_enter_fullscreen)
                            resizeHandler.layoutParams = resizeHandler.layoutParams.apply {
                                width = dpToPx(22)
                                height = dpToPx(30)
                            }
                            resizeHandler.setPadding(dpToPx(2), dpToPx(2), dpToPx(2), dpToPx(2))
                            resizeHandler.visibility = View.VISIBLE
                            focusButton.visibility = View.GONE
                        }
                        view.requestLayout()
                    }

                    LaunchedEffect(
                        node,
                        version,
                        flipped,
                        gameMode,
                        analysisGame.resignedBy
                    ) {
                        delay(150L)
                        sessionStore.saveWindowSession(analysisGame)
                    }

                    LaunchedEffect(
                        node,
                        version,
                        panel,
                        gameMode,
                        engineEnabled,
                        engineDepth,
                        engineMultiPv,
                        engineThreads,
                        engineHashMb,
                        engineStrengthMode,
                        engineElo,
                        engineSkillLevel,
                        playTcMode,
                        engineMoveTimeMs,
                        enginePlayDepth,
                        engineClockIdx
                    ) {
                        stockfishController.onStateChanged()
                    }

                    LaunchedEffect(fullScreenWindow, showMoveList, showEngineLines, engineEnabled, gameMode, panel) {
                        val lp = params ?: return@LaunchedEffect
                        val root = floatingView ?: return@LaunchedEffect
                        if (!isFloatingViewAttached) return@LaunchedEffect
                        if (fullScreenWindow) {
                            applyFullScreenBounds(lp)
                            updateViewLayoutSafe(root, lp)
                            return@LaunchedEffect
                        }
                        val chromeH = dpToPx(FLOATING_CHROME_HEIGHT_DP)
                        when (panel) {
                            OverlayPanel.EDITOR -> {
                                val minEditorH = lp.width + chromeH + dpToPx(132)
                                if (lp.height < minEditorH) {
                                    lp.height = minEditorH
                                    clampLayoutParams(lp)
                                    updateViewLayoutSafe(root, lp)
                                }
                            }
                            OverlayPanel.NONE -> {
                                val savedW = if (boardSettings.savedBoardSidePx > 0) {
                                    boardSettings.savedBoardSidePx
                                } else {
                                    (resources.displayMetrics.widthPixels * 0.84f).toInt()
                                }
                                lp.width = savedW
                                if (boardSettings.savedWindowX >= 0) lp.x = boardSettings.savedWindowX
                                if (boardSettings.savedWindowY >= 0) lp.y = boardSettings.savedWindowY
                                val listH = if (showMoveList) dpToPx(FLOATING_MOVE_LIST_DP) else 0
                                val engineH = if (
                                    gameMode == GameMode.PLAY_VS_ENGINE ||
                                    (engineEnabled && showEngineLines)
                                ) dpToPx(FLOATING_ENGINE_BAR_DP) else 0
                                lp.height = lp.width + chromeH + listH + engineH
                                clampLayoutParams(lp)
                                updateViewLayoutSafe(root, lp)
                            }
                            OverlayPanel.IMPORT_EXPORT,
                            OverlayPanel.SETTINGS,
                            OverlayPanel.PLAY_SETUP,
                            OverlayPanel.RESOURCE_STATS -> {
                                // Restore mini window bounds if user just toggled fullScreenWindow OFF while in Settings.
                                val screenW = resources.displayMetrics.widthPixels
                                if (lp.width >= screenW) {
                                    val savedW = if (boardSettings.savedBoardSidePx > 0) {
                                        boardSettings.savedBoardSidePx
                                    } else {
                                        (screenW * 0.84f).toInt()
                                    }
                                    lp.width = savedW
                                    if (boardSettings.savedWindowX >= 0) lp.x = boardSettings.savedWindowX
                                    if (boardSettings.savedWindowY >= 0) lp.y = boardSettings.savedWindowY
                                    val listH = if (showMoveList) dpToPx(FLOATING_MOVE_LIST_DP) else 0
                                    val engineH = if (
                                        gameMode == GameMode.PLAY_VS_ENGINE ||
                                        (engineEnabled && showEngineLines)
                                    ) dpToPx(FLOATING_ENGINE_BAR_DP) else 0
                                    lp.height = lp.width + chromeH + listH + engineH
                                    clampLayoutParams(lp)
                                    updateViewLayoutSafe(root, lp)
                                }
                            }
                        }
                    }

                    LaunchedEffect(appTheme) {
                        view.background = GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = dpToPx(10).toFloat()
                            setColor(appTheme.bg.toArgb())
                            setStroke(dpToPx(1).coerceAtLeast(1), appTheme.accent.toArgb())
                        }
                        listOf(
                            hideButton, closeButton, resetButton,
                            scanScreenButton, analyzeGameButton, navFirstButton, navPrevButton,
                            navNextButton, navLastButton, takebackButton,
                            focusButton, resizeHandler
                        ).forEach { btn ->
                            ImageViewCompat.setImageTintList(btn, themedNormalTint)
                        }
                        val numberedTint = ColorStateList.valueOf(
                            if (appTheme.isDark) Color.parseColor("#FFB74D") else Color.parseColor("#D97706")
                        )
                        ImageViewCompat.setImageTintList(
                            arrowButton,
                            when (analysisGame.arrowDrawMode) {
                                ArrowDrawMode.OFF -> themedNormalTint
                                ArrowDrawMode.NORMAL -> themedActiveTint
                                ArrowDrawMode.NUMBERED -> numberedTint
                            }
                        )
                        ImageViewCompat.setImageTintList(
                            engineButton,
                            if (boardSettings.engineEnabled) themedActiveTint else themedNormalTint
                        )
                        ImageViewCompat.setImageTintList(
                            playSfButton,
                            if (analysisGame.activePanel == OverlayPanel.PLAY_SETUP) themedActiveTint else themedNormalTint
                        )
                        ImageViewCompat.setImageTintList(
                            editButton,
                            if (analysisGame.activePanel == OverlayPanel.EDITOR) themedActiveTint else themedNormalTint
                        )
                        ImageViewCompat.setImageTintList(
                            fenPgnButton,
                            if (analysisGame.activePanel == OverlayPanel.IMPORT_EXPORT) themedActiveTint else themedNormalTint
                        )
                        ImageViewCompat.setImageTintList(
                            settingsButton,
                            if (analysisGame.activePanel == OverlayPanel.SETTINGS) themedActiveTint else themedNormalTint
                        )
                    }

                    LaunchedEffect(
                        node,
                        version,
                        panel,
                        flipped,
                        arrowDrawMode,
                        gameMode,
                        engineEnabled,
                        showTurn,
                        editorSide,
                        appTheme
                    ) {
                        // Preserve the two-tone black & white colors on ic_flip; rotate to show orientation.
                        flipButton.rotation = if (flipped) 180f else 0f
                        val numberedTint = ColorStateList.valueOf(
                            if (appTheme.isDark) Color.parseColor("#FFB74D") else Color.parseColor("#D97706")
                        )
                        arrowButton.setImageResource(
                            if (arrowDrawMode == ArrowDrawMode.NUMBERED) R.drawable.ic_arrow_numbered
                            else R.drawable.ic_arrow
                        )
                        arrowButton.contentDescription = getString(
                            when (arrowDrawMode) {
                                ArrowDrawMode.OFF -> R.string.cd_draw_arrows
                                ArrowDrawMode.NORMAL -> R.string.cd_draw_arrows_numbered
                                ArrowDrawMode.NUMBERED -> R.string.cd_disable_arrows
                            }
                        )
                        ImageViewCompat.setImageTintList(
                            arrowButton,
                            when (arrowDrawMode) {
                                ArrowDrawMode.OFF -> themedNormalTint
                                ArrowDrawMode.NORMAL -> themedActiveTint
                                ArrowDrawMode.NUMBERED -> numberedTint
                            }
                        )
                        ImageViewCompat.setImageTintList(
                            engineButton,
                            if (engineEnabled) themedActiveTint else themedNormalTint
                        )
                        ImageViewCompat.setImageTintList(
                            playSfButton,
                            if (panel == OverlayPanel.PLAY_SETUP) themedActiveTint else themedNormalTint
                        )
                        val editing = panel == OverlayPanel.EDITOR
                        editButton.setImageResource(if (editing) R.drawable.ic_check else R.drawable.ic_edit)
                        editButton.contentDescription = getString(
                            if (editing) R.string.cd_apply_board else R.string.cd_edit_board
                        )
                        ImageViewCompat.setImageTintList(
                            editButton,
                            if (editing) themedActiveTint else themedNormalTint
                        )
                        ImageViewCompat.setImageTintList(
                            fenPgnButton,
                            if (panel == OverlayPanel.IMPORT_EXPORT) themedActiveTint else themedNormalTint
                        )
                        ImageViewCompat.setImageTintList(
                            settingsButton,
                            if (panel == OverlayPanel.SETTINGS) themedActiveTint else themedNormalTint
                        )
                        ImageViewCompat.setImageTintList(
                            statsButton,
                            if (panel == OverlayPanel.RESOURCE_STATS) themedActiveTint else themedNormalTint
                        )
                        ImageViewCompat.setImageTintList(
                            fullscreenButton,
                            if (fullScreenWindow) themedActiveTint else themedNormalTint
                        )

                        val status = if (editing) GameStatus.ONGOING else analysisGame.gameStatus()
                        val isPlaying = gameMode == GameMode.PLAY_VS_ENGINE
                        val showPlayControls = isPlaying && !status.isGameOver && !editing
                        navButtonsGroup.visibility = if (showPlayControls) View.GONE else View.VISIBLE
                        playButtonsGroup.visibility = if (showPlayControls) View.VISIBLE else View.GONE

                        val canBack = analysisGame.canGoBack && !editing
                        val canFwd = analysisGame.canGoForward && !editing
                        navFirstButton.isEnabled = canBack
                        navPrevButton.isEnabled = canBack
                        navNextButton.isEnabled = canFwd
                        navLastButton.isEnabled = canFwd
                        navFirstButton.alpha = if (canBack) 1f else 0.3f
                        navPrevButton.alpha = if (canBack) 1f else 0.3f
                        navNextButton.alpha = if (canFwd) 1f else 0.3f
                        navLastButton.alpha = if (canFwd) 1f else 0.3f

                        val canHint = showPlayControls && analysisGame.isUserTurn
                        val canTakeback = showPlayControls && analysisGame.canGoBack
                        hintButton.isEnabled = canHint
                        hintButton.alpha = if (canHint) 1f else 0.3f
                        ImageViewCompat.setImageTintList(hintButton, themedActiveTint)
                        takebackButton.isEnabled = canTakeback
                        takebackButton.alpha = if (canTakeback) 1f else 0.3f
                        ImageViewCompat.setImageTintList(resignButton, resignTint)
                        ImageViewCompat.setImageTintList(exitPlayButton, themedNormalTint)

                        val side = if (editing) analysisGame.editorPosition.sideToMove else analysisGame.currentPosition.sideToMove
                        turnIndicator.visibility = if (showTurn) View.VISIBLE else View.GONE
                        turnIndicator.background = GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = dpToPx(2).toFloat()
                            setColor(if (side == PieceColor.WHITE) Color.WHITE else Color.BLACK)
                            setStroke(dpToPx(1), Color.parseColor("#999999"))
                        }

                        when (status) {
                            GameStatus.CHECK -> {
                                statusBadge.visibility = View.VISIBLE
                                statusBadge.text = getString(R.string.status_check_symbol)
                                statusBadge.setTextColor(Color.parseColor("#FF7A45"))
                            }
                            GameStatus.CHECKMATE_WHITE,
                            GameStatus.RESIGNED_BLACK -> {
                                statusBadge.visibility = View.VISIBLE
                                statusBadge.text = getString(R.string.status_white_win)
                                statusBadge.setTextColor(Color.parseColor("#FF6B6B"))
                            }
                            GameStatus.CHECKMATE_BLACK,
                            GameStatus.RESIGNED_WHITE -> {
                                statusBadge.visibility = View.VISIBLE
                                statusBadge.text = getString(R.string.status_black_win)
                                statusBadge.setTextColor(Color.parseColor("#FF6B6B"))
                            }
                            GameStatus.STALEMATE,
                            GameStatus.DRAW_FIFTY_MOVE,
                            GameStatus.DRAW_INSUFFICIENT_MATERIAL,
                            GameStatus.DRAW_REPETITION -> {
                                statusBadge.visibility = View.VISIBLE
                                statusBadge.text = getString(R.string.status_draw_symbol)
                                statusBadge.setTextColor(appTheme.accent.toArgb())
                            }
                            GameStatus.ONGOING -> {
                                statusBadge.visibility = View.GONE
                            }
                        }
                    }

                    ChessAnalysisView(
                        game = analysisGame,
                        settings = boardSettings,
                        onRequestFocus = { focusable ->
                            params?.let { lp ->
                                floatingView?.let { root ->
                                    updateWindowFocusability(windowManager, root, lp, focusable)
                                }
                            }
                        },
                        onStartPlay = { sideChoice, fromCurrent ->
                            resourceMonitor.resetSession(this@FloatingWindowService)
                            stockfishController.prepareNewPlayGame()
                            analysisGame.startPlayVsEngine(sideChoice, fromCurrent)
                        },
                        onOpenGameAnalyzer = { initialPgn ->
                            openGameAnalyzer(initialPgn)
                        },
                        onImportFenFromImage = {
                            openPositionOcr()
                        },
                        onScanGame = {
                            stockfishController.scanCurrentGame()
                        },
                        resourceMonitor = resourceMonitor,
                        isFocusMode = focusActive,
                        onExitFocus = { isFocusMode = false }
                    )
                }
            }
        }

        val lp = createLayoutParams(
            context = this,
            savedBoardSidePx = boardSettings.savedBoardSidePx,
            savedX = boardSettings.savedWindowX,
            savedY = boardSettings.savedWindowY,
            showMoveList = boardSettings.showMoveList,
            showEngineBar = analysisGame.gameMode == GameMode.PLAY_VS_ENGINE ||
                (boardSettings.engineEnabled && boardSettings.showEngineLines),
            fullScreenWindow = boardSettings.fullScreenWindow
        )
        clampLayoutParams(lp)

        if (animateFromOrigin) {
            // Keep invisible until Compose finishes its first real layout/pre-draw pass
            // so the full bloom animation plays visibly from the tapped icon/bubble.
            isOpenAnimating = true
            view.alpha = 0f
            view.scaleX = WINDOW_COLLAPSE_SCALE
            view.scaleY = WINDOW_COLLAPSE_SCALE
        } else {
            isOpenAnimating = false
        }

        if (!addViewSafe(view, lp)) {
            isOpenAnimating = false
            owner.onDestroy()
            return false
        }

        overlayLifecycleOwner = owner
        owner.onShow()
        floatingView = view
        params = lp
        isWindowHidden = false
        stockfishController.resume()
        syncEngineNotification()

        if (animateFromOrigin) {
            val animGen = minimizeGeneration
            var started = false
            val startBloom = {
                if (!started && animGen == minimizeGeneration && view === floatingView && isFloatingViewAttached) {
                    started = true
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
                        .withEndAction {
                            if (animGen == minimizeGeneration) {
                                isOpenAnimating = false
                                view.scaleX = 1f
                                view.scaleY = 1f
                                view.alpha = if (boardSettings.fullScreenWindow) 1f else boardSettings.windowOpacity
                            }
                        }
                        .start()
                }
            }
            view.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    if (view.width <= 0 || view.height <= 0) return true
                    if (view.viewTreeObserver.isAlive) {
                        view.viewTreeObserver.removeOnPreDrawListener(this)
                    }
                    view.postOnAnimation { startBloom() }
                    return true
                }
            })
            // Safety fallback in case pre-draw is delayed or skipped.
            view.postDelayed({ startBloom() }, 450L)
        }

        // Keep overlay non-focusable when tapping outside so the chess book app keeps Back/keyboard focus.
        view.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE) {
                params?.let { updateWindowFocusability(windowManager, view, it, focusable = false) }
            }
            false
        }

        flipButton.setOnClickListener {
            analysisGame.flipBoard()
        }

        arrowButton.setOnClickListener {
            analysisGame.toggleArrowMode()
        }

        arrowButton.setOnLongClickListener {
            if (analysisGame.arrows.isNotEmpty() || analysisGame.circles.isNotEmpty()) {
                analysisGame.clearAnnotations()
                Toast.makeText(this, getString(R.string.toast_arrows_cleared), Toast.LENGTH_SHORT).show()
            } else {
                analysisGame.toggleArrowMode()
            }
            true
        }

        engineButton.setOnClickListener {
            if (analysisGame.gameMode == GameMode.PLAY_VS_ENGINE) {
                stockfishController.stopCurrentSearch()
                analysisGame.exitPlayMode()
                boardSettings.updateEngineEnabled(true)
            } else {
                boardSettings.updateEngineEnabled(!boardSettings.engineEnabled)
            }
        }

        playSfButton.setOnClickListener {
            params?.let { updateWindowFocusability(windowManager, view, it, focusable = false) }
            analysisGame.clearSelection()
            analysisGame.activePanel = if (analysisGame.activePanel == OverlayPanel.PLAY_SETUP) {
                OverlayPanel.NONE
            } else {
                OverlayPanel.PLAY_SETUP
            }
        }

        hintButton.setOnClickListener {
            stockfishController.requestHint()
        }

        takebackButton.setOnClickListener {
            stockfishController.stopCurrentSearch()
            analysisGame.takebackInPlayMode()
        }

        statsButton.setOnClickListener {
            params?.let { updateWindowFocusability(windowManager, view, it, focusable = false) }
            analysisGame.clearSelection()
            analysisGame.activePanel = if (analysisGame.activePanel == OverlayPanel.RESOURCE_STATS) {
                OverlayPanel.NONE
            } else {
                OverlayPanel.RESOURCE_STATS
            }
        }

        fullscreenButton.setOnClickListener {
            params?.let { updateWindowFocusability(windowManager, view, it, focusable = false) }
            boardSettings.updateFullScreenWindow(!boardSettings.fullScreenWindow)
        }

        resignButton.setOnClickListener {
            stockfishController.stopCurrentSearch()
            analysisGame.resignPlayGame()
        }

        exitPlayButton.setOnClickListener {
            stockfishController.stopCurrentSearch()
            analysisGame.exitPlayMode()
        }

        editButton.setOnClickListener {
            params?.let { updateWindowFocusability(windowManager, view, it, focusable = false) }
            if (analysisGame.activePanel == OverlayPanel.EDITOR) {
                analysisGame.applyEditorPosition()
            } else {
                analysisGame.openEditor()
            }
        }

        fenPgnButton.setOnClickListener {
            analysisGame.clearSelection()
            if (analysisGame.activePanel == OverlayPanel.IMPORT_EXPORT) {
                params?.let { updateWindowFocusability(windowManager, view, it, focusable = false) }
                analysisGame.activePanel = OverlayPanel.NONE
            } else {
                analysisGame.activePanel = OverlayPanel.IMPORT_EXPORT
            }
        }

        analyzeGameButton.setOnClickListener {
            openGameAnalyzer(null)
        }

        scanScreenButton.setOnClickListener {
            openScreenScanner()
        }

        focusButton.setOnClickListener {
            params?.let { updateWindowFocusability(windowManager, view, it, focusable = false) }
            analysisGame.clearSelection()
            analysisGame.activePanel = OverlayPanel.NONE
            isFocusMode = true
        }

        resetButton.setOnClickListener {
            params?.let { updateWindowFocusability(windowManager, view, it, focusable = false) }
            analysisGame.resetGame()
        }

        settingsButton.setOnClickListener {
            params?.let { updateWindowFocusability(windowManager, view, it, focusable = false) }
            analysisGame.clearSelection()
            analysisGame.activePanel = if (analysisGame.activePanel == OverlayPanel.SETTINGS) {
                OverlayPanel.NONE
            } else {
                OverlayPanel.SETTINGS
            }
        }

        navFirstButton.setOnClickListener { analysisGame.goToStart() }
        navPrevButton.setOnClickListener { analysisGame.goBack() }
        navNextButton.setOnClickListener { analysisGame.goForward() }
        navLastButton.setOnClickListener { analysisGame.goToEnd() }

        closeButton.setOnClickListener {
            closeFloatingWindow()
            stopSelf()
        }

        hideButton.setOnClickListener {
            hideFloatingWindow()
        }

        setupDragListener(
            viewHandler = moveHandler,
            headerButtons = headerButtons,
            minimizeButton = hideButton
        )
        setupResizeListener(resizeHandle = resizeHandler, rootView = view)
        return true
    }

    private fun openPositionOcr() {
        minimizeGeneration++
        isMinimizeAnimating = false
        floatingBubble.hide()
        stockfishController.pause()
        engineNotificationController.update(EngineActivityMode.NONE)
        detachAndDestroyFloatingView()
        isWindowHidden = true
        getSharedPreferences(PositionOcrActivity.HANDOFF_PREFS, MODE_PRIVATE)
            .edit()
            .remove(PositionOcrActivity.KEY_PENDING_FEN)
            .remove(PositionOcrActivity.KEY_PENDING_BLACK_AT_BOTTOM)
            .commit()
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_ACTION, MainActivity.ACTION_OPEN_OCR)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
        )
    }

    private fun openScreenScanner() {
        minimizeGeneration++
        isMinimizeAnimating = false
        floatingBubble.hide()
        stockfishController.pause()
        engineNotificationController.update(EngineActivityMode.NONE)
        detachAndDestroyFloatingView()
        isWindowHidden = true
        getSharedPreferences(PositionOcrActivity.HANDOFF_PREFS, MODE_PRIVATE)
            .edit()
            .remove(PositionOcrActivity.KEY_PENDING_FEN)
            .remove(PositionOcrActivity.KEY_PENDING_BLACK_AT_BOTTOM)
            .commit()
        startActivity(
            Intent(this, ScreenCapturePermissionActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }

    private fun openGameAnalyzer(initialPgn: String?) {
        minimizeGeneration++
        isMinimizeAnimating = false
        floatingBubble.hide()
        stockfishController.pause()
        engineNotificationController.update(EngineActivityMode.NONE)
        detachAndDestroyFloatingView()
        isWindowHidden = true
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
        if (isPlayingActive) {
            engineNotificationController.update(EngineActivityMode.PLAYING)
        } else {
            engineNotificationController.update(EngineActivityMode.NONE)
        }

        if (view == null || lp == null || !isFloatingViewAttached) {
            detachAndDestroyFloatingView()
            floatingBubble.show(animatePop = true)
            return
        }

        val currentGen = ++minimizeGeneration
        isMinimizeAnimating = true
        updateWindowFocusability(windowManager, view, lp, focusable = false)
        val bubbleCenter = floatingBubble.getCenterPosition()
        val (pivotX, pivotY) = computeBubblePivot(lp, bubbleCenter)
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
        if (::floatingBubble.isInitialized) {
            floatingBubble.hide()
        }
        if (::engineNotificationController.isInitialized) {
            engineNotificationController.stop()
        }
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
        sessionStore.saveWindowSession(analysisGame, commit = true)
        val view = floatingView
        val lp = params
        if (view != null) {
            view.animate().cancel()
        }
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

    private fun addViewSafe(view: View, lp: WindowManager.LayoutParams): Boolean {
        return try {
            windowManager.addView(view, lp)
            isFloatingViewAttached = true
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to add floating view", e)
            isFloatingViewAttached = false
            Toast.makeText(this, getString(R.string.toast_open_window_failed), Toast.LENGTH_SHORT).show()
            false
        }
    }

    private fun removeViewSafe(view: View, immediate: Boolean) {
        try {
            if (immediate) {
                windowManager.removeViewImmediate(view)
            } else {
                windowManager.removeView(view)
            }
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
            (if (analysisGame.gameMode == GameMode.PLAY_VS_ENGINE ||
                (boardSettings.engineEnabled && boardSettings.showEngineLines)
            ) dpToPx(FLOATING_ENGINE_BAR_DP) else 0)
    }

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
        val maxBoardSide = minOf(
            screenWidth,
            (screenHeight - chromeH - minPanelH).coerceAtLeast(1)
        )
        val minBoardSide = dpToPx(MIN_FLOATING_BOARD_SIDE_DP).coerceAtMost(maxBoardSide)

        // Width always equals the square board side (zero side black space).
        lp.width = lp.width.coerceIn(minBoardSide, maxBoardSide)
        lp.height = if (!isEditing) {
            lp.width + chromeH + minPanelH
        } else {
            val minH = (lp.width + chromeH + minPanelH).coerceAtMost(screenHeight)
            lp.height.coerceIn(minH, screenHeight)
        }

        val maxX = (screenWidth - lp.width).coerceAtLeast(0)
        val maxY = (screenHeight - lp.height).coerceAtLeast(0)
        lp.x = lp.x.coerceIn(0, maxX)
        lp.y = lp.y.coerceIn(0, maxY)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupResizeListener(
        resizeHandle: View,
        rootView: View
    ) {
        resizeHandle.setOnTouchListener(object : View.OnTouchListener {
            private var initialWidth = 0
            private var initialHeight = 0
            private var initialX = 0f
            private var initialY = 0f

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                val lp = params ?: return false
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        if (boardSettings.fullScreenWindow) {
                            boardSettings.updateFullScreenWindow(false)
                        }
                        initialWidth = lp.width
                        initialHeight = lp.height
                        initialX = event.rawX
                        initialY = event.rawY
                        return true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - initialX).toInt()
                        val dy = (event.rawY - initialY).toInt()
                        val prevW = lp.width
                        val prevH = lp.height
                        val chromeH = dpToPx(FLOATING_CHROME_HEIGHT_DP)
                        val minPanelH = minPanelHeightPx()
                        val screenWidth = resources.displayMetrics.widthPixels
                        val screenHeight = resources.displayMetrics.heightPixels
                        val maxSide = minOf(
                            screenWidth,
                            (screenHeight - chromeH - minPanelH).coerceAtLeast(1)
                        )
                        val minSide = dpToPx(MIN_FLOATING_BOARD_SIDE_DP).coerceAtMost(maxSide)

                        val isEditing = analysisGame.activePanel == OverlayPanel.EDITOR
                        if (!isEditing) {
                            val extraH = chromeH + minPanelH
                            val desiredSide = if (abs(dx) >= abs(dy)) {
                                initialWidth + dx
                            } else {
                                (initialHeight - extraH) + dy
                            }
                            lp.width = desiredSide.coerceIn(minSide, maxSide)
                            lp.height = lp.width + extraH
                        } else {
                            lp.width = (initialWidth + dx).coerceIn(minSide, maxSide)
                            lp.height = (initialHeight + dy).coerceIn(
                                (lp.width + chromeH + minPanelH).coerceAtMost(screenHeight),
                                screenHeight
                            )
                        }

                        clampLayoutParams(lp)
                        if (isFloatingViewAttached && (lp.width != prevW || lp.height != prevH)) {
                            updateViewLayoutSafe(rootView, lp)
                        }
                        return true
                    }

                    MotionEvent.ACTION_UP,
                    MotionEvent.ACTION_CANCEL -> {
                        boardSettings.saveWindowSize(lp.width)
                        boardSettings.saveWindowPosition(lp.x, lp.y)
                        return true
                    }
                }
                return false
            }
        })
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupDragListener(
        viewHandler: View,
        headerButtons: List<View>,
        minimizeButton: View
    ) {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop.toFloat()

        // Header background: drag immediately on move
        viewHandler.setOnTouchListener(object : View.OnTouchListener {
            private var initialX = 0
            private var initialY = 0
            private var initialTouchX = 0f
            private var initialTouchY = 0f

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                val view = floatingView ?: return false
                val lp = params ?: return false
                if (boardSettings.fullScreenWindow) return false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = lp.x
                        initialY = lp.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        return true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        lp.x = initialX + (event.rawX - initialTouchX).toInt()
                        lp.y = initialY + (event.rawY - initialTouchY).toInt()
                        clampLayoutParams(lp)
                        if (isFloatingViewAttached) {
                            updateViewLayoutSafe(view, lp)
                        }
                        return true
                    }

                    MotionEvent.ACTION_UP,
                    MotionEvent.ACTION_CANCEL -> {
                        boardSettings.saveWindowPosition(lp.x, lp.y)
                        return true
                    }
                }
                return false
            }
        })

        // All top bar buttons: quick tap triggers normal click; dragging past touchSlop moves window.
        // The minimize button also enters drag-and-move mode on long-press.
        for (btn in headerButtons) {
            val isMinimize = btn === minimizeButton
            var initialX = 0
            var initialY = 0
            var initialTouchX = 0f
            var initialTouchY = 0f
            var isDragging = false
            var longPressDragActive = false

            if (isMinimize) {
                btn.setOnLongClickListener { v ->
                    val lp = params ?: return@setOnLongClickListener false
                    if (boardSettings.fullScreenWindow) return@setOnLongClickListener false
                    longPressDragActive = true
                    isDragging = true
                    initialX = lp.x
                    initialY = lp.y
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    v.alpha = 0.55f
                    true
                }
            }

            btn.setOnTouchListener { v, event ->
                val view = floatingView ?: return@setOnTouchListener false
                val lp = params ?: return@setOnTouchListener false
                if (boardSettings.fullScreenWindow) {
                    isDragging = false
                    longPressDragActive = false
                    return@setOnTouchListener false
                }
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = lp.x
                        initialY = lp.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        isDragging = false
                        longPressDragActive = false
                        // Let the button handle normal tap / ripple / long-press until drag begins.
                        false
                    }

                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - initialTouchX
                        val dy = event.rawY - initialTouchY
                        if (!isDragging && kotlin.math.hypot(dx.toDouble(), dy.toDouble()) >= touchSlop) {
                            isDragging = true
                            initialX = lp.x
                            initialY = lp.y
                            initialTouchX = event.rawX
                            initialTouchY = event.rawY
                            // Cancel button ripple / pending long-press cleanly without firing click.
                            val cancelEvent = MotionEvent.obtain(event)
                            cancelEvent.action = MotionEvent.ACTION_CANCEL
                            v.onTouchEvent(cancelEvent)
                            cancelEvent.recycle()
                            v.isPressed = false
                        }
                        if (isDragging || longPressDragActive) {
                            lp.x = initialX + (event.rawX - initialTouchX).toInt()
                            lp.y = initialY + (event.rawY - initialTouchY).toInt()
                            clampLayoutParams(lp)
                            if (isFloatingViewAttached) {
                                updateViewLayoutSafe(view, lp)
                            }
                            true
                        } else {
                            false
                        }
                    }

                    MotionEvent.ACTION_UP,
                    MotionEvent.ACTION_CANCEL -> {
                        val wasDragging = isDragging || longPressDragActive
                        isDragging = false
                        longPressDragActive = false
                        if (isMinimize) {
                            v.alpha = 1f
                        }
                        if (wasDragging) {
                            boardSettings.saveWindowPosition(lp.x, lp.y)
                            v.isPressed = false
                            true
                        } else {
                            false
                        }
                    }

                    else -> false
                }
            }
        }
    }

    override fun onDestroy() {
        if (::sessionStore.isInitialized) {
            sessionStore.saveWindowSession(analysisGame, commit = true)
        }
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
