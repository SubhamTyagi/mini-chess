package io.github.subhamtyagi.mini.chess.positionocr

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val OcrBgColor = Color(0xFF181613)
internal val OcrSurfaceColor = Color(0xFF23201C)
internal val OcrCardColor = Color(0xFF2E2A25)
internal val OcrBorderColor = Color(0xFF3E3A34)
internal val OcrAccentCyan = Color(0xFF00B8D4)
internal val OcrTextPrimary = Color(0xFFEEEEEE)
internal val OcrTextMuted = Color(0xFF9E9890)
internal val OcrErrorRed = Color(0xFFFF6B6B)

@Composable
internal fun PositionOcrScreen(
    sourceBitmap: Bitmap?,
    warpedBoard: Bitmap?,
    corners: List<Point2D>?,
    detectionMode: DetectionMode,
    fenBoard: String,
    whiteToMove: Boolean,
    blackAtBottom: Boolean,
    isProcessing: Boolean,
    errorMessage: String?,
    onPickGallery: () -> Unit,
    onTakePhoto: () -> Unit,
    onChangeMode: (DetectionMode) -> Unit,
    onCornersChanged: (List<Point2D>) -> Unit,
    onReRunWithCorners: () -> Unit,
    onFenChanged: (String) -> Unit,
    onSideChanged: (Boolean) -> Unit,
    onBoardFacingChanged: (Boolean) -> Unit,
    onUseFen: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OcrBgColor)
            .systemBarsPadding()
    ) {
        OcrHeader(isProcessing = isProcessing, onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OcrButton(
                    label = stringResource(R.string.ocr_choose_image),
                    primary = sourceBitmap == null,
                    onClick = onPickGallery,
                    modifier = Modifier.weight(1f)
                )
                OcrButton(
                    label = stringResource(R.string.ocr_take_photo),
                    primary = false,
                    onClick = onTakePhoto,
                    modifier = Modifier.weight(1f)
                )
            }

            OcrDetectionModeRow(detectionMode = detectionMode, onChangeMode = onChangeMode)

            errorMessage?.let { msg ->
                Text(
                    text = msg,
                    color = OcrErrorRed,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0x33FF6B6B))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            if (sourceBitmap == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(OcrSurfaceColor)
                        .border(1.dp, OcrBorderColor, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.ocr_empty_hint),
                        color = OcrTextMuted,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.ocr_drag_corners_hint),
                    color = OcrTextMuted,
                    fontSize = 11.sp
                )
                CornerAdjustableImage(
                    bitmap = sourceBitmap,
                    corners = corners,
                    onCornersChanged = onCornersChanged,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(OcrSurfaceColor)
                        .border(1.dp, OcrBorderColor, RoundedCornerShape(8.dp))
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    OcrChip(
                        label = stringResource(R.string.ocr_scan_again),
                        active = true,
                        onClick = onReRunWithCorners
                    )
                }
                if (warpedBoard != null || fenBoard.isNotBlank()) {
                    OcrBoardComparisonRow(warpedBoard = warpedBoard, fenBoard = fenBoard)
                }
                OcrFenEditorCard(
                    fenBoard = fenBoard,
                    whiteToMove = whiteToMove,
                    blackAtBottom = blackAtBottom,
                    onFenChanged = onFenChanged,
                    onSideChanged = onSideChanged,
                    onBoardFacingChanged = onBoardFacingChanged
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(OcrSurfaceColor)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OcrButton(
                label = stringResource(R.string.ocr_cancel),
                primary = false,
                onClick = onBack,
                modifier = Modifier.weight(1f)
            )
            OcrButton(
                label = stringResource(R.string.ocr_use_fen),
                primary = true,
                enabled = fenBoard.isNotBlank() && !isProcessing,
                onClick = onUseFen,
                modifier = Modifier.weight(1.5f)
            )
        }
    }
}

@Composable
private fun OcrHeader(isProcessing: Boolean, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(OcrSurfaceColor)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "←",
            color = OcrTextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable { onBack() }
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
        Text(
            text = stringResource(R.string.ocr_title),
            color = OcrTextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (isProcessing) {
            CircularProgressIndicator(
                color = OcrAccentCyan,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun OcrDetectionModeRow(
    detectionMode: DetectionMode,
    onChangeMode: (DetectionMode) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = stringResource(R.string.ocr_mode_label), color = OcrTextMuted, fontSize = 11.sp)
        DetectionMode.entries.forEach { mode ->
            OcrChip(
                label = stringResource(
                    if (mode == DetectionMode.CORNERS) R.string.ocr_mode_corners else R.string.ocr_mode_contour
                ),
                active = detectionMode == mode,
                onClick = { onChangeMode(mode) }
            )
        }
    }
}

@Composable
private fun OcrBoardComparisonRow(
    warpedBoard: Bitmap?,
    fenBoard: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(text = stringResource(R.string.ocr_cropped_board), color = OcrTextMuted, fontSize = 11.sp)
            val warpedImageBitmap = remember(warpedBoard) { warpedBoard?.asImageBitmap() }
            if (warpedImageBitmap != null) {
                Image(
                    bitmap = warpedImageBitmap,
                    contentDescription = stringResource(R.string.ocr_cropped_board_cd),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .border(1.dp, OcrBorderColor, RoundedCornerShape(6.dp))
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(text = stringResource(R.string.ocr_detected_board), color = OcrTextMuted, fontSize = 11.sp)
            OcrChessboardPreview(
                fen = fenBoard.ifBlank { "8/8/8/8/8/8/8/8" },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun OcrFenEditorCard(
    fenBoard: String,
    whiteToMove: Boolean,
    blackAtBottom: Boolean,
    onFenChanged: (String) -> Unit,
    onSideChanged: (Boolean) -> Unit,
    onBoardFacingChanged: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(OcrSurfaceColor)
            .border(1.dp, OcrBorderColor, RoundedCornerShape(8.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(text = stringResource(R.string.ocr_detected_fen_label), color = OcrTextMuted, fontSize = 11.sp)
        BasicTextField(
            value = fenBoard,
            onValueChange = onFenChanged,
            textStyle = TextStyle(
                color = OcrTextPrimary,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace
            ),
            cursorBrush = SolidColor(OcrAccentCyan),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(OcrBgColor)
                .border(1.dp, OcrBorderColor, RoundedCornerShape(6.dp))
                .padding(8.dp)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(text = stringResource(R.string.ocr_side_to_move), color = OcrTextMuted, fontSize = 11.sp)
            OcrChip(label = stringResource(R.string.ocr_white), active = whiteToMove, onClick = { onSideChanged(true) })
            OcrChip(label = stringResource(R.string.ocr_black), active = !whiteToMove, onClick = { onSideChanged(false) })
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(text = stringResource(R.string.ocr_image_bottom), color = OcrTextMuted, fontSize = 11.sp)
            OcrChip(label = stringResource(R.string.ocr_white), active = !blackAtBottom, onClick = { onBoardFacingChanged(false) })
            OcrChip(label = stringResource(R.string.ocr_black_rotated), active = blackAtBottom, onClick = { onBoardFacingChanged(true) })
        }
        if (blackAtBottom) {
            Text(text = stringResource(R.string.ocr_rotated_hint), color = OcrAccentCyan, fontSize = 10.sp)
        }
    }
}

@Composable
private fun OcrButton(
    label: String,
    primary: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = when {
        !enabled -> OcrCardColor.copy(alpha = 0.45f)
        primary -> OcrAccentCyan
        else -> OcrCardColor
    }
    val fg = when {
        !enabled -> OcrTextMuted
        primary -> Color.Black
        else -> OcrTextPrimary
    }
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, if (primary && enabled) OcrAccentCyan else OcrBorderColor, RoundedCornerShape(8.dp))
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(text = label, color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun OcrChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Text(
        text = label,
        color = if (active) Color.Black else OcrTextPrimary,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(if (active) OcrAccentCyan else OcrCardColor)
            .border(1.dp, if (active) OcrAccentCyan else OcrBorderColor, RoundedCornerShape(5.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 5.dp)
    )
}
