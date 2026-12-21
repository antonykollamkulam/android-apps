package com.example.chess

data class PgnGame(val headers: Map<String, String>, val sans: List<String>) {
    operator fun get(k: String) = headers[k]
    val startFen get() = headers["FEN"] ?: Position.START
    /** Replays the game and returns the move list in UCI; throws if any move is illegal. */
    fun toMoves(): List<Move> { val g = Game(startFen); for (s in sans) require(g.playSan(s)) { "illegal $s" }; return g.moves.toList() }
}

object Pgn {
    // compiled once: building these per line / per game was most of the 5 s the master library took to open (QA Q-25)
    private val headerRe = Regex("""\[(\w+)\s+"(.*)"\]""")
    private val braceRe = Regex("\\{[^}]*\\}")
    private val parenRe = Regex("\\([^()]*\\)")
    private val wsRe = Regex("\\s+")
    private val moveNoRe = Regex("^\\d+\\.+")
    private val bareNoRe = Regex("\\d+\\.*")
    private val results = setOf("1-0", "0-1", "1/2-1/2", "*")

    /** Cheap split of a multi-game PGN into the text of each game, keyed by its GameId header (no move parsing). */
    fun indexById(text: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        var start = 0; var id: String? = null; var inBody = false; var pos = 0
        fun close(end: Int) { id?.let { out[it] = text.substring(start, end) }; id = null }
        while (pos < text.length) {
            var e = text.indexOf('\n', pos); if (e < 0) e = text.length
            val line = text.substring(pos, e).trim()
            if (line.startsWith("[") && line.endsWith("]")) {
                if (inBody) { close(pos); start = pos; inBody = false }
                if (line.startsWith("[GameId")) headerRe.find(line)?.let { id = it.groupValues[2] }
            } else if (line.isNotEmpty()) inBody = true
            pos = e + 1
        }
        close(text.length)
        return out
    }

    fun parseAll(text: String): List<PgnGame> {
        val games = ArrayList<PgnGame>()
        var headers = LinkedHashMap<String, String>()
        val body = StringBuilder()
        var inBody = false
        var braceDepth = 0
        fun flush() {
            if (headers.isNotEmpty() || body.isNotBlank()) games.add(PgnGame(headers, parseMovetext(body.toString())))
            headers = LinkedHashMap(); body.setLength(0); inBody = false; braceDepth = 0
        }
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("[") && line.endsWith("]")) {
                if (inBody) flush()
                val m = headerRe.find(line)
                if (m != null) headers[m.groupValues[1]] = m.groupValues[2]
            } else if (line.isNotEmpty()) {
                inBody = true
                val (clean, d) = stripLineComment(line, braceDepth); braceDepth = d
                body.append(clean).append(' ')
            }
        }
        flush()
        return games
    }
    /**
     * Removes a ";" rest-of-line comment from ONE line, ignoring any ";" inside { } comments, which can span lines.
     * Done per line, before lines are joined, so a ";" never swallows the rest of the game (A-18).
     */
    fun stripLineComment(line: String, depthIn: Int = 0): Pair<String, Int> {
        var depth = depthIn; val sb = StringBuilder()
        for (c in line) {
            when {
                c == '{' -> { depth++; sb.append(c) }
                c == '}' -> { if (depth > 0) depth--; sb.append(c) }
                c == ';' && depth == 0 -> return sb.toString() to depth
                else -> sb.append(c)
            }
        }
        return sb.toString() to depth
    }
    fun parseMovetext(t: String): List<String> {
        var depth = 0
        val noLine = t.lines().joinToString(" ") { l -> stripLineComment(l, depth).let { depth = it.second; it.first } }
        var s = noLine.replace(braceRe, " ")
        while (s.contains('(')) s = s.replace(parenRe, " ")
        return s.split(wsRe).map { it.replace(moveNoRe, "") }.filter {
            it.isNotEmpty() && !it.startsWith("$") && it !in results && !it.matches(bareNoRe)
        }
    }
}
