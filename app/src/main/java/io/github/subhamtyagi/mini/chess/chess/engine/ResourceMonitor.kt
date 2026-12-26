package io.github.subhamtyagi.mini.chess.chess.engine

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Process
import android.os.SystemClock
import kotlin.math.abs

data class ResourceSnapshot(
    val appCpuPercent: Float,          // 0..100% normalized across all device CPU cores
    val activeCores: Float,            // e.g. 1.85 cores used by app + Stockfish threads
    val totalCores: Int,
    val batteryLevelPct: Int,          // 0..100 (or -1 if unknown)
    val isCharging: Boolean,
    val batteryTempC: Float,           // e.g. 34.2°C (or NaN if unknown)
    val voltageV: Float,               // e.g. 3.92V (or 0f if unknown)
    val currentMa: Float?,             // unsigned magnitude in mA (null if unsupported)
    val powerMw: Float?,               // approximate device power draw in mW (null if unsupported)
    val memoryUsedMb: Long,            // app JVM heap used MB
    val sessionElapsedSec: Long,       // seconds since game started
    val sessionBatteryDeltaPct: Int?   // positive = drained %, negative = charged %
)

/**
 * Lightweight, permission-free CPU and battery monitor for Play vs Stockfish.
 * Measures exact process CPU time (including native Stockfish threads) via
 * [Process.getElapsedCpuTime] and reads device battery telemetry via [BatteryManager].
 */
class ResourceMonitor {
    private val totalCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    private var lastCpuMs: Long = -1L
    private var lastWallMs: Long = -1L
    private var sessionStartMs: Long = SystemClock.elapsedRealtime()
    private var sessionStartBatteryPct: Int? = null

    fun resetSession(context: Context) {
        sessionStartMs = SystemClock.elapsedRealtime()
        val intent = context.applicationContext.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        sessionStartBatteryPct = readBatteryLevel(intent)?.takeIf { it >= 0 }
        lastCpuMs = Process.getElapsedCpuTime()
        lastWallMs = SystemClock.elapsedRealtime()
    }

    fun sample(context: Context): ResourceSnapshot {
        val nowCpuMs = Process.getElapsedCpuTime()
        val nowWallMs = SystemClock.elapsedRealtime()

        val activeCores: Float
        val cpuPercent: Float
        if (lastCpuMs >= 0L && lastWallMs >= 0L && nowWallMs > lastWallMs) {
            val dCpu = (nowCpuMs - lastCpuMs).coerceAtLeast(0L).toFloat()
            val dWall = (nowWallMs - lastWallMs).toFloat()
            activeCores = (dCpu / dWall).coerceIn(0f, totalCores.toFloat())
            cpuPercent = ((activeCores / totalCores.toFloat()) * 100f).coerceIn(0f, 100f)
        } else {
            activeCores = 0f
            cpuPercent = 0f
        }
        lastCpuMs = nowCpuMs
        lastWallMs = nowWallMs

        val appContext = context.applicationContext
        val intent = appContext.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        val levelPct = readBatteryLevel(intent) ?: -1
        if (sessionStartBatteryPct == null && levelPct >= 0) {
            sessionStartBatteryPct = levelPct
        }
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempRaw = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val tempC = if (tempRaw != Int.MIN_VALUE) tempRaw / 10f else Float.NaN
        val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
        val voltageV = if (voltageMv > 0) voltageMv / 1000f else 0f

        val bm = appContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val rawCurrent = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            ?.takeIf { it != Int.MIN_VALUE && it != 0 }
        // Most modern Android devices report microamps (µA); a few report milliamps (mA).
        val currentMa = rawCurrent?.let { raw ->
            val absVal = abs(raw).toFloat()
            if (absVal > 10_000f) absVal / 1000f else absVal
        }
        val powerMw = if (currentMa != null && voltageV > 0f) currentMa * voltageV else null

        val rt = Runtime.getRuntime()
        val memoryUsedMb = ((rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)).coerceAtLeast(0L)
        val elapsedSec = ((nowWallMs - sessionStartMs) / 1000L).coerceAtLeast(0L)
        val startPct = sessionStartBatteryPct
        val deltaPct = if (startPct != null && levelPct >= 0) startPct - levelPct else null

        return ResourceSnapshot(
            appCpuPercent = cpuPercent,
            activeCores = activeCores,
            totalCores = totalCores,
            batteryLevelPct = levelPct,
            isCharging = isCharging,
            batteryTempC = tempC,
            voltageV = voltageV,
            currentMa = currentMa,
            powerMw = powerMw,
            memoryUsedMb = memoryUsedMb,
            sessionElapsedSec = elapsedSec,
            sessionBatteryDeltaPct = deltaPct
        )
    }

    private fun readBatteryLevel(intent: Intent?): Int? {
        if (intent == null) return null
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return null
        return ((level * 100f) / scale).toInt().coerceIn(0, 100)
    }
}
