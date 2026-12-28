package io.github.subhamtyagi.mini.chess.ui.views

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.subhamtyagi.mini.chess.R
import io.github.subhamtyagi.mini.chess.chess.AnalysisGame
import io.github.subhamtyagi.mini.chess.chess.CapturedSummary
import io.github.subhamtyagi.mini.chess.chess.ExplorerMove
import io.github.subhamtyagi.mini.chess.chess.OpeningBook
import io.github.subhamtyagi.mini.chess.chess.Piece
import io.github.subhamtyagi.mini.chess.chess.PieceColor
import io.github.subhamtyagi.mini.chess.chess.PieceType
import io.github.subhamtyagi.mini.chess.chess.engine.MoveEvalResult
import io.github.subhamtyagi.mini.chess.ui.theme.LocalAppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Compact strip showing the recognized offline ECO opening name on the left and
 * Staunton captured piece icons (+ material balance) on the right.
 */
@Composable
fun OpeningAndCaptureStrip(
    game: AnalysisGame,
    captured: CapturedSummary,
    modifier: Modifier = Modifier
) {
    val theme = LocalAppTheme.current
    val bookReady by produceState(initialValue = OpeningBook.isReady) {
        if (!value) {
            withContext(Dispatchers.Default) {
                OpeningBook.warmUp()
            }
            value = true
        }
    }
    val opening = remember(game.activeNode, bookReady) {
        if (bookReady) OpeningBook.findOpeningIfReady(game.activeNode) else null
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(26.dp)
            .background(theme.bg)
            .border(width = 0.5.dp, color = theme.border)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (opening != null) {
            Text(
                text = opening.eco,
                color = theme.onAccent,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(3.dp))
                    .background(theme.accent)
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
            Text(
                text = opening.name,
                color = theme.textPrimary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        } else {
            Text(
                text = stringResource(
                    if (game.activeNode.isRoot) R.string.opening_starting_position else R.string.opening_out_of_book
                ),
                color = theme.textMuted,
                fontSize = 10.sp,
                fontStyle = FontStyle.Italic,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
        }

        CapturedPiecesRow(
            captured = captured,
            textColor = theme.textMuted,
            accentColor = theme.textPrimary
        )
    }
}

private fun pieceSortRank(type: PieceType): Int = when (type) {
    PieceType.QUEEN -> 0
    PieceType.ROOK -> 1
    PieceType.BISHOP -> 2
    PieceType.KNIGHT -> 3
    PieceType.PAWN -> 4
    PieceType.KING -> 5
}

@Composable
fun CapturedPiecesRow(
    captured: CapturedSummary,
    textColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val blackTakenByWhite = remember(captured.whiteCaptured) {
        captured.whiteCaptured.sortedBy(::pieceSortRank)
    }
    val whiteTakenByBlack = remember(captured.blackCaptured) {
        captured.blackCaptured.sortedBy(::pieceSortRank)
    }

    if (blackTakenByWhite.isEmpty() && whiteTakenByBlack.isEmpty()) return

    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (blackTakenByWhite.isNotEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy((-3).dp)
            ) {
                blackTakenByWhite.forEach { type ->
                    Image(
                        painter = painterResource(id = pieceDrawableRes(Piece(PieceColor.BLACK, type))),
                        contentDescription = null,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            if (captured.materialAdvantage > 0) {
                Text(
                    text = "+${captured.materialAdvantage}",
                    color = accentColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 2.dp, end = 4.dp)
                )
            }
        }
        if (whiteTakenByBlack.isNotEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy((-3).dp)
            ) {
                whiteTakenByBlack.forEach { type ->
                    Image(
                        painter = painterResource(id = pieceDrawableRes(Piece(PieceColor.WHITE, type))),
                        contentDescription = null,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            if (captured.materialAdvantage < 0) {
                Text(
                    text = "+${-captured.materialAdvantage}",
                    color = textColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 2.dp)
                )
            }
        }
    }
}

/**
 * Interactive banner displayed when the active move has a Stockfish evaluation badge.
 * Lets users inspect the move quality, centipawn loss, and play the engine's best alternative.
 */
@Composable
fun MoveEvalDetailBanner(
    moveSan: String,
    eval: MoveEvalResult,
    onPlayBest: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalAppTheme.current
    val badgeColor = Color(eval.quality.colorArgb)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(30.dp)
            .background(badgeColor.copy(alpha = 0.14f))
            .border(width = 0.5.dp, color = badgeColor.copy(alpha = 0.55f))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (eval.quality.symbol.isNotEmpty()) {
            Text(
                text = eval.quality.symbol,
                color = Color.Black,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(3.dp))
                    .background(badgeColor)
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }
        Text(
            text = "$moveSan • ${eval.quality.label} (${eval.evalText})",
            color = theme.textPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        val bestSan = eval.bestMoveSan
        val bestUci = eval.bestMoveUci
        if (bestSan != null && bestUci != null) {
            Text(
                text = stringResource(R.string.eval_best_move, bestSan),
                color = theme.onAccent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(theme.accent)
                    .clickable { onPlayBest(bestUci) }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

/**
 * Offline ECO Opening Explorer listing candidate book continuations from the current position.
 */
@Composable
fun OpeningExplorerPanel(
    explorerMoves: List<ExplorerMove>,
    onPlayMove: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalAppTheme.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(theme.surface)
            .border(width = 1.dp, color = theme.border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .background(theme.bg)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.opening_explorer_title),
                color = theme.accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = stringResource(R.string.common_close),
                color = theme.textMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable { onClose() }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        if (explorerMoves.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.opening_explorer_empty),
                    color = theme.textMuted,
                    fontSize = 11.sp,
                    fontStyle = FontStyle.Italic
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(116.dp)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                items(items = explorerMoves, key = { it.uci }, contentType = { 0 }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(theme.card.copy(alpha = 0.65f))
                            .clickable { onPlayMove(item.uci) }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = item.san,
                            color = theme.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(42.dp)
                        )
                        Box(
                            modifier = Modifier
                                .width(54.dp)
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(theme.border)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(item.fraction.coerceIn(0.08f, 1f))
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(theme.accent)
                            )
                        }
                        Text(
                            text = stringResource(
                                if (item.lineCount == 1) R.string.opening_line_singular else R.string.opening_line_plural,
                                item.lineCount
                            ),
                            color = theme.textMuted,
                            fontSize = 9.sp,
                            modifier = Modifier.width(44.dp)
                        )
                        Text(
                            text = item.topOpening.name,
                            color = theme.textMuted,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
