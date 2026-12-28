package io.github.subhamtyagi.mini.chess.chess

/**
 * Pure parsing and formatting helpers for FEN strings, SAN notation, and castling sanitization.
 */
internal object ChessNotation {

    data class ParsedFenFields(
        val board: Array<Piece?>,
        val sideToMove: PieceColor,
        val castlingRights: CastlingRights,
        val enPassantSquare: Square?,
        val halfMoveClock: Int,
        val fullMoveNumber: Int
    )

    fun parseFenFields(rawFen: String): Result<ParsedFenFields> {
        val trimmed = rawFen.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("FEN is empty"))
        }
        val parts = trimmed.split(Regex("\\s+"))
        if (parts.size < 2) {
            return Result.failure(IllegalArgumentException("FEN must include board placement and active color"))
        }

        val board = parsePlacement(parts[0]).getOrElse { return Result.failure(it) }
        val side = when (parts[1]) {
            "w" -> PieceColor.WHITE
            "b" -> PieceColor.BLACK
            else -> return Result.failure(
                IllegalArgumentException("Invalid active color '${parts[1]}' (expected 'w' or 'b')")
            )
        }
        val castlingRaw = if (parts.size >= 3) {
            CastlingRights.fromFen(parts[2])
                ?: return Result.failure(IllegalArgumentException("Invalid castling rights '${parts[2]}'"))
        } else {
            CastlingRights.NONE
        }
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

        return Result.success(
            ParsedFenFields(
                board = board,
                sideToMove = side,
                castlingRights = sanitizeCastling(board, castlingRaw),
                enPassantSquare = ep,
                halfMoveClock = halfMove,
                fullMoveNumber = fullMove
            )
        )
    }

    private fun parsePlacement(placement: String): Result<Array<Piece?>> {
        val ranks = placement.split('/')
        if (ranks.size != 8) {
            return Result.failure(IllegalArgumentException("FEN board must have 8 ranks"))
        }
        val board = arrayOfNulls<Piece?>(64)
        for (rankIdx in 0..7) {
            val boardRank = 7 - rankIdx
            var file = 0
            for (ch in ranks[rankIdx]) {
                if (ch in '1'..'8') {
                    file += ch - '0'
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
                return Result.failure(
                    IllegalArgumentException("FEN rank ${boardRank + 1} has $file squares (expected 8)")
                )
            }
        }
        return Result.success(board)
    }

    fun sanitizeCastling(board: Array<Piece?>, rights: CastlingRights): CastlingRights {
        fun isPiece(sq: Square, color: PieceColor, type: PieceType): Boolean =
            board[sq.index]?.let { it.color == color && it.type == type } == true

        val whiteKingOnE1 = isPiece(Square.E1, PieceColor.WHITE, PieceType.KING)
        val blackKingOnE8 = isPiece(Square.E8, PieceColor.BLACK, PieceType.KING)
        return CastlingRights(
            whiteKingSide = whiteKingOnE1 && rights.whiteKingSide && isPiece(Square.H1, PieceColor.WHITE, PieceType.ROOK),
            whiteQueenSide = whiteKingOnE1 && rights.whiteQueenSide && isPiece(Square.A1, PieceColor.WHITE, PieceType.ROOK),
            blackKingSide = blackKingOnE8 && rights.blackKingSide && isPiece(Square.H8, PieceColor.BLACK, PieceType.ROOK),
            blackQueenSide = blackKingOnE8 && rights.blackQueenSide && isPiece(Square.A8, PieceColor.BLACK, PieceType.ROOK)
        )
    }

    fun formatSan(position: ChessPosition, move: Move): String {
        if (move.isNullMove) return "--"
        val piece = position[move.from] ?: return move.uci
        val sb = StringBuilder()

        when {
            move.isCastleKingSide -> sb.append("O-O")
            move.isCastleQueenSide -> sb.append("O-O-O")
            piece.type == PieceType.PAWN -> {
                val isCapture = position[move.to] != null || move.isEnPassant
                if (isCapture) {
                    sb.append(move.from.fileChar)
                    sb.append('x')
                }
                sb.append(move.to.algebraic)
                if (move.promotion != null) {
                    sb.append('=')
                    sb.append(move.promotion.sanLetter)
                }
            }
            else -> {
                val isCapture = position[move.to] != null
                sb.append(piece.type.sanLetter)
                val ambiguous = position.legalMoves().filter { other ->
                    other.from != move.from &&
                        other.to == move.to &&
                        position[other.from]?.type == piece.type
                }
                if (ambiguous.isNotEmpty()) {
                    val sameFile = ambiguous.any { it.from.file == move.from.file }
                    val sameRank = ambiguous.any { it.from.rank == move.from.rank }
                    when {
                        !sameFile -> sb.append(move.from.fileChar)
                        !sameRank -> sb.append(move.from.rankChar)
                        else -> sb.append(move.from.algebraic)
                    }
                }
                if (isCapture) sb.append('x')
                sb.append(move.to.algebraic)
            }
        }

        val after = position.applyMoveUnchecked(move)
        if (after.isInCheck(after.sideToMove)) {
            sb.append(if (after.legalMoves().isEmpty()) '#' else '+')
        }
        return sb.toString()
    }

    fun parseSan(position: ChessPosition, rawSan: String): Move? {
        var s = rawSan.trim()
        if (s.isEmpty()) return null

        while (s.isNotEmpty() && (s.last() == '+' || s.last() == '#' || s.last() == '!' || s.last() == '?')) {
            s = s.dropLast(1)
        }
        if (s == "--" || s == "Z0" || s == "<>") return if (!position.isInCheck()) Move.NULL else null
        if (s.endsWith("e.p.", ignoreCase = true) && s.length > 4) {
            s = s.dropLast(4).trimEnd()
        }
        val legal = position.legalMoves()
        if (s.equals("O-O", ignoreCase = true) || s == "0-0") return legal.firstOrNull { it.isCastleKingSide }
        if (s.equals("O-O-O", ignoreCase = true) || s == "0-0-0") return legal.firstOrNull { it.isCastleQueenSide }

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

        // Support UCI format (e.g. e2e4 or e7e8q).
        if (s.length == 4 && s[0] in 'a'..'h' && s[1] in '1'..'8' && s[2] in 'a'..'h' && s[3] in '1'..'8') {
            val from = Square.fromAlgebraic(s.substring(0, 2))
            val to = Square.fromAlgebraic(s.substring(2, 4))
            if (from != null && to != null) {
                legal.firstOrNull { it.from == from && it.to == to && it.promotion == promotion }?.let { return it }
            }
        }

        if (s.length < 2) return null
        val dest = Square.fromAlgebraic(s.takeLast(2)) ?: return null
        var prefix = s.dropLast(2)

        var xCount = 0
        val cleanPrefix = StringBuilder(prefix.length)
        for (ch in prefix) {
            if (ch == 'x') {
                xCount++
                if (xCount > 1) return null
            } else {
                cleanPrefix.append(ch)
            }
        }
        prefix = cleanPrefix.toString()

        val pieceType = if (prefix.isNotEmpty() && prefix[0] in charArrayOf('K', 'Q', 'R', 'B', 'N', 'P')) {
            val resolved = PieceType.fromChar(prefix[0]) ?: return null
            prefix = prefix.drop(1)
            resolved
        } else {
            PieceType.PAWN
        }

        var fromFile: Int? = null
        var fromRank: Int? = null
        for (ch in prefix) {
            when (ch) {
                in 'a'..'h' -> {
                    if (fromFile != null || fromRank != null) return null
                    fromFile = ch - 'a'
                }
                in '1'..'8' -> {
                    if (fromRank != null) return null
                    fromRank = ch - '1'
                }
                else -> return null
            }
        }

        val candidates = legal.filter { move ->
            val p = position[move.from] ?: return@filter false
            p.type == pieceType &&
                move.to == dest &&
                (fromFile == null || move.from.file == fromFile) &&
                (fromRank == null || move.from.rank == fromRank) &&
                (promotion == null || move.promotion == promotion)
        }
        return candidates.singleOrNull()
    }
}
