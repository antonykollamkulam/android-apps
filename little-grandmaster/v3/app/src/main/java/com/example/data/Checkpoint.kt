package com.example.data

import com.example.chess.Game
import com.example.chess.Move
import com.example.chess.Position
import org.json.JSONObject

/** One unfinished match. Enough to rebuild the board, the side, the clocks, and the grant. */
data class SavedMatch(
    val id: String,
    val kind: String,
    val fen: String,
    val uci: List<String>,
    val kidColor: Int,
    val whiteMs: Int,
    val blackMs: Int,
    val baseSeconds: Int,
    val increment: Int,
    val spent: Boolean,
    val adult: Boolean,
    val rung: Int,
    val flip: Boolean,
    /** Hints left in a computer game; -1 when the save does not say (G-38). */
    val hints: Int = -1,
) {
    fun toJson(): String = JSONObject().apply {
        put("v", 1); put("id", id); put("kind", kind); put("fen", fen)
        put("uci", uci.joinToString(" ")); put("kid", kidColor)
        put("wms", whiteMs); put("bms", blackMs); put("base", baseSeconds); put("inc", increment)
        put("spent", spent); put("adult", adult); put("rung", rung); put("flip", flip); put("hints", hints)
    }.toString()

    /** Replays only moves that are legal from the saved start. */
    fun replay(): Game {
        val g = Game(fen)
        for (u in uci) if (!g.playUci(u)) break
        return g
    }
}

object Checkpoints {
    fun parse(raw: String): SavedMatch? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        if (s.startsWith("{")) {
            val o = runCatching { JSONObject(s) }.getOrNull() ?: return null
            if (!o.has("fen") || !o.has("id")) return null
            val fen = o.getString("fen")
            if (runCatching { Position.fromFen(fen) }.isFailure) return null
            val uci = o.optString("uci").split(" ").filter { it.isNotBlank() }
            return SavedMatch(
                id = o.getString("id"), kind = o.optString("kind", "ai"), fen = fen, uci = uci,
                kidColor = o.optInt("kid", 0), whiteMs = o.optInt("wms", 0), blackMs = o.optInt("bms", 0),
                baseSeconds = o.optInt("base", 0), increment = o.optInt("inc", 0), spent = o.optBoolean("spent"),
                adult = o.optBoolean("adult"), rung = o.optInt("rung", 0), flip = o.optBoolean("flip"), hints = o.optInt("hints", -1),
            )
        }
        val bar = s.indexOf('|')
        val fen = if (bar < 0) s else s.substring(0, bar)
        if (!fen.contains("/")) return null
        if (runCatching { Position.fromFen(fen) }.isFailure) return null
        val uci = if (bar < 0) emptyList() else s.substring(bar + 1).split(" ").filter { it.isNotBlank() }
        return SavedMatch("legacy", "ai", fen, uci, 0, 0, 0, 0, 0, false, false, 0, false)
    }

    /** Each kind has its own slot, so a two-player game never replaces a saved computer game (G-10). */
    fun put(p: Progress, m: SavedMatch) {
        if (m.kind == "2p") {
            p.openMatch2p = m.toJson()
            // Rollback: a 3.1.1 build only knows the one slot, so a 2P game is mirrored there when no computer game is using it.
            if (p.openMatch.isBlank() || parse(p.openMatch)?.kind == "2p") p.openMatch = p.openMatch2p
        } else p.openMatch = m.toJson()
    }
    fun clear(p: Progress, kind: String = "ai") {
        if (kind == "2p") { p.openMatch2p = ""; if (parse(p.openMatch)?.kind == "2p") p.openMatch = "" } else p.openMatch = ""
    }
    /** The saved computer game, if any. */
    fun ai(p: Progress): SavedMatch? = parse(p.openMatch)?.takeIf { it.kind != "2p" }
    /** The saved two-player game, if any. */
    fun twoPlayer(p: Progress): SavedMatch? = parse(p.openMatch2p)?.takeIf { it.kind == "2p" }
    fun any(p: Progress): SavedMatch? = ai(p) ?: twoPlayer(p)
}

/** A position taken from the child's own game, stored as fen|uci of a legal try. */
object PracticeSpots {
    fun pack(fen: String, uci: String) = "$fen|$uci"

    fun legal(raw: String): Pair<String, String>? {
        val bar = raw.lastIndexOf('|')
        if (bar <= 0 || bar == raw.lastIndex) return null
        val fen = raw.substring(0, bar)
        val uci = raw.substring(bar + 1)
        val pos = runCatching { Position.fromFen(fen) }.getOrNull() ?: return null
        val m = runCatching { Move.parseUci(uci) }.getOrNull() ?: return null
        if (!pos.isLegal(m)) return null
        return fen to uci
    }
}

object Scrapbook {
    fun add(p: Progress, title: String, fen: String) {
        if (runCatching { Position.fromFen(fen, false) }.isFailure) return
        val row = "${p.today}|$title|$fen"
        if (p.scrap.lastOrNull() == row) return
        p.scrap.add(row)
        while (p.scrap.size > 24) p.scrap.removeAt(0)
    }

    fun parts(row: String): Triple<String, String, String>? {
        val a = row.indexOf('|')
        val b = row.indexOf('|', a + 1)
        if (a <= 0 || b <= a) return null
        return Triple(row.substring(0, a), row.substring(a + 1, b), row.substring(b + 1))
    }

    /** The stored day is an epoch day, or absent. Never invent a date. */
    fun dayLabel(raw: String): String {
        val n = raw.toLongOrNull() ?: return "No date stored"
        if (n <= 0L) return "No date stored"
        val d = java.time.LocalDate.ofEpochDay(n)
        val month = d.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.US)
        return "${d.dayOfMonth} $month ${d.year}"
    }
}

object Recap {
    fun text(g: Game, why: String): String {
        val caps = g.sans.count { it.contains("x") }
        val take = when (g.outcome()) {
            com.example.chess.Outcome.CHECKMATE -> "A checkmate means the king is in check and has no legal move."
            com.example.chess.Outcome.STALEMATE -> "No legal move, and the king is not in check, so the game is a draw."
            com.example.chess.Outcome.INSUFFICIENT -> "These pieces cannot checkmate, so the game is a draw."
            com.example.chess.Outcome.FIFTY_MOVES -> "Fifty moves went by with no capture and no pawn move."
            com.example.chess.Outcome.REPETITION -> "The same position came up three times."
            else -> "The result above is the one the rules gave."
        }
        return "This game had ${g.ply} moves and $caps captures. $why $take"
    }
}
