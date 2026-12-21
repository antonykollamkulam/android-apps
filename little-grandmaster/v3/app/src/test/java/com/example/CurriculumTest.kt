package com.example

import com.example.chess.Move
import com.example.chess.Pgn
import com.example.chess.Position
import com.example.data.*
import com.example.ui.BrainGames
import org.junit.Assert.*
import org.junit.Test

class CurriculumTest {
    private val c = TestContent.repo
    private val course = Course(c)

    @Test fun mateLadderPagesAreWellFormed() {
        assertTrue(c.matePages.size >= 100)
        for (pg in c.matePages) {
            assertEquals(pg.id, 12, pg.puzzles.size)
            for (pz in pg.puzzles) {
                // Lichess format: opponent's move first, then 2N plies for mate in N
                assertEquals(pz.id, pg.mateIn * 2, pz.moves.size)
                var p = Position.fromFen(pz.fen)
                for (u in pz.moves) { val m = Move.parseUci(u); assertTrue("${pz.id} $u", m in p.legalMoves()); p = p.play(m) }
                assertTrue(pz.id, p.isCheckmate())
            }
        }
        for (k in listOf("m1", "m2", "m3")) assertTrue(k, c.matePages.any { it.kind == k && it.core })
        assertEquals(listOf(60, 120, 180), listOf(1, 2, 3).map { n -> c.matePages.first { it.mateIn == n }.secondsPerPuzzle })
    }

    @Test fun phaseOneIsAPolgarLadderWithQueenLast() {
        val ph1 = c.phases.first()
        assertEquals(listOf("p1u1", "p1u2", "p1u3", "p1u4", "p1u5", "p1u6"), ph1.units)
        assertEquals(listOf("m1", "m2", "m3"), ph1.units.drop(3).map { c.unit(it).pages })
        val u1 = c.unit("p1u1").lessons
        assertEquals("p1-queen", u1[u1.size - 2])  // queen last, before the unit test
        // every piece lesson ends with a mini-game against a kid-level bot
        for (id in listOf("p1-pawn2", "p1-king", "p1-rook2", "p1-knight2", "p1-bishop2", "p1-queen")) {
            val last = c.lesson(id)!!.steps.last()
            assertEquals(id, "playout", last.type); assertTrue(id, last.ladderBot); assertTrue(id, last.goal in setOf("promote", "clear"))
        }
        assertNotNull(c.lesson("p1-opposition"))
        assertTrue(c.lessons.filter { it.kind == "practice" }.flatMap { it.steps }.all { it.type == "playout" && !it.ladderBot })
    }

    @Test fun pageGatesCannotBeSkipped() {
        val p = Progress()
        val m1 = c.matePages.first { it.kind == "m1" && it.core && it.page == 1 }
        assertFalse("locked before earlier units", course.pageUnlocked(p, m1))
        assertFalse(course.canTestOut(p, "p1u4"))  // no placement test-out for page units
        p.masteryPassed.addAll(listOf("p1u1", "p1u2", "p1u3"))
        assertFalse("intro lesson first", course.pageUnlocked(p, m1))
        p.lessonStars["p1-m1-intro"] = 3
        assertTrue(course.pageUnlocked(p, m1))
        val page2 = c.matePages.firstOrNull { it.kind == "m1" && it.theme == m1.theme && it.page == 2 }
        if (page2 != null) { assertFalse(course.pageUnlocked(p, page2)); p.pageBest[m1.id] = 9; assertTrue(course.pageUnlocked(p, page2)) }
        // mastery = 11/12 on two different days
        val core = c.matePages.filter { it.kind == "m1" && it.core }
        core.forEach { p.pageGoodDays[it.id] = mutableSetOf(100L) }
        assertFalse(course.pagesPassed(p, "p1u4"))
        core.forEach { p.pageGoodDays[it.id]!!.add(101L) }
        assertTrue(course.pagesPassed(p, "p1u4"))
        // the next unit stays locked until the unit is recorded as passed
        assertFalse(course.unitUnlocked(p, "p1u5"))
        p.masteryPassed.add("p1u4"); assertTrue(course.unitUnlocked(p, "p1u5"))
    }

    @Test fun srsFollowsTheChessableSchedule() {
        val h = 3_600_000L; val d = 24 * h
        assertEquals(listOf(4 * h, d, 3 * d, 7 * d, 14 * d, 30 * d, 90 * d), Srs.intervalsMs.toList())
        var card: SrsCard? = Srs.new("x", 0)
        assertEquals(4 * h, card!!.due)
        var now = 0L
        for (i in 1..6) { now = card!!.due; card = Srs.graded(card, true, now); assertEquals(Srs.intervalsMs[i], card!!.due - now) }
        assertNull("retires after the 3-month box", Srs.graded(card!!, true, card.due))
        val missed = Srs.graded(card, false, 1000)!!
        assertEquals(0, missed.box); assertEquals(1000 + 4 * h, missed.due)
    }

    @Test fun progressRoundTripKeepsResearchFields() {
        val p = Progress().apply {
            pageGoodDays["m1-kiss-1"] = mutableSetOf(5L, 6L); pageBest["m1-kiss-1"] = 12; thinkPlies = 3; thinkLinesRight = 17
            woodpeckerDay = 9; woodpeckerSeconds.add(321); gmResume["GM001"] = 2; gmFound["GM001"] = 1; sessionsToday = 1
            srs["a"] = Srs.new("a", 77); puzzleStats["a"] = PuzzleStat(4, 2, 9000); today = 6; bump(puzzlesByDay); bump(reviewsByDay)
            repeat(20) { logMove(it % 4 == 0) }
        }
        val q = Progress.fromJson(p.toJson())
        assertTrue(q.pageMastered("m1-kiss-1")); assertEquals(12, q.pageBest["m1-kiss-1"]); assertEquals(3, q.thinkPlies); assertEquals(17, q.thinkLinesRight)
        assertEquals(9L, q.woodpeckerDay); assertEquals(listOf(321), q.woodpeckerSeconds.toList()); assertEquals(2, q.gmResume["GM001"]); assertEquals(1, q.gmFound["GM001"])
        assertEquals(p.srs["a"], q.srs["a"]); assertEquals(PuzzleStat(4, 2, 9000), q.puzzleStats["a"]); assertEquals(1, q.puzzlesByDay[6L]); assertEquals(1, q.reviewsByDay[6L])
        assertEquals(p.recentHanging, q.recentHanging); assertEquals(0.25, q.hangingRate, 1e-9)
    }

    @Test fun heismanPromptsFadeAsHangingRateFalls() {
        val p = Progress()
        assertTrue(p.showBlunderCheck); assertTrue(p.showChecklist)
        repeat(40) { p.logMove(it % 5 == 0) }      // 20 % hanging
        assertTrue(p.showChecklist); assertTrue(p.showBlunderCheck)
        repeat(40) { p.logMove(it % 14 == 0) }     // ~7.5 %
        assertFalse(p.showChecklist); assertTrue(p.showBlunderCheck)
        repeat(40) { p.logMove(false) }
        assertFalse(p.showChecklist); assertFalse(p.showBlunderCheck)
    }

    @Test fun gmLibraryLoadsAllGamesWithMastersMoveAtEachMoment() {
        // the research library grows over time: every game in the JSON with a PGN must load, with every moment
        val js = org.json.JSONObject(TestContent.read("gm/library.json")).getJSONArray("games")
        assertTrue(js.length() >= 135)
        assertEquals(js.length(), c.gmGames.size)
        assertEquals((0 until js.length()).sumOf { js.getJSONObject(it).getJSONArray("moments").length() }, c.gmGames.sumOf { it.stops.size })
        for (g in c.gmGames) {
            val moves = g.pgn!!.toMoves()
            val game = com.example.chess.Game(g.pgn!!.startFen)
            var i = 0
            for (s in g.stops) {
                while (game.ply < s.ply) game.play(moves[i++])
                val san = game.position.san(moves[s.ply]).trimEnd('+', '#')
                assertEquals("${g.id} ply ${s.ply}", s.san.trimEnd('+', '#', '!', '?'), san)
                assertTrue("${g.id}: master move accepted", s.accept.any { it.trimEnd('+', '#') == san })
                assertTrue("${g.id}: has idea", s.say.isNotBlank())
                assertEquals("${g.id} ply ${s.ply}: 3-level hints", 3, s.hints.size)
            }
            assertTrue(g.id, g.phase in 2..4)
        }
        // engine-checked overrides drop clearly worse "accepted" moves
        val ov = org.json.JSONObject(TestContent.read("content/gm_accept_overrides.json")).getJSONObject("reject")
        for (id in ov.keys()) for (ply in ov.getJSONObject(id).keys()) {
            val stop = c.gmGames.first { it.id == id }.stops.first { it.ply == ply.toInt() - 1 }
            val bad = ov.getJSONObject(id).getJSONArray(ply).let { a -> List(a.length()) { a.getString(it) } }
            assertTrue("$id $ply", bad.none { it in stop.accept && it != stop.san })
        }
    }

    @Test fun weeklyReportAndNextGate() {
        val p = Progress().apply { today = 1000; minutesByDay[1000] = 30; minutesByDay[995] = 20; minutesByDay[990] = 99; activeDays.addAll(listOf(1000L, 995L)) }
        p.puzzlesByDay[1000] = 9; p.attemptsByDay[1000] = 12; p.reviewsByDay[999] = 1
        val r = WeeklyReport.build(p, course, { it }, today = 1000)
        assertEquals(50, r.minutes); assertEquals(2, r.activeDays); assertEquals(75, r.accuracy); assertEquals(1, r.gamesReviewed)
        assertTrue(r.nextGate, r.nextGate.startsWith(c.unit("p1u1").title))
        p.masteryPassed.addAll(listOf("p1u1", "p1u2", "p1u3"))
        assertTrue(WeeklyReport.nextGate(p, course).contains("gate pages"))
        assertTrue(r.asText().contains("Next gate"))
    }

    @Test fun brainGames() {
        assertEquals(1, BrainGames.hops(0, 17))           // a1 -> b3
        assertEquals(6, BrainGames.hops(0, 63))           // a1 -> h8
        assertFalse(BrainGames.isLight(0)); assertTrue(BrainGames.isLight(7))  // a1 dark, h1 light
        assertEquals("e4", BrainGames.name(28))
    }

    @Test fun pgnParsesWholeLibrary() {
        val games = Pgn.parseAll(TestContent.read("gm/library.pgn"))
        assertEquals(org.json.JSONObject(TestContent.read("gm/library.json")).getJSONArray("games").length(), games.size)
    }
}
