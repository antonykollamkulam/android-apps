package com.example.ui

import com.example.data.Course
import com.example.engine.Ladder

data class Trophy(val id: String, val emoji: String, val title: String, val how: String, val group: String)

/** Every badge the child can earn. Conditions are pure functions of Progress, so they can be re-checked any time. */
object Trophies {
    private fun lessonDone(s: AppState, id: String) = s.content.lesson(id)?.let { s.course.lessonDone(s.progress, it) } ?: false

    val pieceBadges = listOf(
        Triple("rook", "♜", "p1-rook2"), Triple("bishop", "♝", "p1-bishop2"), Triple("queen", "♛", "p1-queen"),
        Triple("knight", "♞", "p1-knight2"), Triple("king", "♚", "p1-king"), Triple("pawn", "♟", "p1-pawn2"))

    fun all(s: AppState): List<Pair<Trophy, (AppState) -> Boolean>> {
        val out = ArrayList<Pair<Trophy, (AppState) -> Boolean>>()
        for ((name, icon, lesson) in pieceBadges)
            out += Trophy("piece-$name", icon, "${name.replaceFirstChar { it.uppercase() }} Master", "Finish the $name lessons", "Pieces") to { st -> lessonDone(st, lesson) }
        out += Trophy("super-promo", "👑", "Pawn to Queen", "Promote a pawn", "Pieces") to { st -> lessonDone(st, "p1-promo") }
        out += Trophy("super-castle", "🏰", "Castle Builder", "Learn castling", "Pieces") to { st -> lessonDone(st, "p1-castle2") }
        out += Trophy("super-ep", "👻", "Sneaky Pawn", "Learn en passant", "Pieces") to { st -> lessonDone(st, "p1-ep") }
        out += Trophy("mate-1", "🎯", "Checkmate!", "Give your first checkmate", "Pieces") to { st -> lessonDone(st, "p1-mate1") }
        for (u in s.content.units)
            out += Trophy("cert-${u.id}", "📜", "${u.title} Certificate", "Pass the ${u.title} test", "Certificates") to { st -> u.id in st.progress.masteryPassed }
        for (ph in s.content.phases.filter { it.units.isNotEmpty() })
            out += Trophy("phase-${ph.id}", ph.emoji, "${ph.title} Champion", "Pass every test in ${ph.title}", "Certificates") to { st -> ph.units.all { it in st.progress.masteryPassed } }
        for (n in listOf(1, 10, 50, 100, 250, 500))
            out += Trophy("puzzles-$n", "🧩", "$n Puzzle${if (n > 1) "s" else ""}", "Solve $n puzzles", "Puzzles") to { st -> st.progress.puzzleSolved.size >= n }
        for (n in listOf(5, 10, 20))
            out += Trophy("streak-$n", "🔥", "$n in a Row", "Solve $n puzzles in a row", "Puzzles") to { st -> st.progress.bestPuzzleStreak >= n }
        for (r in Ladder.rungs)
            out += Trophy("ladder-${r.level}", r.emoji, "Beat ${r.name}", "Win a match against ${r.name}", "Bots") to { st -> st.progress.maxLadderBeaten >= r.level }
        for (n in listOf(1, 5, 15, 40))
            out += Trophy("pages-$n", "📄", "$n Page${if (n > 1) "s" else ""} Mastered", "Master $n checkmate page${if (n > 1) "s" else ""} (11 of 12, two days)", "Puzzles") to { st -> st.progress.pageGoodDays.count { it.value.size >= 2 } >= n }
        out += Trophy("think-3", "🤔", "Deep Thinker", "Plan 3 moves ahead in Think First", "Puzzles") to { st -> st.progress.thinkPlies >= 3 }
        out += Trophy("review-1", "🔍", "Mistake Detective", "Review your own game", "Bots") to { st -> st.progress.reviewsByDay.isNotEmpty() }
        out += Trophy("session-1", "🌟", "Session Star", "Finish a full session", "Pieces") to { st -> st.progress.sessionsToday > 0 }
        out += Trophy("gm-1", "🎩", "Legend Spotter", "Finish a Grandmaster game", "Legends") to { st -> st.progress.gmDone.isNotEmpty() }
        out += Trophy("gm-5", "🏛️", "History Hero", "Finish 5 Masters games", "Legends") to { st -> st.progress.gmDone.size >= 5 }
        out += Trophy("gm-all", "🌟", "Legend Collector", "Finish every Grandmaster game", "Legends") to { st -> st.content.gmReady && st.content.gmGames.all { it.id in st.progress.gmDone } }
        out += Trophy("ch-1", "⚔️", "Challenger", "Complete a challenge", "Challenges") to { st -> st.progress.challengeStars.isNotEmpty() }
        out += Trophy("ch-all", "🏅", "Challenge Champ", "Complete every challenge", "Challenges") to { st -> st.content.challenges.all { (st.progress.challengeStars[it.id] ?: 0) > 0 } }
        for (n in listOf(3, 7, 30))
            out += Trophy("days-$n", "📅", "$n-Day Streak", "Play chess $n days in a row", "Streaks") to { st -> st.progress.streakDays >= n }
        return out
    }

    private var cache: List<Pair<Trophy, (AppState) -> Boolean>>? = null
    fun list(s: AppState) = cache ?: all(s).also { cache = it }

    /** Awards newly earned trophies and returns them. */
    fun check(s: AppState): List<Trophy> {
        val fresh = ArrayList<Trophy>()
        for ((t, cond) in list(s)) if (t.id !in s.progress.trophies && runCatching { cond(s) }.getOrDefault(false)) { s.progress.trophies[t.id] = Course.epochDay(); fresh += t }
        return fresh
    }

    /** The rating tree grows with stars earned. */
    fun tree(stars: Int): Pair<String, String> = when {
        stars < 10 -> "🌱" to "A tiny seed"
        stars < 40 -> "🌿" to "A little sprout"
        stars < 100 -> "☘️" to "A growing plant"
        stars < 200 -> "🌳" to "A strong tree"
        stars < 400 -> "🌳🍎" to "A tree with apples"
        else -> "🌳🍎✨" to "A magic chess tree"
    }
}
