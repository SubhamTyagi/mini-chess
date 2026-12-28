package io.github.subhamtyagi.mini.chess.ui.views

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.subhamtyagi.mini.chess.R
import io.github.subhamtyagi.mini.chess.chess.AnalysisGame
import io.github.subhamtyagi.mini.chess.chess.GameStatus
import io.github.subhamtyagi.mini.chess.chess.MoveNode
import io.github.subhamtyagi.mini.chess.chess.PgnParser
import io.github.subhamtyagi.mini.chess.chess.engine.MoveEvalResult
import io.github.subhamtyagi.mini.chess.chess.engine.NodeEval
import io.github.subhamtyagi.mini.chess.ui.theme.LocalAppTheme

private data class MoveListColors(
    val textPrimary: Color,
    val textMuted: Color,
    val comment: Color,
    val activeMoveBg: Color
)

@Composable
private fun rememberMoveListColors(): MoveListColors {
    val theme = LocalAppTheme.current
    return remember(theme) {
        MoveListColors(
            textPrimary = theme.textPrimary,
            textMuted = theme.textMuted,
            comment = theme.comment,
            activeMoveBg = theme.activeMove
        )
    }
}

private sealed class DisplayToken {
    abstract val key: String

    data class MoveToken(
        val node: MoveNode,
        val label: String,
        val isVariation: Boolean
    ) : DisplayToken() {
        override val key: String get() = "m_${node.id}"
    }

    data class TextToken(
        override val key: String,
        val text: String,
        val isVariation: Boolean,
        val isComment: Boolean = false
    ) : DisplayToken()
}

@Composable
internal fun MoveListPanel(
    game: AnalysisGame,
    treeVersion: Int,
    materialAdvantage: Int,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val colors = rememberMoveListColors()
    val onSelectMove = remember(game) { game::jumpToNode }
    val current = game.currentNode
    val canPromote = current.parent?.let { it.children.indexOf(current) > 0 } == true
    val canDelete = !current.isRoot
    val tokens = remember(game.rootNode, treeVersion) { buildMoveTokens(game.rootNode) }
    val activeIndex = remember(tokens, current.id) {
        tokens.indexOfFirst { it is DisplayToken.MoveToken && it.node.id == current.id }
    }

    LaunchedEffect(activeIndex, tokens.size) {
        if (activeIndex >= 0) {
            listState.animateScrollToItem(activeIndex)
        }
    }

    Row(
        modifier = modifier
            .clipToBounds()
            .background(SurfaceBg)
            .padding(start = 4.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LazyRow(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (tokens.isEmpty()) {
                item(key = "empty", contentType = -1) {
                    Text(
                        text = stringResource(R.string.moves_placeholder),
                        color = colors.textMuted,
                        fontSize = 10.sp,
                        maxLines = 1,
                        fontStyle = FontStyle.Italic
                    )
                }
            } else {
                items(
                    items = tokens,
                    key = { it.key },
                    contentType = { token -> if (token is DisplayToken.MoveToken) 0 else 1 }
                ) { token ->
                    CompactMoveTokenView(
                        token = token,
                        isActive = token is DisplayToken.MoveToken && token.node.id == current.id,
                        colors = colors,
                        onSelectMove = onSelectMove
                    )
                }
            }
        }

        if (materialAdvantage != 0) {
            Text(
                text = formatMaterialAdvantage(materialAdvantage),
                color = if (materialAdvantage > 0) Color.White else TextMuted,
                fontSize = 10.sp,
                maxLines = 1,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        if (canPromote) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .clickable { game.promoteVariation(current) }
                    .padding(horizontal = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_promote),
                    contentDescription = stringResource(R.string.cd_promote_variation),
                    colorFilter = ColorFilter.tint(AccentCyan),
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        if (canDelete) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .clickable { game.deleteFromNode(current) }
                    .padding(horizontal = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_undo),
                    contentDescription = stringResource(R.string.cd_undo_move),
                    colorFilter = ColorFilter.tint(ErrorColor),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun CompactMoveTokenView(
    token: DisplayToken,
    isActive: Boolean,
    colors: MoveListColors,
    onSelectMove: (MoveNode) -> Unit
) {
    when (token) {
        is DisplayToken.TextToken -> Text(
            text = token.text,
            color = if (token.isComment) colors.comment else colors.textMuted,
            fontSize = if (token.isVariation) 10.sp else 11.sp,
            maxLines = 1,
            fontStyle = if (token.isComment) FontStyle.Italic else FontStyle.Normal
        )
        is DisplayToken.MoveToken -> Text(
            text = token.label,
            color = when {
                isActive -> Color.White
                token.isVariation -> colors.textMuted
                else -> colors.textPrimary
            },
            fontSize = if (token.isVariation) 10.sp else 11.sp,
            maxLines = 1,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier
                .clip(RoundedCornerShape(3.dp))
                .background(if (isActive) colors.activeMoveBg else Color.Transparent)
                .clickable { onSelectMove(token.node) }
                .padding(horizontal = 4.dp, vertical = 2.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun FullScreenMoveListPanel(
    game: AnalysisGame,
    treeVersion: Int,
    materialAdvantage: Int,
    onScanGame: () -> Unit,
    modifier: Modifier = Modifier
) {
    val current = game.currentNode
    val canPromote = current.parent?.let { it.children.indexOf(current) > 0 } == true
    val canDelete = !current.isRoot
    val status = game.gameStatus()
    val colors = rememberMoveListColors()
    val nodeEvals = game.nodeEvals
    val onSelectMove = remember(game) { game::jumpToNode }
    val onEvalForNode = remember(game) { game::evalResultFor }
    val tokens = remember(game.rootNode, treeVersion) { buildMoveTokens(game.rootNode) }
    val scrollState = rememberScrollState()
    val activeBringIntoView = remember { BringIntoViewRequester() }

    LaunchedEffect(current.id, tokens.size) {
        if (tokens.isEmpty()) return@LaunchedEffect
        if (current.isRoot) {
            scrollState.animateScrollTo(0)
        } else {
            activeBringIntoView.bringIntoView()
        }
    }

    Column(
        modifier = modifier
            .clipToBounds()
            .background(SurfaceBg)
            .border(width = 1.dp, color = BorderColor)
    ) {
        FullScreenMoveListHeader(
            status = status,
            isScanningGame = game.isScanningGame,
            scanProgress = game.scanProgress,
            materialAdvantage = materialAdvantage,
            canPromote = canPromote,
            canDelete = canDelete,
            onScanGame = onScanGame,
            onPromote = { game.promoteVariation(current) },
            onDelete = { game.deleteFromNode(current) }
        )

        if (tokens.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.moves_empty_fullscreen),
                    color = TextMuted,
                    fontSize = 13.sp,
                    fontStyle = FontStyle.Italic
                )
            }
        } else {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                tokens.forEach { token ->
                    FullScreenMoveTokenView(
                        token = token,
                        isActive = token is DisplayToken.MoveToken && token.node.id == current.id,
                        nodeEvals = nodeEvals,
                        colors = colors,
                        onEvalForNode = onEvalForNode,
                        onSelectMove = onSelectMove,
                        activeBringIntoView = activeBringIntoView
                    )
                }
            }
        }
    }
}

@Composable
private fun FullScreenMoveListHeader(
    status: GameStatus,
    isScanningGame: Boolean,
    scanProgress: Pair<Int, Int>?,
    materialAdvantage: Int,
    canPromote: Boolean,
    canDelete: Boolean,
    onScanGame: () -> Unit,
    onPromote: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .background(PanelBg)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.moves_header),
            color = TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
        if (status != GameStatus.ONGOING) {
            Text(
                text = status.label,
                color = if (status == GameStatus.CHECK) Color(0xFFFF7A45) else AccentCyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        val scanLabel = when {
            isScanningGame && scanProgress != null ->
                stringResource(R.string.stop_with_progress, scanProgress.first, scanProgress.second)
            isScanningGame -> stringResource(R.string.common_stop)
            else -> stringResource(R.string.common_scan)
        }
        Text(
            text = scanLabel,
            color = if (isScanningGame) OnAccentColor else AccentCyan,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(if (isScanningGame) AccentCyan else ChipBg)
                .clickable { onScanGame() }
                .padding(horizontal = 7.dp, vertical = 3.dp)
        )
        if (materialAdvantage != 0) {
            Text(
                text = formatMaterialAdvantage(materialAdvantage),
                color = if (materialAdvantage > 0) Color.White else TextMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(ChipBg)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        if (canPromote) {
            HeaderIconAction(
                iconRes = R.drawable.ic_promote,
                contentDescription = stringResource(R.string.cd_promote_variation),
                tint = AccentCyan,
                onClick = onPromote
            )
        }
        if (canDelete) {
            HeaderIconAction(
                iconRes = R.drawable.ic_undo,
                contentDescription = stringResource(R.string.cd_undo_move),
                tint = ErrorColor,
                onClick = onDelete
            )
        }
    }
}

@Composable
private fun HeaderIconAction(
    iconRes: Int,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(ChipBg)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = iconRes),
            contentDescription = contentDescription,
            colorFilter = ColorFilter.tint(tint),
            modifier = Modifier.size(18.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FullScreenMoveTokenView(
    token: DisplayToken,
    isActive: Boolean,
    nodeEvals: Map<Int, NodeEval>,
    colors: MoveListColors,
    onEvalForNode: (MoveNode) -> MoveEvalResult?,
    onSelectMove: (MoveNode) -> Unit,
    activeBringIntoView: BringIntoViewRequester
) {
    when (token) {
        is DisplayToken.TextToken -> Text(
            text = token.text,
            color = if (token.isComment) colors.comment else colors.textMuted,
            fontSize = if (token.isComment) 12.sp else 13.sp,
            fontStyle = if (token.isComment) FontStyle.Italic else FontStyle.Normal,
            modifier = Modifier.padding(vertical = 3.dp)
        )
        is DisplayToken.MoveToken -> {
            val curEval = nodeEvals[token.node.id]
            val parentEval = token.node.parent?.let { nodeEvals[it.id] }
            val evalResult = remember(token.node.id, curEval, parentEval) {
                onEvalForNode(token.node)
            }
            val badge = evalResult?.quality?.takeIf { it.symbol.isNotEmpty() }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .then(
                        if (isActive) Modifier.bringIntoViewRequester(activeBringIntoView)
                        else Modifier
                    )
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (isActive) colors.activeMoveBg else Color.Transparent)
                    .clickable { onSelectMove(token.node) }
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Text(
                    text = token.label,
                    color = when {
                        isActive -> Color.White
                        token.isVariation -> colors.textMuted
                        else -> colors.textPrimary
                    },
                    fontSize = if (token.isVariation) 12.sp else 14.sp,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium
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

private fun formatMaterialAdvantage(advantage: Int): String =
    if (advantage > 0) "+$advantage" else "$advantage"

private fun buildMoveTokens(root: MoveNode): List<DisplayToken> {
    val out = mutableListOf<DisplayToken>()
    val rootDisplay = formatInlineComment(root.comment)
    if (rootDisplay != null) {
        out.add(DisplayToken.TextToken("tc_root", "{$rootDisplay}", isVariation = false, isComment = true))
    }
    appendLineTokens(root, forceNumber = true, isVariation = false, out = out)
    return out
}

private fun formatInlineComment(rawComment: String): String? {
    if (rawComment.isBlank()) return null
    val parsed = PgnParser.parseCommentAnnotations(rawComment)
    return parsed.humanText.ifBlank { parsed.evalText }
}

private fun appendLineTokens(
    start: MoveNode,
    forceNumber: Boolean,
    isVariation: Boolean,
    out: MutableList<DisplayToken>
) {
    var cur = start
    var needNumber = forceNumber

    while (cur.children.isNotEmpty()) {
        val main = cur.children[0]
        val prefix = when {
            main.isWhiteMove -> "${main.moveNumber}."
            needNumber -> "${main.moveNumber}..."
            else -> ""
        }
        out.add(DisplayToken.MoveToken(main, "$prefix${main.san}${main.nagSymbols}", isVariation))

        val mainDisplay = formatInlineComment(main.comment)
        if (mainDisplay != null) {
            out.add(DisplayToken.TextToken("tc_${main.id}", "{$mainDisplay}", isVariation, isComment = true))
        }

        if (cur.children.size > 1) {
            for (i in 1 until cur.children.size) {
                val alt = cur.children[i]
                out.add(DisplayToken.TextToken("tvo_${alt.id}", "(", isVariation = true))
                val altPrefix = if (alt.isWhiteMove) "${alt.moveNumber}." else "${alt.moveNumber}..."
                out.add(
                    DisplayToken.MoveToken(
                        node = alt,
                        label = "$altPrefix${alt.san}${alt.nagSymbols}",
                        isVariation = true
                    )
                )
                val altDisplay = formatInlineComment(alt.comment)
                if (altDisplay != null) {
                    out.add(DisplayToken.TextToken("tca_${alt.id}", "{$altDisplay}", isVariation = true, isComment = true))
                }
                appendLineTokens(alt, forceNumber = altDisplay != null || !alt.isWhiteMove, isVariation = true, out = out)
                out.add(DisplayToken.TextToken("tvc_${alt.id}", ")", isVariation = true))
            }
            needNumber = true
        } else {
            needNumber = mainDisplay != null && main.isWhiteMove
        }

        cur = main
    }
}
