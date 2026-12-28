package io.github.subhamtyagi.mini.chess.ui.views

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.subhamtyagi.mini.chess.R
import io.github.subhamtyagi.mini.chess.chess.AnalysisGame
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import io.github.subhamtyagi.mini.chess.chess.engine.EngineHelpers
import io.github.subhamtyagi.mini.chess.chess.engine.EngineState

@Composable
internal fun AnalyzerActionButton(
    iconRes: Int,
    contentDescription: String,
    iconSize: Int,
    enabled: Boolean,
    active: Boolean,
    badge: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) AccentCyan else ChipBg)
            .border(
                width = 1.dp,
                color = if (active) AccentCyan else BorderColor,
                shape = RoundedCornerShape(10.dp)
            )
            .alpha(if (enabled) 1f else 0.35f)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = iconRes),
            contentDescription = contentDescription,
            colorFilter = ColorFilter.tint(if (active) OnAccentColor else TextPrimary),
            modifier = Modifier.size(iconSize.dp)
        )
        if (!badge.isNullOrBlank()) {
            Text(
                text = badge,
                color = if (active) OnAccentColor else AccentCyan,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 3.dp, end = 5.dp)
            )
        }
    }
}

@Composable
internal fun AnalyzerEngineBar(
    game: AnalysisGame,
    settings: BoardSettings
) {
    val lines = game.engineLines
    val topLine = lines.firstOrNull()
    val rawEval = if (topLine != null) EngineHelpers.evalBarFraction(topLine.whiteCp, topLine.whiteMate) else 0.5f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(PanelBg)
    ) {
        if (settings.showEvalBar) {
            AnimatedEvalBar(rawEvalFraction = rawEval, barHeight = 4.dp, durationMs = 250)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            when {
                game.engineState == EngineState.ERROR -> Text(
                    text = game.engineError ?: stringResource(R.string.engine_error),
                    color = ErrorColor,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                game.engineState == EngineState.STARTING -> Text(
                    text = stringResource(R.string.engine_starting_full),
                    color = AccentCyan,
                    fontSize = 11.sp,
                    maxLines = 1
                )
                topLine == null -> Text(
                    text = if (game.gameStatus().isGameOver) game.gameStatus().label else stringResource(R.string.engine_analyzing),
                    color = TextMuted,
                    fontSize = 11.sp,
                    maxLines = 1
                )
                else -> {
                    val isWhiteAdv = (topLine.whiteMate ?: topLine.whiteCp ?: 0) >= 0
                    Text(
                        text = topLine.evalText,
                        color = if (isWhiteAdv) Color.Black else Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (isWhiteAdv) Color(0xFFEEEEEE) else Color(0xFF3E3B37))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                    Text(text = "d${topLine.depth}", color = TextMuted, fontSize = 10.sp)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        lines.forEach { line ->
                            val prefix = if (lines.size > 1) "${line.evalText} " else ""
                            Text(
                                text = "$prefix${line.lineText}",
                                color = if (line.multiPv == 1) TextPrimary else TextMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                                modifier = Modifier.clickable {
                                    line.bestMoveUci?.let { game.playMoveFromUci(it) }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TempMovesStrip(game: AnalysisGame) {
    val tempMoves = game.tempNodes
    val activeIdx = game.tempIndex
    val scrollState = rememberScrollState()
    val activeRequester = remember { BringIntoViewRequester() }

    LaunchedEffect(activeIdx, tempMoves.size) {
        if (activeIdx in tempMoves.indices) {
            activeRequester.bringIntoView()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .background(Color(0xFF2B241A))
            .border(width = 1.dp, color = Color(0xFF4F412C))
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = stringResource(R.string.temp_badge),
            color = WarningColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFF3E311E))
                .padding(horizontal = 5.dp, vertical = 2.dp)
        )

        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(scrollState),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tempMoves.forEachIndexed { idx, node ->
                key(node.id) {
                    val isActive = idx == activeIdx
                    val prefix = when {
                        node.isWhiteMove -> "${node.moveNumber}."
                        idx == 0 -> "${node.moveNumber}..."
                        else -> ""
                    }
                    Text(
                        text = "$prefix${node.san}",
                        color = if (isActive) Color.Black else Color(0xFFFFE0B2),
                        fontSize = 12.sp,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier
                            .then(
                                if (isActive) Modifier.bringIntoViewRequester(activeRequester)
                                else Modifier
                            )
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (isActive) WarningColor else Color.Transparent)
                            .clickable { game.jumpToTempMove(idx) }
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFF3A3123))
                .clickable { game.deleteCurrentTempMove() },
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_undo),
                contentDescription = stringResource(R.string.cd_delete_temp_move),
                colorFilter = ColorFilter.tint(TextPrimary),
                modifier = Modifier.size(16.dp)
            )
        }

        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFF3A3123))
                .clickable { game.clearTempMoves() },
            contentAlignment = Alignment.Center
        ) {
            Text(text = "×", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}
