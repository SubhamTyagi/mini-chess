package io.github.subhamtyagi.mini.chess

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings

/**
 * Zero-UI launcher entry point using `@android:style/Theme.NoDisplay`.
 * Prevents Android / OEM launchers (e.g. OxygenOS, ColorOS, OneUI) from rendering a
 * full-screen black starting window or splash icon before the floating chessboard appears.
 */
class LaunchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Settings.canDrawOverlays(this)) {
            val bounds = intent?.sourceBounds
            val originX = bounds?.exactCenterX()
            val originY = bounds?.exactCenterY()
            FloatingWindowService.show(
                context = applicationContext,
                animateFromOrigin = true,
                originX = originX,
                originY = originY
            )
        } else {
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    putExtra(MainActivity.EXTRA_ACTION, MainActivity.ACTION_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
            )
        }
        finish()
    }
}
