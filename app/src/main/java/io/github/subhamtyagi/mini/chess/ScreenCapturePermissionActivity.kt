package io.github.subhamtyagi.mini.chess

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/**
 * Isolated transparent trampoline activity (own empty `taskAffinity`, `singleInstance`,
 * `excludeFromRecents`) so the system MediaProjection consent dialog floats cleanly
 * over the user's underlying app with no black background task brought forward.
 *
 * Finishes immediately after consent so the real underlying app is on screen when
 * [ScreenCaptureService] grabs a frame.
 */
class ScreenCapturePermissionActivity : ComponentActivity() {

    private val mediaProjectionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == RESULT_OK && data != null) {
                ScreenCaptureService.start(applicationContext, result.resultCode, data)
                finishWithoutAnimation()
            } else {
                reopenMainAndFinish()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)

        if (savedInstanceState == null) {
            try {
                val projectionManager =
                    getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                val captureIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    projectionManager.createScreenCaptureIntent(
                        MediaProjectionConfig.createConfigForDefaultDisplay()
                    )
                } else {
                    projectionManager.createScreenCaptureIntent()
                }
                mediaProjectionLauncher.launch(captureIntent)
            } catch (e: Exception) {
                Log.e(TAG, "Could not launch screen capture consent", e)
                Toast.makeText(this, getString(R.string.screen_capture_error), Toast.LENGTH_SHORT).show()
                reopenMainAndFinish()
            }
        }
    }

    private fun reopenMainAndFinish() {
        FloatingWindowService.show(applicationContext, animateFromOrigin = true)
        finishWithoutAnimation()
    }

    private fun finishWithoutAnimation() {
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    companion object {
        private const val TAG = "ScreenCapturePerm"
    }
}
