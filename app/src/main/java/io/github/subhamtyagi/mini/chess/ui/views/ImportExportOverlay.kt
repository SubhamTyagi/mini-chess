package io.github.subhamtyagi.mini.chess.ui.views

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.subhamtyagi.mini.chess.R
import io.github.subhamtyagi.mini.chess.chess.AnalysisGame
import io.github.subhamtyagi.mini.chess.chess.ChessPosition
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
internal fun ImportExportOverlay(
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
        onDispose { onRequestFocus(false) }
    }

    ModalOverlayCard(innerPadding = 8.dp) {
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
                        if (focusState.isFocused) onRequestFocus(true)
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
                        val pasted = readClipboardWithRetry(context)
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

        // Row 2: Actions (Analyze Game + auto-detect Load)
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
                    onOpenGameAnalyzer(buildAnalyzerPayload(text))
                }
            )
            Spacer(modifier = Modifier.weight(1f))
            ToolbarChip(
                label = stringResource(R.string.common_load),
                active = true,
                onClick = {
                    loadImportedText(
                        context = context,
                        game = game,
                        text = text,
                        onSuccess = { onRequestFocus(false) },
                        onError = { message = it to true }
                    )
                }
            )
        }
    }
}

/** Wait briefly for Android to grant window focus after clearing FLAG_NOT_FOCUSABLE. */
private suspend fun readClipboardWithRetry(context: Context): String? {
    repeat(8) {
        val pasted = readClipboard(context)
        if (!pasted.isNullOrBlank()) return pasted
        delay(50L)
    }
    return null
}

private fun buildAnalyzerPayload(raw: String): String? {
    val trimmed = raw.trim()
    return when (detectImportFormat(trimmed)) {
        ImportFormat.EMPTY -> null
        ImportFormat.FEN -> "[SetUp \"1\"]\n[FEN \"$trimmed\"]\n\n*"
        ImportFormat.PGN -> trimmed
    }
}

private fun loadImportedText(
    context: Context,
    game: AnalysisGame,
    text: String,
    onSuccess: () -> Unit,
    onError: (String) -> Unit
) {
    when (detectImportFormat(text)) {
        ImportFormat.EMPTY -> onError(context.getString(R.string.import_paste_first))
        ImportFormat.FEN -> game.importFen(text)
            .onSuccess { onSuccess() }
            .onFailure { err -> onError(err.message ?: context.getString(R.string.import_invalid_fen)) }
        ImportFormat.PGN -> game.importPgn(text)
            .onSuccess { onSuccess() }
            .onFailure { err -> onError(err.message ?: context.getString(R.string.import_invalid_pgn)) }
    }
}
