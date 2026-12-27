package io.github.subhamtyagi.mini.chess.chess.engine

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.subhamtyagi.mini.chess.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

enum class EngineActivityMode {
    NONE,
    PLAYING,
    ANALYZING,
    SCANNING
}

/**
 * Shows a single silent, persistent notification whenever Stockfish is active
 * (Play vs Stockfish, live analysis, or full-game scan) displaying live CPU and
 * battery usage so users notice if they leave the engine running.
 *
 * For Play vs Stockfish, the notification stays posted once for the entire game
 * and updates quietly in-place until the game finishes or play mode ends.
 */
class EngineNotificationController(
    context: Context,
    private val resourceMonitor: ResourceMonitor,
    private val targetActivityClass: Class<*>
) {
    private val appContext = context.applicationContext
    private val notificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var activeMode: EngineActivityMode = EngineActivityMode.NONE
    private var updateJob: Job? = null
    private var channelCreated = false

    fun update(mode: EngineActivityMode) {
        if (mode == EngineActivityMode.NONE) {
            stop()
            return
        }
        val modeChanged = activeMode != mode
        activeMode = mode

        if (updateJob?.isActive == true) {
            if (modeChanged) {
                postCurrentSnapshot()
            }
            return
        }

        // Start a single persistent notification loop for this active session.
        ensureChannel()
        updateJob = scope.launch {
            postCurrentSnapshot()
            while (isActive && activeMode != EngineActivityMode.NONE) {
                delay(UPDATE_INTERVAL_MS)
                if (activeMode != EngineActivityMode.NONE) {
                    postCurrentSnapshot()
                }
            }
        }
    }

    fun stop() {
        activeMode = EngineActivityMode.NONE
        updateJob?.cancel()
        updateJob = null
        notificationManager.cancel(NOTIFICATION_ID)
    }

    private fun postCurrentSnapshot() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel()

        val snap = resourceMonitor.sample(appContext)
        val titleRes = when (activeMode) {
            EngineActivityMode.PLAYING -> R.string.engine_notif_title_playing
            EngineActivityMode.SCANNING -> R.string.engine_notif_title_scanning
            EngineActivityMode.ANALYZING,
            EngineActivityMode.NONE -> R.string.engine_notif_title_analyzing
        }

        val batteryText = when {
            snap.batteryLevelPct < 0 -> appContext.getString(R.string.common_unknown)
            snap.isCharging -> appContext.getString(R.string.engine_notif_battery_charging, snap.batteryLevelPct)
            else -> appContext.getString(R.string.engine_notif_battery_pct, snap.batteryLevelPct)
        }

        val contentText = snap.powerMw?.let { mw ->
            appContext.getString(
                R.string.engine_notif_body_power,
                snap.appCpuPercent,
                batteryText,
                mw / 1000f
            )
        } ?: appContext.getString(
            R.string.engine_notif_body,
            snap.appCpuPercent,
            batteryText
        )

        val launchIntent = Intent(appContext, targetActivityClass).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            appContext,
            NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_engine)
            .setContentTitle(appContext.getString(titleRes))
            .setContentText(contentText)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(
                        "$contentText\n" +
                            String.format(
                                Locale.US,
                                "%.2f / %d cores • %s",
                                snap.activeCores,
                                snap.totalCores,
                                appContext.getString(R.string.engine_notif_hint)
                            )
                    )
            )
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setAutoCancel(false)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()

        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    private fun ensureChannel() {
        if (channelCreated) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                appContext.getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
        channelCreated = true
    }

    companion object {
        private const val CHANNEL_ID = "engine_cpu_monitor_channel"
        private const val NOTIFICATION_ID = 9590
        private const val UPDATE_INTERVAL_MS = 2500L
    }
}
