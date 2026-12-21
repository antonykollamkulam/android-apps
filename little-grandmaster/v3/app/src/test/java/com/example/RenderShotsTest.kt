package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.chess.Position
import com.example.data.*
import com.example.engine.EngineService
import com.example.engine.Ladder
import com.example.ui.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Layout renders of the production screens (real Compose, no emulator). Only runs when RENDER_OUT is set: writes <scene>__<device>__f<font>.png and report_<device>.csv (board area %). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RenderShotsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val out = File(System.getenv("RENDER_OUT") ?: "/tmp/render_unused").apply { mkdirs() }

    private class Scene(val name: String, val only: Set<String>? = null, val content: @Composable (AppState) -> Unit)

    private fun mkState(game: Boolean = true): AppState {
        val kv = MemoryKeyValue()
        val p = Progress(); p.rollDay(Course.epochDay()); p.dailyLimitMinutes = 25
        val content = TestContent.repo
        val path = content.path
        path.take(11).forEachIndexed { i, l -> p.lessonStars[l.id] = if (i % 3 == 1) 2 else 3 }
        for (u in content.units) { val core = u.lessons.mapNotNull { content.lesson(it) }.filter { !it.isMastery }; if (core.isNotEmpty() && core.all { (p.lessonStars[it.id] ?: 0) > 0 }) p.masteryPassed.add(u.id) }
        val today = Course.epochDay()
        p.dailyDay = today; p.dailyIds.addAll(listOf("d1", "d2", "d3")); p.dailyDone.add("d1")
        for (k in 0..2) p.activeDays.add(today - k); p.activeDays.add(today - 4)
        p.puzzleStreak = 2; p.bestPuzzleStreak = 5
        p.lessonStars["p1-knight1"] = 3
        p.secondsToday = 6 * 60
        if (game) p.openMatch = """{"id":"g1","kind":"ai","fen":"${Position.START}","uci":"e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 f3g5 d7d5 e4d5 f6d5","kid":0,"rung":1,"wms":280000,"bms":290000,"base":300,"inc":3,"hints":3}"""
        kv.put("progress", p.toJson()); kv.put(Tour.SEEN_KEY, "1"); kv.put(AppState.KID_TOUR_KEY, "1")
        val s = AppState(ApplicationProvider.getApplicationContext(), content, kv, EngineService(null), null, null)
        val all = Trophies.list(s).map { it.first }
        all.take(19).forEachIndexed { i, t -> s.progress.trophies[t.id] = today - i }
        return s
    }

    @Composable
    private fun Shell(state: AppState, tab: Tab, game: Boolean, full: Boolean = false, content: @Composable () -> Unit) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Kid.bg, Kid.bg2)))) {
            val w = maxWidth; val h = maxHeight
            val mode = navModeFor(w, h, tab == Tab.PLAY || tab == Tab.PUZZLES)
            val hidden = full || state.hideTabs
            Box(Modifier.fillMaxSize().padding(top = if (hidden) 30.dp else 0.dp)) {
                if (hidden) Box(Modifier.fillMaxSize()) { content() }
                else if (mode != NavMode.BAR) Row(Modifier.fillMaxSize()) {
                    KidRail(tab, compact = mode == NavMode.RAIL_COMPACT, target = { Modifier }, onTab = {}, state = state, onGrownUps = {})
                    Box(Modifier.weight(1f).fillMaxHeight()) { content() }
                } else Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxWidth()) { content() }
                    KidBottomBar(tab, target = { Modifier }, onTab = {}, state = state, onGrownUps = {})
                }
            }
            if (hidden) Box(Modifier.align(Alignment.TopCenter).padding(top = 3.dp)) { TimePill(state, small = true) }
        }
    }

    private val midFen = "r2q1rk1/pp3ppp/2n5/3Np3/8/8/PPP2PPP/R2QR1K1 w - - 0 14"
    private val puzzle = PuzzleTask("t1", "6k1/5ppp/8/8/8/8/5PPP/4R1K1 w - - 0 1", listOf("e1e8"), false, true, "mate")

    private fun scenes(): List<Scene> = listOf(
        Scene("home") { s -> Shell(s, Tab.HOME, false) { HomeScreen(s, {}, {}, {}, {}, {}) } },
        Scene("learn") { s -> Shell(s, Tab.LEARN, false) { LearnScreen(s, onOpen = { _, _ -> }) } },
        Scene("ai") { s -> Shell(s, Tab.PLAY, true) { BotMatch(s, Ladder.rung(2), 0, null, startFen = midFen, baseSeconds = 300, increment = 3, coachPrompts = true, onLeave = {}, onEnd = { _, _ -> }) } },
        Scene("twop") { s -> Shell(s, Tab.PLAY, true) { TwoPlayerGame(s, false, {}, {}, startFen = midFen, baseSeconds = 300) } },
        Scene("puzzle") { s -> Shell(s, Tab.PUZZLES, true) { PuzzlePlayer(s, listOf(puzzle), "Daily Puzzles") {} } },
        Scene("lesson") { s -> Shell(s, Tab.LEARN, true, full = true) { LessonPlayer(s, s.content.lesson("p1-board")!!, onExit = {}) } },
        Scene("setup") { s -> Shell(s, Tab.PLAY, false) { MatchScreen(s) } },
        Scene("detective") { s -> Shell(s, Tab.PUZZLES, true) { DetectivePlay(s) {} } },
    )

    private fun shootBitmap(): android.graphics.Bitmap {
        var bmp: android.graphics.Bitmap? = null
        rule.runOnUiThread {
            val v = rule.activity.window.decorView
            val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888)
            v.draw(android.graphics.Canvas(b)); bmp = b
        }
        return bmp!!
    }

    private fun run(device: String) {
        org.junit.Assume.assumeTrue(System.getenv("RENDER_OUT") != null)
        val only = System.getenv("RENDER_ONLY")?.split(",")?.toSet()
        val fonts = (System.getenv("RENDER_FONTS") ?: "1.0,1.3,2.0").split(",").map { it.toFloat() }
        val all = scenes().filter { (it.only == null || device in it.only) && (only == null || only.any { o -> it.name.startsWith(o) }) }
        val states = all.associate { it.name to mkState() }
        var idx by mutableIntStateOf(0); var font by mutableFloatStateOf(1f)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, font), LocalReduceMotion provides true) {
                KidTheme { key(idx, font) { val sc = all[idx]; sc.content(states[sc.name]!!) } }
            }
        }
        val report = StringBuilder()
        for (i in all.indices) for (f in fonts) {
            rule.runOnIdle { idx = i; font = f }
            rule.mainClock.advanceTimeBy(1200); rule.waitForIdle(); rule.mainClock.advanceTimeBy(600)
            val bmp = shootBitmap()
            val name = "${all[i].name}__${device}__f$f"
            File(out, "$name.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            val nodes = rule.onAllNodesWithTag("designBoard").fetchSemanticsNodes()
            val pct = nodes.firstOrNull()?.let { n -> val b = n.boundsInRoot; 100.0 * b.width * b.height / (bmp.width.toDouble() * bmp.height) }
            report.append("$name,${bmp.width}x${bmp.height},${pct?.let { "%.1f".format(it) } ?: ""}\n")
        }
        File(out, "report_$device.csv").writeText(report.toString())
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi", sdk = [35], application = android.app.Application::class) fun tabL() = run("tabL")
    @Test @Config(qualifiers = "w800dp-h1280dp-port-xhdpi", sdk = [35], application = android.app.Application::class) fun tabP() = run("tabP")
    @Test @Config(qualifiers = "w411dp-h914dp-port-420dpi", sdk = [35], application = android.app.Application::class) fun phoneP() = run("phoneP")
    @Test @Config(qualifiers = "w914dp-h411dp-land-420dpi", sdk = [35], application = android.app.Application::class) fun phoneL() = run("phoneL")
}
