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
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import io.github.subhamtyagi.mini.chess.chess.MoveNode
import io.github.subhamtyagi.mini.chess.chess.PgnColorPalette
import io.github.subhamtyagi.mini.chess.chess.PgnParser
import io.github.subhamtyagi.mini.chess.chess.engine.MoveEvalResult
import io.github.subhamtyagi.mini.chess.chess.engine.NodeEval
import io.github.subhamtyagi.mini.chess.ui.theme.LocalAppTheme

private data class PgnResolvedColors(
    val surface: Color,
    val commentBg: Color,
    val border: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val comment: Color,
    val activeMoveBg: Color,
    val activeMoveText: Color,
    val accent: Color,
    val onAccent: Color
)

@Composable
private fun resolvePgnColors(palette: PgnColorPalette): PgnResolvedColors {
    val appTheme = LocalAppTheme.current
    return if (palette == PgnColorPalette.AUTO) {
        PgnResolvedColors(
            surface = appTheme.surface,
            commentBg = appTheme.card.copy(alpha = 0.6f),
            border = appTheme.border,
            textPrimary = appTheme.textPrimary,
            textMuted = appTheme.textMuted,
            comment = appTheme.comment,
            activeMoveBg = appTheme.activeMove,
            activeMoveText = Color.White,
            accent = appTheme.accent,
            onAccent = appTheme.onAccent
        )
    } else {
        PgnResolvedColors(
            surface = palette.surface,
            commentBg = palette.commentBg,
            border = palette.border,
            textPrimary = palette.textPrimary,
            textMuted = palette.textMuted,
            comment = palette.comment,
            activeMoveBg = palette.activeMoveBg,
            activeMoveText = palette.activeMoveText,
            accent = palette.accent,
            onAccent = palette.activeMoveText
        )
    }
}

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
    settings: BoardSettings,
    listState: LazyListState,
    loadError: String?,
    hasGames: Boolean,
    onOpenPgnFile: () -> Unit,
    modifier: Modifier = Modifier
) {
    val treeVersion = game.treeVersion
    val fontSizeSp = settings.pgnFontSizeSp
    val colorPalette = settings.pgnColorPalette
    val pgnColors = resolvePgnColors(colorPalette)
    val selectionColors = remember(pgnColors.accent) {
        TextSelectionColors(
            handleColor = pgnColors.accent,
            backgroundColor = pgnColors.accent.copy(alpha = 0.30f)
        )
    }
    val rows = remember(game.rootNode, treeVersion) { buildAnnotatedRows(game.rootNode) }
    val currentId = game.currentNode.id
    val hasTempMoves = game.hasTempMoves
    val nodeEvals = game.nodeEvals
    val onSelectNode = remember(game) { game::jumpToNode }
    val onEvalForNode = remember(game) { game::evalResultFor }
    val activeRowIndex = remember(rows, currentId) {
        rows.indexOfFirst { row ->
            row is AnalyzerRow.MovesLine && row.tokens.any { it.node?.id == currentId }
        }
    }
    val activeRowId = (rows.getOrNull(activeRowIndex) as? AnalyzerRow.MovesLine)?.id

    LaunchedEffect(activeRowIndex, currentId, hasTempMoves) {
        if (hasTempMoves) return@LaunchedEffect
        if (game.currentNode.isRoot && rows.isNotEmpty()) {
            listState.animateScrollToItem(0)
        } else if (activeRowIndex >= 0) {
            listState.animateScrollToItem(activeRowIndex)
        }
    }

    CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
        Column(
            modifier = modifier
                .background(pgnColors.surface)
                .border(width = 1.dp, color = pgnColors.border)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            if (!loadError.isNullOrBlank()) {
                SelectionContainer {
                    Text(
                        text = loadError,
                        color = ErrorColor,
                        fontSize = (fontSizeSp - 2).coerceAtLeast(10).sp,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
            }

            if (rows.isEmpty()) {
                EmptyMoveListState(
                    hasGames = hasGames,
                    fontSizeSp = fontSizeSp,
                    colors = pgnColors,
                    onOpenPgnFile = onOpenPgnFile
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(
                        items = rows,
                        key = { row ->
                            when (row) {
                                is AnalyzerRow.CommentBlock -> row.id
                                is AnalyzerRow.MovesLine -> row.id
                            }
                        },
                        contentType = { row ->
                            when (row) {
                                is AnalyzerRow.CommentBlock -> 0
                                is AnalyzerRow.MovesLine -> 1
                            }
                        }
                    ) { row ->
                        when (row) {
                            is AnalyzerRow.CommentBlock -> CommentRowView(
                                row = row,
                                fontSizeSp = fontSizeSp,
                                colors = pgnColors
                            )
                            is AnalyzerRow.MovesLine -> {
                                val isRowActive = row.id == activeRowId
                                MovesLineRowView(
                                    row = row,
                                    activeNodeId = if (isRowActive) currentId else null,
                                    hasTempMovesInRow = hasTempMoves && isRowActive,
                                    nodeEvals = nodeEvals,
                                    onEvalForNode = onEvalForNode,
                                    onSelectNode = onSelectNode,
                                    fontSizeSp = fontSizeSp,
                                    colors = pgnColors
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyMoveListState(
    hasGames: Boolean,
    fontSizeSp: Int,
    colors: PgnResolvedColors,
    onOpenPgnFile: () -> Unit
) {
    val hintSize = (fontSizeSp - 1).coerceAtLeast(11).sp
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
                color = colors.textMuted,
                fontSize = hintSize,
                fontStyle = FontStyle.Italic
            )
            if (!hasGames) {
                Text(
                    text = stringResource(R.string.analyzer_open_pgn),
                    color = colors.onAccent,
                    fontSize = hintSize,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.accent)
                        .clickable { onOpenPgnFile() }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun CommentRowView(
    row: AnalyzerRow.CommentBlock,
    fontSizeSp: Int,
    colors: PgnResolvedColors
) {
    val isVariation = row.depth > 0
    val indentDp = (row.depth.coerceAtMost(4) * 14).dp
    val commentFontSize = if (isVariation) {
        (fontSizeSp - 2).coerceAtLeast(9)
    } else {
        (fontSizeSp - 1).coerceAtLeast(10)
    }
    SelectionContainer(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = indentDp)
            .clip(RoundedCornerShape(6.dp))
            .background(colors.commentBg)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Text(
            text = if (row.closingParens.isEmpty()) row.text else "${row.text} ${row.closingParens}",
            color = colors.comment,
            fontSize = commentFontSize.sp,
            lineHeight = (commentFontSize + 5).sp,
            fontStyle = FontStyle.Italic
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MovesLineRowView(
    row: AnalyzerRow.MovesLine,
    activeNodeId: Int?,
    hasTempMovesInRow: Boolean,
    nodeEvals: Map<Int, NodeEval>,
    onEvalForNode: (MoveNode) -> MoveEvalResult?,
    onSelectNode: (MoveNode) -> Unit,
    fontSizeSp: Int,
    colors: PgnResolvedColors
) {
    val isVariation = row.depth > 0
    val indentDp = (row.depth.coerceAtMost(4) * 12).dp
    val moveTextSize = if (isVariation) {
        (fontSizeSp - 2).coerceAtLeast(9).sp
    } else {
        fontSizeSp.sp
    }
    val subTextSize = (fontSizeSp - 4).coerceAtLeast(8).sp
    SelectionContainer {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = indentDp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            row.tokens.forEachIndexed { index, token ->
                val node = token.node
                val isAnchor = node != null && activeNodeId != null && node.id == activeNodeId
                val isActive = isAnchor && !hasTempMovesInRow
                val curEval = node?.let { nodeEvals[it.id] }
                val parentEval = node?.parent?.let { nodeEvals[it.id] }
                val evalResult = remember(node?.id, curEval, parentEval) {
                    if (node != null) onEvalForNode(node) else null
                }
                val badge = evalResult?.quality?.takeIf { it.symbol.isNotEmpty() }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (isActive) colors.activeMoveBg else Color.Transparent)
                        .then(
                            if (isAnchor && hasTempMovesInRow) {
                                Modifier.border(1.dp, colors.accent, RoundedCornerShape(4.dp))
                            } else Modifier
                        )
                        .then(
                            if (node != null) Modifier.clickable { onSelectNode(node) } else Modifier
                        )
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = token.label,
                        color = when {
                            isActive -> colors.activeMoveText
                            isAnchor -> colors.accent
                            isVariation -> colors.textMuted
                            else -> colors.textPrimary
                        },
                        fontSize = moveTextSize,
                        fontWeight = if (isAnchor) FontWeight.Bold else FontWeight.Medium
                    )
                    if (badge != null) {
                        DisableSelection {
                            Text(
                                text = badge.symbol,
                                color = if (isActive) colors.activeMoveText else Color(badge.colorArgb),
                                fontSize = subTextSize,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    } else if (token.pgnEval != null) {
                        DisableSelection {
                            Text(
                                text = token.pgnEval,
                                color = if (isActive) colors.activeMoveText.copy(alpha = 0.85f) else colors.textMuted,
                                fontSize = subTextSize,
                                fontWeight = FontWeight.Normal
                            )
                        }
                    }
                }
                if (index < row.tokens.lastIndex) {
                    Text(text = " ", fontSize = 1.sp)
                }
            }
        }
    }
}
