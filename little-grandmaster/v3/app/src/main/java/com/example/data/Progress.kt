package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Key-value persistence; SharedPreferences on device, a map in tests. */
interface KeyValue { fun get(key: String): String?; fun put(key: String, value: String) }
class MemoryKeyValue : KeyValue { val map = HashMap<String, String>(); override fun get(key: String) = map[key]; override fun put(key: String, value: String) { map[key] = value } }

/**
 * Pace. One session is the standard ~25-minute block from TEACHING_RESEARCH §3B:
 * warm-up reviews, one short lesson, a 12-puzzle page, a game or master segment, then stars.
 * Gentle = 1 session a day, Intensive = 2 sessions with a wiggle break between them.
 */
enum class Pace(val label: String, val minutes: Int, val sessions: Int, val newLessons: Int) {
    GENTLE("Gentle", 25, 1, 1), INTENSIVE("Intensive", 50, 2, 2);
    val blocks get() = sessions
}

/** Spaced-repetition card. [box] indexes [Srs.intervalsMs]; [due] is epoch milliseconds. */
data class SrsCard(val id: String, val box: Int, val due: Long)

/** Chessable-style schedule: 4 h, 1 d, 3 d, 1 w, 2 w, 1 m, 3 m. A miss resets the card to 4 h. */
object Srs {
    private const val H = 3_600_000L; private const val D = 24 * H
    val intervalsMs = longArrayOf(4 * H, D, 3 * D, 7 * D, 14 * D, 30 * D, 90 * D)
    fun new(id: String, now: Long) = SrsCard(id, 0, now + intervalsMs[0])
    /** Returns the next card, or null when it has passed the last (3-month) review and retires. */
    fun graded(card: SrsCard, correct: Boolean, now: Long): SrsCard? =
        if (!correct) card.copy(box = 0, due = now + intervalsMs[0])
        else (card.box + 1).let { b -> if (b > intervalsMs.lastIndex) null else card.copy(box = b, due = now + intervalsMs[b]) }
}

/** Per-puzzle log, used for the monthly Woodpecker cycle (the month's hardest puzzles). */
data class PuzzleStat(val day: Long, val misses: Int, val ms: Long)

/**
 * Everything the app remembers, saved as one JSON blob. No accounts, nothing leaves the tablet.
 */
class Progress {
    val lessonStars = HashMap<String, Int>()          // lessonId -> 1..3
    val masteryPassed = HashSet<String>()             // unit ids whose gate was passed
    val testedOut = HashSet<String>()                 // units passed through the optional placement test
    val missedSteps = HashMap<String, MutableList<Int>>() // mastery lessonId -> step indices to review
    val puzzleSolved = HashSet<String>()
    val puzzleTried = HashMap<String, Int>()          // theme -> attempts
    val puzzleRight = HashMap<String, Int>()          // theme -> first-try solves
    val puzzleStats = HashMap<String, PuzzleStat>()
    val srs = HashMap<String, SrsCard>()
    var dailyDay: Long = -1; val dailyIds = ArrayList<String>(); val dailyDone = HashSet<String>()
    var puzzleRating = 600
    var puzzleStreak = 0; var bestPuzzleStreak = 0
    // Polgár / Steps pages: pageId -> distinct days with >= 11/12 in time; best score
    val pageGoodDays = HashMap<String, MutableSet<Long>>()
    val pageBest = HashMap<String, Int>()
    // Think-first: plies the child enters before seeing the reply (starts at 2, grows)
    var thinkPlies = 2; var thinkLinesRight = 0
    // Woodpecker
    var woodpeckerDay: Long = -1; val woodpeckerSeconds = ArrayList<Int>()
    // Heisman routine: last 40 of the child's game moves, 1 = left a piece hanging
    var recentHanging = ""; var gameMovesTotal = 0
    var ladderLevel = 0; val ladderResults = ArrayList<Int>(); var maxLadderBeaten = -1
    var gamesPlayed = 0
    val challengeStars = HashMap<String, Int>()
    val gmDone = HashMap<String, Int>()               // gameId -> moments found (when finished)
    val gmResume = HashMap<String, Int>()             // gameId -> next moment index (game spread over sittings)
    val gmFound = HashMap<String, Int>()              // gameId -> found so far in the current run
    val trophies = LinkedHashMap<String, Long>()      // trophy id -> epoch day earned
    val coachMotifs = HashMap<String, Int>()
    // settings
    var pace = Pace.INTENSIVE
    var soundOn = true; var voiceOn = true; var musicOn = false
    var clockDefault = false; var showCoordinates = false
    // today
    var today: Long = -1; var secondsToday = 0; var lessonsToday = 0; var extraMinutesToday = 0
    var breakUntilSecond = 0
    var sessionsToday = 0; var sessionBlock = 0
    /** Forward-only buckets. 0 and [usageSplit] false means today's old minutes stay one unclassified total. */
    var usageSplit = false
    var classSecondsToday = 0; var playSecondsToday = 0; var otherSecondsToday = 0
    /** 0 means the parent has not set a quota. Games stay unlimited until then. */
    var classQuotaMinutes = 0; var playQuotaMinutes = 0; var otherQuotaMinutes = 0; var gamesPerDay = 0
    var gamesFinishedToday = 0; var bonusGamesToday = 0
    /** idle, armed, or consumed. */
    var oneExtraGame = "idle"; var oneExtraMatchId = ""; var oneExtraMinutes = 0
    val classLog = ArrayList<String>()
    var openMatch = ""
    /** v3.2: a separate saved-game slot for two-player games, so a 2P game never overwrites a saved computer game (G-10). */
    var openMatch2p = ""
    /** v3.2: the every-day limit in minutes set by a grown-up. -1 means "not set": the pace's own minutes apply (old saves behave as before). */
    var dailyLimitMinutes = -1
    /** v3.2: extra new lessons for today only (non-negative). Replaces the old negative lessonsToday trick (T-22). */
    var extraLessonsToday = 0
    /** v3.2: the last 30 things a grown-up changed, newest last. */
    val parentLog = ArrayList<String>()
    /** v3.2: two independent two-player switches. Both start on. [commentaryOn] below is the old v3.1 switch and is kept for old saves. */
    var turnAnnounceOn = true; var commentary2On = true
    /** v3.2: the last 14 days of overtime seconds (time used after the limit), epoch day -> seconds. */
    val overtimeByDay = LinkedHashMap<Long, Int>()
    var commentaryOn = false; var twoClockMinutes = 0; var twoClockIncrement = 0; var twoClockOn = false
    /** -1 easier, 0 balanced, 1 challenge. Does not change the saved ladder by itself. */
    var matchBias = 0
    var boardTheme = 0
    val practiceQueue = ArrayList<String>()
    val detectiveSolved = ArrayList<String>()
    val scrap = ArrayList<String>()
    val minutesByDay = LinkedHashMap<Long, Int>()
    val puzzlesByDay = LinkedHashMap<Long, Int>()      // first-try solves per day
    val attemptsByDay = LinkedHashMap<Long, Int>()
    val reviewsByDay = LinkedHashMap<Long, Int>()      // own games reviewed per day
    val activeDays = LinkedHashSet<Long>()
    /** Best stars (1-3) in each brain game, keyed "squares" / "knight" (A-09: results are saved). */
    val brainBest = LinkedHashMap<String, Int>()
    var totalStars = 0
    /**
     * Puzzle themes this save had already opened under the v3.0 rules.
     * A fresh v3.1 save leaves this empty. It is never used to grant a theme the child had not opened.
     */
    val puzzleThemesKept = LinkedHashSet<String>()
    /** False until [com.example.ui.PuzzleUnlocks.migrate] has copied the legacy opens once. */
    var puzzleThemesKeptReady = false

    /**
     * Moves to a new day. Only forward: if the phone's date goes back a little, today's usage is kept (T-15).
     * A jump of more than a week back is treated as a clock mistake and starts a fresh day.
     */
    fun rollDay(day: Long) {
        if (day == today) return
        if (day < today && today - day <= 7) return
        today = day; secondsToday = 0; lessonsToday = 0; extraLessonsToday = 0; extraMinutesToday = 0; breakUntilSecond = 0; sessionsToday = 0; sessionBlock = 0
        usageSplit = true; classSecondsToday = 0; playSecondsToday = 0; otherSecondsToday = 0
        gamesFinishedToday = 0; bonusGamesToday = 0
        oneExtraGame = "idle"; oneExtraMatchId = ""; oneExtraMinutes = 0
        pruneHistory()
    }

    /**
     * The per-day history maps stop growing (N-12): days older than [keepDays] (two years) are dropped. The Grown-ups charts read 30 days
     * and streaks are far shorter, so nothing a person sees changes. Runs once per new day.
     */
    fun pruneHistory(keepDays: Int = 730) {
        val cut = today - keepDays
        if (today < 0) return
        minutesByDay.keys.removeAll { it < cut }; puzzlesByDay.keys.removeAll { it < cut }; attemptsByDay.keys.removeAll { it < cut }
        reviewsByDay.keys.removeAll { it < cut }; activeDays.removeAll { it < cut }
    }
    /** Every-day minutes: the grown-up's choice, or the pace's minutes when none was set. */
    val baseMinutes get() = if (dailyLimitMinutes >= 0) dailyLimitMinutes else pace.minutes
    /** Today's limit: every-day minutes plus today's signed extra, never below 0. */
    val dailyLimitSeconds get() = (baseMinutes + extraMinutesToday).coerceAtLeast(0) * 60
    val overtimeSeconds get() = (secondsToday - dailyLimitSeconds).coerceAtLeast(0)
    val blockSeconds get() = 25 * 60
    val streakDays: Int get() { var d = today; var n = 0; while (d in activeDays) { n++; d-- }; return n }

    fun pageMastered(id: String) = (pageGoodDays[id]?.size ?: 0) >= 2
    /** Hanging-piece rate over the last 40 game moves. */
    val hangingRate: Double get() = if (recentHanging.isEmpty()) 1.0 else recentHanging.count { it == '1' } / recentHanging.length.toDouble()
    /** The Heisman prompts fade once the child rarely hangs pieces (at least 40 moves seen, under 5%). */
    val showBlunderCheck get() = recentHanging.length < 40 || hangingRate >= 0.05
    val showChecklist get() = recentHanging.length < 40 || hangingRate >= 0.10
    fun logMove(hung: Boolean) { recentHanging = (recentHanging + if (hung) "1" else "0").takeLast(40); gameMovesTotal++ }
    fun bump(map: MutableMap<Long, Int>, by: Int = 1) { map[today] = (map[today] ?: 0) + by }

    fun toJson(): String = JSONObject().apply {
        fun longMap(m: Map<Long, Int>) = JSONObject().also { o -> m.forEach { (k, v) -> o.put(k.toString(), v) } }
        put("lessonStars", JSONObject(lessonStars as Map<*, *>)); put("masteryPassed", JSONArray(masteryPassed)); put("testedOut", JSONArray(testedOut))
        put("missedSteps", JSONObject().also { o -> missedSteps.forEach { (k, v) -> o.put(k, JSONArray(v)) } })
        put("puzzleSolved", JSONArray(puzzleSolved)); put("puzzleTried", JSONObject(puzzleTried as Map<*, *>)); put("puzzleRight", JSONObject(puzzleRight as Map<*, *>))
        put("puzzleStats", JSONObject().also { o -> puzzleStats.forEach { (k, v) -> o.put(k, JSONArray(listOf(v.day, v.misses, v.ms))) } })
        put("srs2", JSONArray().also { a -> srs.values.forEach { a.put(JSONArray(listOf(it.id, it.box, it.due))) } })
        put("dailyDay", dailyDay); put("dailyIds", JSONArray(dailyIds)); put("dailyDone", JSONArray(dailyDone))
        put("puzzleRating", puzzleRating); put("puzzleStreak", puzzleStreak); put("bestPuzzleStreak", bestPuzzleStreak)
        put("pageGoodDays", JSONObject().also { o -> pageGoodDays.forEach { (k, v) -> o.put(k, JSONArray(v.toList())) } }); put("pageBest", JSONObject(pageBest as Map<*, *>))
        put("thinkPlies", thinkPlies); put("thinkLinesRight", thinkLinesRight)
        put("woodpeckerDay", woodpeckerDay); put("woodpeckerSeconds", JSONArray(woodpeckerSeconds))
        put("recentHanging", recentHanging); put("gameMovesTotal", gameMovesTotal)
        put("ladderLevel", ladderLevel); put("ladderResults", JSONArray(ladderResults)); put("maxLadderBeaten", maxLadderBeaten); put("gamesPlayed", gamesPlayed)
        put("challengeStars", JSONObject(challengeStars as Map<*, *>)); put("gmDone", JSONObject(gmDone as Map<*, *>))
        put("gmResume", JSONObject(gmResume as Map<*, *>)); put("gmFound", JSONObject(gmFound as Map<*, *>))
        put("trophies", JSONObject().also { o -> trophies.forEach { (k, v) -> o.put(k, v) } }); put("coachMotifs", JSONObject(coachMotifs as Map<*, *>))
        put("pace", pace.name); put("soundOn", soundOn); put("voiceOn", voiceOn); put("musicOn", musicOn); put("clockDefault", clockDefault); put("showCoordinates", showCoordinates)
        put("today", today); put("secondsToday", secondsToday); put("lessonsToday", lessonsToday); put("extraMinutesToday", extraMinutesToday + (baseMinutes - pace.minutes)); put("breakUntilSecond", breakUntilSecond)
        put("sessionsToday", sessionsToday); put("sessionBlock", sessionBlock)
        put("usageSplit", usageSplit); put("classSecondsToday", classSecondsToday); put("playSecondsToday", playSecondsToday); put("otherSecondsToday", otherSecondsToday)
        put("classQuotaMinutes", classQuotaMinutes); put("playQuotaMinutes", playQuotaMinutes); put("otherQuotaMinutes", otherQuotaMinutes); put("gamesPerDay", gamesPerDay)
        put("gamesFinishedToday", gamesFinishedToday); put("bonusGamesToday", bonusGamesToday)
        put("oneExtraGame", oneExtraGame); put("oneExtraMatchId", oneExtraMatchId); put("oneExtraMinutes", oneExtraMinutes)
        put("classLog", JSONArray(classLog)); put("openMatch", openMatch)
        put("commentaryOn", commentaryOn); put("twoClockMinutes", twoClockMinutes); put("twoClockIncrement", twoClockIncrement); put("twoClockOn", twoClockOn)
        put("matchBias", matchBias); put("boardTheme", boardTheme); put("practiceQueue", JSONArray(practiceQueue))
        put("detectiveSolved", JSONArray(detectiveSolved)); put("scrap", JSONArray(scrap))
        put("openMatch2p", openMatch2p); put("dailyLimitMinutes", dailyLimitMinutes); put("extraLessonsToday", extraLessonsToday)
        put("parentLog", JSONArray(parentLog)); put("turnAnnounceOn", turnAnnounceOn); put("commentary2On", commentary2On)
        put("overtimeByDay", JSONObject().also { o -> overtimeByDay.forEach { (k, v) -> o.put(k.toString(), v) } })
        put("schema", 321)
        put("minutesByDay", longMap(minutesByDay)); put("puzzlesByDay", longMap(puzzlesByDay)); put("attemptsByDay", longMap(attemptsByDay)); put("reviewsByDay", longMap(reviewsByDay))
        put("brainBest", JSONObject().also { j -> brainBest.forEach { (k, v) -> j.put(k, v) } }); put("activeDays", JSONArray(activeDays)); put("totalStars", totalStars)
        put("puzzleThemesKept", JSONArray(puzzleThemesKept)); put("puzzleThemesKeptReady", puzzleThemesKeptReady)
    }.toString()

    companion object {
        /** True when [s] is a JSON object (a save that can be read at all). */
        fun isReadable(s: String?): Boolean = !s.isNullOrBlank() && runCatching { JSONObject(s) }.isSuccess

        /**
         * Loads a save. One badly-typed value is skipped and the rest still loads (N-02): the app never fails to open
         * because of a single bad field. A value that cannot be read keeps its default.
         */
        fun fromJson(s: String?): Progress {
            val p = Progress(); if (s.isNullOrBlank()) return p
            val o = try { JSONObject(s) } catch (e: Exception) { return p }
            fun t(f: () -> Unit) { try { f() } catch (e: Exception) { } }
            fun intMap(k: String, into: MutableMap<String, Int>) { o.optJSONObject(k)?.let { m -> m.keys().forEach { key -> t { into[key] = m.getInt(key) } } } }
            fun longMap(k: String, into: MutableMap<Long, Int>) { o.optJSONObject(k)?.let { m -> m.keys().forEach { key -> t { into[key.toLong()] = m.getInt(key) } } } }
            fun strSet(k: String, into: MutableCollection<String>) { o.optJSONArray(k)?.let { a -> for (i in 0 until a.length()) t { into.add(a.getString(i)) } } }
            t { intMap("lessonStars", p.lessonStars) }; t { strSet("masteryPassed", p.masteryPassed) }; t { strSet("testedOut", p.testedOut) }
            t { o.optJSONObject("missedSteps")?.let { m -> m.keys().forEach { k -> t { val a = m.getJSONArray(k); p.missedSteps[k] = MutableList(a.length()) { a.getInt(it) } } } } }
            t { strSet("puzzleSolved", p.puzzleSolved) }; t { intMap("puzzleTried", p.puzzleTried) }; t { intMap("puzzleRight", p.puzzleRight) }
            t { o.optJSONObject("puzzleStats")?.let { m -> m.keys().forEach { k -> t { val a = m.getJSONArray(k); p.puzzleStats[k] = PuzzleStat(a.getLong(0), a.getInt(1), a.getLong(2)) } } } }
            t { o.optJSONArray("srs2")?.let { a -> for (i in 0 until a.length()) t { a.getJSONArray(i).let { c -> p.srs[c.getString(0)] = SrsCard(c.getString(0), c.getInt(1), c.getLong(2)) } } } }
            t { p.dailyDay = o.optLong("dailyDay", -1) }; t { strSet("dailyIds", p.dailyIds) }; t { strSet("dailyDone", p.dailyDone) }
            t { p.puzzleRating = o.optInt("puzzleRating", 600) }; t { p.puzzleStreak = o.optInt("puzzleStreak") }; t { p.bestPuzzleStreak = o.optInt("bestPuzzleStreak") }
            t { o.optJSONObject("pageGoodDays")?.let { m -> m.keys().forEach { k -> t { val a = m.getJSONArray(k); p.pageGoodDays[k] = (0 until a.length()).map { a.getLong(it) }.toMutableSet() } } } }
            t { intMap("pageBest", p.pageBest) }
            t { p.thinkPlies = o.optInt("thinkPlies", 2) }; t { p.thinkLinesRight = o.optInt("thinkLinesRight") }
            t { p.woodpeckerDay = o.optLong("woodpeckerDay", -1) }; t { o.optJSONArray("woodpeckerSeconds")?.let { a -> for (i in 0 until a.length()) t { p.woodpeckerSeconds.add(a.getInt(i)) } } }
            t { p.recentHanging = o.optString("recentHanging", "") }; t { p.gameMovesTotal = o.optInt("gameMovesTotal") }
            t { p.ladderLevel = o.optInt("ladderLevel") }; t { o.optJSONArray("ladderResults")?.let { a -> for (i in 0 until a.length()) t { p.ladderResults.add(a.getInt(i)) } } }
            t { p.maxLadderBeaten = o.optInt("maxLadderBeaten", -1) }; t { p.gamesPlayed = o.optInt("gamesPlayed") }
            t { intMap("challengeStars", p.challengeStars) }; t { intMap("gmDone", p.gmDone) }; t { intMap("gmResume", p.gmResume) }; t { intMap("gmFound", p.gmFound) }; t { intMap("coachMotifs", p.coachMotifs) }
            t { o.optJSONObject("trophies")?.let { m -> m.keys().forEach { k -> t { p.trophies[k] = m.getLong(k) } } } }
            t { p.pace = runCatching { Pace.valueOf(o.optString("pace", "INTENSIVE")) }.getOrDefault(Pace.INTENSIVE) }
            t { p.soundOn = o.optBoolean("soundOn", true) }; t { p.voiceOn = o.optBoolean("voiceOn", true) }; t { p.musicOn = o.optBoolean("musicOn", false) }
            t { p.clockDefault = o.optBoolean("clockDefault") }; t { p.showCoordinates = o.optBoolean("showCoordinates") }
            t { p.today = o.optLong("today", -1) }; t { p.secondsToday = o.optInt("secondsToday") }; t { p.lessonsToday = o.optInt("lessonsToday") }
            t { p.extraMinutesToday = o.optInt("extraMinutesToday") }; t { p.breakUntilSecond = o.optInt("breakUntilSecond") }
            t { p.sessionsToday = o.optInt("sessionsToday") }; t { p.sessionBlock = o.optInt("sessionBlock") }
            t { p.usageSplit = o.optBoolean("usageSplit", false) }
            t { p.classSecondsToday = o.optInt("classSecondsToday") }; t { p.playSecondsToday = o.optInt("playSecondsToday") }; t { p.otherSecondsToday = o.optInt("otherSecondsToday") }
            t { p.classQuotaMinutes = o.optInt("classQuotaMinutes") }; t { p.playQuotaMinutes = o.optInt("playQuotaMinutes") }; t { p.otherQuotaMinutes = o.optInt("otherQuotaMinutes") }; t { p.gamesPerDay = o.optInt("gamesPerDay") }
            t { p.gamesFinishedToday = o.optInt("gamesFinishedToday") }; t { p.bonusGamesToday = o.optInt("bonusGamesToday") }
            t { p.oneExtraGame = o.optString("oneExtraGame", "idle") }; t { p.oneExtraMatchId = o.optString("oneExtraMatchId", "") }; t { p.oneExtraMinutes = o.optInt("oneExtraMinutes") }
            t { o.optJSONArray("classLog")?.let { a -> for (i in 0 until a.length()) t { p.classLog.add(a.getString(i)) } } }
            t { p.openMatch = o.optString("openMatch", "") }
            t { p.commentaryOn = o.optBoolean("commentaryOn", false) }; t { p.twoClockMinutes = o.optInt("twoClockMinutes") }; t { p.twoClockIncrement = o.optInt("twoClockIncrement") }; t { p.twoClockOn = o.optBoolean("twoClockOn") }
            t { p.matchBias = o.optInt("matchBias") }; t { p.boardTheme = o.optInt("boardTheme") }
            t { o.optJSONArray("practiceQueue")?.let { a -> for (i in 0 until a.length()) t { p.practiceQueue.add(a.getString(i)) } } }
            t { o.optJSONArray("detectiveSolved")?.let { a -> for (i in 0 until a.length()) t { p.detectiveSolved.add(a.getString(i)) } } }
            t { o.optJSONArray("scrap")?.let { a -> for (i in 0 until a.length()) t { p.scrap.add(a.getString(i)) } } }
            t { longMap("minutesByDay", p.minutesByDay) }; t { longMap("puzzlesByDay", p.puzzlesByDay) }; t { longMap("attemptsByDay", p.attemptsByDay) }; t { longMap("reviewsByDay", p.reviewsByDay) }
            t { o.optJSONArray("activeDays")?.let { a -> for (i in 0 until a.length()) t { p.activeDays.add(a.getLong(i)) } } }
            t { p.totalStars = o.optInt("totalStars") }
            t { if (o.has("puzzleThemesKept")) strSet("puzzleThemesKept", p.puzzleThemesKept) }
            // Missing key means a save from before v3.1. Ready=false asks for one legacy pass.
            t { p.puzzleThemesKeptReady = o.optBoolean("puzzleThemesKeptReady", false) && o.has("puzzleThemesKeptReady") }
            // v3.2 additive keys. Absent in older saves, so they keep their defaults.
            t { p.openMatch2p = o.optString("openMatch2p", "") }
            t { intMap("brainBest", p.brainBest) }
            t { p.dailyLimitMinutes = o.optInt("dailyLimitMinutes", -1) }
            // 3.2.1 writes today's extra minutes with the every-day change folded in, so a 3.1.1 reader (which only knows the pace) still gets the right total.
            // Saves from before 3.2.1 (schema < 321) store the plain extra.
            t { if (o.optInt("schema") >= 321 && p.dailyLimitMinutes >= 0) p.extraMinutesToday -= (p.dailyLimitMinutes - p.pace.minutes) }
            t { p.extraLessonsToday = o.optInt("extraLessonsToday").coerceIn(-5, 20) }
            t { o.optJSONArray("parentLog")?.let { a -> for (i in 0 until a.length()) t { p.parentLog.add(a.getString(i)) } } }
            t { p.turnAnnounceOn = o.optBoolean("turnAnnounceOn", true) }; t { p.commentary2On = o.optBoolean("commentary2On", true) }
            t { longMap("overtimeByDay", p.overtimeByDay) }
            // Old saves stored "+1 lesson today" as a negative lessonsToday. Read it as extra lessons (T-22).
            if (p.lessonsToday < 0) { p.extraLessonsToday += -p.lessonsToday; p.lessonsToday = 0 }
            // A two-player game saved in the single slot by v3.1 moves to its own slot (G-10).
            t { if (Checkpoints.parse(p.openMatch)?.kind == "2p" && p.openMatch2p.isBlank()) { p.openMatch2p = p.openMatch; p.openMatch = "" } }
            return p
        }

        /** A backup the parent chose. Invalid text is refused. An empty-looking save is flagged so the screen can ask. */
        fun readBackup(text: String): BackupRead {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return BackupRead.Bad("The file is empty.")
            val o = try { JSONObject(trimmed) } catch (_: Exception) { return BackupRead.Bad("That file is not a saved game.") }
            val known = listOf("lessonStars", "puzzleSolved", "totalStars", "pace", "secondsToday", "schema", "masteryPassed")
            if (known.none { o.has(it) }) return BackupRead.Bad("That file is not a Little Grandmaster save.")
            val p = fromJson(trimmed)
            val empty = p.lessonStars.isEmpty() && p.totalStars == 0 && p.puzzleSolved.isEmpty() && p.trophies.isEmpty() && p.masteryPassed.isEmpty() && p.gamesPlayed == 0
            return BackupRead.Ok(p, empty)
        }
    }
}

sealed class BackupRead {
    data class Ok(val progress: Progress, val empty: Boolean) : BackupRead()
    data class Bad(val reason: String) : BackupRead()
}

/**
 * The one count each screen shows. These read saved progress; they do not invent a number
 * or hide a field that is actually zero.
 */
object Totals {
    /** Course order, then any lesson that is not on a phase (the practice lesson), so all 66 ids are counted. */
    fun lessons(content: ContentRepo): List<Lesson> {
        val onPath = content.path
        val ids = onPath.map { it.id }.toSet()
        // The practice lesson is a play-out workout that is never "completed", so it is not part of the done/total count (A-07).
        return (onPath + content.lessons.filter { it.id !in ids }).filter { it.kind != "practice" }
    }
    fun lessonsTotal(content: ContentRepo) = lessons(content).size
    fun lessonsDone(content: ContentRepo, course: Course, p: Progress) = lessons(content).count { course.lessonDone(p, it) }
    fun unitsMastered(p: Progress) = p.masteryPassed.size
    /**
     * Stars on screen. The saved [Progress.totalStars] counter wins when it was written.
     * If that counter is still 0 but lesson stars were saved, the lesson stars are the real total
     * (the counter was never filled). A genuine zero stays zero.
     */
    fun stars(p: Progress): Int {
        val onLessons = p.lessonStars.values.sum()
        return if (p.totalStars > 0) p.totalStars else onLessons
    }
    fun puzzlesSolved(p: Progress) = p.puzzleSolved.size
    /** Finished master games, including ids that are no longer in the library. */
    fun gmDone(p: Progress) = p.gmDone.size
    /** Trophies recorded on the save, including ids the current list no longer shows. */
    fun trophiesEarned(p: Progress) = p.trophies.size
}

/** Course rules: what is unlocked, what counts as mastered. Mastery gates are never skippable. */
class Course(val content: ContentRepo) {
    fun lessonDone(p: Progress, l: Lesson) = if (l.isMastery) l.unit in p.masteryPassed else (p.lessonStars[l.id] ?: 0) > 0 || l.unit in p.testedOut
    fun unitDone(p: Progress, unitId: String) = unitId in p.masteryPassed
    /** Page units (Polgár/Steps mate ladders) pass when every core page is mastered: 11/12 in time on two different days. */
    fun pagesPassed(p: Progress, unitId: String): Boolean {
        val kind = content.unit(unitId).pages ?: return false
        val core = content.matePages.filter { it.kind == kind && it.core }
        return core.isNotEmpty() && core.all { p.pageMastered(it.id) }
    }
    /** A page opens once the unit's intro lessons are done; pages of one theme open in order. */
    fun pageUnlocked(p: Progress, page: MatePage): Boolean {
        val u = content.units.firstOrNull { it.pages == page.kind } ?: return false
        if (!unitUnlocked(p, u.id)) return false
        if (!u.lessons.mapNotNull { content.lesson(it) }.all { lessonDone(p, it) }) return false
        if (page.page == 1) return true
        val prev = content.matePages.firstOrNull { it.kind == page.kind && it.theme == page.theme && it.page == page.page - 1 } ?: return true
        return (p.pageBest[prev.id] ?: 0) >= 9
    }
    /** The next page to work on: the first unmastered core page, then extra pages for volume. */
    fun nextPage(p: Progress): MatePage? {
        val open = content.matePages.filter { pageUnlocked(p, it) && !p.pageMastered(it.id) }
        return open.firstOrNull { it.core } ?: open.firstOrNull()
    }
    /** A unit opens when every earlier unit's mastery check is passed. */
    fun unitUnlocked(p: Progress, unitId: String): Boolean {
        val order = content.phases.flatMap { it.units }
        val i = order.indexOf(unitId); if (i < 0) return false
        return order.take(i).all { it in p.masteryPassed }
    }
    /** Inside an unlocked unit lessons open one after another. The mastery check opens when all its lessons are done. */
    fun lessonUnlocked(p: Progress, l: Lesson): Boolean {
        if (!unitUnlocked(p, l.unit)) return false
        val ls = content.unit(l.unit).lessons.mapNotNull { content.lesson(it) }
        val i = ls.indexOfFirst { it.id == l.id }
        return ls.take(i).all { lessonDone(p, it) }
    }
    /** Placement: the mastery check of an unlocked unit can always be tried early ("I know this already!"). */
    fun canTestOut(p: Progress, unitId: String) = unitUnlocked(p, unitId) && unitId !in p.masteryPassed && content.unit(unitId).pages == null
    fun nextLesson(p: Progress): Lesson? = content.path.firstOrNull { lessonUnlocked(p, it) && !lessonDone(p, it) }
    fun unlockedThemes(p: Progress): Set<String> {
        val t = HashSet<String>()
        content.lessons.filter { lessonDone(p, it) }.forEach { t.addAll(it.teaches) }
        return t
    }
    fun phaseOfUnit(u: String) = content.units.firstOrNull { it.id == u }?.phase ?: 1
    /** Highest phase the child has reached (for unlocking GM games and puzzle themes). */
    fun currentPhase(p: Progress): Int = content.phases.lastOrNull { ph -> ph.units.isNotEmpty() && ph.units.any { unitUnlocked(p, it) } }?.id ?: 1

    companion object {
        fun epochDay(): Long = LocalDate.now().toEpochDay()
        /** Stars for a lesson: 3 with no mistakes, 2 with at most a couple, 1 for finishing. */
        fun stars(mistakes: Int, tasks: Int) = when { mistakes == 0 -> 3; mistakes <= maxOf(1, tasks / 4) -> 2; else -> 1 }
    }
}
