package io.github.subhamtyagi.mini.chess.ui.views

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import io.github.subhamtyagi.mini.chess.chess.MoveNode
import io.github.subhamtyagi.mini.chess.chess.OverlayPanel
import io.github.subhamtyagi.mini.chess.chess.Piece
import io.github.subhamtyagi.mini.chess.chess.PieceColor
import io.github.subhamtyagi.mini.chess.chess.PieceType

private val PanelBg = Color(0xFF1F1D1A)
private val SurfaceBg = Color(0xFF2B2926)
private val ChipBg = Color(0xFF3A3733)
private val AccentCyan = Color(0xFF00B8D4)
private val ActiveMoveBg = Color(0xFF3692E7)
private val TextPrimary = Color(0xFFEEEEEE)
private val TextMuted = Color(0xFFAFAFAF)
private val CommentColor = Color(0xFF9AC5F4)
private val ErrorColor = Color(0xFFFF6B6B)
private val SuccessColor = Color(0xFF69DB7C)

@Composable
fun ChessAnalysisView(
    game: AnalysisGame,
    settings: BoardSettings = remember { BoardSettings() },
    onRequestFocus: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    // Reading treeVersion ensures Compose recomposes when the variation tree mutates.
    val treeVersion = game.treeVersion
    val isEditing = game.activePanel == OverlayPanel.EDITOR
    val activePosition = if (isEditing) game.editorPosition else game.currentPosition
    val captured = remember(game.currentNode, treeVersion) { game.capturedSummary() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PanelBg)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Board always spans full window width with 1:1 aspect ratio — zero side space.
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
                showCoordinates = settings.showCoordinates,
                highlightLastMove = settings.highlightLastMove,
                showLegalMoves = settings.showLegalMoves,
                isArrowMode = game.isArrowMode && !isEditing,
                arrowColorMode = settings.arrowColorMode,
                arrows = if (isEditing) emptyList() else game.arrows,
                circles = if (isEditing) emptyList() else game.circles,
                onToggleArrow = { from, to ->
                    val color = game.resolveArrowColor(from, settings.arrowColorMode)
                    game.toggleArrow(from, to, color)
                },
                onToggleCircle = { sq ->
                    val color = game.resolveArrowColor(sq, settings.arrowColorMode)
                    game.toggleCircle(sq, color)
                },
                onSquareTap = game::onSquareTap,
                onPieceDrop = game::onPieceDrop,
                onPromotionSelect = game::completePromotion,
                onPromotionCancel = game::cancelPromotion,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
            )

            if (isEditing) {
                BoardEditorPanel(
                    game = game,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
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

        // In-overlay FEN / PGN modal
        if (game.activePanel == OverlayPanel.IMPORT_EXPORT) {
            ImportExportOverlay(
                game = game,
                onRequestFocus = onRequestFocus,
                onDismiss = {
                    onRequestFocus(false)
                    game.activePanel = OverlayPanel.NONE
                }
            )
        }

        // In-overlay Settings modal
        if (game.activePanel == OverlayPanel.SETTINGS) {
            SettingsOverlay(
                settings = settings,
                hasAnnotations = game.arrows.isNotEmpty() || game.circles.isNotEmpty(),
                onClearAnnotations = game::clearAnnotations,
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
        color = if (active) Color.Black else TextPrimary,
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
                        text = "Moves appear here…",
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
                    contentDescription = "Promote variation",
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
                    contentDescription = "Undo move",
                    colorFilter = ColorFilter.tint(ErrorColor),
                    modifier = Modifier.size(16.dp)
                )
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
                    contentDescription = "Erase piece",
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
            ToolbarChip(label = "Start", active = false, onClick = game::editorLoadStart)
            ToolbarChip(label = "Clear", active = false, onClick = game::editorClearBoard)
            Spacer(modifier = Modifier.weight(1f))
            ToolbarChip(label = "Cancel", active = false, onClick = game::closeEditor)
            ToolbarChip(label = "Apply", active = true, onClick = { game.applyEditorPosition() })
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
private fun SettingsOverlay(
    settings: BoardSettings,
    hasAnnotations: Boolean,
    onClearAnnotations: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xE6141311))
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
                    text = "Settings",
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                ToolbarChip(label = "Done", active = true, onClick = onDismiss)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Board Theme",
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
                    label = "Show coordinates",
                    checked = settings.showCoordinates,
                    onCheckedChange = settings::updateShowCoordinates
                )
                SettingToggleRow(
                    label = "Show move list",
                    checked = settings.showMoveList,
                    onCheckedChange = settings::updateShowMoveList
                )
                SettingToggleRow(
                    label = "Highlight last move",
                    checked = settings.highlightLastMove,
                    onCheckedChange = settings::updateHighlightLastMove
                )
                SettingToggleRow(
                    label = "Show legal move dots",
                    checked = settings.showLegalMoves,
                    onCheckedChange = settings::updateShowLegalMoves
                )
                SettingToggleRow(
                    label = "Show turn indicator",
                    checked = settings.showTurnIndicator,
                    onCheckedChange = settings::updateShowTurnIndicator
                )

                Text(
                    text = "Arrow Color (long-press arrow icon clears)",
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
                            label = "Clear",
                            active = false,
                            onClick = onClearAnnotations
                        )
                    }
                }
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

@Composable
private fun ImportExportOverlay(
    game: AnalysisGame,
    onRequestFocus: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf("FEN") }
    var text by remember(mode) {
        mutableStateOf(if (mode == "FEN") game.exportFen() else game.exportPgn())
    }
    var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xE6141311))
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
                ToolbarChip(
                    label = "FEN",
                    active = mode == "FEN",
                    onClick = { mode = "FEN"; message = null }
                )
                ToolbarChip(
                    label = "PGN",
                    active = mode == "PGN",
                    onClick = { mode = "PGN"; message = null }
                )
                Spacer(modifier = Modifier.weight(1f))
                ToolbarChip(label = "Close", active = false, onClick = onDismiss)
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ToolbarChip(
                    label = "Paste",
                    active = false,
                    onClick = {
                        val pasted = readClipboard(context)
                        if (pasted.isNullOrBlank()) {
                            message = "Clipboard is empty" to true
                        } else {
                            text = pasted
                            message = "Pasted from clipboard" to false
                        }
                    }
                )
                ToolbarChip(
                    label = "Copy",
                    active = false,
                    onClick = {
                        writeClipboard(context, mode, text)
                        message = "Copied $mode" to false
                    }
                )
                Spacer(modifier = Modifier.weight(1f))
                ToolbarChip(
                    label = "Load $mode",
                    active = true,
                    onClick = {
                        val result = if (mode == "FEN") game.importFen(text) else game.importPgn(text)
                        result.onSuccess {
                            onRequestFocus(false)
                        }.onFailure { err ->
                            message = (err.message ?: "Invalid $mode") to true
                        }
                    }
                )
            }
        }
    }
}

private fun readClipboard(context: Context): String? {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val item = cm.primaryClip?.getItemAt(0) ?: return null
    return item.coerceToText(context)?.toString()
}

private fun writeClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
