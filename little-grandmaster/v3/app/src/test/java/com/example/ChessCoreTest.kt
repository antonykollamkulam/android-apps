package com.example

import com.example.chess.*
import com.example.engine.BuiltinEngine
import org.junit.Assert.*
import org.junit.Test

class ChessCoreTest {
    private fun perft(p: Position, d: Int): Long = if (d == 0) 1 else p.legalMoves().sumOf { perft(p.play(it), d - 1) }

    @Test fun perftSuite() {
        val cases = listOf(
            Triple(Position.START, 4, 197281L),
            Triple("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1", 3, 97862L),
            Triple("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1", 5, 674624L),
            Triple("r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1", 3, 9467L),
            Triple("rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8", 3, 62379L),
        )
        for ((fen, d, n) in cases) assertEquals(fen, n, perft(Position.fromFen(fen), d))
    }

    @Test fun fenRoundTripAndValidation() {
        val f = "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1"
        assertEquals(f, Position.fromFen(f).fen())
        // Original lesson 1.4: black king already in check with white to move -> rejected.
        assertThrows(IllegalArgumentException::class.java) { Position.fromFen("4k3/8/8/8/8/8/8/K3R3 w - - 0 1") }
        assertThrows(IllegalArgumentException::class.java) { Position.fromFen("8/8/8/8/8/8/8/K7 w - - 0 1") }
        assertThrows(IllegalArgumentException::class.java) { Position.fromFen("4k3/8/8/8/8/8/8/P3K3 w - - 0 1") }
        // castling rights dropped when rook missing
        assertEquals(0, Position.fromFen("4k3/8/8/8/8/8/8/4K3 w KQkq - 0 1").castling)
        // missing move counters OK
        assertEquals(1, Position.fromFen("4k3/8/8/8/8/8/8/4K3 w - -").fullmove)
    }

    @Test fun sanDisambiguationAndParse() {
        val p = Position.fromFen("4k3/8/8/8/8/8/8/1N1NK3 w - - 0 1")
        val legal = p.legalMoves()
        val m = legal.first { it.from == Sq.parse("b1") && it.to == Sq.parse("c3") }
        assertEquals("Nbc3", p.san(m, legal))
        assertEquals(m, p.parseSan("Nbc3"))
        val g = Game()
        for (s in "e4 e5 Nf3 Nc6 Bc4 Nf6 O-O Be7".split(' ')) assertTrue(s, g.playSan(s))
        assertEquals("O-O", g.sans[6])
        val mate = Game("6k1/5ppp/8/8/8/8/8/1R4K1 w - - 0 1"); mate.playSan("Rb8")
        assertEquals("Rb8#", mate.sans[0]); assertEquals(Outcome.CHECKMATE, mate.outcome()); assertEquals(0, mate.winner())
    }

    @Test fun drawRules() {
        assertEquals(Outcome.INSUFFICIENT, Game("4k3/8/8/8/8/8/8/4K3 w - - 0 1").outcome())
        assertEquals(Outcome.INSUFFICIENT, Game("4k3/8/8/3b4/8/8/4B3/4K3 w - - 0 1").outcome()) // both bishops on light squares
        assertEquals(Outcome.ONGOING, Game("4k3/8/8/2b5/8/8/4B3/4K3 w - - 0 1").outcome())     // opposite colours: not automatic
        val g = Game(); repeat(2) { for (s in listOf("Nf3", "Nf6", "Ng1", "Ng8")) g.playSan(s) }
        assertEquals(Outcome.REPETITION, g.outcome())
        assertEquals(Outcome.FIFTY_MOVES, Game("4k3/8/8/8/8/8/8/R3K3 w - - 100 80").outcome())
        assertEquals(Outcome.STALEMATE, Game("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1").outcome())
    }

    @Test fun enPassantAndPromotion() {
        val g = Game("4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1")
        assertTrue(g.playUci("e5d6")); assertEquals(0, g.position.at(Sq.parse("d5")))
        val pr = Game("4k3/P7/8/8/8/8/8/4K3 w - - 0 1")
        assertEquals(4, pr.legalMoves(Sq.parse("a7")).size)
        assertTrue(pr.playUci("a7a8n")); assertEquals(P.KNIGHT, P.type(pr.position.at(Sq.parse("a8"))))
        assertTrue(g.undo()); assertEquals(P.PAWN, P.type(g.position.at(Sq.parse("e5"))))
    }

    @Test fun builtinEngineFindsMatesAndFreeMaterial() {
        val e = BuiltinEngine()
        assertEquals("b1b8", e.bestMove(Position.fromFen("6k1/5ppp/8/8/8/8/8/1R4K1 w - - 0 1"), 3, 3000)!!.uci())
        assertEquals("h5f7", e.bestMove(Position.fromFen("r1bqkbnr/pppp1ppp/2n5/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 0 1"), 3, 3000)!!.uci())
        assertEquals("c3d5", e.bestMove(Position.fromFen("4k3/8/8/3q4/8/2N5/8/4K3 w - - 0 1"), 3, 3000)!!.uci())
        // Black side: mate in 1 for black
        assertEquals("a2a8", e.bestMove(Position.fromFen("6K1/8/6k1/8/8/8/r7/8 b - - 0 1"), 3, 3000)!!.uci())
    }

    @Test fun pgnParsesGmLibrary() {
        val txt = TestContent.read("gm/library.pgn")
        val games = Pgn.parseAll(txt)
        assertTrue(games.size >= 9)
        for (g in games) g.toMoves()
    }
}
