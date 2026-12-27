package io.github.subhamtyagi.mini.chess.utils

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.ui.graphics.toArgb
import io.github.subhamtyagi.mini.chess.R
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Draggable floating bubble shown when the chessboard window is minimized.
 * Snaps to the nearest horizontal edge after dragging and tucks half-way behind
 * that edge after 30 seconds of inactivity.
 */
class FloatingBubble(
    private val context: Context,
    private val windowManager: WindowManager,
    private val settings: BoardSettings,
    private val onTap: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private val sizePx = context.dpToPx(BUBBLE_SIZE_DP)
    private val edgeInsetPx = context.dpToPx(EDGE_INSET_DP)
    private val verticalMarginPx = context.dpToPx(VERTICAL_MARGIN_DP)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    private var bubbleView: FrameLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var isAttached = false
    private var isTucked = false
    private var onLeftEdge = settings.savedBubbleOnLeft
    private var xAnimator: ValueAnimator? = null

    private val autoHideRunnable = Runnable {
        if (isAttached && !isTucked) {
            tuckToEdge(animate = true)
        }
    }

    val isShowing: Boolean
        get() = isAttached

    /**
     * Returns the bubble's current center (cx, cy) in screen pixels if visible,
     * or its saved resting edge center so the window can animate directly toward/from it.
     */
    fun getCenterPosition(): Pair<Float, Float> {
        val lp = params
        if (isAttached && lp != null) {
            return (lp.x + sizePx / 2f) to (lp.y + sizePx / 2f)
        }
        val screenW = context.resources.displayMetrics.widthPixels
        val screenH = context.resources.displayMetrics.heightPixels
        val leftEdge = settings.savedBubbleOnLeft
        val defaultY = (screenH * 0.35f).roundToInt()
        val y = (if (settings.savedBubbleY >= 0) settings.savedBubbleY else defaultY)
            .coerceIn(verticalMarginPx, (screenH - sizePx - verticalMarginPx).coerceAtLeast(verticalMarginPx))
        val x = edgeX(leftEdge, tucked = false, screenW = screenW)
        return (x + sizePx / 2f) to (y + sizePx / 2f)
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show(animatePop: Boolean = false) {
        if (isAttached) {
            updateAppearance()
            resetAutoHideTimer()
            return
        }

        val screenW = context.resources.displayMetrics.widthPixels
        val screenH = context.resources.displayMetrics.heightPixels
        onLeftEdge = settings.savedBubbleOnLeft
        val defaultY = (screenH * 0.35f).roundToInt()
        val initialY = (if (settings.savedBubbleY >= 0) settings.savedBubbleY else defaultY)
            .coerceIn(verticalMarginPx, (screenH - sizePx - verticalMarginPx).coerceAtLeast(verticalMarginPx))
        val initialX = edgeX(onLeftEdge, tucked = false, screenW = screenW)

        val container = FrameLayout(context).apply {
            contentDescription = context.getString(R.string.cd_floating_bubble)
            elevation = context.dpToPx(6).toFloat()
            background = createBubbleBackground()
            alpha = settings.bubbleOpacity
        }

        val icon = ImageView(context).apply {
            setImageResource(R.drawable.ic_launcher_foreground)
            scaleType = ImageView.ScaleType.FIT_CENTER
            val pad = context.dpToPx(6)
            setPadding(pad, pad, pad, pad)
        }
        container.addView(
            icon,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        @Suppress("DEPRECATION")
        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val lp = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialX
            y = initialY
        }

        container.setOnTouchListener(object : View.OnTouchListener {
            private var startX = 0
            private var startY = 0
            private var downRawX = 0f
            private var downRawY = 0f
            private var isDragging = false

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                val activeLp = params ?: return false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        cancelAutoHide()
                        xAnimator?.cancel()
                        startX = activeLp.x
                        startY = activeLp.y
                        downRawX = event.rawX
                        downRawY = event.rawY
                        isDragging = false
                        v.animate().alpha(settings.bubbleOpacity).setDuration(120L).start()
                        return true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downRawX
                        val dy = event.rawY - downRawY
                        if (!isDragging && hypot(dx.toDouble(), dy.toDouble()) >= touchSlop) {
                            isDragging = true
                            isTucked = false
                        }
                        if (isDragging) {
                            val sw = context.resources.displayMetrics.widthPixels
                            val sh = context.resources.displayMetrics.heightPixels
                            val minX = -(sizePx / 2)
                            val maxX = sw - (sizePx / 2)
                            val maxY = (sh - sizePx - verticalMarginPx).coerceAtLeast(verticalMarginPx)
                            activeLp.x = (startX + dx).roundToInt().coerceIn(minX, maxX)
                            activeLp.y = (startY + dy).roundToInt().coerceIn(verticalMarginPx, maxY)
                            updateLayoutSafe(v, activeLp)
                        }
                        return true
                    }

                    MotionEvent.ACTION_UP -> {
                        if (!isDragging) {
                            v.performClick()
                            onTap()
                        } else {
                            val sw = context.resources.displayMetrics.widthPixels
                            onLeftEdge = (activeLp.x + sizePx / 2) < (sw / 2)
                            isTucked = false
                            settings.saveBubblePosition(activeLp.y, onLeftEdge)
                            animateXTo(edgeX(onLeftEdge, tucked = false, screenW = sw))
                            resetAutoHideTimer()
                        }
                        return true
                    }

                    MotionEvent.ACTION_CANCEL -> {
                        val sw = context.resources.displayMetrics.widthPixels
                        onLeftEdge = (activeLp.x + sizePx / 2) < (sw / 2)
                        isTucked = false
                        animateXTo(edgeX(onLeftEdge, tucked = false, screenW = sw))
                        resetAutoHideTimer()
                        return true
                    }
                }
                return false
            }
        })

        try {
            windowManager.addView(container, lp)
            bubbleView = container
            params = lp
            isAttached = true
            isTucked = false
            if (animatePop) {
                container.scaleX = 0.5f
                container.scaleY = 0.5f
                container.alpha = 0f
                container.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(settings.bubbleOpacity)
                    .setDuration(POP_ANIM_DURATION_MS)
                    .setInterpolator(OvershootInterpolator(1.35f))
                    .start()
            }
            resetAutoHideTimer()
        } catch (_: Exception) {
            bubbleView = null
            params = null
            isAttached = false
        }
    }

    fun hide() {
        cancelAutoHide()
        xAnimator?.cancel()
        xAnimator = null
        val view = bubbleView
        if (view != null) {
            view.animate().cancel()
        }
        if (view != null && isAttached) {
            try {
                windowManager.removeViewImmediate(view)
            } catch (_: IllegalArgumentException) {
            }
        }
        bubbleView = null
        params = null
        isAttached = false
        isTucked = false
    }

    fun updateAppearance() {
        val view = bubbleView ?: return
        view.background = createBubbleBackground()
        val targetAlpha = if (isTucked) settings.bubbleOpacity * TUCKED_ALPHA_FACTOR else settings.bubbleOpacity
        view.alpha = targetAlpha
    }

    fun reclampToScreen() {
        val view = bubbleView ?: return
        val lp = params ?: return
        if (!isAttached) return
        val sw = context.resources.displayMetrics.widthPixels
        val sh = context.resources.displayMetrics.heightPixels
        val maxY = (sh - sizePx - verticalMarginPx).coerceAtLeast(verticalMarginPx)
        lp.y = lp.y.coerceIn(verticalMarginPx, maxY)
        lp.x = edgeX(onLeftEdge, tucked = isTucked, screenW = sw)
        updateLayoutSafe(view, lp)
    }

    private fun tuckToEdge(animate: Boolean) {
        val view = bubbleView ?: return
        val lp = params ?: return
        if (!isAttached) return
        val sw = context.resources.displayMetrics.widthPixels
        isTucked = true
        val targetX = edgeX(onLeftEdge, tucked = true, screenW = sw)
        val targetAlpha = settings.bubbleOpacity * TUCKED_ALPHA_FACTOR
        if (animate) {
            animateXTo(targetX)
            view.animate().alpha(targetAlpha).setDuration(ANIM_DURATION_MS).start()
        } else {
            lp.x = targetX
            view.alpha = targetAlpha
            updateLayoutSafe(view, lp)
        }
    }

    private fun animateXTo(targetX: Int) {
        val view = bubbleView ?: return
        val lp = params ?: return
        xAnimator?.cancel()
        xAnimator = ValueAnimator.ofInt(lp.x, targetX).apply {
            duration = ANIM_DURATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                if (!isAttached) return@addUpdateListener
                lp.x = anim.animatedValue as Int
                updateLayoutSafe(view, lp)
            }
            start()
        }
    }

    private fun resetAutoHideTimer() {
        cancelAutoHide()
        if (isAttached) {
            handler.postDelayed(autoHideRunnable, AUTO_HIDE_DELAY_MS)
        }
    }

    private fun cancelAutoHide() {
        handler.removeCallbacks(autoHideRunnable)
    }

    private fun edgeX(onLeft: Boolean, tucked: Boolean, screenW: Int): Int {
        return when {
            onLeft && tucked -> -(sizePx / 2)
            onLeft -> edgeInsetPx
            tucked -> screenW - (sizePx / 2)
            else -> screenW - sizePx - edgeInsetPx
        }
    }

    private fun createBubbleBackground(): GradientDrawable {
        val theme = settings.appTheme
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(theme.surface.toArgb())
            setStroke(context.dpToPx(2).coerceAtLeast(1), theme.accent.toArgb())
        }
    }

    private fun updateLayoutSafe(view: View, lp: WindowManager.LayoutParams) {
        try {
            windowManager.updateViewLayout(view, lp)
        } catch (_: IllegalArgumentException) {
            isAttached = false
        }
    }

    companion object {
        private const val BUBBLE_SIZE_DP = 48
        private const val EDGE_INSET_DP = 4
        private const val VERTICAL_MARGIN_DP = 28
        private const val AUTO_HIDE_DELAY_MS = 30_000L
        private const val ANIM_DURATION_MS = 260L
        private const val POP_ANIM_DURATION_MS = 240L
        private const val TUCKED_ALPHA_FACTOR = 0.72f
    }
}
