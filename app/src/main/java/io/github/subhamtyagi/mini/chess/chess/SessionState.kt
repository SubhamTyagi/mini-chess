package io.github.subhamtyagi.mini.chess.chess

import android.content.Context
import io.github.subhamtyagi.mini.chess.chess.engine.GameMode
import java.io.File

object MoveTreePaths {
    /** Returns child indices from root to [node] (empty list for root). */
    fun computePath(node: MoveNode): List<Int> {
        val reversed = mutableListOf<Int>()
        var cur = node
        while (cur.parent != null) {
            val parent = cur.parent
            val idx = parent.children.indexOf(cur)
            if (idx < 0) break
            reversed.add(idx)
            cur = parent
        }
        return reversed.asReversed()
    }

    /** Walks down [root] following child indices in [path]; stops safely if any index is invalid. */
    fun resolvePath(root: MoveNode, path: List<Int>): MoveNode {
        var cur = root
        for (idx in path) {
            val next = cur.children.getOrNull(idx) ?: break
            cur = next
        }
        return cur
    }

    fun encodePath(path: List<Int>): String = path.joinToString(",")

    fun decodePath(raw: String?): List<Int> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it >= 0 }
    }

    fun encodeUciMoves(moves: List<String>): String = moves.joinToString(" ")

    fun decodeUciMoves(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(' ').map { it.trim() }.filter { it.isNotEmpty() }
    }
}

data class WindowSessionSnapshot(
    val parsedPgn: ParsedPgnGame,
    val nodePath: List<Int>,
    val mode: GameMode,
    val playerColor: PieceColor,
    val resignedBy: PieceColor?,
    val whiteClock: Long?,
    val blackClock: Long?,
    val isFlipped: Boolean
)

data class AnalyzerSavedPosition(
    val uriString: String?,
    val gameIndex: Int,
    val nodePath: List<Int>,
    val tempUciMoves: List<String>,
    val tempIndex: Int,
    val isFlipped: Boolean,
    val sourceLabel: String?
)

/**
 * Persists game state across app exits for both:
 * 1. Floating / full-screen window mode ([MainActivity])
 * 2. Full-screen Game Analysing Mode ([GameAnalyzerActivity]) — strictly in app-private storage,
 *    never modifying the user's original `.pgn` file.
 */
class GameSessionStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val analyzerPgnFile = File(appContext.filesDir, ANALYZER_PGN_FILENAME)

    fun saveWindowSession(game: AnalysisGame, commit: Boolean = false) {
        val pgn = game.exportPgn()
        val path = MoveTreePaths.encodePath(game.exportNodePath())
        val editor = prefs.edit()
            .putBoolean(KEY_WIN_HAS_STATE, true)
            .putString(KEY_WIN_PGN, pgn)
            .putString(KEY_WIN_PATH, path)
            .putBoolean(KEY_WIN_FLIPPED, game.isFlipped)
            .putString(KEY_WIN_MODE, game.gameMode.name)
            .putString(KEY_WIN_PLAYER_COLOR, game.playerColor.name)
            .putString(KEY_WIN_RESIGNED_BY, game.resignedBy?.name)
        val whiteClock = game.whiteClockMs
        val blackClock = game.blackClockMs
        if (whiteClock != null) editor.putLong(KEY_WIN_WHITE_CLOCK, whiteClock)
        else editor.remove(KEY_WIN_WHITE_CLOCK)
        if (blackClock != null) editor.putLong(KEY_WIN_BLACK_CLOCK, blackClock)
        else editor.remove(KEY_WIN_BLACK_CLOCK)
        if (commit) editor.commit() else editor.apply()
    }

    /**
     * Reads and parses the saved window session PGN. Safe to call off the main thread.
     */
    fun loadWindowSessionSnapshot(): WindowSessionSnapshot? {
        if (!prefs.getBoolean(KEY_WIN_HAS_STATE, false)) return null
        val pgn = prefs.getString(KEY_WIN_PGN, null)?.takeIf { it.isNotBlank() } ?: return null
        val parsed = PgnParser.parse(pgn).getOrNull() ?: return null
        val path = MoveTreePaths.decodePath(prefs.getString(KEY_WIN_PATH, null))
        val mode = when (prefs.getString(KEY_WIN_MODE, null)) {
            GameMode.PLAY_VS_ENGINE.name -> GameMode.PLAY_VS_ENGINE
            else -> GameMode.ANALYSIS
        }
        val playerColor = when (prefs.getString(KEY_WIN_PLAYER_COLOR, null)) {
            PieceColor.BLACK.name -> PieceColor.BLACK
            else -> PieceColor.WHITE
        }
        val resignedBy = when (prefs.getString(KEY_WIN_RESIGNED_BY, null)) {
            PieceColor.WHITE.name -> PieceColor.WHITE
            PieceColor.BLACK.name -> PieceColor.BLACK
            else -> null
        }
        val whiteClock = if (prefs.contains(KEY_WIN_WHITE_CLOCK)) prefs.getLong(KEY_WIN_WHITE_CLOCK, 0L) else null
        val blackClock = if (prefs.contains(KEY_WIN_BLACK_CLOCK)) prefs.getLong(KEY_WIN_BLACK_CLOCK, 0L) else null
        val isFlipped = prefs.getBoolean(KEY_WIN_FLIPPED, false)
        return WindowSessionSnapshot(
            parsedPgn = parsed,
            nodePath = path,
            mode = mode,
            playerColor = playerColor,
            resignedBy = resignedBy,
            whiteClock = whiteClock,
            blackClock = blackClock,
            isFlipped = isFlipped
        )
    }

    fun applyWindowSessionSnapshot(game: AnalysisGame, snapshot: WindowSessionSnapshot) {
        game.applyParsedPgn(snapshot.parsedPgn)
        game.restoreNodePath(snapshot.nodePath)
        game.restorePlayState(
            snapshot.mode,
            snapshot.playerColor,
            snapshot.resignedBy,
            snapshot.whiteClock,
            snapshot.blackClock
        )
        game.isFlipped = snapshot.isFlipped
    }

    fun restoreWindowSession(game: AnalysisGame): Boolean {
        val snapshot = loadWindowSessionSnapshot() ?: return false
        applyWindowSessionSnapshot(game, snapshot)
        return true
    }

    fun saveAnalyzerUri(uriString: String, label: String) {
        prefs.edit()
            .putString(KEY_AN_LAST_URI, uriString)
            .putString(KEY_AN_SOURCE_LABEL, label)
            .apply()
        runCatching {
            if (analyzerPgnFile.exists()) analyzerPgnFile.delete()
        }
    }

    fun saveAnalyzerPgnCopy(rawPgn: String, label: String) {
        runCatching {
            analyzerPgnFile.writeText(rawPgn)
        }
        prefs.edit()
            .remove(KEY_AN_LAST_URI)
            .putString(KEY_AN_SOURCE_LABEL, label)
            .apply()
    }

    fun loadAnalyzerPgnCopy(): Pair<String, String>? {
        val text = runCatching {
            if (analyzerPgnFile.exists()) analyzerPgnFile.readText() else null
        }.getOrNull() ?: return null
        if (text.isBlank()) return null
        val label = prefs.getString(KEY_AN_SOURCE_LABEL, null) ?: "Imported PGN"
        return text to label
    }

    fun saveAnalyzerPosition(
        gameIndex: Int,
        game: AnalysisGame,
        sourceLabel: String?,
        commit: Boolean = false
    ) {
        val editor = prefs.edit()
            .putInt(KEY_AN_GAME_INDEX, gameIndex)
            .putString(KEY_AN_NODE_PATH, MoveTreePaths.encodePath(game.exportNodePath()))
            .putString(KEY_AN_TEMP_UCI, MoveTreePaths.encodeUciMoves(game.exportTempMovesUci()))
            .putInt(KEY_AN_TEMP_INDEX, game.tempIndex)
            .putBoolean(KEY_AN_FLIPPED, game.isFlipped)
        if (!sourceLabel.isNullOrBlank()) {
            editor.putString(KEY_AN_SOURCE_LABEL, sourceLabel)
        }
        if (commit) editor.commit() else editor.apply()
    }

    fun loadAnalyzerPosition(): AnalyzerSavedPosition {
        return AnalyzerSavedPosition(
            uriString = prefs.getString(KEY_AN_LAST_URI, null),
            gameIndex = prefs.getInt(KEY_AN_GAME_INDEX, 0),
            nodePath = MoveTreePaths.decodePath(prefs.getString(KEY_AN_NODE_PATH, null)),
            tempUciMoves = MoveTreePaths.decodeUciMoves(prefs.getString(KEY_AN_TEMP_UCI, null)),
            tempIndex = prefs.getInt(KEY_AN_TEMP_INDEX, -1),
            isFlipped = prefs.getBoolean(KEY_AN_FLIPPED, false),
            sourceLabel = prefs.getString(KEY_AN_SOURCE_LABEL, null)
        )
    }

    companion object {
        private const val PREFS_NAME = "mini_chess_session_state"
        private const val ANALYZER_PGN_FILENAME = "last_analyzer.pgn"

        private const val KEY_WIN_HAS_STATE = "win_has_state"
        private const val KEY_WIN_PGN = "win_pgn"
        private const val KEY_WIN_PATH = "win_path"
        private const val KEY_WIN_FLIPPED = "win_flipped"
        private const val KEY_WIN_MODE = "win_mode"
        private const val KEY_WIN_PLAYER_COLOR = "win_player_color"
        private const val KEY_WIN_RESIGNED_BY = "win_resigned_by"
        private const val KEY_WIN_WHITE_CLOCK = "win_white_clock"
        private const val KEY_WIN_BLACK_CLOCK = "win_black_clock"

        private const val KEY_AN_LAST_URI = "an_last_uri"
        private const val KEY_AN_SOURCE_LABEL = "an_source_label"
        private const val KEY_AN_GAME_INDEX = "an_game_index"
        private const val KEY_AN_NODE_PATH = "an_node_path"
        private const val KEY_AN_TEMP_UCI = "an_temp_uci"
        private const val KEY_AN_TEMP_INDEX = "an_temp_index"
        private const val KEY_AN_FLIPPED = "an_flipped"
    }
}
