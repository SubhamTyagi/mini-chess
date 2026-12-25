package io.github.subhamtyagi.mini.chess

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.ImageView
import android.widget.RelativeLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.widget.ImageViewCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.subhamtyagi.mini.chess.chess.AnalysisGame
import androidx.compose.ui.graphics.toArgb
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import io.github.subhamtyagi.mini.chess.chess.GameSessionStore
import io.github.subhamtyagi.mini.chess.chess.GameStatus
import io.github.subhamtyagi.mini.chess.chess.OverlayPanel
import io.github.subhamtyagi.mini.chess.chess.PieceColor
import io.github.subhamtyagi.mini.chess.chess.engine.GameMode
import io.github.subhamtyagi.mini.chess.chess.engine.StockfishController
import io.github.subhamtyagi.mini.chess.ui.theme.ChessAnalysisMiniTheme
import io.github.subhamtyagi.mini.chess.ui.views.ChessAnalysisView
import io.github.subhamtyagi.mini.chess.utils.FLOATING_CHROME_HEIGHT_DP
import io.github.subhamtyagi.mini.chess.utils.FLOATING_ENGINE_BAR_DP
import io.github.subhamtyagi.mini.chess.utils.FLOATING_MOVE_LIST_DP
import io.github.subhamtyagi.mini.chess.utils.OverlayLifecycleOwner
import io.github.subhamtyagi.mini.chess.utils.createLayoutParams
import io.github.subhamtyagi.mini.chess.utils.dpToPx
import io.github.subhamtyagi.mini.chess.utils.updateWindowFocusability
import kotlinx.coroutines.delay
import kotlin.math.abs

class MainActivity : AppCompatActivity() {
    private lateinit var windowManager: WindowManager
    private lateinit var boardSettings: BoardSettings
    private lateinit var sessionStore: GameSessionStore
    private lateinit var stockfishController: StockfishController
    private val analysisGame = AnalysisGame()
    private var overlayLifecycleOwner: OverlayLifecycleOwner? = null
    private var floatingView: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var isFloatingViewAttached = false
    private var isWindowHidden = false
    private var isFocusMode by mutableStateOf(false)

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted && isWindowHidden) {
                showNotification()
            } else if (!granted && isWindowHidden) {
                Toast.makeText(
                    this,
                    "Notification permission denied. Reopen the app to restore Mini Chess.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        boardSettings = BoardSettings(this)
        sessionStore = GameSessionStore(this)
        stockfishController = StockfishController(analysisGame, boardSettings)
        sessionStore.restoreWindowSession(analysisGame)

        if (Settings.canDrawOverlays(this)) {
            launchOverlayAndBackground()
        } else {
            showPermissionPrompt()
        }
    }

    override fun onResume() {
        super.onResume()
        if (Settings.canDrawOverlays(this)) {
            launchOverlayAndBackground()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (Settings.canDrawOverlays(this)) {
            launchOverlayAndBackground()
        }
    }

    private fun launchOverlayAndBackground() {
        if (isFloatingViewAttached && floatingView != null) {
            moveTaskToBack(true)
            return
        }
        val opened = openOrRestoreFloatingWindow()
        if (opened) {
            moveTaskToBack(true)
        }
    }

    private fun showPermissionPrompt() {
        setContent {
            ChessAnalysisMiniTheme(appTheme = boardSettings.appTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "Overlay Permission Required",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Allow Chess Analysis Mini to draw over other apps so it can float above your chess book.",
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Button(onClick = { requestOverlayPermission() }) {
                            Text("Grant Permission")
                        }
                    }
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val view = floatingView ?: return
        val lp = params ?: return
        if (!isFloatingViewAttached) return

        clampLayoutParams(lp)
        updateViewLayoutSafe(view, lp)
    }

    @SuppressLint("ClickableViewAccessibility", "InflateParams")
    private fun openOrRestoreFloatingWindow(): Boolean {
        cancelNotification()

        // Always start from a fresh View + OverlayLifecycleOwner so Compose's WindowRecomposer
        // and input dispatcher are never stale after minimizing/restoring via notification.
        if (floatingView != null) {
            detachAndDestroyFloatingView()
        }

        val owner = OverlayLifecycleOwner()
        val view = layoutInflater.inflate(R.layout.floating_activity, null)
        view.setViewTreeLifecycleOwner(owner)
        view.setViewTreeViewModelStoreOwner(owner)
        view.setViewTreeSavedStateRegistryOwner(owner)

        val closeButton = view.findViewById<ImageView>(R.id.close_window)
        val hideButton = view.findViewById<ImageView>(R.id.hide_window)
        val flipButton = view.findViewById<ImageView>(R.id.btn_flip)
        val arrowButton = view.findViewById<ImageView>(R.id.btn_arrow)
        val editButton = view.findViewById<ImageView>(R.id.btn_edit)
        val fenPgnButton = view.findViewById<ImageView>(R.id.btn_fen_pgn)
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
        val resignButton = view.findViewById<ImageView>(R.id.btn_resign)
        val exitPlayButton = view.findViewById<ImageView>(R.id.btn_exit_play)

        val turnIndicator = view.findViewById<View>(R.id.turn_indicator)
        val statusBadge = view.findViewById<TextView>(R.id.status_badge)

        val resizeHandler = view.findViewById<ImageView>(R.id.resizeHandler)
        val focusButton = view.findViewById<ImageView>(R.id.btn_focus)
        val footer = view.findViewById<View>(R.id.footer)
        val moveHandler = view.findViewById<RelativeLayout>(R.id.floating_view_header)
        val gameView = view.findViewById<ComposeView>(R.id.game_view)

        val headerButtons = listOf(
            hideButton, flipButton, arrowButton, editButton,
            fenPgnButton, analyzeGameButton, resetButton, settingsButton, closeButton
        )
        val footerActionButtons = listOf(
            engineButton, playSfButton, navFirstButton, navLastButton,
            hintButton, takebackButton, resignButton, exitPlayButton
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
                    val arrowMode = analysisGame.isArrowMode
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
                    val focusActive = fullScreenWindow && isFocusMode
                    val editorSide = analysisGame.editorPosition.sideToMove

                    LaunchedEffect(windowOpacity, fullScreenWindow) {
                        view.alpha = if (fullScreenWindow) 1f else windowOpacity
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
                            val hPad = dpToPx(5)
                            hideButton.layoutParams = hideButton.layoutParams.apply {
                                width = dpToPx(28)
                                height = hBtnSize
                            }
                            closeButton.layoutParams = closeButton.layoutParams.apply {
                                width = dpToPx(28)
                                height = hBtnSize
                            }
                            headerButtons.forEach { btn ->
                                btn.layoutParams = btn.layoutParams.apply { height = hBtnSize }
                                btn.setPadding(hPad, hPad, hPad, hPad)
                                btn.scaleType = ImageView.ScaleType.CENTER_INSIDE
                            }
                            val fBtnSize = dpToPx(30)
                            val fPad = dpToPx(5)
                            footerActionButtons.forEach { btn ->
                                btn.layoutParams = btn.layoutParams.apply { height = fBtnSize }
                                btn.setPadding(fPad, fPad, fPad, fPad)
                                btn.scaleType = ImageView.ScaleType.CENTER_INSIDE
                            }
                            navFirstButton.setPadding(dpToPx(6), dpToPx(6), dpToPx(6), dpToPx(6))
                            navLastButton.setPadding(dpToPx(6), dpToPx(6), dpToPx(6), dpToPx(6))
                            footerBigNavButtons.forEach { btn ->
                                btn.layoutParams = btn.layoutParams.apply { height = dpToPx(32) }
                                btn.setPadding(dpToPx(1), dpToPx(1), dpToPx(1), dpToPx(1))
                                btn.scaleType = ImageView.ScaleType.FIT_CENTER
                            }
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
                            resizeHandler.alpha = 0.25f
                            applyFullScreenBounds(lp)
                            updateViewLayoutSafe(root, lp)
                            return@LaunchedEffect
                        }
                        resizeHandler.alpha = 0.7f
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
                            OverlayPanel.PLAY_SETUP -> {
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
                            analyzeGameButton, navFirstButton, navPrevButton,
                            navNextButton, navLastButton, takebackButton,
                            focusButton, resizeHandler
                        ).forEach { btn ->
                            ImageViewCompat.setImageTintList(btn, themedNormalTint)
                        }
                        ImageViewCompat.setImageTintList(
                            arrowButton,
                            if (analysisGame.isArrowMode) themedActiveTint else themedNormalTint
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
                        arrowMode,
                        gameMode,
                        engineEnabled,
                        showTurn,
                        editorSide,
                        appTheme
                    ) {
                        // Preserve the two-tone black & white colors on ic_flip; rotate to show orientation.
                        flipButton.rotation = if (flipped) 180f else 0f
                        ImageViewCompat.setImageTintList(
                            arrowButton,
                            if (arrowMode) themedActiveTint else themedNormalTint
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
                        editButton.contentDescription = if (editing) "Apply board position" else "Edit board"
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
                                statusBadge.text = "+"
                                statusBadge.setTextColor(Color.parseColor("#FF7A45"))
                            }
                            GameStatus.CHECKMATE_WHITE,
                            GameStatus.RESIGNED_BLACK -> {
                                statusBadge.visibility = View.VISIBLE
                                statusBadge.text = "1-0"
                                statusBadge.setTextColor(Color.parseColor("#FF6B6B"))
                            }
                            GameStatus.CHECKMATE_BLACK,
                            GameStatus.RESIGNED_WHITE -> {
                                statusBadge.visibility = View.VISIBLE
                                statusBadge.text = "0-1"
                                statusBadge.setTextColor(Color.parseColor("#FF6B6B"))
                            }
                            GameStatus.STALEMATE,
                            GameStatus.DRAW_FIFTY_MOVE,
                            GameStatus.DRAW_INSUFFICIENT_MATERIAL,
                            GameStatus.DRAW_REPETITION -> {
                                statusBadge.visibility = View.VISIBLE
                                statusBadge.text = "½"
                                statusBadge.setTextColor(Color.parseColor("#00B8D4"))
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
                            stockfishController.prepareNewPlayGame()
                            analysisGame.startPlayVsEngine(sideChoice, fromCurrent)
                        },
                        onOpenGameAnalyzer = { initialPgn ->
                            openGameAnalyzer(initialPgn)
                        },
                        onScanGame = {
                            stockfishController.scanCurrentGame()
                        },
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

        if (!addViewSafe(view, lp)) {
            owner.onDestroy()
            return false
        }

        overlayLifecycleOwner = owner
        owner.onShow()
        floatingView = view
        params = lp
        isWindowHidden = false
        stockfishController.resume()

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
                Toast.makeText(this, "Arrows cleared", Toast.LENGTH_SHORT).show()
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
            finish()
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

    private fun openGameAnalyzer(initialPgn: String?) {
        stockfishController.pause()
        detachAndDestroyFloatingView()
        isWindowHidden = true
        val intent = Intent(this, GameAnalyzerActivity::class.java).apply {
            if (!initialPgn.isNullOrBlank()) {
                putExtra(GameAnalyzerActivity.EXTRA_INITIAL_PGN, initialPgn)
            }
        }
        startActivity(intent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, R.anim.slide_in_right, R.anim.slide_out_left)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
        }
    }

    private fun hideFloatingWindow() {
        stockfishController.pause()
        detachAndDestroyFloatingView()
        isWindowHidden = true
        showNotificationOrRequestPermission()
    }

    private fun closeFloatingWindow() {
        cancelNotification()
        stockfishController.shutdown()
        detachAndDestroyFloatingView()
        isWindowHidden = false
    }

    private fun detachAndDestroyFloatingView() {
        sessionStore.saveWindowSession(analysisGame, commit = true)
        val view = floatingView
        val lp = params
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
            Toast.makeText(this, "Could not open floating window", Toast.LENGTH_SHORT).show()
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
        val minBoardSide = dpToPx(220).coerceAtMost(maxBoardSide)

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

    private fun showNotificationOrRequestPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                Toast.makeText(
                    this,
                    "Mini Chess minimized. Tap the app icon to restore it.",
                    Toast.LENGTH_LONG
                ).show()
            }
            return
        }
        showNotification()
    }

    private fun showNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val notificationIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_FROM_NOTIFICATION, true)
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            notificationIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            createNotificationChannel()
        }

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("Tap to return to Mini Chess")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(contentIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        val notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    private fun cancelNotification() {
        val notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancel(NOTIFICATION_ID)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Floating Window",
                NotificationManager.IMPORTANCE_HIGH
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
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
                        val minSide = dpToPx(220).coerceAtMost(maxSide)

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

    override fun onPause() {
        if (::sessionStore.isInitialized) {
            sessionStore.saveWindowSession(analysisGame)
        }
        super.onPause()
    }

    override fun onDestroy() {
        if (::sessionStore.isInitialized) {
            sessionStore.saveWindowSession(analysisGame, commit = true)
        }
        closeFloatingWindow()
        super.onDestroy()
    }

    private fun requestOverlayPermission() {
        val intent =
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:$packageName".toUri())
        startActivity(intent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, R.anim.slide_in_right, R.anim.slide_out_left)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
        }
    }

    companion object {
        private const val TAG = "MainActivity"
        private const val CHANNEL_ID = "floating_window_channel"
        private const val NOTIFICATION_ID = 9587
        private const val EXTRA_FROM_NOTIFICATION = "FROM_NOTIFICATION"
    }
}
