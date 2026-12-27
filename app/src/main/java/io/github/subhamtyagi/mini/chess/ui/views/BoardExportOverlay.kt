package io.github.subhamtyagi.mini.chess.ui.views

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.subhamtyagi.mini.chess.R
import io.github.subhamtyagi.mini.chess.chess.AnalysisGame
import io.github.subhamtyagi.mini.chess.chess.BoardArrow
import io.github.subhamtyagi.mini.chess.chess.BoardSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun BoardExportOverlay(
    game: AnalysisGame,
    settings: BoardSettings,
    displayedEngineArrow: BoardArrow?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hasMoves = game.rootNode.children.isNotEmpty()

    fun renderCurrentBoard() = BoardExporter.renderBoardBitmap(
        context = context,
        position = game.currentPosition,
        boardTheme = settings.boardTheme,
        isFlipped = game.isFlipped,
        lastMove = game.lastMove,
        highlightLastMove = settings.highlightLastMove,
        checkSquare = game.checkSquare(),
        showCoordinates = settings.showCoordinates,
        arrows = game.arrows,
        circles = game.circles,
        engineArrow = displayedEngineArrow
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ModalScrimColor)
            .clickable { onDismiss() }
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(SurfaceBg)
                .border(1.dp, AccentCyan, RoundedCornerShape(10.dp))
                .clickable(enabled = false) {}
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.export_board_title),
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.weight(1f))
                ToolbarChip(
                    label = stringResource(R.string.common_close),
                    active = false,
                    onClick = onDismiss
                )
            }

            if (hasMoves) {
                ExportActionRow(
                    title = stringResource(R.string.export_pgn_label),
                    primaryLabel = stringResource(R.string.common_copy),
                    secondaryLabel = stringResource(R.string.export_share),
                    onPrimary = {
                        writeClipboard(context, "PGN", game.exportPgn())
                        Toast.makeText(context, context.getString(R.string.export_copied_pgn), Toast.LENGTH_SHORT).show()
                        onDismiss()
                    },
                    onSecondary = {
                        val pgn = game.exportPgn()
                        onDismiss()
                        BoardExporter.shareText(context, "PGN", pgn).onFailure {
                            Toast.makeText(context, context.getString(R.string.export_share_failed), Toast.LENGTH_SHORT).show()
                        }
                    }
                )
            }

            ExportActionRow(
                title = stringResource(R.string.export_fen_label),
                primaryLabel = stringResource(R.string.common_copy),
                secondaryLabel = stringResource(R.string.export_share),
                onPrimary = {
                    writeClipboard(context, "FEN", game.exportFen())
                    Toast.makeText(context, context.getString(R.string.export_copied_fen), Toast.LENGTH_SHORT).show()
                    onDismiss()
                },
                onSecondary = {
                    val fen = game.exportFen()
                    onDismiss()
                    BoardExporter.shareText(context, "FEN", fen).onFailure {
                        Toast.makeText(context, context.getString(R.string.export_share_failed), Toast.LENGTH_SHORT).show()
                    }
                }
            )

            ExportActionRow(
                title = stringResource(R.string.export_image_label),
                primaryLabel = stringResource(R.string.export_save),
                secondaryLabel = stringResource(R.string.export_share),
                onPrimary = {
                    onDismiss()
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            val bmp = renderCurrentBoard()
                            try {
                                BoardExporter.saveBoardImageToGallery(context, bmp)
                            } finally {
                                bmp.recycle()
                            }
                        }
                        val msgRes = if (result.isSuccess) R.string.export_image_saved else R.string.export_image_save_failed
                        Toast.makeText(context, context.getString(msgRes), Toast.LENGTH_SHORT).show()
                    }
                },
                onSecondary = {
                    onDismiss()
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            val bmp = renderCurrentBoard()
                            try {
                                BoardExporter.shareBoardImage(context, bmp)
                            } finally {
                                bmp.recycle()
                            }
                        }
                        result.onFailure {
                            Toast.makeText(context, context.getString(R.string.export_share_failed), Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun ExportActionRow(
    title: String,
    primaryLabel: String,
    secondaryLabel: String,
    onPrimary: () -> Unit,
    onSecondary: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(PanelBg)
            .border(1.dp, BorderColor, RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = title,
            color = TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        ToolbarChip(label = secondaryLabel, active = false, onClick = onSecondary)
        ToolbarChip(label = primaryLabel, active = true, onClick = onPrimary)
    }
}
