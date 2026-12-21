package com.example

import com.example.chess.Pgn
import com.example.data.ContentRepo
import org.junit.Assert.*
import org.junit.Test

/** QA 3.2.2 round: one test class for the Q-xx fixes that need no UI. */
class Q322FixesTest {
    @Test fun q22_addTimeLineIsPlain() {
        val p = com.example.data.Progress(); p.dailyLimitMinutes = 25; p.rollDay(com.example.data.Course.epochDay()); p.secondsToday = 25 * 60
        val s = com.example.data.TimeGate.summaryPlain(p)
        assertTrue(s, s.contains("Daily limit: 25 minutes") && s.contains("Used today: 25 minutes") && s.contains("Left today: 0 minutes") && !s.contains("→") && !s.contains("·"))
    }
    @Test fun q25_masterLibraryOpensFastAndParsesEachGameOnlyWhenNeeded() {
        val text = TestContent.read("gm/library.pgn")
        val idx = Pgn.indexById(text)
        val all = Pgn.parseAll(text).associateBy { it.headers["GameId"] ?: "" }
        assertEquals("index finds every game", all.keys, idx.keys)
        val repo = ContentRepo { TestContent.read(it) }
        assertFalse(repo.gmReady)
        assertTrue("not ready = empty, never blocks", repo.gmGamesNow.isEmpty())
        val t0 = System.nanoTime()
        val games = repo.gmGames
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertTrue(repo.gmReady)
        assertTrue("library opens without parsing every PGN: $ms ms", ms < 1500)
        assertTrue(games.isNotEmpty())
        val g = games.first()
        assertEquals(all[g.id]!!.sans, g.pgn!!.sans)
        assertSame("cached", g.pgn, g.pgn)
    }
}
