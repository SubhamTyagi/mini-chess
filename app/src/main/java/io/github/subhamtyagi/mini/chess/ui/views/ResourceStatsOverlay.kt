package io.github.subhamtyagi.mini.chess.ui.views

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.subhamtyagi.mini.chess.R
import io.github.subhamtyagi.mini.chess.chess.AnalysisGame
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import io.github.subhamtyagi.mini.chess.chess.engine.ResourceMonitor
import io.github.subhamtyagi.mini.chess.chess.engine.ResourceSnapshot
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
internal fun ResourceStatsOverlay(
    game: AnalysisGame,
    settings: BoardSettings,
    monitor: ResourceMonitor?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activeMonitor = remember(monitor) { monitor ?: ResourceMonitor() }
    var snapshot by remember { mutableStateOf<ResourceSnapshot?>(null) }

    LaunchedEffect(activeMonitor) {
        snapshot = activeMonitor.sample(context)
        while (true) {
            delay(1000L)
            snapshot = activeMonitor.sample(context)
        }
    }

    ModalOverlayCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.stats_title),
                color = TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            ToolbarChip(label = stringResource(R.string.common_close), active = true, onClick = onDismiss)
        }

        val snap = snapshot
        if (snap == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.stats_sampling),
                    color = TextMuted,
                    fontSize = 12.sp
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                CpuUsageCard(snap = snap, game = game, settings = settings)
                BatteryPowerCard(snap = snap)
                Text(
                    text = stringResource(R.string.stats_tip),
                    color = TextMuted,
                    fontSize = 9.sp,
                    fontStyle = FontStyle.Italic
                )
            }
        }
    }
}

@Composable
private fun CpuUsageCard(
    snap: ResourceSnapshot,
    game: AnalysisGame,
    settings: BoardSettings
) {
    val cpuColor = when {
        snap.appCpuPercent >= 50f -> ErrorColor
        snap.appCpuPercent >= 25f -> WarningColor
        else -> AccentCyan
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(PanelBg)
            .border(1.dp, BorderColor, RoundedCornerShape(6.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.stats_app_cpu),
                color = TextMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "${String.format(Locale.US, "%.1f", snap.appCpuPercent)}%",
                color = cpuColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(ChipBg)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth((snap.appCpuPercent / 100f).coerceIn(0.02f, 1f))
                    .clip(RoundedCornerShape(3.dp))
                    .background(cpuColor)
            )
        }
        Text(
            text = "${String.format(Locale.US, "%.2f", snap.activeCores)} / ${snap.totalCores} cores • " +
                "SF: ${settings.engineThreads}T, ${settings.engineHashMb}MB • ${game.engineState.name.lowercase()}",
            color = TextMuted,
            fontSize = 9.sp,
            maxLines = 2
        )
    }
}

@Composable
private fun BatteryPowerCard(snap: ResourceSnapshot) {
    val batteryStatus = if (snap.batteryLevelPct >= 0) {
        val state = if (snap.isCharging) {
            stringResource(R.string.stats_charging)
        } else {
            stringResource(R.string.stats_discharging)
        }
        "${snap.batteryLevelPct}% $state"
    } else {
        stringResource(R.string.common_unknown)
    }

    val powerText = snap.powerMw?.let { mw ->
        val ma = snap.currentMa ?: 0f
        String.format(Locale.US, "%.2f W (%.0f mA)", mw / 1000f, ma)
    } ?: stringResource(R.string.stats_not_reported)

    val tempStr = if (!snap.batteryTempC.isNaN()) {
        String.format(Locale.US, "%.1f°C", snap.batteryTempC)
    } else "—"
    val voltStr = if (snap.voltageV > 0f) {
        String.format(Locale.US, "%.2fV", snap.voltageV)
    } else "—"

    val mins = snap.sessionElapsedSec / 60L
    val secs = snap.sessionElapsedSec % 60L
    val drainText = snap.sessionBatteryDeltaPct?.let { delta ->
        when {
            delta > 0 -> " • -$delta%"
            delta < 0 -> " • +${-delta}%"
            else -> " • 0%"
        }
    } ?: ""

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(PanelBg)
            .border(1.dp, BorderColor, RoundedCornerShape(6.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.stats_device_battery),
                color = TextMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = batteryStatus,
                color = TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
        StatRow(
            label = stringResource(R.string.stats_power_draw),
            value = powerText,
            valueColor = AccentCyan,
            valueWeight = FontWeight.SemiBold
        )
        StatRow(
            label = stringResource(R.string.stats_temp_voltage),
            value = "$tempStr • $voltStr"
        )
        StatRow(
            label = stringResource(R.string.stats_game_session),
            value = String.format(Locale.US, "%dm %02ds%s", mins, secs, drainText)
        )
        StatRow(
            label = stringResource(R.string.stats_heap_memory),
            value = "${snap.memoryUsedMb} MB"
        )
    }
}

@Composable
private fun StatRow(
    label: String,
    value: String,
    valueColor: Color = TextPrimary,
    valueWeight: FontWeight = FontWeight.Normal
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, color = TextMuted, fontSize = 10.sp)
        Text(
            text = value,
            color = valueColor,
            fontSize = 10.sp,
            fontWeight = valueWeight,
            fontFamily = FontFamily.Monospace
        )
    }
}
