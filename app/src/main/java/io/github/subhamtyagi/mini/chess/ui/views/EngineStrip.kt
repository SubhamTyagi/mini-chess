package io.github.subhamtyagi.mini.chess.ui.views

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.subhamtyagi.mini.chess.R
import io.github.subhamtyagi.mini.chess.chess.AnalysisGame
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import io.github.subhamtyagi.mini.chess.chess.PieceColor
import io.github.subhamtyagi.mini.chess.chess.engine.EngineHelpers
import io.github.subhamtyagi.mini.chess.chess.engine.EngineState
import io.github.subhamtyagi.mini.chess.chess.engine.GameMode

@Composable
internal fun EngineStrip(
    game: AnalysisGame,
    settings: BoardSettings,
    modifier: Modifier = Modifier
) {
    val topLine = game.engineLines.firstOrNull()
    val rawEvalFraction = if (game.gameMode == GameMode.ANALYSIS && topLine != null) {
        EngineHelpers.evalBarFraction(topLine.whiteCp, topLine.whiteMate)
    } else {
        0.5f
    }
    val evalFraction by animateFloatAsState(
        targetValue = rawEvalFraction,
        animationSpec = tween(durationMillis = 260),
        label = "evalBar"
    )

    Column(
        modifier = modifier
            .clipToBounds()
            .background(Color(0xFF181613))
    ) {
        if (game.gameMode == GameMode.ANALYSIS && settings.showEvalBar) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color(0xFF3A3733))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(evalFraction.coerceIn(0.02f, 0.98f))
                        .background(Color(0xFFF0F0F0))
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (game.gameMode == GameMode.PLAY_VS_ENGINE) {
                PlayVsEngineStatusRow(game = game)
            } else {
                AnalysisLinesRow(game = game)
            }
        }
    }
}

@Composable
private fun RowScope.PlayVsEngineStatusRow(game: AnalysisGame) {
    val status = game.gameStatus()
    val isStarting = game.engineState == EngineState.STARTING
    val isEngineThinking = !status.isGameOver &&
        !game.isUserTurn &&
        game.engineState != EngineState.ERROR &&
        !isStarting
    val dotCount = rememberThinkingDots(active = isEngineThinking || isStarting)
    val sideLabel = if (game.currentPosition.sideToMove == PieceColor.WHITE) {
        stringResource(R.string.common_white)
    } else {
        stringResource(R.string.common_black)
    }
    val statusText = when {
        status.isGameOver -> status.label
        isStarting -> stringResource(R.string.engine_starting, ".".repeat(dotCount))
        game.engineState == EngineState.ERROR -> game.engineError ?: stringResource(R.string.engine_error)
        isEngineThinking -> stringResource(R.string.engine_thinking, sideLabel, ".".repeat(dotCount))
        else -> stringResource(R.string.engine_to_move, sideLabel)
    }
    Text(
        text = statusText,
        color = if (game.engineState == EngineState.ERROR || status.isGameOver) ErrorColor else AccentCyan,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f)
    )
    val wClock = game.whiteClockMs
    val bClock = game.blackClockMs
    if (wClock != null && bClock != null) {
        Text(
            text = "W ${EngineHelpers.formatClock(wClock)}",
            color = if (game.currentPosition.sideToMove == PieceColor.WHITE) Color.White else TextMuted,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1
        )
        Text(
            text = "B ${EngineHelpers.formatClock(bClock)}",
            color = if (game.currentPosition.sideToMove == PieceColor.BLACK) Color.White else TextMuted,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1
        )
    }
}

@Composable
private fun RowScope.AnalysisLinesRow(game: AnalysisGame) {
    val lines = game.engineLines
    val topLine = lines.firstOrNull()
    when {
        game.engineState == EngineState.ERROR -> {
            Text(
                text = game.engineError ?: stringResource(R.string.engine_error),
                color = ErrorColor,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        game.engineState == EngineState.STARTING -> {
            Text(
                text = stringResource(R.string.engine_starting_full),
                color = AccentCyan,
                fontSize = 10.sp,
                maxLines = 1
            )
        }
        topLine == null -> {
            val status = game.gameStatus()
            val dots = rememberThinkingDots(active = !status.isGameOver)
            Text(
                text = if (status.isGameOver) {
                    status.label
                } else {
                    stringResource(R.string.engine_analyzing_dots, ".".repeat(dots))
                },
                color = TextMuted,
                fontSize = 10.sp,
                maxLines = 1
            )
        }
        else -> {
            val isWhiteAdv = (topLine.whiteMate ?: topLine.whiteCp ?: 0) >= 0
            Text(
                text = topLine.evalText,
                color = if (isWhiteAdv) Color.Black else Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (isWhiteAdv) Color(0xFFEEEEEE) else Color(0xFF3E3B37))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
            Text(
                text = "d${topLine.depth}",
                color = TextMuted,
                fontSize = 9.sp,
                maxLines = 1
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                lines.forEach { line ->
                    val prefix = if (lines.size > 1) "${line.evalText} " else ""
                    Text(
                        text = "$prefix${line.lineText}",
                        color = if (line.multiPv == 1) TextPrimary else TextMuted,
                        fontSize = 10.sp,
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
