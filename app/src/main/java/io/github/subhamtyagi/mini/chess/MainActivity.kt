package io.github.subhamtyagi.mini.chess

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import io.github.subhamtyagi.mini.chess.positionocr.PositionOcrActivity
import io.github.subhamtyagi.mini.chess.ui.theme.ChessAnalysisMiniTheme

/**
 * Lightweight host activity used only for:
 * 1. Granting `SYSTEM_ALERT_WINDOW` and `POST_NOTIFICATIONS` permissions.
 * 2. Launching [PositionOcrActivity] from [FloatingWindowService] and forwarding the result back.
 *
 * Normal app launches go through [LaunchActivity] (`Theme.NoDisplay`) straight to
 * [FloatingWindowService], so no Activity window or black splash screen is ever shown.
 */
class MainActivity : AppCompatActivity() {
    private lateinit var boardSettings: BoardSettings
    private var launchedOcr = false
    private var showingPermissionPrompt = false
    private var requestedNotificationOnce = false

    private var overlayGranted by mutableStateOf(false)
    private var notificationGranted by mutableStateOf(false)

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

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            notificationGranted = granted || hasNotificationPermission()
            if (!granted) {
                Toast.makeText(
                    this,
                    getString(R.string.toast_notification_denied),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        boardSettings = BoardSettings(this)
        refreshPermissionStates()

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
            ACTION_PERMISSION -> showPermissionPrompt()
            else -> {
                if (overlayGranted && notificationGranted) {
                    launchFloatingWindowAndFinish()
                } else {
                    showPermissionPrompt()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStates()
        if (!launchedOcr && !showingPermissionPrompt && overlayGranted && notificationGranted) {
            launchFloatingWindowAndFinish()
        }
    }

    private fun refreshPermissionStates() {
        overlayGranted = Settings.canDrawOverlays(this)
        notificationGranted = hasNotificationPermission()
    }

    private fun hasNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun showPermissionPrompt() {
        showingPermissionPrompt = true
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
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))

                        PermissionCard(
                            title = getString(R.string.overlay_card_title),
                            message = getString(R.string.overlay_permission_message),
                            granted = overlayGranted,
                            actionLabel = getString(R.string.overlay_grant_permission),
                            onRequest = ::requestOverlayPermission
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        PermissionCard(
                            title = getString(R.string.notification_permission_title),
                            message = getString(R.string.notification_permission_message),
                            granted = notificationGranted,
                            actionLabel = getString(R.string.notification_grant_permission),
                            onRequest = ::requestNotificationPermission
                        )

                        Spacer(modifier = Modifier.height(24.dp))

                        if (overlayGranted) {
                            Button(
                                onClick = ::launchFloatingWindowAndFinish,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(getString(R.string.permission_continue))
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun PermissionCard(
        title: String,
        message: String,
        granted: Boolean,
        actionLabel: String,
        onRequest: () -> Unit
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = message,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (granted) {
                    OutlinedButton(onClick = {}, enabled = false) {
                        Text(getString(R.string.permission_granted))
                    }
                } else {
                    Button(onClick = onRequest) {
                        Text(actionLabel)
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

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val shouldShowRationale = ActivityCompat.shouldShowRequestPermissionRationale(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        )
        if (!requestedNotificationOnce || shouldShowRationale) {
            requestedNotificationOnce = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            // Permission is permanently denied; send user straight to app notification settings.
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                }
            )
        }
    }

    private fun launchFloatingWindowAndFinish() {
        FloatingWindowService.show(applicationContext, animateFromOrigin = true)
        finish()
    }

    companion object {
        const val EXTRA_ACTION = "EXTRA_ACTION"
        const val ACTION_PERMISSION = "ACTION_PERMISSION"
        const val ACTION_OPEN_OCR = "ACTION_OPEN_OCR"
    }
}
