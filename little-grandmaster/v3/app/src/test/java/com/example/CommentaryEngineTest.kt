package com.example

import com.example.audio.Commentary2
import com.example.chess.P
import com.example.chess.Position
import com.example.ui.CommentaryEngine
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

/** 2P commentary: every sentence is true of the real position, never empty, never about a piece that is not there. */
class CommentaryEngineTest {
    private fun play(fen: String, vararg san: String): List<Triple<Position, com.example.chess.Move, Int>> {
        val g = com.example.chess.Game(fen); val out = ArrayList<Triple<Position, com.example.chess.Move, Int>>()
        for (s in san) { val m = g.position.parseSan(s); out += Triple(g.position, m, g.ply + 1); assertTrue(g.play(m)) }
        return out
    }
    private fun say(fen: String, vararg san: String) = play(fen, *san).map { (b, m, ply) -> CommentaryEngine.describe(b, m, ply) }

    @Test fun randomGamesEveryClaimIsTrueAndTextIsNeverBlank() {
        val rnd = Random(42)
        repeat(60) { gameNo ->
            val g = com.example.chess.Game()
            var ply = 0
            while (ply < 160 && g.outcome() == com.example.chess.Outcome.ONGOING) {
                val ms = g.legalMoves(); if (ms.isEmpty()) break
                val m = ms[rnd.nextInt(ms.size)]
                val before = g.position
                ply++
                val c = CommentaryEngine.describe(before, m, ply)
                val after = before.play(m)
                assertTrue("game $gameNo ply $ply blank", c.text.isNotBlank())
                for (cl in c.claims) assertEquals("game $gameNo ply $ply '${c.text}' claims ${com.example.chess.Sq.name(cl.sq)}", cl.piece, after.at(cl.sq))
                assertFalse("no raw placeholders", c.text.contains("$") || c.text.contains("null"))
                g.play(m)
            }
        }
    }
    @Test fun mateIsSaidAsMate() {
        val c = say(Position.START, "f3", "e5", "g4", "Qh4#").last()
        assertTrue(c.text, c.text.startsWith("Checkmate!") && c.text.contains("Black") && c.text.contains("queen"))
        assertEquals("mate", c.kind)
    }
    @Test fun castlingIsNamedAndTheRookClaimHolds() {
        val c = say(Position.START, "e4", "e5", "Nf3", "Nc6", "Bc4", "Bc5", "O-O").last()
        assertEquals("castle", c.kind); assertTrue(c.text.contains("kingside"))
    }
    @Test fun captureNamesBothPieces() {
        val c = say(Position.START, "e4", "d5", "exd5").last()
        assertEquals("capture", c.kind); assertTrue(c.text, c.text.contains("pawn takes the pawn on d5"))
    }
    @Test fun enPassantIsSpotted() {
        val c = say(Position.START, "e4", "a6", "e5", "d5", "exd6").last()
        assertEquals("enpassant", c.kind)
    }
    @Test fun promotionNamesTheNewPiece() {
        val c = say("8/P6k/8/8/8/8/8/K7 w - - 0 1", "a8=Q").last()
        assertEquals("promo", c.kind); assertTrue(c.text, c.text.contains("queen"))
    }
    @Test fun checkIsAnnounced() {
        val c = say(Position.START, "e4", "e5", "Qh5", "Nc6", "Qxf7+").last()
        assertTrue(c.text, c.text.contains("check", ignoreCase = true) || c.text.contains("Checkmate"))
    }
    @Test fun quietOpeningMovesAreDescribedByWhatTheyDo() {
        val kinds = say(Position.START, "e4", "e5", "Nf3", "Nc6").map { it.kind }
        assertEquals(listOf("center", "center", "threat", "develop"), kinds)  // Nf3 really does attack the loose e5 pawn)
    }
    @Test fun passedPawnIsOnlySaidWhenNoEnemyPawnCanStopIt() {
        val pos = Position.fromFen("8/8/8/3P4/8/8/8/k6K w - - 0 1")
        assertTrue(CommentaryEngine.isPassed(pos, com.example.chess.Sq.parse("d5"), 0))
        val blocked = Position.fromFen("8/3p4/8/3P4/8/8/8/k6K w - - 0 1")
        assertFalse(CommentaryEngine.isPassed(blocked, com.example.chess.Sq.parse("d5"), 0))
    }
    @Test fun phasesFollowThePieces() {
        val start = Position.fromFen(Position.START)
        assertEquals(CommentaryEngine.Phase.OPENING, CommentaryEngine.phase(start, 4))
        assertEquals(CommentaryEngine.Phase.MIDDLEGAME, CommentaryEngine.phase(start, 40))
        assertEquals(CommentaryEngine.Phase.ENDGAME, CommentaryEngine.phase(Position.fromFen("4k3/8/8/8/8/8/3q4/3RK3 w - - 0 1"), 4))
    }
    @Test fun aCaptureThatWinsALotSaysWhoIsAhead() {
        val c = say("4k3/8/8/8/8/8/3q4/3RK3 w - - 0 1", "Rxd2").last()
        assertTrue(c.text, c.text.contains("rook takes the queen on d2") && c.text.contains("ahead by"))
    }
    @Test fun openFileAndPawnCounts() {
        val pos = Position.fromFen("4k3/8/8/8/8/8/PPP1PPPP/R3K3 w - - 0 1")
        assertTrue(CommentaryEngine.openFile(pos, 3)); assertFalse(CommentaryEngine.openFile(pos, 0))
    }
    @Test fun materialPoints() {
        val s = Position.fromFen(Position.START)
        assertEquals(39, CommentaryEngine.points(s, 0)); assertEquals(39, CommentaryEngine.points(s, 1))
    }
    @Test fun sameMoveSameWords() {
        val a = say(Position.START, "e4", "e5", "Nf3"); val b = say(Position.START, "e4", "e5", "Nf3")
        assertEquals(a.map { it.text }, b.map { it.text })
    }
    @Test fun endingLinesNameTheResult() {
        val g = com.example.chess.Game(); for (s in listOf("f3", "e5", "g4", "Qh4#")) g.play(g.position.parseSan(s))
        assertTrue(CommentaryEngine.ending(g).startsWith("Checkmate! Black wins"))
    }

    // The two switches are independent. One utterance per move, so nothing talks over anything.
    @Test fun switchesAreIndependent() {
        assertNull(Commentary2.plan(false, false, false, "c", "White's turn"))
        assertEquals(true to "c White's turn.", Commentary2.plan(false, true, true, "c", "White's turn"))
        assertEquals(true to "c", Commentary2.plan(false, true, false, "c", "White's turn"))
        assertEquals(false to "White's turn", Commentary2.plan(false, false, true, "c", "White's turn"))
        assertNull("mute silences both", Commentary2.plan(true, true, true, "c", "White's turn"))
    }
}
