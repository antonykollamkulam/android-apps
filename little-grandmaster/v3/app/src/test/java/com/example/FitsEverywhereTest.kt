package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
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
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA 3.2.2 (Q-01, Q-02, Q-14, Q-15, Q-16, Q-23, Q-24): on every device and at fonts 1.0 / 1.3 / 2.0, the primary buttons of every screen and
 * dialog are fully inside the window (the content area for screens, the whole window for dialogs): never cut off, never below the fold.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FitsEverywhereTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun mkState(): AppState {
        val kv = MemoryKeyValue()
        val p = Progress(); p.rollDay(Course.epochDay()); p.dailyLimitMinutes = 25
        val today = Course.epochDay()
        p.lessonStars["p1-knight1"] = 3; p.activeDays.add(today); p.dailyDay = today; p.dailyIds.addAll(listOf("d1", "d2", "d3"))
        p.openMatch = """{"id":"g1","kind":"ai","fen":"${Position.START}","uci":"e2e4 e7e5 g1f3 b8c6 f1c4 g8f6","kid":0,"rung":1,"wms":280000,"bms":290000,"base":300,"inc":3,"hints":3}"""
        kv.put("progress", p.toJson()); kv.put(Tour.SEEN_KEY, "1"); kv.put(AppState.KID_TOUR_KEY, "1")
        return AppState(ApplicationProvider.getApplicationContext(), TestContent.repo, kv, EngineService(null), null, null)
    }

    private class Scene(val name: String, val screen: Boolean = true, val tab: Tab = Tab.PLAY, val steps: () -> Unit = {}, val content: @Composable (AppState) -> Unit)
    /** What must be fully on screen: (label for the report) to (finder). */
    private val needs = HashMap<String, List<Pair<String, () -> SemanticsNodeInteraction>>>()

    private fun txt(t: String) = t to { rule.onAllNodesWithText(t, substring = true).onFirst() }
    private fun tag(t: String) = t to { rule.onNodeWithTag(t) }

    @Composable
    private fun Chrome(state: AppState, tab: Tab, content: @Composable () -> Unit) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Kid.bg)) {
            val mode = navModeFor(maxWidth, maxHeight, tab == Tab.PLAY || tab == Tab.PUZZLES)
            if (mode != NavMode.BAR) Row(Modifier.fillMaxSize()) {
                KidRail(tab, compact = mode == NavMode.RAIL_COMPACT, target = { Modifier }, onTab = {}, state = state, onGrownUps = {})
                Box(Modifier.weight(1f).fillMaxHeight().testTag("contentArea")) { content() }
            } else Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth().testTag("contentArea")) { content() }
                KidBottomBar(tab, target = { Modifier }, onTab = {}, state = state, onGrownUps = {})
            }
        }
    }

    private fun settle() { rule.mainClock.advanceTimeBy(1500); rule.waitForIdle(); rule.mainClock.advanceTimeBy(600) }
    private fun click(t: String) { act { val n = rule.onAllNodesWithText(t, substring = true).onFirst(); runCatching { n.performScrollTo() }; n.performClick() }; settle() }
    private fun act(f: () -> Unit) { rule.mainClock.autoAdvance = true; try { f() } finally { rule.mainClock.autoAdvance = false } }

    private fun scenes(): List<Scene> = listOf(
        Scene("home", tab = Tab.HOME) { s -> HomeScreen(s, {}, {}, {}, {}, {}) }.also { needs["home"] = listOf(txt("Start")) },
        Scene("ai", tab = Tab.PLAY, steps = { click("Continue your game") }) { s -> MatchScreen(s) }.also { sc -> needs["ai"] = listOf(txt("Undo"), txt("Hint"), txt("Leave"), txt("Resign")) },
        Scene("aiResignDialog", screen = false, steps = { click("Continue your game"); click("Resign") }) { s -> MatchScreen(s) }.also { needs["aiResignDialog"] = listOf(tag("modalYes"), tag("modalNo")) },
        Scene("aiLeaveDialog", screen = false, steps = { click("Continue your game"); click("Leave") }) { s -> MatchScreen(s) }.also { needs["aiLeaveDialog"] = listOf(tag("modalYes"), tag("modalNo")) },
        Scene("result", steps = { click("Continue your game"); click("Resign"); act { rule.onNodeWithTag("modalYes").performClick() }; settle() }) { s -> MatchScreen(s) }
            .also { needs["result"] = listOf(txt("Play again"), txt("Try another move"), txt("Show a grown-up")) },
        Scene("playSetup", tab = Tab.PLAY) { s -> MatchScreen(s) }.also { needs["playSetup"] = listOf(txt("Continue your game")) },
        Scene("replaceDialog", screen = false, steps = { click("Play!") }) { s -> MatchScreen(s) }.also { needs["replaceDialog"] = listOf(tag("modalYes"), tag("modalNo")) },
        Scene("lessonWatch", tab = Tab.LEARN) { s -> LessonPlayer(s, s.content.lesson(watchLesson)!!, onExit = {}, reviewSteps = listOf(watchStep)) }.also { needs["lessonWatch"] = listOf(txt("Watch again"), txt("Next")) },
        Scene("detective", tab = Tab.PUZZLES) { s -> DetectivePlay(s) {} }.also { needs["detective"] = listOf(txt("Hint"), txt("Leave")) },
        Scene("gateWrong", screen = false, steps = { rule.onNodeWithContentDescription("Hold for 3 seconds").assertExists(); }) { s -> Box(Modifier.fillMaxSize().background(Kid.bg)) { GrownUpGate(why = "Add time so a game can start", onCancel = {}) {} } }
            .also { needs["gateWrong"] = listOf(tag("gateCancel")) },
        // N-16: the whole keypad (0, delete, OK) and Cancel are on screen after the hold, on every device and font (phone landscape was cut off)
        Scene("gateKeypad", screen = false) { s -> GateConfig.skipHold = true; Box(Modifier.fillMaxSize().background(Kid.bg)) { GrownUpGate(why = "Add time so a game can start", onCancel = {}) {} } }
            .also { needs["gateKeypad"] = listOf(tag("gateKey_0"), tag("gateKey_OK"), tag("gateKey_⌫"), tag("gateKey_1"), tag("gateKey_9"), tag("gateCancel"), tag("gateSum")) },
        // N-06: Play! is on screen without scrolling in the 2P setup (with the clock options open) and in the Computer setup
        Scene("twoSetup", tab = Tab.PLAY, steps = { click("vs a person"); click("With a clock") }) { s -> MatchScreen(s) }.also { needs["twoSetup"] = listOf(tag("playBtn2")) },
        Scene("aiSetupClock", tab = Tab.PLAY, steps = { click("With a clock") }) { s -> MatchScreen(s) }.also { needs["aiSetupClock"] = listOf(tag("playBtn")) },
    )

    private val watchLesson: String by lazy { TestContent.repo.path.first { l -> l.steps.any { it.type == "demo" && it.moves.isNotEmpty() } }.id }
    private val watchStep: Int by lazy { TestContent.repo.lesson(watchLesson)!!.steps.indexOfFirst { it.type == "demo" && it.moves.isNotEmpty() } }

    private fun inside(n: androidx.compose.ui.geometry.Rect, area: androidx.compose.ui.geometry.Rect) =
        n.width > 1f && n.height > 1f && n.left >= area.left - 1f && n.top >= area.top - 1f && n.right <= area.right + 1f && n.bottom <= area.bottom + 1f

    @org.junit.After fun resetGateSeam() { GateConfig.skipHold = false }
    private fun run(device: String, font: Float, only: Set<String>? = null) {
        val failures = ArrayList<String>()
        // N-06: Play! is pinned on landscape screens; a portrait screen scrolls to it (as the owner accepted), so those two scenes are landscape-only
        val landscape = device.startsWith("phoneL") || device.startsWith("tabL")
        val list = scenes().filter { (only == null || it.name in only) && (landscape || it.name !in setOf("twoSetup", "aiSetupClock")) }
        val states = list.map { mkState() }
        var idx by mutableIntStateOf(0)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, font), LocalReduceMotion provides true) {
                KidTheme { key(idx) { val sc = list[idx]; val s = states[idx]; if (sc.screen) Chrome(s, sc.tab) { sc.content(s) } else Box(Modifier.fillMaxSize().testTag("contentArea")) { sc.content(s) } } }
            }
        }
        for ((i, sc) in list.withIndex()) {
            rule.runOnIdle { idx = i }
            settle()
            runCatching { sc.steps() }.onFailure { failures.add("$device f$font ${sc.name}: setup step failed: ${it.message?.take(100)}") }
            val area = runCatching { rule.onNodeWithTag("contentArea").fetchSemanticsNode().boundsInRoot }.getOrNull() ?: rule.onRoot().fetchSemanticsNode().boundsInRoot
            for ((label, find) in needs[sc.name].orEmpty()) {
                val n = runCatching { find().fetchSemanticsNode() }.getOrNull()
                if (n == null) { failures.add("$device f$font ${sc.name}: '$label' is missing"); continue }
                val a = if (sc.screen) area else rule.onRoot().fetchSemanticsNode().boundsInRoot
                val full = androidx.compose.ui.geometry.Rect(n.positionInRoot, androidx.compose.ui.geometry.Size(n.size.width.toFloat(), n.size.height.toFloat()))   // not the clipped bounds: a half-cut button must fail
                val minH = 56f * rule.density.density - 1f   // a primary button is never squeezed below the 56 dp tap size (that is what clipped "Start" at font 1.3, Q-02)
                if (full.height < minH && label != "gateSum") failures.add("$device f$font ${sc.name}: '$label' is only ${full.height / rule.density.density} dp high")
                if (!inside(full, a)) failures.add("$device f$font ${sc.name}: '$label' $full not inside $a")
            }
        }
        if (failures.isNotEmpty()) fail("\n" + failures.joinToString("\n"))
    }

    private val tabL = "w1280dp-h800dp-land-xhdpi"; private val tabP = "w800dp-h1280dp-port-xhdpi"
    private val phP = "w411dp-h914dp-port-420dpi"; private val phL = "w914dp-h411dp-land-420dpi"
    @Test @Config(qualifiers = "w411dp-h914dp-port-420dpi", sdk = [35], application = android.app.Application::class) fun phoneP10() = run("phoneP", 1.0f)
    @Test @Config(qualifiers = "w411dp-h914dp-port-420dpi", sdk = [35], application = android.app.Application::class) fun phoneP13() = run("phoneP", 1.3f)
    @Test @Config(qualifiers = "w411dp-h914dp-port-420dpi", sdk = [35], application = android.app.Application::class) fun phoneP20() = run("phoneP", 2.0f)
    @Test @Config(qualifiers = "w411dp-h780dp-port-420dpi", sdk = [35], application = android.app.Application::class) fun phoneS10() = run("phoneS", 1.0f)
    @Test @Config(qualifiers = "w411dp-h780dp-port-420dpi", sdk = [35], application = android.app.Application::class) fun phoneS13() = run("phoneS", 1.3f)
    @Test @Config(qualifiers = "w411dp-h780dp-port-420dpi", sdk = [35], application = android.app.Application::class) fun phoneS20() = run("phoneS", 2.0f)
    @Test @Config(qualifiers = "w914dp-h411dp-land-420dpi", sdk = [35], application = android.app.Application::class) fun phoneL10() = run("phoneL", 1.0f)
    @Test @Config(qualifiers = "w914dp-h411dp-land-420dpi", sdk = [35], application = android.app.Application::class) fun phoneL13() = run("phoneL", 1.3f)
    @Test @Config(qualifiers = "w914dp-h411dp-land-420dpi", sdk = [35], application = android.app.Application::class) fun phoneL20() = run("phoneL", 2.0f)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi", sdk = [35], application = android.app.Application::class) fun tabL10() = run("tabL", 1.0f)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi", sdk = [35], application = android.app.Application::class) fun tabL13() = run("tabL", 1.3f)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi", sdk = [35], application = android.app.Application::class) fun tabL20() = run("tabL", 2.0f)
    @Test @Config(qualifiers = "w800dp-h1280dp-port-xhdpi", sdk = [35], application = android.app.Application::class) fun tabP10() = run("tabP", 1.0f)
    @Test @Config(qualifiers = "w800dp-h1280dp-port-xhdpi", sdk = [35], application = android.app.Application::class) fun tabP13() = run("tabP", 1.3f)
    @Test @Config(qualifiers = "w800dp-h1280dp-port-xhdpi", sdk = [35], application = android.app.Application::class) fun tabP20() = run("tabP", 2.0f)
    // N-16 / N-06 on the real-size phone window in landscape (411 dp minus the system bars = 363 dp high)
    private val gateScenes = setOf("gateWrong", "gateKeypad", "twoSetup", "aiSetupClock", "ai")
    @Test @Config(qualifiers = "w914dp-h363dp-land-420dpi", sdk = [35], application = android.app.Application::class) fun phoneLs10() = run("phoneLs", 1.0f, gateScenes)
    @Test @Config(qualifiers = "w914dp-h363dp-land-420dpi", sdk = [35], application = android.app.Application::class) fun phoneLs13() = run("phoneLs", 1.3f, gateScenes)
    @Test @Config(qualifiers = "w914dp-h363dp-land-420dpi", sdk = [35], application = android.app.Application::class) fun phoneLs20() = run("phoneLs", 2.0f, gateScenes)
}
