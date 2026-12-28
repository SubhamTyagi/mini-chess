package io.github.subhamtyagi.mini.chess.ui.views

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import io.github.subhamtyagi.mini.chess.chess.PgnGameEntry
import io.github.subhamtyagi.mini.chess.ui.theme.LocalAppTheme

private data class GamePickerRowColors(
    val textPrimary: Color,
    val textMuted: Color,
    val accent: Color,
    val comment: Color,
    val panelBg: Color
)

@Composable
internal fun GamesPickerOverlay(
    games: List<PgnGameEntry>,
    currentGameIndex: Int,
    sourceName: String?,
    onOpenPgnFile: () -> Unit,
    onPastePgn: (String) -> Unit,
    onSelectGame: (PgnGameEntry) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var pasteFeedback by remember { mutableStateOf<String?>(null) }

    val filteredGames = remember(games, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) games
        else games.filter {
            it.title.lowercase().contains(q) || it.subtitle.lowercase().contains(q)
        }
    }

    val theme = LocalAppTheme.current
    val scrimColor = if (theme.isDark) Color(0xE6100F0D) else Color(0xCCECE8DF)
    val rowColors = remember(theme) {
        GamePickerRowColors(
            textPrimary = theme.textPrimary,
            textMuted = theme.textMuted,
            accent = theme.accent,
            comment = theme.comment,
            panelBg = theme.bg
        )
    }
    ModalOverlayCard(
        outerPadding = 12.dp,
        innerPadding = 12.dp,
        cornerRadius = 10.dp,
        spacing = 8.dp,
        scrimColor = scrimColor
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (games.isEmpty()) {
                        stringResource(R.string.analyzer_load_games_title)
                    } else {
                        stringResource(R.string.analyzer_games_count, games.size)
                    },
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                if (!sourceName.isNullOrBlank()) {
                    Text(
                        text = sourceName,
                        color = TextMuted,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                text = stringResource(R.string.common_close),
                color = TextPrimary,
                fontSize = 12.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(ChipBg)
                    .clickable { onDismiss() }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.analyzer_open_pgn),
                color = OnAccentColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(AccentCyan)
                    .clickable { onOpenPgnFile() }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            )
            Text(
                text = stringResource(R.string.analyzer_paste_pgn),
                color = TextPrimary,
                fontSize = 12.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(ChipBg)
                    .clickable {
                        val text = readClipboard(context)
                        if (text.isNullOrBlank()) {
                            pasteFeedback = context.getString(R.string.import_clipboard_empty)
                        } else {
                            pasteFeedback = null
                            onPastePgn(text)
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            )
        }

        pasteFeedback?.let {
            Text(text = it, color = ErrorColor, fontSize = 11.sp)
        }

        if (games.size > 5) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(PanelBg)
                    .border(1.dp, ChipBg, RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp)
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.analyzer_search_hint),
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.SansSerif
                    ),
                    cursorBrush = SolidColor(AccentCyan),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (filteredGames.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (games.isEmpty()) {
                        stringResource(R.string.analyzer_no_pgn_loaded)
                    } else {
                        stringResource(R.string.analyzer_no_matching_games)
                    },
                    color = TextMuted,
                    fontSize = 12.sp
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                items(
                    items = filteredGames,
                    key = { it.index },
                    contentType = { 0 }
                ) { entry ->
                    GamePickerRow(
                        entry = entry,
                        isCurrent = entry.index == currentGameIndex,
                        colors = rowColors,
                        onSelect = { onSelectGame(entry) }
                    )
                }
            }
        }
    }
}

@Composable
private fun GamePickerRow(
    entry: PgnGameEntry,
    isCurrent: Boolean,
    colors: GamePickerRowColors,
    onSelect: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(if (isCurrent) Color(0xFF1B3A42) else colors.panelBg)
            .border(
                width = 1.dp,
                color = if (isCurrent) colors.accent else Color.Transparent,
                shape = RoundedCornerShape(6.dp)
            )
            .clickable { onSelect() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "${entry.index + 1}.",
            color = if (isCurrent) colors.accent else colors.textMuted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(30.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.title,
                color = if (isCurrent) Color.White else colors.textPrimary,
                fontSize = 13.sp,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (entry.subtitle.isNotBlank()) {
                Text(
                    text = entry.subtitle,
                    color = colors.textMuted,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (entry.hasComments) {
            Text(
                text = stringResource(R.string.analyzer_notes_badge),
                color = colors.comment,
                fontSize = 9.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFF1E2630))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            )
        }
    }
}
