package com.example

import com.example.chess.Position
import com.example.chess.Pgn
import com.example.data.*
import com.example.engine.EngineService
import com.example.ui.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** 3.2.1: the fixes of the QA report (D-xx) and the bug lists (T/G/N/A/H), as pure JVM tests. */
class V321Test {
    private fun day(base: Int = 25, used: Int = 0): Progress = Progress().also { it.dailyLimitMinutes = base; it.today = 100; it.secondsToday = used * 60 }

    // ---------- D-13 / N-10: the games-per-day cap counts at the first move ----------
    @Test fun d13_gameIsCountedAtFirstMoveAndNeverTwice() {
        val p = day(); p.gamesPerDay = 2
        Allowances.noteStarted(p); assertEquals(1, p.gamesFinishedToday)
        Allowances.noteFinished(p, "m1"); assertEquals("finishing does not count again", 1, p.gamesFinishedToday)
        Allowances.noteStarted(p); assertEquals(2, p.gamesFinishedToday)
        assertNotNull("start / leave / start can no longer get round the cap", TimeGate.blockFor(p, TimeGate.Kind.GAME))
    }
    @Test fun d13_adultGameIsNotCounted() {
        val p = day(); p.gamesPerDay = 1
        Allowances.noteStarted(p, countGame = false); assertEquals(0, p.gamesFinishedToday)
    }
    @Test fun d06_addOneGameAllowsExactlyOneMore() {
        val p = day(); p.gamesPerDay = 2; p.gamesFinishedToday = 2
        assertNotNull(TimeGate.blockFor(p, TimeGate.Kind.GAME))
        TimeGate.addOneGame(p)
        assertNull(TimeGate.blockFor(p, TimeGate.Kind.GAME))
        Allowances.noteStarted(p)
        assertNotNull(TimeGate.blockFor(p, TimeGate.Kind.GAME))
    }

    // ---------- D-09: the Pace tiles stay authoritative ----------
    @Test fun d09_paceTileChangesTheLimitAfterAnEveryDayChange() {
        val p = day(); p.pace = Pace.GENTLE
        TimeGate.changeDaily(p, 20)
        val other = Pace.INTENSIVE
        TimeGate.setPace(p, other)
        assertEquals(-1, p.dailyLimitMinutes)
        assertEquals(other.minutes, p.baseMinutes)
    }

    // ---------- T-21: three wrong sums lock the check ----------
    @Test fun t21_lockoutAfterThreeWrongAnswersAndItGrows() {
        var now = 1_000_000L
        GateLock.clock = { now }; GateLock.reset()
        assertFalse(GateLock.wrongAnswer()); assertFalse(GateLock.wrongAnswer())
        assertFalse(GateLock.locked())
        assertTrue(GateLock.wrongAnswer())
        assertTrue(GateLock.locked()); assertEquals(30, GateLock.secondsLeft())
        now += 31_000; assertFalse(GateLock.locked())
        repeat(2) { GateLock.wrongAnswer() }; assertTrue(GateLock.wrongAnswer())
        assertEquals("second lock-out is longer", 60, GateLock.secondsLeft())
        GateLock.passed(); assertFalse(GateLock.locked())
        GateLock.clock = { System.currentTimeMillis() }
    }

    // ---------- rollback (3.1.1 reader) and upgrade safety ----------
    @Test fun rollback_everyDayLimitSurvivesInA311Reader() {
        val p = Progress(); p.rollDay(Course.epochDay()); p.dailyLimitMinutes = p.pace.minutes + 15
        val j = JSONObject(p.toJson())
        // 3.1.1 computes (pace.minutes + extraMinutesToday) * 60
        assertEquals(p.pace.minutes + 15, p.pace.minutes + j.getInt("extraMinutesToday"))
        assertEquals(321, j.getInt("schema"))
        val back = Progress.fromJson(p.toJson())
        assertEquals(p.pace.minutes + 15, back.dailyLimitMinutes); assertEquals(0, back.extraMinutesToday)
        assertEquals(p.dailyLimitSeconds, back.dailyLimitSeconds)
    }
    @Test fun rollback_a320SaveIsNotMisread() {
        val p = Progress(); p.rollDay(Course.epochDay()); p.dailyLimitMinutes = 40; p.extraMinutesToday = 5
        val o = JSONObject(p.toJson()); o.put("schema", 312); o.put("extraMinutesToday", 5)
        val back = Progress.fromJson(o.toString())
        assertEquals(5, back.extraMinutesToday); assertEquals(40, back.dailyLimitMinutes)
    }
    @Test fun rollback_twoPlayerGameIsMirroredToTheOldSlotOnlyWhenFree() {
        val p = Progress()
        val two = SavedMatch("a", "2p", Position.START, listOf("e2e4"), 0, 0, 0, 0, 0, false, false, 0, false)
        Checkpoints.put(p, two)
        assertEquals(p.openMatch2p, p.openMatch)
        Checkpoints.clear(p, "2p"); assertEquals("", p.openMatch)
        val ai = SavedMatch("b", "ai", Position.START, emptyList(), 0, 0, 0, 0, 0, false, false, 1, false)
        Checkpoints.put(p, ai); Checkpoints.put(p, two)
        assertEquals("a computer game is never replaced by the mirror", "ai", Checkpoints.parse(p.openMatch)!!.kind)
    }
    @Test fun g38_hintsLeftAreSavedWithTheGame() {
        val m = SavedMatch("a", "ai", Position.START, emptyList(), 0, 0, 0, 0, 0, false, false, 1, false, hints = 1)
        assertEquals(1, Checkpoints.parse(m.toJson())!!.hints)
        assertEquals(-1, Checkpoints.parse("""{"id":"x","fen":"${Position.START}"}""")!!.hints)
    }
    @Test fun n12_historyIsPrunedAndStaysSmall() {
        val p = Progress(); p.today = 5000
        for (d in 0L..5000L) { p.minutesByDay[d] = 10; p.puzzlesByDay[d] = 1; p.attemptsByDay[d] = 2; p.activeDays.add(d) }
        p.pruneHistory(730)
        assertEquals(731, p.minutesByDay.size); assertTrue(p.activeDays.all { it >= 5000 - 730 })
        val t = System.nanoTime(); val s = p.toJson(); val ms = (System.nanoTime() - t) / 1_000_000
        assertTrue("save of 2 years is quick ($ms ms) and small (${s.length})", ms < 500 && s.length < 200_000)
    }

    // ---------- D-01 ----------
    @Test fun d01_homeLineNeverWrapsAfterTheLimit() {
        val p = day(25, 30)
        val line = TimeWords.homeLine(p, 1)
        assertTrue(line, line.length <= 40 && !line.contains('\n'))
    }

    // ---------- D-14 commentary ----------
    @Test fun d14_discoveredCheckIsNamedAsSuch() {
        val g = com.example.chess.Game("4k3/8/8/4B3/8/8/8/4R1K1 w - - 0 1")
        val m = g.position.parseSan("Bd4+")
        val c = CommentaryEngine.describe(g.position, m, 1)
        assertTrue(c.text, c.text.contains("Discovered check") || c.text.contains("discovered"))
        assertFalse(c.text.contains("bishop gives check"))
    }

    // ---------- G-06: a hint before the move cannot give first-try credit ----------
    @Test fun g06_peakHintLevelDeniesFirstTry() {
        val h = HintState()
        h.level = 3; h.peak = 3; h.level = 0   // the move resets level, never peak
        assertFalse(PuzzleBook.isFirstTry(h.misses, maxOf(h.level, h.peak)))
        h.reset(); assertTrue(PuzzleBook.isFirstTry(h.misses, maxOf(h.level, h.peak)))
    }

    // ---------- G-08 / A-04: "own:" positions leave no stats and no review card ----------
    @Test fun g08_ownPositionsDoNotPolluteStatsOrSrs() {
        val p = Progress(); p.rollDay(Course.epochDay())
        val t = PuzzleTask("own:abc", "4k3/8/8/8/8/8/8/4K2R w - - 0 1", listOf("h1h8"), false, false, "ownGame")
        PuzzleBook.record(p, t, firstTry = false)
        assertTrue(p.srs.isEmpty()); assertTrue(p.puzzleStats.isEmpty()); assertTrue(p.puzzleSolved.isEmpty())
        assertTrue(p.puzzleTried.isEmpty())
        p.srs["own:old"] = Srs.new("own:old", 0)
        assertTrue("old orphan cards never block the review queue", PuzzleBook.due(p).none { it.id.startsWith("own:") })
    }

    // ---------- A-18 ----------
    @Test fun a18_semicolonCommentKeepsTheRestOfTheGame() {
        val text = "[Event \"x\"]\n\n1. e4 e5 2. Nf3 ; the open game\nNc6 3. Bb5 a6 *\n"
        val g = Pgn.parseAll(text)
        assertEquals(6, g.single().sans.size)
        val braces = Pgn.parseAll("[Event \"y\"]\n\n1. e4 { a; b\n c } e5 2. Nf3 Nc6 *\n")
        assertEquals(4, braces.single().sans.size)
    }

    // ---------- content: A-06, A-07, A-15, A-17 ----------
    @Test fun a06_castleQuizNamesAnAttackedSquare() {
        val l = TestContent.repo.lessons.first { it.id == "p1-castle2" }
        val q = l.steps.first { it.say.startsWith("The bishop watches f1") }
        val pos = Position.fromFen(q.fen!!, requireKings = false)
        assertTrue("f1 is really attacked by black in the quiz position", pos.isAttacked(com.example.chess.Sq.parse("f1"), 1))
    }
    @Test fun a07_fullCourseDoneEqualsTotal() {
        val c = TestContent.repo; val course = Course(c)
        val p = Progress()
        for (l in Totals.lessons(c)) { if (l.isMastery) p.masteryPassed.add(l.unit) else p.lessonStars[l.id] = 3 }
        assertEquals(Totals.lessonsTotal(c), Totals.lessonsDone(c, course, p))
    }
    @Test fun a15_noPuzzleIdIsInBothPools() {
        val c = TestContent.repo
        val mate = c.matePages.flatMap { it.puzzles }.map { it.id }.toSet()
        assertTrue(c.puzzles.none { it.id in mate })
        assertEquals(c.puzzles.size, c.puzzles.map { it.id }.toSet().size)
    }
    @Test fun a17_holdTheDrawOpensAfterOpposition() {
        val ch = TestContent.repo.challenges.first { it.id == "ch-hold-draw" }
        assertEquals("p1-opposition", ch.unlock)
        assertNotNull(TestContent.repo.lessons.firstOrNull { it.id == ch.unlock })
    }

    // ---------- G-36 / A-08 ----------
    @Test fun g36_squaresHaveSpokenNames() {
        val pos = Position.fromFen(Position.START)
        assertEquals("e2, white pawn", com.example.ui.BoardLabels.square(pos, com.example.chess.Sq.parse("e2")))
        assertEquals("e4, empty, you can move here", com.example.ui.BoardLabels.square(pos, com.example.chess.Sq.parse("e4"), legal = true))
        assertEquals("d8, black queen, selected", com.example.ui.BoardLabels.square(pos, com.example.chess.Sq.parse("d8"), selected = true))
    }

    // ---------- A-13 / G-24: Stockfish start is retried and a dead engine is replaced ----------
    private fun fakeEngine(dir: File, answer: Boolean): File {
        val f = File(dir, "fakesf.sh")
        f.writeText("""#!/bin/sh
while read line; do
  case "${'$'}line" in
    uci) echo uciok;;
    isready) echo readyok;;
    go*) ${if (answer) "echo 'info depth 1 score cp 10 pv e2e4'; echo 'bestmove e2e4'" else "exit 0"};;
    quit) exit 0;;
  esac
done
""")
        f.setExecutable(true); return f
    }
    @Test fun a13_failedFirstStartIsRetried() {
        val dir = createTempDir()
        val bin = File(dir, "fakesf.sh")
        val svc = EngineService(bin)
        var now = 1_000L; svc.clock = { now }
        assertFalse("binary missing: not available", svc.stockfishAvailable)
        fakeEngine(dir, true)
        now += 5_000; assertFalse("still inside the back-off window", svc.stockfishAvailable)
        now += 20_000; assertTrue("tried again and works", svc.stockfishAvailable)
        svc.stockfish!!.stop()
    }
    @Test fun g24_engineThatDiesMidSearchGivesNothingAndRestarts() {
        val dir = createTempDir()
        val sf = com.example.engine.Stockfish(fakeEngine(dir, false))
        assertTrue(sf.start())
        assertTrue(sf.analyse(Position.START, movetimeMs = 10).isEmpty())
        // the next call starts a fresh process instead of reusing the dead one
        assertTrue(sf.start())
        sf.stop()
        val ok = com.example.engine.Stockfish(fakeEngine(dir, true))
        assertEquals("e2e4", ok.analyse(Position.START, movetimeMs = 10).first().move.uci()); ok.stop()
    }
}
