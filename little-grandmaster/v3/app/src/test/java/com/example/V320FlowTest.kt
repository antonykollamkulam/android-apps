package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.chess.Move
import com.example.chess.Position
import com.example.chess.Sq
import com.example.data.MemoryKeyValue
import com.example.data.Progress
import com.example.data.TimeGate
import com.example.engine.EngineService
import com.example.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 3.2.0: the rules a parent and a child actually meet, walked through the real screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-port-xhdpi", sdk = [35], application = android.app.Application::class)
class V320FlowTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val content = TestContent.repo

    private fun state(configure: (Progress) -> Unit = {}): AppState {
        val kv = MemoryKeyValue()
        val p = Progress(); p.rollDay(com.example.data.Course.epochDay()); p.dailyLimitMinutes = 25; configure(p)
        kv.put("progress", p.toJson()); kv.put(Tour.SEEN_KEY, "1"); kv.put(AppState.KID_TOUR_KEY, "1")
        return AppState(ApplicationProvider.getApplicationContext(), content, kv, EngineService(null), null, null)
    }
    private fun boardTap(from: String, to: String, tag: String = "board") {
        val node = rule.onNodeWithTag(tag, useUnmergedTree = true)
        val size = node.fetchSemanticsNode().size
        val sq = size.width / 8f
        fun centre(s: String): androidx.compose.ui.geometry.Offset { val i = Sq.parse(s); return androidx.compose.ui.geometry.Offset((Sq.file(i) + 0.5f) * sq, (7 - Sq.rank(i) + 0.5f) * sq) }
        node.performTouchInput { click(centre(from)) }; rule.mainClock.advanceTimeBy(100); rule.waitForIdle()
        node.performTouchInput { click(centre(to)) }; rule.mainClock.advanceTimeBy(400); rule.waitForIdle()
    }

    // NEW-01: tapping a piece and then a legal square moves it (drag is not needed).
    @Test fun tapToMoveMovesThePiece() {
        rule.mainClock.autoAdvance = false
        var played: Move? = null
        rule.setContent { KidTheme { Box(Modifier.size(320.dp).testTag("board")) { ChessBoard(Position.fromFen(Position.START), Modifier.fillMaxSize(), onMove = { played = it }) } } }
        rule.mainClock.advanceTimeBy(300)
        boardTap("e2", "e4")
        assertEquals("e2e4", played?.uci())
    }
    @Test fun tappingAnIllegalSquareJustDeselects() {
        rule.mainClock.autoAdvance = false
        var played: Move? = null
        rule.setContent { KidTheme { Box(Modifier.size(320.dp).testTag("board")) { ChessBoard(Position.fromFen(Position.START), Modifier.fillMaxSize(), onMove = { played = it }) } } }
        rule.mainClock.advanceTimeBy(300)
        boardTap("e2", "e5")
        assertNull(played)
        boardTap("e2", "e4")                        // selection restarts cleanly
        assertEquals("e2e4", played?.uci())
    }

    private fun showTwoPlayer(s: AppState, seconds: Int = 0, onExit: () -> Unit = {}) {
        rule.mainClock.autoAdvance = false
        rule.setContent { KidTheme { TwoPlayerGame(s, flipEach = false, onExit = onExit, onAgain = {}, baseSeconds = seconds) } }
        rule.mainClock.advanceTimeBy(500); rule.waitForIdle()
    }
    private fun boardTag() = rule.onAllNodes(hasTestTag("twoPlayer"))

    // NEW-07: the clock waits for White's first move.
    @Test fun twoPlayerClockWaitsForTheFirstMove() {
        val s = state(); showTwoPlayer(s, 300)
        rule.mainClock.advanceTimeBy(4000); rule.waitForIdle()
        rule.onNodeWithContentDescription("White clock 5:00", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Clock starts with White's first move").assertIsDisplayed()
    }

    // NEW-05: hardware Back asks first, never leaves at once.
    @Test fun twoPlayerBackAsksBeforeLeaving() {
        val s = state(); var left = false; showTwoPlayer(s, 0) { left = true }
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.mainClock.advanceTimeBy(300); rule.waitForIdle()
        assertFalse("must not leave at once", left)
        rule.onNodeWithText("Leave this game?").assertIsDisplayed()
        rule.onNodeWithText("Stay").performClick(); rule.mainClock.advanceTimeBy(300); rule.waitForIdle()
        rule.onNodeWithText("Leave this game?").assertDoesNotExist()
        assertFalse(left)
    }

    // NEW-07 / H-3: the two switches are separate and a change takes effect at once.
    @Test fun twoPlayerSwitchesAreSeparate() {
        val s = state(); showTwoPlayer(s)
        assertTrue(s.progress.turnAnnounceOn && s.progress.commentary2On)
        rule.onNodeWithTag("commentSwitch").performClick(); rule.mainClock.advanceTimeBy(300); rule.waitForIdle()
        assertFalse(s.progress.commentary2On); assertTrue(s.progress.turnAnnounceOn)
        rule.onNodeWithTag("turnSwitch").performClick(); rule.mainClock.advanceTimeBy(300); rule.waitForIdle()
        assertFalse(s.progress.turnAnnounceOn)
        rule.onNodeWithText("Commentary: Off", substring = true, useUnmergedTree = true).assertExists()
    }

    // A game in progress is never blocked by time-up. The countdown keeps running as overtime.
    @Test fun gameInProgressIsNotStoppedWhenTimeRunsOut() {
        val s = state { it.secondsToday = 25 * 60 - 1 }
        showTwoPlayer(s)
        for (i in 0 until 3) { s.tick(); }
        assertTrue(TimeGate.isTimeUp(s.progress))
        rule.onAllNodes(hasTestTag("timeUpCard")).assertCountEquals(0)
        rule.onNodeWithText("White's turn", useUnmergedTree = true).assertIsDisplayed()
        assertTrue("overtime is counted", s.progress.overtimeSeconds > 0)
    }

    // Time-up gates only NEW starts; tabs and navigation stay free; the card offers a way out.
    @Test fun newGameAtTimeUpShowsTheCardAndAGrantStartsItAtOnce() {
        try { timeUpFlow() } finally { GateConfig.skipHold = false }
    }
    private fun timeUpFlow() {
        val s = state { it.secondsToday = 25 * 60 }
        rule.mainClock.autoAdvance = false
        rule.setContent { KidTheme { ChessSparksApp(s, Dest.MATCH, tickEnabled = false) } }
        rule.mainClock.advanceTimeBy(1500); rule.waitForIdle()
        rule.onNodeWithText("vs a person").performClick(); rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        rule.bringText("Play!")
        rule.onNodeWithTag("playBtn2").performClick(); rule.mainClock.advanceTimeBy(600); rule.waitForIdle()
        rule.onNodeWithTag("timeUpCard").assertIsDisplayed()
        rule.onNodeWithTag("askGrownUp").assertIsDisplayed()
        // The grown-up check: hold, then the sum.
        GateConfig.skipHold = true      // the 3-second hold itself is walked on the emulator; here we test everything after it
        rule.onNodeWithTag("askGrownUp").performClick(); rule.mainClock.advanceTimeBy(500); rule.waitForIdle()
        val q = rule.onAllNodes(hasText("What is", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
            .flatMap { n -> n.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }.map { it.text } }.first { it.startsWith("What is") }
        val m = Regex("""(\d+) × (\d+) − (\d+)""").find(q)!!.groupValues.drop(1).map { it.toInt() }
        val answer = (m[0] * m[1] - m[2]).toString()
        for (ch in answer) rule.onAllNodes(hasText(ch.toString()) and hasClickAction())[0].performClick()
        rule.onNodeWithText("OK").performClick(); rule.mainClock.advanceTimeBy(500); rule.waitForIdle()
        rule.onNodeWithTag("addTimeSheet", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("add10", useUnmergedTree = true).performScrollTo().performClick(); rule.mainClock.advanceTimeBy(1500); rule.waitForIdle()
        assertEquals(35 * 60, s.progress.dailyLimitSeconds)
        rule.onAllNodes(hasTestTag("timeUpCard")).assertCountEquals(0)
        rule.onNodeWithTag("twoPlayer").assertIsDisplayed()          // the waiting game started, no restart needed
    }

    @Test fun everyDayChoiceChangesTheDailyLimitNotJustToday() {
        val s = state { it.secondsToday = 25 * 60 }
        val before = s.progress.baseMinutes
        TimeGate.changeDaily(s.progress, 10); s.update { }
        assertEquals(before + 10, s.progress.baseMinutes)
        assertEquals(0, s.progress.extraMinutesToday)
        assertNull(TimeGate.blockFor(s.progress, TimeGate.Kind.GAME))
    }

    @Test fun tryStartIsTheSingleDoor() {
        val s = state { it.secondsToday = 25 * 60 }
        var started = false
        assertFalse(s.tryStart(TimeGate.Kind.GAME) { started = true })
        assertFalse(started); assertNotNull(s.startRequest)
        s.startRequest = null
        TimeGate.addToday(s.progress, 5)
        assertTrue(s.tryStart(TimeGate.Kind.GAME) { started = true }); assertTrue(started)
    }
}
