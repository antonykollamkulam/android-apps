package com.example.data

/** Weekly parent report (research §3J): the last 7 days of minutes, puzzles, accuracy, games reviewed and the next gate. */
data class WeeklyReport(
    val minutes: Int, val activeDays: Int, val puzzlesRight: Int, val puzzleAttempts: Int, val gamesReviewed: Int,
    val hangingRate: Double?, val thinkPlies: Int, val nextGate: String, val themeAccuracy: List<Triple<String, Int, Int>>,
) {
    val accuracy get() = if (puzzleAttempts == 0) null else puzzlesRight * 100 / puzzleAttempts

    fun asText(): String = buildString {
        appendLine("Little Grandmaster — last 7 days")
        appendLine("Time: $minutes min on $activeDays day(s)")
        appendLine("Puzzles: $puzzlesRight right first try of $puzzleAttempts" + (accuracy?.let { " ($it%)" } ?: ""))
        appendLine("Own games reviewed: $gamesReviewed")
        hangingRate?.let { appendLine("Moves leaving a piece hanging (last 40): ${(it * 100).toInt()}%") }
        appendLine("Think-first line length: $thinkPlies moves")
        appendLine("Next gate: $nextGate")
        if (themeAccuracy.isNotEmpty()) { appendLine("Accuracy by theme (all time):"); themeAccuracy.forEach { (t, r, n) -> appendLine("  $t: $r/$n") } }
    }

    companion object {
        fun build(p: Progress, course: Course, themeTitle: (String) -> String, today: Long = Course.epochDay()): WeeklyReport {
            val days = (today - 6)..today
            fun sum(m: Map<Long, Int>) = days.sumOf { m[it] ?: 0 }
            return WeeklyReport(
                minutes = sum(p.minutesByDay), activeDays = days.count { it in p.activeDays },
                puzzlesRight = sum(p.puzzlesByDay), puzzleAttempts = sum(p.attemptsByDay), gamesReviewed = sum(p.reviewsByDay),
                hangingRate = if (p.recentHanging.length >= 10) p.hangingRate else null, thinkPlies = p.thinkPlies,
                nextGate = nextGate(p, course),
                themeAccuracy = p.puzzleTried.entries.sortedByDescending { it.value }.map { Triple(themeTitle(it.key), p.puzzleRight[it.key] ?: 0, it.value) },
            )
        }
        fun nextGate(p: Progress, course: Course): String {
            val c = course.content
            val unitId = c.phases.flatMap { it.units }.firstOrNull { it !in p.masteryPassed } ?: return "Every gate so far is passed."
            val u = c.unit(unitId)
            if (u.pages != null) {
                val core = c.matePages.filter { it.kind == u.pages && it.core }
                val lessonsLeft = u.lessons.mapNotNull { c.lesson(it) }.count { !course.lessonDone(p, it) }
                return "${u.title}: ${core.count { p.pageMastered(it.id) }} of ${core.size} gate pages mastered (11/12 in time, on two different days)" +
                    if (lessonsLeft > 0) "; $lessonsLeft intro lesson(s) first" else ""
            }
            val ls = u.lessons.mapNotNull { c.lesson(it) }
            val left = ls.count { !it.isMastery && !course.lessonDone(p, it) }
            return "${u.title}: " + if (left > 0) "$left lesson(s), then the unit test" else "the unit test (pass mark ${(ls.last { it.isMastery }.pass * 100).toInt()}%)"
        }
    }
}

/**
 * Honest milestones (research §2.6 / §3K). No "grandmaster in X months": typical timelines for a keen 6-year-old
 * with daily practice, and where he is now.
 */
object Milestones {
    data class Milestone(val whenText: String, val goal: String, val reached: (Progress, Course) -> Boolean)
    val list = listOf(
        Milestone("First month", "A daily habit: most days played, pieces and rules known. (One month builds habits, not strength.)") { p, _ -> p.streakDays >= 7 || p.activeDays.size >= 20 },
        Milestone("About 3 months", "All Step 1 ideas; mate in 1 found almost every time") { p, c -> c.content.phases.firstOrNull()?.units?.filter { c.content.unit(it).pages != "m2" && c.content.unit(it).pages != "m3" }?.all { it in p.masteryPassed } == true },
        Milestone("6–9 months", "Step 2 ideas (mate in 2, forks, pins); beating ladder level 3–4") { p, _ -> p.maxLadderBeaten >= 2 },
        Milestone("About 12 months", "Ready for a first rated kids' tournament; a typical first rating is about 800–1,000 (USCF)") { p, _ -> p.maxLadderBeaten >= 4 },
        Milestone("2–3 years", "Steps 3–4: calculation, plans, real endgames") { p, _ -> p.maxLadderBeaten >= 6 },
    )
    val facts = listOf(
        "For comparison: the top-100 US 7-year-olds are rated about 1,000; top-100 8-year-olds about 1,180.",
        "Magnus Carlsen was rated 2064 at about age 10. Even the youngest grandmasters needed 6–7 years of serious study.",
        "Progress is uneven: plateaus are normal. Daily short practice and reviewing his own games matter most.",
    )
}
