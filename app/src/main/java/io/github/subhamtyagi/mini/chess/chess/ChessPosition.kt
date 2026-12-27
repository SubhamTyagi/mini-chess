package io.github.subhamtyagi.mini.chess.chess

class ChessPosition private constructor(
    private val board: Array<Piece?>,
    val sideToMove: PieceColor,
    val castlingRights: CastlingRights,
    val enPassantSquare: Square?,
    val halfMoveClock: Int,
    val fullMoveNumber: Int
) {
    operator fun get(square: Square): Piece? = board[square.index]

    operator fun get(file: Int, rank: Int): Piece? = board[rank * 8 + file]

    fun pieceList(): List<Pair<Square, Piece>> {
        val list = ArrayList<Pair<Square, Piece>>(32)
        for (i in 0 until 64) {
            val p = board[i]
            if (p != null) list.add(Square(i) to p)
        }
        return list
    }

    fun findKing(color: PieceColor): Square? {
        for (i in 0 until 64) {
            val p = board[i]
            if (p != null && p.color == color && p.type == PieceType.KING) {
                return Square(i)
            }
        }
        return null
    }

    fun withPiece(square: Square, piece: Piece?): ChessPosition {
        val next = board.copyOf()
        next[square.index] = piece
        return ChessPosition(next, sideToMove, castlingRights, null, 0, fullMoveNumber)
    }

    fun withEditorSettings(
        sideToMove: PieceColor = this.sideToMove,
        castlingRights: CastlingRights = this.castlingRights
    ): ChessPosition {
        return ChessPosition(
            board.copyOf(),
            sideToMove,
            sanitizeCastling(board, castlingRights),
            null,
            0,
            fullMoveNumber
        )
    }

    fun isSquareAttacked(target: Square, byColor: PieceColor): Boolean {
        val tf = target.file
        val tr = target.rank

        // Pawn attacks
        val pawnSourceRank = if (byColor == PieceColor.WHITE) tr - 1 else tr + 1
        if (pawnSourceRank in 0..7) {
            for (df in intArrayOf(-1, 1)) {
                val pf = tf + df
                if (pf in 0..7) {
                    val p = board[pawnSourceRank * 8 + pf]
                    if (p != null && p.color == byColor && p.type == PieceType.PAWN) return true
                }
            }
        }

        // Knight attacks
        for ((df, dr) in KNIGHT_OFFSETS) {
            val nf = tf + df
            val nr = tr + dr
            if (nf in 0..7 && nr in 0..7) {
                val p = board[nr * 8 + nf]
                if (p != null && p.color == byColor && p.type == PieceType.KNIGHT) return true
            }
        }

        // King attacks
        for (df in -1..1) {
            for (dr in -1..1) {
                if (df == 0 && dr == 0) continue
                val kf = tf + df
                val kr = tr + dr
                if (kf in 0..7 && kr in 0..7) {
                    val p = board[kr * 8 + kf]
                    if (p != null && p.color == byColor && p.type == PieceType.KING) return true
                }
            }
        }

        // Orthogonal sliders (rook / queen)
        for ((df, dr) in ORTHO_DIRS) {
            var f = tf + df
            var r = tr + dr
            while (f in 0..7 && r in 0..7) {
                val p = board[r * 8 + f]
                if (p != null) {
                    if (p.color == byColor && (p.type == PieceType.ROOK || p.type == PieceType.QUEEN)) {
                        return true
                    }
                    break
                }
                f += df
                r += dr
            }
        }

        // Diagonal sliders (bishop / queen)
        for ((df, dr) in DIAG_DIRS) {
            var f = tf + df
            var r = tr + dr
            while (f in 0..7 && r in 0..7) {
                val p = board[r * 8 + f]
                if (p != null) {
                    if (p.color == byColor && (p.type == PieceType.BISHOP || p.type == PieceType.QUEEN)) {
                        return true
                    }
                    break
                }
                f += df
                r += dr
            }
        }

        return false
    }

    fun isInCheck(color: PieceColor = sideToMove): Boolean {
        val kingSq = findKing(color) ?: return false
        return isSquareAttacked(kingSq, color.opposite)
    }

    fun legalMoves(): List<Move> {
        val pseudo = generatePseudoLegalMoves()
        val legal = ArrayList<Move>(pseudo.size)
        for (move in pseudo) {
            val next = applyMoveUnchecked(move)
            if (!next.isInCheck(sideToMove)) {
                legal.add(move)
            }
        }
        return legal
    }

    fun legalMovesFrom(from: Square): List<Move> {
        val piece = board[from.index] ?: return emptyList()
        if (piece.color != sideToMove) return emptyList()
        return legalMoves().filter { it.from == from }
    }

    /**
     * Checks whether a visualization arrow from [from] to [to] matches a valid movement
     * geometry for the piece on [from] — works for both White and Black regardless of turn,
     * friendly pieces on [to], pins, or intervening blockers. This allows visualizing
     * x-rays, batteries, pins, recaptures, and multi-move tactics (e.g. Qh5 -> e8 through g6).
     */
    fun isValidArrowMove(from: Square, to: Square): Boolean {
        if (from == to) return false
        val piece = board[from.index] ?: return false
        val df = to.file - from.file
        val dr = to.rank - from.rank
        val absDf = kotlin.math.abs(df)
        val absDr = kotlin.math.abs(dr)

        return when (piece.type) {
            PieceType.PAWN -> {
                val dir = if (piece.color == PieceColor.WHITE) 1 else -1
                val startRank = if (piece.color == PieceColor.WHITE) 1 else 6
                when {
                    // Forward 1-step push
                    df == 0 && dr == dir -> true
                    // Forward 2-step push from starting rank
                    df == 0 && dr == dir * 2 && from.rank == startRank -> true
                    // Diagonal 1-step attack / defense / recapture arrow
                    absDf == 1 && dr == dir -> true
                    else -> false
                }
            }
            PieceType.KNIGHT -> (absDf == 1 && absDr == 2) || (absDf == 2 && absDr == 1)
            PieceType.BISHOP -> absDf == absDr
            PieceType.ROOK -> df == 0 || dr == 0
            PieceType.QUEEN -> absDf == absDr || df == 0 || dr == 0
            PieceType.KING -> {
                if (absDf <= 1 && absDr <= 1) {
                    true
                } else if (dr == 0 && absDf == 2) {
                    (piece.color == PieceColor.WHITE && from == Square.E1) ||
                        (piece.color == PieceColor.BLACK && from == Square.E8)
                } else {
                    false
                }
            }
        }
    }

    fun applyMove(move: Move): ChessPosition? {
        val matched = legalMoves().firstOrNull {
            it.from == move.from && it.to == move.to && it.promotion == move.promotion
        } ?: return null
        return applyMoveUnchecked(matched)
    }

    fun applyMoveUnchecked(move: Move): ChessPosition {
        val next = board.copyOf()
        val moving = next[move.from.index]!!
        val captured = next[move.to.index]

        next[move.from.index] = null

        if (move.isEnPassant) {
            val capturedPawnRank = if (moving.color == PieceColor.WHITE) move.to.rank - 1 else move.to.rank + 1
            next[capturedPawnRank * 8 + move.to.file] = null
        }

        if (move.isCastleKingSide) {
            if (moving.color == PieceColor.WHITE) {
                next[Square.F1.index] = next[Square.H1.index]
                next[Square.H1.index] = null
            } else {
                next[Square.F8.index] = next[Square.H8.index]
                next[Square.H8.index] = null
            }
        } else if (move.isCastleQueenSide) {
            if (moving.color == PieceColor.WHITE) {
                next[Square.D1.index] = next[Square.A1.index]
                next[Square.A1.index] = null
            } else {
                next[Square.D8.index] = next[Square.A8.index]
                next[Square.A8.index] = null
            }
        }

        val placedPiece = if (move.promotion != null) Piece(moving.color, move.promotion) else moving
        next[move.to.index] = placedPiece

        // Update castling rights
        var wk = castlingRights.whiteKingSide
        var wq = castlingRights.whiteQueenSide
        var bk = castlingRights.blackKingSide
        var bq = castlingRights.blackQueenSide

        when (move.from) {
            Square.E1 -> { wk = false; wq = false }
            Square.H1 -> wk = false
            Square.A1 -> wq = false
            Square.E8 -> { bk = false; bq = false }
            Square.H8 -> bk = false
            Square.A8 -> bq = false
        }
        when (move.to) {
            Square.H1 -> wk = false
            Square.A1 -> wq = false
            Square.H8 -> bk = false
            Square.A8 -> bq = false
        }

        // Update en passant square
        val nextEp = if (moving.type == PieceType.PAWN && kotlin.math.abs(move.to.rank - move.from.rank) == 2) {
            Square.of(move.from.file, (move.from.rank + move.to.rank) / 2)
        } else {
            null
        }

        val resetClock = moving.type == PieceType.PAWN || captured != null || move.isEnPassant
        val nextHalfMove = if (resetClock) 0 else halfMoveClock + 1
        val nextFullMove = if (sideToMove == PieceColor.BLACK) fullMoveNumber + 1 else fullMoveNumber

        return ChessPosition(
            board = next,
            sideToMove = sideToMove.opposite,
            castlingRights = CastlingRights(wk, wq, bk, bq),
            enPassantSquare = nextEp,
            halfMoveClock = nextHalfMove,
            fullMoveNumber = nextFullMove
        )
    }

    private fun generatePseudoLegalMoves(): List<Move> {
        val moves = ArrayList<Move>(48)
        for (i in 0 until 64) {
            val piece = board[i] ?: continue
            if (piece.color != sideToMove) continue
            val from = Square(i)
            when (piece.type) {
                PieceType.PAWN -> addPawnMoves(from, piece.color, moves)
                PieceType.KNIGHT -> addKnightMoves(from, piece.color, moves)
                PieceType.BISHOP -> addSlidingMoves(from, piece.color, DIAG_DIRS, moves)
                PieceType.ROOK -> addSlidingMoves(from, piece.color, ORTHO_DIRS, moves)
                PieceType.QUEEN -> {
                    addSlidingMoves(from, piece.color, ORTHO_DIRS, moves)
                    addSlidingMoves(from, piece.color, DIAG_DIRS, moves)
                }
                PieceType.KING -> addKingMoves(from, piece.color, moves)
            }
        }
        return moves
    }

    private fun addPawnMoves(from: Square, color: PieceColor, moves: MutableList<Move>) {
        val dir = if (color == PieceColor.WHITE) 1 else -1
        val startRank = if (color == PieceColor.WHITE) 1 else 6
        val promoRank = if (color == PieceColor.WHITE) 7 else 0

        // Forward 1
        val oneStep = from.offset(0, dir)
        if (oneStep != null && board[oneStep.index] == null) {
            if (oneStep.rank == promoRank) {
                for (pt in PieceType.PROMOTION_TYPES) {
                    moves.add(Move(from, oneStep, promotion = pt))
                }
            } else {
                moves.add(Move(from, oneStep))
                // Forward 2 from start rank
                if (from.rank == startRank) {
                    val twoStep = from.offset(0, dir * 2)
                    if (twoStep != null && board[twoStep.index] == null) {
                        moves.add(Move(from, twoStep))
                    }
                }
            }
        }

        // Captures (including en passant)
        for (df in intArrayOf(-1, 1)) {
            val target = from.offset(df, dir) ?: continue
            val targetPiece = board[target.index]
            if (targetPiece != null && targetPiece.color != color) {
                if (target.rank == promoRank) {
                    for (pt in PieceType.PROMOTION_TYPES) {
                        moves.add(Move(from, target, promotion = pt))
                    }
                } else {
                    moves.add(Move(from, target))
                }
            } else if (enPassantSquare != null && target == enPassantSquare) {
                moves.add(Move(from, target, isEnPassant = true))
            }
        }
    }

    private fun addKnightMoves(from: Square, color: PieceColor, moves: MutableList<Move>) {
        for ((df, dr) in KNIGHT_OFFSETS) {
            val target = from.offset(df, dr) ?: continue
            val targetPiece = board[target.index]
            if (targetPiece == null || targetPiece.color != color) {
                moves.add(Move(from, target))
            }
        }
    }

    private fun addSlidingMoves(
        from: Square,
        color: PieceColor,
        dirs: Array<IntArray>,
        moves: MutableList<Move>
    ) {
        for ((df, dr) in dirs) {
            var cur = from.offset(df, dr)
            while (cur != null) {
                val targetPiece = board[cur.index]
                if (targetPiece == null) {
                    moves.add(Move(from, cur))
                } else {
                    if (targetPiece.color != color) {
                        moves.add(Move(from, cur))
                    }
                    break
                }
                cur = cur.offset(df, dr)
            }
        }
    }

    private fun addKingMoves(from: Square, color: PieceColor, moves: MutableList<Move>) {
        for (df in -1..1) {
            for (dr in -1..1) {
                if (df == 0 && dr == 0) continue
                val target = from.offset(df, dr) ?: continue
                val targetPiece = board[target.index]
                if (targetPiece == null || targetPiece.color != color) {
                    moves.add(Move(from, target))
                }
            }
        }

        // Castling
        val opponent = color.opposite
        if (color == PieceColor.WHITE && from == Square.E1 && !isSquareAttacked(Square.E1, opponent)) {
            if (castlingRights.whiteKingSide &&
                board[Square.H1.index]?.let { it.color == PieceColor.WHITE && it.type == PieceType.ROOK } == true &&
                board[Square.F1.index] == null &&
                board[Square.G1.index] == null &&
                !isSquareAttacked(Square.F1, opponent) &&
                !isSquareAttacked(Square.G1, opponent)
            ) {
                moves.add(Move(Square.E1, Square.G1, isCastleKingSide = true))
            }
            if (castlingRights.whiteQueenSide &&
                board[Square.A1.index]?.let { it.color == PieceColor.WHITE && it.type == PieceType.ROOK } == true &&
                board[Square.D1.index] == null &&
                board[Square.C1.index] == null &&
                board[Square.B1.index] == null &&
                !isSquareAttacked(Square.D1, opponent) &&
                !isSquareAttacked(Square.C1, opponent)
            ) {
                moves.add(Move(Square.E1, Square.C1, isCastleQueenSide = true))
            }
        } else if (color == PieceColor.BLACK && from == Square.E8 && !isSquareAttacked(Square.E8, opponent)) {
            if (castlingRights.blackKingSide &&
                board[Square.H8.index]?.let { it.color == PieceColor.BLACK && it.type == PieceType.ROOK } == true &&
                board[Square.F8.index] == null &&
                board[Square.G8.index] == null &&
                !isSquareAttacked(Square.F8, opponent) &&
                !isSquareAttacked(Square.G8, opponent)
            ) {
                moves.add(Move(Square.E8, Square.G8, isCastleKingSide = true))
            }
            if (castlingRights.blackQueenSide &&
                board[Square.A8.index]?.let { it.color == PieceColor.BLACK && it.type == PieceType.ROOK } == true &&
                board[Square.D8.index] == null &&
                board[Square.C8.index] == null &&
                board[Square.B8.index] == null &&
                !isSquareAttacked(Square.D8, opponent) &&
                !isSquareAttacked(Square.C8, opponent)
            ) {
                moves.add(Move(Square.E8, Square.C8, isCastleQueenSide = true))
            }
        }
    }

    fun toSan(move: Move): String {
        val piece = board[move.from.index] ?: return move.uci
        val sb = StringBuilder()

        if (move.isCastleKingSide) {
            sb.append("O-O")
        } else if (move.isCastleQueenSide) {
            sb.append("O-O-O")
        } else {
            val isCapture = board[move.to.index] != null || move.isEnPassant
            if (piece.type == PieceType.PAWN) {
                if (isCapture) {
                    sb.append(move.from.fileChar)
                    sb.append('x')
                }
                sb.append(move.to.algebraic)
                if (move.promotion != null) {
                    sb.append('=')
                    sb.append(move.promotion.sanLetter)
                }
            } else {
                sb.append(piece.type.sanLetter)
                // Disambiguation across other legal moves of same piece type to same target
                val ambiguous = legalMoves().filter { other ->
                    other.from != move.from &&
                        other.to == move.to &&
                        board[other.from.index]?.type == piece.type
                }
                if (ambiguous.isNotEmpty()) {
                    val sameFile = ambiguous.any { it.from.file == move.from.file }
                    val sameRank = ambiguous.any { it.from.rank == move.from.rank }
                    if (!sameFile) {
                        sb.append(move.from.fileChar)
                    } else if (!sameRank) {
                        sb.append(move.from.rankChar)
                    } else {
                        sb.append(move.from.algebraic)
                    }
                }
                if (isCapture) sb.append('x')
                sb.append(move.to.algebraic)
            }
        }

        val after = applyMoveUnchecked(move)
        if (after.isInCheck(after.sideToMove)) {
            if (after.legalMoves().isEmpty()) {
                sb.append('#')
            } else {
                sb.append('+')
            }
        }

        return sb.toString()
    }

    fun parseSan(rawSan: String): Move? {
        var s = rawSan.trim()
        if (s.isEmpty()) return null

        // Strip trailing annotations, check/mate symbols
        while (s.isNotEmpty() && (s.last() == '+' || s.last() == '#' || s.last() == '!' || s.last() == '?')) {
            s = s.dropLast(1)
        }
        // Normalize castling
        val normalized = s.replace('0', 'O')
        val legal = legalMoves()
        if (normalized == "O-O") {
            return legal.firstOrNull { it.isCastleKingSide }
        }
        if (normalized == "O-O-O") {
            return legal.firstOrNull { it.isCastleQueenSide }
        }

        // Check for promotion suffix e.g. "=Q" or "Q"
        var promotion: PieceType? = null
        val eqIdx = s.indexOf('=')
        if (eqIdx >= 0 && eqIdx < s.length - 1) {
            promotion = PieceType.fromChar(s[eqIdx + 1])
            s = s.substring(0, eqIdx)
        } else if (s.length >= 3 && s.last().uppercaseChar() in charArrayOf('Q', 'R', 'B', 'N') &&
            s[s.length - 2].isDigit()
        ) {
            promotion = PieceType.fromChar(s.last())
            s = s.dropLast(1)
        }

        // Check if UCI format (e.g. e2e4 or e7e8q)
        if (s.length == 4 && s[0] in 'a'..'h' && s[1] in '1'..'8' && s[2] in 'a'..'h' && s[3] in '1'..'8') {
            val from = Square.fromAlgebraic(s.substring(0, 2))
            val to = Square.fromAlgebraic(s.substring(2, 4))
            if (from != null && to != null) {
                val uciMatch = legal.firstOrNull { it.from == from && it.to == to && it.promotion == promotion }
                if (uciMatch != null) return uciMatch
            }
        }

        if (s.length < 2) return null
        val destStr = s.takeLast(2)
        val dest = Square.fromAlgebraic(destStr) ?: return null
        var prefix = s.dropLast(2).replace("x", "")

        val pieceType: PieceType
        if (prefix.isNotEmpty() && prefix[0] in charArrayOf('K', 'Q', 'R', 'B', 'N')) {
            pieceType = PieceType.fromChar(prefix[0]) ?: return null
            prefix = prefix.drop(1)
        } else {
            pieceType = PieceType.PAWN
        }

        var fromFile: Int? = null
        var fromRank: Int? = null
        for (ch in prefix) {
            when (ch) {
                in 'a'..'h' -> fromFile = ch - 'a'
                in '1'..'8' -> fromRank = ch - '1'
                else -> return null
            }
        }

        val candidates = legal.filter { move ->
            val p = board[move.from.index] ?: return@filter false
            p.type == pieceType &&
                move.to == dest &&
                (fromFile == null || move.from.file == fromFile) &&
                (fromRank == null || move.from.rank == fromRank) &&
                (promotion == null || move.promotion == promotion)
        }

        return candidates.singleOrNull() ?: candidates.firstOrNull { it.promotion == PieceType.QUEEN }
    }

    fun isInsufficientMaterial(): Boolean {
        val whitePieces = mutableListOf<Pair<Square, PieceType>>()
        val blackPieces = mutableListOf<Pair<Square, PieceType>>()
        for (i in 0 until 64) {
            val p = board[i] ?: continue
            if (p.type == PieceType.KING) continue
            if (p.color == PieceColor.WHITE) whitePieces.add(Square(i) to p.type)
            else blackPieces.add(Square(i) to p.type)
        }
        val total = whitePieces.size + blackPieces.size
        if (total == 0) return true // K vs K
        if (total == 1) {
            val type = (whitePieces + blackPieces).first().second
            return type == PieceType.BISHOP || type == PieceType.KNIGHT
        }
        if (whitePieces.size == 1 && blackPieces.size == 1) {
            val (ws, wt) = whitePieces.first()
            val (bs, bt) = blackPieces.first()
            if (wt == PieceType.BISHOP && bt == PieceType.BISHOP && ws.isLight == bs.isLight) {
                return true
            }
        }
        return false
    }

    fun gameStatus(repetitionCount: Int = 1): GameStatus {
        val inCheck = isInCheck(sideToMove)
        val hasLegalMoves = legalMoves().isNotEmpty()
        return when {
            !hasLegalMoves && inCheck -> {
                if (sideToMove == PieceColor.WHITE) GameStatus.CHECKMATE_BLACK
                else GameStatus.CHECKMATE_WHITE
            }
            !hasLegalMoves -> GameStatus.STALEMATE
            halfMoveClock >= 100 -> GameStatus.DRAW_FIFTY_MOVE
            repetitionCount >= 3 -> GameStatus.DRAW_REPETITION
            isInsufficientMaterial() -> GameStatus.DRAW_INSUFFICIENT_MATERIAL
            inCheck -> GameStatus.CHECK
            else -> GameStatus.ONGOING
        }
    }

    fun capturedSummary(): CapturedSummary {
        val expected = mapOf(
            PieceType.PAWN to 8,
            PieceType.KNIGHT to 2,
            PieceType.BISHOP to 2,
            PieceType.ROOK to 2,
            PieceType.QUEEN to 1
        )
        val whiteCounts = mutableMapOf<PieceType, Int>()
        val blackCounts = mutableMapOf<PieceType, Int>()
        var whiteMaterial = 0
        var blackMaterial = 0

        for (i in 0 until 64) {
            val p = board[i] ?: continue
            if (p.type == PieceType.KING) continue
            if (p.color == PieceColor.WHITE) {
                whiteCounts[p.type] = (whiteCounts[p.type] ?: 0) + 1
                whiteMaterial += p.type.materialValue
            } else {
                blackCounts[p.type] = (blackCounts[p.type] ?: 0) + 1
                blackMaterial += p.type.materialValue
            }
        }

        val order = listOf(
            PieceType.QUEEN,
            PieceType.ROOK,
            PieceType.BISHOP,
            PieceType.KNIGHT,
            PieceType.PAWN
        )
        val whiteCaptured = mutableListOf<PieceType>()
        val blackCaptured = mutableListOf<PieceType>()
        for (type in order) {
            val maxCount = expected[type] ?: 0
            val missingBlack = (maxCount - (blackCounts[type] ?: 0)).coerceAtLeast(0)
            repeat(missingBlack) { whiteCaptured.add(type) }
            val missingWhite = (maxCount - (whiteCounts[type] ?: 0)).coerceAtLeast(0)
            repeat(missingWhite) { blackCaptured.add(type) }
        }

        return CapturedSummary(
            whiteCaptured = whiteCaptured,
            blackCaptured = blackCaptured,
            materialAdvantage = whiteMaterial - blackMaterial
        )
    }

    /**
     * Canonical position key for threefold repetition detection.
     */
    fun positionKey(): String {
        val effectiveEp = enPassantSquare?.takeIf { ep ->
            legalMoves().any { it.isEnPassant && it.to == ep }
        }?.algebraic ?: "-"
        return "${placementFen()} ${sideToMove.fenChar} ${castlingRights.toFen()} $effectiveEp"
    }

    fun placementFen(): String {
        val sb = StringBuilder()
        for (rank in 7 downTo 0) {
            var empty = 0
            for (file in 0..7) {
                val p = board[rank * 8 + file]
                if (p == null) {
                    empty++
                } else {
                    if (empty > 0) {
                        sb.append(empty)
                        empty = 0
                    }
                    sb.append(p.fenChar)
                }
            }
            if (empty > 0) sb.append(empty)
            if (rank > 0) sb.append('/')
        }
        return sb.toString()
    }

    fun toFen(): String {
        val ep = enPassantSquare?.algebraic ?: "-"
        return "${placementFen()} ${sideToMove.fenChar} ${castlingRights.toFen()} $ep $halfMoveClock $fullMoveNumber"
    }

    fun isValidForAnalysis(): String? {
        var whiteKings = 0
        var blackKings = 0
        for (i in 0 until 64) {
            val p = board[i] ?: continue
            if (p.type == PieceType.KING) {
                if (p.color == PieceColor.WHITE) whiteKings++ else blackKings++
            }
            if (p.type == PieceType.PAWN) {
                val r = i ushr 3
                if (r == 0 || r == 7) {
                    return "Pawns cannot be placed on rank 1 or rank 8."
                }
            }
        }
        if (whiteKings != 1) return "Position must have exactly 1 White king."
        if (blackKings != 1) return "Position must have exactly 1 Black king."
        val wk = findKing(PieceColor.WHITE)!!
        val bk = findKing(PieceColor.BLACK)!!
        if (wk.chebyshevDistance(bk) <= 1) return "Kings cannot be adjacent."
        if (isInCheck(sideToMove.opposite)) {
            val other = if (sideToMove == PieceColor.WHITE) "Black" else "White"
            return "$other king is already in check while it is not their turn."
        }
        return null
    }

    companion object {
        const val STARTING_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        const val EMPTY_FEN = "8/8/8/8/8/8/8/8 w - - 0 1"

        private val KNIGHT_OFFSETS = arrayOf(
            intArrayOf(-2, -1), intArrayOf(-2, 1),
            intArrayOf(-1, -2), intArrayOf(-1, 2),
            intArrayOf(1, -2), intArrayOf(1, 2),
            intArrayOf(2, -1), intArrayOf(2, 1)
        )
        private val ORTHO_DIRS = arrayOf(
            intArrayOf(1, 0), intArrayOf(-1, 0),
            intArrayOf(0, 1), intArrayOf(0, -1)
        )
        private val DIAG_DIRS = arrayOf(
            intArrayOf(1, 1), intArrayOf(1, -1),
            intArrayOf(-1, 1), intArrayOf(-1, -1)
        )

        fun startingPosition(): ChessPosition = fromFen(STARTING_FEN).getOrThrow()

        fun emptyPosition(): ChessPosition =
            ChessPosition(arrayOfNulls(64), PieceColor.WHITE, CastlingRights.NONE, null, 0, 1)

        fun fromFen(rawFen: String): Result<ChessPosition> {
            val trimmed = rawFen.trim()
            if (trimmed.isEmpty()) {
                return Result.failure(IllegalArgumentException("FEN is empty"))
            }
            val parts = trimmed.split(Regex("\\s+"))
            if (parts.size < 2) {
                return Result.failure(IllegalArgumentException("FEN must include board placement and active color"))
            }

            val ranks = parts[0].split('/')
            if (ranks.size != 8) {
                return Result.failure(IllegalArgumentException("FEN board must have 8 ranks"))
            }

            val board = arrayOfNulls<Piece?>(64)
            for (rankIdx in 0..7) {
                val boardRank = 7 - rankIdx
                val rankStr = ranks[rankIdx]
                var file = 0
                for (ch in rankStr) {
                    if (ch in '1'..'8') {
                        file += (ch - '0')
                    } else {
                        val piece = Piece.fromFenChar(ch)
                            ?: return Result.failure(IllegalArgumentException("Invalid piece character '$ch' in FEN"))
                        if (file > 7) {
                            return Result.failure(IllegalArgumentException("Too many squares in FEN rank ${boardRank + 1}"))
                        }
                        board[boardRank * 8 + file] = piece
                        file++
                    }
                }
                if (file != 8) {
                    return Result.failure(IllegalArgumentException("FEN rank ${boardRank + 1} has $file squares (expected 8)"))
                }
            }

            val side = when (parts[1]) {
                "w" -> PieceColor.WHITE
                "b" -> PieceColor.BLACK
                else -> return Result.failure(IllegalArgumentException("Invalid active color '${parts[1]}' (expected 'w' or 'b')"))
            }

            val castlingRaw = if (parts.size >= 3) {
                CastlingRights.fromFen(parts[2])
                    ?: return Result.failure(IllegalArgumentException("Invalid castling rights '${parts[2]}'"))
            } else {
                CastlingRights.NONE
            }
            val castling = sanitizeCastling(board, castlingRaw)

            val ep = if (parts.size >= 4 && parts[3] != "-") {
                Square.fromAlgebraic(parts[3])
                    ?: return Result.failure(IllegalArgumentException("Invalid en passant square '${parts[3]}'"))
            } else {
                null
            }

            val halfMove = if (parts.size >= 5) {
                parts[4].toIntOrNull()?.coerceAtLeast(0)
                    ?: return Result.failure(IllegalArgumentException("Invalid halfmove clock '${parts[4]}'"))
            } else 0

            val fullMove = if (parts.size >= 6) {
                parts[5].toIntOrNull()?.coerceAtLeast(1)
                    ?: return Result.failure(IllegalArgumentException("Invalid fullmove number '${parts[5]}'"))
            } else 1

            return Result.success(ChessPosition(board, side, castling, ep, halfMove, fullMove))
        }

        private fun sanitizeCastling(board: Array<Piece?>, rights: CastlingRights): CastlingRights {
            val whiteKingOnE1 = board[Square.E1.index]?.let {
                it.color == PieceColor.WHITE && it.type == PieceType.KING
            } == true
            val blackKingOnE8 = board[Square.E8.index]?.let {
                it.color == PieceColor.BLACK && it.type == PieceType.KING
            } == true
            val wk = whiteKingOnE1 && rights.whiteKingSide && board[Square.H1.index]?.let {
                it.color == PieceColor.WHITE && it.type == PieceType.ROOK
            } == true
            val wq = whiteKingOnE1 && rights.whiteQueenSide && board[Square.A1.index]?.let {
                it.color == PieceColor.WHITE && it.type == PieceType.ROOK
            } == true
            val bk = blackKingOnE8 && rights.blackKingSide && board[Square.H8.index]?.let {
                it.color == PieceColor.BLACK && it.type == PieceType.ROOK
            } == true
            val bq = blackKingOnE8 && rights.blackQueenSide && board[Square.A8.index]?.let {
                it.color == PieceColor.BLACK && it.type == PieceType.ROOK
            } == true
            return CastlingRights(wk, wq, bk, bq)
        }
    }
}
