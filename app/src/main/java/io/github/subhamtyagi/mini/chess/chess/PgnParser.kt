package io.github.subhamtyagi.mini.chess.chess

data class ParsedPgnGame(
    val headers: Map<String, String>,
    val root: MoveNode,
    val nextNodeId: Int
)

data class PgnGameEntry(
    val index: Int,
    val headers: Map<String, String>,
    val rawPgn: String
) {
    val title: String
        get() {
            val white = headers["White"]?.takeIf { it.isNotBlank() }
            val black = headers["Black"]?.takeIf { it.isNotBlank() }
            return when {
                white != null && black != null -> "$white – $black"
                white != null -> white
                black != null -> black
                else -> headers["Event"]?.takeIf { it.isNotBlank() } ?: "Game ${index + 1}"
            }
        }

    val subtitle: String
        get() {
            val parts = mutableListOf<String>()
            headers["Event"]?.takeIf { it.isNotBlank() && it != "?" }?.let { parts.add(it) }
            headers["Date"]?.takeIf { it.isNotBlank() && it != "????.??.??" }?.let { parts.add(it) }
            headers["Result"]?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
            return parts.joinToString(" • ")
        }

    val hasComments: Boolean
        get() = rawPgn.contains('{') || rawPgn.contains(';')
}

object PgnParser {
    private val HEADER_REGEX = Regex("""^\s*\[([A-Za-z0-9_]+)\s+"((?:\\.|[^"\\])*)"\]\s*$""")
    private val RESULT_TOKENS = setOf("1-0", "0-1", "1/2-1/2", "*")

    /**
     * Splits a multi-game PGN file into individual lightweight [PgnGameEntry] items without
     * parsing every move tree upfront (so even large annotated collections load instantly).
     */
    fun splitGames(rawPgn: String): List<PgnGameEntry> {
        val cleaned = rawPgn.removePrefix("\uFEFF").replace("\r\n", "\n").replace("\r", "\n")
        if (cleaned.isBlank()) return emptyList()

        val games = mutableListOf<PgnGameEntry>()
        val currentLines = mutableListOf<String>()
        val currentHeaders = linkedMapOf<String, String>()
        var seenMovetext = false
        var inBraceComment = false

        fun flushCurrent() {
            val text = currentLines.joinToString("\n").trim()
            if (text.isNotEmpty() && (currentHeaders.isNotEmpty() || seenMovetext)) {
                games.add(
                    PgnGameEntry(
                        index = games.size,
                        headers = LinkedHashMap(currentHeaders),
                        rawPgn = text
                    )
                )
            }
            currentLines.clear()
            currentHeaders.clear()
            seenMovetext = false
        }

        for (line in cleaned.lineSequence()) {
            val headerMatch = if (!inBraceComment) HEADER_REGEX.matchEntire(line) else null
            if (headerMatch != null) {
                if (seenMovetext) {
                    flushCurrent()
                }
                val key = headerMatch.groupValues[1]
                val value = headerMatch.groupValues[2].replace("\\\"", "\"").replace("\\\\", "\\")
                currentHeaders[key] = value
                currentLines.add(line)
            } else {
                if (line.isNotBlank()) {
                    seenMovetext = true
                }
                currentLines.add(line)
                // Track multiline `{ ... }` comment state while respecting `;` line comments
                var i = 0
                while (i < line.length) {
                    val ch = line[i]
                    if (!inBraceComment && ch == ';') break
                    if (ch == '{') inBraceComment = true
                    else if (ch == '}') inBraceComment = false
                    i++
                }
            }
        }
        flushCurrent()
        return games
    }

    fun parse(rawPgn: String): Result<ParsedPgnGame> {
        val text = rawPgn.trim()
        if (text.isEmpty()) {
            return Result.failure(IllegalArgumentException("PGN is empty"))
        }

        val headers = linkedMapOf<String, String>()
        val movetextBuilder = StringBuilder()
        var inHeaders = true

        for (line in text.lineSequence()) {
            val match = HEADER_REGEX.matchEntire(line)
            if (inHeaders && match != null) {
                val key = match.groupValues[1]
                val value = match.groupValues[2].replace("\\\"", "\"").replace("\\\\", "\\")
                headers[key] = value
            } else if (inHeaders && line.isBlank()) {
                if (headers.isNotEmpty()) {
                    inHeaders = false
                }
            } else {
                inHeaders = false
                movetextBuilder.append(line).append('\n')
            }
        }

        val startFen = headers["FEN"]
        val startPosition = if (!startFen.isNullOrBlank()) {
            ChessPosition.fromFen(startFen).getOrElse {
                return Result.failure(IllegalArgumentException("Invalid FEN header in PGN: ${it.message}"))
            }
        } else {
            ChessPosition.startingPosition()
        }

        val startPly = (startPosition.fullMoveNumber - 1) * 2 +
            if (startPosition.sideToMove == PieceColor.BLACK) 1 else 0

        var idCounter = 0
        fun nextId(): Int = idCounter++

        val root = MoveNode(
            id = nextId(),
            position = startPosition,
            ply = startPly
        )

        val tokens = tokenize(movetextBuilder.toString())
        val stack = ArrayDeque<MoveNode>()
        var current = root
        var lastMoveParent: MoveNode? = null

        for (token in tokens) {
            when (token) {
                is Token.Comment -> {
                    current.comment = if (current.comment.isBlank()) {
                        token.text.trim()
                    } else {
                        "${current.comment} ${token.text.trim()}"
                    }
                }
                is Token.Nag -> {
                    if (token.code !in current.nags) {
                        current.nags.add(token.code)
                    }
                }
                is Token.OpenParen -> {
                    stack.addLast(current)
                    // Variations branch from the parent of the current move (alternative to current).
                    current = lastMoveParent ?: current
                }
                is Token.CloseParen -> {
                    if (stack.isNotEmpty()) {
                        current = stack.removeLast()
                        lastMoveParent = current.parent
                    }
                }
                is Token.Word -> {
                    val w = token.value
                    if (w in RESULT_TOKENS) {
                        if (stack.isEmpty()) break
                        continue
                    }
                    // Skip move numbers like "1.", "1...", "23."
                    if (isMoveNumber(w)) continue

                    // Handle attached move number like "1.e4" or "1...e5"
                    val cleaned = stripLeadingMoveNumber(w)
                    if (cleaned.isEmpty()) continue

                    // Extract trailing annotation symbols like "!", "?", "!!", "?!", "!?"
                    val (sanPart, nagSymbol) = splitTrailingAnnotation(cleaned)
                    val move = current.position.parseSan(sanPart)
                        ?: return Result.failure(
                            IllegalArgumentException("Illegal or unrecognized move '$w' at move ${current.position.fullMoveNumber}")
                        )

                    val existing = current.findChildByMove(move)
                    val nextNode = if (existing != null) {
                        existing
                    } else {
                        val san = current.position.toSan(move)
                        val nextPos = current.position.applyMoveUnchecked(move)
                        val created = MoveNode(
                            id = nextId(),
                            position = nextPos,
                            move = move,
                            san = san,
                            ply = current.ply + 1,
                            parent = current
                        )
                        current.children.add(created)
                        created
                    }

                    if (nagSymbol != null) {
                        MoveNode.symbolToNag(nagSymbol)?.let { code ->
                            if (code !in nextNode.nags) nextNode.nags.add(code)
                        }
                    }

                    lastMoveParent = current
                    current = nextNode
                }
            }
        }

        return Result.success(ParsedPgnGame(headers, root, idCounter))
    }

    fun export(
        root: MoveNode,
        headers: Map<String, String> = emptyMap(),
        result: String = "*"
    ): String {
        val sb = StringBuilder()
        val effectiveHeaders = LinkedHashMap(headers)
        val startFen = root.position.toFen()
        if (startFen != ChessPosition.STARTING_FEN && !effectiveHeaders.containsKey("FEN")) {
            effectiveHeaders["SetUp"] = "1"
            effectiveHeaders["FEN"] = startFen
        }
        if (!effectiveHeaders.containsKey("Result")) {
            effectiveHeaders["Result"] = result
        }
        for ((k, v) in effectiveHeaders) {
            val escaped = v.replace("\\", "\\\\").replace("\"", "\\\"")
            sb.append('[').append(k).append(" \"").append(escaped).append("\"]\n")
        }
        sb.append('\n')

        val body = StringBuilder()
        if (root.comment.isNotBlank()) {
            body.append('{').append(root.comment).append("} ")
        }
        writeLine(root, forceMoveNumber = true, out = body)
        body.append(effectiveHeaders["Result"] ?: result)
        sb.append(body.toString().trim())
        return sb.toString()
    }

    private fun writeLine(node: MoveNode, forceMoveNumber: Boolean, out: StringBuilder) {
        var cur = node
        var needNumber = forceMoveNumber

        while (cur.children.isNotEmpty()) {
            val main = cur.children[0]
            writeMoveToken(main, needNumber, out)

            // Write sideline variations branching off `cur` (alternatives to `main`)
            if (cur.children.size > 1) {
                for (i in 1 until cur.children.size) {
                    val alt = cur.children[i]
                    out.append('(')
                    writeMoveToken(alt, forceMoveNumber = true, out = out)
                    writeLine(alt, forceMoveNumber = !alt.isWhiteMove, out = out)
                    if (out.isNotEmpty() && out.last() == ' ') {
                        out.deleteCharAt(out.length - 1)
                    }
                    out.append(") ")
                }
                needNumber = true
            } else {
                needNumber = main.comment.isNotBlank() && main.isWhiteMove
            }

            cur = main
        }
    }

    private fun writeMoveToken(node: MoveNode, forceMoveNumber: Boolean, out: StringBuilder) {
        if (node.isWhiteMove) {
            out.append(node.moveNumber).append(". ")
        } else if (forceMoveNumber) {
            out.append(node.moveNumber).append("... ")
        }
        out.append(node.san)
        for (nag in node.nags) {
            out.append(' ').append('$').append(nag)
        }
        out.append(' ')
        if (node.comment.isNotBlank()) {
            out.append('{').append(node.comment).append("} ")
        }
    }

    private sealed class Token {
        data class Word(val value: String) : Token()
        data class Comment(val text: String) : Token()
        data class Nag(val code: Int) : Token()
        data object OpenParen : Token()
        data object CloseParen : Token()
    }

    private fun tokenize(input: String): List<Token> {
        val tokens = mutableListOf<Token>()
        var i = 0
        val n = input.length

        while (i < n) {
            val ch = input[i]
            when {
                ch.isWhitespace() -> i++
                ch == '(' -> {
                    tokens.add(Token.OpenParen)
                    i++
                }
                ch == ')' -> {
                    tokens.add(Token.CloseParen)
                    i++
                }
                ch == '{' -> {
                    val end = input.indexOf('}', i + 1)
                    if (end == -1) {
                        tokens.add(Token.Comment(input.substring(i + 1)))
                        i = n
                    } else {
                        tokens.add(Token.Comment(input.substring(i + 1, end)))
                        i = end + 1
                    }
                }
                ch == ';' -> {
                    val end = input.indexOf('\n', i + 1)
                    if (end == -1) {
                        tokens.add(Token.Comment(input.substring(i + 1)))
                        i = n
                    } else {
                        tokens.add(Token.Comment(input.substring(i + 1, end)))
                        i = end + 1
                    }
                }
                ch == '$' -> {
                    var j = i + 1
                    while (j < n && input[j].isDigit()) j++
                    val code = input.substring(i + 1, j).toIntOrNull()
                    if (code != null) {
                        tokens.add(Token.Nag(code))
                    }
                    i = j
                }
                else -> {
                    var j = i
                    while (j < n && !input[j].isWhitespace() &&
                        input[j] != '(' && input[j] != ')' &&
                        input[j] != '{' && input[j] != ';'
                    ) {
                        j++
                    }
                    tokens.add(Token.Word(input.substring(i, j)))
                    i = j
                }
            }
        }
        return tokens
    }

    private fun isMoveNumber(word: String): Boolean {
        if (word.isEmpty() || !word[0].isDigit()) return false
        return word.all { it.isDigit() || it == '.' }
    }

    private fun stripLeadingMoveNumber(word: String): String {
        var i = 0
        while (i < word.length && word[i].isDigit()) i++
        if (i == 0) return word
        // If there are dots right after digits, strip digits + dots (e.g. "1.e4" -> "e4", "1...c5" -> "c5")
        if (i < word.length && word[i] == '.') {
            while (i < word.length && word[i] == '.') i++
            return word.substring(i)
        }
        return word
    }

    private fun splitTrailingAnnotation(san: String): Pair<String, String?> {
        var end = san.length
        while (end > 0 && (san[end - 1] == '!' || san[end - 1] == '?')) {
            end--
        }
        if (end == san.length) return san to null
        return san.substring(0, end) to san.substring(end)
    }
}
