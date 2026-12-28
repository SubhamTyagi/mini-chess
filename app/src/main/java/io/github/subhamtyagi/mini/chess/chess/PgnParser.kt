package io.github.subhamtyagi.mini.chess.chess

data class ParsedPgnComment(
    val humanText: String,
    val evalText: String? = null,
    val clockText: String? = null
)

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
        get() = PgnParser.hasMovetextComments(rawPgn)
}

object PgnParser {
    private val TAG_PAIR_REGEX = Regex("""\[([A-Za-z0-9_]+)\s+"((?:\\.|[^"\\])*)"\]""", RegexOption.DOT_MATCHES_ALL)
    private val EMBEDDED_TAG_REGEX = Regex("""\[%([A-Za-z0-9_]+)(?:\s+([^\]]*))?]""")
    private val RESULT_TOKENS = setOf("1-0", "0-1", "1/2-1/2", "½-½", "*")
    private val NULL_MOVE_TOKENS = setOf("--", "Z0", "<>")
    private val SUFFIX_NAGS = listOf(
        "+/-", "-/+", "+/=", "=/+", "+-", "-+",
        "!!", "??", "!?", "?!", "!", "?",
        "‼", "⁇", "⁉", "⁈", "□", "⩲", "⩱", "±", "∓", "∞", "=", "⟳", "↑", "→", "⇆", "⨀", "∆", "⌓"
    )
    private val STR_DEFAULTS = listOf(
        "Event" to "?",
        "Site" to "?",
        "Date" to "????.??.??",
        "Round" to "?",
        "White" to "?",
        "Black" to "?"
    )
    private const val EXPORT_LINE_WIDTH = 79

    /**
     * Extracts Lichess/PGN embedded command tags like `[%eval 0.25]` and `[%clk 0:05:00]`
     * from a move comment while returning the remaining human prose text.
     */
    fun parseCommentAnnotations(rawComment: String): ParsedPgnComment {
        if (rawComment.isBlank()) return ParsedPgnComment("")
        var evalText: String? = null
        var clockText: String? = null
        val human = EMBEDDED_TAG_REGEX.replace(rawComment) { match ->
            val key = match.groupValues[1].lowercase()
            val value = match.groupValues[2].trim()
            when (key) {
                "eval" -> if (value.isNotEmpty()) evalText = value
                "clk" -> if (value.isNotEmpty()) clockText = value
            }
            ""
        }.replace(Regex("""[ \t]{2,}"""), " ")
            .lines()
            .joinToString("\n") { it.trim() }
            .trim()
        return ParsedPgnComment(humanText = human, evalText = evalText, clockText = clockText)
    }

    internal fun hasMovetextComments(rawPgn: String): Boolean {
        val (_, movetext) = splitHeaderAndMovetext(rawPgn)
        var i = 0
        val n = movetext.length
        while (i < n) {
            when (movetext[i]) {
                '{' -> return true
                ';' -> return true
                '[' -> return true
                '%' -> {
                    val isLineStart = i == 0 || movetext[i - 1] == '\n'
                    if (isLineStart) {
                        val end = movetext.indexOf('\n', i + 1)
                        i = if (end == -1) n else end + 1
                    } else {
                        i++
                    }
                }
                else -> i++
            }
        }
        return false
    }

    private fun splitHeaderAndMovetext(raw: String): Pair<Map<String, String>, String> {
        val text = raw.removePrefix("\uFEFF").replace("\r\n", "\n").replace("\r", "\n")
        val headers = linkedMapOf<String, String>()
        val n = text.length
        var i = 0

        while (i < n) {
            while (i < n && text[i].isWhitespace()) i++
            if (i >= n) break

            // Skip `%` escape lines and `;` line comments before/between headers
            val atLineStart = i == 0 || text[i - 1] == '\n'
            if ((atLineStart && text[i] == '%') || text[i] == ';') {
                val end = text.indexOf('\n', i + 1)
                i = if (end == -1) n else end + 1
                continue
            }

            if (text[i] == '[') {
                val match = TAG_PAIR_REGEX.matchAt(text, i)
                if (match != null) {
                    val key = match.groupValues[1]
                    val value = match.groupValues[2].replace("\\\"", "\"").replace("\\\\", "\\")
                    headers[key] = value
                    i = match.range.last + 1
                    continue
                }
            }
            break
        }

        val movetext = if (i < n) text.substring(i) else ""
        return headers to movetext
    }

    private fun parseTagPairsOnLine(line: String): List<Pair<String, String>>? {
        var pos = 0
        val n = line.length
        while (pos < n && line[pos].isWhitespace()) pos++
        if (pos >= n || line[pos] != '[') return null

        val pairs = mutableListOf<Pair<String, String>>()
        while (pos < n) {
            if (line[pos] == ';') break
            val match = TAG_PAIR_REGEX.matchAt(line, pos) ?: return null
            val key = match.groupValues[1]
            val value = match.groupValues[2].replace("\\\"", "\"").replace("\\\\", "\\")
            pairs.add(key to value)
            pos = match.range.last + 1
            while (pos < n && line[pos].isWhitespace()) pos++
        }
        return pairs.ifEmpty { null }
    }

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
        var seenBlankAfterHeaders = false
        var seenTopLevelResult = false
        var inBraceComment = false
        var inBracketComment = false
        var parenDepth = 0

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
            seenBlankAfterHeaders = false
            seenTopLevelResult = false
            inBraceComment = false
            inBracketComment = false
            parenDepth = 0
        }

        val lines = cleaned.lineSequence().toList()
        var lineIdx = 0
        while (lineIdx < lines.size) {
            val line = lines[lineIdx]
            if (!inBraceComment && !inBracketComment && line.startsWith("%")) {
                lineIdx++
                continue
            }

            // Support multiline tag pair values like `[Event "Line1\nLine2"]` when outside comments/variations
            var consumedEnd = lineIdx
            var tagPairs: List<Pair<String, String>>? = null
            if (!inBraceComment && !inBracketComment && parenDepth == 0) {
                tagPairs = parseTagPairsOnLine(line)
                if (tagPairs == null && line.trimStart().startsWith("[") && !seenMovetext) {
                    val combined = StringBuilder(line)
                    var lookAhead = lineIdx + 1
                    while (lookAhead < lines.size && lookAhead - lineIdx < 20) {
                        combined.append('\n').append(lines[lookAhead])
                        val multiMatch = parseTagPairsOnLine(combined.toString())
                        if (multiMatch != null) {
                            tagPairs = multiMatch
                            consumedEnd = lookAhead
                            break
                        }
                        lookAhead++
                    }
                }
            }

            if (tagPairs != null) {
                if (seenMovetext || (seenBlankAfterHeaders && tagPairs.any { (k, _) -> currentHeaders.containsKey(k) })) {
                    flushCurrent()
                }
                for ((key, value) in tagPairs) {
                    currentHeaders[key] = value
                }
                for (k in lineIdx..consumedEnd) {
                    currentLines.add(lines[k])
                }
                seenBlankAfterHeaders = false
                lineIdx = consumedEnd + 1
                continue
            }

            val trimmedStart = line.trimStart()
            if (!inBraceComment && !inBracketComment && parenDepth == 0 && seenTopLevelResult &&
                trimmedStart.isNotEmpty() &&
                !trimmedStart.startsWith("{") && !trimmedStart.startsWith(";")
            ) {
                flushCurrent()
            }

            if (line.isBlank()) {
                if (currentHeaders.isNotEmpty() && !seenMovetext) {
                    seenBlankAfterHeaders = true
                }
            } else if (!trimmedStart.startsWith(";") || seenMovetext || currentHeaders.isEmpty()) {
                seenMovetext = true
            }
            currentLines.add(line)

            // Track multiline `{ ... }` comments, `[ ... ]` movetext brackets, `;` line comments,
            // variation depth, and top-level result tokens so headerless multi-game PGNs split cleanly.
            var i = 0
            while (i < line.length) {
                val ch = line[i]
                if (inBraceComment) {
                    if (ch == '}') inBraceComment = false
                    i++
                    continue
                }
                if (inBracketComment) {
                    if (ch == ']') inBracketComment = false
                    i++
                    continue
                }
                when {
                    ch == ';' -> break
                    ch == '{' -> {
                        inBraceComment = true
                        i++
                    }
                    ch == '[' -> {
                        inBracketComment = true
                        i++
                    }
                    ch == '(' -> {
                        parenDepth++
                        i++
                    }
                    ch == ')' -> {
                        if (parenDepth > 0) parenDepth--
                        i++
                    }
                    ch == '*' -> {
                        if (parenDepth == 0) seenTopLevelResult = true
                        i++
                    }
                    ch.isWhitespace() -> i++
                    else -> {
                        var j = i
                        while (j < line.length && !line[j].isWhitespace() &&
                            line[j] != '(' && line[j] != ')' &&
                            line[j] != '{' && line[j] != '[' &&
                            line[j] != ';' && line[j] != '$' && line[j] != '*'
                        ) {
                            j++
                        }
                        if (parenDepth == 0 && line.substring(i, j) in RESULT_TOKENS) {
                            seenTopLevelResult = true
                        }
                        i = if (j == i) i + 1 else j
                    }
                }
            }
            lineIdx++
        }
        flushCurrent()
        return games
    }

    private data class VariationFrame(
        val returnNode: MoveNode,
        val outerPendingActive: Boolean,
        val outerPendingComment: String,
        val outerPendingNags: MutableList<Int>
    )

    fun parse(rawPgn: String): Result<ParsedPgnGame> {
        val text = rawPgn.removePrefix("\uFEFF").trim()
        if (text.isEmpty()) {
            return Result.failure(IllegalArgumentException("PGN is empty"))
        }

        val (headers, movetext) = splitHeaderAndMovetext(text)

        val startFen = headers["FEN"]
        val startPosition = if (!startFen.isNullOrBlank()) {
            val pos = ChessPosition.fromFen(startFen).getOrElse {
                return Result.failure(IllegalArgumentException("Invalid FEN header in PGN: ${it.message}"))
            }
            val validationError = pos.isValidForAnalysis()
            if (validationError != null) {
                return Result.failure(IllegalArgumentException("Invalid FEN header in PGN: $validationError"))
            }
            pos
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

        val tokens = tokenize(movetext)
        val stack = ArrayDeque<VariationFrame>()
        var current = root
        var lastMoveParent: MoveNode? = null
        var pendingAtVariationStart = false
        var pendingComment = ""
        var pendingNags = mutableListOf<Int>()

        fun appendComment(target: MoveNode, comment: String) {
            val trimmed = comment.trim()
            if (trimmed.isEmpty()) return
            target.comment = if (target.comment.isBlank()) trimmed else "${target.comment} $trimmed"
        }

        fun addNag(code: Int) {
            if (code <= 0) return
            if (pendingAtVariationStart) {
                if (code !in pendingNags) pendingNags.add(code)
            } else if (code !in current.nags) {
                current.nags.add(code)
            }
        }

        for (token in tokens) {
            when (token) {
                is Token.Comment -> {
                    val trimmed = token.text.trim()
                    if (trimmed.isEmpty()) continue
                    if (pendingAtVariationStart) {
                        pendingComment = if (pendingComment.isBlank()) trimmed else "$pendingComment $trimmed"
                    } else {
                        appendComment(current, trimmed)
                    }
                }
                is Token.Nag -> addNag(token.code)
                is Token.OpenParen -> {
                    stack.addLast(
                        VariationFrame(
                            returnNode = current,
                            outerPendingActive = pendingAtVariationStart,
                            outerPendingComment = pendingComment,
                            outerPendingNags = pendingNags
                        )
                    )
                    // Variations branch from the parent of the current move (alternative to current).
                    current = lastMoveParent ?: current
                    pendingAtVariationStart = true
                    pendingComment = ""
                    pendingNags = mutableListOf()
                }
                is Token.CloseParen -> {
                    if (stack.isEmpty()) {
                        return Result.failure(IllegalArgumentException("Unmatched closing parenthesis ')' in PGN"))
                    }
                    val frame = stack.removeLast()
                    // Preserve annotations if a variation contained no moves.
                    if (pendingAtVariationStart) {
                        if (pendingComment.isNotBlank()) appendComment(frame.returnNode, pendingComment)
                        for (code in pendingNags) {
                            if (code > 0 && code !in frame.returnNode.nags) frame.returnNode.nags.add(code)
                        }
                    }
                    current = frame.returnNode
                    lastMoveParent = current.parent
                    pendingAtVariationStart = frame.outerPendingActive
                    pendingComment = frame.outerPendingComment
                    pendingNags = frame.outerPendingNags
                }
                is Token.Word -> {
                    val w = token.value
                    if (w in RESULT_TOKENS) {
                        if (stack.isEmpty()) break
                        continue
                    }
                    // Skip move numbers like "1.", "1...", "...", "23." and legacy "e.p." suffix tokens.
                    if (isMoveNumber(w)) continue
                    if (w.equals("e.p.", ignoreCase = true) || w.equals("ep", ignoreCase = true)) continue

                    // Standalone symbolic NAG token like "!", "!!", "+-", "±", "=", "∞", "N"
                    MoveNode.symbolToNag(w)?.let { code ->
                        addNag(code)
                        continue
                    }

                    // Handle attached move number like "1.e4", "1...e5", or "...e5"
                    val cleaned = stripLeadingMoveNumber(w)
                    if (cleaned.isEmpty()) continue

                    // Standalone symbolic NAG attached right after move number like "1...!" (edge case)
                    MoveNode.symbolToNag(cleaned)?.let { code ->
                        addNag(code)
                        continue
                    }

                    // Extract trailing annotation symbols like "!", "?", "!!", "?!", "!?", "‼", "+-", "±"
                    val (sanPart, nagSymbols) = splitTrailingAnnotations(cleaned)
                    val isNull = sanPart in NULL_MOVE_TOKENS
                    val move = if (isNull) {
                        if (current.position.isInCheck()) {
                            return Result.failure(
                                IllegalArgumentException("Illegal null move '--' while in check at move ${current.position.fullMoveNumber}")
                            )
                        }
                        Move.NULL
                    } else {
                        current.position.parseSan(sanPart)
                            ?: return Result.failure(
                                IllegalArgumentException("Illegal or unrecognized move '$w' at move ${current.position.fullMoveNumber}")
                            )
                    }

                    val existing = current.findChildByMove(move)
                    val nextNode = if (existing != null) {
                        existing
                    } else {
                        val san = if (isNull) "--" else current.position.toSan(move)
                        val nextPos = if (isNull) {
                            current.position.applyNullMove()
                                ?: return Result.failure(
                                    IllegalArgumentException("Illegal null move '--' at move ${current.position.fullMoveNumber}")
                                )
                        } else {
                            current.position.applyMoveUnchecked(move)
                        }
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

                    if (pendingAtVariationStart) {
                        if (pendingComment.isNotBlank()) appendComment(nextNode, pendingComment)
                        for (code in pendingNags) {
                            if (code > 0 && code !in nextNode.nags) nextNode.nags.add(code)
                        }
                        pendingComment = ""
                        pendingNags = mutableListOf()
                        pendingAtVariationStart = false
                    }

                    for (sym in nagSymbols) {
                        MoveNode.symbolToNag(sym)?.let { code ->
                            if (code > 0 && code !in nextNode.nags) nextNode.nags.add(code)
                        }
                    }

                    lastMoveParent = current
                    current = nextNode
                }
            }
        }

        if (stack.isNotEmpty()) {
            return Result.failure(IllegalArgumentException("Unclosed variation parenthesis '(' in PGN"))
        }

        return Result.success(ParsedPgnGame(headers, root, idCounter))
    }

    fun export(
        root: MoveNode,
        headers: Map<String, String> = emptyMap(),
        result: String = "*",
        overrideResult: Boolean = false
    ): String {
        val sb = StringBuilder()
        val effectiveHeaders = linkedMapOf<String, String>()
        val headerResult = headers["Result"]?.takeIf { it in RESULT_TOKENS }
        val normalizedResult = if (result in RESULT_TOKENS) result else "*"
        val finalResult = if (overrideResult) normalizedResult else (headerResult ?: normalizedResult)

        for ((key, defaultVal) in STR_DEFAULTS) {
            effectiveHeaders[key] = headers[key]?.takeIf { it.isNotBlank() } ?: defaultVal
        }
        effectiveHeaders["Result"] = finalResult

        val startFen = root.position.toFen()
        val needsSetup = startFen != ChessPosition.STARTING_FEN && !headers.containsKey("FEN")
        val missingSetupForExistingFen = headers.containsKey("FEN") && !headers.containsKey("SetUp")
        if (missingSetupForExistingFen) {
            effectiveHeaders["SetUp"] = "1"
        }
        for ((k, v) in headers) {
            if (!effectiveHeaders.containsKey(k)) {
                effectiveHeaders[k] = v
            }
        }
        if (needsSetup) {
            effectiveHeaders["SetUp"] = "1"
            effectiveHeaders["FEN"] = startFen
        }

        for ((k, v) in effectiveHeaders) {
            val sanitizedVal = v.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')
            val escaped = sanitizedVal.replace("\\", "\\\\").replace("\"", "\\\"")
            sb.append('[').append(k).append(" \"").append(escaped).append("\"]\n")
        }
        sb.append('\n')

        val body = StringBuilder()
        if (root.comment.isNotBlank()) {
            body.append('{').append(sanitizeComment(root.comment)).append("} ")
        }
        writeLine(root, forceMoveNumber = true, out = body)
        body.append(finalResult)
        sb.append(wrapMovetext(body.toString().trim(), EXPORT_LINE_WIDTH))
        return sb.toString()
    }

    private fun sanitizeComment(comment: String): String =
        comment.replace("\r\n", "\n").replace('\r', '\n').replace('}', ')')

    private fun wrapMovetext(text: String, maxWidth: Int): String {
        if (text.length <= maxWidth) return text
        val out = StringBuilder(text.length + text.length / maxWidth + 4)
        var lineStart = 0
        var lastBreak = -1
        var inBrace = false

        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch == '{') {
                inBrace = true
            } else if (ch == '}') {
                inBrace = false
            } else if (ch == '\n') {
                out.append(text, lineStart, i + 1)
                lineStart = i + 1
                lastBreak = -1
                i++
                continue
            } else if (ch == ' ' && !inBrace) {
                lastBreak = i
            }

            if (i - lineStart >= maxWidth && lastBreak > lineStart) {
                out.append(text, lineStart, lastBreak).append('\n')
                lineStart = lastBreak + 1
                lastBreak = -1
            }
            i++
        }
        if (lineStart < text.length) {
            out.append(text, lineStart, text.length)
        }
        return out.toString()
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
                    writeLine(alt, forceMoveNumber = alt.comment.isNotBlank() || !alt.isWhiteMove, out = out)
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
            out.append('{').append(sanitizeComment(node.comment)).append("} ")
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
            val atLineStart = i == 0 || input[i - 1] == '\n'
            when {
                atLineStart && ch == '%' -> {
                    val end = input.indexOf('\n', i + 1)
                    i = if (end == -1) n else end + 1
                }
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
                ch == '[' -> {
                    val end = input.indexOf(']', i + 1)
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
                    if (code != null && code > 0) {
                        tokens.add(Token.Nag(code))
                    }
                    i = j
                }
                ch == '*' -> {
                    tokens.add(Token.Word("*"))
                    i++
                }
                else -> {
                    var j = i
                    while (j < n && !input[j].isWhitespace() &&
                        input[j] != '(' && input[j] != ')' &&
                        input[j] != '{' && input[j] != '[' &&
                        input[j] != ';' && input[j] != '$' && input[j] != '*'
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

    private fun isMoveNumber(word: String): Boolean =
        word.isNotEmpty() && word.all { it.isDigit() || it == '.' }

    private fun stripLeadingMoveNumber(word: String): String {
        var i = 0
        while (i < word.length && word[i].isDigit()) i++
        if (i < word.length && word[i] == '.') {
            while (i < word.length && word[i] == '.') i++
            return word.substring(i)
        }
        return word
    }

    private fun splitTrailingAnnotations(san: String): Pair<String, List<String>> {
        var end = san.length
        val reversedNags = mutableListOf<String>()
        while (end > 0) {
            val matched = SUFFIX_NAGS.firstOrNull { suffix ->
                end >= suffix.length && san.regionMatches(end - suffix.length, suffix, 0, suffix.length)
            } ?: break
            reversedNags.add(matched)
            end -= matched.length
        }
        if (end == san.length) return san to emptyList()
        return san.substring(0, end) to reversedNags.asReversed()
    }
}
