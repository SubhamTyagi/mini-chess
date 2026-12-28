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
import io.github.subhamtyagi.mini.chess.chess.PgnParser

private sealed class AnalyzerRow {
    data class CommentBlock(
        val id: String,
        val text: String,
        val depth: Int,
        val closingParens: String = ""
    ) : AnalyzerRow()

    data class MovesLine(
        val id: String,
        val tokens: List<MoveToken>,
        val depth: Int
    ) : AnalyzerRow()
}

private data class MoveToken(
    val node: MoveNode?,
    val label: String,
    val pgnEval: String? = null
)

private fun buildAnnotatedRows(root: MoveNode): List<AnalyzerRow> {
    val rows = mutableListOf<AnalyzerRow>()
    val rootComment = PgnParser.parseCommentAnnotations(root.comment).humanText
    if (rootComment.isNotBlank()) {
        rows.add(AnalyzerRow.CommentBlock("root_c", rootComment, depth = 0))
    }

    var currentMoves = mutableListOf<MoveToken>()
    fun flushMoves(depth: Int, suffix: String) {
        if (currentMoves.isNotEmpty()) {
            val firstId = currentMoves.first().node?.id?.toString() ?: "tok"
            rows.add(AnalyzerRow.MovesLine("ml_${firstId}_$suffix", currentMoves.toList(), depth))
            currentMoves = mutableListOf()
        }
    }

    fun closeLastVariation(altId: Int, depth: Int) {
        if (currentMoves.isNotEmpty()) {
            val last = currentMoves.removeAt(currentMoves.lastIndex)
            currentMoves.add(last.copy(label = "${last.label})"))
            return
        }
        val lastIdx = rows.lastIndex
        val lastRow = rows.getOrNull(lastIdx)
        when (lastRow) {
            is AnalyzerRow.MovesLine -> if (lastRow.tokens.isNotEmpty()) {
                val updated = lastRow.tokens.toMutableList()
                val lastTok = updated.removeAt(updated.lastIndex)
                updated.add(lastTok.copy(label = "${lastTok.label})"))
                rows[lastIdx] = lastRow.copy(tokens = updated)
            } else {
                currentMoves.add(MoveToken(node = null, label = ")"))
                flushMoves(depth = depth, suffix = "close_$altId")
            }
            is AnalyzerRow.CommentBlock -> {
                rows[lastIdx] = lastRow.copy(closingParens = "${lastRow.closingParens})")
            }
            null -> {
                currentMoves.add(MoveToken(node = null, label = ")"))
                flushMoves(depth = depth, suffix = "close_$altId")
            }
        }
    }

    fun walkLine(start: MoveNode, forceNumber: Boolean, depth: Int) {
        var cur = start
        var needNumber = forceNumber
        while (cur.children.isNotEmpty()) {
            val main = cur.children[0]
            val prefix = when {
                main.isWhiteMove -> "${main.moveNumber}."
                needNumber -> "${main.moveNumber}..."
                else -> ""
            }
            val parsedMain = PgnParser.parseCommentAnnotations(main.comment)
            currentMoves.add(
                MoveToken(
                    node = main,
                    label = "$prefix${main.san}${main.nagSymbols}",
                    pgnEval = parsedMain.evalText
                )
            )

            if (parsedMain.humanText.isNotBlank()) {
                flushMoves(depth, "pre_c_${main.id}")
                rows.add(AnalyzerRow.CommentBlock("c_${main.id}", parsedMain.humanText, depth))
                needNumber = true
            } else {
                needNumber = false
            }

            if (cur.children.size > 1) {
                flushMoves(depth, "pre_var_${main.id}")
                val childDepth = depth + 1
                for (i in 1 until cur.children.size) {
                    val alt = cur.children[i]
                    val altPrefix = if (alt.isWhiteMove) "${alt.moveNumber}." else "${alt.moveNumber}..."
                    val parsedAlt = PgnParser.parseCommentAnnotations(alt.comment)
                    currentMoves.add(
                        MoveToken(
                            node = alt,
                            label = "($altPrefix${alt.san}${alt.nagSymbols}",
                            pgnEval = parsedAlt.evalText
                        )
                    )
                    if (parsedAlt.humanText.isNotBlank()) {
                        flushMoves(depth = childDepth, suffix = "alt_c_${alt.id}")
                        rows.add(AnalyzerRow.CommentBlock("c_${alt.id}", parsedAlt.humanText, depth = childDepth))
                    }
                    walkLine(
                        start = alt,
                        forceNumber = parsedAlt.humanText.isNotBlank() || !alt.isWhiteMove,
                        depth = childDepth
                    )
                    closeLastVariation(alt.id, childDepth)
                    flushMoves(depth = childDepth, suffix = "end_alt_${alt.id}")
                }
                needNumber = true
            }
            cur = main
        }
        flushMoves(depth, "end_${cur.id}")
    }

    walkLine(root, forceNumber = true, depth = 0)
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

    LaunchedEffect(activeRowIndex, currentId, game.hasTempMoves) {
        if (game.hasTempMoves) return@LaunchedEffect
        if (game.currentNode.isRoot && rows.isNotEmpty()) {
            listState.animateScrollToItem(0)
        } else if (activeRowIndex >= 0) {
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
    val isVariation = row.depth > 0
    val indentDp = (row.depth.coerceAtMost(4) * 14).dp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = indentDp)
            .clip(RoundedCornerShape(6.dp))
            .background(ChipBg.copy(alpha = 0.6f))
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Text(
            text = if (row.closingParens.isEmpty()) row.text else "${row.text} ${row.closingParens}",
            color = CommentColor,
            fontSize = if (isVariation) 12.sp else 13.sp,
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
    val isVariation = row.depth > 0
    val indentDp = (row.depth.coerceAtMost(4) * 12).dp
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = indentDp),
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
                        isVariation -> TextMuted
                        else -> TextPrimary
                    },
                    fontSize = if (isVariation) 12.sp else 14.sp,
                    fontWeight = if (isAnchor) FontWeight.Bold else FontWeight.Medium
                )
                if (badge != null) {
                    Text(
                        text = badge.symbol,
                        color = if (isActive) Color.White else Color(badge.colorArgb),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                } else if (token.pgnEval != null) {
                    Text(
                        text = token.pgnEval,
                        color = if (isActive) Color.White.copy(alpha = 0.85f) else TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Normal
                    )
                }
            }
        }
    }
}
