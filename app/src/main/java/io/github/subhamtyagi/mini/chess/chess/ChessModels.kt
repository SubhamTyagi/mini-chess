package io.github.subhamtyagi.mini.chess.chess

import kotlin.math.abs

enum class PieceColor {
    WHITE,
    BLACK;

    val opposite: PieceColor
        get() = if (this == WHITE) BLACK else WHITE

    val fenChar: Char
        get() = if (this == WHITE) 'w' else 'b'
}

enum class PieceType(
    val fenLower: Char,
    val sanLetter: String,
    val materialValue: Int
) {
    PAWN('p', "", 1),
    KNIGHT('n', "N", 3),
    BISHOP('b', "B", 3),
    ROOK('r', "R", 5),
    QUEEN('q', "Q", 9),
    KING('k', "K", 0);

    companion object {
        val PROMOTION_TYPES = listOf(QUEEN, ROOK, BISHOP, KNIGHT)

        fun fromChar(ch: Char): PieceType? = when (ch.lowercaseChar()) {
            'p' -> PAWN
            'n' -> KNIGHT
            'b' -> BISHOP
            'r' -> ROOK
            'q' -> QUEEN
            'k' -> KING
            else -> null
        }
    }
}

data class Piece(
    val color: PieceColor,
    val type: PieceType
) {
    val fenChar: Char
        get() = if (color == PieceColor.WHITE) type.fenLower.uppercaseChar() else type.fenLower

    val symbol: String
        get() = when (color) {
            PieceColor.WHITE -> when (type) {
                PieceType.PAWN -> "♙"
                PieceType.KNIGHT -> "♘"
                PieceType.BISHOP -> "♗"
                PieceType.ROOK -> "♖"
                PieceType.QUEEN -> "♕"
                PieceType.KING -> "♔"
            }
            PieceColor.BLACK -> when (type) {
                PieceType.PAWN -> "♟"
                PieceType.KNIGHT -> "♞"
                PieceType.BISHOP -> "♝"
                PieceType.ROOK -> "♜"
                PieceType.QUEEN -> "♛"
                PieceType.KING -> "♚"
            }
        }

    companion object {
        fun fromFenChar(ch: Char): Piece? {
            val type = PieceType.fromChar(ch) ?: return null
            val color = if (ch.isUpperCase()) PieceColor.WHITE else PieceColor.BLACK
            return Piece(color, type)
        }
    }
}

/**
 * 0-indexed square where index = rank * 8 + file.
 * rank 0 = rank '1' (White's back rank), rank 7 = rank '8' (Black's back rank).
 * file 0 = file 'a', file 7 = file 'h'.
 */
@JvmInline
value class Square(val index: Int) {
    val file: Int get() = index and 7
    val rank: Int get() = index ushr 3

    val fileChar: Char get() = ('a' + file)
    val rankChar: Char get() = ('1' + rank)

    val algebraic: String get() = "$fileChar$rankChar"

    val isLight: Boolean get() = ((file + rank) and 1) == 1

    fun offset(df: Int, dr: Int): Square? {
        val nf = file + df
        val nr = rank + dr
        return if (nf in 0..7 && nr in 0..7) of(nf, nr) else null
    }

    fun isSameSquare(other: Square): Boolean = index == other.index

    fun chebyshevDistance(other: Square): Int =
        maxOf(abs(file - other.file), abs(rank - other.rank))

    companion object {
        fun of(file: Int, rank: Int): Square {
            require(file in 0..7 && rank in 0..7) { "Invalid square ($file, $rank)" }
            return Square(rank * 8 + file)
        }

        fun fromAlgebraic(s: String): Square? {
            if (s.length != 2) return null
            val f = s[0] - 'a'
            val r = s[1] - '1'
            return if (f in 0..7 && r in 0..7) of(f, r) else null
        }

        val A1 = of(0, 0)
        val B1 = of(1, 0)
        val C1 = of(2, 0)
        val D1 = of(3, 0)
        val E1 = of(4, 0)
        val F1 = of(5, 0)
        val G1 = of(6, 0)
        val H1 = of(7, 0)

        val A8 = of(0, 7)
        val B8 = of(1, 7)
        val C8 = of(2, 7)
        val D8 = of(3, 7)
        val E8 = of(4, 7)
        val F8 = of(5, 7)
        val G8 = of(6, 7)
        val H8 = of(7, 7)
    }
}

data class CastlingRights(
    val whiteKingSide: Boolean = true,
    val whiteQueenSide: Boolean = true,
    val blackKingSide: Boolean = true,
    val blackQueenSide: Boolean = true
) {
    fun toFen(): String {
        val sb = StringBuilder()
        if (whiteKingSide) sb.append('K')
        if (whiteQueenSide) sb.append('Q')
        if (blackKingSide) sb.append('k')
        if (blackQueenSide) sb.append('q')
        return if (sb.isEmpty()) "-" else sb.toString()
    }

    companion object {
        val NONE = CastlingRights(false, false, false, false)

        fun fromFen(fenPart: String): CastlingRights? {
            if (fenPart == "-") return NONE
            if (fenPart.isEmpty()) return null
            var wk = false
            var wq = false
            var bk = false
            var bq = false
            for (ch in fenPart) {
                when (ch) {
                    'K' -> wk = true
                    'Q' -> wq = true
                    'k' -> bk = true
                    'q' -> bq = true
                    else -> return null
                }
            }
            return CastlingRights(wk, wq, bk, bq)
        }
    }
}

data class Move(
    val from: Square,
    val to: Square,
    val promotion: PieceType? = null,
    val isEnPassant: Boolean = false,
    val isCastleKingSide: Boolean = false,
    val isCastleQueenSide: Boolean = false,
    val isNullMove: Boolean = false
) {
    val uci: String
        get() = if (isNullMove) {
            "0000"
        } else {
            buildString {
                append(from.algebraic)
                append(to.algebraic)
                if (promotion != null) append(promotion.fenLower)
            }
        }

    fun matches(from: Square, to: Square, promotion: PieceType? = null): Boolean =
        !isNullMove && this.from == from && this.to == to && (promotion == null || this.promotion == promotion)

    companion object {
        val NULL = Move(Square.A1, Square.A1, isNullMove = true)
    }
}

enum class GameStatus(val label: String) {
    ONGOING(""),
    CHECK("Check"),
    CHECKMATE_WHITE("White wins by checkmate"),
    CHECKMATE_BLACK("Black wins by checkmate"),
    RESIGNED_WHITE("White resigned (0-1)"),
    RESIGNED_BLACK("Black resigned (1-0)"),
    STALEMATE("Draw by stalemate"),
    DRAW_FIFTY_MOVE("Draw by 50-move rule"),
    DRAW_INSUFFICIENT_MATERIAL("Draw by insufficient material"),
    DRAW_REPETITION("Draw by repetition");

    val isGameOver: Boolean
        get() = this != ONGOING && this != CHECK
}

data class CapturedSummary(
    val whiteCaptured: List<PieceType>, // black pieces captured by White
    val blackCaptured: List<PieceType>, // white pieces captured by Black
    val materialAdvantage: Int          // positive = White ahead, negative = Black ahead
)

enum class ArrowColor(val label: String, val argb: Long) {
    GREEN("Green", 0xCC15781B),
    RED("Red", 0xCCD64526),
    BLUE("Blue", 0xCC1A5FB4),
    ORANGE("Orange", 0xCCE68F00),
    TEAL("Teal", 0xCC00B8D4),
    PURPLE("Purple", 0xCC9B51E0),
    PINK("Pink", 0xCCE91E63),
    YELLOW("Yellow", 0xCCD4A017)
}

enum class ArrowDrawMode {
    OFF,
    NORMAL,
    NUMBERED
}

enum class ArrowColorMode(val label: String) {
    AUTO("Auto"),
    GREEN("Green"),
    RED("Red"),
    BLUE("Blue"),
    ORANGE("Orange");

    companion object {
        fun fromName(name: String?): ArrowColorMode =
            entries.firstOrNull { it.name == name } ?: AUTO
    }
}

data class BoardArrow(
    val from: Square,
    val to: Square,
    val color: ArrowColor,
    val number: Int? = null
)

data class BoardCircle(
    val square: Square,
    val color: ArrowColor
)

/**
 * Node in the analysis variation tree.
 * The root node has [move] = null, [san] = "", [parent] = null.
 * The first child in [children] is the mainline continuation; remaining children are sidelines.
 */
class MoveNode(
    val id: Int,
    val position: ChessPosition,
    val move: Move? = null,
    val san: String = "",
    val ply: Int = 0,
    val parent: MoveNode? = null,
    var comment: String = "",
    val nags: MutableList<Int> = mutableListOf(),
    val children: MutableList<MoveNode> = mutableListOf()
) {
    val isRoot: Boolean get() = parent == null

    val moveNumber: Int get() = (ply + 1) / 2

    val isWhiteMove: Boolean get() = ply % 2 == 1

    val nagSymbols: String
        get() = nags.mapNotNull { nagToSymbol(it) }.joinToString("")

    fun findChildByMove(move: Move): MoveNode? =
        children.firstOrNull { child ->
            val cm = child.move ?: return@firstOrNull false
            if (cm.isNullMove || move.isNullMove) {
                cm.isNullMove && move.isNullMove
            } else {
                cm.from == move.from && cm.to == move.to && cm.promotion == move.promotion
            }
        }

    fun pathFromRoot(): List<MoveNode> {
        val result = ArrayList<MoveNode>()
        var cur: MoveNode? = this
        while (cur != null) {
            result.add(cur)
            cur = cur.parent
        }
        result.reverse()
        return result
    }

    companion object {
        fun nagToSymbol(nag: Int): String? = when (nag) {
            1 -> "!"
            2 -> "?"
            3 -> "!!"
            4 -> "??"
            5 -> "!?"
            6 -> "?!"
            7 -> "□"
            10, 11, 12 -> "="
            13 -> "∞"
            14 -> "⩲"
            15 -> "⩱"
            16 -> "±"
            17 -> "∓"
            18 -> "+-"
            19 -> "-+"
            22, 23 -> "⨀"
            32, 33 -> "⟳"
            36, 37 -> "↑"
            40, 41 -> "→"
            44, 45 -> "⯹"
            132, 133 -> "⇆"
            138, 139 -> "⨁"
            140 -> "∆"
            142 -> "⌓"
            146 -> "N"
            220 -> "D"
            else -> null
        }

        fun symbolToNag(symbol: String): Int? = when (symbol) {
            "!" -> 1
            "?" -> 2
            "!!" -> 3
            "‼" -> 3
            "??" -> 4
            "⁇" -> 4
            "!?" -> 5
            "⁉" -> 5
            "?!" -> 6
            "⁈" -> 6
            "□" -> 7
            "=" -> 10
            "∞" -> 13
            "⩲", "+/=" -> 14
            "⩱", "=/+" -> 15
            "±", "+/-" -> 16
            "∓", "-/+" -> 17
            "+-" -> 18
            "-+" -> 19
            "⨀" -> 22
            "⟳" -> 32
            "↑" -> 36
            "→" -> 40
            "⯹" -> 44
            "⇆" -> 132
            "⨁" -> 138
            "∆" -> 140
            "⌓" -> 142
            "N" -> 146
            "D" -> 220
            else -> null
        }
    }
}
