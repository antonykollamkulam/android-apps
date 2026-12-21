package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.Phrases
import com.example.audio.Sfx
import com.example.data.Course
import com.example.data.MatePage
import com.example.data.Progress

/** The Polgár / Steps checkmate ladder: themed pages of 12, mastered at 11/12 in time on two different days. */
object PageBook {
    const val SIZE = 12
    const val MASTERY = 11
    fun thinkSeconds(page: MatePage) = when (page.mateIn) { 1 -> 0; 2 -> 10; else -> 15 }

    enum class Result { MASTERED, GOOD_DAY, TRY_AGAIN }

    /** Records a finished page and passes the page unit when every core page is mastered. */
    fun finish(state: AppState, page: MatePage, right: Int, today: Long = Course.epochDay()): Result {
        var r = Result.TRY_AGAIN
        state.update { p ->
            p.pageBest[page.id] = maxOf(p.pageBest[page.id] ?: 0, right)
            if (right >= MASTERY) {
                val wasMastered = p.pageMastered(page.id)
                p.pageGoodDays.getOrPut(page.id) { HashSet() }.add(today)
                r = if (p.pageMastered(page.id) && !wasMastered) Result.MASTERED else if (p.pageMastered(page.id)) Result.MASTERED else Result.GOOD_DAY
            }
            passUnits(state, p)
        }
        return r
    }
    fun passUnits(state: AppState, p: Progress) {
        for (u in state.content.units) if (u.pages != null && u.id !in p.masteryPassed && state.course.unitUnlocked(p, u.id) && state.course.pagesPassed(p, u.id)) p.masteryPassed.add(u.id)
    }
    /** "Today" means a page already scored 11+ today cannot count again until tomorrow. */
    fun goodToday(p: Progress, page: MatePage, today: Long = Course.epochDay()) = p.pageGoodDays[page.id]?.contains(today) == true
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PagesSection(state: AppState, onOpen: (MatePage) -> Unit) {
    val p = state.progress
    val units = state.content.units.filter { it.pages != null }
    for (u in units) {
        val open = state.course.unitUnlocked(p, u.id) && u.lessons.mapNotNull { state.content.lesson(it) }.all { state.course.lessonDone(p, it) }
        val pages = state.content.matePages.filter { it.kind == u.pages }
        val core = pages.filter { it.core }
        Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
            Text(u.title, style = MaterialTheme.typography.titleLarge, color = Kid.ink)
            Text(if (u.id in p.masteryPassed) "Passed" else "${core.count { p.pageMastered(it.id) }} of ${core.size} gate pages", color = Kid.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        if (!open) { Text("Opens after the lessons before it.", color = Kid.ink, fontSize = 20.sp, modifier = Modifier.padding(bottom = 12.dp)); continue }
        Spacer(Modifier.height(6.dp))
        // first the gate pages, then a few more open pages for extra practice
        val shown = core + pages.filter { !it.core && state.course.pageUnlocked(p, it) }.take(6)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (pg in shown) PageTile(state, pg, onOpen)
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PageTile(state: AppState, pg: MatePage, onOpen: (MatePage) -> Unit) {
    val p = state.progress
    val open = state.course.pageUnlocked(p, pg)
    val mastered = p.pageMastered(pg.id)
    val good = p.pageGoodDays[pg.id]?.size ?: 0
    val color = when { mastered -> Color(0xFFE8F5E9); !open -> Kid.locked.copy(alpha = 0.5f); else -> Color.White }
    KidCard(Modifier.widthIn(min = 160.dp, max = 280.dp).heightIn(min = 120.dp), color = color, onClick = {
        if (open) onOpen(pg) else state.notice("Finish the page before it first!")
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (open) pg.emoji else "🔒", fontSize = 30.sp)
            Spacer(Modifier.width(6.dp))
            if (pg.core) Text("Gate", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Kid.primary, modifier = Modifier.border(1.dp, Kid.primary, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp))
        }
        Text("${pg.title} ${pg.page}", style = MaterialTheme.typography.titleMedium, color = Kid.ink, maxLines = 3)
        Text(when {
            mastered -> "🏰 Mastered"
            good == 1 -> "✅ 1 of 2 days"
            p.pageBest[pg.id] != null -> "Best ${p.pageBest[pg.id]}/12"
            open -> "New!"
            else -> "Locked"
        }, color = Kid.ink, fontSize = 20.sp)
    }
}

/** Plays one page: 12 puzzles, each right if solved first try in time; think-first on mate-in-2/3 pages. */
@Composable
fun PagePlayer(state: AppState, page: MatePage, onExit: () -> Unit) {
    var i by remember { mutableIntStateOf(0) }
    val results = remember { mutableStateListOf<Boolean>() }
    var result by remember { mutableStateOf<PageBook.Result?>(null) }
    LaunchedEffect(Unit) { state.say(page.say.ifBlank { Phrases.pageStart }) }
    val tasks = remember(page) { page.puzzles.map { PuzzleBook.task(it) } }
    if (i >= tasks.size) {
        val right = results.count { it }
        LaunchedEffect(Unit) {
            val r = PageBook.finish(state, page, right); result = r
            state.sound(Sfx.Kind.SUCCESS)
            state.say(when (r) { PageBook.Result.MASTERED -> Phrases.pageMastered; PageBook.Result.GOOD_DAY -> Phrases.pageGoodDay; else -> Phrases.pageTryAgain })
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(if (result == PageBook.Result.MASTERED) "🏰" else page.emoji, fontSize = 100.sp)
                Text("$right of 12!", style = MaterialTheme.typography.displaySmall)
                DotStrip(results, 12)
                Text(when (result) {
                    PageBook.Result.MASTERED -> "Page mastered! 🎉"
                    PageBook.Result.GOOD_DAY -> "Great! Do 11 or more again on another day to master this page."
                    else -> "Mastery needs 11 of 12. Try again tomorrow!"
                }, style = MaterialTheme.typography.titleLarge)
                BigButton("Done", emoji = "✔", color = Kid.green, onClick = onExit)
            }
        }
        if (right >= PageBook.MASTERY) Confetti(1)
        return
    }
    val mateIn = page.mateIn
    key(i) {
        OnePuzzle(state, tasks[i], "${page.emoji} ${page.title} ${page.page}  •  ${i + 1}/12", onExit,
            thinkSeconds = PageBook.thinkSeconds(page), thinkPlies = if (mateIn >= 2) state.progress.thinkPlies else 0,
            header = { DotStrip(results, 12) }) { first, ms ->
            val limit = (page.secondsPerPuzzle + PageBook.thinkSeconds(page)) * 1000L
            results.add(first && ms <= limit); i++
        }
    }
}

@Composable
fun DotStrip(results: List<Boolean>, total: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.padding(vertical = 4.dp)) {
        for (k in 0 until total) {
            val c = when { k >= results.size -> Color(0xFFDDDDDD); results[k] -> Kid.green; else -> Kid.orange }
            Box(Modifier.size(18.dp).background(c, CircleShape))
        }
    }
}
