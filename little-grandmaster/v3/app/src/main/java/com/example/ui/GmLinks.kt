package com.example.ui

import com.example.data.GmGame
import com.example.data.Lesson

/**
 * v3 "See a master do it" (PLAN option B): a synonym table from the words in a lesson's `teaches` list to the motifs of
 * Grandmaster-game moments and to game themes. The first open game whose moments show the idea is offered after the lesson.
 */
object GmLinks {
    val synonyms: Map<String, List<String>> = mapOf(
        "fork" to listOf("fork"), "pin" to listOf("pin"), "skewer" to listOf("skewer"),
        "discovered attack" to listOf("discovered_attack"), "double check" to listOf("double_check"),
        "tactics" to listOf("fork", "pin", "skewer", "discovered_attack", "tactics"),
        "king attack" to listOf("attack", "threat_mate", "king_attack"), "attack" to listOf("attack", "king_attack"),
        "sacrifice" to listOf("sacrifice"), "checkmate" to listOf("threat_mate", "king_attack"),
        "open file" to listOf("open_file"), "rook on the 7th" to listOf("rook_7th"), "rook" to listOf("open_file", "rook_7th"),
        "passed pawn" to listOf("passed_pawn"), "promotion" to listOf("promotion", "passed_pawn"), "pawn" to listOf("passed_pawn", "pawn_structure"),
        "plans" to listOf("outpost", "positional"), "defence" to listOf("defence"), "threat" to listOf("defence", "threat"),
        "hanging pieces" to listOf("capture", "defence"), "castling" to listOf("castle", "opening_principles"),
        "centre" to listOf("opening_principles", "develop"), "development" to listOf("develop", "opening_principles"), "opening" to listOf("opening_principles"),
        "gambit" to listOf("gambit_initiative"), "scotch" to listOf("opening_principles"), "caro-kann" to listOf("opening_principles"),
        "queen's gambit" to listOf("opening_principles", "gambit_initiative"), "london" to listOf("opening_principles"),
        "endgame" to listOf("endgame", "active_king"), "active king" to listOf("active_king"), "king" to listOf("active_king"),
        "key squares" to listOf("active_king", "passed_pawn"), "opposition" to listOf("active_king"), "square rule" to listOf("passed_pawn", "promotion"),
        "pawn race" to listOf("passed_pawn", "promotion"), "KPK" to listOf("passed_pawn", "active_king"),
        "lucena" to listOf("endgame", "rook_7th"), "philidor" to listOf("endgame", "defence"), "rook endgame" to listOf("endgame"),
        "minor pieces" to listOf("endgame", "outpost"), "bishop" to listOf("outpost", "endgame"), "knight" to listOf("outpost", "fork"),
        "trade" to listOf("trade"), "outpost" to listOf("outpost"), "tournament" to listOf("positional"), "notation" to listOf("positional"),
        "clock" to listOf("positional"), "sportsmanship" to listOf("positional"), "touch-move" to listOf("positional"),
    )

    /** Motifs/themes a lesson points at, most specific first. */
    fun tagsFor(l: Lesson): List<String> = l.teaches.flatMap { synonyms[it] ?: synonyms[it.lowercase()] ?: emptyList() }.distinct()

    /** Game themes are stored under their kid-facing names ("opening rules"), so a tag matches either spelling. */
    private val themeShown = mapOf("gambit_initiative" to "gambits", "opening_principles" to "opening rules", "king_attack" to "king attack",
        "pawn_structure" to "pawns", "positional" to "plans")
    private fun hasTheme(g: GmGame, t: String) = t in g.themes || themeShown[t] in g.themes || t.replace('_', ' ') in g.themes

    /** How well a game shows the tags: moment motifs count double, themes once. */
    fun score(g: GmGame, tags: List<String>): Int =
        tags.withIndex().sumOf { (i, t) -> val w = tags.size - i; w * (2 * g.stops.count { it.motif == t } + if (hasTheme(g, t)) 1 else 0) }

    /** The best matching game the child can open now (prefers ones not yet finished); null if nothing matches. */
    fun gameFor(state: AppState, l: Lesson): GmGame? {
        val tags = tagsFor(l); if (tags.isEmpty()) return null
        return state.content.gmGamesNow.filter { GmRules.unlocked(state, it) }
            .map { it to score(it, tags) }.filter { it.second > 0 }
            .sortedWith(compareBy<Pair<GmGame, Int>>({ it.first.id in state.progress.gmDone }, { -it.second }, { it.first.year }))
            .firstOrNull()?.first
    }
}
