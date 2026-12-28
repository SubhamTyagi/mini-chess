package io.github.subhamtyagi.mini.chess

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.ImageView
import android.widget.RelativeLayout
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.core.widget.ImageViewCompat
import io.github.subhamtyagi.mini.chess.chess.AnalysisGame
import io.github.subhamtyagi.mini.chess.chess.AppTheme
import io.github.subhamtyagi.mini.chess.chess.ArrowDrawMode
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import io.github.subhamtyagi.mini.chess.chess.GameStatus
import io.github.subhamtyagi.mini.chess.chess.OverlayPanel
import io.github.subhamtyagi.mini.chess.chess.PieceColor
import io.github.subhamtyagi.mini.chess.chess.engine.GameMode
import io.github.subhamtyagi.mini.chess.utils.dpToPx

internal class FloatingWindowViews(val root: View) {
    val closeButton: ImageView = root.findViewById(R.id.close_window)
    val hideButton: ImageView = root.findViewById(R.id.hide_window)
    val flipButton: ImageView = root.findViewById(R.id.btn_flip)
    val arrowButton: ImageView = root.findViewById(R.id.btn_arrow)
    val editButton: ImageView = root.findViewById(R.id.btn_edit)
    val fenPgnButton: ImageView = root.findViewById(R.id.btn_fen_pgn)
    val scanScreenButton: ImageView = root.findViewById(R.id.btn_scan_screen)
    val analyzeGameButton: ImageView = root.findViewById(R.id.btn_analyze_game)
    val resetButton: ImageView = root.findViewById(R.id.btn_reset)
    val settingsButton: ImageView = root.findViewById(R.id.btn_settings)

    val navButtonsGroup: View = root.findViewById(R.id.nav_buttons)
    val navFirstButton: ImageView = root.findViewById(R.id.btn_nav_first)
    val navPrevButton: ImageView = root.findViewById(R.id.btn_nav_prev)
    val navNextButton: ImageView = root.findViewById(R.id.btn_nav_next)
    val navLastButton: ImageView = root.findViewById(R.id.btn_nav_last)
    val engineButton: ImageView = root.findViewById(R.id.btn_engine)
    val playSfButton: ImageView = root.findViewById(R.id.btn_play_sf)

    val playButtonsGroup: View = root.findViewById(R.id.play_buttons)
    val hintButton: ImageView = root.findViewById(R.id.btn_hint)
    val takebackButton: ImageView = root.findViewById(R.id.btn_takeback)
    val statsButton: ImageView = root.findViewById(R.id.btn_stats)
    val resignButton: ImageView = root.findViewById(R.id.btn_resign)
    val exitPlayButton: ImageView = root.findViewById(R.id.btn_exit_play)

    val turnIndicator: View = root.findViewById(R.id.turn_indicator)
    val statusBadge: TextView = root.findViewById(R.id.status_badge)

    val fullscreenButton: ImageView = root.findViewById(R.id.btn_fullscreen)
    val resizeHandler: ImageView = root.findViewById(R.id.resizeHandler)
    val focusButton: ImageView = root.findViewById(R.id.btn_focus)
    val footer: View = root.findViewById(R.id.footer)
    val moveHandler: RelativeLayout = root.findViewById(R.id.floating_view_header)
    val gameView: ComposeView = root.findViewById(R.id.game_view)

    val headerButtons: List<ImageView> = listOf(
        hideButton, flipButton, arrowButton, editButton,
        fenPgnButton, scanScreenButton, analyzeGameButton, resetButton, settingsButton, closeButton
    )
    val footerActionButtons: List<ImageView> = listOf(
        engineButton, playSfButton, navFirstButton, navLastButton,
        hintButton, takebackButton, statsButton, resignButton, exitPlayButton
    )
    val footerBigNavButtons: List<ImageView> = listOf(navPrevButton, navNextButton)

    // R.layout.floating_activity inflates directly in compact mini-window chrome (0).
    var appliedChromeState: Int = 0
    var appliedWindowTheme: AppTheme? = null
    var rootBgDrawable: GradientDrawable? = null
    var turnBgDrawable: GradientDrawable? = null
    var lastTurnSide: PieceColor? = null
    var lastArrowDrawMode: ArrowDrawMode? = null
    var lastEditingIcon: Boolean? = null
}

private val ResignTint = ColorStateList.valueOf(Color.parseColor("#FF6B6B"))

internal fun FloatingWindowViews.applyChromeModeLayout(
    context: Context,
    fullScreenWindow: Boolean,
    focusActive: Boolean
) {
    val targetState = when {
        focusActive -> 2
        fullScreenWindow -> 1
        else -> 0
    }
    if (appliedChromeState == targetState) return
    appliedChromeState = targetState

    if (focusActive) {
        moveHandler.visibility = View.GONE
        footer.visibility = View.GONE
        root.requestLayout()
        return
    }

    moveHandler.visibility = View.VISIBLE
    footer.visibility = View.VISIBLE

    if (fullScreenWindow) {
        moveHandler.layoutParams = moveHandler.layoutParams.apply { height = context.dpToPx(48) }
        footer.layoutParams = footer.layoutParams.apply { height = context.dpToPx(56) }
        val hBtnSize = context.dpToPx(40)
        val hPad = context.dpToPx(7)
        hideButton.layoutParams = hideButton.layoutParams.apply {
            width = context.dpToPx(38)
            height = hBtnSize
        }
        closeButton.layoutParams = closeButton.layoutParams.apply {
            width = context.dpToPx(38)
            height = hBtnSize
        }
        headerButtons.forEach { btn ->
            btn.layoutParams = btn.layoutParams.apply { height = hBtnSize }
            btn.setPadding(hPad, hPad, hPad, hPad)
            btn.scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val fBtnSize = context.dpToPx(46)
        val fPad = context.dpToPx(8)
        footerActionButtons.forEach { btn ->
            btn.layoutParams = btn.layoutParams.apply { height = fBtnSize }
            btn.setPadding(fPad, fPad, fPad, fPad)
            btn.scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val bigPad = context.dpToPx(3)
        footerBigNavButtons.forEach { btn ->
            btn.layoutParams = btn.layoutParams.apply { height = context.dpToPx(48) }
            btn.setPadding(bigPad, bigPad, bigPad, bigPad)
            btn.scaleType = ImageView.ScaleType.FIT_CENTER
        }
        fullscreenButton.layoutParams = fullscreenButton.layoutParams.apply {
            width = context.dpToPx(40)
            height = context.dpToPx(44)
        }
        val fsPad = context.dpToPx(8)
        fullscreenButton.setPadding(fsPad, fsPad, fsPad, fsPad)
        fullscreenButton.scaleType = ImageView.ScaleType.FIT_CENTER
        fullscreenButton.setImageResource(R.drawable.ic_fullscreen_exit)
        fullscreenButton.contentDescription = context.getString(R.string.cd_exit_fullscreen)
        resizeHandler.visibility = View.GONE
        focusButton.visibility = View.VISIBLE
    } else {
        moveHandler.layoutParams = moveHandler.layoutParams.apply { height = context.dpToPx(34) }
        footer.layoutParams = footer.layoutParams.apply { height = context.dpToPx(32) }
        val hBtnSize = context.dpToPx(30)
        val hPadX = context.dpToPx(2)
        val hPadY = context.dpToPx(5)
        hideButton.layoutParams = hideButton.layoutParams.apply {
            width = context.dpToPx(22)
            height = hBtnSize
        }
        closeButton.layoutParams = closeButton.layoutParams.apply {
            width = context.dpToPx(22)
            height = hBtnSize
        }
        headerButtons.forEach { btn ->
            btn.layoutParams = btn.layoutParams.apply { height = hBtnSize }
            btn.setPadding(hPadX, hPadY, hPadX, hPadY)
            btn.scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        val fBtnSize = context.dpToPx(30)
        val fPadX = context.dpToPx(2)
        val fPadY = context.dpToPx(4)
        footerActionButtons.forEach { btn ->
            btn.layoutParams = btn.layoutParams.apply { height = fBtnSize }
            btn.setPadding(fPadX, fPadY, fPadX, fPadY)
            btn.scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        val bigPad = context.dpToPx(2)
        footerBigNavButtons.forEach { btn ->
            btn.layoutParams = btn.layoutParams.apply { height = context.dpToPx(32) }
            btn.setPadding(bigPad, bigPad, bigPad, bigPad)
            btn.scaleType = ImageView.ScaleType.FIT_CENTER
        }
        fullscreenButton.layoutParams = fullscreenButton.layoutParams.apply {
            width = context.dpToPx(20)
            height = context.dpToPx(30)
        }
        val fsPad = context.dpToPx(2)
        fullscreenButton.setPadding(fsPad, fsPad, fsPad, fsPad)
        fullscreenButton.scaleType = ImageView.ScaleType.CENTER_INSIDE
        fullscreenButton.setImageResource(R.drawable.ic_fullscreen)
        fullscreenButton.contentDescription = context.getString(R.string.cd_enter_fullscreen)
        resizeHandler.layoutParams = resizeHandler.layoutParams.apply {
            width = context.dpToPx(22)
            height = context.dpToPx(30)
        }
        resizeHandler.setPadding(fsPad, fsPad, fsPad, fsPad)
        resizeHandler.visibility = View.VISIBLE
        focusButton.visibility = View.GONE
    }
    root.requestLayout()
}

internal fun FloatingWindowViews.applyWindowTheme(
    context: Context,
    appTheme: AppTheme,
    analysisGame: AnalysisGame,
    boardSettings: BoardSettings
) {
    val activeTint = ColorStateList.valueOf(appTheme.accent.toArgb())
    val normalTint = ColorStateList.valueOf(appTheme.textPrimary.toArgb())

    val bg = rootBgDrawable ?: GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = context.dpToPx(10).toFloat()
        rootBgDrawable = this
        root.background = this
    }
    bg.setColor(appTheme.bg.toArgb())
    bg.setStroke(context.dpToPx(1).coerceAtLeast(1), appTheme.accent.toArgb())

    if (appliedWindowTheme != appTheme) {
        appliedWindowTheme = appTheme
        listOf(
            hideButton, closeButton, resetButton,
            scanScreenButton, analyzeGameButton, navFirstButton, navPrevButton,
            navNextButton, navLastButton, takebackButton,
            focusButton, resizeHandler
        ).forEach { ImageViewCompat.setImageTintList(it, normalTint) }
    }

    val numberedTint = arrowNumberedTint(appTheme)
    ImageViewCompat.setImageTintList(
        arrowButton,
        when (analysisGame.arrowDrawMode) {
            ArrowDrawMode.OFF -> normalTint
            ArrowDrawMode.NORMAL -> activeTint
            ArrowDrawMode.NUMBERED -> numberedTint
        }
    )
    ImageViewCompat.setImageTintList(
        engineButton,
        if (boardSettings.engineEnabled) activeTint else normalTint
    )
    ImageViewCompat.setImageTintList(
        playSfButton,
        if (analysisGame.activePanel == OverlayPanel.PLAY_SETUP) activeTint else normalTint
    )
    ImageViewCompat.setImageTintList(
        editButton,
        if (analysisGame.activePanel == OverlayPanel.EDITOR) activeTint else normalTint
    )
    ImageViewCompat.setImageTintList(
        fenPgnButton,
        if (analysisGame.activePanel == OverlayPanel.IMPORT_EXPORT) activeTint else normalTint
    )
    ImageViewCompat.setImageTintList(
        settingsButton,
        if (analysisGame.activePanel == OverlayPanel.SETTINGS) activeTint else normalTint
    )
}

internal fun FloatingWindowViews.syncControlsAndStatus(
    context: Context,
    analysisGame: AnalysisGame,
    appTheme: AppTheme,
    panel: OverlayPanel,
    flipped: Boolean,
    arrowDrawMode: ArrowDrawMode,
    gameMode: GameMode,
    engineEnabled: Boolean,
    showTurn: Boolean,
    fullScreenWindow: Boolean
) {
    val activeTint = ColorStateList.valueOf(appTheme.accent.toArgb())
    val normalTint = ColorStateList.valueOf(appTheme.textPrimary.toArgb())
    val numberedTint = arrowNumberedTint(appTheme)

    // Preserve the two-tone black & white colors on ic_flip; rotate to show orientation.
    flipButton.rotation = if (flipped) 180f else 0f

    if (lastArrowDrawMode != arrowDrawMode) {
        lastArrowDrawMode = arrowDrawMode
        arrowButton.setImageResource(
            if (arrowDrawMode == ArrowDrawMode.NUMBERED) R.drawable.ic_arrow_numbered
            else R.drawable.ic_arrow
        )
        arrowButton.contentDescription = context.getString(
            when (arrowDrawMode) {
                ArrowDrawMode.OFF -> R.string.cd_draw_arrows
                ArrowDrawMode.NORMAL -> R.string.cd_draw_arrows_numbered
                ArrowDrawMode.NUMBERED -> R.string.cd_disable_arrows
            }
        )
    }
    ImageViewCompat.setImageTintList(
        arrowButton,
        when (arrowDrawMode) {
            ArrowDrawMode.OFF -> normalTint
            ArrowDrawMode.NORMAL -> activeTint
            ArrowDrawMode.NUMBERED -> numberedTint
        }
    )
    ImageViewCompat.setImageTintList(engineButton, if (engineEnabled) activeTint else normalTint)
    ImageViewCompat.setImageTintList(playSfButton, if (panel == OverlayPanel.PLAY_SETUP) activeTint else normalTint)

    val editing = panel == OverlayPanel.EDITOR
    if (lastEditingIcon != editing) {
        lastEditingIcon = editing
        editButton.setImageResource(if (editing) R.drawable.ic_check else R.drawable.ic_edit)
        editButton.contentDescription = context.getString(
            if (editing) R.string.cd_apply_board else R.string.cd_edit_board
        )
    }
    ImageViewCompat.setImageTintList(editButton, if (editing) activeTint else normalTint)
    ImageViewCompat.setImageTintList(fenPgnButton, if (panel == OverlayPanel.IMPORT_EXPORT) activeTint else normalTint)
    ImageViewCompat.setImageTintList(settingsButton, if (panel == OverlayPanel.SETTINGS) activeTint else normalTint)
    ImageViewCompat.setImageTintList(statsButton, if (panel == OverlayPanel.RESOURCE_STATS) activeTint else normalTint)
    ImageViewCompat.setImageTintList(fullscreenButton, if (fullScreenWindow) activeTint else normalTint)

    val status = if (editing) GameStatus.ONGOING else analysisGame.gameStatus()
    val showPlayControls = gameMode == GameMode.PLAY_VS_ENGINE && !status.isGameOver && !editing
    navButtonsGroup.visibility = if (showPlayControls) View.GONE else View.VISIBLE
    playButtonsGroup.visibility = if (showPlayControls) View.VISIBLE else View.GONE

    val canBack = analysisGame.canGoBack && !editing
    val canFwd = analysisGame.canGoForward && !editing
    setButtonEnabled(navFirstButton, canBack)
    setButtonEnabled(navPrevButton, canBack)
    setButtonEnabled(navNextButton, canFwd)
    setButtonEnabled(navLastButton, canFwd)

    setButtonEnabled(hintButton, showPlayControls && analysisGame.isUserTurn)
    ImageViewCompat.setImageTintList(hintButton, activeTint)
    setButtonEnabled(takebackButton, showPlayControls && analysisGame.canGoBack)
    ImageViewCompat.setImageTintList(resignButton, ResignTint)
    ImageViewCompat.setImageTintList(exitPlayButton, normalTint)

    val side = if (editing) analysisGame.editorPosition.sideToMove else analysisGame.currentPosition.sideToMove
    turnIndicator.visibility = if (showTurn) View.VISIBLE else View.GONE
    val turnBg = turnBgDrawable ?: GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = context.dpToPx(2).toFloat()
        setStroke(context.dpToPx(1), Color.parseColor("#999999"))
        turnBgDrawable = this
        turnIndicator.background = this
    }
    if (lastTurnSide != side) {
        lastTurnSide = side
        turnBg.setColor(if (side == PieceColor.WHITE) Color.WHITE else Color.BLACK)
    }

    updateStatusBadge(context, statusBadge, status, appTheme)
}

private fun updateStatusBadge(
    context: Context,
    statusBadge: TextView,
    status: GameStatus,
    appTheme: AppTheme
) {
    when (status) {
        GameStatus.CHECK -> {
            statusBadge.visibility = View.VISIBLE
            statusBadge.text = context.getString(R.string.status_check_symbol)
            statusBadge.setTextColor(Color.parseColor("#FF7A45"))
        }
        GameStatus.CHECKMATE_WHITE,
        GameStatus.RESIGNED_BLACK -> {
            statusBadge.visibility = View.VISIBLE
            statusBadge.text = context.getString(R.string.status_white_win)
            statusBadge.setTextColor(Color.parseColor("#FF6B6B"))
        }
        GameStatus.CHECKMATE_BLACK,
        GameStatus.RESIGNED_WHITE -> {
            statusBadge.visibility = View.VISIBLE
            statusBadge.text = context.getString(R.string.status_black_win)
            statusBadge.setTextColor(Color.parseColor("#FF6B6B"))
        }
        GameStatus.STALEMATE,
        GameStatus.DRAW_FIFTY_MOVE,
        GameStatus.DRAW_INSUFFICIENT_MATERIAL,
        GameStatus.DRAW_REPETITION -> {
            statusBadge.visibility = View.VISIBLE
            statusBadge.text = context.getString(R.string.status_draw_symbol)
            statusBadge.setTextColor(appTheme.accent.toArgb())
        }
        GameStatus.ONGOING -> {
            statusBadge.visibility = View.GONE
        }
    }
}

private fun setButtonEnabled(button: ImageView, enabled: Boolean) {
    button.isEnabled = enabled
    button.alpha = if (enabled) 1f else 0.3f
}

private fun arrowNumberedTint(appTheme: AppTheme): ColorStateList = ColorStateList.valueOf(
    if (appTheme.isDark) Color.parseColor("#FFB74D") else Color.parseColor("#D97706")
)
