package com.example

import com.example.data.Allowances
import com.example.data.Progress
import com.example.data.TimeGate
import com.example.data.TimeGate.Kind
import org.junit.Assert.*
import org.junit.Test

/** Phase 0 / 3.2.0: the time, limit and grant rules as a table. Pure JVM, no screens. */
class TimeGateTest {
    private fun day(base: Int = 25, used: Int = 0): Progress = Progress().also { it.dailyLimitMinutes = base; it.today = 100; it.secondsToday = used * 60 }

    @Test fun openWhileTimeIsLeft() {
        val p = day(25, 10)
        assertNull(TimeGate.blockFor(p, Kind.GAME)); assertNull(TimeGate.blockFor(p, Kind.LESSON))
        assertEquals(15, TimeGate.minutesLeft(p))
    }
    @Test fun timeUpBlocksOnlyNewStarts() {
        val p = day(25, 25)
        assertTrue(TimeGate.isTimeUp(p))
        assertNotNull(TimeGate.blockFor(p, Kind.GAME)); assertNotNull(TimeGate.blockFor(p, Kind.LESSON))
        assertTrue("resuming a saved game is never blocked", TimeGate.canResume(p))
    }
    @Test fun blockExplainsItself() {
        val b = TimeGate.blockFor(day(25, 30), Kind.GAME)!!
        assertTrue(b.timeUp); assertFalse(b.gameCount); assertTrue(b.message.isNotBlank())
    }
    @Test fun adultPlayIsNeverBlockedAndNotCounted() {
        assertNull(TimeGate.blockFor(day(5, 99), Kind.GAME, adultPlay = true))
    }
    @Test fun extraTimeTodayAddsAtOnce() {
        val p = day(25, 25)
        val msg = TimeGate.addToday(p, 10)
        assertEquals(35 * 60, p.dailyLimitSeconds)
        assertNull("a grant reads the live save, so the next decision is free", TimeGate.blockFor(p, Kind.GAME))
        assertTrue(msg.contains("10") && msg.contains("today only"))
    }
    @Test fun reductionNeverBelowZeroAndNeverTouchesUsedTime() {
        val p = day(25, 10)
        TimeGate.addToday(p, -15)
        assertEquals(10 * 60, p.dailyLimitSeconds)
        TimeGate.addToday(p, -60)
        assertEquals(0, p.dailyLimitSeconds)
        assertEquals("used time is history, never edited", 10 * 60, p.secondsToday)
        assertNotNull(TimeGate.blockFor(p, Kind.GAME))
    }
    @Test fun dailyChangeAddsAndReducesAndIsClamped() {
        val p = day(25)
        TimeGate.changeDaily(p, 10); assertEquals(35, p.baseMinutes)
        TimeGate.changeDaily(p, -20); assertEquals(15, p.baseMinutes)
        TimeGate.changeDaily(p, -100); assertEquals(TimeGate.MIN_DAILY, p.baseMinutes)
        TimeGate.changeDaily(p, 1000); assertEquals(TimeGate.MAX_DAILY, p.baseMinutes)
    }
    @Test fun todayOnlyDoesNotChangeTheEveryDayLimitAndRollsAway() {
        val p = day(25)
        TimeGate.addToday(p, 15)
        assertEquals(25, p.baseMinutes); assertEquals(40 * 60, p.dailyLimitSeconds)
        p.rollDay(101)
        assertEquals("tomorrow is the every-day limit again", 25 * 60, p.dailyLimitSeconds)
    }
    @Test fun everyDayChangeSurvivesTheNextDay() {
        val p = day(25); TimeGate.changeDaily(p, 10); p.rollDay(101)
        assertEquals(35 * 60, p.dailyLimitSeconds)
    }
    @Test fun gamesPerDayCapBlocksOnlyNewGames() {
        val p = day(60); p.gamesPerDay = 2; p.gamesFinishedToday = 2
        val b = TimeGate.blockFor(p, Kind.GAME)!!
        assertTrue(b.gameCount)
        assertNull("lessons and puzzles are not games", TimeGate.blockFor(p, Kind.LESSON))
        TimeGate.addGamesToday(p, 1)
        assertNull(TimeGate.blockFor(p, Kind.GAME))
        TimeGate.addGamesToday(p, -1)
        assertNotNull(TimeGate.blockFor(p, Kind.GAME))
    }
    @Test fun gamesLimitFromTodayReducesWithoutGoingNegative() {
        val p = day(60); p.gamesPerDay = 3; p.gamesFinishedToday = 1
        TimeGate.addGamesToday(p, -10)
        assertEquals(0, Allowances.gamesCap(p))
        assertEquals(0, Allowances.gamesLeft(p))
        TimeGate.setGamesPerDay(p, 0)
        assertNull(Allowances.gamesCap(p)); assertNull(TimeGate.blockFor(p, Kind.GAME))
    }
    @Test fun oneArmedGameOpensTheGate() {
        val p = day(60); p.gamesPerDay = 1; p.gamesFinishedToday = 1
        assertNotNull(TimeGate.blockFor(p, Kind.GAME))
        Allowances.armGrant(p)
        assertNull(TimeGate.blockFor(p, Kind.GAME))
    }
    @Test fun playQuotaTimeUpBlocksGamesOnly() {
        val p = day(60, 10); p.playQuotaMinutes = 5; p.playSecondsToday = 5 * 60
        assertTrue(TimeGate.blockFor(p, Kind.GAME)!!.timeUp)
        assertNull(TimeGate.blockFor(p, Kind.LESSON))
    }
    @Test fun overtimeIsCountedNotHidden() {
        val p = day(25, 31)
        assertEquals(6 * 60, p.overtimeSeconds)
        assertEquals(0, day(25, 10).overtimeSeconds)
    }
    @Test fun clockMovedBackALittleDoesNotResetTheDay() {
        val p = day(25, 20); p.today = 200
        p.rollDay(199)   // phone date went back one day
        assertEquals(200, p.today); assertEquals(20 * 60, p.secondsToday)
        p.rollDay(201)
        assertEquals(0, p.secondsToday)
    }
    @Test fun logKeepsTheLastThirtyChanges() {
        val p = day(25)
        repeat(45) { TimeGate.changeDaily(p, if (it % 2 == 0) 5 else -5) }
        assertEquals(30, p.parentLog.size)
    }
    @Test fun summaryNamesEveryNumber() {
        val p = day(25, 18); TimeGate.addToday(p, 10)
        val s = TimeGate.summary(p)
        assertTrue(s, s.contains("Every day 25") && s.contains("35 min today") && s.contains("used 18") && s.contains("left 17"))
    }
    @Test fun pillWords() {
        assertEquals("Grown-up game", com.example.ui.TimeWords.pill(10, false, true))
        assertEquals("Time's up for today", com.example.ui.TimeWords.pill(0, true, false))
        assertEquals("1:30 left", com.example.ui.TimeWords.pill(90, false, false))
        assertEquals("12 min left", com.example.ui.TimeWords.pill(12 * 60 - 20, false, false))
    }

    @Test fun usageNumbersAddUp() {   // NEW-06
        val rnd = kotlin.random.Random(7)
        repeat(300) {
            val parts = List(3) { rnd.nextInt(0, 5000) }
            val m = Allowances.minuteParts(parts)
            assertEquals(parts.toString(), Math.round(parts.sum() / 60.0).toInt(), m.sum())
            parts.forEachIndexed { i, s -> assertTrue(m[i] in (s / 60)..(s / 60 + 1)) }
        }
    }
}
