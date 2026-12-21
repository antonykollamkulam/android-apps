package com.example.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.Phrases
import com.example.audio.Sfx
import com.example.data.Course
import com.example.data.GmGame
import com.example.data.Lesson
import com.example.data.MatePage

/**
 * The standard ~25-minute session (TEACHING_RESEARCH §3B): 3 review cards, one short lesson, one 12-puzzle page,
 * one play-out or Grandmaster segment, then stars. Intensive pace = two sessions a day with a wiggle break between.
 */
sealed class SessionStage(val emoji: String, val title: String, val spoken: String) {
    class Warmup(val tasks: List<PuzzleTask>) : SessionStage("🔁", "Warm-up", Phrases.sessionWarmup)
    class NewLesson(val lesson: Lesson) : SessionStage("📖", "Lesson", Phrases.sessionLesson)
    class Page(val page: MatePage) : SessionStage("📄", "Puzzle page", Phrases.sessionPage)
    class PuzzleSet(val tasks: List<PuzzleTask>) : SessionStage("🧩", "Puzzle page", Phrases.sessionPage)
    class Playout(val lesson: Lesson) : SessionStage("🏁", "Win this!", Phrases.sessionGame)
    class Gm(val game: GmGame) : SessionStage("🎩", "Grandmaster game", Phrases.sessionGame)
}

object SessionPlan {
    fun build(state: AppState): List<SessionStage> {
        val p = state.progress; val c = state.course
        val out = ArrayList<SessionStage>()
        // 1. warm-up: 3 due review cards, else 3 puzzles solved before
        val due = PuzzleBook.due(p).mapNotNull { PuzzleBook.taskForId(state, it.id) }.take(3)   // unresolvable cards are dropped BEFORE taking 3 (A-04)
        val warm = due.ifEmpty { p.puzzleSolved.toList().shuffled().take(3).mapNotNull { PuzzleBook.taskForId(state, it) } }
        if (warm.isNotEmpty()) out += SessionStage.Warmup(warm)
        // 2. one micro-lesson (respecting the pace's new-lesson limit)
        c.nextLesson(p)?.takeIf { canStartNew(state, it) && !it.isMastery }?.let { out += SessionStage.NewLesson(it) }
            ?: c.nextLesson(p)?.takeIf { it.isMastery }?.let { out += SessionStage.NewLesson(it) }
        // 3. a 12-puzzle page: the next ladder page, else 12 puzzles from the open themes
        val page = c.nextPage(p)
        if (page != null) out += SessionStage.Page(page)
        else {
            val themes = PuzzleBook.themes.filter { PuzzleBook.unlocked(state, it) }.map { it.key }.toSet()
            val set = PuzzleBook.pick(state, themes, 12).map { PuzzleBook.task(it) }
            if (set.isNotEmpty()) out += SessionStage.PuzzleSet(set)
        }
        // 4. alternate a Grandmaster segment (when one is open) and a "win this" play-out
        val gm = state.content.gmGamesNow.filter { GmRules.unlocked(state, it) }
            .sortedWith(compareByDescending<GmGame> { it.id in p.gmResume }.thenBy { it.id in p.gmDone }.thenBy { it.phase })
            .firstOrNull()
        val n = (p.sessionsToday + p.today).toInt()
        if (gm != null && n % 2 == 1) out += SessionStage.Gm(gm)
        else playout(state, n)?.let { out += SessionStage.Playout(it) } ?: gm?.let { out += SessionStage.Gm(it) }
        return out
    }
    private fun playout(state: AppState, n: Int): Lesson? {
        val src = state.content.lessons.filter { it.kind == "practice" }.flatMap { l -> l.steps.map { l to it } }
        if (src.isEmpty()) return null
        val (l, step) = src[Math.floorMod(n, src.size)]
        return l.copy(id = l.id, title = "Win this!", steps = listOf(step))
    }
}

@Composable
fun SessionRunner(state: AppState, onExit: () -> Unit) {
    val stages = remember { SessionPlan.build(state) }
    val startStars = remember { com.example.data.Totals.stars(state.progress) }
    val startPuzzles = remember { state.progress.puzzlesByDay[state.progress.today] ?: 0 }
    var i by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    /** Did anything real happen? A session made only of Skip taps, or with nothing to do, is not a finished session (A-10). */
    var didSomething by remember { mutableStateOf(false) }
    var stageStart by remember { mutableLongStateOf(0L) }
    var stageSig by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { state.say(Phrases.sessionStart) }
    if (i >= stages.size) {
        LaunchedEffect(Unit) {
            if (didSomething) { state.update { it.sessionsToday++ }; state.sound(Sfx.Kind.SUCCESS); state.say(Phrases.sessionDone) }
            else state.say("Nothing was done this time. Come back when you are ready.")
        }
        val p = state.progress
        val more = p.sessionsToday < p.pace.sessions
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(if (didSomething) "🌟" else "🌙", fontSize = 110.sp)
                Text(if (didSomething) "Session complete!" else if (stages.isEmpty()) "Nothing left for now" else "Nothing was done this time", style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
                Text("+${com.example.data.Totals.stars(p) - startStars} stars   +${((p.puzzlesByDay[p.today] ?: 0) - startPuzzles).let { n -> "$n ${if (n == 1) "puzzle" else "puzzles"}" }}", style = MaterialTheme.typography.headlineSmall)
                Text(if (!didSomething) "No star, no trophy: those come from really playing a step." else if (more) "After a wiggle break, session ${p.sessionsToday + 1} is ready!" else "That's today's chess. See you tomorrow!",
                    style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                BigButton("Done", emoji = "✔", color = Kid.green, onClick = onExit)
            }
        }
        Confetti(1)
        return
    }
    val st = stages[i]
    fun sig() = state.progress.let { it.totalStars + (it.attemptsByDay[it.today] ?: 0) + it.gmDone.size + it.gmFound.values.sum() + it.lessonStars.size + it.pageBest.size }
    fun next() { playing = false; i++ }
    /** A step ended. Real work counts; a Close within a few seconds goes back to the step card instead of skipping the step (G-30). */
    fun stepEnded() {
        val secs = (System.currentTimeMillis() - stageStart) / 1000
        val worked = sig() != stageSig || secs >= 30
        if (worked) { didSomething = true; next() }
        else if (secs < 5) playing = false   // Closed straight away: back to this step's card, nothing skipped
        else next()
    }
    if (!playing) {
        LaunchedEffect(i) { state.say(st.spoken) }
        Box(Modifier.fillMaxSize().padding(24.dp)) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    stages.forEachIndexed { k, s ->
                        Text(s.emoji, fontSize = if (k == i) 54.sp else 34.sp, modifier = Modifier.padding(4.dp),
                            color = if (k < i) Kid.green else Kid.ink)
                    }
                }
                Text("Step ${i + 1} of ${stages.size}: ${st.title}", style = MaterialTheme.typography.displaySmall)
                Text(when (st) {
                    is SessionStage.Warmup -> "${st.tasks.size} ${if (st.tasks.size == 1) "puzzle" else "puzzles"} to remember"
                    is SessionStage.NewLesson -> "${st.lesson.emoji} ${st.lesson.title}"
                    is SessionStage.Page -> "${st.page.emoji} ${st.page.title} ${st.page.page}: 12 puzzles"
                    is SessionStage.PuzzleSet -> "12 puzzles"
                    is SessionStage.Playout -> "Beat the strong bot from a winning position"
                    is SessionStage.Gm -> "${st.game.title}"
                }, style = MaterialTheme.typography.headlineSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    BigButton("Go!", emoji = "▶", color = Kid.green, height = 80.dp) { stageStart = System.currentTimeMillis(); stageSig = sig(); playing = true }
                    SoftButton("Skip", emoji = "⏭") { next() }
                }
                SoftButton("Leave", icon = KidIcons.home, onClick = onExit)
            }
        }
        return
    }
    key(i) {
        when (st) {
            is SessionStage.Warmup -> PuzzlePlayer(state, st.tasks, "🔁 Warm-up") { stepEnded() }
            is SessionStage.NewLesson -> LessonPlayer(state, st.lesson, onExit = { stepEnded() })
            is SessionStage.Page -> PagePlayer(state, st.page) { stepEnded() }
            is SessionStage.PuzzleSet -> PuzzlePlayer(state, st.tasks, "🧩 Puzzles") { stepEnded() }
            is SessionStage.Playout -> LessonPlayer(state, st.lesson, onExit = { stepEnded() })
            is SessionStage.Gm -> GmPlay(state, st.game) { stepEnded() }
        }
    }
}
