package io.github.subhamtyagi.mini.chess.ui.views

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.subhamtyagi.mini.chess.R
import io.github.subhamtyagi.mini.chess.chess.AppTheme
import io.github.subhamtyagi.mini.chess.chess.ArrowColor
import io.github.subhamtyagi.mini.chess.chess.ArrowColorMode
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import io.github.subhamtyagi.mini.chess.chess.BoardTheme
import io.github.subhamtyagi.mini.chess.chess.MoveAnimationType
import io.github.subhamtyagi.mini.chess.chess.engine.EngineHelpers
import io.github.subhamtyagi.mini.chess.chess.engine.EngineStrengthMode
import io.github.subhamtyagi.mini.chess.chess.engine.PlaySideChoice
import io.github.subhamtyagi.mini.chess.chess.engine.PlayTimeControlMode

@Composable
internal fun PlaySetupOverlay(
    settings: BoardSettings,
    onStart: (PlaySideChoice, Boolean) -> Unit,
    onCancel: () -> Unit
) {
    var sideChoice by remember { mutableStateOf(PlaySideChoice.WHITE) }
    var fromCurrent by remember { mutableStateOf(false) }

    ModalOverlayCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.play_vs_stockfish),
                color = TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            ToolbarChip(label = stringResource(R.string.common_cancel), active = false, onClick = onCancel)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(text = stringResource(R.string.play_your_side), color = TextMuted, fontSize = 10.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PlaySideChoice.entries.forEach { choice ->
                    ToolbarChip(
                        label = choice.label,
                        active = sideChoice == choice,
                        onClick = { sideChoice = choice }
                    )
                }
            }

            Text(text = stringResource(R.string.play_strength_mode), color = TextMuted, fontSize = 10.sp)
            EngineStrengthSelector(settings = settings)

            Text(text = stringResource(R.string.play_time_control), color = TextMuted, fontSize = 10.sp)
            PlayTimeControlSelector(settings = settings)

            Text(text = stringResource(R.string.play_threads_hash), color = TextMuted, fontSize = 10.sp)
            EngineResourceSelectors(settings = settings)

            Text(text = stringResource(R.string.play_start_from), color = TextMuted, fontSize = 10.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ToolbarChip(
                    label = stringResource(R.string.play_new_game),
                    active = !fromCurrent,
                    onClick = { fromCurrent = false }
                )
                ToolbarChip(
                    label = stringResource(R.string.play_current_position),
                    active = fromCurrent,
                    onClick = { fromCurrent = true }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            ToolbarChip(
                label = stringResource(R.string.play_start_game),
                active = true,
                onClick = { onStart(sideChoice, fromCurrent) }
            )
        }
    }
}

@Composable
internal fun SettingsOverlay(
    settings: BoardSettings,
    hasAnnotations: Boolean,
    onClearAnnotations: () -> Unit,
    onOpenPlaySetup: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalOverlayCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.settings_title),
                color = TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            ToolbarChip(label = stringResource(R.string.common_done), active = true, onClick = onDismiss)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AppThemePicker(settings = settings)
            BoardThemePicker(settings = settings)

            SettingToggleRow(
                label = stringResource(R.string.settings_show_coords),
                checked = settings.showCoordinates,
                onCheckedChange = settings::updateShowCoordinates
            )
            SettingToggleRow(
                label = stringResource(R.string.settings_show_move_list),
                checked = settings.showMoveList,
                onCheckedChange = settings::updateShowMoveList
            )
            SettingToggleRow(
                label = stringResource(R.string.settings_highlight_last_move),
                checked = settings.highlightLastMove,
                onCheckedChange = settings::updateHighlightLastMove
            )
            SettingToggleRow(
                label = stringResource(R.string.settings_show_legal_dots),
                checked = settings.showLegalMoves,
                onCheckedChange = settings::updateShowLegalMoves
            )
            SettingToggleRow(
                label = stringResource(R.string.settings_show_turn_indicator),
                checked = settings.showTurnIndicator,
                onCheckedChange = settings::updateShowTurnIndicator
            )

            OpacitySliderRow(
                label = stringResource(R.string.settings_window_opacity),
                value = settings.windowOpacity,
                valueRange = 0.35f..1f,
                onValueChange = settings::updateWindowOpacity
            )
            OpacitySliderRow(
                label = stringResource(R.string.settings_bubble_opacity),
                value = settings.bubbleOpacity,
                valueRange = 0.25f..1f,
                onValueChange = settings::updateBubbleOpacity
            )

            Text(
                text = stringResource(R.string.settings_move_animation),
                color = TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                MoveAnimationType.entries.forEach { anim ->
                    ToolbarChip(
                        label = anim.displayName,
                        active = settings.moveAnimation == anim,
                        onClick = { settings.updateMoveAnimation(anim) }
                    )
                }
            }

            ArrowColorSelector(
                settings = settings,
                hasAnnotations = hasAnnotations,
                onClearAnnotations = onClearAnnotations
            )

            EngineSettingsSection(
                settings = settings,
                onOpenPlaySetup = onOpenPlaySetup
            )
        }
    }
}

@Composable
private fun AppThemePicker(settings: BoardSettings) {
    Text(
        text = stringResource(R.string.settings_app_theme),
        color = TextMuted,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        AppTheme.entries.forEach { theme ->
            ThemeSwatchChip(
                label = theme.displayName,
                firstColor = theme.surface,
                secondColor = theme.accent,
                selected = settings.appTheme == theme,
                unselectedBorder = BorderColor,
                onClick = { settings.updateAppTheme(theme) }
            )
        }
    }
}

@Composable
private fun BoardThemePicker(settings: BoardSettings) {
    Text(
        text = stringResource(R.string.settings_board_theme),
        color = TextMuted,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        BoardTheme.entries.forEach { theme ->
            ThemeSwatchChip(
                label = theme.displayName,
                firstColor = theme.lightSquare,
                secondColor = theme.darkSquare,
                selected = settings.boardTheme == theme,
                unselectedBorder = ChipBg,
                onClick = { settings.updateTheme(theme) }
            )
        }
    }
}

@Composable
private fun ThemeSwatchChip(
    label: String,
    firstColor: Color,
    secondColor: Color,
    selected: Boolean,
    unselectedBorder: Color,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) ChipBg else PanelBg)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) AccentCyan else unselectedBorder,
                shape = RoundedCornerShape(6.dp)
            )
            .clickable { onClick() }
            .padding(6.dp)
    ) {
        Row {
            Box(modifier = Modifier.size(14.dp).background(firstColor))
            Box(modifier = Modifier.size(14.dp).background(secondColor))
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            color = if (selected) AccentCyan else TextPrimary,
            fontSize = 9.sp
        )
    }
}

@Composable
private fun OpacitySliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, color = TextPrimary, fontSize = 11.sp)
            Text(
                text = "${(value * 100).toInt()}%",
                color = AccentCyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = AccentCyan,
                activeTrackColor = AccentCyan,
                inactiveTrackColor = ChipBg
            ),
            modifier = Modifier.height(26.dp)
        )
    }
}

@Composable
private fun ArrowColorSelector(
    settings: BoardSettings,
    hasAnnotations: Boolean,
    onClearAnnotations: () -> Unit
) {
    Text(
        text = stringResource(R.string.settings_arrow_color),
        color = TextMuted,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArrowColorMode.entries.forEach { mode ->
            val selected = settings.arrowColorMode == mode
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (selected) ChipBg else PanelBg)
                    .border(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) AccentCyan else ChipBg,
                        shape = RoundedCornerShape(4.dp)
                    )
                    .clickable { settings.updateArrowColorMode(mode) }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                if (mode != ArrowColorMode.AUTO) {
                    val swatch = when (mode) {
                        ArrowColorMode.GREEN -> ArrowColor.GREEN
                        ArrowColorMode.RED -> ArrowColor.RED
                        ArrowColorMode.BLUE -> ArrowColor.BLUE
                        ArrowColorMode.ORANGE -> ArrowColor.ORANGE
                        ArrowColorMode.AUTO -> ArrowColor.GREEN
                    }
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color(swatch.argb))
                    )
                }
                Text(
                    text = mode.label,
                    color = if (selected) AccentCyan else TextPrimary,
                    fontSize = 10.sp
                )
            }
        }
        if (hasAnnotations) {
            ToolbarChip(
                label = stringResource(R.string.common_clear),
                active = false,
                onClick = onClearAnnotations
            )
        }
    }
}

@Composable
private fun EngineSettingsSection(
    settings: BoardSettings,
    onOpenPlaySetup: () -> Unit
) {
    Spacer(modifier = Modifier.height(2.dp))
    Text(
        text = stringResource(R.string.settings_engine_section),
        color = AccentCyan,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold
    )
    ToolbarChip(
        label = stringResource(R.string.play_vs_stockfish),
        active = true,
        onClick = onOpenPlaySetup
    )
    SettingToggleRow(
        label = stringResource(R.string.settings_live_analysis),
        checked = settings.engineEnabled,
        onCheckedChange = settings::updateEngineEnabled
    )
    SettingToggleRow(
        label = stringResource(R.string.settings_show_eval_bar),
        checked = settings.showEvalBar,
        onCheckedChange = settings::updateShowEvalBar
    )
    SettingToggleRow(
        label = stringResource(R.string.settings_show_best_arrow),
        checked = settings.showEngineArrow,
        onCheckedChange = settings::updateShowEngineArrow
    )
    SettingToggleRow(
        label = stringResource(R.string.settings_show_engine_lines),
        checked = settings.showEngineLines,
        onCheckedChange = settings::updateShowEngineLines
    )

    Text(text = stringResource(R.string.settings_analysis_depth), color = TextMuted, fontSize = 10.sp)
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        EngineHelpers.ANALYSIS_DEPTH_OPTIONS.forEach { depth ->
            ToolbarChip(
                label = EngineHelpers.depthLabel(depth),
                active = settings.engineDepth == depth,
                onClick = { settings.updateEngineDepth(depth) }
            )
        }
    }

    Text(text = stringResource(R.string.settings_multipv), color = TextMuted, fontSize = 10.sp)
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        EngineHelpers.MULTIPV_OPTIONS.forEach { pv ->
            ToolbarChip(
                label = "$pv",
                active = settings.engineMultiPv == pv,
                onClick = { settings.updateEngineMultiPv(pv) }
            )
        }
    }

    Text(text = stringResource(R.string.play_threads_hash), color = TextMuted, fontSize = 10.sp)
    EngineResourceSelectors(settings = settings)

    Text(text = stringResource(R.string.settings_play_strength), color = TextMuted, fontSize = 10.sp)
    EngineStrengthSelector(settings = settings)

    Text(text = stringResource(R.string.settings_play_time_control), color = TextMuted, fontSize = 10.sp)
    PlayTimeControlSelector(settings = settings)
}

@Composable
private fun EngineStrengthSelector(settings: BoardSettings) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            EngineStrengthMode.entries.forEach { mode ->
                ToolbarChip(
                    label = mode.label,
                    active = settings.engineStrengthMode == mode,
                    onClick = { settings.updateEngineStrengthMode(mode) }
                )
            }
        }
        when (settings.engineStrengthMode) {
            EngineStrengthMode.ELO -> Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                EngineHelpers.ELO_OPTIONS.forEach { elo ->
                    ToolbarChip(
                        label = "$elo",
                        active = settings.engineElo == elo,
                        onClick = { settings.updateEngineElo(elo) }
                    )
                }
            }
            EngineStrengthMode.SKILL -> Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                EngineHelpers.SKILL_OPTIONS.forEach { skill ->
                    ToolbarChip(
                        label = "S$skill",
                        active = settings.engineSkillLevel == skill,
                        onClick = { settings.updateEngineSkillLevel(skill) }
                    )
                }
            }
            EngineStrengthMode.MAX -> Unit
        }
    }
}

@Composable
private fun PlayTimeControlSelector(settings: BoardSettings) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            PlayTimeControlMode.entries.forEach { mode ->
                ToolbarChip(
                    label = mode.label,
                    active = settings.playTimeControlMode == mode,
                    onClick = { settings.updatePlayTimeControlMode(mode) }
                )
            }
        }
        when (settings.playTimeControlMode) {
            PlayTimeControlMode.MOVE_TIME -> Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                EngineHelpers.MOVE_TIME_OPTIONS.forEach { ms ->
                    ToolbarChip(
                        label = EngineHelpers.moveTimeLabel(ms),
                        active = settings.engineMoveTimeMs == ms,
                        onClick = { settings.updateEngineMoveTimeMs(ms) }
                    )
                }
            }
            PlayTimeControlMode.DEPTH -> Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                EngineHelpers.PLAY_DEPTH_OPTIONS.forEach { d ->
                    ToolbarChip(
                        label = "d$d",
                        active = settings.enginePlayDepth == d,
                        onClick = { settings.updateEnginePlayDepth(d) }
                    )
                }
            }
            PlayTimeControlMode.CLOCK -> Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                EngineHelpers.CLOCK_PRESETS.forEachIndexed { idx, preset ->
                    ToolbarChip(
                        label = preset.label,
                        active = settings.engineClockPresetIndex == idx,
                        onClick = { settings.updateEngineClockPresetIndex(idx) }
                    )
                }
            }
        }
    }
}

@Composable
private fun EngineResourceSelectors(settings: BoardSettings) {
    val threadOptions = remember { EngineHelpers.availableThreadOptions() }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = stringResource(R.string.engine_threads_label), color = TextMuted, fontSize = 9.sp)
            threadOptions.forEach { t ->
                ToolbarChip(
                    label = "$t",
                    active = settings.engineThreads == t,
                    onClick = { settings.updateEngineThreads(t) }
                )
            }
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = stringResource(R.string.engine_hash_label), color = TextMuted, fontSize = 9.sp)
            EngineHelpers.HASH_OPTIONS.forEach { h ->
                ToolbarChip(
                    label = "${h}M",
                    active = settings.engineHashMb == h,
                    onClick = { settings.updateEngineHashMb(h) }
                )
            }
        }
    }
}
