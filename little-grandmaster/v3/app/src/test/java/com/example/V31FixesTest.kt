package com.example

import com.example.data.Course
import com.example.data.Progress
import com.example.data.Totals
import com.example.ui.PageBook
import com.example.ui.PuzzleBook
import com.example.ui.PuzzleTask
import com.example.ui.PuzzleUnlocks
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)

/**
 * v3.1 F1–F3. Fixtures are written for the tests. They are not copies of a phone save.
 */
class V31FixesTest {
    private val content = TestContent.repo
    private val course = Course(content)

    @Test fun sharedTotalsAgreeAndDoNotHideAZeroCounterWhenLessonsExist() {
        val p = Progress()
        p.lessonStars["p1-board"] = 3
        p.lessonStars["p1-pawn1"] = 2
        p.totalStars = 0
        p.puzzleSolved.add("a"); p.puzzleSolved.add("b")
        p.gmDone["GM001"] = 3
        p.gmDone["missing-old-game"] = 1
        p.trophies["first-lesson"] = 1
        p.masteryPassed.add("p1u1")
        assertEquals(5, Totals.stars(p))
        assertEquals(2, Totals.puzzlesSolved(p))
        assertEquals(2, Totals.gmDone(p))
        assertEquals(1, Totals.trophiesEarned(p))
        assertEquals(1, Totals.unitsMastered(p))
        assertTrue(Totals.lessonsTotal(content) >= 65)
        assertTrue(Totals.lessonsDone(content, course, p) >= 1)
        // The saved counter is what every screen shows once it has been written.
        p.totalStars = 96
        assertEquals(96, Totals.stars(p))
        assertEquals(0, Progress.fromJson(p.toJson()).let { it.totalStars - 96 })
    }

    @Test fun v23AndV30FixturesKeepTheirFields() {
        for (name in listOf("v23_progress.json", "v30_progress.json")) {
            val raw = javaClass.classLoader!!.getResource(name)!!.readText()
            val before = JSONObject(raw)
            val p = Progress.fromJson(raw)
            if (name.startsWith("v23")) {
                assertEquals(131, p.totalStars)
                assertEquals(6, p.masteryPassed.size)
                assertEquals(3, p.ladderLevel)
                assertEquals(14, p.gamesPlayed)
                assertEquals(4, p.puzzleStreak)
                assertEquals(2, p.challengeStars["ch-back-rank"])
            } else {
                assertEquals(96, p.totalStars)
                assertEquals(5, p.puzzleSolved.size)
                assertEquals(880, p.puzzleRating)
                assertEquals(2, p.gmDone.size)
                assertEquals(4, p.gmDone["GM001"])
                assertEquals(2, p.trophies.size)
                assertEquals(20300L, p.trophies["first-lesson"])
                assertEquals(7, p.bestPuzzleStreak)
                assertEquals(96, Totals.stars(p))
                assertEquals(5, Totals.puzzlesSolved(p))
                assertEquals(2, Totals.gmDone(p))
                assertEquals(2, Totals.trophiesEarned(p))
            }
            PuzzleUnlocks.migrate(course, p)
            val again = Progress.fromJson(p.toJson())
            PuzzleUnlocks.migrate(course, again)
            assertEquals(p.puzzleThemesKept, again.puzzleThemesKept)
            assertTrue(again.puzzleThemesKeptReady)
            val after = JSONObject(p.toJson())
            val skip = setOf("puzzleThemesKept", "puzzleThemesKeptReady", "note")
            for (k in before.keys()) if (k !in skip) assertEquals(name + " " + k, canon(before.get(k)), canon(after.get(k)))
        }
    }

    @Test fun freshSaveDoesNotUnlockThemesWhoseLessonIsMissingOrNotDone() {
        val fresh = Progress()
        PuzzleUnlocks.migrate(course, fresh)
        assertTrue(fresh.puzzleThemesKept.isEmpty())
        fresh.masteryPassed.add("p1u3")
        content.unit("p1u3").lessons.forEach { fresh.lessonStars[it] = 3 }
        fresh.masteryPassed.add("p2u1")
        content.unit("p2u1").lessons.forEach { fresh.lessonStars[it] = 3 }
        PuzzleUnlocks.migrate(course, fresh) // already ready: must not grant new legacy opens
        val state = app(fresh)
        fun open(key: String) = PuzzleBook.unlocked(state, PuzzleBook.themes.first { it.key == key })
        assertFalse(open("fork"))
        assertFalse(open("pin"))
        assertFalse(open("skewer"))
        assertFalse(open("discoveredAttack"))
        assertFalse(open("doubleCheck"))
        assertFalse(open("deflection"))
        assertFalse(open("attraction"))
        assertFalse(open("capturingDefender"))
        assertFalse(open("backRankMate"))
        assertFalse(open("smotheredMate"))
        assertFalse(open("arabianMate"))
        assertFalse(open("anastasiaMate"))
        assertFalse(open("bodenMate"))
        assertFalse(open("endgame"))
        assertTrue(open("opening")) // p2-develop is in the lessons just marked done
        for (t in PuzzleBook.themes) {
            val gate = t.unlockLesson ?: continue
            if (gate == PuzzleBook.NOT_YET) {
                assertEquals("Not open yet", PuzzleBook.lockLine(state, t))
                continue
            }
            if (gate.startsWith("unit:")) assertNotNull(content.units.firstOrNull { it.id == gate.removePrefix("unit:") })
            else assertNotNull("dangling " + gate, content.lesson(gate))
        }
        state.progress.lessonStars["p3-fork"] = 2
        assertTrue(open("fork"))
        state.progress.masteryPassed.add("p4u1")
        assertTrue(open("endgame"))
    }

    @Test fun legacySaveKeepsThemesItAlreadyHad() {
        val raw = javaClass.classLoader!!.getResource("v30_progress.json")!!.readText()
        val p = Progress.fromJson(raw)
        PuzzleUnlocks.migrate(course, p)
        assertTrue(p.puzzleThemesKept.contains("fork"))
        assertTrue(p.puzzleThemesKept.contains("backRankMate"))
        assertTrue(p.puzzleThemesKept.contains("endgame"))
        assertTrue(p.puzzleThemesKept.contains("opening"))
        assertFalse(p.puzzleThemesKept.contains("pin"))
        val kept = p.puzzleThemesKept.toSet()
        val reloaded = Progress.fromJson(p.toJson())
        PuzzleUnlocks.migrate(course, reloaded)
        reloaded.masteryPassed.add("p2u1")
        PuzzleUnlocks.migrate(course, reloaded)
        assertEquals(kept, reloaded.puzzleThemesKept)
        val state = app(reloaded)
        assertTrue(PuzzleBook.unlocked(state, PuzzleBook.themes.first { it.key == "fork" }))
        assertFalse(PuzzleBook.unlocked(state, PuzzleBook.themes.first { it.key == "deflection" }))
    }

    @Test fun matePageGateIsUnchanged() {
        assertEquals(12, PageBook.SIZE)
        assertEquals(11, PageBook.MASTERY)
        val p = Progress()
        p.pageGoodDays["m1-x"] = mutableSetOf(1L)
        assertFalse(p.pageMastered("m1-x"))
        p.pageGoodDays["m1-x"]!!.add(2L)
        assertTrue(p.pageMastered("m1-x"))
    }

    @Test fun firstTryMeansNoMissAndNoShowMe() {
        assertTrue(PuzzleBook.isFirstTry(0, 0))
        assertTrue(PuzzleBook.isFirstTry(0, 1))
        assertTrue(PuzzleBook.isFirstTry(0, 2))
        assertFalse(PuzzleBook.isFirstTry(0, 3))
        assertFalse(PuzzleBook.isFirstTry(1, 0))
    }

    @Test fun ratingMovesFourAndSixteenAndDailyTargetIsLower() {
        val p = Progress()
        p.puzzleRating = 1000
        val task = PuzzleTask("pz", "8/8/8/8/8/8/8/8 w - - 0 1", emptyList(), true, false, "fork")
        PuzzleBook.record(p, task, firstTry = true, today = 10)
        assertEquals(1004, p.puzzleRating)
        PuzzleBook.record(p, task, firstTry = false, today = 10)
        assertEquals(988, p.puzzleRating)
        assertEquals(900, PuzzleBook.dailyTarget(1000))
        assertEquals(400, PuzzleBook.dailyTarget(450))
        val state = app(Progress().also { it.puzzleRating = 1000 })
        val themes = content.puzzles.map { it.theme }.toSet()
        val eased = PuzzleBook.pick(state, themes, 3, targetRating = PuzzleBook.dailyTarget(1000))
        val level = PuzzleBook.pick(state, themes, 3, targetRating = 1000)
        assertEquals(3, eased.size)
        assertTrue(eased.map { it.rating }.average() <= level.map { it.rating }.average() + 1)
    }

    @Test fun ratingConvergesToTrueLevelWhenSuccessDependsOnDifficulty() {
        assertEquals(0.80, PuzzleBook.solveChance(900, 900), 0.02)
        assertTrue(PuzzleBook.solveChance(700, 900) > PuzzleBook.solveChance(1100, 900))
        for ((start, truth) in listOf(600 to 1000, 1500 to 900, 800 to 800)) {
            var rating = start
            val rng = Random(truth * 17 + start)
            repeat(4000) {
                val puzzle = rating
                val solved = rng.nextDouble() < PuzzleBook.solveChance(puzzle, truth)
                rating = (rating + if (solved) PuzzleBook.RATING_UP else -PuzzleBook.RATING_DOWN).coerceIn(400, 1800)
            }
            assertTrue("start $start truth $truth landed $rating", abs(rating - truth) < 150)
        }
    }

    private fun app(p: Progress) = com.example.ui.AppState(
        androidx.test.core.app.ApplicationProvider.getApplicationContext(),
        content, com.example.data.MemoryKeyValue().also { it.put("progress", p.toJson()) },
        com.example.engine.EngineService(null), null, null)

    private fun canon(v: Any?): String = when (v) {
        is JSONObject -> v.keys().asSequence().sorted().joinToString(",", "{", "}") { "\"$it\":" + canon(v.get(it)) }
        is org.json.JSONArray -> (0 until v.length()).map { canon(v.get(it)) }.sorted().joinToString(",", "[", "]")
        else -> v.toString()
    }
}
