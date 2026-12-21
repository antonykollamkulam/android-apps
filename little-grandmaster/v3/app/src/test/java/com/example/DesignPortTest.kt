package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.chess.Position
import com.example.data.*
import com.example.engine.EngineService
import com.example.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 3.2.2 design port: board-dominant layout, Home A (fixed cards), Learn island row, tablet nav by tab. Real Compose, no emulator. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h914dp-port-420dpi", sdk = [35], application = android.app.Application::class)
class DesignPortTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun mkState(game: Boolean = false, setup: (Progress) -> Unit = {}): AppState {
        val kv = MemoryKeyValue()
        val p = Progress(); p.rollDay(Course.epochDay()); p.dailyLimitMinutes = 25
        val today = Course.epochDay()
        p.lessonStars["p1-knight1"] = 3; p.activeDays.add(today); p.dailyDay = today; p.dailyIds.addAll(listOf("d1", "d2", "d3"))
        if (game) p.openMatch = """{"id":"g1","kind":"ai","fen":"${Position.START}","uci":"e2e4 e7e5 g1f3 b8c6","kid":0,"rung":1,"wms":280000,"bms":290000,"base":300,"inc":3,"hints":3}"""
        setup(p)
        kv.put("progress", p.toJson()); kv.put(Tour.SEEN_KEY, "1"); kv.put(AppState.KID_TOUR_KEY, "1")
        return AppState(ApplicationProvider.getApplicationContext(), TestContent.repo, kv, EngineService(null), null, null)
    }
    private fun show(font: Float, content: @Composable () -> Unit) {
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, font), LocalReduceMotion provides true) { KidTheme { content() } }
        }
        rule.waitForIdle()
    }
    private fun boardPct(font: Float, railDp: Int): Double {
        show(font) { Row(Modifier.fillMaxSize()) { Spacer(Modifier.width(railDp.dp)); Box(Modifier.weight(1f).fillMaxHeight()) {
            BoardLayout(board = { m -> ChessBoard(Position.start(), m, interactive = false) }, panel = { androidx.compose.material3.Text("panel") }) } } }
        val b = rule.onNodeWithTag("designBoard").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        return 100.0 * b.width * b.height / (root.width * root.height)
    }

    // ---- board-dominant layout: the share of the screen the board gets
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun boardTabletLandscape() { val p = boardPct(1.0f, 96); assertTrue("tablet landscape board $p%", p >= 55.0) }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun boardTabletLandscapeFont13() { val p = boardPct(1.3f, 96); assertTrue("tablet landscape f1.3 board $p%", p >= 55.0) }
    @Test @Config(qualifiers = "w800dp-h1280dp-port-xhdpi") fun boardTabletPortrait() { val p = boardPct(1.0f, 0); assertTrue("tablet portrait board $p%", p >= 50.0) }
    @Test fun boardPhonePortrait() { val p = boardPct(1.0f, 0); assertTrue("phone portrait board $p%", p >= 38.0) }
    @Test @Config(qualifiers = "w914dp-h411dp-land-420dpi") fun boardPhoneLandscape() { val p = boardPct(1.0f, 96); assertTrue("phone landscape board $p%", p >= 30.0) }

    // ---- every board screen uses it (Detective included): board, Hint, Next, Leave all on screen
    @Test fun detectiveUsesBoardLayout() {
        val s = mkState()
        show(1.3f) { DetectivePlay(s) {} }
        rule.onNodeWithTag("designBoard").assertIsDisplayed()
        rule.onNodeWithText("Hint").assertIsDisplayed(); rule.onNodeWithText("Leave").assertIsDisplayed()
    }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun aiMatchPanelOnTablet() {
        val s = mkState()
        show(1.0f) { BotMatch(s, com.example.engine.Ladder.rung(2), 0, null, baseSeconds = 300, increment = 3, onLeave = {}, onEnd = { _, _ -> }) }
        rule.onNodeWithTag("designBoard").assertIsDisplayed()
        for (t in listOf("Undo", "Leave", "Resign")) rule.onNodeWithText(t, substring = true).assertIsDisplayed().assertHeightIsAtLeast(56.dp)
    }

    // ---- nav by tab
    @Test fun navModeByTab() {
        assertEquals(NavMode.BAR, navModeFor(411.dp, 800.dp, true))
        assertEquals(NavMode.RAIL, navModeFor(1280.dp, 800.dp, false))
        assertEquals(NavMode.RAIL_COMPACT, navModeFor(1280.dp, 800.dp, true))
        assertEquals(NavMode.BAR, navModeFor(800.dp, 1280.dp, true))
        assertEquals(NavMode.RAIL, navModeFor(800.dp, 1280.dp, false))
        assertEquals(NavMode.RAIL_COMPACT, navModeFor(914.dp, 411.dp, false))
    }

    // ---- Home A: fits without scrolling, every key works
    private fun homeFits(font: Float, trophies: String = "Trophies") {
        val s = mkState(game = true)
        show(font) { HomeScreen(s, {}, {}, {}, {}, {}) }
        for (t in listOf("Start", "Daily puzzles", trophies)) rule.onAllNodesWithText(t, substring = true).onFirst().assertIsDisplayed()
        rule.onNodeWithContentDescription("Just the lesson").assertIsDisplayed()
        rule.onNodeWithTag("continueCard").assertIsDisplayed()
    }
    @Test fun homeFitsPhone10() = homeFits(1.0f)
    @Test fun homeFitsPhone13() = homeFits(1.3f)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun homeFitsTabletLandscape10() = homeFits(1.0f)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun homeFitsTabletLandscape13() = homeFits(1.3f)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun homeFitsTabletLandscape20() = homeFits(2.0f)
    @Test @Config(qualifiers = "w800dp-h1280dp-port-xhdpi") fun homeFitsTabletPortrait13() = homeFits(1.3f)
    @Test @Config(qualifiers = "w914dp-h411dp-land-420dpi") fun homeFitsPhoneLandscape10() = homeFits(1.0f, trophies = "trophies")   // phone landscape: trophies are a chip in the top row
    @Test fun homePhoneFont20ScrollsButKeepsEverything() {
        val s = mkState(game = true)
        show(2.0f) { HomeScreen(s, {}, {}, {}, {}, {}) }
        for (t in listOf("Start", "Daily puzzles", "Trophies")) rule.onAllNodesWithText(t, substring = true).onFirst().assertExists()
        rule.onNodeWithContentDescription("Just the lesson").assertExists()
    }
    @Test fun homeKeysAreWired() {
        val s = mkState(game = true)
        val calls = ArrayList<String>()
        show(1.0f) { HomeScreen(s, { calls += "start" }, { calls += "lesson" }, { calls += "puzzles" }, { calls += "trophies" }, { calls += "parents" }, onContinue = { calls += "continue:$it" }) }
        rule.onNodeWithText("Start").performClick()
        rule.onNodeWithContentDescription("Just the lesson").performClick()
        rule.onNodeWithText("Daily puzzles").performClick()
        rule.onNodeWithTag("continueCard").performClick()
        rule.onNodeWithText("Trophies").performClick()
        assertEquals(listOf("start", "lesson", "puzzles", "continue:ai", "trophies"), calls)
    }
    private fun mascotClear(f: Float) {
        val s = mkState()
        show(f) { HomeScreen(s, {}, {}, {}, {}, {}) }
        val key = rule.onNodeWithContentDescription("Just the lesson").fetchSemanticsNode().boundsInRoot
        val m = rule.onAllNodesWithTag("heroMascot").fetchSemanticsNodes().firstOrNull()?.boundsInRoot
        if (m != null) assertFalse("mascot covers the key at font $f", key.overlaps(m))
    }
    @Test fun homeMascotNeverOnKeys10() = mascotClear(1.0f)
    @Test fun homeMascotNeverOnKeys13() = mascotClear(1.3f)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun homeMascotNeverOnKeysTablet() = mascotClear(1.0f)

    // ---- Learn island row (tablet landscape only)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun learnIslandStonesWork() {
        val s = mkState()
        var opened: Pair<String, Boolean>? = null
        show(1.0f) { LearnScreen(s, onOpen = { l, t -> opened = l.id to t }) }
        rule.onAllNodesWithContentDescription(", start here", substring = true).onFirst().assertIsDisplayed().performClick()
        assertNotNull("current stone opens its lesson", opened); assertFalse(opened!!.second)
        s.toast = null
        rule.onAllNodesWithContentDescription(", locked", substring = true).onFirst().performClick()
        assertNotNull("a locked stone explains itself", s.toast)
    }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun learnIslandStripPicksIsland() {
        val s = mkState()
        show(1.0f) { LearnScreen(s, onOpen = { _, _ -> }) }
        rule.onNodeWithText("Openings").performClick()
        rule.onNodeWithText("Island 2").assertExists()
    }
    @Test fun learnPhoneKeepsVerticalPath() {
        val s = mkState()
        show(1.0f) { LearnScreen(s, onOpen = { _, _ -> }) }
        rule.onAllNodesWithContentDescription(", start here", substring = true).onFirst().assertExists()
    }

    // ---- the compact rail keeps the time pill and the Grown-ups key on screen on a short phone at big fonts
    private fun railKeys(font: Float) {
        val s = mkState()
        show(font) { Box(Modifier.fillMaxSize()) { KidRail(Tab.PLAY, compact = true, target = { Modifier }, onTab = {}, state = s, onGrownUps = {}) } }
        rule.onNodeWithContentDescription("Grown-ups").assertIsDisplayed()
        rule.onAllNodesWithText("min left", substring = true).onFirst().assertIsDisplayed()
    }
    @Test @Config(qualifiers = "w914dp-h411dp-land-420dpi") fun railKeysPinnedFont13() = railKeys(1.3f)
    @Test @Config(qualifiers = "w914dp-h411dp-land-420dpi") fun railKeysPinnedFont20() = railKeys(2.0f)
}
