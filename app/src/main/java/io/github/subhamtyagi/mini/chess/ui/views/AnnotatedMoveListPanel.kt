package io.github.subhamtyagi.mini.chess.ui.views

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.subhamtyagi.mini.chess.R
import io.github.subhamtyagi.mini.chess.chess.AnalysisGame
import io.github.subhamtyagi.mini.chess.chess.MoveNode

private sealed class AnalyzerRow {
    data class CommentBlock(val id: String, val text: String, val isVariation: Boolean) : AnalyzerRow()
    data class MovesLine(val id: String, val tokens: List<MoveToken>, val isVariation: Boolean) : AnalyzerRow()
}

private data class MoveToken(
    val node: MoveNode?,
    val label: String
)

private fun buildAnnotatedRows(root: MoveNode): List<AnalyzerRow> {
    val rows = mutableListOf<AnalyzerRow>()
    if (root.comment.isNotBlank()) {
        rows.add(AnalyzerRow.CommentBlock("root_c", root.comment, isVariation = false))
    }

    var currentMoves = mutableListOf<MoveToken>()
    fun flushMoves(isVariation: Boolean, suffix: String) {
        if (currentMoves.isNotEmpty()) {
            val firstId = currentMoves.first().node?.id?.toString() ?: "tok"
            rows.add(AnalyzerRow.MovesLine("ml_${firstId}_$suffix", currentMoves.toList(), isVariation))
            currentMoves = mutableListOf()
        }
    }

    fun closeLastVariation(altId: Int) {
        if (currentMoves.isNotEmpty()) {
            val last = currentMoves.removeAt(currentMoves.lastIndex)
            currentMoves.add(last.copy(label = "${last.label})"))
            return
        }
        val lastIdx = rows.lastIndex
        val lastRow = rows.getOrNull(lastIdx)
        if (lastRow is AnalyzerRow.MovesLine && lastRow.tokens.isNotEmpty()) {
            val updated = lastRow.tokens.toMutableList()
            val lastTok = updated.removeAt(updated.lastIndex)
            updated.add(lastTok.copy(label = "${lastTok.label})"))
            rows[lastIdx] = lastRow.copy(tokens = updated)
        } else {
            currentMoves.add(MoveToken(node = null, label = ")"))
            flushMoves(isVariation = true, suffix = "close_$altId")
        }
    }

    fun walkLine(start: MoveNode, forceNumber: Boolean, isVariation: Boolean) {
        var cur = start
        var needNumber = forceNumber
        while (cur.children.isNotEmpty()) {
            val main = cur.children[0]
            val prefix = when {
                main.isWhiteMove -> "${main.moveNumber}."
                needNumber -> "${main.moveNumber}..."
                else -> ""
            }
            currentMoves.add(MoveToken(main, "$prefix${main.san}${main.nagSymbols}"))

            if (main.comment.isNotBlank()) {
                flushMoves(isVariation, "pre_c_${main.id}")
                rows.add(AnalyzerRow.CommentBlock("c_${main.id}", main.comment, isVariation))
                needNumber = true
            } else {
                needNumber = false
            }

            if (cur.children.size > 1) {
                flushMoves(isVariation, "pre_var_${main.id}")
                for (i in 1 until cur.children.size) {
                    val alt = cur.children[i]
                    val altPrefix = if (alt.isWhiteMove) "${alt.moveNumber}." else "${alt.moveNumber}..."
                    currentMoves.add(MoveToken(alt, "($altPrefix${alt.san}${alt.nagSymbols}"))
                    if (alt.comment.isNotBlank()) {
                        flushMoves(isVariation = true, suffix = "alt_c_${alt.id}")
                        rows.add(AnalyzerRow.CommentBlock("c_${alt.id}", alt.comment, isVariation = true))
                    }
                    walkLine(alt, forceNumber = !alt.isWhiteMove, isVariation = true)
                    closeLastVariation(alt.id)
                    flushMoves(isVariation = true, suffix = "end_alt_${alt.id}")
                }
                needNumber = true
            }
            cur = main
        }
        flushMoves(isVariation, "end_${cur.id}")
    }

    walkLine(root, forceNumber = true, isVariation = false)
    return rows
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AnnotatedMoveListPanel(
    game: AnalysisGame,
    treeVersion: Int,
    listState: LazyListState,
    loadError: String?,
    hasGames: Boolean,
    onOpenPgnFile: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rows = remember(game.rootNode, treeVersion) { buildAnnotatedRows(game.rootNode) }
    val currentId = game.currentNode.id
    val activeRowIndex = remember(rows, currentId) {
        rows.indexOfFirst { row ->
            row is AnalyzerRow.MovesLine && row.tokens.any { it.node?.id == currentId }
        }
    }

    LaunchedEffect(activeRowIndex) {
        if (activeRowIndex >= 0 && !game.hasTempMoves) {
            listState.animateScrollToItem(activeRowIndex)
        }
    }

    Column(
        modifier = modifier
            .border(width = 1.dp, color = BorderColor)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        if (!loadError.isNullOrBlank()) {
            Text(
                text = loadError,
                color = ErrorColor,
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }

        if (rows.isEmpty()) {
            EmptyMoveListState(hasGames = hasGames, onOpenPgnFile = onOpenPgnFile)
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(items = rows, key = { row ->
                    when (row) {
                        is AnalyzerRow.CommentBlock -> row.id
                        is AnalyzerRow.MovesLine -> row.id
                    }
                }) { row ->
                    when (row) {
                        is AnalyzerRow.CommentBlock -> CommentRowView(row = row)
                        is AnalyzerRow.MovesLine -> MovesLineRowView(
                            row = row,
                            game = game,
                            currentId = currentId
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyMoveListState(
    hasGames: Boolean,
    onOpenPgnFile: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (hasGames) {
                    stringResource(R.string.analyzer_no_moves)
                } else {
                    stringResource(R.string.analyzer_import_hint)
                },
                color = TextMuted,
                fontSize = 13.sp,
                fontStyle = FontStyle.Italic
            )
            if (!hasGames) {
                Text(
                    text = stringResource(R.string.analyzer_open_pgn),
                    color = OnAccentColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(AccentCyan)
                        .clickable { onOpenPgnFile() }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun CommentRowView(row: AnalyzerRow.CommentBlock) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (row.isVariation) 16.dp else 0.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(ChipBg.copy(alpha = 0.6f))
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Text(
            text = row.text,
            color = CommentColor,
            fontSize = if (row.isVariation) 12.sp else 13.sp,
            lineHeight = 18.sp,
            fontStyle = FontStyle.Italic
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MovesLineRowView(
    row: AnalyzerRow.MovesLine,
    game: AnalysisGame,
    currentId: Int
) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (row.isVariation) 14.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for (token in row.tokens) {
            val node = token.node
            val isAnchor = node != null && node.id == currentId
            val isActive = isAnchor && !game.hasTempMoves
            val evalResult = remember(node?.id, game.nodeEvals) {
                if (node != null) game.evalResultFor(node) else null
            }
            val badge = evalResult?.quality?.takeIf { it.symbol.isNotEmpty() }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (isActive) ActiveMoveBg else Color.Transparent)
                    .then(
                        if (isAnchor && game.hasTempMoves) {
                            Modifier.border(1.dp, AccentCyan, RoundedCornerShape(4.dp))
                        } else Modifier
                    )
                    .then(
                        if (node != null) Modifier.clickable { game.jumpToNode(node) } else Modifier
                    )
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(
                    text = token.label,
                    color = when {
                        isActive -> Color.White
                        isAnchor -> AccentCyan
                        row.isVariation -> TextMuted
                        else -> TextPrimary
                    },
                    fontSize = if (row.isVariation) 12.sp else 14.sp,
                    fontWeight = if (isAnchor) FontWeight.Bold else FontWeight.Medium
                )
                if (badge != null) {
                    Text(
                        text = badge.symbol,
                        color = if (isActive) Color.White else Color(badge.colorArgb),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}
