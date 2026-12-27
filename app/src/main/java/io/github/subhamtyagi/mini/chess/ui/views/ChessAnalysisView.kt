package io.github.subhamtyagi.mini.chess.ui.views

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.subhamtyagi.mini.chess.R
import io.github.subhamtyagi.mini.chess.chess.AnalysisGame
import io.github.subhamtyagi.mini.chess.chess.BoardArrow
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import io.github.subhamtyagi.mini.chess.chess.CapturedSummary
import io.github.subhamtyagi.mini.chess.chess.ChessPosition
import io.github.subhamtyagi.mini.chess.chess.OverlayPanel
import io.github.subhamtyagi.mini.chess.chess.PieceColor
import io.github.subhamtyagi.mini.chess.chess.engine.EngineHelpers
import io.github.subhamtyagi.mini.chess.chess.engine.GameMode
import io.github.subhamtyagi.mini.chess.chess.engine.MoveQuality
import io.github.subhamtyagi.mini.chess.chess.engine.PlaySideChoice
import io.github.subhamtyagi.mini.chess.chess.engine.ResourceMonitor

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
    val focusActive = settings.fullScreenWindow && isFocusMode && !isEditing && game.activePanel == OverlayPanel.NONE
    var showBoardExport by remember { mutableStateOf(false) }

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
                FocusModeBoardContent(
                    game = game,
                    settings = settings,
                    activePosition = activePosition,
                    displayedEngineArrow = displayedEngineArrow,
                    onBoardLongPress = { showBoardExport = true },
                    onExitFocus = onExitFocus
                )
            } else {
                StandardAnalysisContent(
                    game = game,
                    settings = settings,
                    activePosition = activePosition,
                    isEditing = isEditing,
                    treeVersion = treeVersion,
                    captured = captured,
                    showEngineBar = showEngineBar,
                    displayedEngineArrow = displayedEngineArrow,
                    onBoardLongPress = { if (!isEditing) showBoardExport = true },
                    onScanGame = onScanGame
                )
            }
        }

        AnimatedVisibility(
            visible = game.activePanel == OverlayPanel.IMPORT_EXPORT,
            enter = modalEnterTransition(),
            exit = modalExitTransition()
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

        AnimatedVisibility(
            visible = game.activePanel == OverlayPanel.SETTINGS,
            enter = modalEnterTransition(),
            exit = modalExitTransition()
        ) {
            SettingsOverlay(
                settings = settings,
                hasAnnotations = game.arrows.isNotEmpty() || game.circles.isNotEmpty(),
                onClearAnnotations = game::clearAnnotations,
                onOpenPlaySetup = { game.activePanel = OverlayPanel.PLAY_SETUP },
                onDismiss = { game.activePanel = OverlayPanel.NONE }
            )
        }

        AnimatedVisibility(
            visible = game.activePanel == OverlayPanel.PLAY_SETUP,
            enter = modalEnterTransition(),
            exit = modalExitTransition()
        ) {
            PlaySetupOverlay(
                settings = settings,
                onStart = onStartPlay,
                onCancel = { game.activePanel = OverlayPanel.NONE }
            )
        }

        AnimatedVisibility(
            visible = game.activePanel == OverlayPanel.RESOURCE_STATS,
            enter = modalEnterTransition(),
            exit = modalExitTransition()
        ) {
            ResourceStatsOverlay(
                game = game,
                settings = settings,
                monitor = resourceMonitor,
                onDismiss = { game.activePanel = OverlayPanel.NONE }
            )
        }

        AnimatedVisibility(
            visible = showBoardExport && !isEditing,
            enter = modalEnterTransition(),
            exit = modalExitTransition()
        ) {
            BoardExportOverlay(
                game = game,
                settings = settings,
                displayedEngineArrow = displayedEngineArrow,
                onDismiss = { showBoardExport = false }
            )
        }
    }
}

private fun modalEnterTransition() =
    fadeIn(tween(180)) + scaleIn(initialScale = 0.94f, animationSpec = tween(180))

private fun modalExitTransition() =
    fadeOut(tween(140)) + scaleOut(targetScale = 0.94f, animationSpec = tween(140))

@Composable
private fun FocusModeBoardContent(
    game: AnalysisGame,
    settings: BoardSettings,
    activePosition: ChessPosition,
    displayedEngineArrow: BoardArrow?,
    onBoardLongPress: () -> Unit,
    onExitFocus: () -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val boardSide = minOf(maxWidth, (maxHeight - 56.dp).coerceAtLeast(180.dp))
        AnalysisBoard(
            game = game,
            settings = settings,
            activePosition = activePosition,
            isEditing = false,
            displayedEngineArrow = displayedEngineArrow,
            boardSide = boardSide,
            onLongPress = onBoardLongPress
        )

        FocusModeBottomPill(
            game = game,
            sideToMove = activePosition.sideToMove,
            onExitFocus = onExitFocus,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 10.dp)
        )
    }
}

@Composable
private fun FocusModeBottomPill(
    game: AnalysisGame,
    sideToMove: PieceColor,
    onExitFocus: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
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
                .background(if (sideToMove == PieceColor.WHITE) Color.White else Color.Black)
                .border(1.dp, Color(0xFF888888), RoundedCornerShape(2.dp))
        )
        if (game.gameMode == GameMode.PLAY_VS_ENGINE) {
            val activeClock = if (sideToMove == PieceColor.WHITE) game.whiteClockMs else game.blackClockMs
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
            colorFilter = ColorFilter.tint(if (game.canGoBack) Color(0xFFEEEEEE) else Color(0x55AAAAAA)),
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(17.dp))
                .clickable(enabled = game.canGoBack) { game.goBack() }
                .padding(5.dp)
        )
        Image(
            painter = painterResource(id = R.drawable.ic_nav_next),
            contentDescription = stringResource(R.string.cd_nav_next),
            colorFilter = ColorFilter.tint(if (game.canGoForward) Color(0xFFEEEEEE) else Color(0x55AAAAAA)),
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

@Composable
private fun StandardAnalysisContent(
    game: AnalysisGame,
    settings: BoardSettings,
    activePosition: ChessPosition,
    isEditing: Boolean,
    treeVersion: Int,
    captured: CapturedSummary,
    showEngineBar: Boolean,
    displayedEngineArrow: BoardArrow?,
    onBoardLongPress: () -> Unit,
    onScanGame: () -> Unit
) {
    val isFullScreen = settings.fullScreenWindow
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
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                AnalysisBoard(
                    game = game,
                    settings = settings,
                    activePosition = activePosition,
                    isEditing = isEditing,
                    displayedEngineArrow = displayedEngineArrow,
                    boardSide = boardSide,
                    onLongPress = onBoardLongPress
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

            when {
                isEditing -> BoardEditorPanel(
                    game = game,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
                isFullScreen -> {
                    OpeningAndCaptureStrip(game = game, captured = captured)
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
                }
                settings.showMoveList -> MoveListPanel(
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

@Composable
private fun AnalysisBoard(
    game: AnalysisGame,
    settings: BoardSettings,
    activePosition: ChessPosition,
    isEditing: Boolean,
    displayedEngineArrow: BoardArrow?,
    boardSide: Dp,
    onLongPress: () -> Unit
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
        onLongPress = if (isEditing) null else onLongPress,
        modifier = Modifier.size(boardSide)
    )
}
