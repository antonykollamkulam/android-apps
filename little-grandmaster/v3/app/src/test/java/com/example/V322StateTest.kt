package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.chess.Move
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

/** 3.2.1 QA-round fixes (R-01, R-02, G-29, minors) that need an AppState or a screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-port-xhdpi", sdk = [35], application = android.app.Application::class)
class V322StateTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private fun state(configure: (Progress) -> Unit = {}): AppState {
        val kv = MemoryKeyValue()
        val p = Progress(); p.rollDay(Course.epochDay()); p.dailyLimitMinutes = 25; configure(p)
        kv.put("progress", p.toJson()); kv.put(Tour.SEEN_KEY, "1"); kv.put(AppState.KID_TOUR_KEY, "1")
        return AppState(ApplicationProvider.getApplicationContext(), TestContent.repo, kv, EngineService(null), null, null)
    }


    // ---------- R-02: the Daily card never dead-ends on an id that left the puzzle sets ----------
    @Test fun r02_removedIdStillResolvesViaMatePages() {
        val mate = TestContent.repo.matePages.flatMap { it.puzzles }.first { TestContent.repo.puzzleById[it.id] == null }
        val s = state { it.dailyIds.clear(); it.dailyIds.add(mate.id); it.dailyDay = Course.epochDay() }
        assertNotNull(PuzzleBook.dailyPuzzle(s, mate.id))
        assertEquals("a resolvable id is kept as it is", listOf(mate.id), s.progress.dailyIds.take(1))
    }
    @Test fun r02_unknownIdIsReplacedAndSaved() {
        val s = state { it.dailyDay = Course.epochDay(); it.dailyIds.clear(); it.dailyIds.addAll(listOf("zz-gone-1", "zz-gone-2", "zz-gone-3")); it.dailyDone.add("zz-gone-1") }
        // creating the state already repaired the list
        assertEquals(3, s.progress.dailyIds.size)
        assertTrue(s.progress.dailyIds.all { PuzzleBook.dailyPuzzle(s, it) != null })
        assertTrue("old done marks for ids that left are dropped", s.progress.dailyDone.none { it.startsWith("zz-") })
        // and ensureToday after a reload repairs + saves again
        s.progress.dailyIds[0] = "zz-gone-9"; val v = s.version
        s.ensureToday()
        assertTrue(s.progress.dailyIds.all { PuzzleBook.dailyPuzzle(s, it) != null }); assertTrue(s.version > v)
    }
    @Test fun r02_keepsTheValidOnesAndTheirDoneMarks() {
        val ok = TestContent.repo.puzzles.take(2).map { it.id }
        val s = state { it.dailyDay = Course.epochDay(); it.dailyIds.clear(); it.dailyIds.addAll(ok + "zz-gone"); it.dailyDone.add(ok[0]) }
        assertEquals(ok, s.progress.dailyIds.take(2)); assertEquals(3, s.progress.dailyIds.size)
        assertTrue(ok[0] in s.progress.dailyDone)
        assertTrue(s.progress.dailyIds[2] !in ok && PuzzleBook.dailyPuzzle(s, s.progress.dailyIds[2]) != null)
    }

    // ---------- R-01: a screen torn down late must not clear its successor's claim ----------
    @Test fun r01_lateTeardownOfTheOldScreenKeepsTheNewGameClaim() {
        val s = state()
        val old = Any(); val new = Any()
        s.claimGame(old, "ai", true)
        s.claimGame(new, "ai", true)       // the restored game's screen is set up first ...
        s.releaseGame(old, true)           // ... then the old one is disposed
        assertEquals("ai", s.activeGame); assertTrue(s.backOwned); assertTrue(s.hideTabs)
        s.releaseGame(new, true)
        assertNull(s.activeGame); assertFalse(s.backOwned); assertFalse(s.hideTabs)
    }
    @Test fun r01_secondRoundTripStillFindsTheGame() {
        val s = state()
        repeat(3) {   // game -> Grown-ups -> back, three times in a row
            val a = Any(); val b = Any()
            s.claimGame(a, "2p", true)
            s.returnToGame = s.activeGame
            assertEquals("2p", s.returnToGame)
            s.releaseGame(a, true)         // game screen leaves for Grown-ups
            s.claimGame(b, "2p", true)     // Play comes back with the game
            s.releaseGame(a, true)         // stale second dispose of the first screen
            assertEquals("2p", s.activeGame)
            s.releaseGame(b, true); s.returnToGame = null
        }
    }

    // ---------- minors ----------
    @Test fun gateLockoutSurvivesTheAppBeingClosed() {
        var now = 1_000_000L; GateLock.clock = { now }
        try {
            val kv = MemoryKeyValue(); GateLock.attach(kv); GateLock.reset()
            repeat(3) { GateLock.wrongAnswer() }
            assertTrue(GateLock.locked())
            GateLock.attach(MemoryKeyValue().also { it.map.putAll(kv.map) })   // "new process": state read back from disk
            assertTrue(GateLock.locked()); assertEquals(30, GateLock.secondsLeft())
            now += 31_000; GateLock.attach(MemoryKeyValue().also { it.map.putAll(kv.map) })
            assertFalse(GateLock.locked())
            // two wrong answers also carry over
            val kv2 = MemoryKeyValue(); GateLock.attach(kv2); GateLock.reset(); GateLock.wrongAnswer(); GateLock.wrongAnswer()
            GateLock.attach(MemoryKeyValue().also { it.map.putAll(kv2.map) })
            assertTrue("third wrong answer after a restart locks", GateLock.wrongAnswer())
            // a clock moved far back cannot make the wait longer than 5 minutes
            kv.put("gate_lock", "0,5,${now + 99_999_999L}"); GateLock.attach(kv)
            assertTrue(GateLock.secondsLeft() <= 300)
        } finally { GateLock.clock = { System.currentTimeMillis() }; GateLock.attach(MemoryKeyValue()); GateLock.reset() }
    }
    @Test fun knightTappingAKingIsExplainedNotSilent() {
        BoardColors.forceSquareSemantics = true
        val blocked = mutableListOf<Int>()
        try {
            // knight on f2; the helper kings stand on h1 and a8; the knight may not go to h1
            val pos = Position.fromFen("k7/8/8/8/8/8/5N2/7K w - - 0 1", requireKings = false)
            rule.setContent { KidTheme { Box(Modifier.size(320.dp)) {
                ChessBoard(pos, Modifier.fillMaxSize(), movable = { it == com.example.chess.Sq.parse("f2") },
                    moves = { s -> pos.legalMoves(s).filter { it.to != 7 && it.to != 56 } }, onBlockedTap = { blocked.add(it) })
            } } }
            val click = androidx.compose.ui.semantics.SemanticsActions.OnClick
            rule.onNode(hasContentDescription("f2", substring = true)).performSemanticsAction(click); rule.waitForIdle()
            rule.onNode(hasContentDescription("h1", substring = true)).performSemanticsAction(click); rule.waitForIdle()
            assertEquals(listOf(7), blocked)
        } finally { BoardColors.forceSquareSemantics = false }
        assertTrue(KNIGHT_KING_NOTICE.isNotBlank())
    }
    @Test fun twoPlayerShowsOneGrownUpsKeyAtATime() {
        val s = state()
        s.hideTabs = false
        rule.setContent { KidTheme { TwoPlayerGame(s, false, onExit = {}, onAgain = {}, baseSeconds = 0, increment = 0, resume = null) } }
        rule.waitForIdle()
        // DisposableEffect has set hideTabs = true, so the header key is the only one
        assertTrue(s.hideTabs)
        assertEquals(1, rule.onAllNodesWithTag("grownUpsKey").fetchSemanticsNodes().size)
    }
}
