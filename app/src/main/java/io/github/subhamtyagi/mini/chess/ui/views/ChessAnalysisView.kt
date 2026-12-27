package io.github.subhamtyagi.mini.chess.ui.views

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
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
import io.github.subhamtyagi.mini.chess.chess.ArrowColor
import io.github.subhamtyagi.mini.chess.chess.ArrowColorMode
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import io.github.subhamtyagi.mini.chess.chess.BoardTheme
import io.github.subhamtyagi.mini.chess.chess.AppTheme
import io.github.subhamtyagi.mini.chess.chess.ChessPosition
import io.github.subhamtyagi.mini.chess.chess.GameStatus
import io.github.subhamtyagi.mini.chess.chess.MoveAnimationType
import io.github.subhamtyagi.mini.chess.chess.MoveNode
import io.github.subhamtyagi.mini.chess.chess.OverlayPanel
import io.github.subhamtyagi.mini.chess.chess.Piece
import io.github.subhamtyagi.mini.chess.chess.PieceColor
import io.github.subhamtyagi.mini.chess.chess.PieceType
import io.github.subhamtyagi.mini.chess.chess.engine.EngineHelpers
import io.github.subhamtyagi.mini.chess.chess.engine.EngineState
import io.github.subhamtyagi.mini.chess.chess.engine.EngineStrengthMode
import io.github.subhamtyagi.mini.chess.chess.engine.GameMode
import io.github.subhamtyagi.mini.chess.chess.engine.MoveQuality
import io.github.subhamtyagi.mini.chess.chess.engine.PlaySideChoice
import io.github.subhamtyagi.mini.chess.chess.engine.PlayTimeControlMode
import io.github.subhamtyagi.mini.chess.chess.engine.ResourceMonitor
import io.github.subhamtyagi.mini.chess.chess.engine.ResourceSnapshot
import io.github.subhamtyagi.mini.chess.ui.theme.LocalAppTheme

private val PanelBg: Color @Composable get() = LocalAppTheme.current.bg
private val SurfaceBg: Color @Composable get() = LocalAppTheme.current.surface
private val ChipBg: Color @Composable get() = LocalAppTheme.current.card
private val BorderColor: Color @Composable get() = LocalAppTheme.current.border
private val AccentCyan: Color @Composable get() = LocalAppTheme.current.accent
private val OnAccentColor: Color @Composable get() = LocalAppTheme.current.onAccent
private val ActiveMoveBg: Color @Composable get() = LocalAppTheme.current.activeMove
private val TextPrimary: Color @Composable get() = LocalAppTheme.current.textPrimary
private val TextMuted: Color @Composable get() = LocalAppTheme.current.textMuted
private val CommentColor: Color @Composable get() = LocalAppTheme.current.comment
private val ModalScrimColor: Color
    @Composable get() = if (LocalAppTheme.current.isDark) Color(0xE6141311) else Color(0xCCECE8DF)
private val ErrorColor = Color(0xFFFF6B6B)
private val SuccessColor = Color(0xFF69DB7C)

@Composable
fun ChessAnalysisView(
    game: AnalysisGame,
    settings: BoardSettings = remember { BoardSettings() },
    onRequestFocus: (Boolean) -> Unit,
    onStartPlay: (PlaySideChoice, Boolean) -> Unit = { _, _ -> },
    onOpenGameAnalyzer: (String?) -> Unit = {},
    onImportFenFromImage: () -> Unit = {},
    onScanGame: () -> Unit = {},
    resourceMonitor: ResourceMonitor? = null,
    isFocusMode: Boolean = false,
    onExitFocus: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Reading treeVersion ensures Compose recomposes when the variation tree mutates.
    val treeVersion = game.treeVersion
    val isEditing = game.activePanel == OverlayPanel.EDITOR
    val activePosition = if (isEditing) game.editorPosition else game.currentPosition
    val captured = remember(game.activeNode, treeVersion) { game.capturedSummary() }
    val showEngineBar = !isEditing && (
        game.gameMode == GameMode.PLAY_VS_ENGINE ||
            (settings.engineEnabled && settings.showEngineLines)
        )
    val displayedEngineArrow = when {
        isEditing -> null
        game.gameMode == GameMode.PLAY_VS_ENGINE -> game.hintArrow
        settings.engineEnabled && settings.showEngineArrow -> game.engineArrow
        else -> null
    }

    val isFullScreen = settings.fullScreenWindow
    val focusActive = isFullScreen && isFocusMode && !isEditing && game.activePanel == OverlayPanel.NONE

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(if (focusActive) Color(0xFF100F0E) else PanelBg)
    ) {
        AnimatedContent(
            targetState = focusActive,
            transitionSpec = {
                fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(180))
            },
            label = "focusModeTransition"
        ) { inFocus ->
            if (inFocus) {
                BoxWithConstraints(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    val boardSide = minOf(maxWidth, (maxHeight - 56.dp).coerceAtLeast(180.dp))
                    ChessBoardView(
                        position = activePosition,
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
                        isArrowMode = game.isArrowMode,
                        arrowColorMode = settings.arrowColorMode,
                        arrows = game.arrows,
                        circles = game.circles,
                        engineArrow = displayedEngineArrow,
                        onToggleArrow = { from, to ->
                            game.drawUserArrow(from, to, settings.arrowColorMode)
                        },
                        onToggleCircle = { sq ->
                            val color = game.resolveArrowColor(sq, settings.arrowColorMode)
                            game.toggleCircle(sq, color)
                        },
                        onSquareTap = game::onSquareTap,
                        onPieceDrop = game::onPieceDrop,
                        onPromotionSelect = game::completePromotion,
                        onPromotionCancel = game::cancelPromotion,
                        modifier = Modifier.size(boardSide)
                    )

                    // Minimal, unobtrusive bottom pill to step moves or exit focus mode.
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 10.dp)
                            .height(42.dp)
                            .clip(RoundedCornerShape(21.dp))
                            .background(Color(0xD91E1C1A))
                            .border(1.dp, Color(0xFF3A3733), RoundedCornerShape(21.dp))
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(
                                    if (activePosition.sideToMove == PieceColor.WHITE) Color.White else Color.Black
                                )
                                .border(1.dp, Color(0xFF888888), RoundedCornerShape(2.dp))
                        )
                        if (game.gameMode == GameMode.PLAY_VS_ENGINE) {
                            val activeClock = if (activePosition.sideToMove == PieceColor.WHITE) {
                                game.whiteClockMs
                            } else {
                                game.blackClockMs
                            }
                            if (activeClock != null) {
                                Text(
                                    text = EngineHelpers.formatClock(activeClock),
                                    color = Color(0xFFEEEEEE),
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                        Image(
                            painter = painterResource(id = R.drawable.ic_nav_prev),
                            contentDescription = stringResource(R.string.cd_nav_prev),
                            colorFilter = ColorFilter.tint(
                                if (game.canGoBack) Color(0xFFEEEEEE) else Color(0x55AAAAAA)
                            ),
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(17.dp))
                                .clickable(enabled = game.canGoBack) { game.goBack() }
                                .padding(5.dp)
                        )
                        Image(
                            painter = painterResource(id = R.drawable.ic_nav_next),
                            contentDescription = stringResource(R.string.cd_nav_next),
                            colorFilter = ColorFilter.tint(
                                if (game.canGoForward) Color(0xFFEEEEEE) else Color(0x55AAAAAA)
                            ),
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(17.dp))
                                .clickable(enabled = game.canGoForward) { game.goForward() }
                                .padding(5.dp)
                        )
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(18.dp)
                                .background(Color(0xFF3A3733))
                        )
                        Image(
                            painter = painterResource(id = R.drawable.ic_focus_exit),
                            contentDescription = stringResource(R.string.cd_exit_focus_mode),
                            colorFilter = ColorFilter.tint(AccentCyan),
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(17.dp))
                                .clickable { onExitFocus() }
                                .padding(6.dp)
                        )
                    }
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val engineBarHeight = if (isFullScreen) 34.dp else 24.dp
                    val extraBelowBoard = (if (showEngineBar) engineBarHeight else 0.dp) +
                        when {
                            isEditing -> 132.dp
                            isFullScreen && settings.showMoveList -> 160.dp
                            settings.showMoveList -> 28.dp
                            else -> 0.dp
                        }
                    val boardSide = if (isFullScreen) {
                        minOf(maxWidth, (maxHeight - extraBelowBoard).coerceAtLeast(180.dp))
                    } else {
                        maxWidth
                    }
                    val centerBoardOnly = isFullScreen && !isEditing && !settings.showMoveList
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = if (centerBoardOnly) Arrangement.Center else Arrangement.Top
                    ) {
                        // Board spans full width in mini mode, or max square fitting screen in full-screen window mode.
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            ChessBoardView(
                                position = activePosition,
                                isFlipped = game.isFlipped,
                                selectedSquare = if (isEditing) null else game.selectedSquare,
                                legalMoves = if (isEditing) emptyList() else game.legalTargets,
                                lastMove = if (isEditing) null else game.lastMove,
                                checkSquare = if (isEditing) null else game.checkSquare(),
                                pendingPromotion = game.pendingPromotion,
                                isEditorMode = isEditing,
                                boardTheme = settings.boardTheme,
                                moveAnimation = settings.moveAnimation,
                                showCoordinates = settings.showCoordinates,
                                highlightLastMove = settings.highlightLastMove,
                                showLegalMoves = settings.showLegalMoves,
                                isArrowMode = game.isArrowMode && !isEditing,
                                arrowColorMode = settings.arrowColorMode,
                                arrows = if (isEditing) emptyList() else game.arrows,
                                circles = if (isEditing) emptyList() else game.circles,
                                engineArrow = displayedEngineArrow,
                                onToggleArrow = { from, to ->
                                    game.drawUserArrow(from, to, settings.arrowColorMode)
                                },
                                onToggleCircle = { sq ->
                                    val color = game.resolveArrowColor(sq, settings.arrowColorMode)
                                    game.toggleCircle(sq, color)
                                },
                                onSquareTap = game::onSquareTap,
                                onPieceDrop = game::onPieceDrop,
                                onPromotionSelect = game::completePromotion,
                                onPromotionCancel = game::cancelPromotion,
                                modifier = Modifier.size(boardSide)
                            )
                        }

                        if (showEngineBar) {
                            EngineStrip(
                                game = game,
                                settings = settings,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(engineBarHeight)
                            )
                        }

                        if (isEditing) {
                            BoardEditorPanel(
                                game = game,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                        } else if (isFullScreen) {
                            OpeningAndCaptureStrip(
                                game = game,
                                captured = captured
                            )
                            val activeEval = remember(game.activeNode, game.nodeEvals) {
                                game.evalResultFor(game.activeNode)
                            }
                            if (activeEval != null && game.activeNode.move != null &&
                                activeEval.quality != MoveQuality.GOOD
                            ) {
                                MoveEvalDetailBanner(
                                    moveSan = game.activeNode.san,
                                    eval = activeEval,
                                    onPlayBest = { uci -> game.playMoveFromUci(uci) }
                                )
                            }
                            if (settings.showMoveList) {
                                FullScreenMoveListPanel(
                                    game = game,
                                    treeVersion = treeVersion,
                                    materialAdvantage = captured.materialAdvantage,
                                    onScanGame = onScanGame,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                )
                            }
                        } else if (settings.showMoveList) {
                            MoveListPanel(
                                game = game,
                                treeVersion = treeVersion,
                                materialAdvantage = captured.materialAdvantage,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(28.dp)
                            )
                        }
                    }
                }
            }
        }

        // In-overlay FEN / PGN modal
        AnimatedVisibility(
            visible = game.activePanel == OverlayPanel.IMPORT_EXPORT,
            enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.94f, animationSpec = tween(180)),
            exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.94f, animationSpec = tween(140))
        ) {
            ImportExportOverlay(
                game = game,
                onRequestFocus = onRequestFocus,
                onOpenGameAnalyzer = onOpenGameAnalyzer,
                onImportFenFromImage = onImportFenFromImage,
                onDismiss = {
                    onRequestFocus(false)
                    game.activePanel = OverlayPanel.NONE
                }
            )
        }

        // In-overlay Settings modal
        AnimatedVisibility(
            visible = game.activePanel == OverlayPanel.SETTINGS,
            enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.94f, animationSpec = tween(180)),
            exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.94f, animationSpec = tween(140))
        ) {
            SettingsOverlay(
                settings = settings,
                hasAnnotations = game.arrows.isNotEmpty() || game.circles.isNotEmpty(),
                onClearAnnotations = game::clearAnnotations,
                onOpenPlaySetup = { game.activePanel = OverlayPanel.PLAY_SETUP },
                onDismiss = { game.activePanel = OverlayPanel.NONE }
            )
        }

        // In-overlay Play vs Stockfish setup modal
        AnimatedVisibility(
            visible = game.activePanel == OverlayPanel.PLAY_SETUP,
            enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.94f, animationSpec = tween(180)),
            exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.94f, animationSpec = tween(140))
        ) {
            PlaySetupOverlay(
                settings = settings,
                onStart = onStartPlay,
                onCancel = { game.activePanel = OverlayPanel.NONE }
            )
        }

        // In-overlay CPU & battery usage monitor (Play vs Stockfish)
        AnimatedVisibility(
            visible = game.activePanel == OverlayPanel.RESOURCE_STATS,
            enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.94f, animationSpec = tween(180)),
            exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.94f, animationSpec = tween(140))
        ) {
            ResourceStatsOverlay(
                game = game,
                settings = settings,
                monitor = resourceMonitor,
                onDismiss = { game.activePanel = OverlayPanel.NONE }
            )
        }
    }
}

@Composable
private fun ToolbarChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Text(
        text = label,
        color = if (active) OnAccentColor else TextPrimary,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (active) AccentCyan else ChipBg)
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}

@Composable
private fun MoveListPanel(
    game: AnalysisGame,
    treeVersion: Int,
    materialAdvantage: Int,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val current = game.currentNode
    val canPromote = current.parent?.let { it.children.indexOf(current) > 0 } == true
    val canDelete = !current.isRoot
    val tokens = remember(game.rootNode, treeVersion) {
        buildMoveTokens(game.rootNode)
    }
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
                item(key = "empty") {
                    Text(
                        text = stringResource(R.string.moves_placeholder),
                        color = TextMuted,
                        fontSize = 10.sp,
                        maxLines = 1,
                        fontStyle = FontStyle.Italic
                    )
                }
            } else {
                itemsIndexed(
                    items = tokens,
                    key = { index, token ->
                        when (token) {
                            is DisplayToken.MoveToken -> "m_${token.node.id}_$index"
                            is DisplayToken.TextToken -> "t_$index"
                        }
                    }
                ) { _, token ->
                    when (token) {
                        is DisplayToken.TextToken -> Text(
                            text = token.text,
                            color = if (token.isComment) CommentColor else TextMuted,
                            fontSize = if (token.isVariation) 10.sp else 11.sp,
                            maxLines = 1,
                            fontStyle = if (token.isComment) FontStyle.Italic else FontStyle.Normal
                        )
                        is DisplayToken.MoveToken -> {
                            val isActive = token.node.id == current.id
                            Text(
                                text = token.label,
                                color = if (isActive) Color.White else if (token.isVariation) TextMuted else TextPrimary,
                                fontSize = if (token.isVariation) 10.sp else 11.sp,
                                maxLines = 1,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(if (isActive) ActiveMoveBg else Color.Transparent)
                                    .clickable { game.jumpToNode(token.node) }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }

        if (materialAdvantage != 0) {
            Text(
                text = if (materialAdvantage > 0) "+$materialAdvantage" else "$materialAdvantage",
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

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun FullScreenMoveListPanel(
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
    val tokens = remember(game.rootNode, treeVersion) {
        buildMoveTokens(game.rootNode)
    }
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
                game.isScanningGame -> {
                    val p = game.scanProgress
                    if (p != null) stringResource(R.string.stop_with_progress, p.first, p.second) else stringResource(R.string.common_stop)
                }
                else -> stringResource(R.string.common_scan)
            }
            Text(
                text = scanLabel,
                color = if (game.isScanningGame) OnAccentColor else AccentCyan,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (game.isScanningGame) AccentCyan else ChipBg)
                    .clickable { onScanGame() }
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            )
            if (materialAdvantage != 0) {
                Text(
                    text = if (materialAdvantage > 0) "+$materialAdvantage" else "$materialAdvantage",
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
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(ChipBg)
                        .clickable { game.promoteVariation(current) },
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_promote),
                        contentDescription = stringResource(R.string.cd_promote_variation),
                        colorFilter = ColorFilter.tint(AccentCyan),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (canDelete) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(ChipBg)
                        .clickable { game.deleteFromNode(current) },
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_undo),
                        contentDescription = stringResource(R.string.cd_undo_move),
                        colorFilter = ColorFilter.tint(ErrorColor),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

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
                    when (token) {
                        is DisplayToken.TextToken -> Text(
                            text = token.text,
                            color = if (token.isComment) CommentColor else TextMuted,
                            fontSize = if (token.isComment) 12.sp else 13.sp,
                            fontStyle = if (token.isComment) FontStyle.Italic else FontStyle.Normal,
                            modifier = Modifier.padding(vertical = 3.dp)
                        )
                        is DisplayToken.MoveToken -> {
                            val isActive = token.node.id == current.id
                            val evalResult = remember(token.node.id, game.nodeEvals) {
                                game.evalResultFor(token.node)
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
                                    .background(if (isActive) ActiveMoveBg else Color.Transparent)
                                    .clickable { game.jumpToNode(token.node) }
                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = token.label,
                                    color = when {
                                        isActive -> Color.White
                                        token.isVariation -> TextMuted
                                        else -> TextPrimary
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
            }
        }
    }
}

private sealed class DisplayToken {
    data class MoveToken(
        val node: MoveNode,
        val label: String,
        val isVariation: Boolean
    ) : DisplayToken()

    data class TextToken(
        val text: String,
        val isVariation: Boolean,
        val isComment: Boolean = false
    ) : DisplayToken()
}

private fun buildMoveTokens(root: MoveNode): List<DisplayToken> {
    val out = mutableListOf<DisplayToken>()
    if (root.comment.isNotBlank()) {
        out.add(DisplayToken.TextToken("{${root.comment}}", isVariation = false, isComment = true))
    }
    appendLineTokens(root, forceNumber = true, isVariation = false, out = out)
    return out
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
        val label = "$prefix${main.san}${main.nagSymbols}"
        out.add(DisplayToken.MoveToken(main, label, isVariation))

        if (main.comment.isNotBlank()) {
            out.add(DisplayToken.TextToken("{${main.comment}}", isVariation, isComment = true))
        }

        if (cur.children.size > 1) {
            for (i in 1 until cur.children.size) {
                val alt = cur.children[i]
                out.add(DisplayToken.TextToken("(", isVariation = true))
                val altPrefix = if (alt.isWhiteMove) "${alt.moveNumber}." else "${alt.moveNumber}..."
                out.add(
                    DisplayToken.MoveToken(
                        node = alt,
                        label = "$altPrefix${alt.san}${alt.nagSymbols}",
                        isVariation = true
                    )
                )
                if (alt.comment.isNotBlank()) {
                    out.add(DisplayToken.TextToken("{${alt.comment}}", isVariation = true, isComment = true))
                }
                appendLineTokens(alt, forceNumber = !alt.isWhiteMove, isVariation = true, out = out)
                out.add(DisplayToken.TextToken(")", isVariation = true))
            }
            needNumber = true
        } else {
            needNumber = main.comment.isNotBlank() && main.isWhiteMove
        }

        cur = main
    }
}

@Composable
private fun BoardEditorPanel(
    game: AnalysisGame,
    modifier: Modifier = Modifier
) {
    val whitePieces = listOf(
        Piece(PieceColor.WHITE, PieceType.KING),
        Piece(PieceColor.WHITE, PieceType.QUEEN),
        Piece(PieceColor.WHITE, PieceType.ROOK),
        Piece(PieceColor.WHITE, PieceType.BISHOP),
        Piece(PieceColor.WHITE, PieceType.KNIGHT),
        Piece(PieceColor.WHITE, PieceType.PAWN)
    )
    val blackPieces = listOf(
        Piece(PieceColor.BLACK, PieceType.KING),
        Piece(PieceColor.BLACK, PieceType.QUEEN),
        Piece(PieceColor.BLACK, PieceType.ROOK),
        Piece(PieceColor.BLACK, PieceType.BISHOP),
        Piece(PieceColor.BLACK, PieceType.KNIGHT),
        Piece(PieceColor.BLACK, PieceType.PAWN)
    )

    Column(
        modifier = modifier
            .background(SurfaceBg)
            .verticalScroll(rememberScrollState())
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            whitePieces.forEach { piece ->
                EditorBrushButton(
                    piece = piece,
                    selected = game.editorBrush == piece,
                    onClick = { game.editorBrush = piece },
                    modifier = Modifier.weight(1f)
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (game.editorBrush == null) AccentCyan else ChipBg)
                    .clickable { game.editorBrush = null }
                    .padding(5.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_eraser),
                    contentDescription = stringResource(R.string.cd_erase_piece),
                    colorFilter = ColorFilter.tint(if (game.editorBrush == null) Color.Black else TextPrimary),
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            blackPieces.forEach { piece ->
                EditorBrushButton(
                    piece = piece,
                    selected = game.editorBrush == piece,
                    onClick = { game.editorBrush = piece },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.weight(1f))
        }

        val rights = game.editorPosition.castlingRights
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolbarChip(
                label = "W",
                active = game.editorPosition.sideToMove == PieceColor.WHITE,
                onClick = { game.editorSetSideToMove(PieceColor.WHITE) }
            )
            ToolbarChip(
                label = "B",
                active = game.editorPosition.sideToMove == PieceColor.BLACK,
                onClick = { game.editorSetSideToMove(PieceColor.BLACK) }
            )
            Spacer(modifier = Modifier.width(4.dp))
            ToolbarChip(
                label = "K",
                active = rights.whiteKingSide,
                onClick = { game.editorToggleCastling(wk = !rights.whiteKingSide) }
            )
            ToolbarChip(
                label = "Q",
                active = rights.whiteQueenSide,
                onClick = { game.editorToggleCastling(wq = !rights.whiteQueenSide) }
            )
            ToolbarChip(
                label = "k",
                active = rights.blackKingSide,
                onClick = { game.editorToggleCastling(bk = !rights.blackKingSide) }
            )
            ToolbarChip(
                label = "q",
                active = rights.blackQueenSide,
                onClick = { game.editorToggleCastling(bq = !rights.blackQueenSide) }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ToolbarChip(label = stringResource(R.string.common_start), active = false, onClick = game::editorLoadStart)
            ToolbarChip(label = stringResource(R.string.common_clear), active = false, onClick = game::editorClearBoard)
            Spacer(modifier = Modifier.weight(1f))
            ToolbarChip(label = stringResource(R.string.common_cancel), active = false, onClick = game::closeEditor)
            ToolbarChip(label = stringResource(R.string.common_apply), active = true, onClick = { game.applyEditorPosition() })
        }

        game.editorError?.let { err ->
            Text(
                text = err,
                color = ErrorColor,
                fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun EditorBrushButton(
    piece: Piece,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(28.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (selected) AccentCyan else ChipBg)
            .clickable { onClick() }
            .padding(2.dp),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = pieceDrawableRes(piece)),
            contentDescription = "${piece.color} ${piece.type}",
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun EngineStrip(
    game: AnalysisGame,
    settings: BoardSettings,
    modifier: Modifier = Modifier
) {
    val lines = game.engineLines
    val topLine = lines.firstOrNull()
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
            } else {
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
        }
    }
}

@Composable
private fun PlaySetupOverlay(
    settings: BoardSettings,
    onStart: (PlaySideChoice, Boolean) -> Unit,
    onCancel: () -> Unit
) {
    var sideChoice by remember { mutableStateOf(PlaySideChoice.WHITE) }
    var fromCurrent by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ModalScrimColor)
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(8.dp))
                .background(SurfaceBg)
                .border(1.dp, AccentCyan, RoundedCornerShape(8.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.play_vs_stockfish),
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                ToolbarChip(label = stringResource(R.string.common_cancel), active = false, onClick = onCancel)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(text = stringResource(R.string.play_your_side), color = TextMuted, fontSize = 10.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PlaySideChoice.entries.forEach { choice ->
                        ToolbarChip(
                            label = choice.label,
                            active = sideChoice == choice,
                            onClick = { sideChoice = choice }
                        )
                    }
                }

                Text(text = stringResource(R.string.play_strength_mode), color = TextMuted, fontSize = 10.sp)
                EngineStrengthSelector(settings = settings)

                Text(text = stringResource(R.string.play_time_control), color = TextMuted, fontSize = 10.sp)
                PlayTimeControlSelector(settings = settings)

                Text(text = stringResource(R.string.play_threads_hash), color = TextMuted, fontSize = 10.sp)
                EngineResourceSelectors(settings = settings)

                Text(text = stringResource(R.string.play_start_from), color = TextMuted, fontSize = 10.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ToolbarChip(
                        label = stringResource(R.string.play_new_game),
                        active = !fromCurrent,
                        onClick = { fromCurrent = false }
                    )
                    ToolbarChip(
                        label = stringResource(R.string.play_current_position),
                        active = fromCurrent,
                        onClick = { fromCurrent = true }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                ToolbarChip(
                    label = stringResource(R.string.play_start_game),
                    active = true,
                    onClick = { onStart(sideChoice, fromCurrent) }
                )
            }
        }
    }
}

@Composable
private fun SettingsOverlay(
    settings: BoardSettings,
    hasAnnotations: Boolean,
    onClearAnnotations: () -> Unit,
    onOpenPlaySetup: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ModalScrimColor)
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(8.dp))
                .background(SurfaceBg)
                .border(1.dp, AccentCyan, RoundedCornerShape(8.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.settings_title),
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                ToolbarChip(label = stringResource(R.string.common_done), active = true, onClick = onDismiss)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_app_theme),
                    color = TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AppTheme.entries.forEach { theme ->
                        val selected = settings.appTheme == theme
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (selected) ChipBg else PanelBg)
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) AccentCyan else BorderColor,
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .clickable { settings.updateAppTheme(theme) }
                                .padding(6.dp)
                        ) {
                            Row {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .background(theme.surface)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .background(theme.accent)
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = theme.displayName,
                                color = if (selected) AccentCyan else TextPrimary,
                                fontSize = 9.sp
                            )
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.settings_board_theme),
                    color = TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BoardTheme.entries.forEach { theme ->
                        val selected = settings.boardTheme == theme
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (selected) ChipBg else PanelBg)
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) AccentCyan else ChipBg,
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .clickable { settings.updateTheme(theme) }
                                .padding(6.dp)
                        ) {
                            Row {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .background(theme.lightSquare)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .background(theme.darkSquare)
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = theme.displayName,
                                color = if (selected) AccentCyan else TextPrimary,
                                fontSize = 9.sp
                            )
                        }
                    }
                }

                SettingToggleRow(
                    label = stringResource(R.string.settings_show_coords),
                    checked = settings.showCoordinates,
                    onCheckedChange = settings::updateShowCoordinates
                )
                SettingToggleRow(
                    label = stringResource(R.string.settings_show_move_list),
                    checked = settings.showMoveList,
                    onCheckedChange = settings::updateShowMoveList
                )
                SettingToggleRow(
                    label = stringResource(R.string.settings_highlight_last_move),
                    checked = settings.highlightLastMove,
                    onCheckedChange = settings::updateHighlightLastMove
                )
                SettingToggleRow(
                    label = stringResource(R.string.settings_show_legal_dots),
                    checked = settings.showLegalMoves,
                    onCheckedChange = settings::updateShowLegalMoves
                )
                SettingToggleRow(
                    label = stringResource(R.string.settings_show_turn_indicator),
                    checked = settings.showTurnIndicator,
                    onCheckedChange = settings::updateShowTurnIndicator
                )
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.settings_window_opacity),
                            color = TextPrimary,
                            fontSize = 11.sp
                        )
                        Text(
                            text = "${(settings.windowOpacity * 100).toInt()}%",
                            color = AccentCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = settings.windowOpacity,
                        onValueChange = settings::updateWindowOpacity,
                        valueRange = 0.35f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = AccentCyan,
                            activeTrackColor = AccentCyan,
                            inactiveTrackColor = ChipBg
                        ),
                        modifier = Modifier.height(26.dp)
                    )
                }
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.settings_bubble_opacity),
                            color = TextPrimary,
                            fontSize = 11.sp
                        )
                        Text(
                            text = "${(settings.bubbleOpacity * 100).toInt()}%",
                            color = AccentCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = settings.bubbleOpacity,
                        onValueChange = settings::updateBubbleOpacity,
                        valueRange = 0.25f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = AccentCyan,
                            activeTrackColor = AccentCyan,
                            inactiveTrackColor = ChipBg
                        ),
                        modifier = Modifier.height(26.dp)
                    )
                }

                Text(
                    text = stringResource(R.string.settings_move_animation),
                    color = TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    MoveAnimationType.entries.forEach { anim ->
                        ToolbarChip(
                            label = anim.displayName,
                            active = settings.moveAnimation == anim,
                            onClick = { settings.updateMoveAnimation(anim) }
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.settings_arrow_color),
                    color = TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ArrowColorMode.entries.forEach { mode ->
                        val selected = settings.arrowColorMode == mode
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (selected) ChipBg else PanelBg)
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) AccentCyan else ChipBg,
                                    shape = RoundedCornerShape(4.dp)
                                )
                                .clickable { settings.updateArrowColorMode(mode) }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            if (mode != ArrowColorMode.AUTO) {
                                val swatch = when (mode) {
                                    ArrowColorMode.GREEN -> ArrowColor.GREEN
                                    ArrowColorMode.RED -> ArrowColor.RED
                                    ArrowColorMode.BLUE -> ArrowColor.BLUE
                                    ArrowColorMode.ORANGE -> ArrowColor.ORANGE
                                    ArrowColorMode.AUTO -> ArrowColor.GREEN
                                }
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(Color(swatch.argb))
                                )
                            }
                            Text(
                                text = mode.label,
                                color = if (selected) AccentCyan else TextPrimary,
                                fontSize = 10.sp
                            )
                        }
                    }
                    if (hasAnnotations) {
                        ToolbarChip(
                            label = stringResource(R.string.common_clear),
                            active = false,
                            onClick = onClearAnnotations
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.settings_engine_section),
                    color = AccentCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                ToolbarChip(
                    label = stringResource(R.string.play_vs_stockfish),
                    active = true,
                    onClick = onOpenPlaySetup
                )
                SettingToggleRow(
                    label = stringResource(R.string.settings_live_analysis),
                    checked = settings.engineEnabled,
                    onCheckedChange = settings::updateEngineEnabled
                )
                SettingToggleRow(
                    label = stringResource(R.string.settings_show_eval_bar),
                    checked = settings.showEvalBar,
                    onCheckedChange = settings::updateShowEvalBar
                )
                SettingToggleRow(
                    label = stringResource(R.string.settings_show_best_arrow),
                    checked = settings.showEngineArrow,
                    onCheckedChange = settings::updateShowEngineArrow
                )
                SettingToggleRow(
                    label = stringResource(R.string.settings_show_engine_lines),
                    checked = settings.showEngineLines,
                    onCheckedChange = settings::updateShowEngineLines
                )

                Text(text = stringResource(R.string.settings_analysis_depth), color = TextMuted, fontSize = 10.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    EngineHelpers.ANALYSIS_DEPTH_OPTIONS.forEach { depth ->
                        ToolbarChip(
                            label = EngineHelpers.depthLabel(depth),
                            active = settings.engineDepth == depth,
                            onClick = { settings.updateEngineDepth(depth) }
                        )
                    }
                }

                Text(text = stringResource(R.string.settings_multipv), color = TextMuted, fontSize = 10.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    EngineHelpers.MULTIPV_OPTIONS.forEach { pv ->
                        ToolbarChip(
                            label = "$pv",
                            active = settings.engineMultiPv == pv,
                            onClick = { settings.updateEngineMultiPv(pv) }
                        )
                    }
                }

                Text(text = stringResource(R.string.play_threads_hash), color = TextMuted, fontSize = 10.sp)
                EngineResourceSelectors(settings = settings)

                Text(text = stringResource(R.string.settings_play_strength), color = TextMuted, fontSize = 10.sp)
                EngineStrengthSelector(settings = settings)

                Text(text = stringResource(R.string.settings_play_time_control), color = TextMuted, fontSize = 10.sp)
                PlayTimeControlSelector(settings = settings)
            }
        }
    }
}

@Composable
private fun EngineStrengthSelector(settings: BoardSettings) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            EngineStrengthMode.entries.forEach { mode ->
                ToolbarChip(
                    label = mode.label,
                    active = settings.engineStrengthMode == mode,
                    onClick = { settings.updateEngineStrengthMode(mode) }
                )
            }
        }
        when (settings.engineStrengthMode) {
            EngineStrengthMode.ELO -> {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    EngineHelpers.ELO_OPTIONS.forEach { elo ->
                        ToolbarChip(
                            label = "$elo",
                            active = settings.engineElo == elo,
                            onClick = { settings.updateEngineElo(elo) }
                        )
                    }
                }
            }
            EngineStrengthMode.SKILL -> {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    EngineHelpers.SKILL_OPTIONS.forEach { skill ->
                        ToolbarChip(
                            label = "S$skill",
                            active = settings.engineSkillLevel == skill,
                            onClick = { settings.updateEngineSkillLevel(skill) }
                        )
                    }
                }
            }
            EngineStrengthMode.MAX -> Unit
        }
    }
}

@Composable
private fun PlayTimeControlSelector(settings: BoardSettings) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            PlayTimeControlMode.entries.forEach { mode ->
                ToolbarChip(
                    label = mode.label,
                    active = settings.playTimeControlMode == mode,
                    onClick = { settings.updatePlayTimeControlMode(mode) }
                )
            }
        }
        when (settings.playTimeControlMode) {
            PlayTimeControlMode.MOVE_TIME -> {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    EngineHelpers.MOVE_TIME_OPTIONS.forEach { ms ->
                        ToolbarChip(
                            label = EngineHelpers.moveTimeLabel(ms),
                            active = settings.engineMoveTimeMs == ms,
                            onClick = { settings.updateEngineMoveTimeMs(ms) }
                        )
                    }
                }
            }
            PlayTimeControlMode.DEPTH -> {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    EngineHelpers.PLAY_DEPTH_OPTIONS.forEach { d ->
                        ToolbarChip(
                            label = "d$d",
                            active = settings.enginePlayDepth == d,
                            onClick = { settings.updateEnginePlayDepth(d) }
                        )
                    }
                }
            }
            PlayTimeControlMode.CLOCK -> {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    EngineHelpers.CLOCK_PRESETS.forEachIndexed { idx, preset ->
                        ToolbarChip(
                            label = preset.label,
                            active = settings.engineClockPresetIndex == idx,
                            onClick = { settings.updateEngineClockPresetIndex(idx) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EngineResourceSelectors(settings: BoardSettings) {
    val threadOptions = remember { EngineHelpers.availableThreadOptions() }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = stringResource(R.string.engine_threads_label), color = TextMuted, fontSize = 9.sp)
            threadOptions.forEach { t ->
                ToolbarChip(
                    label = "$t",
                    active = settings.engineThreads == t,
                    onClick = { settings.updateEngineThreads(t) }
                )
            }
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = stringResource(R.string.engine_hash_label), color = TextMuted, fontSize = 9.sp)
            EngineHelpers.HASH_OPTIONS.forEach { h ->
                ToolbarChip(
                    label = "${h}M",
                    active = settings.engineHashMb == h,
                    onClick = { settings.updateEngineHashMb(h) }
                )
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(PanelBg)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = TextPrimary,
            fontSize = 11.sp
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = AccentCyan
            ),
            modifier = Modifier.height(24.dp)
        )
    }
}

internal enum class ImportFormat(val label: String) {
    EMPTY("PGN / FEN"),
    FEN("FEN"),
    PGN("PGN")
}

internal fun detectImportFormat(raw: String): ImportFormat {
    val trimmed = raw.removePrefix("\uFEFF").trim()
    if (trimmed.isEmpty()) return ImportFormat.EMPTY
    if (!trimmed.contains('\n') && ChessPosition.fromFen(trimmed).isSuccess) {
        return ImportFormat.FEN
    }
    val lines = trimmed.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    if (lines.size == 1 && ChessPosition.fromFen(lines[0]).isSuccess) {
        return ImportFormat.FEN
    }
    return ImportFormat.PGN
}

@Composable
private fun ImportExportOverlay(
    game: AnalysisGame,
    onRequestFocus: (Boolean) -> Unit,
    onOpenGameAnalyzer: (String?) -> Unit,
    onImportFenFromImage: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var text by remember {
        mutableStateOf(
            game.pendingImportedFen
                ?: if (game.rootNode.children.isNotEmpty()) game.exportPgn() else ""
        )
    }
    val detectedFormat = remember(text) { detectImportFormat(text) }
    var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    LaunchedEffect(game.pendingImportedFen, game.pendingImportedFenError) {
        val imported = game.pendingImportedFen ?: return@LaunchedEffect
        text = imported
        message = game.pendingImportedFenError?.let { it to true }
        game.pendingImportedFen = null
        game.pendingImportedFenError = null
    }

    // Android 10+ blocks ClipboardManager reads unless the window has input focus.
    // Request overlay focus while this modal is open, and release it when closed.
    DisposableEffect(Unit) {
        onRequestFocus(true)
        onDispose {
            onRequestFocus(false)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ModalScrimColor)
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(8.dp))
                .background(SurfaceBg)
                .border(1.dp, AccentCyan, RoundedCornerShape(8.dp))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.import_export_title),
                    color = TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = detectedFormat.label,
                    color = if (detectedFormat == ImportFormat.EMPTY) TextMuted else OnAccentColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (detectedFormat == ImportFormat.EMPTY) ChipBg else AccentCyan)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
                Spacer(modifier = Modifier.weight(1f))
                ToolbarChip(label = stringResource(R.string.common_close), active = false, onClick = onDismiss)
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(PanelBg)
                    .border(1.dp, ChipBg, RoundedCornerShape(6.dp))
                    .padding(8.dp)
            ) {
                if (text.isEmpty()) {
                    Text(
                        text = stringResource(R.string.import_placeholder),
                        color = TextMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                BasicTextField(
                    value = text,
                    onValueChange = { text = it; message = null },
                    textStyle = TextStyle(
                        color = TextPrimary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    ),
                    cursorBrush = SolidColor(AccentCyan),
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused) {
                                onRequestFocus(true)
                            }
                        }
                )
            }

            message?.let { (msg, isError) ->
                Text(
                    text = msg,
                    color = if (isError) ErrorColor else SuccessColor,
                    fontSize = 10.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Row 1: Input sources (Paste PGN/FEN, Scan Image, Copy)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ToolbarChip(
                    label = stringResource(R.string.common_paste),
                    active = false,
                    onClick = {
                        onRequestFocus(true)
                        coroutineScope.launch {
                            var pasted: String? = null
                            // Wait briefly for Android to grant window focus after clearing FLAG_NOT_FOCUSABLE.
                            for (attempt in 0 until 8) {
                                pasted = readClipboard(context)
                                if (!pasted.isNullOrBlank()) break
                                delay(50L)
                            }
                            if (pasted.isNullOrBlank()) {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                message = if (cm?.hasPrimaryClip() == true) {
                                    context.getString(R.string.import_clipboard_hint) to true
                                } else {
                                    context.getString(R.string.import_clipboard_empty) to true
                                }
                            } else {
                                text = pasted
                                val fmt = detectImportFormat(pasted)
                                message = context.getString(R.string.import_pasted_format, fmt.label) to false
                            }
                        }
                    }
                )
                ToolbarChip(
                    label = stringResource(R.string.import_scan_image),
                    active = false,
                    onClick = {
                        onRequestFocus(false)
                        onImportFenFromImage()
                    }
                )
                ToolbarChip(
                    label = stringResource(R.string.common_copy),
                    active = false,
                    onClick = {
                        val toCopy = text.ifBlank {
                            if (game.rootNode.children.isNotEmpty()) game.exportPgn() else game.exportFen()
                        }
                        val fmt = detectImportFormat(toCopy)
                        writeClipboard(context, fmt.label, toCopy)
                        message = context.getString(R.string.import_copied_format, fmt.label) to false
                    }
                )
            }

            // Row 2: Actions (Analyze Game always shown + auto-detect Load)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ToolbarChip(
                    label = stringResource(R.string.import_analyze_game),
                    active = false,
                    onClick = {
                        onRequestFocus(false)
                        val trimmed = text.trim()
                        val payload = when (detectImportFormat(trimmed)) {
                            ImportFormat.EMPTY -> null
                            ImportFormat.FEN -> "[SetUp \"1\"]\n[FEN \"$trimmed\"]\n\n*"
                            ImportFormat.PGN -> trimmed
                        }
                        onOpenGameAnalyzer(payload)
                    }
                )
                Spacer(modifier = Modifier.weight(1f))
                ToolbarChip(
                    label = stringResource(R.string.common_load),
                    active = true,
                    onClick = {
                        val fmt = detectImportFormat(text)
                        when (fmt) {
                            ImportFormat.EMPTY -> {
                                message = context.getString(R.string.import_paste_first) to true
                            }
                            ImportFormat.FEN -> {
                                game.importFen(text).onSuccess {
                                    onRequestFocus(false)
                                }.onFailure { err ->
                                    message = (err.message ?: context.getString(R.string.import_invalid_fen)) to true
                                }
                            }
                            ImportFormat.PGN -> {
                                game.importPgn(text).onSuccess {
                                    onRequestFocus(false)
                                }.onFailure { err ->
                                    message = (err.message ?: context.getString(R.string.import_invalid_pgn)) to true
                                }
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun ResourceStatsOverlay(
    game: AnalysisGame,
    settings: BoardSettings,
    monitor: ResourceMonitor?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activeMonitor = remember(monitor) { monitor ?: ResourceMonitor() }
    var snapshot by remember { mutableStateOf<ResourceSnapshot?>(null) }

    LaunchedEffect(activeMonitor) {
        snapshot = activeMonitor.sample(context)
        while (true) {
            delay(1000L)
            snapshot = activeMonitor.sample(context)
        }
    }

    val snap = snapshot

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ModalScrimColor)
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(8.dp))
                .background(SurfaceBg)
                .border(1.dp, AccentCyan, RoundedCornerShape(8.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.stats_title),
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                ToolbarChip(label = stringResource(R.string.common_close), active = true, onClick = onDismiss)
            }

            if (snap == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.stats_sampling),
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    // App + Stockfish CPU Usage Card
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(PanelBg)
                            .border(1.dp, BorderColor, RoundedCornerShape(6.dp))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.stats_app_cpu),
                                color = TextMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "${String.format(java.util.Locale.US, "%.1f", snap.appCpuPercent)}%",
                                color = when {
                                    snap.appCpuPercent >= 50f -> ErrorColor
                                    snap.appCpuPercent >= 25f -> Color(0xFFFFB74D)
                                    else -> AccentCyan
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(ChipBg)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth((snap.appCpuPercent / 100f).coerceIn(0.02f, 1f))
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(
                                        when {
                                            snap.appCpuPercent >= 50f -> ErrorColor
                                            snap.appCpuPercent >= 25f -> Color(0xFFFFB74D)
                                            else -> AccentCyan
                                        }
                                    )
                            )
                        }
                        Text(
                            text = "${String.format(java.util.Locale.US, "%.2f", snap.activeCores)} / ${snap.totalCores} cores • " +
                                "SF: ${settings.engineThreads}T, ${settings.engineHashMb}MB • ${game.engineState.name.lowercase()}",
                            color = TextMuted,
                            fontSize = 9.sp,
                            maxLines = 2
                        )
                    }

                    // Battery & Power Card
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(PanelBg)
                            .border(1.dp, BorderColor, RoundedCornerShape(6.dp))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.stats_device_battery),
                                color = TextMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = if (snap.batteryLevelPct >= 0) {
                                    "${snap.batteryLevelPct}% ${
                                        if (snap.isCharging) stringResource(R.string.stats_charging)
                                        else stringResource(R.string.stats_discharging)
                                    }"
                                } else stringResource(R.string.common_unknown),
                                color = TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = stringResource(R.string.stats_power_draw), color = TextMuted, fontSize = 10.sp)
                            val powerText = snap.powerMw?.let { mw ->
                                val ma = snap.currentMa ?: 0f
                                val w = mw / 1000f
                                String.format(java.util.Locale.US, "%.2f W (%.0f mA)", w, ma)
                            } ?: stringResource(R.string.stats_not_reported)
                            Text(
                                text = powerText,
                                color = AccentCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = stringResource(R.string.stats_temp_voltage), color = TextMuted, fontSize = 10.sp)
                            val tempStr = if (!snap.batteryTempC.isNaN()) {
                                String.format(java.util.Locale.US, "%.1f°C", snap.batteryTempC)
                            } else "—"
                            val voltStr = if (snap.voltageV > 0f) {
                                String.format(java.util.Locale.US, "%.2fV", snap.voltageV)
                            } else "—"
                            Text(
                                text = "$tempStr • $voltStr",
                                color = TextPrimary,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = stringResource(R.string.stats_game_session), color = TextMuted, fontSize = 10.sp)
                            val mins = snap.sessionElapsedSec / 60L
                            val secs = snap.sessionElapsedSec % 60L
                            val drainText = snap.sessionBatteryDeltaPct?.let { d ->
                                when {
                                    d > 0 -> " • -$d%"
                                    d < 0 -> " • +${-d}%"
                                    else -> " • 0%"
                                }
                            } ?: ""
                            Text(
                                text = String.format(java.util.Locale.US, "%dm %02ds%s", mins, secs, drainText),
                                color = TextPrimary,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = stringResource(R.string.stats_heap_memory), color = TextMuted, fontSize = 10.sp)
                            Text(
                                text = "${snap.memoryUsedMb} MB",
                                color = TextPrimary,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.stats_tip),
                        color = TextMuted,
                        fontSize = 9.sp,
                        fontStyle = FontStyle.Italic
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberThinkingDots(active: Boolean): Int {
    var dotCount by remember { mutableIntStateOf(1) }
    LaunchedEffect(active) {
        if (!active) {
            dotCount = 1
            return@LaunchedEffect
        }
        while (true) {
            delay(400L)
            dotCount = if (dotCount >= 3) 1 else dotCount + 1
        }
    }
    return dotCount
}

private fun readClipboard(context: Context): String? {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = try {
        if (!cm.hasPrimaryClip()) return null
        cm.primaryClip
    } catch (_: SecurityException) {
        null
    } ?: return null
    if (clip.itemCount <= 0) return null
    val item = clip.getItemAt(0) ?: return null
    val raw = item.text ?: item.coerceToText(context)
    return raw?.toString()?.trim()?.takeIf { it.isNotEmpty() }
}

private fun writeClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
