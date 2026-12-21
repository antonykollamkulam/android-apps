package com.example.engine

import com.example.chess.Move
import com.example.chess.P
import com.example.chess.Position
import com.example.chess.Sq

/** Small but correct negamax alpha-beta engine with quiescence search (used for the lowest ladder rungs and as a fallback). */
class BuiltinEngine {
    companion object {
        const val MATE = 100_000
        private val PST_PAWN = intArrayOf(
            0, 0, 0, 0, 0, 0, 0, 0, 5, 10, 10, -20, -20, 10, 10, 5, 5, -5, -10, 0, 0, -10, -5, 5, 0, 0, 0, 20, 20, 0, 0, 0,
            5, 5, 10, 25, 25, 10, 5, 5, 10, 10, 20, 30, 30, 20, 10, 10, 50, 50, 50, 50, 50, 50, 50, 50, 0, 0, 0, 0, 0, 0, 0, 0)
        private val PST_KNIGHT = intArrayOf(
            -50, -40, -30, -30, -30, -30, -40, -50, -40, -20, 0, 5, 5, 0, -20, -40, -30, 5, 10, 15, 15, 10, 5, -30, -30, 0, 15, 20, 20, 15, 0, -30,
            -30, 5, 15, 20, 20, 15, 5, -30, -30, 0, 10, 15, 15, 10, 0, -30, -40, -20, 0, 0, 0, 0, -20, -40, -50, -40, -30, -30, -30, -30, -40, -50)
        private val PST_BISHOP = intArrayOf(
            -20, -10, -10, -10, -10, -10, -10, -20, -10, 5, 0, 0, 0, 0, 5, -10, -10, 10, 10, 10, 10, 10, 10, -10, -10, 0, 10, 10, 10, 10, 0, -10,
            -10, 5, 5, 10, 10, 5, 5, -10, -10, 0, 5, 10, 10, 5, 0, -10, -10, 0, 0, 0, 0, 0, 0, -10, -20, -10, -10, -10, -10, -10, -10, -20)
        private val PST_KING = intArrayOf(
            20, 30, 10, 0, 0, 10, 30, 20, 20, 20, 0, 0, 0, 0, 20, 20, -10, -20, -20, -20, -20, -20, -20, -10, -20, -30, -30, -40, -40, -30, -30, -20,
            -30, -40, -40, -50, -50, -40, -40, -30, -30, -40, -40, -50, -50, -40, -40, -30, -30, -40, -40, -50, -50, -40, -40, -30, -30, -40, -40, -50, -50, -40, -40, -30)
        private val PST_KING_END = IntArray(64) { s -> val f = Sq.file(s); val r = Sq.rank(s); 30 - 10 * (maxOf(3 - f, f - 4) + maxOf(3 - r, r - 4)) }
    }

    @Volatile var stop = false
    private var nodes = 0L
    private var deadline = Long.MAX_VALUE

    /** Static evaluation from the side to move's point of view. */
    fun evaluate(p: Position): Int {
        var score = 0; var material = 0
        for (s in 0 until 64) { val x = p.board[s]; if (x != 0 && P.type(x) != P.KING && P.type(x) != P.PAWN) material += P.VALUE[P.type(x)] }
        val endgame = material <= 1300
        for (s in 0 until 64) {
            val x = p.board[s]; if (x == 0) continue
            val white = P.isWhite(x); val idx = if (white) s else Sq.of(Sq.file(s), 7 - Sq.rank(s))
            val v = P.VALUE[P.type(x)] + when (P.type(x)) {
                P.PAWN -> PST_PAWN[idx]; P.KNIGHT -> PST_KNIGHT[idx]; P.BISHOP -> PST_BISHOP[idx]
                P.KING -> if (endgame) PST_KING_END[idx] else PST_KING[idx]
                P.ROOK -> if (Sq.rank(idx) == 6) 15 else 0
                else -> 0
            }
            score += if (white) v else -v
        }
        // In lone-king endings, push the losing king to the edge and bring our king close.
        if (endgame) {
            val wk = p.kingSquare(0); val bk = p.kingSquare(1)
            if (wk >= 0 && bk >= 0) {
                val dist = maxOf(kotlin.math.abs(Sq.file(wk) - Sq.file(bk)), kotlin.math.abs(Sq.rank(wk) - Sq.rank(bk)))
                if (score > 300) score += (14 - dist) * 4 - PST_KING_END[bk] else if (score < -300) score -= (14 - dist) * 4 - PST_KING_END[wk]
            }
        }
        return if (p.turn == 0) score else -score
    }

    private fun ordered(p: Position, moves: List<Move>, pv: Move?): List<Move> =
        moves.sortedByDescending { m ->
            if (m == pv) 1_000_000 else {
                val cap = p.capturedPiece(m)
                (if (cap != 0) 10 * P.VALUE[P.type(cap)] - P.VALUE[P.type(p.at(m.from))] / 10 + 10_000 else 0) + if (m.promo == P.QUEEN) 9000 else 0
            }
        }

    private fun quiesce(p: Position, alphaIn: Int, beta: Int, depth: Int): Int {
        nodes++
        var alpha = alphaIn
        val stand = evaluate(p)
        if (stand >= beta) return stand
        if (stand > alpha) alpha = stand
        if (depth > 6) return stand
        val caps = p.pseudoMoves().filter { p.isCapture(it) || it.promo == P.QUEEN }
        for (m in ordered(p, caps, null)) {
            val n = p.play(m); if (n.inCheck(p.turn)) continue
            val s = -quiesce(n, -beta, -alpha, depth + 1)
            if (s >= beta) return s
            if (s > alpha) alpha = s
        }
        return alpha
    }

    private fun negamax(p: Position, depth: Int, alphaIn: Int, beta: Int, ply: Int, history: Set<String>): Int {
        if (stop || System.currentTimeMillis() > deadline) { stop = true; return 0 }
        nodes++
        if (ply > 0 && (p.halfmove >= 100 || p.insufficientMaterial() || p.repetitionKey() in history)) return 0
        val legal = p.legalMoves()
        if (legal.isEmpty()) return if (p.inCheck()) -(MATE - ply) else 0
        if (depth <= 0) return quiesce(p, alphaIn, beta, 0)
        var alpha = alphaIn; var best = -MATE * 2
        val h = history + p.repetitionKey()
        for (m in ordered(p, legal, null)) {
            val s = -negamax(p.play(m), depth - 1, -beta, -alpha, ply + 1, h)
            if (s > best) best = s
            if (s > alpha) alpha = s
            if (alpha >= beta) break
        }
        return best
    }

    data class Scored(val move: Move, val score: Int)

    /** Scores every root move (side-to-move POV) with iterative deepening up to [maxDepth] within [timeMs]. */
    fun scoreRoot(p: Position, maxDepth: Int, timeMs: Long, history: Set<String> = emptySet()): List<Scored> {
        stop = false; nodes = 0; deadline = System.currentTimeMillis() + timeMs
        val legal = p.legalMoves(); if (legal.isEmpty()) return emptyList()
        var result = legal.map { Scored(it, 0) }
        for (d in 1..maxDepth) {
            val cur = ArrayList<Scored>()
            val h = history + p.repetitionKey()
            for (m in ordered(p, result.map { it.move }, result.firstOrNull()?.move)) {
                val s = -negamax(p.play(m), d - 1, -MATE * 2, MATE * 2, 1, h)
                if (stop) break
                cur.add(Scored(m, s))
            }
            if (stop && d > 1) break
            if (cur.size == legal.size || d == 1) result = (cur + result.filter { r -> cur.none { it.move == r.move } }).sortedByDescending { it.score }
            if (result.first().score >= MATE - 50) break
        }
        return result
    }

    fun bestMove(p: Position, maxDepth: Int = 4, timeMs: Long = 1500, history: Set<String> = emptySet()): Move? = scoreRoot(p, maxDepth, timeMs, history).firstOrNull()?.move
}
