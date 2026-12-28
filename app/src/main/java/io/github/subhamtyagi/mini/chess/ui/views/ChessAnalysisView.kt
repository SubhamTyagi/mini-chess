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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Constraints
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
    val isEditing = game.activePanel == OverlayPanel.EDITOR
    val showEngineBar = !isEditing && (
        game.gameMode == GameMode.PLAY_VS_ENGINE ||
            (settings.engineEnabled && settings.showEngineLines)
        )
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
                    onBoardLongPress = { showBoardExport = true },
                    onExitFocus = onExitFocus
                )
            } else {
                StandardAnalysisContent(
                    game = game,
                    settings = settings,
                    isEditing = isEditing,
                    showEngineBar = showEngineBar,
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
            val displayedEngineArrow = when {
                isEditing -> null
                game.gameMode == GameMode.PLAY_VS_ENGINE -> game.hintArrow
                settings.engineEnabled && settings.showEngineArrow -> game.engineArrow
                else -> null
            }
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
    onBoardLongPress: () -> Unit,
    onExitFocus: () -> Unit
) {
    Layout(
        modifier = Modifier.fillMaxSize(),
        content = {
            AnalysisBoard(
                game = game,
                settings = settings,
                isEditing = false,
                onLongPress = onBoardLongPress,
                modifier = Modifier.layoutId("board")
            )

            FocusModeStatusPill(
                game = game,
                onExitFocus = onExitFocus,
                modifier = Modifier
                    .layoutId("pill")
                    .padding(bottom = 10.dp)
            )
        }
    ) { measurables, constraints ->
        val minBoardPx = 180.dp.roundToPx().coerceAtMost(constraints.maxHeight)
        val boardSidePx = minOf(
            constraints.maxWidth,
            (constraints.maxHeight - 56.dp.roundToPx()).coerceAtLeast(minBoardPx)
        ).coerceAtMost(constraints.maxHeight).coerceAtLeast(0)

        val boardMeasurable = measurables.first { it.layoutId == "board" }
        val pillMeasurable = measurables.first { it.layoutId == "pill" }
        val boardPlaceable = boardMeasurable.measure(Constraints.fixed(boardSidePx, boardSidePx))
        val pillPlaceable = pillMeasurable.measure(
            constraints.copy(minWidth = 0, minHeight = 0)
        )

        layout(constraints.maxWidth, constraints.maxHeight) {
            boardPlaceable.place(
                x = (constraints.maxWidth - boardPlaceable.width) / 2,
                y = (constraints.maxHeight - boardPlaceable.height) / 2
            )
            pillPlaceable.place(
                x = (constraints.maxWidth - pillPlaceable.width) / 2,
                y = (constraints.maxHeight - pillPlaceable.height).coerceAtLeast(0)
            )
        }
    }
}

@Composable
private fun FocusModeStatusPill(
    game: AnalysisGame,
    onExitFocus: () -> Unit,
    modifier: Modifier = Modifier
) {
    FocusModeBottomPill(
        game = game,
        sideToMove = game.currentPosition.sideToMove,
        onExitFocus = onExitFocus,
        modifier = modifier
    )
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
        val canGoBack = game.canGoBack
        val canGoForward = game.canGoForward
        Image(
            painter = painterResource(id = R.drawable.ic_nav_prev),
            contentDescription = stringResource(R.string.cd_nav_prev),
            colorFilter = ColorFilter.tint(if (canGoBack) Color(0xFFEEEEEE) else Color(0x55AAAAAA)),
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(17.dp))
                .clickable(enabled = canGoBack) { game.goBack() }
                .padding(5.dp)
        )
        Image(
            painter = painterResource(id = R.drawable.ic_nav_next),
            contentDescription = stringResource(R.string.cd_nav_next),
            colorFilter = ColorFilter.tint(if (canGoForward) Color(0xFFEEEEEE) else Color(0x55AAAAAA)),
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(17.dp))
                .clickable(enabled = canGoForward) { game.goForward() }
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
    isEditing: Boolean,
    showEngineBar: Boolean,
    onBoardLongPress: () -> Unit,
    onScanGame: () -> Unit
) {
    val isFullScreen = settings.fullScreenWindow
    val showMoveList = settings.showMoveList
    val engineBarHeight = if (isFullScreen) 34.dp else 24.dp
    val extraBelowBoard = (if (showEngineBar) engineBarHeight else 0.dp) +
        when {
            isEditing -> 132.dp
            isFullScreen && showMoveList -> 160.dp
            showMoveList -> 28.dp
            else -> 0.dp
        }
    val centerBoardOnly = isFullScreen && !isEditing && !showMoveList
    val bodyFillsRemaining = isEditing || isFullScreen

    Layout(
        modifier = Modifier.fillMaxSize(),
        content = {
            AnalysisBoard(
                game = game,
                settings = settings,
                isEditing = isEditing,
                onLongPress = onBoardLongPress,
                modifier = Modifier.layoutId("board")
            )

            if (showEngineBar) {
                EngineStrip(
                    game = game,
                    settings = settings,
                    modifier = Modifier
                        .height(engineBarHeight)
                        .layoutId("engine")
                )
            }

            when {
                isEditing -> BoardEditorPanel(
                    game = game,
                    modifier = Modifier.layoutId("body")
                )
                isFullScreen -> StandardFullScreenBody(
                    game = game,
                    settings = settings,
                    onScanGame = onScanGame,
                    modifier = Modifier.layoutId("body")
                )
                showMoveList -> StandardCompactMoveList(
                    game = game,
                    modifier = Modifier.layoutId("body")
                )
            }
        }
    ) { measurables, constraints ->
        val minBoardPx = 180.dp.roundToPx().coerceAtMost(constraints.maxHeight)
        val boardSidePx = if (isFullScreen) {
            minOf(
                constraints.maxWidth,
                (constraints.maxHeight - extraBelowBoard.roundToPx()).coerceAtLeast(minBoardPx)
            )
        } else {
            minOf(constraints.maxWidth, constraints.maxHeight)
        }.coerceAtMost(constraints.maxHeight).coerceAtLeast(0)

        var boardMeasurable: Measurable? = null
        var engineMeasurable: Measurable? = null
        var bodyMeasurable: Measurable? = null
        for (m in measurables) {
            when (m.layoutId) {
                "board" -> boardMeasurable = m
                "engine" -> engineMeasurable = m
                "body" -> bodyMeasurable = m
            }
        }

        val boardPlaceable = boardMeasurable?.measure(Constraints.fixed(boardSidePx, boardSidePx))
        var usedHeight = boardPlaceable?.height ?: 0
        val enginePlaceable = engineMeasurable?.measure(
            Constraints.fixed(
                constraints.maxWidth,
                engineBarHeight.roundToPx().coerceAtMost((constraints.maxHeight - usedHeight).coerceAtLeast(0))
            )
        )
        usedHeight += enginePlaceable?.height ?: 0

        val remainingHeight = (constraints.maxHeight - usedHeight).coerceAtLeast(0)
        val bodyPlaceable = bodyMeasurable?.measure(
            if (bodyFillsRemaining) {
                Constraints.fixed(constraints.maxWidth, remainingHeight)
            } else {
                constraints.copy(
                    minWidth = constraints.maxWidth,
                    maxWidth = constraints.maxWidth,
                    minHeight = 0,
                    maxHeight = remainingHeight
                )
            }
        )
        val totalHeight = usedHeight + (bodyPlaceable?.height ?: 0)

        layout(constraints.maxWidth, constraints.maxHeight) {
            var y = if (centerBoardOnly) ((constraints.maxHeight - totalHeight) / 2).coerceAtLeast(0) else 0
            if (boardPlaceable != null) {
                boardPlaceable.place((constraints.maxWidth - boardPlaceable.width) / 2, y)
                y += boardPlaceable.height
            }
            if (enginePlaceable != null) {
                enginePlaceable.place(0, y)
                y += enginePlaceable.height
            }
            bodyPlaceable?.place(0, y)
        }
    }
}

@Composable
private fun StandardFullScreenBody(
    game: AnalysisGame,
    settings: BoardSettings,
    onScanGame: () -> Unit,
    modifier: Modifier = Modifier
) {
    val treeVersion = game.treeVersion
    val captured = remember(game.activeNode, treeVersion) { game.capturedSummary() }
    Column(modifier = modifier) {
        OpeningAndCaptureStrip(game = game, captured = captured)
        StandardMoveEvalBanner(game = game)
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
}

@Composable
private fun StandardMoveEvalBanner(game: AnalysisGame) {
    val activeNode = game.activeNode
    val curEval = game.nodeEvals[activeNode.id]
    val parentEval = activeNode.parent?.let { game.nodeEvals[it.id] }
    val activeEval = remember(activeNode.id, curEval, parentEval) {
        game.evalResultFor(activeNode)
    }
    if (activeEval != null && activeNode.move != null && activeEval.quality != MoveQuality.GOOD) {
        MoveEvalDetailBanner(
            moveSan = activeNode.san,
            eval = activeEval,
            onPlayBest = { uci -> game.playMoveFromUci(uci) }
        )
    }
}

@Composable
private fun StandardCompactMoveList(
    game: AnalysisGame,
    modifier: Modifier = Modifier
) {
    val treeVersion = game.treeVersion
    val captured = remember(game.activeNode, treeVersion) { game.capturedSummary() }
    MoveListPanel(
        game = game,
        treeVersion = treeVersion,
        materialAdvantage = captured.materialAdvantage,
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
    )
}

@Composable
private fun AnalysisBoard(
    game: AnalysisGame,
    settings: BoardSettings,
    isEditing: Boolean,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activePosition = if (isEditing) game.editorPosition else game.currentPosition
    val arrows = if (isEditing) emptyList() else game.arrows
    val arrowDrawMode = game.arrowDrawMode
    val arrowRuleSnapshot = remember(activePosition, arrows, arrowDrawMode, isEditing) {
        if (isEditing) null else game.arrowRuleSnapshot()
    }
    val checkSquare = remember(activePosition, isEditing) {
        if (isEditing) null else game.checkSquare()
    }
    val displayedEngineArrow = when {
        isEditing -> null
        game.gameMode == GameMode.PLAY_VS_ENGINE -> game.hintArrow
        settings.engineEnabled && settings.showEngineArrow -> game.engineArrow
        else -> null
    }
    ChessBoardView(
        position = activePosition,
        isFlipped = game.isFlipped,
        selectedSquare = if (isEditing) null else game.selectedSquare,
        legalMoves = if (isEditing) emptyList() else game.legalTargets,
        lastMove = if (isEditing) null else game.lastMove,
        checkSquare = checkSquare,
        pendingPromotion = game.pendingPromotion,
        isEditorMode = isEditing,
        boardTheme = settings.boardTheme,
        moveAnimation = settings.moveAnimation,
        showCoordinates = settings.showCoordinates,
        highlightLastMove = settings.highlightLastMove,
        showLegalMoves = settings.showLegalMoves,
        isArrowMode = game.isArrowMode && !isEditing,
        arrowColorMode = settings.arrowColorMode,
        arrows = arrows,
        circles = if (isEditing) emptyList() else game.circles,
        arrowRuleSnapshot = arrowRuleSnapshot,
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
        modifier = modifier
    )
}
