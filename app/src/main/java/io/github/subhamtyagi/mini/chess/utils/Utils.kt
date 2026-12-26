package io.github.subhamtyagi.mini.chess.utils

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlin.math.roundToInt

const val FLOATING_HEADER_DP = 34
const val FLOATING_FOOTER_DP = 32
const val FLOATING_MOVE_LIST_DP = 28
const val FLOATING_ENGINE_BAR_DP = 24
const val FLOATING_CHROME_HEIGHT_DP = FLOATING_HEADER_DP + FLOATING_FOOTER_DP
const val MIN_FLOATING_BOARD_SIDE_DP = 210

fun Context.dpToPx(dp: Int): Int {
    return (dp * resources.displayMetrics.density).roundToInt()
}

fun createLayoutParams(
    context: Context,
    savedBoardSidePx: Int,
    savedX: Int,
    savedY: Int,
    showMoveList: Boolean,
    showEngineBar: Boolean = false,
    fullScreenWindow: Boolean = false
): WindowManager.LayoutParams {
    val displayMetrics = context.resources.displayMetrics
    val screenWidth = displayMetrics.widthPixels
    val screenHeight = displayMetrics.heightPixels
    val chromeHeight = context.dpToPx(FLOATING_CHROME_HEIGHT_DP)
    val extraListHeight = (if (showMoveList) context.dpToPx(FLOATING_MOVE_LIST_DP) else 0) +
        (if (showEngineBar) context.dpToPx(FLOATING_ENGINE_BAR_DP) else 0)
    val maxBoardSide = minOf(
        screenWidth,
        (screenHeight - chromeHeight - extraListHeight).coerceAtLeast(1)
    )
    val minBoardSide = context.dpToPx(MIN_FLOATING_BOARD_SIDE_DP).coerceAtMost(maxBoardSide)
    val defaultBoardSide = (screenWidth * 0.84f).toInt()
    val boardSide = (if (savedBoardSidePx > 0) savedBoardSidePx else defaultBoardSide)
        .coerceIn(minBoardSide, maxBoardSide)

    val width = if (fullScreenWindow) screenWidth else boardSide
    val height = if (fullScreenWindow) {
        screenHeight
    } else {
        (boardSide + chromeHeight + extraListHeight).coerceAtMost(screenHeight)
    }
    val maxX = (screenWidth - width).coerceAtLeast(0)
    val maxY = (screenHeight - height).coerceAtLeast(0)
    val initialX = if (fullScreenWindow) 0 else (if (savedX >= 0) savedX else (screenWidth - width) / 2).coerceIn(0, maxX)
    val initialY = if (fullScreenWindow) 0 else (if (savedY >= 0) savedY else context.dpToPx(64)).coerceIn(0, maxY)

    @Suppress("DEPRECATION")
    val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
        WindowManager.LayoutParams.TYPE_PHONE
    }

    val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
        WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED

    return WindowManager.LayoutParams(
        width,
        height,
        windowType,
        flags,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = initialX
        y = initialY
    }
}

fun updateWindowFocusability(
    windowManager: WindowManager,
    view: View,
    params: WindowManager.LayoutParams,
    focusable: Boolean
) {
    val isCurrentlyFocusable = (params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) == 0
    if (isCurrentlyFocusable == focusable) return

    params.flags = if (focusable) {
        params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
    } else {
        params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
    }
    try {
        windowManager.updateViewLayout(view, params)
        if (focusable) {
            view.post {
                if (view.isAttachedToWindow) {
                    view.requestFocus()
                }
            }
        }
    } catch (_: IllegalArgumentException) {
        // View is no longer attached to WindowManager.
    }
}
