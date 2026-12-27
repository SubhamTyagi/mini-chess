package io.github.subhamtyagi.mini.chess.ui.views

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import io.github.subhamtyagi.mini.chess.chess.CapturedSummary
import io.github.subhamtyagi.mini.chess.chess.OpeningBook
import io.github.subhamtyagi.mini.chess.chess.PgnGameEntry
import io.github.subhamtyagi.mini.chess.chess.engine.MoveQuality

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
    var showBoardExport by remember { mutableStateOf(false) }
    val captured = remember(game.activeNode, treeVersion) { game.capturedSummary() }
    val explorerMoves = remember(game.activeNode, showExplorer) {
        if (showExplorer) OpeningBook.exploreFrom(game.currentPosition) else emptyList()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PanelBg)
            .systemBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            AnalyzerHeader(
                game = game,
                games = games,
                currentGameIndex = currentGameIndex,
                sourceName = sourceName,
                onFlip = game::flipBoard,
                onBack = onBack
            )

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(PanelBg)
            ) {
                val minMoveListHeight =
                    (if (settings.engineEnabled) 180.dp else 150.dp) +
                        (if (game.hasTempMoves) 34.dp else 0.dp)
                val boardSide = minOf(maxWidth, (maxHeight - minMoveListHeight).coerceAtLeast(180.dp))

                Column(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(PanelBg),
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
                            onLongPress = { showBoardExport = true },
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
                        AnalyzerStripControls(
                            game = game,
                            captured = captured,
                            showExplorer = showExplorer,
                            onToggleExplorer = { showExplorer = !showExplorer },
                            onScanGame = onScanGame
                        )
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
                                .background(SurfaceBg)
                        )
                    }
                }
            }

            AnalyzerBottomBar(
                game = game,
                engineEnabled = settings.engineEnabled,
                showGamesPicker = showGamesPicker,
                gameCount = games.size,
                onToggleEngine = onToggleEngine,
                onShowGamesPicker = { onToggleGamesPicker(true) }
            )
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

        AnimatedVisibility(
            visible = showBoardExport,
            enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.94f, animationSpec = tween(180)),
            exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.94f, animationSpec = tween(140))
        ) {
            BoardExportOverlay(
                game = game,
                settings = settings,
                displayedEngineArrow = activeEngineArrow,
                onDismiss = { showBoardExport = false }
            )
        }
    }
}

@Composable
private fun AnalyzerHeader(
    game: AnalysisGame,
    games: List<PgnGameEntry>,
    currentGameIndex: Int,
    sourceName: String?,
    onFlip: () -> Unit,
    onBack: () -> Unit
) {
    val activeEntry = games.getOrNull(currentGameIndex)
    val title = activeEntry?.title
        ?: game.headers["White"]?.let { w -> "$w – ${game.headers["Black"] ?: "?"}" }
        ?: stringResource(R.string.analyzer_title)
    val gameCounterText = if (games.isNotEmpty() && currentGameIndex in games.indices) {
        stringResource(R.string.analyzer_game_counter, currentGameIndex + 1, games.size)
    } else null
    val emptySubtitle = stringResource(R.string.analyzer_empty_subtitle)
    val subtitle = buildString {
        when {
            gameCounterText != null -> {
                append(gameCounterText)
                activeEntry?.subtitle?.takeIf { it.isNotBlank() }?.let {
                    append(" • ")
                    append(it)
                }
            }
            !sourceName.isNullOrBlank() -> append(sourceName)
            else -> append(emptySubtitle)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .background(SurfaceBg)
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
                colorFilter = ColorFilter.tint(TextPrimary),
                modifier = Modifier.size(22.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = TextMuted,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable { onFlip() },
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_flip),
                contentDescription = stringResource(R.string.cd_flip_board),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun AnalyzerStripControls(
    game: AnalysisGame,
    captured: CapturedSummary,
    showExplorer: Boolean,
    onToggleExplorer: () -> Unit,
    onScanGame: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(PanelBg),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OpeningAndCaptureStrip(
            game = game,
            captured = captured,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = stringResource(R.string.analyzer_book),
            color = if (showExplorer) OnAccentColor else AccentCyan,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .padding(start = 4.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(if (showExplorer) AccentCyan else ChipBg)
                .clickable { onToggleExplorer() }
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
            color = if (game.isScanningGame) OnAccentColor else TextPrimary,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(if (game.isScanningGame) AccentCyan else ChipBg)
                .clickable { onScanGame() }
                .padding(horizontal = 6.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun AnalyzerBottomBar(
    game: AnalysisGame,
    engineEnabled: Boolean,
    showGamesPicker: Boolean,
    gameCount: Int,
    onToggleEngine: () -> Unit,
    onShowGamesPicker: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(68.dp)
            .background(PanelBg)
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
            active = engineEnabled,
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
            badge = if (gameCount > 1) "$gameCount" else null,
            onClick = onShowGamesPicker,
            modifier = Modifier
                .weight(0.85f)
                .fillMaxHeight()
        )
    }
}
