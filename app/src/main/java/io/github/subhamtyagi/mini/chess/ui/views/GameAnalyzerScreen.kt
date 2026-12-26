package io.github.subhamtyagi.mini.chess.ui.views

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.subhamtyagi.mini.chess.R
import io.github.subhamtyagi.mini.chess.chess.AnalysisGame
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import io.github.subhamtyagi.mini.chess.chess.MoveNode
import io.github.subhamtyagi.mini.chess.chess.OpeningBook
import io.github.subhamtyagi.mini.chess.chess.PgnGameEntry
import io.github.subhamtyagi.mini.chess.chess.engine.EngineHelpers
import io.github.subhamtyagi.mini.chess.chess.engine.EngineState
import io.github.subhamtyagi.mini.chess.chess.engine.MoveQuality
import io.github.subhamtyagi.mini.chess.ui.theme.LocalAppTheme

private val AnalyzerBg: Color @Composable get() = LocalAppTheme.current.bg
private val AnalyzerSurface: Color @Composable get() = LocalAppTheme.current.surface
private val AnalyzerCard: Color @Composable get() = LocalAppTheme.current.card
private val AnalyzerBorder: Color @Composable get() = LocalAppTheme.current.border
private val AnalyzerAccent: Color @Composable get() = LocalAppTheme.current.accent
private val AnalyzerOnAccent: Color @Composable get() = LocalAppTheme.current.onAccent
private val AnalyzerActiveMove: Color @Composable get() = LocalAppTheme.current.activeMove
private val AnalyzerText: Color @Composable get() = LocalAppTheme.current.textPrimary
private val AnalyzerMuted: Color @Composable get() = LocalAppTheme.current.textMuted
private val AnalyzerComment: Color @Composable get() = LocalAppTheme.current.comment
private val AnalyzerError = Color(0xFFFF6B6B)

@Composable
fun GameAnalyzerScreen(
    game: AnalysisGame,
    settings: BoardSettings,
    games: List<PgnGameEntry>,
    currentGameIndex: Int,
    sourceName: String?,
    loadError: String?,
    showGamesPicker: Boolean,
    onToggleGamesPicker: (Boolean) -> Unit,
    onOpenPgnFile: () -> Unit,
    onSelectGame: (PgnGameEntry) -> Unit,
    onPastePgn: (String) -> Unit,
    onToggleEngine: () -> Unit,
    onScanGame: () -> Unit = {},
    onBack: () -> Unit
) {
    val treeVersion = game.treeVersion
    val activeEngineArrow = if (settings.engineEnabled && settings.showEngineArrow) game.engineArrow else null
    // Hoist the PGN LazyListState keyed on rootNode so toggling the Temp moves strip or engine bar
    // never resets scroll position; switching to a different game starts cleanly at the top.
    val pgnListState = key(game.rootNode) { rememberLazyListState() }
    var showExplorer by remember { mutableStateOf(false) }
    val captured = remember(game.activeNode, treeVersion) { game.capturedSummary() }
    val explorerMoves = remember(game.activeNode, showExplorer) {
        if (showExplorer) OpeningBook.exploreFrom(game.currentPosition) else emptyList()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AnalyzerBg)
            .systemBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Minimal header showing active game & exit back to mini floating window
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .background(AnalyzerSurface)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_nav_prev),
                        contentDescription = stringResource(R.string.common_back),
                        colorFilter = ColorFilter.tint(AnalyzerText),
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    val activeEntry = games.getOrNull(currentGameIndex)
                    val title = activeEntry?.title
                        ?: game.headers["White"]?.let { w -> "$w – ${game.headers["Black"] ?: "?"}" }
                        ?: stringResource(R.string.analyzer_title)
                    Text(
                        text = title,
                        color = AnalyzerText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val gameCounterText = if (games.isNotEmpty() && currentGameIndex in games.indices) {
                        stringResource(R.string.analyzer_game_counter, currentGameIndex + 1, games.size)
                    } else null
                    val emptySubtitle = stringResource(R.string.analyzer_empty_subtitle)
                    val sub = buildString {
                        if (gameCounterText != null) {
                            append(gameCounterText)
                            activeEntry?.subtitle?.takeIf { it.isNotBlank() }?.let {
                                append(" • ")
                                append(it)
                            }
                        } else if (!sourceName.isNullOrBlank()) {
                            append(sourceName)
                        } else {
                            append(emptySubtitle)
                        }
                    }
                    Text(
                        text = sub,
                        color = AnalyzerMuted,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { game.flipBoard() },
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_flip),
                        contentDescription = stringResource(R.string.cd_flip_board),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Board flush beneath header with zero vertical gap above or below;
            // optional engine bar, temporary exploration moves strip, and annotated PGN move list sit directly underneath.
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(AnalyzerBg)
            ) {
                val minMoveListHeight =
                    (if (settings.engineEnabled) 180.dp else 150.dp) +
                        (if (game.hasTempMoves) 34.dp else 0.dp)
                val boardSide = minOf(maxWidth, (maxHeight - minMoveListHeight).coerceAtLeast(180.dp))

                Column(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(AnalyzerBg),
                        contentAlignment = Alignment.Center
                    ) {
                        ChessBoardView(
                            position = game.currentPosition,
                            isFlipped = game.isFlipped,
                            selectedSquare = game.selectedSquare,
                            legalMoves = game.legalTargets,
                            lastMove = game.lastMove,
                            checkSquare = game.checkSquare(),
                            pendingPromotion = game.pendingPromotion,
                            isEditorMode = false,
                            boardTheme = settings.boardTheme,
                            moveAnimation = settings.moveAnimation,
                            showCoordinates = settings.showCoordinates,
                            highlightLastMove = settings.highlightLastMove,
                            showLegalMoves = settings.showLegalMoves,
                            engineArrow = activeEngineArrow,
                            onSquareTap = game::onSquareTap,
                            onPieceDrop = game::onPieceDrop,
                            onPromotionSelect = game::completePromotion,
                            onPromotionCancel = game::cancelPromotion,
                            modifier = Modifier.size(boardSide)
                        )
                    }

                    key("engine_bar") {
                        AnimatedVisibility(
                            visible = settings.engineEnabled,
                            enter = fadeIn(tween(180)) + expandVertically(tween(180)),
                            exit = fadeOut(tween(140)) + shrinkVertically(tween(140))
                        ) {
                            AnalyzerEngineBar(game = game, settings = settings)
                        }
                    }

                    key("opening_capture_strip") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(AnalyzerBg),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OpeningAndCaptureStrip(
                                game = game,
                                captured = captured,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = stringResource(R.string.analyzer_book),
                                color = if (showExplorer) AnalyzerOnAccent else AnalyzerAccent,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .padding(start = 4.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(if (showExplorer) AnalyzerAccent else AnalyzerCard)
                                    .clickable { showExplorer = !showExplorer }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                            val scanLabel = when {
                                game.isScanningGame -> {
                                    val p = game.scanProgress
                                    if (p != null) "${p.first}/${p.second}" else stringResource(R.string.common_stop)
                                }
                                else -> stringResource(R.string.common_scan)
                            }
                            Text(
                                text = scanLabel,
                                color = if (game.isScanningGame) AnalyzerOnAccent else AnalyzerText,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .padding(horizontal = 4.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(if (game.isScanningGame) AnalyzerAccent else AnalyzerCard)
                                    .clickable { onScanGame() }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }
                    }

                    key("move_eval_banner") {
                        val activeEval = remember(game.activeNode, game.nodeEvals) {
                            game.evalResultFor(game.activeNode)
                        }
                        AnimatedVisibility(
                            visible = activeEval != null && game.activeNode.move != null &&
                                activeEval.quality != MoveQuality.GOOD,
                            enter = fadeIn(tween(150)) + expandVertically(tween(150)),
                            exit = fadeOut(tween(120)) + shrinkVertically(tween(120))
                        ) {
                            if (activeEval != null) {
                                MoveEvalDetailBanner(
                                    moveSan = game.activeNode.san,
                                    eval = activeEval,
                                    onPlayBest = { uci -> game.playMoveFromUci(uci) }
                                )
                            }
                        }
                    }

                    key("opening_explorer_panel") {
                        AnimatedVisibility(
                            visible = showExplorer,
                            enter = fadeIn(tween(180)) + expandVertically(tween(180)),
                            exit = fadeOut(tween(140)) + shrinkVertically(tween(140))
                        ) {
                            OpeningExplorerPanel(
                                explorerMoves = explorerMoves,
                                onPlayMove = { uci -> game.playMoveFromUci(uci) },
                                onClose = { showExplorer = false }
                            )
                        }
                    }

                    key("temp_moves_strip") {
                        AnimatedVisibility(
                            visible = game.hasTempMoves,
                            enter = fadeIn(tween(180)) + expandVertically(tween(180)),
                            exit = fadeOut(tween(140)) + shrinkVertically(tween(140))
                        ) {
                            TempMovesStrip(game = game)
                        }
                    }

                    key("pgn_move_list") {
                        AnnotatedMoveListPanel(
                            game = game,
                            treeVersion = treeVersion,
                            listState = pgnListState,
                            loadError = loadError,
                            hasGames = games.isNotEmpty(),
                            onOpenPgnFile = onOpenPgnFile,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .background(AnalyzerSurface)
                        )
                    }
                }
            }

            // Bottom control bar: BIG Backward & Next buttons + Engine Analysis + Games list
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .background(AnalyzerBg)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnalyzerActionButton(
                    iconRes = R.drawable.ic_nav_prev,
                    contentDescription = stringResource(R.string.cd_nav_prev),
                    iconSize = 34,
                    enabled = game.canGoBack,
                    active = false,
                    onClick = game::goBack,
                    modifier = Modifier
                        .weight(1.4f)
                        .fillMaxHeight()
                )

                AnalyzerActionButton(
                    iconRes = R.drawable.ic_nav_next,
                    contentDescription = stringResource(R.string.cd_nav_next),
                    iconSize = 34,
                    enabled = game.canGoForward,
                    active = false,
                    onClick = game::goForward,
                    modifier = Modifier
                        .weight(1.4f)
                        .fillMaxHeight()
                )

                AnalyzerActionButton(
                    iconRes = R.drawable.ic_engine,
                    contentDescription = stringResource(R.string.cd_toggle_engine),
                    iconSize = 24,
                    enabled = true,
                    active = settings.engineEnabled,
                    onClick = onToggleEngine,
                    modifier = Modifier
                        .weight(0.85f)
                        .fillMaxHeight()
                )

                AnalyzerActionButton(
                    iconRes = R.drawable.ic_games_list,
                    contentDescription = stringResource(R.string.cd_show_games),
                    iconSize = 24,
                    enabled = true,
                    active = showGamesPicker,
                    badge = if (games.size > 1) "${games.size}" else null,
                    onClick = { onToggleGamesPicker(true) },
                    modifier = Modifier
                        .weight(0.85f)
                        .fillMaxHeight()
                )
            }
        }

        AnimatedVisibility(
            visible = showGamesPicker,
            enter = fadeIn(tween(200)) + scaleIn(initialScale = 0.95f, animationSpec = tween(200)),
            exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.95f, animationSpec = tween(150))
        ) {
            GamesPickerOverlay(
                games = games,
                currentGameIndex = currentGameIndex,
                sourceName = sourceName,
                onOpenPgnFile = onOpenPgnFile,
                onPastePgn = onPastePgn,
                onSelectGame = { entry ->
                    onSelectGame(entry)
                    onToggleGamesPicker(false)
                },
                onDismiss = { onToggleGamesPicker(false) }
            )
        }
    }
}

@Composable
private fun AnalyzerActionButton(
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
            .background(if (active) AnalyzerAccent else AnalyzerCard)
            .border(
                width = 1.dp,
                color = if (active) AnalyzerAccent else AnalyzerBorder,
                shape = RoundedCornerShape(10.dp)
            )
            .alpha(if (enabled) 1f else 0.35f)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = iconRes),
            contentDescription = contentDescription,
            colorFilter = ColorFilter.tint(if (active) AnalyzerOnAccent else AnalyzerText),
            modifier = Modifier.size(iconSize.dp)
        )
        if (!badge.isNullOrBlank()) {
            Text(
                text = badge,
                color = if (active) AnalyzerOnAccent else AnalyzerAccent,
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
private fun AnalyzerEngineBar(
    game: AnalysisGame,
    settings: BoardSettings
) {
    val lines = game.engineLines
    val topLine = lines.firstOrNull()
    val rawEval = if (topLine != null) EngineHelpers.evalBarFraction(topLine.whiteCp, topLine.whiteMate) else 0.5f
    val evalFraction by animateFloatAsState(
        targetValue = rawEval,
        animationSpec = tween(durationMillis = 250),
        label = "analyzerEval"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(AnalyzerBg)
    ) {
        if (settings.showEvalBar) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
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
                .height(26.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            when {
                game.engineState == EngineState.ERROR -> Text(
                    text = game.engineError ?: stringResource(R.string.engine_error),
                    color = AnalyzerError,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                game.engineState == EngineState.STARTING -> Text(
                    text = stringResource(R.string.engine_starting_full),
                    color = AnalyzerAccent,
                    fontSize = 11.sp,
                    maxLines = 1
                )
                topLine == null -> Text(
                    text = if (game.gameStatus().isGameOver) game.gameStatus().label else stringResource(R.string.engine_analyzing),
                    color = AnalyzerMuted,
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
                    Text(
                        text = "d${topLine.depth}",
                        color = AnalyzerMuted,
                        fontSize = 10.sp
                    )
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
                                color = if (line.multiPv == 1) AnalyzerText else AnalyzerMuted,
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

@Composable
private fun TempMovesStrip(game: AnalysisGame) {
    val tempMoves = game.tempNodes
    val activeIdx = game.tempIndex
    val rowState = rememberLazyListState()

    LaunchedEffect(activeIdx, tempMoves.size) {
        val target = if (activeIdx in tempMoves.indices) activeIdx else tempMoves.lastIndex
        if (target >= 0) {
            rowState.animateScrollToItem(target)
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
            color = Color(0xFFFFB74D),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFF3E311E))
                .padding(horizontal = 5.dp, vertical = 2.dp)
        )

        LazyRow(
            state = rowState,
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            itemsIndexed(items = tempMoves, key = { _, node -> node.id }) { idx, node ->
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
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (isActive) Color(0xFFFFB74D) else Color.Transparent)
                        .clickable { game.jumpToTempMove(idx) }
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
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
                colorFilter = ColorFilter.tint(AnalyzerText),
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
            Text(
                text = "×",
                color = AnalyzerText,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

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
private fun AnnotatedMoveListPanel(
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
            when (row) {
                is AnalyzerRow.MovesLine -> row.tokens.any { it.node?.id == currentId }
                is AnalyzerRow.CommentBlock -> false
            }
        }
    }

    LaunchedEffect(activeRowIndex) {
        if (activeRowIndex >= 0 && !game.hasTempMoves) {
            listState.animateScrollToItem(activeRowIndex)
        }
    }

    Column(
        modifier = modifier
            .border(width = 1.dp, color = AnalyzerBorder)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        if (!loadError.isNullOrBlank()) {
            Text(
                text = loadError,
                color = AnalyzerError,
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }

        if (rows.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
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
                        color = AnalyzerMuted,
                        fontSize = 13.sp,
                        fontStyle = FontStyle.Italic
                    )
                    if (!hasGames) {
                        Text(
                            text = stringResource(R.string.analyzer_open_pgn),
                            color = AnalyzerOnAccent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(AnalyzerAccent)
                                .clickable { onOpenPgnFile() }
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
            }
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
                        is AnalyzerRow.CommentBlock -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = if (row.isVariation) 16.dp else 0.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(AnalyzerCard.copy(alpha = 0.6f))
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = row.text,
                                    color = AnalyzerComment,
                                    fontSize = if (row.isVariation) 12.sp else 13.sp,
                                    lineHeight = 18.sp,
                                    fontStyle = FontStyle.Italic
                                )
                            }
                        }
                        is AnalyzerRow.MovesLine -> {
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
                                            .background(if (isActive) AnalyzerActiveMove else Color.Transparent)
                                            .then(
                                                if (isAnchor && game.hasTempMoves) {
                                                    Modifier.border(
                                                        width = 1.dp,
                                                        color = AnalyzerAccent,
                                                        shape = RoundedCornerShape(4.dp)
                                                    )
                                                } else {
                                                    Modifier
                                                }
                                            )
                                            .then(
                                                if (node != null) {
                                                    Modifier.clickable { game.jumpToNode(node) }
                                                } else {
                                                    Modifier
                                                }
                                            )
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = token.label,
                                            color = when {
                                                isActive -> Color.White
                                                isAnchor -> AnalyzerAccent
                                                row.isVariation -> AnalyzerMuted
                                                else -> AnalyzerText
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
                    }
                }
            }
        }
    }
}

@Composable
private fun GamesPickerOverlay(
    games: List<PgnGameEntry>,
    currentGameIndex: Int,
    sourceName: String?,
    onOpenPgnFile: () -> Unit,
    onPastePgn: (String) -> Unit,
    onSelectGame: (PgnGameEntry) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var pasteFeedback by remember { mutableStateOf<String?>(null) }

    val filteredGames = remember(games, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) games
        else games.filter {
            it.title.lowercase().contains(q) || it.subtitle.lowercase().contains(q)
        }
    }

    val scrimColor = if (LocalAppTheme.current.isDark) Color(0xE6100F0D) else Color(0xCCECE8DF)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scrimColor)
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .background(AnalyzerSurface)
                .border(1.dp, AnalyzerAccent, RoundedCornerShape(10.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (games.isEmpty()) {
                            stringResource(R.string.analyzer_load_games_title)
                        } else {
                            stringResource(R.string.analyzer_games_count, games.size)
                        },
                        color = AnalyzerText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (!sourceName.isNullOrBlank()) {
                        Text(
                            text = sourceName,
                            color = AnalyzerMuted,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.common_close),
                    color = AnalyzerText,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(AnalyzerCard)
                        .clickable { onDismiss() }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.analyzer_open_pgn),
                    color = AnalyzerOnAccent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(AnalyzerAccent)
                        .clickable { onOpenPgnFile() }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                )
                Text(
                    text = stringResource(R.string.analyzer_paste_pgn),
                    color = AnalyzerText,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(AnalyzerCard)
                        .clickable {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val text = cm?.primaryClip?.takeIf { it.itemCount > 0 }
                                ?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                            if (text.isNullOrBlank()) {
                                pasteFeedback = context.getString(R.string.import_clipboard_empty)
                            } else {
                                pasteFeedback = null
                                onPastePgn(text)
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }

            pasteFeedback?.let {
                Text(text = it, color = AnalyzerError, fontSize = 11.sp)
            }

            if (games.size > 5) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(AnalyzerBg)
                        .border(1.dp, AnalyzerCard, RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = stringResource(R.string.analyzer_search_hint),
                            color = AnalyzerMuted,
                            fontSize = 12.sp
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = AnalyzerText,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.SansSerif
                        ),
                        cursorBrush = SolidColor(AnalyzerAccent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (filteredGames.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (games.isEmpty()) {
                            stringResource(R.string.analyzer_no_pgn_loaded)
                        } else {
                            stringResource(R.string.analyzer_no_matching_games)
                        },
                        color = AnalyzerMuted,
                        fontSize = 12.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    items(items = filteredGames, key = { it.index }) { entry ->
                        val isCurrent = entry.index == currentGameIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isCurrent) Color(0xFF1B3A42) else AnalyzerBg)
                                .border(
                                    width = 1.dp,
                                    color = if (isCurrent) AnalyzerAccent else Color.Transparent,
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .clickable { onSelectGame(entry) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${entry.index + 1}.",
                                color = if (isCurrent) AnalyzerAccent else AnalyzerMuted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(30.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.title,
                                    color = if (isCurrent) Color.White else AnalyzerText,
                                    fontSize = 13.sp,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (entry.subtitle.isNotBlank()) {
                                    Text(
                                        text = entry.subtitle,
                                        color = AnalyzerMuted,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (entry.hasComments) {
                                Text(
                                    text = stringResource(R.string.analyzer_notes_badge),
                                    color = AnalyzerComment,
                                    fontSize = 9.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFF1E2630))
                                        .padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
