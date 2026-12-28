package io.github.subhamtyagi.mini.chess.chess

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import io.github.subhamtyagi.mini.chess.chess.engine.EngineHelpers
import io.github.subhamtyagi.mini.chess.chess.engine.EngineStrengthMode
import io.github.subhamtyagi.mini.chess.chess.engine.PlayTimeControlMode

enum class AppTheme(
    val displayName: String,
    val bg: Color,
    val surface: Color,
    val card: Color,
    val border: Color,
    val accent: Color,
    val onAccent: Color,
    val activeMove: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val comment: Color,
    val isDark: Boolean = true
) {
    MIDNIGHT(
        displayName = "Midnight",
        bg = Color(0xFF161512),
        surface = Color(0xFF262421),
        card = Color(0xFF33312E),
        border = Color(0xFF3E3B37),
        accent = Color(0xFF00B8D4),
        onAccent = Color(0xFF000000),
        activeMove = Color(0xFF3692E7),
        textPrimary = Color(0xFFEEEEEE),
        textMuted = Color(0xFFAAAAAA),
        comment = Color(0xFF9AC5F4)
    ),
    OCEAN(
        displayName = "Ocean",
        bg = Color(0xFF0E1726),
        surface = Color(0xFF162235),
        card = Color(0xFF21314A),
        border = Color(0xFF2E4363),
        accent = Color(0xFF38BDF8),
        onAccent = Color(0xFF041320),
        activeMove = Color(0xFF2563EB),
        textPrimary = Color(0xFFF1F5F9),
        textMuted = Color(0xFF94A3B8),
        comment = Color(0xFF7DD3FC)
    ),
    FOREST(
        displayName = "Forest",
        bg = Color(0xFF111A14),
        surface = Color(0xFF1A281F),
        card = Color(0xFF263A2D),
        border = Color(0xFF35503E),
        accent = Color(0xFF4ADE80),
        onAccent = Color(0xFF05210E),
        activeMove = Color(0xFF2E7D32),
        textPrimary = Color(0xFFECFDF5),
        textMuted = Color(0xFF9BB3A3),
        comment = Color(0xFF86EFAC)
    ),
    WARM_AMBER(
        displayName = "Amber",
        bg = Color(0xFF1A1410),
        surface = Color(0xFF28201A),
        card = Color(0xFF3A2E25),
        border = Color(0xFF4E3F33),
        accent = Color(0xFFFFB74D),
        onAccent = Color(0xFF1F1200),
        activeMove = Color(0xFFD97706),
        textPrimary = Color(0xFFFFF8EE),
        textMuted = Color(0xFFC4B19C),
        comment = Color(0xFFFFD180)
    ),
    LIGHT(
        displayName = "Light",
        bg = Color(0xFFF4F1EA),
        surface = Color(0xFFFFFFFF),
        card = Color(0xFFE7E2D8),
        border = Color(0xFFD0C9BC),
        accent = Color(0xFF0E7490),
        onAccent = Color(0xFFFFFFFF),
        activeMove = Color(0xFF2563EB),
        textPrimary = Color(0xFF1F2328),
        textMuted = Color(0xFF5F6672),
        comment = Color(0xFF1D4ED8),
        isDark = false
    );

    companion object {
        fun fromName(name: String?): AppTheme =
            entries.firstOrNull { it.name == name } ?: MIDNIGHT
    }
}

enum class PgnColorPalette(
    val displayName: String,
    val surface: Color,
    val commentBg: Color,
    val border: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val comment: Color,
    val activeMoveBg: Color,
    val activeMoveText: Color,
    val accent: Color
) {
    AUTO(
        displayName = "Theme",
        surface = Color(0xFF262421),
        commentBg = Color(0xFF33312E),
        border = Color(0xFF3E3B37),
        textPrimary = Color(0xFFEEEEEE),
        textMuted = Color(0xFFAAAAAA),
        comment = Color(0xFF9AC5F4),
        activeMoveBg = Color(0xFF3692E7),
        activeMoveText = Color(0xFFFFFFFF),
        accent = Color(0xFF00B8D4)
    ),
    PAPER(
        displayName = "Paper",
        surface = Color(0xFFFAF6EE),
        commentBg = Color(0xFFEDE5D4),
        border = Color(0xFFD6CCB8),
        textPrimary = Color(0xFF231F1B),
        textMuted = Color(0xFF665D53),
        comment = Color(0xFF1D4ED8),
        activeMoveBg = Color(0xFF2563EB),
        activeMoveText = Color(0xFFFFFFFF),
        accent = Color(0xFF0E7490)
    ),
    SEPIA(
        displayName = "Sepia",
        surface = Color(0xFFF2E5CE),
        commentBg = Color(0xFFE4D2B4),
        border = Color(0xFFCBB693),
        textPrimary = Color(0xFF2F2216),
        textMuted = Color(0xFF705B45),
        comment = Color(0xFF8A4113),
        activeMoveBg = Color(0xFFB45309),
        activeMoveText = Color(0xFFFFFFFF),
        accent = Color(0xFF9A3412)
    ),
    SLATE(
        displayName = "Slate",
        surface = Color(0xFF18202B),
        commentBg = Color(0xFF222E3D),
        border = Color(0xFF334155),
        textPrimary = Color(0xFFE8EEF5),
        textMuted = Color(0xFF94A3B8),
        comment = Color(0xFF7DD3FC),
        activeMoveBg = Color(0xFF0284C7),
        activeMoveText = Color(0xFFFFFFFF),
        accent = Color(0xFF38BDF8)
    ),
    FOREST(
        displayName = "Forest",
        surface = Color(0xFF132018),
        commentBg = Color(0xFF1E3225),
        border = Color(0xFF2F4C3A),
        textPrimary = Color(0xFFE8F7EE),
        textMuted = Color(0xFF95B6A1),
        comment = Color(0xFF86EFAC),
        activeMoveBg = Color(0xFF2E7D32),
        activeMoveText = Color(0xFFFFFFFF),
        accent = Color(0xFF4ADE80)
    ),
    AMBER(
        displayName = "Amber",
        surface = Color(0xFF1F1813),
        commentBg = Color(0xFF2E241C),
        border = Color(0xFF4A392C),
        textPrimary = Color(0xFFFFF4E4),
        textMuted = Color(0xFFC5B09B),
        comment = Color(0xFFFFD180),
        activeMoveBg = Color(0xFFD97706),
        activeMoveText = Color(0xFFFFFFFF),
        accent = Color(0xFFFFB74D)
    ),
    CONTRAST(
        displayName = "Contrast",
        surface = Color(0xFF0A0A0A),
        commentBg = Color(0xFF1B1B1B),
        border = Color(0xFF3A3A3A),
        textPrimary = Color(0xFFFFFFFF),
        textMuted = Color(0xFFBDBDBD),
        comment = Color(0xFFFFE066),
        activeMoveBg = Color(0xFF00ACC1),
        activeMoveText = Color(0xFF000000),
        accent = Color(0xFF00E5FF)
    );

    companion object {
        fun fromName(name: String?): PgnColorPalette =
            entries.firstOrNull { it.name == name } ?: AUTO
    }
}

enum class MoveAnimationType(val displayName: String, val durationMs: Int) {
    SLIDE("Slide", 170),
    SPRING("Spring", 260),
    FADE("Fade", 160),
    NONE("Off", 0);

    companion object {
        fun fromName(name: String?): MoveAnimationType =
            entries.firstOrNull { it.name == name } ?: SLIDE
    }
}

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

    var appTheme by mutableStateOf(
        AppTheme.fromName(prefs?.getString(KEY_APP_THEME, AppTheme.MIDNIGHT.name))
    )
        private set

    var moveAnimation by mutableStateOf(
        MoveAnimationType.fromName(prefs?.getString(KEY_MOVE_ANIMATION, MoveAnimationType.SLIDE.name))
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

    var engineEnabled by mutableStateOf(prefs?.getBoolean(KEY_ENGINE_ENABLED, false) ?: false)
        private set

    var engineDepth by mutableStateOf(prefs?.getInt(KEY_ENGINE_DEPTH, 16) ?: 16)
        private set

    var engineMultiPv by mutableStateOf(prefs?.getInt(KEY_ENGINE_MULTIPV, 2) ?: 2)
        private set

    var engineThreads by mutableStateOf(
        prefs?.getInt(KEY_ENGINE_THREADS, defaultThreads()) ?: defaultThreads()
    )
        private set

    var engineHashMb by mutableStateOf(prefs?.getInt(KEY_ENGINE_HASH, 64) ?: 64)
        private set

    var showEvalBar by mutableStateOf(prefs?.getBoolean(KEY_SHOW_EVAL_BAR, true) ?: true)
        private set

    var showEngineArrow by mutableStateOf(prefs?.getBoolean(KEY_SHOW_ENGINE_ARROW, true) ?: true)
        private set

    var showEngineLines by mutableStateOf(prefs?.getBoolean(KEY_SHOW_ENGINE_LINES, true) ?: true)
        private set

    var engineStrengthMode by mutableStateOf(
        EngineStrengthMode.fromName(prefs?.getString(KEY_STRENGTH_MODE, EngineStrengthMode.ELO.name))
    )
        private set

    var engineElo by mutableStateOf(prefs?.getInt(KEY_ENGINE_ELO, 1800) ?: 1800)
        private set

    var engineSkillLevel by mutableStateOf(prefs?.getInt(KEY_ENGINE_SKILL, 10) ?: 10)
        private set

    var playTimeControlMode by mutableStateOf(
        PlayTimeControlMode.fromName(prefs?.getString(KEY_TIME_CONTROL_MODE, PlayTimeControlMode.MOVE_TIME.name))
    )
        private set

    var engineMoveTimeMs by mutableStateOf(prefs?.getLong(KEY_ENGINE_MOVE_TIME, 1500L) ?: 1500L)
        private set

    var enginePlayDepth by mutableStateOf(prefs?.getInt(KEY_ENGINE_PLAY_DEPTH, 12) ?: 12)
        private set

    var engineClockPresetIndex by mutableStateOf(
        (prefs?.getInt(KEY_ENGINE_CLOCK_PRESET, 2) ?: 2)
            .coerceIn(0, EngineHelpers.CLOCK_PRESETS.lastIndex)
    )
        private set

    var savedBoardSidePx by mutableStateOf(prefs?.getInt(KEY_BOARD_SIDE_PX, -1) ?: -1)
        private set

    var savedWindowX by mutableStateOf(prefs?.getInt(KEY_WINDOW_X, -1) ?: -1)
        private set

    var savedWindowY by mutableStateOf(prefs?.getInt(KEY_WINDOW_Y, -1) ?: -1)
        private set

    var fullScreenWindow by mutableStateOf(prefs?.getBoolean(KEY_FULL_SCREEN_WINDOW, false) ?: false)
        private set

    var windowOpacity by mutableStateOf(
        (prefs?.getFloat(KEY_WINDOW_OPACITY, 1f) ?: 1f).coerceIn(0.35f, 1f)
    )
        private set

    var bubbleOpacity by mutableStateOf(
        (prefs?.getFloat(KEY_BUBBLE_OPACITY, 0.9f) ?: 0.9f).coerceIn(0.25f, 1f)
    )
        private set

    var savedBubbleY by mutableStateOf(prefs?.getInt(KEY_BUBBLE_Y, -1) ?: -1)
        private set

    var savedBubbleOnLeft by mutableStateOf(prefs?.getBoolean(KEY_BUBBLE_ON_LEFT, false) ?: false)
        private set

    var pgnFontSizeSp by mutableStateOf(
        (prefs?.getInt(KEY_PGN_FONT_SIZE, DEFAULT_PGN_FONT_SIZE_SP) ?: DEFAULT_PGN_FONT_SIZE_SP)
            .coerceIn(MIN_PGN_FONT_SIZE_SP, MAX_PGN_FONT_SIZE_SP)
    )
        private set

    var pgnColorPalette by mutableStateOf(
        PgnColorPalette.fromName(prefs?.getString(KEY_PGN_COLOR_PALETTE, PgnColorPalette.AUTO.name))
    )
        private set

    fun updateTheme(theme: BoardTheme) {
        boardTheme = theme
        prefs?.edit()?.putString(KEY_THEME, theme.name)?.apply()
    }

    fun updateAppTheme(theme: AppTheme) {
        appTheme = theme
        prefs?.edit()?.putString(KEY_APP_THEME, theme.name)?.apply()
    }

    fun updateMoveAnimation(type: MoveAnimationType) {
        moveAnimation = type
        prefs?.edit()?.putString(KEY_MOVE_ANIMATION, type.name)?.apply()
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

    fun updateEngineEnabled(value: Boolean) {
        engineEnabled = value
        prefs?.edit()?.putBoolean(KEY_ENGINE_ENABLED, value)?.apply()
    }

    fun updateEngineDepth(value: Int) {
        // 0 means unlimited (∞)
        engineDepth = if (value <= 0) 0 else value.coerceIn(6, 40)
        prefs?.edit()?.putInt(KEY_ENGINE_DEPTH, engineDepth)?.apply()
    }

    fun updateEngineMultiPv(value: Int) {
        engineMultiPv = value.coerceIn(1, 5)
        prefs?.edit()?.putInt(KEY_ENGINE_MULTIPV, engineMultiPv)?.apply()
    }

    fun updateEngineThreads(value: Int) {
        engineThreads = value.coerceIn(1, 8)
        prefs?.edit()?.putInt(KEY_ENGINE_THREADS, engineThreads)?.apply()
    }

    fun updateEngineHashMb(value: Int) {
        engineHashMb = value.coerceIn(8, 512)
        prefs?.edit()?.putInt(KEY_ENGINE_HASH, engineHashMb)?.apply()
    }

    fun updateShowEvalBar(value: Boolean) {
        showEvalBar = value
        prefs?.edit()?.putBoolean(KEY_SHOW_EVAL_BAR, value)?.apply()
    }

    fun updateShowEngineArrow(value: Boolean) {
        showEngineArrow = value
        prefs?.edit()?.putBoolean(KEY_SHOW_ENGINE_ARROW, value)?.apply()
    }

    fun updateShowEngineLines(value: Boolean) {
        showEngineLines = value
        prefs?.edit()?.putBoolean(KEY_SHOW_ENGINE_LINES, value)?.apply()
    }

    fun updateEngineStrengthMode(mode: EngineStrengthMode) {
        engineStrengthMode = mode
        prefs?.edit()?.putString(KEY_STRENGTH_MODE, mode.name)?.apply()
    }

    fun updateEngineElo(value: Int) {
        engineElo = value.coerceIn(1320, 3190)
        prefs?.edit()?.putInt(KEY_ENGINE_ELO, engineElo)?.apply()
    }

    fun updateEngineSkillLevel(value: Int) {
        engineSkillLevel = value.coerceIn(0, 20)
        prefs?.edit()?.putInt(KEY_ENGINE_SKILL, engineSkillLevel)?.apply()
    }

    fun updatePlayTimeControlMode(mode: PlayTimeControlMode) {
        playTimeControlMode = mode
        prefs?.edit()?.putString(KEY_TIME_CONTROL_MODE, mode.name)?.apply()
    }

    fun updateEngineMoveTimeMs(value: Long) {
        engineMoveTimeMs = value.coerceIn(100L, 30_000L)
        prefs?.edit()?.putLong(KEY_ENGINE_MOVE_TIME, engineMoveTimeMs)?.apply()
    }

    fun updateEnginePlayDepth(value: Int) {
        enginePlayDepth = value.coerceIn(1, 30)
        prefs?.edit()?.putInt(KEY_ENGINE_PLAY_DEPTH, enginePlayDepth)?.apply()
    }

    fun updateEngineClockPresetIndex(index: Int) {
        engineClockPresetIndex = index.coerceIn(0, EngineHelpers.CLOCK_PRESETS.lastIndex)
        prefs?.edit()?.putInt(KEY_ENGINE_CLOCK_PRESET, engineClockPresetIndex)?.apply()
    }

    fun currentStrengthSummary(): String = when (engineStrengthMode) {
        EngineStrengthMode.MAX -> "Max"
        EngineStrengthMode.ELO -> "$engineElo"
        EngineStrengthMode.SKILL -> "Skill $engineSkillLevel"
    }

    private fun defaultThreads(): Int =
        Runtime.getRuntime().availableProcessors().coerceIn(1, 2)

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

    fun updateFullScreenWindow(value: Boolean) {
        fullScreenWindow = value
        prefs?.edit()?.putBoolean(KEY_FULL_SCREEN_WINDOW, value)?.apply()
    }

    fun updateWindowOpacity(value: Float) {
        val clamped = value.coerceIn(0.35f, 1f)
        windowOpacity = clamped
        prefs?.edit()?.putFloat(KEY_WINDOW_OPACITY, clamped)?.apply()
    }

    fun updateBubbleOpacity(value: Float) {
        val clamped = value.coerceIn(0.25f, 1f)
        bubbleOpacity = clamped
        prefs?.edit()?.putFloat(KEY_BUBBLE_OPACITY, clamped)?.apply()
    }

    fun saveBubblePosition(y: Int, onLeft: Boolean) {
        savedBubbleY = y
        savedBubbleOnLeft = onLeft
        prefs?.edit()
            ?.putInt(KEY_BUBBLE_Y, y)
            ?.putBoolean(KEY_BUBBLE_ON_LEFT, onLeft)
            ?.apply()
    }

    fun updatePgnFontSizeSp(value: Int) {
        pgnFontSizeSp = value.coerceIn(MIN_PGN_FONT_SIZE_SP, MAX_PGN_FONT_SIZE_SP)
        prefs?.edit()?.putInt(KEY_PGN_FONT_SIZE, pgnFontSizeSp)?.apply()
    }

    fun updatePgnColorPalette(palette: PgnColorPalette) {
        pgnColorPalette = palette
        prefs?.edit()?.putString(KEY_PGN_COLOR_PALETTE, palette.name)?.apply()
    }

    companion object {
        private const val PREFS_NAME = "mini_chess_settings"
        private const val KEY_THEME = "board_theme"
        private const val KEY_APP_THEME = "app_theme"
        private const val KEY_MOVE_ANIMATION = "move_animation"
        private const val KEY_COORDS = "show_coordinates"
        private const val KEY_MOVE_LIST = "show_move_list"
        private const val KEY_LAST_MOVE = "highlight_last_move"
        private const val KEY_LEGAL_MOVES = "show_legal_moves"
        private const val KEY_TURN_INDICATOR = "show_turn_indicator"
        private const val KEY_ARROW_COLOR = "arrow_color_mode"
        private const val KEY_ENGINE_ENABLED = "engine_enabled"
        private const val KEY_ENGINE_DEPTH = "engine_depth"
        private const val KEY_ENGINE_MULTIPV = "engine_multipv"
        private const val KEY_ENGINE_THREADS = "engine_threads"
        private const val KEY_ENGINE_HASH = "engine_hash_mb"
        private const val KEY_SHOW_EVAL_BAR = "show_eval_bar"
        private const val KEY_SHOW_ENGINE_ARROW = "show_engine_arrow"
        private const val KEY_SHOW_ENGINE_LINES = "show_engine_lines"
        private const val KEY_STRENGTH_MODE = "engine_strength_mode"
        private const val KEY_ENGINE_ELO = "engine_elo"
        private const val KEY_ENGINE_SKILL = "engine_skill_level"
        private const val KEY_TIME_CONTROL_MODE = "play_time_control_mode"
        private const val KEY_ENGINE_MOVE_TIME = "engine_move_time_ms"
        private const val KEY_ENGINE_PLAY_DEPTH = "engine_play_depth"
        private const val KEY_ENGINE_CLOCK_PRESET = "engine_clock_preset_index"
        private const val KEY_BOARD_SIDE_PX = "window_board_side_px"
        private const val KEY_WINDOW_X = "window_x"
        private const val KEY_WINDOW_Y = "window_y"
        private const val KEY_FULL_SCREEN_WINDOW = "full_screen_window"
        private const val KEY_WINDOW_OPACITY = "window_opacity"
        private const val KEY_BUBBLE_OPACITY = "bubble_opacity"
        private const val KEY_BUBBLE_Y = "bubble_y"
        private const val KEY_BUBBLE_ON_LEFT = "bubble_on_left"
        private const val KEY_PGN_FONT_SIZE = "pgn_font_size_sp"
        private const val KEY_PGN_COLOR_PALETTE = "pgn_color_palette"

        const val MIN_PGN_FONT_SIZE_SP = 10
        const val DEFAULT_PGN_FONT_SIZE_SP = 14
        const val MAX_PGN_FONT_SIZE_SP = 26
    }
}
