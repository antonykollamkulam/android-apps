package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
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

/** 3.2.1 QA round: UI-A..UI-G plus compact rail and 2-player clock, on real Compose screens (Robolectric, no emulator). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h914dp-port-420dpi", sdk = [35], application = android.app.Application::class)
class V3211FixesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun mkState(setup: (Progress) -> Unit = {}): AppState {
        val kv = MemoryKeyValue()
        val p = Progress(); p.rollDay(Course.epochDay()); p.dailyLimitMinutes = 25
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

    private fun layoutOf(text: String, merged: Boolean = false): TextLayoutResult {
        val n = rule.onAllNodesWithText(text, substring = true, useUnmergedTree = !merged).onFirst().fetchSemanticsNode()
        val out = ArrayList<TextLayoutResult>()
        n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
        return out.first()
    }

    /** No line of [text] ends in the middle of a word. */
    private fun noMidWordBreak(l: TextLayoutResult) {
        val t = l.layoutInput.text.text
        for (i in 0 until l.lineCount - 1) { val e = l.getLineEnd(i); assertTrue("word split at $e in '$t'", e >= t.length || t[e - 1] == ' ' || t[e] == ' ') }
        assertTrue("'$t' wider than its box: ${l.size} w=${l.layoutInput.constraints.maxWidth}", l.size.width <= l.layoutInput.constraints.maxWidth)
        for (i in 0 until l.lineCount) assertFalse("'$t' cut short with an ellipsis", l.isLineEllipsized(i))
    }

    // ---- UI-E: 2P switches, title and clocks at big fonts
    private fun twoPlayerAt(font: Float) {
        val s = mkState()
        show(font) { TwoPlayerGame(s, false, {}, {}, baseSeconds = 300) }
        rule.onNodeWithTag("turnSwitch").assertIsDisplayed().assertHeightIsAtLeast(56.dp)
        rule.onNodeWithTag("commentSwitch").assertIsDisplayed().assertHeightIsAtLeast(56.dp)
        noMidWordBreak(layoutOf("Commentary: On"))
        val title = layoutOf("Two players"); assertEquals(1, title.lineCount)
        // the clock digits stay on one line (a wrapped pill is taller than ~90 dp)
        val pillH = rule.onNodeWithContentDescription("White clock 5:00", substring = true).fetchSemanticsNode().boundsInRoot.height / rule.density.density
        assertTrue("clock pill $pillH dp tall (digits wrapped?)", pillH <= 90f)
        noMidWordBreak(layoutOf("5:00"))
    }
    @Test fun twoPlayerFont13() = twoPlayerAt(1.3f)
    @Test fun twoPlayerFont20() = twoPlayerAt(2.0f)
    @Test fun twoPlayerFont15Clock() = twoPlayerAt(1.5f)

    // ---- UI-A: the mascot never sits on the "Just the lesson" key
    private fun heroAt(font: Float) {
        val s = mkState()
        show(font) { HomeScreen(s, {}, {}, {}, {}, {}) }
        val key = rule.onNodeWithContentDescription("Just the lesson").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val mascot = rule.onAllNodesWithTag("heroMascot").fetchSemanticsNodes().firstOrNull()?.boundsInRoot
        if (mascot != null) assertFalse("mascot $mascot covers key $key", key.overlaps(mascot))
    }
    @Test fun heroKeyFont10() = heroAt(1.0f)
    @Test fun heroKeyFont13() = heroAt(1.3f)
    @Test fun heroKeyFont20() = heroAt(2.0f)

    // ---- UI-B / UI-D: "1 day", no split words in the Home stat cards and the Play opponent tiles
    @Test fun trophyStreakSingular() {
        val s = mkState { val t = Course.epochDay(); it.today = t; it.activeDays.clear(); it.activeDays.add(t) }
        show(1.0f) { Box(Modifier.size(800.dp, 3000.dp)) { TrophyRoomScreen(s) } }
        rule.onNodeWithText("1 day").assertExists()
        assertTrue(rule.onAllNodesWithText("1 days").fetchSemanticsNodes().isEmpty())
    }
    @Test fun trophyStreakPlural() {
        val s = mkState { val t = Course.epochDay(); it.today = t; it.activeDays.clear(); for (k in 0..2) it.activeDays.add(t - k) }
        show(1.0f) { Box(Modifier.size(800.dp, 3000.dp)) { TrophyRoomScreen(s) } }
        rule.onNodeWithText("3 days").assertExists()
    }
    @Test fun homeStatCardsFont20NoSplit() {
        val s = mkState { val t = Course.epochDay(); it.today = t; it.activeDays.add(t); it.activeDays.add(t - 1); it.puzzleStreak = 2 }
        show(2.0f) { HomeScreen(s, {}, {}, {}, {}, {}) }
        rule.onAllNodesWithText("in a row", useUnmergedTree = true).onFirst().assertExists()
        noMidWordBreak(layoutOf("in a row"))
    }
    @Test fun playTilesFont20NoSplit() {
        val s = mkState()
        show(2.0f) { MatchScreen(s) }
        noMidWordBreak(layoutOf("vs Computer"))
        noMidWordBreak(layoutOf("vs a person"))
    }

    // ---- UI-C: Close and the Grown-ups link stay on screen on a phone
    @Test fun addTimeSheetCloseVisible() {
        val s = mkState { it.secondsToday = 26 * 60 }
        val req = StartRequest(TimeGate.Kind.GAME, TimeGate.blockFor(s.progress, TimeGate.Kind.GAME, false) ?: TimeGate.Block(true, false, "Time is up"), {})
        show(1.0f) { Box(Modifier.fillMaxSize()) { AddTimeSheet(s, req) {} } }
        rule.onNodeWithTag("addTimeClose").assertIsDisplayed()
    }

    // ---- UI-F: empty game leaves nothing; Keep my old game resumes it; Start new replaces it
    private val savedJson = """{"id":"g1","kind":"ai","fen":"${Position.START}","uci":"e2e4 e7e5 g1f3 b8c6","kid":0,"rung":1,"wms":280000,"bms":290000,"base":300,"inc":3,"hints":3}"""
    @Test fun leavingAnEmptyGameSavesNothing() {
        val s = mkState(); var left = false
        show(1.0f) { BotMatch(s, Ladder.rung(1), 0, null, onLeave = { left = true }, onEnd = { _, _ -> }) }
        rule.onNodeWithText("Leave").performClick(); rule.waitForIdle()
        rule.onAllNodesWithText("Leave").onLast().performClick(); rule.waitForIdle()
        assertTrue(left); assertTrue(s.progress.openMatch.isBlank())
        assertNull(Checkpoints.ai(s.progress))
    }
    @Test fun leavingAGameWithMovesKeepsIt() {
        val s = mkState { it.openMatch = savedJson }; var left = false
        val saved = Checkpoints.ai(s.progress)!!
        show(1.0f) { BotMatch(s, Ladder.rung(1), 0, null, resume = saved, onLeave = { left = true }, onEnd = { _, _ -> }) }
        rule.onNodeWithText("Leave").performClick(); rule.waitForIdle()
        rule.onAllNodesWithText("Leave").onLast().performClick(); rule.waitForIdle()
        assertTrue(left); assertNotNull(Checkpoints.ai(s.progress)); assertEquals(4, Checkpoints.ai(s.progress)!!.uci.size)
    }
    @Test fun keepMyOldGameResumesIt() {
        val s = mkState { it.openMatch = savedJson }
        show(1.0f) { MatchScreen(s) }
        rule.onNodeWithTag("playBtn").performScrollTo().performClick(); rule.waitForIdle()
        rule.onNodeWithText("Start a new game?").assertExists()
        rule.onNodeWithText("Keep my old game").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Undo").assertExists()          // the game screen, with the old game's moves
        assertEquals(4, Checkpoints.ai(s.progress)!!.uci.size)
    }
    @Test fun startNewReplacesTheOldGame() {
        val s = mkState { it.openMatch = savedJson }
        show(1.0f) { MatchScreen(s) }
        rule.onNodeWithTag("playBtn").performScrollTo().performClick(); rule.waitForIdle()
        rule.onNodeWithText("Start new").performClick(); rule.waitForIdle()
        assertNull(Checkpoints.ai(s.progress))               // replaced; an empty new game is not saved
        rule.onNodeWithText("Undo").assertExists()
    }

    // ---- UI-G: the trophy toast waits for any real board
    @Test fun boardGuardCountsRealBoardsOnly() {
        val s = mkState()
        var showBoards by mutableStateOf(true)
        show(1.0f) { if (showBoards) Column { ChessBoard(Position.start(), Modifier.size(200.dp)); ChessBoard(Position.start(), Modifier.size(60.dp), interactive = false, animate = false) } }
        assertEquals(1, BoardGuard.boards); assertTrue(trophyToastHeld(s))
        rule.runOnIdle { showBoards = false }; rule.waitForIdle()
        assertEquals(0, BoardGuard.boards); assertFalse(trophyToastHeld(s))
        s.claimGame(Any(), "ai"); assertTrue(trophyToastHeld(s))
    }

    // ---- compact rail: names and time pill fit at big fonts
    @Test @Config(qualifiers = "w914dp-h411dp-land-420dpi", sdk = [35], application = android.app.Application::class)
    fun compactRailFont15() {
        val s = mkState()
        show(1.5f) { Row(Modifier.fillMaxSize()) { KidRail(Tab.PLAY, compact = true, target = { Modifier }, onTab = {}, state = s, onGrownUps = {}) } }
        val masters = layoutOf("Masters"); assertFalse("Masters ellipsized ${masters.size} w=${masters.layoutInput.constraints.maxWidth}", masters.isLineEllipsized(0)); assertTrue("Masters wider than rail ${masters.size}", masters.size.width <= masters.layoutInput.constraints.maxWidth)
        val pill = layoutOf("left"); assertTrue("pill text wider than box ${pill.size} w=${pill.layoutInput.constraints.maxWidth}", pill.size.width <= pill.layoutInput.constraints.maxWidth)
    }
}
