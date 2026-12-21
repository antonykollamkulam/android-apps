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

/** 3.2.1 fixes that need an AppState or a screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-port-xhdpi", sdk = [35], application = android.app.Application::class)
class V321StateTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private fun state(configure: (Progress) -> Unit = {}): AppState {
        val kv = MemoryKeyValue()
        val p = Progress(); p.rollDay(Course.epochDay()); p.dailyLimitMinutes = 25; configure(p)
        kv.put("progress", p.toJson()); kv.put(Tour.SEEN_KEY, "1"); kv.put(AppState.KID_TOUR_KEY, "1")
        return AppState(ApplicationProvider.getApplicationContext(), TestContent.repo, kv, EngineService(null), null, null)
    }

    @Test fun a03_ensureTodayBuildsTodaysPuzzlesAndTellsTheScreens() {
        val s = state { it.dailyDay = 5; it.dailyIds.clear(); it.dailyIds.add("stale") }
        // the state builds today's list on creation, so the first Puzzles open is never stale
        assertEquals(Course.epochDay(), s.progress.dailyDay)
        assertTrue(s.progress.dailyIds.isNotEmpty() && "stale" !in s.progress.dailyIds)
        s.progress.dailyDay = 7; s.progress.dailyIds.clear()
        val v = s.version
        s.ensureToday()
        assertEquals(Course.epochDay(), s.progress.dailyDay); assertTrue(s.version > v)
    }
    @Test fun a16_oneSecondVisitIsNotAnActiveDay() {
        val s = state()
        s.progress.activeDays.clear()
        s.tick()
        assertTrue("one second of screen time is not a day of practice", s.progress.activeDays.isEmpty())
        repeat(59) { s.tick() }
        assertEquals(setOf(s.progress.today), s.progress.activeDays.toSet())
    }
    @Test fun a16_aFinishedPuzzleIsRealActivity() {
        val s = state(); s.progress.activeDays.clear()
        s.progress.attemptsByDay[s.progress.today] = 1
        s.tick()
        assertTrue(s.progress.today in s.progress.activeDays)
    }
    @Test fun a14_testedOutLessonOpensDetective() {
        val lesson = TestContent.repo.lessons.first { it.id == "p1-knight1" }
        val s = state { it.testedOut.add(lesson.unit) }
        assertTrue("no star, but the lesson counts as done", s.progress.lessonStars["p1-knight1"] == null)
        assertTrue(detectiveOpen(s).any { it.needsLesson == "p1-knight1" })
        assertTrue(detectiveOpen(state()).isEmpty())
    }
    @Test fun a09_brainGameResultsAreSavedAndOnlyImprove() {
        val s = state(); s.progress.activeDays.clear()
        BrainGames.saveResult(s, "knight", 2); BrainGames.saveResult(s, "knight", 1)
        assertEquals(2, s.progress.brainBest["knight"])
        assertTrue(s.progress.today in s.progress.activeDays)
        val back = Progress.fromJson(s.progress.toJson())
        assertEquals(2, back.brainBest["knight"])
    }
    @Test fun d05_adultPlayIsObservable() {
        val s = state(); val seen = ArrayList<Boolean>()
        rule.setContent { Text(if (s.adultPlay) "adult" else "child") }
        rule.onNodeWithText("child").assertExists()
        s.adultPlay = true; rule.waitForIdle()
        rule.onNodeWithText("adult").assertExists()
    }

    // ---------- D-08: what is behind a modal is hidden from screen readers ----------
    @Test fun d08_contentBehindAModalIsHidden() {
        var modal by androidx.compose.runtime.mutableStateOf(false)
        rule.setContent { Box { Box(Modifier.hiddenFromReaders(modal)) { Text("behind") }; if (modal) Text("front") } }
        rule.onNodeWithText("behind").assertExists()
        modal = true; rule.waitForIdle()
        rule.onNodeWithText("behind").assertDoesNotExist(); rule.onNodeWithText("front").assertExists()
    }

    // ---------- G-36: every square is reachable and usable with a screen reader ----------
    @Test fun g36_boardSquaresCanBeActivatedWithoutTouch() {
        BoardColors.forceSquareSemantics = true
        var played: Move? = null
        try {
            rule.setContent { KidTheme { Box(Modifier.size(320.dp)) { ChessBoard(Position.fromFen(Position.START), Modifier.fillMaxSize(), onMove = { played = it }) } } }
            rule.onNodeWithContentDescription("e2, white pawn").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            rule.waitForIdle()
            rule.onNodeWithContentDescription("e4, empty, you can move here").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            rule.waitForIdle()
            assertEquals("e2e4", played?.uci())
        } finally { BoardColors.forceSquareSemantics = false }
    }

    // ---------- A-10 / NEW-09: a session of skips is not a finished session ----------
    @Test fun a10_skippingEveryStepAwardsNothing() {
        val s = state()
        rule.setContent { KidTheme { SessionRunner(s) { } } }
        rule.waitForIdle()
        var guard = 0
        while (guard++ < 10 && rule.onAllNodesWithText("Skip").fetchSemanticsNodes().isNotEmpty()) { rule.onNodeWithText("Skip").performClick(); rule.waitForIdle() }
        rule.onNodeWithText("Nothing was done this time", substring = true).assertExists()
        assertEquals(0, s.progress.sessionsToday)
    }
}
