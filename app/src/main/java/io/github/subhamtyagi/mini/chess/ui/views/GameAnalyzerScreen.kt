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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.subhamtyagi.mini.chess.R
import io.github.subhamtyagi.mini.chess.chess.AnalysisGame
import io.github.subhamtyagi.mini.chess.chess.AppTheme
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import io.github.subhamtyagi.mini.chess.chess.CapturedSummary
import io.github.subhamtyagi.mini.chess.chess.ExplorerMove
import io.github.subhamtyagi.mini.chess.chess.OpeningBook
import io.github.subhamtyagi.mini.chess.chess.PgnColorPalette
import io.github.subhamtyagi.mini.chess.chess.PgnGameEntry
import io.github.subhamtyagi.mini.chess.chess.engine.MoveQuality
import io.github.subhamtyagi.mini.chess.ui.theme.LocalAppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    // Hoist the PGN LazyListState keyed on rootNode so toggling the Temp moves strip or engine bar
    // never resets scroll position; switching to a different game starts cleanly at the top.
    val pgnListState = key(game.rootNode) { rememberLazyListState() }
    var showExplorer by remember { mutableStateOf(false) }
    var showBoardExport by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PanelBg)
            .systemBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            AnalyzerHeader(
                game = game,
                settings = settings,
                games = games,
                currentGameIndex = currentGameIndex,
                sourceName = sourceName,
                onFlip = game::flipBoard,
                onBack = onBack
            )

            AnalyzerBodyLayout(
                engineEnabled = settings.engineEnabled,
                hasTempMoves = game.hasTempMoves,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(PanelBg)
            ) {
                AnalyzerBoardSection(
                    game = game,
                    settings = settings,
                    onLongPress = { showBoardExport = true },
                    modifier = Modifier.layoutId("board")
                )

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
                    AnalyzerCaptureStripSection(
                        game = game,
                        showExplorer = showExplorer,
                        onToggleExplorer = { showExplorer = !showExplorer },
                        onScanGame = onScanGame
                    )
                }

                key("move_eval_banner") {
                    MoveEvalBannerSection(game = game)
                }

                key("opening_explorer_panel") {
                    ExplorerPanelSection(
                        game = game,
                        showExplorer = showExplorer,
                        onClose = { showExplorer = false }
                    )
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
                        settings = settings,
                        listState = pgnListState,
                        loadError = loadError,
                        hasGames = games.isNotEmpty(),
                        onOpenPgnFile = onOpenPgnFile,
                        modifier = Modifier.layoutId("movelist")
                    )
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
            val activeEngineArrow = if (settings.engineEnabled && settings.showEngineArrow) game.engineArrow else null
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
private fun AnalyzerBodyLayout(
    engineEnabled: Boolean,
    hasTempMoves: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Layout(modifier = modifier, content = content) { measurables, constraints ->
        val minMoveListPx = (if (engineEnabled) 180.dp else 150.dp).roundToPx() +
            (if (hasTempMoves) 34.dp.roundToPx() else 0)
        val minBoardPx = 180.dp.roundToPx().coerceAtMost(constraints.maxHeight)
        val boardSidePx = minOf(
            constraints.maxWidth,
            (constraints.maxHeight - minMoveListPx).coerceAtLeast(minBoardPx)
        ).coerceAtMost(constraints.maxHeight).coerceAtLeast(0)

        var boardMeasurable: Measurable? = null
        var moveListMeasurable: Measurable? = null
        val middleMeasurables = ArrayList<Measurable>(measurables.size)
        for (measurable in measurables) {
            when (measurable.layoutId) {
                "board" -> boardMeasurable = measurable
                "movelist" -> moveListMeasurable = measurable
                else -> middleMeasurables.add(measurable)
            }
        }

        val boardPlaceable = boardMeasurable?.measure(Constraints.fixed(boardSidePx, boardSidePx))
        var usedHeight = boardPlaceable?.height ?: 0
        val middlePlaceables = ArrayList<Placeable>(middleMeasurables.size)
        for (measurable in middleMeasurables) {
            val avail = (constraints.maxHeight - usedHeight).coerceAtLeast(0)
            val placeable = measurable.measure(
                constraints.copy(
                    minWidth = constraints.maxWidth,
                    maxWidth = constraints.maxWidth,
                    minHeight = 0,
                    maxHeight = avail
                )
            )
            middlePlaceables.add(placeable)
            usedHeight += placeable.height
        }
        val moveListHeight = (constraints.maxHeight - usedHeight).coerceAtLeast(0)
        val moveListPlaceable = moveListMeasurable?.measure(
            Constraints.fixed(constraints.maxWidth, moveListHeight)
        )

        layout(constraints.maxWidth, constraints.maxHeight) {
            var y = 0
            if (boardPlaceable != null) {
                boardPlaceable.place((constraints.maxWidth - boardPlaceable.width) / 2, y)
                y += boardPlaceable.height
            }
            for (placeable in middlePlaceables) {
                placeable.place(0, y)
                y += placeable.height
            }
            moveListPlaceable?.place(0, y)
        }
    }
}

@Composable
private fun AnalyzerBoardSection(
    game: AnalysisGame,
    settings: BoardSettings,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val position = game.currentPosition
    val checkSquare = remember(position) { game.checkSquare() }
    val activeEngineArrow = if (settings.engineEnabled && settings.showEngineArrow) game.engineArrow else null
    ChessBoardView(
        position = position,
        isFlipped = game.isFlipped,
        selectedSquare = game.selectedSquare,
        legalMoves = game.legalTargets,
        lastMove = game.lastMove,
        checkSquare = checkSquare,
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
        onLongPress = onLongPress,
        modifier = modifier
    )
}

@Composable
private fun AnalyzerCaptureStripSection(
    game: AnalysisGame,
    showExplorer: Boolean,
    onToggleExplorer: () -> Unit,
    onScanGame: () -> Unit
) {
    val captured = remember(game.activeNode, game.treeVersion) { game.capturedSummary() }
    AnalyzerStripControls(
        game = game,
        captured = captured,
        showExplorer = showExplorer,
        onToggleExplorer = onToggleExplorer,
        onScanGame = onScanGame
    )
}

@Composable
private fun MoveEvalBannerSection(game: AnalysisGame) {
    val activeNode = game.activeNode
    val curEval = game.nodeEvals[activeNode.id]
    val parentEval = activeNode.parent?.let { game.nodeEvals[it.id] }
    val activeEval = remember(activeNode.id, curEval, parentEval) {
        game.evalResultFor(activeNode)
    }
    AnimatedVisibility(
        visible = activeEval != null && activeNode.move != null && activeEval.quality != MoveQuality.GOOD,
        enter = fadeIn(tween(150)) + expandVertically(tween(150)),
        exit = fadeOut(tween(120)) + shrinkVertically(tween(120))
    ) {
        if (activeEval != null) {
            MoveEvalDetailBanner(
                moveSan = activeNode.san,
                eval = activeEval,
                onPlayBest = { uci -> game.playMoveFromUci(uci) }
            )
        }
    }
}

@Composable
private fun ExplorerPanelSection(
    game: AnalysisGame,
    showExplorer: Boolean,
    onClose: () -> Unit
) {
    val position = game.currentPosition
    val explorerMoves by produceState<List<ExplorerMove>>(
        initialValue = emptyList(),
        key1 = position,
        key2 = showExplorer
    ) {
        value = if (showExplorer) {
            withContext(Dispatchers.Default) {
                OpeningBook.exploreFrom(position)
            }
        } else {
            emptyList()
        }
    }
    AnimatedVisibility(
        visible = showExplorer,
        enter = fadeIn(tween(180)) + expandVertically(tween(180)),
        exit = fadeOut(tween(140)) + shrinkVertically(tween(140))
    ) {
        OpeningExplorerPanel(
            explorerMoves = explorerMoves,
            onPlayMove = { uci -> game.playMoveFromUci(uci) },
            onClose = onClose
        )
    }
}

@Composable
private fun AnalyzerHeader(
    game: AnalysisGame,
    settings: BoardSettings,
    games: List<PgnGameEntry>,
    currentGameIndex: Int,
    sourceName: String?,
    onFlip: () -> Unit,
    onBack: () -> Unit
) {
    var showStyleMenu by remember { mutableStateOf(false) }
    val activeEntry = games.getOrNull(currentGameIndex)
    val whiteHeader = game.headers["White"]
    val blackHeader = game.headers["Black"]
    val defaultTitle = stringResource(R.string.analyzer_title)
    val title = remember(activeEntry, whiteHeader, blackHeader, defaultTitle) {
        activeEntry?.title
            ?: whiteHeader?.let { w -> "$w – ${blackHeader ?: "?"}" }
            ?: defaultTitle
    }
    val gameCounterText = if (games.isNotEmpty() && currentGameIndex in games.indices) {
        stringResource(R.string.analyzer_game_counter, currentGameIndex + 1, games.size)
    } else null
    val emptySubtitle = stringResource(R.string.analyzer_empty_subtitle)
    val subtitle = remember(gameCounterText, activeEntry?.subtitle, sourceName, emptySubtitle) {
        buildString {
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

        PgnAppearanceMenuButton(
            settings = settings,
            expanded = showStyleMenu,
            onToggle = { showStyleMenu = !showStyleMenu },
            onDismiss = { showStyleMenu = false }
        )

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
private fun PgnAppearanceMenuButton(
    settings: BoardSettings,
    expanded: Boolean,
    onToggle: () -> Unit,
    onDismiss: () -> Unit
) {
    val activeTheme = LocalAppTheme.current
    val activeDotColor = if (settings.pgnColorPalette == PgnColorPalette.AUTO) {
        activeTheme.comment
    } else {
        settings.pgnColorPalette.comment
    }
    val styleCd = stringResource(R.string.analyzer_pgn_style_cd)

    Box {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .height(34.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(if (expanded) ChipBg else Color.Transparent)
                .border(
                    width = if (expanded) 1.dp else 0.dp,
                    color = if (expanded) AccentCyan else Color.Transparent,
                    shape = RoundedCornerShape(6.dp)
                )
                .clickable { onToggle() }
                .semantics { contentDescription = styleCd }
                .padding(horizontal = 7.dp)
        ) {
            Text(
                text = "Aa",
                color = if (expanded) AccentCyan else TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(activeDotColor)
                    .border(1.dp, BorderColor, CircleShape)
            )
        }

        if (expanded) {
            val baseScheme = MaterialTheme.colorScheme
            val surfaceBg = SurfaceBg
            val menuScheme = remember(baseScheme, surfaceBg) {
                baseScheme.copy(
                    surface = surfaceBg,
                    surfaceContainer = surfaceBg
                )
            }
            MaterialTheme(colorScheme = menuScheme) {
                DropdownMenu(
                    expanded = true,
                    onDismissRequest = onDismiss,
                    modifier = Modifier
                        .width(256.dp)
                        .background(SurfaceBg)
                        .border(1.dp, BorderColor, RoundedCornerShape(8.dp))
                ) {
                    PgnAppearanceDropdownContent(
                        settings = settings,
                        onReset = {
                            settings.updatePgnFontSizeSp(BoardSettings.DEFAULT_PGN_FONT_SIZE_SP)
                            settings.updatePgnColorPalette(PgnColorPalette.AUTO)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PgnAppearanceDropdownContent(
    settings: BoardSettings,
    onReset: () -> Unit
) {
    val activeTheme = LocalAppTheme.current
    val fontSizeSp = settings.pgnFontSizeSp
    val canDecrease = fontSizeSp > BoardSettings.MIN_PGN_FONT_SIZE_SP
    val canIncrease = fontSizeSp < BoardSettings.MAX_PGN_FONT_SIZE_SP
    val isCustomized = fontSizeSp != BoardSettings.DEFAULT_PGN_FONT_SIZE_SP ||
        settings.pgnColorPalette != PgnColorPalette.AUTO

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.analyzer_pgn_style_title),
                color = TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (isCustomized) {
                Text(
                    text = stringResource(R.string.analyzer_pgn_reset),
                    color = AccentCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(ChipBg)
                        .clickable { onReset() }
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }
        }

        // Font size stepper + quick presets
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.analyzer_pgn_font_size),
                color = TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val decCd = stringResource(R.string.analyzer_font_decrease_cd)
                val incCd = stringResource(R.string.analyzer_font_increase_cd)
                FontStepButton(
                    label = "A-",
                    enabled = canDecrease,
                    contentDesc = decCd,
                    onClick = { settings.updatePgnFontSizeSp(fontSizeSp - 1) }
                )
                Text(
                    text = "${fontSizeSp}sp",
                    color = AccentCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                FontStepButton(
                    label = "A+",
                    enabled = canIncrease,
                    contentDesc = incCd,
                    onClick = { settings.updatePgnFontSizeSp(fontSizeSp + 1) }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(12 to "S", 14 to "M", 17 to "L", 20 to "XL").forEach { (size, label) ->
                val selected = fontSizeSp == size
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (selected) AccentCyan else ChipBg)
                        .clickable { settings.updatePgnFontSizeSp(size) }
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$label ($size)",
                        color = if (selected) OnAccentColor else TextPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        HorizontalDivider(color = BorderColor)

        // PGN Move List Color Palette
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.analyzer_pgn_palette),
                color = TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = settings.pgnColorPalette.displayName,
                color = AccentCyan,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PgnColorPalette.entries.forEach { palette ->
                val leftColor = if (palette == PgnColorPalette.AUTO) activeTheme.surface else palette.surface
                val rightColor = if (palette == PgnColorPalette.AUTO) activeTheme.comment else palette.comment
                PaletteCircleSwatch(
                    leftColor = leftColor,
                    rightColor = rightColor,
                    selected = settings.pgnColorPalette == palette,
                    label = palette.displayName,
                    onClick = { settings.updatePgnColorPalette(palette) }
                )
            }
        }

        HorizontalDivider(color = BorderColor)

        // Overall Screen Theme Palette
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.analyzer_app_theme),
                color = TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = settings.appTheme.displayName,
                color = AccentCyan,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AppTheme.entries.forEach { theme ->
                PaletteCircleSwatch(
                    leftColor = theme.surface,
                    rightColor = theme.accent,
                    selected = settings.appTheme == theme,
                    label = theme.displayName,
                    onClick = { settings.updateAppTheme(theme) }
                )
            }
        }
    }
}

@Composable
private fun FontStepButton(
    label: String,
    enabled: Boolean,
    contentDesc: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(ChipBg)
            .border(1.dp, BorderColor, RoundedCornerShape(5.dp))
            .alpha(if (enabled) 1f else 0.35f)
            .clickable(enabled = enabled) { onClick() }
            .semantics { contentDescription = contentDesc }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun PaletteCircleSwatch(
    leftColor: Color,
    rightColor: Color,
    selected: Boolean,
    label: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable { onClick() }
            .padding(2.dp)
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) AccentCyan else BorderColor,
                    shape = CircleShape
                )
                .padding(2.dp)
                .clip(CircleShape)
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(1f).fillMaxHeight().background(leftColor))
                Box(modifier = Modifier.weight(1f).fillMaxHeight().background(rightColor))
            }
        }
        Text(
            text = label,
            color = if (selected) AccentCyan else TextMuted,
            fontSize = 9.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1
        )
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
