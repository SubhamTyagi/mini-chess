package io.github.subhamtyagi.mini.chess.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.subhamtyagi.mini.chess.chess.AppTheme

val LocalAppTheme = staticCompositionLocalOf { AppTheme.MIDNIGHT }

@Composable
fun ChessAnalysisMiniTheme(
    appTheme: AppTheme = AppTheme.MIDNIGHT,
    content: @Composable () -> Unit
) {
    val colorScheme = remember(appTheme) {
        if (appTheme.isDark) {
            darkColorScheme(
                primary = appTheme.accent,
                onPrimary = appTheme.onAccent,
                secondary = appTheme.activeMove,
                background = appTheme.bg,
                onBackground = appTheme.textPrimary,
                surface = appTheme.surface,
                onSurface = appTheme.textPrimary,
                surfaceVariant = appTheme.card,
                onSurfaceVariant = appTheme.textMuted
            )
        } else {
            lightColorScheme(
                primary = appTheme.accent,
                onPrimary = appTheme.onAccent,
                secondary = appTheme.activeMove,
                background = appTheme.bg,
                onBackground = appTheme.textPrimary,
                surface = appTheme.surface,
                onSurface = appTheme.textPrimary,
                surfaceVariant = appTheme.card,
                onSurfaceVariant = appTheme.textMuted
            )
        }
    }

    CompositionLocalProvider(LocalAppTheme provides appTheme) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
