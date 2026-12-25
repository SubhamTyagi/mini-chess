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
import android.view.MotionEvent
import android.view.View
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
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import io.github.subhamtyagi.mini.chess.chess.GameStatus
import io.github.subhamtyagi.mini.chess.chess.OverlayPanel
import io.github.subhamtyagi.mini.chess.chess.PieceColor
import io.github.subhamtyagi.mini.chess.ui.theme.ChessAnalysisMiniTheme
import io.github.subhamtyagi.mini.chess.ui.views.ChessAnalysisView
import io.github.subhamtyagi.mini.chess.utils.FLOATING_CHROME_HEIGHT_DP
import io.github.subhamtyagi.mini.chess.utils.FLOATING_MOVE_LIST_DP
import io.github.subhamtyagi.mini.chess.utils.OverlayLifecycleOwner
import io.github.subhamtyagi.mini.chess.utils.createLayoutParams
import io.github.subhamtyagi.mini.chess.utils.dpToPx
import io.github.subhamtyagi.mini.chess.utils.updateWindowFocusability
import kotlin.math.abs

class MainActivity : AppCompatActivity() {
    private lateinit var windowManager: WindowManager
    private lateinit var boardSettings: BoardSettings
    private val analysisGame = AnalysisGame()
    private var overlayLifecycleOwner: OverlayLifecycleOwner? = null
    private var floatingView: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var isFloatingViewAttached = false
    private var isWindowHidden = false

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
            ChessAnalysisMiniTheme {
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
        val resetButton = view.findViewById<ImageView>(R.id.btn_reset)
        val settingsButton = view.findViewById<ImageView>(R.id.btn_settings)

        val navFirstButton = view.findViewById<ImageView>(R.id.btn_nav_first)
        val navPrevButton = view.findViewById<ImageView>(R.id.btn_nav_prev)
        val navNextButton = view.findViewById<ImageView>(R.id.btn_nav_next)
        val navLastButton = view.findViewById<ImageView>(R.id.btn_nav_last)
        val turnIndicator = view.findViewById<View>(R.id.turn_indicator)
        val statusBadge = view.findViewById<TextView>(R.id.status_badge)

        val resizeHandler = view.findViewById<ImageView>(R.id.resizeHandler)
        val moveHandler = view.findViewById<RelativeLayout>(R.id.floating_view_header)
        val gameView = view.findViewById<ComposeView>(R.id.game_view)

        val activeTint = ColorStateList.valueOf(Color.parseColor("#00B8D4"))
        val normalTint = ColorStateList.valueOf(Color.WHITE)

        gameView.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                ChessAnalysisMiniTheme {
                    val node = analysisGame.currentNode
                    val version = analysisGame.treeVersion
                    val panel = analysisGame.activePanel
                    val flipped = analysisGame.isFlipped
                    val arrowMode = analysisGame.isArrowMode
                    val showTurn = boardSettings.showTurnIndicator
                    val showMoveList = boardSettings.showMoveList
                    val editorSide = analysisGame.editorPosition.sideToMove

                    LaunchedEffect(showMoveList, panel) {
                        val lp = params ?: return@LaunchedEffect
                        val root = floatingView ?: return@LaunchedEffect
                        if (!isFloatingViewAttached) return@LaunchedEffect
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
                                val listH = if (showMoveList) dpToPx(FLOATING_MOVE_LIST_DP) else 0
                                lp.height = lp.width + chromeH + listH
                                clampLayoutParams(lp)
                                updateViewLayoutSafe(root, lp)
                            }
                            OverlayPanel.IMPORT_EXPORT,
                            OverlayPanel.SETTINGS -> Unit
                        }
                    }

                    LaunchedEffect(node, version, panel, flipped, arrowMode, showTurn, editorSide) {
                        // Preserve the two-tone black & white colors on ic_flip; rotate to show orientation.
                        flipButton.rotation = if (flipped) 180f else 0f
                        ImageViewCompat.setImageTintList(
                            arrowButton,
                            if (arrowMode) activeTint else normalTint
                        )
                        val editing = panel == OverlayPanel.EDITOR
                        editButton.setImageResource(if (editing) R.drawable.ic_check else R.drawable.ic_edit)
                        editButton.contentDescription = if (editing) "Apply board position" else "Edit board"
                        ImageViewCompat.setImageTintList(
                            editButton,
                            if (editing) activeTint else normalTint
                        )
                        ImageViewCompat.setImageTintList(
                            fenPgnButton,
                            if (panel == OverlayPanel.IMPORT_EXPORT) activeTint else normalTint
                        )
                        ImageViewCompat.setImageTintList(
                            settingsButton,
                            if (panel == OverlayPanel.SETTINGS) activeTint else normalTint
                        )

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

                        val side = if (editing) analysisGame.editorPosition.sideToMove else analysisGame.currentPosition.sideToMove
                        turnIndicator.visibility = if (showTurn) View.VISIBLE else View.GONE
                        turnIndicator.background = GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = dpToPx(2).toFloat()
                            setColor(if (side == PieceColor.WHITE) Color.WHITE else Color.BLACK)
                            setStroke(dpToPx(1), Color.parseColor("#999999"))
                        }

                        val status = if (editing) GameStatus.ONGOING else analysisGame.gameStatus()
                        when (status) {
                            GameStatus.CHECK -> {
                                statusBadge.visibility = View.VISIBLE
                                statusBadge.text = "+"
                                statusBadge.setTextColor(Color.parseColor("#FF7A45"))
                            }
                            GameStatus.CHECKMATE_WHITE -> {
                                statusBadge.visibility = View.VISIBLE
                                statusBadge.text = "1-0"
                                statusBadge.setTextColor(Color.parseColor("#FF6B6B"))
                            }
                            GameStatus.CHECKMATE_BLACK -> {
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
                        }
                    )
                }
            }
        }

        val lp = createLayoutParams(
            context = this,
            savedBoardSidePx = boardSettings.savedBoardSidePx,
            savedX = boardSettings.savedWindowX,
            savedY = boardSettings.savedWindowY,
            showMoveList = boardSettings.showMoveList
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

        setupDragListener(viewHandler = moveHandler)
        setupResizeListener(resizeHandle = resizeHandler, rootView = view)
        return true
    }

    private fun hideFloatingWindow() {
        detachAndDestroyFloatingView()
        isWindowHidden = true
        showNotificationOrRequestPermission()
    }

    private fun closeFloatingWindow() {
        cancelNotification()
        detachAndDestroyFloatingView()
        isWindowHidden = false
    }

    private fun detachAndDestroyFloatingView() {
        val view = floatingView
        val lp = params
        if (view != null && lp != null) {
            updateWindowFocusability(windowManager, view, lp, focusable = false)
            boardSettings.saveWindowSize(lp.width)
            boardSettings.saveWindowPosition(lp.x, lp.y)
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
        boardSettings.showMoveList -> dpToPx(FLOATING_MOVE_LIST_DP)
        else -> 0
    }

    private fun clampLayoutParams(lp: WindowManager.LayoutParams) {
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
        viewHandler: View
    ) {
        viewHandler.setOnTouchListener(object : View.OnTouchListener {
            private var initialX = 0
            private var initialY = 0
            private var initialTouchX = 0f
            private var initialTouchY = 0f

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                val view = floatingView ?: return false
                val lp = params ?: return false
                when (event.action) {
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
    }

    override fun onDestroy() {
        closeFloatingWindow()
        super.onDestroy()
    }

    private fun requestOverlayPermission() {
        val intent =
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:$packageName".toUri())
        startActivity(intent)
    }

    companion object {
        private const val TAG = "MainActivity"
        private const val CHANNEL_ID = "floating_window_channel"
        private const val NOTIFICATION_ID = 9587
        private const val EXTRA_FROM_NOTIFICATION = "FROM_NOTIFICATION"
    }
}
