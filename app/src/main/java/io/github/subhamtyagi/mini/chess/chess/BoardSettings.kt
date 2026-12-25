package io.github.subhamtyagi.mini.chess.chess

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

enum class BoardTheme(
    val displayName: String,
    val lightSquare: Color,
    val darkSquare: Color,
    val lastMoveLight: Color,
    val lastMoveDark: Color
) {
    BROWN(
        displayName = "Brown",
        lightSquare = Color(0xFFF0D9B5),
        darkSquare = Color(0xFFB58863),
        lastMoveLight = Color(0xFFCDD26A),
        lastMoveDark = Color(0xFFAAA23B)
    ),
    GREEN(
        displayName = "Green",
        lightSquare = Color(0xFFEEEED2),
        darkSquare = Color(0xFF769656),
        lastMoveLight = Color(0xFFF6F669),
        lastMoveDark = Color(0xFFBACA2B)
    ),
    BLUE(
        displayName = "Blue",
        lightSquare = Color(0xFFDEE3E6),
        darkSquare = Color(0xFF8CA2AD),
        lastMoveLight = Color(0xFFCDD26A),
        lastMoveDark = Color(0xFF93AC6C)
    ),
    SLATE(
        displayName = "Slate",
        lightSquare = Color(0xFFD8D8D8),
        darkSquare = Color(0xFF787878),
        lastMoveLight = Color(0xFFC2CE6B),
        lastMoveDark = Color(0xFF8D9852)
    );

    companion object {
        fun fromName(name: String?): BoardTheme =
            entries.firstOrNull { it.name == name } ?: BROWN
    }
}

class BoardSettings(context: Context? = null) {
    private val prefs = context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var boardTheme by mutableStateOf(
        BoardTheme.fromName(prefs?.getString(KEY_THEME, BoardTheme.BROWN.name))
    )
        private set

    var showCoordinates by mutableStateOf(prefs?.getBoolean(KEY_COORDS, true) ?: true)
        private set

    var showMoveList by mutableStateOf(prefs?.getBoolean(KEY_MOVE_LIST, true) ?: true)
        private set

    var highlightLastMove by mutableStateOf(prefs?.getBoolean(KEY_LAST_MOVE, true) ?: true)
        private set

    var showLegalMoves by mutableStateOf(prefs?.getBoolean(KEY_LEGAL_MOVES, true) ?: true)
        private set

    var showTurnIndicator by mutableStateOf(prefs?.getBoolean(KEY_TURN_INDICATOR, true) ?: true)
        private set

    var arrowColorMode by mutableStateOf(
        ArrowColorMode.fromName(prefs?.getString(KEY_ARROW_COLOR, ArrowColorMode.AUTO.name))
    )
        private set

    var savedBoardSidePx by mutableStateOf(prefs?.getInt(KEY_BOARD_SIDE_PX, -1) ?: -1)
        private set

    var savedWindowX by mutableStateOf(prefs?.getInt(KEY_WINDOW_X, -1) ?: -1)
        private set

    var savedWindowY by mutableStateOf(prefs?.getInt(KEY_WINDOW_Y, -1) ?: -1)
        private set

    fun updateTheme(theme: BoardTheme) {
        boardTheme = theme
        prefs?.edit()?.putString(KEY_THEME, theme.name)?.apply()
    }

    fun updateShowCoordinates(value: Boolean) {
        showCoordinates = value
        prefs?.edit()?.putBoolean(KEY_COORDS, value)?.apply()
    }

    fun updateShowMoveList(value: Boolean) {
        showMoveList = value
        prefs?.edit()?.putBoolean(KEY_MOVE_LIST, value)?.apply()
    }

    fun updateHighlightLastMove(value: Boolean) {
        highlightLastMove = value
        prefs?.edit()?.putBoolean(KEY_LAST_MOVE, value)?.apply()
    }

    fun updateShowLegalMoves(value: Boolean) {
        showLegalMoves = value
        prefs?.edit()?.putBoolean(KEY_LEGAL_MOVES, value)?.apply()
    }

    fun updateShowTurnIndicator(value: Boolean) {
        showTurnIndicator = value
        prefs?.edit()?.putBoolean(KEY_TURN_INDICATOR, value)?.apply()
    }

    fun updateArrowColorMode(mode: ArrowColorMode) {
        arrowColorMode = mode
        prefs?.edit()?.putString(KEY_ARROW_COLOR, mode.name)?.apply()
    }

    fun saveWindowSize(boardSidePx: Int) {
        savedBoardSidePx = boardSidePx
        prefs?.edit()?.putInt(KEY_BOARD_SIDE_PX, boardSidePx)?.apply()
    }

    fun saveWindowPosition(x: Int, y: Int) {
        savedWindowX = x
        savedWindowY = y
        prefs?.edit()
            ?.putInt(KEY_WINDOW_X, x)
            ?.putInt(KEY_WINDOW_Y, y)
            ?.apply()
    }

    companion object {
        private const val PREFS_NAME = "mini_chess_settings"
        private const val KEY_THEME = "board_theme"
        private const val KEY_COORDS = "show_coordinates"
        private const val KEY_MOVE_LIST = "show_move_list"
        private const val KEY_LAST_MOVE = "highlight_last_move"
        private const val KEY_LEGAL_MOVES = "show_legal_moves"
        private const val KEY_TURN_INDICATOR = "show_turn_indicator"
        private const val KEY_ARROW_COLOR = "arrow_color_mode"
        private const val KEY_BOARD_SIDE_PX = "window_board_side_px"
        private const val KEY_WINDOW_X = "window_x"
        private const val KEY_WINDOW_Y = "window_y"
    }
}
