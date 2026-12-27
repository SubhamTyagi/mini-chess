package io.github.subhamtyagi.mini.chess

import android.annotation.SuppressLint
import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import io.github.subhamtyagi.mini.chess.utils.FLOATING_CHROME_HEIGHT_DP
import io.github.subhamtyagi.mini.chess.utils.MIN_FLOATING_BOARD_SIDE_DP
import io.github.subhamtyagi.mini.chess.utils.dpToPx
import kotlin.math.abs
import kotlin.math.hypot

@SuppressLint("ClickableViewAccessibility")
internal fun attachFloatingResizeListener(
    context: Context,
    resizeHandle: View,
    rootView: View,
    boardSettings: BoardSettings,
    isEditing: () -> Boolean,
    minPanelHeightPx: () -> Int,
    getParams: () -> WindowManager.LayoutParams?,
    clampLayoutParams: (WindowManager.LayoutParams) -> Unit,
    onLayoutChanged: (View, WindowManager.LayoutParams) -> Unit
) {
    resizeHandle.setOnTouchListener(object : View.OnTouchListener {
        private var initialWidth = 0
        private var initialHeight = 0
        private var initialX = 0f
        private var initialY = 0f

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            val lp = getParams() ?: return false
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
                    val chromeH = context.dpToPx(FLOATING_CHROME_HEIGHT_DP)
                    val minPanelH = minPanelHeightPx()
                    val screenWidth = context.resources.displayMetrics.widthPixels
                    val screenHeight = context.resources.displayMetrics.heightPixels
                    val maxSide = minOf(screenWidth, (screenHeight - chromeH - minPanelH).coerceAtLeast(1))
                    val minSide = context.dpToPx(MIN_FLOATING_BOARD_SIDE_DP).coerceAtMost(maxSide)

                    if (!isEditing()) {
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
                    if (lp.width != prevW || lp.height != prevH) {
                        onLayoutChanged(rootView, lp)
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
internal fun attachFloatingDragListeners(
    context: Context,
    viewHandler: View,
    headerButtons: List<View>,
    minimizeButton: View,
    boardSettings: BoardSettings,
    getRootView: () -> View?,
    getParams: () -> WindowManager.LayoutParams?,
    clampLayoutParams: (WindowManager.LayoutParams) -> Unit,
    onLayoutChanged: (View, WindowManager.LayoutParams) -> Unit
) {
    val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    // Header background: drag immediately on move.
    viewHandler.setOnTouchListener(object : View.OnTouchListener {
        private var initialX = 0
        private var initialY = 0
        private var initialTouchX = 0f
        private var initialTouchY = 0f

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            val view = getRootView() ?: return false
            val lp = getParams() ?: return false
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
                    onLayoutChanged(view, lp)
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

    // Top bar buttons: quick tap triggers normal click; dragging past touchSlop moves window.
    // The minimize button also enters drag-and-move mode on long-press.
    for (btn in headerButtons) {
        attachHeaderButtonDragListener(
            button = btn,
            isMinimize = btn === minimizeButton,
            touchSlop = touchSlop,
            boardSettings = boardSettings,
            getRootView = getRootView,
            getParams = getParams,
            clampLayoutParams = clampLayoutParams,
            onLayoutChanged = onLayoutChanged
        )
    }
}

@SuppressLint("ClickableViewAccessibility")
private fun attachHeaderButtonDragListener(
    button: View,
    isMinimize: Boolean,
    touchSlop: Float,
    boardSettings: BoardSettings,
    getRootView: () -> View?,
    getParams: () -> WindowManager.LayoutParams?,
    clampLayoutParams: (WindowManager.LayoutParams) -> Unit,
    onLayoutChanged: (View, WindowManager.LayoutParams) -> Unit
) {
    var initialX = 0
    var initialY = 0
    var initialTouchX = 0f
    var initialTouchY = 0f
    var isDragging = false
    var longPressDragActive = false

    if (isMinimize) {
        button.setOnLongClickListener { v ->
            val lp = getParams() ?: return@setOnLongClickListener false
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

    button.setOnTouchListener { v, event ->
        val view = getRootView() ?: return@setOnTouchListener false
        val lp = getParams() ?: return@setOnTouchListener false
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
                if (!isDragging && hypot(dx.toDouble(), dy.toDouble()) >= touchSlop) {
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
                    onLayoutChanged(view, lp)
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
                if (isMinimize) v.alpha = 1f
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
