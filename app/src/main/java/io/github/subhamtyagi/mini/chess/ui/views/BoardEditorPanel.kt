package io.github.subhamtyagi.mini.chess.ui.views

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.subhamtyagi.mini.chess.R
import io.github.subhamtyagi.mini.chess.chess.AnalysisGame
import io.github.subhamtyagi.mini.chess.chess.Piece
import io.github.subhamtyagi.mini.chess.chess.PieceColor
import io.github.subhamtyagi.mini.chess.chess.PieceType

private val EDITOR_PIECE_ORDER = listOf(
    PieceType.KING,
    PieceType.QUEEN,
    PieceType.ROOK,
    PieceType.BISHOP,
    PieceType.KNIGHT,
    PieceType.PAWN
)

private val WHITE_EDITOR_PIECES = EDITOR_PIECE_ORDER.map { Piece(PieceColor.WHITE, it) }
private val BLACK_EDITOR_PIECES = EDITOR_PIECE_ORDER.map { Piece(PieceColor.BLACK, it) }

@Composable
internal fun BoardEditorPanel(
    game: AnalysisGame,
    modifier: Modifier = Modifier
) {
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
            WHITE_EDITOR_PIECES.forEach { piece ->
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
            BLACK_EDITOR_PIECES.forEach { piece ->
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
