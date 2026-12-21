package com.example.data

import com.example.chess.Pgn
import com.example.chess.PgnGame
import org.json.JSONArray
import org.json.JSONObject

data class Phase(val id: Int, val title: String, val emoji: String, val units: List<String>, val comingSoon: List<String>)
data class LessonUnit(val id: String, val phase: Int, val title: String, val emoji: String, val lessons: List<String>, val color: Long, val pages: String? = null)

/** A Steps-style page: 12 puzzles of one theme. Mastered at 11/12 in time, twice on different days. */
data class MatePage(val id: String, val kind: String, val theme: String, val page: Int, val title: String, val emoji: String, val say: String,
                    val core: Boolean, val puzzles: List<Puzzle>) {
    val mateIn get() = kind.removePrefix("m").toIntOrNull() ?: 1
    /** Seconds per puzzle that still count as "in time". */
    val secondsPerPuzzle get() = when (mateIn) { 1 -> 60; 2 -> 120; else -> 180 }
}
data class GmRef(val id: String, val legend: String, val year: Int)

/** One micro-step. A single class keeps parsing simple; each [type] uses a subset of fields. */
data class Step(
    val type: String, val say: String,
    val fen: String? = null,
    val moves: List<String> = emptyList(),
    val goal: String? = null,
    val accept: List<String> = emptyList(),
    val hint: String? = null,
    val praise: String? = null,
    val heroSquare: String? = null,
    val hero: String? = null,
    val stars: List<String> = emptyList(),
    val par: Int = 0,
    val tapAnswer: List<String> = emptyList(),
    val options: List<String> = emptyList(),
    val icons: List<String> = emptyList(),
    val answerIndex: Int = 0,
    val maxMoves: Int = 0,
    val rung: Int = 0,
    val kidColor: Int = 0,
    val gm: GmRef? = null,
    val arrows: List<Pair<String, String>> = emptyList(),
    val marks: List<String> = emptyList(),
    /** Play-outs: true = a kid-level ladder bot at [rung] (mini-games); false = full-strength Stockfish. */
    val ladderBot: Boolean = false,
) {
    /** True for steps the child must do (they count towards stars and mastery). */
    val isTask get() = type in setOf("stars", "move", "line", "tap", "quiz", "playout", "game")
}

data class Lesson(val id: String, val unit: String, val title: String, val emoji: String, val kind: String, val pass: Double, val steps: List<Step>, val teaches: List<String>) {
    val isMastery get() = kind == "mastery"
}

data class Puzzle(val id: String, val fen: String, val moves: List<String>, val rating: Int, val theme: String, val themes: List<String>) {
    val isMate get() = themes.any { it.startsWith("mate") || it.endsWith("Mate") }
}

data class Challenge(val id: String, val title: String, val emoji: String, val fen: String, val kidColor: Int, val goal: String,
                     val maxMoves: Int, val par: Int, val opponent: String, val unlock: String, val say: String)

/** A guess-the-move moment. [ply] = moves already played; [accept] holds SAN moves (all engine-equal moves). */
data class GmStop(val ply: Int, val san: String, val accept: List<String>, val say: String, val hint1: String = "", val hintSquare: String? = null, val motif: String = "",
                  /** Research 3-level ladder: type of move, which piece, where it goes. */
                  val hints: List<String> = emptyList())
data class GmGame(val id: String, val title: String, val legend: String, val white: String, val black: String, val year: Int,
                  val event: String, val phase: Int, val themes: List<String>, val kidColor: Int, val intro: String, val outro: String,
                  val stops: List<GmStop>, val pgnSrc: Lazy<PgnGame?>, val gamePhase: String = "", val result: String = "") {
    /** The game's moves are parsed the first time they are needed (one game, a few ms), never the whole library at once (QA Q-25). */
    val pgn: PgnGame? get() = pgnSrc.value
    /** One game is spread over 2-3 sittings (TEACHING_RESEARCH §3F). */
    val segmentSize get() = if (stops.size <= 2) 1 else 2
}

private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else List(length()) { getString(it) }
private fun JSONObject.optStr(k: String): String? = if (has(k) && !isNull(k)) getString(k) else null

/** Loads every bundled content file. [read] returns the text of an asset path (assets/ relative). */
class ContentRepo(private val read: (String) -> String) {
    val phases: List<Phase>
    val units: List<LessonUnit>
    val lessons: List<Lesson>
    private val lessonById: Map<String, Lesson>

    init {
        val o = JSONObject(read("content/lessons.json"))
        phases = o.getJSONArray("phases").let { a -> List(a.length()) { i -> a.getJSONObject(i).let {
            Phase(it.getInt("id"), it.getString("title"), it.getString("emoji"), it.optJSONArray("units").strings(), it.optJSONArray("comingSoon").strings()) } } }
        units = o.getJSONArray("units").let { a -> List(a.length()) { i -> a.getJSONObject(i).let {
            LessonUnit(it.getString("id"), it.getInt("phase"), it.getString("title"), it.getString("emoji"), it.getJSONArray("lessons").strings(),
                java.lang.Long.parseLong(it.optString("color", "#6366F1").removePrefix("#"), 16) or 0xFF000000, it.optStr("pages")) } } }
        lessons = o.getJSONArray("lessons").let { a -> List(a.length()) { i -> parseLesson(a.getJSONObject(i)) } }
        lessonById = lessons.associateBy { it.id }
    }

    fun lesson(id: String) = lessonById[id]
    fun unit(id: String) = units.first { it.id == id }
    /** Lessons in course order. */
    val path: List<Lesson> by lazy { phases.flatMap { p -> p.units.flatMap { u -> unit(u).lessons.mapNotNull { lessonById[it] } } } }

    val puzzles: List<Puzzle> by lazy {
        val a = JSONObject(read("content/puzzles.json")).getJSONArray("puzzles")
        List(a.length()) { i -> a.getJSONObject(i).let {
            Puzzle(it.getString("id"), it.getString("fen"), it.getString("moves").split(" "), it.getInt("rating"), it.getString("theme"), it.getJSONArray("themes").strings()) } }
            // 150 ids are also on the mate pages (identical positions). They stay on the pages only, so one id never feeds two pools (A-15).
            .filter { it.id !in mateIds }
    }
    private val mateIds: Set<String> by lazy { matePages.flatMap { pg -> pg.puzzles.map { it.id } }.toSet() }
    val puzzleById by lazy { puzzles.associateBy { it.id } }

    val challenges: List<Challenge> by lazy {
        val a = JSONObject(read("content/challenges.json")).getJSONArray("challenges")
        List(a.length()) { i -> a.getJSONObject(i).let {
            Challenge(it.getString("id"), it.getString("title"), it.getString("emoji"), it.getString("fen"), it.optInt("kidColor", 0), it.getString("goal"),
                it.getInt("maxMoves"), it.optInt("par", it.getInt("maxMoves")), it.optString("opponent", "strong"), it.getString("unlock"), it.getString("say")) } }
    }

    val matePages: List<MatePage> by lazy {
        val a = runCatching { JSONObject(read("content/mates.json")).getJSONArray("pages") }.getOrNull() ?: return@lazy emptyList()
        List(a.length()) { i -> a.getJSONObject(i).let { pg ->
            val ps = pg.getJSONArray("puzzles")
            MatePage(pg.getString("id"), pg.getString("kind"), pg.getString("theme"), pg.getInt("page"), pg.getString("title"), pg.getString("emoji"), pg.optString("say"),
                pg.optBoolean("core"), List(ps.length()) { j -> ps.getJSONObject(j).let {
                    Puzzle(it.getString("id"), it.getString("fen"), it.getString("moves").split(" "), it.getInt("rating"), it.optString("theme", pg.getString("theme")), it.getJSONArray("themes").strings()) } })
        } }
    }
    val matePuzzleById by lazy { matePages.flatMap { it.puzzles }.associateBy { it.id } }

    /** The GM library: any number of games. Metadata from library.json is matched to PGN games by their GameId header. */
    private val gmLazy = lazy { loadGm(read("gm/library.json"), read("gm/library.pgn"), runCatching { read("content/gm_accept_overrides.json") }.getOrNull()) }
    val gmGames: List<GmGame> get() = gmLazy.value
    /** True once the master library is loaded (it is loaded on a background thread at start; the Masters tab shows a loading card until then). */
    val gmReady: Boolean get() = gmLazy.isInitialized()
    /** The library, or an empty list while it is still loading: for screens that must never wait on the main thread. */
    val gmGamesNow: List<GmGame> get() = if (gmLazy.isInitialized()) gmLazy.value else emptyList()
    /** True while the app is starting for real: the big content files are parsed on a background thread ([preloadAll]), never in onCreate (QA N-10). */
    @Volatile var deferHeavy = false
    /** Everything big that is parsed lazily, in the order the screens need it. Run on a background thread; [done] is called there. */
    fun preloadAll(done: () -> Unit = {}) {
        Thread {
            runCatching { matePages; matePuzzleById; puzzles; puzzleById; challenges }
            runCatching { gmLazy.value }
            done()
        }.apply { name = "content-preload"; priority = Thread.MIN_PRIORITY; isDaemon = true }.start()
    }
    fun preloadGm(done: () -> Unit = {}) { if (!gmLazy.isInitialized()) Thread { runCatching { gmLazy.value }; done() }.apply { priority = Thread.MIN_PRIORITY; isDaemon = true }.start() }

    companion object {
        fun parseLesson(o: JSONObject): Lesson {
            val steps = o.getJSONArray("steps").let { a -> List(a.length()) { parseStep(a.getJSONObject(it)) } }
            return Lesson(o.getString("id"), o.getString("unit"), o.getString("title"), o.optString("emoji", "⭐"), o.optString("kind", "lesson"),
                o.optDouble("pass", 0.8), steps, o.optJSONArray("teaches").strings())
        }
        fun parseStep(s: JSONObject): Step {
            val type = s.getString("type")
            val answer = s.opt("answer")
            return Step(
                type = type, say = s.optString("say", ""), fen = s.optStr("fen"),
                moves = s.optJSONArray("moves").strings(), goal = s.optStr("goal"),
                accept = s.optJSONArray("accept").strings(), hint = s.optStr("hint"), praise = s.optStr("praise"),
                heroSquare = s.optStr("heroSquare"), hero = s.optStr("hero"), stars = s.optJSONArray("stars").strings(), par = s.optInt("par", 0),
                tapAnswer = if (answer is JSONArray) answer.strings() else emptyList(),
                options = s.optJSONArray("options").strings(), icons = s.optJSONArray("icons").strings(),
                answerIndex = if (answer is Number) answer.toInt() else 0,
                maxMoves = s.optInt("maxMoves", 0), rung = s.optInt("rung", 0), kidColor = s.optInt("kidColor", 0),
                gm = s.optJSONObject("gm")?.let { GmRef(it.getString("id"), it.optString("legend"), it.optInt("year")) },
                arrows = s.optJSONArray("arrows")?.let { a -> List(a.length()) { i -> a.get(i).let { x ->
                    if (x is JSONArray) x.getString(0) to x.getString(1) else x.toString().let { u -> u.take(2) to u.substring(2, 4) } } } } ?: emptyList(),
                marks = s.optJSONArray("marks").strings(),
                ladderBot = s.optString("opponent") == "ladder",
            )
        }
        /** App phase in which a library game unlocks: openings & king attacks in 2, tactics/positional in 3, endgames in 4. */
        fun gmAppPhase(gamePhase: String, theme: String) = when {
            gamePhase == "endgame" || theme == "endgame" -> 4
            gamePhase == "opening" || theme == "king_attack" || theme == "gambit_initiative" || theme == "opening_principles" -> 2
            else -> 3
        }
        private val themeNames = mapOf("gambit_initiative" to "gambits", "opening_principles" to "opening rules", "king_attack" to "king attack",
            "pawn_structure" to "pawns", "positional" to "plans", "tactics" to "tactics", "endgame" to "endgame", "defence" to "defence")
        fun surname(n: String) = n.substringBefore(",").trim().split(" ").last()

        /** [overrides]: content/gm_accept_overrides.json from validate_content.py, listing accepted moves the engine found clearly worse. */
        fun loadGm(json: String, pgnText: String, overrides: String? = null): List<GmGame> {
            val reject = overrides?.let { runCatching { JSONObject(it).getJSONObject("reject") }.getOrNull() }
            fun rejected(id: String, ply1: Int): Set<String> = reject?.optJSONObject(id)?.optJSONArray(ply1.toString())?.strings()?.toSet() ?: emptySet()
            val chunks = Pgn.indexById(pgnText)
            fun src(id: String): Lazy<PgnGame?> = lazy { chunks[id]?.let { Pgn.parseAll(it).firstOrNull() } }
            val a = JSONObject(json).getJSONArray("games")
            return List(a.length()) { i -> a.getJSONObject(i) }.map { g ->
                if (g.has("moments")) {
                    val ms = g.getJSONArray("moments")
                    val stops = List(ms.length()) { j -> ms.getJSONObject(j).let {
                        val bad = rejected(g.getString("id"), it.getInt("ply"))
                        GmStop(it.getInt("ply") - 1, it.getString("san"), it.getJSONArray("accept").strings().filter { a -> a !in bad || a == it.getString("san") }, it.optString("idea"),
                            it.optString("hint1"), it.optStr("hint2_square"), it.optString("motif"),
                            it.optJSONArray("hints").strings().filter { h -> h.isNotBlank() }) } }
                    val side = ms.optJSONObject(0)?.optString("side") ?: "white"
                    val white = g.optString("white"); val black = g.optString("black")
                    val hero = if (side == "black") black else white
                    val theme = g.optString("theme"); val gp = g.optString("phase")
                    val title = g.optString("title", g.getString("id"))
                    GmGame(g.getString("id"), title, surname(hero), white, black,
                        g.optString("date").take(4).toIntOrNull() ?: 0, g.optString("event"), gmAppPhase(gp, theme),
                        listOf(themeNames[theme] ?: theme.replace('_', ' ')), if (side == "black") 1 else 0,
                        g.optString("comment"), "That was $title. Well played, detective!", stops.sortedBy { it.ply }, src(g.getString("id")), gp, g.optString("result"))
                } else {
                    val stops = g.getJSONArray("stops").let { s -> List(s.length()) { j -> s.getJSONObject(j).let {
                        GmStop(it.getInt("ply"), it.optString("san"), it.getJSONArray("accept").strings(), it.optString("say")) } } }
                    GmGame(g.getString("id"), g.optString("title", g.getString("id")), g.optString("legend", g.optString("white")), g.optString("white"), g.optString("black"),
                        g.optInt("year"), g.optString("event"), g.optInt("phase", 1), g.optJSONArray("themes").strings(), g.optInt("kidColor", 0),
                        g.optString("intro"), g.optString("outro"), stops.sortedBy { it.ply }, src(g.getString("id")))
                }
            }.filter { it.id in chunks && it.stops.isNotEmpty() }
        }
    }
}
