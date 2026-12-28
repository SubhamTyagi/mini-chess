package io.github.subhamtyagi.mini.chess.chess

import kotlin.math.abs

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
            if (p != null && p.color == color && p.type == PieceType.KING) return Square(i)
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
    ): ChessPosition = ChessPosition(
        board.copyOf(),
        sideToMove,
        ChessNotation.sanitizeCastling(board, castlingRights),
        null,
        0,
        fullMoveNumber
    )

    fun isSquareAttacked(target: Square, byColor: PieceColor): Boolean {
        val tf = target.file
        val tr = target.rank

        val pawnSourceRank = if (byColor == PieceColor.WHITE) tr - 1 else tr + 1
        if (pawnSourceRank in 0..7) {
            for (df in intArrayOf(-1, 1)) {
                val pf = tf + df
                if (pf in 0..7 && isPieceAt(pf, pawnSourceRank, byColor, PieceType.PAWN)) return true
            }
        }
        for ((df, dr) in KNIGHT_OFFSETS) {
            val nf = tf + df
            val nr = tr + dr
            if (nf in 0..7 && nr in 0..7 && isPieceAt(nf, nr, byColor, PieceType.KNIGHT)) return true
        }
        for (df in -1..1) {
            for (dr in -1..1) {
                if (df == 0 && dr == 0) continue
                val kf = tf + df
                val kr = tr + dr
                if (kf in 0..7 && kr in 0..7 && isPieceAt(kf, kr, byColor, PieceType.KING)) return true
            }
        }
        return hasSliderAttack(tf, tr, byColor, ORTHO_DIRS, PieceType.ROOK) ||
            hasSliderAttack(tf, tr, byColor, DIAG_DIRS, PieceType.BISHOP)
    }

    private fun isPieceAt(file: Int, rank: Int, color: PieceColor, type: PieceType): Boolean {
        val p = board[rank * 8 + file]
        return p != null && p.color == color && p.type == type
    }

    private fun hasSliderAttack(
        tf: Int,
        tr: Int,
        byColor: PieceColor,
        dirs: Array<IntArray>,
        primaryType: PieceType
    ): Boolean {
        for ((df, dr) in dirs) {
            var f = tf + df
            var r = tr + dr
            while (f in 0..7 && r in 0..7) {
                val p = board[r * 8 + f]
                if (p != null) {
                    if (p.color == byColor && (p.type == primaryType || p.type == PieceType.QUEEN)) return true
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
        return pseudo.filterTo(ArrayList(pseudo.size)) { !applyMoveUnchecked(it).isInCheck(sideToMove) }
    }

    fun legalMovesFrom(from: Square): List<Move> {
        val piece = board[from.index] ?: return emptyList()
        if (piece.color != sideToMove) return emptyList()
        return legalMoves().filter { it.from == from }
    }

    /**
     * Checks whether a visualization arrow from [from] to [to] matches a valid movement
     * geometry for the piece on [from] — works for both White and Black regardless of turn,
     * friendly pieces on [to], pins, or intervening blockers.
     */
    fun isValidArrowMove(from: Square, to: Square): Boolean {
        if (from == to) return false
        val piece = board[from.index] ?: return false
        val df = to.file - from.file
        val dr = to.rank - from.rank
        val absDf = abs(df)
        val absDr = abs(dr)

        return when (piece.type) {
            PieceType.PAWN -> {
                val dir = if (piece.color == PieceColor.WHITE) 1 else -1
                val startRank = if (piece.color == PieceColor.WHITE) 1 else 6
                (df == 0 && dr == dir) ||
                    (df == 0 && dr == dir * 2 && from.rank == startRank) ||
                    (absDf == 1 && dr == dir)
            }
            PieceType.KNIGHT -> (absDf == 1 && absDr == 2) || (absDf == 2 && absDr == 1)
            PieceType.BISHOP -> absDf == absDr
            PieceType.ROOK -> df == 0 || dr == 0
            PieceType.QUEEN -> absDf == absDr || df == 0 || dr == 0
            PieceType.KING -> (absDf <= 1 && absDr <= 1) || (
                dr == 0 && absDf == 2 && (
                    (piece.color == PieceColor.WHITE && from == Square.E1) ||
                        (piece.color == PieceColor.BLACK && from == Square.E8)
                    )
                )
        }
    }

    /**
     * Applies one step of numbered visual arrows simultaneously using pre-step board occupants
     * so multiple alternative arrows from the same square (e.g. Nf6->g5 and Nf6->e5) both
     * resolve from their pre-step origin, then vacate the origin and populate every destination.
     */
    internal fun applyArrowStep(
        stepArrows: List<BoardArrow>,
        previousDoublePushTargets: Set<Square> = emptySet()
    ): Pair<ChessPosition, Set<Square>> {
        if (stepArrows.isEmpty()) return this to emptySet()
        val next = board.copyOf()
        val landedPieces = ArrayList<Pair<Square, Piece>>(stepArrows.size)
        val newDoublePushes = mutableSetOf<Square>()
        var nextCastling = castlingRights
        var lastMovingColor = sideToMove

        for (arrow in stepArrows) {
            val moving = board[arrow.from.index] ?: continue
            lastMovingColor = moving.color
            next[arrow.from.index] = null

            if (moving.type == PieceType.KING && abs(arrow.to.file - arrow.from.file) == 2 && arrow.from.rank == arrow.to.rank) {
                val rookMove = when {
                    moving.color == PieceColor.WHITE && arrow.from == Square.E1 && arrow.to == Square.G1 ->
                        Square.H1 to Square.F1
                    moving.color == PieceColor.WHITE && arrow.from == Square.E1 && arrow.to == Square.C1 ->
                        Square.A1 to Square.D1
                    moving.color == PieceColor.BLACK && arrow.from == Square.E8 && arrow.to == Square.G8 ->
                        Square.H8 to Square.F8
                    moving.color == PieceColor.BLACK && arrow.from == Square.E8 && arrow.to == Square.C8 ->
                        Square.A8 to Square.D8
                    else -> null
                }
                if (rookMove != null) {
                    val rook = board[rookMove.first.index]
                    if (rook != null && rook.type == PieceType.ROOK) {
                        next[rookMove.first.index] = null
                        landedPieces.add(rookMove.second to rook)
                    }
                }
            }

            if (moving.type == PieceType.PAWN && arrow.from.file != arrow.to.file && board[arrow.to.index] == null) {
                val capturedPawnSq = Square.of(arrow.to.file, arrow.from.rank)
                val epPiece = board[capturedPawnSq.index]
                if (capturedPawnSq in previousDoublePushTargets &&
                    epPiece != null &&
                    epPiece.type == PieceType.PAWN &&
                    epPiece.color != moving.color
                ) {
                    next[capturedPawnSq.index] = null
                }
            }

            if (moving.type == PieceType.PAWN && abs(arrow.to.rank - arrow.from.rank) == 2) {
                newDoublePushes.add(arrow.to)
            }

            val landed = if (moving.type == PieceType.PAWN && (arrow.to.rank == 7 || arrow.to.rank == 0)) {
                Piece(moving.color, PieceType.QUEEN)
            } else {
                moving
            }
            landedPieces.add(arrow.to to landed)
            nextCastling = updateCastlingRights(nextCastling, Move(arrow.from, arrow.to))
        }

        for ((sq, piece) in landedPieces) {
            next[sq.index] = piece
        }

        val updated = ChessPosition(
            board = next,
            sideToMove = lastMovingColor.opposite,
            castlingRights = nextCastling,
            enPassantSquare = null,
            halfMoveClock = halfMoveClock,
            fullMoveNumber = fullMoveNumber
        )
        return updated to newDoublePushes
    }

    fun applyNullMove(): ChessPosition? {
        if (isInCheck(sideToMove)) return null
        return ChessPosition(
            board = board.copyOf(),
            sideToMove = sideToMove.opposite,
            castlingRights = castlingRights,
            enPassantSquare = null,
            halfMoveClock = halfMoveClock + 1,
            fullMoveNumber = if (sideToMove == PieceColor.BLACK) fullMoveNumber + 1 else fullMoveNumber
        )
    }

    fun applyMove(move: Move): ChessPosition? {
        if (move.isNullMove) return applyNullMove()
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

        applyCastleRookMove(next, move, moving.color)
        next[move.to.index] = if (move.promotion != null) Piece(moving.color, move.promotion) else moving

        val nextCastling = updateCastlingRights(castlingRights, move)
        val nextEp = if (moving.type == PieceType.PAWN && abs(move.to.rank - move.from.rank) == 2) {
            Square.of(move.from.file, (move.from.rank + move.to.rank) / 2)
        } else null
        val resetClock = moving.type == PieceType.PAWN || captured != null || move.isEnPassant

        return ChessPosition(
            board = next,
            sideToMove = sideToMove.opposite,
            castlingRights = nextCastling,
            enPassantSquare = nextEp,
            halfMoveClock = if (resetClock) 0 else halfMoveClock + 1,
            fullMoveNumber = if (sideToMove == PieceColor.BLACK) fullMoveNumber + 1 else fullMoveNumber
        )
    }

    private fun applyCastleRookMove(next: Array<Piece?>, move: Move, color: PieceColor) {
        if (move.isCastleKingSide) {
            val (from, to) = if (color == PieceColor.WHITE) Square.H1 to Square.F1 else Square.H8 to Square.F8
            next[to.index] = next[from.index]
            next[from.index] = null
        } else if (move.isCastleQueenSide) {
            val (from, to) = if (color == PieceColor.WHITE) Square.A1 to Square.D1 else Square.A8 to Square.D8
            next[to.index] = next[from.index]
            next[from.index] = null
        }
    }

    private fun updateCastlingRights(rights: CastlingRights, move: Move): CastlingRights {
        var wk = rights.whiteKingSide
        var wq = rights.whiteQueenSide
        var bk = rights.blackKingSide
        var bq = rights.blackQueenSide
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
        return CastlingRights(wk, wq, bk, bq)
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

        val oneStep = from.offset(0, dir)
        if (oneStep != null && board[oneStep.index] == null) {
            addPawnMoveOrPromotions(from, oneStep, promoRank, moves)
            if (oneStep.rank != promoRank && from.rank == startRank) {
                val twoStep = from.offset(0, dir * 2)
                if (twoStep != null && board[twoStep.index] == null) moves.add(Move(from, twoStep))
            }
        }

        for (df in intArrayOf(-1, 1)) {
            val target = from.offset(df, dir) ?: continue
            val targetPiece = board[target.index]
            if (targetPiece != null && targetPiece.color != color) {
                addPawnMoveOrPromotions(from, target, promoRank, moves)
            } else if (enPassantSquare != null && target == enPassantSquare) {
                moves.add(Move(from, target, isEnPassant = true))
            }
        }
    }

    private fun addPawnMoveOrPromotions(from: Square, to: Square, promoRank: Int, moves: MutableList<Move>) {
        if (to.rank == promoRank) {
            for (pt in PieceType.PROMOTION_TYPES) moves.add(Move(from, to, promotion = pt))
        } else {
            moves.add(Move(from, to))
        }
    }

    private fun addKnightMoves(from: Square, color: PieceColor, moves: MutableList<Move>) {
        for ((df, dr) in KNIGHT_OFFSETS) {
            val target = from.offset(df, dr) ?: continue
            val targetPiece = board[target.index]
            if (targetPiece == null || targetPiece.color != color) moves.add(Move(from, target))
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
                    if (targetPiece.color != color) moves.add(Move(from, cur))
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
                if (targetPiece == null || targetPiece.color != color) moves.add(Move(from, target))
            }
        }
        addCastlingMoves(from, color, moves)
    }

    private fun addCastlingMoves(from: Square, color: PieceColor, moves: MutableList<Move>) {
        val homeRank = if (color == PieceColor.WHITE) 0 else 7
        val kingStart = Square.of(4, homeRank)
        if (from != kingStart) return
        val opponent = color.opposite
        if (isSquareAttacked(kingStart, opponent)) return

        val canKingSide = if (color == PieceColor.WHITE) castlingRights.whiteKingSide else castlingRights.blackKingSide
        val canQueenSide = if (color == PieceColor.WHITE) castlingRights.whiteQueenSide else castlingRights.blackQueenSide

        if (canKingSide &&
            isPieceAt(7, homeRank, color, PieceType.ROOK) &&
            board[homeRank * 8 + 5] == null &&
            board[homeRank * 8 + 6] == null &&
            !isSquareAttacked(Square.of(5, homeRank), opponent) &&
            !isSquareAttacked(Square.of(6, homeRank), opponent)
        ) {
            moves.add(Move(kingStart, Square.of(6, homeRank), isCastleKingSide = true))
        }
        if (canQueenSide &&
            isPieceAt(0, homeRank, color, PieceType.ROOK) &&
            board[homeRank * 8 + 3] == null &&
            board[homeRank * 8 + 2] == null &&
            board[homeRank * 8 + 1] == null &&
            !isSquareAttacked(Square.of(3, homeRank), opponent) &&
            !isSquareAttacked(Square.of(2, homeRank), opponent)
        ) {
            moves.add(Move(kingStart, Square.of(2, homeRank), isCastleQueenSide = true))
        }
    }

    fun toSan(move: Move): String = ChessNotation.formatSan(this, move)
    fun parseSan(rawSan: String): Move? = ChessNotation.parseSan(this, rawSan)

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
        if (total == 0) return true
        if (total == 1) {
            val type = (whitePieces + blackPieces).first().second
            return type == PieceType.BISHOP || type == PieceType.KNIGHT
        }
        if (whitePieces.size == 1 && blackPieces.size == 1) {
            val (ws, wt) = whitePieces.first()
            val (bs, bt) = blackPieces.first()
            return wt == PieceType.BISHOP && bt == PieceType.BISHOP && ws.isLight == bs.isLight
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

        val whiteCaptured = mutableListOf<PieceType>()
        val blackCaptured = mutableListOf<PieceType>()
        for (type in CAPTURE_ORDER) {
            val maxCount = STARTING_PIECE_COUNTS[type] ?: 0
            repeat((maxCount - (blackCounts[type] ?: 0)).coerceAtLeast(0)) { whiteCaptured.add(type) }
            repeat((maxCount - (whiteCounts[type] ?: 0)).coerceAtLeast(0)) { blackCaptured.add(type) }
        }
        return CapturedSummary(whiteCaptured, blackCaptured, whiteMaterial - blackMaterial)
    }

    /** Canonical position key for threefold repetition detection. */
    fun positionKey(): String {
        val effectiveEp = enPassantSquare?.takeIf { hasLegalEnPassantCapture(it) }?.algebraic ?: "-"
        return "${placementFen()} ${sideToMove.fenChar} ${castlingRights.toFen()} $effectiveEp"
    }

    private fun hasLegalEnPassantCapture(ep: Square): Boolean {
        if (board[ep.index] != null) return false
        val pawnRank = if (sideToMove == PieceColor.WHITE) ep.rank - 1 else ep.rank + 1
        if (pawnRank !in 0..7) return false
        for (df in intArrayOf(-1, 1)) {
            val f = ep.file + df
            if (f in 0..7 && isPieceAt(f, pawnRank, sideToMove, PieceType.PAWN)) {
                val move = Move(Square.of(f, pawnRank), ep, isEnPassant = true)
                if (!applyMoveUnchecked(move).isInCheck(sideToMove)) return true
            }
        }
        return false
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
                    if (empty > 0) { sb.append(empty); empty = 0 }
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

    fun isSameFenState(other: ChessPosition): Boolean {
        if (this === other) return true
        if (sideToMove != other.sideToMove ||
            castlingRights != other.castlingRights ||
            enPassantSquare != other.enPassantSquare ||
            halfMoveClock != other.halfMoveClock ||
            fullMoveNumber != other.fullMoveNumber
        ) return false
        return board.contentEquals(other.board)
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
                if (r == 0 || r == 7) return "Pawns cannot be placed on rank 1 or rank 8."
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
        private val STARTING_PIECE_COUNTS = mapOf(
            PieceType.PAWN to 8,
            PieceType.KNIGHT to 2,
            PieceType.BISHOP to 2,
            PieceType.ROOK to 2,
            PieceType.QUEEN to 1
        )
        private val CAPTURE_ORDER = listOf(
            PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT, PieceType.PAWN
        )

        fun startingPosition(): ChessPosition = fromFen(STARTING_FEN).getOrThrow()

        fun emptyPosition(): ChessPosition =
            ChessPosition(arrayOfNulls(64), PieceColor.WHITE, CastlingRights.NONE, null, 0, 1)

        fun fromFen(rawFen: String): Result<ChessPosition> =
            ChessNotation.parseFenFields(rawFen).map { f ->
                ChessPosition(f.board, f.sideToMove, f.castlingRights, f.enPassantSquare, f.halfMoveClock, f.fullMoveNumber)
            }
    }
}
