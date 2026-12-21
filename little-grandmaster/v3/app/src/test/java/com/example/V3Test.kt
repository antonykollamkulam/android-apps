package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertTextEquals
import androidx.test.core.app.ApplicationProvider
import com.example.audio.Phrases
import com.example.chess.Game
import com.example.chess.Move
import com.example.chess.Position
import com.example.data.Course
import com.example.data.MemoryKeyValue
import com.example.data.Progress
import com.example.engine.EngineService
import com.example.ui.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** v3.0: new lessons unlock every master game, no "coming soon", two-player rules, and v2.3 progress still loads. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-port-xhdpi", sdk = [35], application = android.app.Application::class)
class V3Test {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val c = TestContent.repo
    private val v2Units = listOf("p1u1", "p1u2", "p1u3", "p1u4", "p1u5", "p1u6", "p2u1")
    private val newUnits = listOf("p2u2", "p3u1", "p3u2", "p4u1", "p4u2", "p5u1")
    private fun state(kv: MemoryKeyValue) = AppState(ApplicationProvider.getApplicationContext(), c, kv, EngineService(null), null, null)

    @Test fun noComingSoonAndEveryIslandHasLessons() {
        for (ph in c.phases) {
            assertTrue("phase ${ph.id} coming soon", ph.comingSoon.isEmpty())
            assertTrue("phase ${ph.id} has no units", ph.units.isNotEmpty())
        }
        // additive: the v2 units keep their order at the front
        assertEquals(v2Units, c.phases.flatMap { it.units }.take(v2Units.size))
        assertEquals(newUnits, c.phases.flatMap { it.units }.drop(v2Units.size))
    }

    @Test fun normalPlayUnlocksAll165MasterGames() {
        val course = Course(c); val p = Progress()
        assertEquals(165, c.gmGames.size)
        val start = c.gmGames.count { it.phase <= course.currentPhase(p) }
        assertTrue("some games start locked", start < c.gmGames.size)
        for (l in c.path) {
            assertTrue("${l.id} should be reachable", course.lessonUnlocked(p, l))
            if (l.isMastery) p.masteryPassed += l.unit else p.lessonStars[l.id] = 3
            // Polgar/Steps page units pass through their mate pages, not a castle test
            if (c.unit(l.unit).pages != null && l.id == c.unit(l.unit).lessons.last()) p.masteryPassed += l.unit
        }
        assertNull(course.nextLesson(p))
        assertEquals(5, course.currentPhase(p))
        assertTrue(c.gmGames.all { it.phase <= course.currentPhase(p) })
    }

    @Test fun newLessonsAreValidChess() {
        val ids = newUnits.flatMap { c.unit(it).lessons }
        assertEquals(27, ids.size)
        for (id in ids) {
            val l = c.lesson(id)!!
            assertTrue(l.steps.isNotEmpty()); assertTrue(l.teaches.isNotEmpty())
            for ((i, s) in l.steps.withIndex()) {
                val w = "$id#$i"
                val pos = s.fen?.let { Position.fromFen(it) }
                if (s.type == "move") {
                    assertNotNull(w, pos); assertTrue("$w accept", s.accept.isNotEmpty())
                    val legal = pos!!.legalMoves().map { it.uci() }
                    for (a in s.accept) assertTrue("$w $a illegal", a in legal)
                }
                if (s.type == "playout") { assertNotNull(w, pos); assertTrue(w, pos!!.legalMoves().isNotEmpty()) }
            }
            // every unit ends with its castle test
        }
        for (u in newUnits) assertTrue(c.lesson(c.unit(u).lessons.last())!!.isMastery)
    }

    @Test fun everyNewLessonLinksToAMasterGame() {
        val missing = newUnits.flatMap { c.unit(it).lessons }.map { c.lesson(it)!! }.filter { l ->
            val tags = GmLinks.tagsFor(l)
            tags.isEmpty() || c.gmGames.none { it.pgn != null && GmLinks.score(it, tags) > 0 }
        }
        assertEquals("lessons with no master game: ${missing.map { it.id }}", emptyList<String>(), missing.map { it.id })
    }

    @Test fun v23ProgressStillLoads() {
        val raw = javaClass.classLoader!!.getResource("v23_progress.json").readText()
        val kv = MemoryKeyValue(); kv.put("progress", raw); kv.put(Tour.SEEN_KEY, "1")
        val s = state(kv)
        val p = s.progress
        assertEquals(131, p.totalStars); assertEquals(6, p.masteryPassed.size); assertEquals(3, p.ladderLevel); assertEquals(14, p.gamesPlayed)
        assertEquals(4, p.puzzleStreak); assertEquals(2, p.challengeStars["ch-back-rank"]); assertTrue(s.tourSeen)
        assertFalse(s.kidTourSeen); assertFalse(s.darkMode)
        // the child carries on in Island 2 exactly where v2.3 left off
        assertEquals("p2u1", s.course.nextLesson(p)!!.unit)
        // saving under v3 keeps every v2.3 value
        s.save()
        val before = JSONObject(raw); val after = JSONObject(kv.get("progress")!!)
        // (the per-day counters start a fresh day on load, exactly as in v2.3: Progress.rollDay is unchanged)
        val perDay = setOf("today", "secondsToday", "lessonsToday", "extraMinutesToday", "breakUntilSecond", "sessionsToday", "sessionBlock", "dailyDay", "dailyIds", "dailyDone")
        for (k in before.keys()) if (k !in perDay) assertEquals("key $k", canon(before.get(k)), canon(after.get(k)))
        assertTrue(before.keys().asSequence().all { after.has(it) })
        // and the v3 screens render with it
        rule.setContent { KidTheme { ChessSparksApp(s, null, tickEnabled = false) } }
        rule.waitForIdle()
    }

    @Test fun twoPlayerRules() {
        val g = Game(Position.START)
        for (m in listOf("f2f3", "e7e5", "g2g4")) { assertNull(TwoPlayer.ended(g)); assertTrue(g.play(Move.parseUci(m))) }
        assertEquals("Black's turn", TwoPlayer.turnLabel(g.position.turn))
        g.play(Move.parseUci("d8h4"))
        val e = TwoPlayer.ended(g)!!
        assertEquals(1, e.winner); assertEquals("Black wins!", TwoPlayer.title(e)); assertEquals(Endings.reason(com.example.chess.Outcome.CHECKMATE), TwoPlayer.phrase(e))
        val st = Game("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1")
        val draw = TwoPlayer.ended(st)!!
        assertEquals(-1, draw.winner)
        assertEquals(Endings.short(com.example.chess.Outcome.STALEMATE), draw.why)
        assertEquals(Endings.reason(com.example.chess.Outcome.STALEMATE), draw.explain)
        assertEquals(0, TwoPlayer.resigned(1).winner); assertEquals(Phrases.blackResigned, TwoPlayer.phrase(TwoPlayer.resigned(1)))
        assertEquals(Endings.agreed, TwoPlayer.phrase(TwoPlayer.agreed))
        assertFalse(TwoPlayer.flipped(0, true, false)); assertTrue(TwoPlayer.flipped(1, true, false)); assertFalse(TwoPlayer.flipped(1, false, false)); assertTrue(TwoPlayer.flipped(0, false, true))
        assertTrue(Phrases.all().containsAll(listOf(Phrases.whiteTurn, Phrases.blackTurn, Phrases.twoPlayerStart)))
    }

    @Test fun twoPlayerScreenNoEngineAndConfirms() {
        val s = state(MemoryKeyValue().also { it.put(Tour.SEEN_KEY, "1") })
        rule.mainClock.autoAdvance = false
        rule.setContent { KidTheme { Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Kid.bg, Kid.bg2)))) { TwoPlayerGame(s, flipEach = true, onExit = {}, onAgain = {}) } } }
        rule.mainClock.advanceTimeBy(3000); rule.waitForIdle()
        // nobody moved, and no computer move was made
        rule.onNodeWithTag("turnLabel", useUnmergedTree = true).assertTextEquals("White's turn")
        // Undo with no moves does nothing; Resign asks first
        rule.onNodeWithText("Controls").performClick(); rule.mainClock.advanceTimeBy(300)
        rule.onNodeWithText("Undo").performClick(); rule.mainClock.advanceTimeBy(400); rule.onNodeWithTag("confirm").assertDoesNotExist()
        rule.onNodeWithText("Resign").performClick(); rule.mainClock.advanceTimeBy(400)
        rule.onNodeWithText("Does White want to give up?").assertIsDisplayed()
        rule.onNodeWithText("No").performClick(); rule.mainClock.advanceTimeBy(400); rule.onNodeWithTag("confirm").assertDoesNotExist()
        rule.onNodeWithText("Draw").performClick(); rule.mainClock.advanceTimeBy(400)
        rule.onNodeWithText("Yes, it's a draw").performClick(); rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        rule.onNodeWithText("It's a draw!").assertIsDisplayed()
    }

    @Test fun matchOffersVsAPerson() {
        val s = state(MemoryKeyValue().also { it.put(Tour.SEEN_KEY, "1"); it.put(AppState.KID_TOUR_KEY, "1") })
        rule.mainClock.autoAdvance = false
        rule.setContent { KidTheme { ChessSparksApp(s, Dest.MATCH, tickEnabled = false) } }
        rule.mainClock.advanceTimeBy(1500); rule.waitForIdle()
        rule.onNodeWithText("vs a person").performClick(); rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        rule.onNodeWithText("Turn the board each move").assertIsDisplayed()
        rule.onNodeWithText("Play!").performClick(); rule.mainClock.advanceTimeBy(1500); rule.waitForIdle()
        rule.onNodeWithTag("twoPlayer").assertIsDisplayed()
        rule.onNodeWithTag("turnLabel", useUnmergedTree = true).assertTextEquals("White's turn")
    }

    @Test fun noScreenSaysComingSoon() {
        val s = state(MemoryKeyValue().also { it.put(Tour.SEEN_KEY, "1"); it.put(AppState.KID_TOUR_KEY, "1") })
        rule.mainClock.autoAdvance = false
        rule.setContent { KidTheme { ChessSparksApp(s, Dest.LEARN, tickEnabled = false) } }
        rule.mainClock.advanceTimeBy(1500); rule.waitForIdle()
        rule.onNodeWithText("Coming soon", substring = true, ignoreCase = true).assertDoesNotExist()
    }

    /** Order-insensitive JSON text, so a re-saved map with the same entries compares equal. */
    private fun canon(v: Any?): String = when (v) {
        is JSONObject -> v.keys().asSequence().sorted().joinToString(",", "{", "}") { "\"$it\":" + canon(v.get(it)) }
        is org.json.JSONArray -> (0 until v.length()).map { canon(v.get(it)) }.sorted().joinToString(",", "[", "]")
        else -> v.toString()
    }
}
