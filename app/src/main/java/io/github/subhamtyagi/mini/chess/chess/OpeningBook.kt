package io.github.subhamtyagi.mini.chess.chess

import kotlin.math.sqrt
import kotlin.random.Random

data class OpeningInfo(
    val eco: String,
    val name: String
)

data class ExplorerMove(
    val san: String,
    val uci: String,
    val lineCount: Int,
    val topOpening: OpeningInfo,
    val fraction: Float
)

/**
 * 100% offline curated ECO opening database + transposition-aware Opening Explorer.
 * Lazily indexes every line by [ChessPosition.positionKey] so openings reached via
 * different move orders are still recognized and explored accurately.
 */
object OpeningBook {
    private data class RawLine(
        val eco: String,
        val name: String,
        val moves: List<String>
    )

    private class BookIndex(
        val openingByKey: Map<String, OpeningInfo>,
        val lineCountByKey: Map<String, Int>,
        val topOpeningByKey: Map<String, OpeningInfo>
    )

    private val RAW_LINES: List<RawLine> = listOf(
        // --- A: Flank & Irregular ---
        line("A00", "Bird's Opening", "f4"),
        line("A01", "Nimzowitsch-Larsen Attack", "b3"),
        line("A04", "Réti Opening", "Nf3"),
        line("A05", "Réti Opening: King's Indian Attack", "Nf3 Nf6 g3"),
        line("A07", "King's Indian Attack", "Nf3 d5 g3"),
        line("A09", "Réti Opening", "Nf3 d5 c4"),
        line("A10", "English Opening", "c4"),
        line("A13", "English Opening", "c4 e6"),
        line("A15", "English Opening: Anglo-Indian", "c4 Nf6"),
        line("A16", "English Opening", "c4 Nf6 Nc3"),
        line("A20", "English Opening: Reversed Sicilian", "c4 e5"),
        line("A21", "English Opening", "c4 e5 Nc3"),
        line("A22", "English Opening: Two Knights", "c4 e5 Nc3 Nf6"),
        line("A25", "English Opening: Closed", "c4 e5 Nc3 Nc6"),
        line("A28", "English Opening: Four Knights", "c4 e5 Nc3 Nf6 Nf3 Nc6"),
        line("A30", "English Opening: Symmetrical", "c4 c5"),
        line("A34", "English Opening: Symmetrical", "c4 c5 Nc3"),
        line("A40", "Queen's Pawn Game", "d4"),
        line("A43", "Old Benoni Defense", "d4 c5"),
        line("A45", "Trompowsky Attack", "d4 Nf6 Bg5"),
        line("A46", "London System", "d4 Nf6 Nf3 e6 Bf4"),
        line("A48", "Torre Attack", "d4 Nf6 Nf3 g6 Bg5"),
        line("A51", "Budapest Gambit", "d4 Nf6 c4 e5"),
        line("A53", "Old Indian Defense", "d4 Nf6 c4 d6"),
        line("A57", "Benko Gambit", "d4 Nf6 c4 c5 d5 b5"),
        line("A60", "Benoni Defense", "d4 Nf6 c4 c5 d5"),
        line("A65", "Modern Benoni", "d4 Nf6 c4 c5 d5 e6 Nc3 exd5 cxd5 d6"),
        line("A70", "Modern Benoni: Classical", "d4 Nf6 c4 c5 d5 e6 Nc3 exd5 cxd5 d6 e4 g6 Nf3 Bg7"),
        line("A80", "Dutch Defense", "d4 f5"),
        line("A81", "Dutch Defense", "d4 f5 g3"),
        line("A84", "Dutch Defense: Classical", "d4 f5 c4 e6"),
        line("A87", "Dutch Defense: Leningrad", "d4 f5 c4 Nf6 g3 g6 Bg2 Bg7 Nf3 O-O O-O d6"),
        line("A90", "Dutch Defense: Stonewall", "d4 f5 c4 Nf6 g3 e6 Bg2 d5"),

        // --- B: Semi-Open Games ---
        line("B00", "King's Pawn Game", "e4"),
        line("B01", "Scandinavian Defense", "e4 d5"),
        line("B01", "Scandinavian Defense: Mieses-Kotrc", "e4 d5 exd5 Qxd5 Nc3 Qa5"),
        line("B01", "Scandinavian Defense: Modern", "e4 d5 exd5 Nf6"),
        line("B02", "Alekhine Defense", "e4 Nf6"),
        line("B03", "Alekhine Defense: Four Pawns", "e4 Nf6 e5 Nd5 d4 d6 c4 Nb6 f4"),
        line("B06", "Modern Defense", "e4 g6"),
        line("B07", "Pirc Defense", "e4 d6 d4 Nf6 Nc3"),
        line("B08", "Pirc Defense: Classical", "e4 d6 d4 Nf6 Nc3 g6 Nf3 Bg7"),
        line("B09", "Pirc Defense: Austrian Attack", "e4 d6 d4 Nf6 Nc3 g6 f4"),
        line("B10", "Caro-Kann Defense", "e4 c6"),
        line("B12", "Caro-Kann Defense: Advance", "e4 c6 d4 d5 e5"),
        line("B12", "Caro-Kann Defense: Fantasy", "e4 c6 d4 d5 f3"),
        line("B13", "Caro-Kann Defense: Exchange", "e4 c6 d4 d5 exd5 cxd5"),
        line("B14", "Caro-Kann Defense: Panov Attack", "e4 c6 d4 d5 exd5 cxd5 c4"),
        line("B15", "Caro-Kann Defense: Tartakower", "e4 c6 d4 d5 Nc3 dxe4 Nxe4 Nf6 Nxf6+ exf6"),
        line("B17", "Caro-Kann Defense: Steinitz", "e4 c6 d4 d5 Nc3 dxe4 Nxe4 Nd7"),
        line("B18", "Caro-Kann Defense: Classical", "e4 c6 d4 d5 Nc3 dxe4 Nxe4 Bf5"),
        line("B20", "Sicilian Defense", "e4 c5"),
        line("B21", "Sicilian Defense: Smith-Morra Gambit", "e4 c5 d4 cxd4 c3"),
        line("B22", "Sicilian Defense: Alapin", "e4 c5 c3"),
        line("B23", "Sicilian Defense: Closed", "e4 c5 Nc3"),
        line("B25", "Sicilian Defense: Closed", "e4 c5 Nc3 Nc6 g3 g6 Bg2 Bg7 d3 d6"),
        line("B27", "Sicilian Defense", "e4 c5 Nf3"),
        line("B30", "Sicilian Defense: Rossolimo", "e4 c5 Nf3 Nc6 Bb5"),
        line("B31", "Sicilian Defense: Rossolimo", "e4 c5 Nf3 Nc6 Bb5 g6"),
        line("B32", "Sicilian Defense: Open", "e4 c5 Nf3 Nc6 d4 cxd4 Nxd4"),
        line("B33", "Sicilian Defense: Sveshnikov", "e4 c5 Nf3 Nc6 d4 cxd4 Nxd4 Nf6 Nc3 e5"),
        line("B35", "Sicilian Defense: Accelerated Dragon", "e4 c5 Nf3 Nc6 d4 cxd4 Nxd4 g6"),
        line("B40", "Sicilian Defense", "e4 c5 Nf3 e6"),
        line("B42", "Sicilian Defense: Kan", "e4 c5 Nf3 e6 d4 cxd4 Nxd4 a6"),
        line("B45", "Sicilian Defense: Taimanov", "e4 c5 Nf3 e6 d4 cxd4 Nxd4 Nc6"),
        line("B50", "Sicilian Defense", "e4 c5 Nf3 d6"),
        line("B51", "Sicilian Defense: Moscow", "e4 c5 Nf3 d6 Bb5+"),
        line("B54", "Sicilian Defense: Open", "e4 c5 Nf3 d6 d4 cxd4 Nxd4"),
        line("B56", "Sicilian Defense: Classical", "e4 c5 Nf3 d6 d4 cxd4 Nxd4 Nf6 Nc3"),
        line("B60", "Sicilian Defense: Richter-Rauzer", "e4 c5 Nf3 d6 d4 cxd4 Nxd4 Nf6 Nc3 Nc6 Bg5"),
        line("B70", "Sicilian Defense: Dragon", "e4 c5 Nf3 d6 d4 cxd4 Nxd4 Nf6 Nc3 g6"),
        line("B76", "Sicilian Defense: Dragon Yugoslav", "e4 c5 Nf3 d6 d4 cxd4 Nxd4 Nf6 Nc3 g6 Be3 Bg7 f3 O-O Qd2 Nc6"),
        line("B80", "Sicilian Defense: Scheveningen", "e4 c5 Nf3 d6 d4 cxd4 Nxd4 Nf6 Nc3 e6"),
        line("B90", "Sicilian Defense: Najdorf", "e4 c5 Nf3 d6 d4 cxd4 Nxd4 Nf6 Nc3 a6"),
        line("B96", "Sicilian Defense: Najdorf Bg5", "e4 c5 Nf3 d6 d4 cxd4 Nxd4 Nf6 Nc3 a6 Bg5"),
        line("B97", "Sicilian Defense: Najdorf Poisoned Pawn", "e4 c5 Nf3 d6 d4 cxd4 Nxd4 Nf6 Nc3 a6 Bg5 e6 f4 Qb6"),

        // --- C: Open Games & French ---
        line("C00", "French Defense", "e4 e6"),
        line("C01", "French Defense: Exchange", "e4 e6 d4 d5 exd5 exd5"),
        line("C02", "French Defense: Advance", "e4 e6 d4 d5 e5"),
        line("C03", "French Defense: Tarrasch", "e4 e6 d4 d5 Nd2"),
        line("C10", "French Defense: Rubinstein", "e4 e6 d4 d5 Nc3 dxe4"),
        line("C11", "French Defense: Classical", "e4 e6 d4 d5 Nc3 Nf6"),
        line("C15", "French Defense: Winawer", "e4 e6 d4 d5 Nc3 Bb4"),
        line("C20", "King's Pawn Game", "e4 e5"),
        line("C21", "Danish Gambit", "e4 e5 d4 exd4 c3"),
        line("C23", "Bishop's Opening", "e4 e5 Bc4"),
        line("C25", "Vienna Game", "e4 e5 Nc3"),
        line("C26", "Vienna Game: Falkbeer", "e4 e5 Nc3 Nf6"),
        line("C30", "King's Gambit", "e4 e5 f4"),
        line("C33", "King's Gambit Accepted", "e4 e5 f4 exf4"),
        line("C41", "Philidor Defense", "e4 e5 Nf3 d6"),
        line("C42", "Petrov's Defense", "e4 e5 Nf3 Nf6"),
        line("C44", "King's Knight Opening", "e4 e5 Nf3 Nc6"),
        line("C45", "Scotch Game", "e4 e5 Nf3 Nc6 d4 exd4 Nxd4"),
        line("C46", "Three Knights Game", "e4 e5 Nf3 Nc6 Nc3"),
        line("C47", "Four Knights Game", "e4 e5 Nf3 Nc6 Nc3 Nf6"),
        line("C50", "Italian Game", "e4 e5 Nf3 Nc6 Bc4"),
        line("C51", "Evans Gambit", "e4 e5 Nf3 Nc6 Bc4 Bc5 b4"),
        line("C53", "Italian Game: Giuoco Piano", "e4 e5 Nf3 Nc6 Bc4 Bc5"),
        line("C54", "Italian Game: Giuoco Pianissimo", "e4 e5 Nf3 Nc6 Bc4 Bc5 c3 Nf6 d3"),
        line("C55", "Italian Game: Two Knights", "e4 e5 Nf3 Nc6 Bc4 Nf6"),
        line("C57", "Two Knights: Fried Liver Attack", "e4 e5 Nf3 Nc6 Bc4 Nf6 Ng5"),
        line("C60", "Ruy Lopez", "e4 e5 Nf3 Nc6 Bb5"),
        line("C63", "Ruy Lopez: Schliemann", "e4 e5 Nf3 Nc6 Bb5 f5"),
        line("C65", "Ruy Lopez: Berlin Defense", "e4 e5 Nf3 Nc6 Bb5 Nf6"),
        line("C68", "Ruy Lopez: Exchange", "e4 e5 Nf3 Nc6 Bb5 a6 Bxc6"),
        line("C70", "Ruy Lopez: Morphy Defense", "e4 e5 Nf3 Nc6 Bb5 a6 Ba4"),
        line("C77", "Ruy Lopez: Morphy", "e4 e5 Nf3 Nc6 Bb5 a6 Ba4 Nf6"),
        line("C80", "Ruy Lopez: Open", "e4 e5 Nf3 Nc6 Bb5 a6 Ba4 Nf6 O-O Nxe4"),
        line("C84", "Ruy Lopez: Closed", "e4 e5 Nf3 Nc6 Bb5 a6 Ba4 Nf6 O-O Be7"),
        line("C88", "Ruy Lopez: Closed", "e4 e5 Nf3 Nc6 Bb5 a6 Ba4 Nf6 O-O Be7 Re1 b5 Bb3 O-O"),
        line("C89", "Ruy Lopez: Marshall Attack", "e4 e5 Nf3 Nc6 Bb5 a6 Ba4 Nf6 O-O Be7 Re1 b5 Bb3 O-O c3 d5"),

        // --- D: Closed & Semi-Closed Games ---
        line("D00", "Queen's Pawn Game", "d4 d5"),
        line("D02", "London System", "d4 d5 Nf3 Nf6 Bf4"),
        line("D06", "Queen's Gambit", "d4 d5 c4"),
        line("D07", "Queen's Gambit: Chigorin", "d4 d5 c4 Nc6"),
        line("D08", "Queen's Gambit: Albin Countergambit", "d4 d5 c4 e5"),
        line("D10", "Slav Defense", "d4 d5 c4 c6"),
        line("D15", "Slav Defense: Main Line", "d4 d5 c4 c6 Nf3 Nf6 Nc3"),
        line("D17", "Slav Defense: Czech", "d4 d5 c4 c6 Nf3 Nf6 Nc3 dxc4 a4 Bf5"),
        line("D20", "Queen's Gambit Accepted", "d4 d5 c4 dxc4"),
        line("D27", "Queen's Gambit Accepted: Classical", "d4 d5 c4 dxc4 Nf3 Nf6 e3 e6 Bxc4 c5"),
        line("D30", "Queen's Gambit Declined", "d4 d5 c4 e6"),
        line("D35", "Queen's Gambit Declined: Exchange", "d4 d5 c4 e6 Nc3 Nf6 cxd5 exd5"),
        line("D37", "Queen's Gambit Declined", "d4 d5 c4 e6 Nc3 Nf6 Nf3"),
        line("D38", "Queen's Gambit Declined: Ragozin", "d4 d5 c4 e6 Nc3 Nf6 Nf3 Bb4"),
        line("D43", "Semi-Slav Defense", "d4 d5 c4 e6 Nc3 Nf6 Nf3 c6"),
        line("D45", "Semi-Slav Defense: Meran", "d4 d5 c4 e6 Nc3 Nf6 Nf3 c6 e3 Nbd7 Bd3 dxc4 Bxc4 b5"),
        line("D53", "Queen's Gambit Declined: Orthodox", "d4 d5 c4 e6 Nc3 Nf6 Bg5 Be7"),
        line("D58", "Queen's Gambit Declined: Tartakower", "d4 d5 c4 e6 Nc3 Nf6 Bg5 Be7 e3 O-O Nf3 h6 Bh4 b6"),
        line("D70", "Grünfeld Defense", "d4 Nf6 c4 g6 Nc3 d5"),
        line("D85", "Grünfeld Defense: Exchange", "d4 Nf6 c4 g6 Nc3 d5 cxd5 Nxd5 e4 Nxc3 bxc3 Bg7"),

        // --- E: Indian Defenses ---
        line("E00", "Indian Defense", "d4 Nf6 c4 e6"),
        line("E04", "Catalan Opening", "d4 Nf6 c4 e6 g3 d5 Bg2"),
        line("E11", "Bogo-Indian Defense", "d4 Nf6 c4 e6 Nf3 Bb4+"),
        line("E12", "Queen's Indian Defense", "d4 Nf6 c4 e6 Nf3 b6"),
        line("E15", "Queen's Indian Defense", "d4 Nf6 c4 e6 Nf3 b6 g3"),
        line("E20", "Nimzo-Indian Defense", "d4 Nf6 c4 e6 Nc3 Bb4"),
        line("E32", "Nimzo-Indian: Classical", "d4 Nf6 c4 e6 Nc3 Bb4 Qc2"),
        line("E46", "Nimzo-Indian: Rubinstein", "d4 Nf6 c4 e6 Nc3 Bb4 e3 O-O"),
        line("E60", "King's Indian Defense", "d4 Nf6 c4 g6"),
        line("E62", "King's Indian: Fianchetto", "d4 Nf6 c4 g6 Nc3 Bg7 Nf3 d6 g3"),
        line("E70", "King's Indian Defense", "d4 Nf6 c4 g6 Nc3 Bg7 e4 d6"),
        line("E76", "King's Indian: Four Pawns", "d4 Nf6 c4 g6 Nc3 Bg7 e4 d6 f4"),
        line("E80", "King's Indian: Sämisch", "d4 Nf6 c4 g6 Nc3 Bg7 e4 d6 f3"),
        line("E91", "King's Indian: Classical", "d4 Nf6 c4 g6 Nc3 Bg7 e4 d6 Nf3 O-O Be2"),
        line("E97", "King's Indian: Mar del Plata", "d4 Nf6 c4 g6 Nc3 Bg7 e4 d6 Nf3 O-O Be2 e5 O-O Nc6")
    )

    private fun line(eco: String, name: String, sanMoves: String): RawLine =
        RawLine(eco, name, sanMoves.split(' ').filter { it.isNotBlank() })

    @Volatile
    private var cachedIndex: BookIndex? = null

    val isReady: Boolean
        get() = cachedIndex != null

    fun warmUp() {
        getOrBuildIndex()
    }

    private fun getOrBuildIndex(): BookIndex {
        cachedIndex?.let { return it }
        synchronized(this) {
            cachedIndex?.let { return it }
            val built = buildIndex()
            cachedIndex = built
            return built
        }
    }

    private fun buildIndex(): BookIndex {
        val openingByKey = mutableMapOf<String, OpeningInfo>()
        val lineCountByKey = mutableMapOf<String, Int>()
        val topOpeningByKey = mutableMapOf<String, OpeningInfo>()
        val startPos = ChessPosition.startingPosition()
        val startKey = startPos.positionKey()
        val transitionCache = HashMap<Pair<String, String>, Pair<ChessPosition, String>>(256)

        for (raw in RAW_LINES) {
            val info = OpeningInfo(raw.eco, raw.name)
            var pos = startPos
            var posKey = startKey
            val visitedKeys = ArrayList<String>(raw.moves.size)
            var valid = true
            for (san in raw.moves) {
                val cacheKey = posKey to san
                val next = transitionCache[cacheKey] ?: run {
                    val move = pos.parseSan(san) ?: return@run null
                    val nextPos = pos.applyMoveUnchecked(move)
                    val nextKey = nextPos.positionKey()
                    val pair = nextPos to nextKey
                    transitionCache[cacheKey] = pair
                    pair
                }
                if (next == null) {
                    valid = false
                    break
                }
                pos = next.first
                posKey = next.second
                visitedKeys.add(posKey)
            }
            if (!valid || visitedKeys.isEmpty()) continue

            val leafKey = visitedKeys.last()
            openingByKey[leafKey] = info
            for (key in visitedKeys) {
                lineCountByKey[key] = (lineCountByKey[key] ?: 0) + 1
                if (key !in topOpeningByKey) {
                    topOpeningByKey[key] = info
                }
            }
        }
        return BookIndex(openingByKey, lineCountByKey, topOpeningByKey)
    }

    /**
     * Non-blocking lookup that returns the opening only if the book index has already been built.
     * Avoids blocking the UI thread on cold start before [warmUp] completes.
     */
    fun findOpeningIfReady(node: MoveNode): OpeningInfo? {
        val idx = cachedIndex ?: return null
        return findOpeningInIndex(idx, node)
    }

    /**
     * Returns the deepest recognized ECO opening along the path ending at [node],
     * or null if no known opening matches.
     */
    fun findOpening(node: MoveNode): OpeningInfo? =
        findOpeningInIndex(getOrBuildIndex(), node)

    private fun findOpeningInIndex(idx: BookIndex, node: MoveNode): OpeningInfo? {
        var cur: MoveNode? = node
        while (cur != null) {
            val found = idx.openingByKey[cur.position.positionKey()]
            if (found != null) return found
            cur = cur.parent
        }
        return null
    }

    /**
     * Returns offline ECO Opening Explorer candidate continuations from [position],
     * ordered by how many curated book lines pass through the resulting position.
     */
    fun exploreFrom(position: ChessPosition): List<ExplorerMove> {
        val idx = getOrBuildIndex()
        val legal = position.legalMoves()
        val matches = mutableListOf<Triple<Move, Int, OpeningInfo>>()
        for (move in legal) {
            val nextPos = position.applyMoveUnchecked(move)
            val key = nextPos.positionKey()
            val count = idx.lineCountByKey[key] ?: continue
            val top = idx.openingByKey[key] ?: idx.topOpeningByKey[key] ?: continue
            matches.add(Triple(move, count, top))
        }
        if (matches.isEmpty()) return emptyList()
        val sorted = matches.sortedByDescending { it.second }
        val maxCount = sorted.first().second.coerceAtLeast(1)
        return sorted.map { (move, count, top) ->
            ExplorerMove(
                san = position.toSan(move),
                uci = move.uci,
                lineCount = count,
                topOpening = top,
                fraction = count.toFloat() / maxCount.toFloat()
            )
        }
    }

    /**
     * Picks a varied, legal opening book move for Play vs Stockfish.
     * - Excludes [avoidUci] whenever alternative book moves exist so the same opening
     *   isn't repeated back-to-back across games.
     * - Uses sqrt-weighted selection over line counts so major openings are favored
     *   without collapsing into a single repetitive move.
     */
    fun pickPlayMove(
        position: ChessPosition,
        avoidUci: String? = null,
        random: Random = Random.Default
    ): Move? {
        val candidates = exploreFrom(position)
        if (candidates.isEmpty()) return null
        val filtered = if (avoidUci != null && candidates.size > 1) {
            candidates.filterNot { it.uci == avoidUci }.ifEmpty { candidates }
        } else {
            candidates
        }
        val weights = filtered.map { sqrt(it.lineCount.toDouble()).coerceAtLeast(1.0) }
        val total = weights.sum()
        var pick = random.nextDouble() * total
        var chosen = filtered.last()
        for (i in filtered.indices) {
            pick -= weights[i]
            if (pick <= 0.0) {
                chosen = filtered[i]
                break
            }
        }
        return position.legalMoves().firstOrNull { it.uci == chosen.uci }
    }
}
