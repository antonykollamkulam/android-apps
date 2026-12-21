package com.example

import com.example.chess.Game
import com.example.chess.Move
import com.example.chess.Position
import com.example.engine.*
import com.example.ui.ChallengeRules
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Stockfish wrapper, ladder, coach review and challenge rules. Uses the host Stockfish binary when present. */
class EngineTest {
    private val sfFile = File(TestContent.SF19)
    private val engines = EngineService(sfFile.takeIf { it.canExecute() })
    @After fun tearDown() = engines.shutdown()

    @Test fun stockfishFindsMateInOne() {
        assumeTrue(sfFile.canExecute())
        val sf = Stockfish(sfFile); assertTrue(sf.start())
        val l = sf.analyse("6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1", depth = 10).first()
        assertEquals("a1a8", l.move.uci()); assertEquals(1, l.mate)
        assertTrue(l.score > 99_000)
        sf.stop()
    }

    @Test fun ladderAdjustsAndEveryRungPlaysLegalMoves() = runBlocking {
        assertEquals(1, Ladder.adjust(0, listOf(1, 1, 1)))
        assertEquals(3, Ladder.adjust(3, listOf(1, -1, 1, -1, 0)))
        assertEquals(4, Ladder.adjust(3, listOf(1, -1, 1, 0, 1)))
        assertEquals(2, Ladder.adjust(3, listOf(-1, -1, -1)))
        assertEquals(0, Ladder.adjust(0, listOf(-1, -1, -1)))
        assertEquals(Ladder.rungs.last(), Ladder.rung(99))
        val g = Game()
        for (r in listOf(0, 1, 5, 9, 12)) { val m = engines.chooseMove(g, Ladder.rung(r)); assertNotNull("rung $r", m); assertTrue(m in g.position.legalMoves()) }
        // Sleepy Bot (rung 0) is built in and avoids mating a beginner
        val mateAvail = Game("r5k1/8/8/8/8/8/6PP/7K b - - 0 1")
        repeat(5) { val m = engines.chooseMove(mateAvail, Ladder.rung(0))!!; assertFalse(mateAvail.position.play(m).isCheckmate()) }
    }

    @Test fun coachReviewFindsTheBlunder() = runBlocking {
        assumeTrue(sfFile.canExecute())
        val g = Game(); "e4 e5 Nf3 Nc6 Bc4 Nd4 Nxe5 Qg5 Nxf7 Qxg2 Rf1 Qxe4+ Be2 Nf3#".split(" ").forEach { assertTrue(it, g.playSan(it)) }
        val ms = CoachReview(engines).review(g, 0, max = 3, depth = 12)
        assertTrue(ms.isNotEmpty())
        assertTrue(ms.all { it.ply % 2 == 0 && it.explanation.isNotBlank() && it.played != it.better })
        assertTrue("allowed mate or a lost piece flagged", ms.any { it.motif == Motif.ALLOWED_MATE || it.loss >= 300 })
        assertEquals(ms.sortedBy { it.ply }, ms)
    }

    @Test fun challengeRules() {
        val c = TestContent.repo.challenges.first { it.goal == "mate" }
        val g = Game(c.fen)
        assertNull(ChallengeRules.judge(c, g, 0, false))
        g.play(g.position.legalMoves().first())
        assertEquals("out of moves", 1 - c.kidColor, ChallengeRules.judge(c, g, c.maxMoves, false))
        val mate = c.copy(fen = "6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1", kidColor = 0)
        val g2 = Game(mate.fen); g2.play(Move.parseUci("a1a8"))
        assertEquals(0, ChallengeRules.judge(mate, g2, 1, false))
        assertEquals(3, ChallengeRules.stars(c, c.par)); assertEquals(1, ChallengeRules.stars(c, c.maxMoves))
        // every challenge position is legal and the kid is to move
        for (ch in TestContent.repo.challenges) assertEquals(ch.id, ch.kidColor, Position.fromFen(ch.fen).turn)
    }
}
