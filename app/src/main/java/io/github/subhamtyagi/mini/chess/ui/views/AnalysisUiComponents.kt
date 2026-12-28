package io.github.subhamtyagi.mini.chess.ui.views

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.subhamtyagi.mini.chess.ui.theme.LocalAppTheme
import kotlinx.coroutines.delay

internal val PanelBg: Color @Composable get() = LocalAppTheme.current.bg
internal val SurfaceBg: Color @Composable get() = LocalAppTheme.current.surface
internal val ChipBg: Color @Composable get() = LocalAppTheme.current.card
internal val BorderColor: Color @Composable get() = LocalAppTheme.current.border
internal val AccentCyan: Color @Composable get() = LocalAppTheme.current.accent
internal val OnAccentColor: Color @Composable get() = LocalAppTheme.current.onAccent
internal val ActiveMoveBg: Color @Composable get() = LocalAppTheme.current.activeMove
internal val TextPrimary: Color @Composable get() = LocalAppTheme.current.textPrimary
internal val TextMuted: Color @Composable get() = LocalAppTheme.current.textMuted
internal val CommentColor: Color @Composable get() = LocalAppTheme.current.comment
internal val ModalScrimColor: Color
    @Composable get() = if (LocalAppTheme.current.isDark) Color(0xE6141311) else Color(0xCCECE8DF)
internal val ErrorColor = Color(0xFFFF6B6B)
internal val SuccessColor = Color(0xFF69DB7C)
internal val WarningColor = Color(0xFFFFB74D)

@Composable
internal fun ToolbarChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Text(
        text = label,
        color = if (active) OnAccentColor else TextPrimary,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (active) AccentCyan else ChipBg)
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}

@Composable
internal fun SettingToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(PanelBg)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = TextPrimary,
            fontSize = 11.sp
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = AccentCyan
            ),
            modifier = Modifier.height(24.dp)
        )
    }
}

@Composable
internal fun ModalOverlayCard(
    outerPadding: Dp = 8.dp,
    innerPadding: Dp = 10.dp,
    cornerRadius: Dp = 8.dp,
    spacing: Dp = 6.dp,
    scrimColor: Color = ModalScrimColor,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scrimColor)
            .padding(outerPadding),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(cornerRadius))
                .background(SurfaceBg)
                .border(1.dp, AccentCyan, RoundedCornerShape(cornerRadius))
                .padding(innerPadding),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content
        )
    }
}

@Composable
internal fun AnimatedEvalBar(
    rawEvalFraction: Float,
    barHeight: Dp,
    durationMs: Int = 250
) {
    val evalFractionState = animateFloatAsState(
        targetValue = rawEvalFraction,
        animationSpec = tween(durationMillis = durationMs),
        label = "evalBar"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(barHeight)
            .background(Color(0xFF3A3733))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0f, 0.5f)
                    scaleX = evalFractionState.value.coerceIn(0.02f, 0.98f)
                }
                .background(Color(0xFFF0F0F0))
        )
    }
}

@Composable
internal fun rememberThinkingDots(active: Boolean): Int {
    var dotCount by remember { mutableIntStateOf(1) }
    LaunchedEffect(active) {
        if (!active) {
            dotCount = 1
            return@LaunchedEffect
        }
        while (true) {
            delay(400L)
            dotCount = if (dotCount >= 3) 1 else dotCount + 1
        }
    }
    return dotCount
}

internal fun readClipboard(context: Context): String? {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = try {
        if (!cm.hasPrimaryClip()) return null
        cm.primaryClip
    } catch (_: SecurityException) {
        null
    } ?: return null
    if (clip.itemCount <= 0) return null
    val item = clip.getItemAt(0) ?: return null
    val raw = item.text ?: item.coerceToText(context)
    return raw?.toString()?.trim()?.takeIf { it.isNotEmpty() }
}

internal fun writeClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

@Composable
internal inline fun KeyedSideEffect(
    key1: Any?,
    crossinline effect: () -> Unit
) {
    val token = remember(key1) { Any() }
    val committed = remember { arrayOfNulls<Any>(1) }
    SideEffect {
        if (committed[0] !== token) {
            committed[0] = token
            effect()
        }
    }
}

@Composable
internal inline fun KeyedSideEffect(
    key1: Any?,
    key2: Any?,
    crossinline effect: () -> Unit
) {
    val token = remember(key1, key2) { Any() }
    val committed = remember { arrayOfNulls<Any>(1) }
    SideEffect {
        if (committed[0] !== token) {
            committed[0] = token
            effect()
        }
    }
}

@Composable
internal inline fun KeyedSideEffect(
    key1: Any?,
    key2: Any?,
    key3: Any?,
    crossinline effect: () -> Unit
) {
    val token = remember(key1, key2, key3) { Any() }
    val committed = remember { arrayOfNulls<Any>(1) }
    SideEffect {
        if (committed[0] !== token) {
            committed[0] = token
            effect()
        }
    }
}

@Composable
internal inline fun KeyedSideEffect(
    vararg keys: Any?,
    crossinline effect: () -> Unit
) {
    val token = remember(*keys) { Any() }
    val committed = remember { arrayOfNulls<Any>(1) }
    SideEffect {
        if (committed[0] !== token) {
            committed[0] = token
            effect()
        }
    }
}
