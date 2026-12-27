package io.github.subhamtyagi.mini.chess

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import io.github.subhamtyagi.mini.chess.positionocr.PositionOcrActivity
import io.github.subhamtyagi.mini.chess.ui.theme.ChessAnalysisMiniTheme

/**
 * Lightweight host activity used only for:
 * 1. Granting `SYSTEM_ALERT_WINDOW` permission on first launch.
 * 2. Launching [PositionOcrActivity] from [FloatingWindowService] and forwarding the result back.
 *
 * Normal app launches go through [LaunchActivity] (`Theme.NoDisplay`) straight to
 * [FloatingWindowService], so no Activity window or black splash screen is ever shown.
 */
class MainActivity : AppCompatActivity() {
    private lateinit var boardSettings: BoardSettings
    private var launchedOcr = false

    private val positionOcrLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val fen = if (result.resultCode == RESULT_OK) {
                result.data?.getStringExtra(PositionOcrActivity.EXTRA_FEN)
            } else null
            val blackAtBottom = if (result.resultCode == RESULT_OK) {
                result.data?.getBooleanExtra(PositionOcrActivity.EXTRA_BLACK_AT_BOTTOM, false) ?: false
            } else false
            FloatingWindowService.show(
                context = applicationContext,
                ocrFen = fen,
                ocrBlackAtBottom = blackAtBottom
            )
            finish()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        boardSettings = BoardSettings(this)

        when (intent?.getStringExtra(EXTRA_ACTION)) {
            ACTION_OPEN_OCR -> {
                if (savedInstanceState == null) {
                    launchedOcr = true
                    positionOcrLauncher.launch(Intent(this, PositionOcrActivity::class.java))
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        overrideActivityTransition(
                            OVERRIDE_TRANSITION_OPEN,
                            R.anim.slide_in_right,
                            R.anim.slide_out_left
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
                    }
                }
            }
            else -> {
                if (Settings.canDrawOverlays(this)) {
                    FloatingWindowService.show(applicationContext, animateFromOrigin = true)
                    finish()
                } else {
                    showPermissionPrompt()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!launchedOcr && Settings.canDrawOverlays(this)) {
            FloatingWindowService.show(applicationContext, animateFromOrigin = true)
            finish()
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
                            text = getString(R.string.overlay_permission_title),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = getString(R.string.overlay_permission_message),
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Button(onClick = { requestOverlayPermission() }) {
                            Text(getString(R.string.overlay_grant_permission))
                        }
                    }
                }
            }
        }
    }

    private fun requestOverlayPermission() {
        startActivity(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:$packageName".toUri())
        )
    }

    companion object {
        const val EXTRA_ACTION = "EXTRA_ACTION"
        const val ACTION_PERMISSION = "ACTION_PERMISSION"
        const val ACTION_OPEN_OCR = "ACTION_OPEN_OCR"
    }
}
