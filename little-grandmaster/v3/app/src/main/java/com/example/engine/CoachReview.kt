package com.example.engine

import com.example.chess.Game
import com.example.chess.Move
import com.example.chess.P
import com.example.chess.Position
import com.example.chess.Sq

/** One mistake found by the post-game Coach Review. */
data class Mistake(
    val ply: Int,                 // index into game.moves of the kid's move
    val fenBefore: String,
    val played: Move, val playedSan: String,
    val better: Move, val betterSan: String,
    val loss: Int,                // centipawns lost
    val motif: Motif,
    val explanation: String,
)

enum class Motif { MISSED_MATE, ALLOWED_MATE, HUNG_PIECE, MISSED_CAPTURE, MISSED_FORK, MISSED_PROMOTION, GENERIC }

class CoachReview(private val engines: EngineService) {
    private fun mateAdjusted(l: Stockfish.Line) = l.score.coerceIn(-20_000, 20_000)

    /** Finds up to [max] biggest mistakes of [kidColor] (0 white, 1 black). */
    suspend fun review(game: Game, kidColor: Int, max: Int = 3, depth: Int = 10): List<Mistake> {
        val found = ArrayList<Mistake>()
        for (ply in 0 until game.ply) {
            val before = game.positionAt(ply)
            if (before.turn != kidColor) continue
            val played = game.moves[ply]
            val best = engines.analyse(before, 1, depth).firstOrNull() ?: continue
            if (best.move == played) continue
            val bestScore = mateAdjusted(best)
            if (bestScore < -500 && best.mate == null) continue        // already lost: don't nag
            val playedLine = engines.analyse(before, 1, depth, listOf(played)).firstOrNull() ?: continue
            val playedScore = mateAdjusted(playedLine)
            val loss = bestScore - playedScore
            val missedMate = best.mate != null && best.mate > 0 && (playedLine.mate == null || playedLine.mate <= 0 || playedLine.mate > best.mate)
            if (loss < 200 && !missedMate) continue
            val motif = classify(before, played, best, playedLine)
            val moved = P.name(P.type(before.at(best.move.from)))
            val target = targetName(before, best.move, played)
            val legal = before.legalMoves()
            found.add(Mistake(ply, before.fen(), played, before.san(played, legal), best.move, before.san(best.move, legal), loss, motif,
                com.example.audio.Phrases.coach(motif, moved, target)))
        }
        return found.sortedByDescending { if (it.motif == Motif.MISSED_MATE || it.motif == Motif.ALLOWED_MATE) 100_000 + it.loss else it.loss }.take(max).sortedBy { it.ply }
    }

    private fun targetName(before: Position, best: Move, played: Move): String {
        val cap = before.capturedPiece(best)
        if (cap != 0) return P.name(P.type(cap))
        val after = before.play(played)
        // the piece of ours that became undefended and attacked
        for (s in 0 until 64) { val p = after.at(s); if (p != 0 && P.color(p) == before.turn && P.type(p) != P.KING && after.isAttacked(s, after.turn) && !defended(after, s)) return P.name(P.type(p)) }
        return "piece"
    }
    private fun defended(pos: Position, s: Int): Boolean {
        val owner = P.color(pos.at(s))
        return pos.isAttacked(s, owner)
    }

    fun classify(before: Position, played: Move, best: Stockfish.Line, playedLine: Stockfish.Line): Motif {
        if (best.mate != null && best.mate > 0) return Motif.MISSED_MATE
        if (playedLine.mate != null && playedLine.mate < 0) return Motif.ALLOWED_MATE
        val bm = best.move
        if (bm.promo == P.QUEEN) return Motif.MISSED_PROMOTION
        val cap = before.capturedPiece(bm)
        if (cap != 0) {
            val afterBest = before.play(bm)
            if (!afterBest.isAttacked(bm.to, afterBest.turn) || P.VALUE[P.type(cap)] > P.VALUE[P.type(before.at(bm.from))]) return Motif.MISSED_CAPTURE
        }
        // Fork: after best move the moved piece attacks two valuable enemy pieces (or king + piece).
        val afterBest = before.play(bm)
        val attacks = attackedBy(afterBest, bm.to)
        val valuable = attacks.count { val p = afterBest.at(it); P.type(p) == P.KING || P.VALUE[P.type(p)] > P.VALUE[P.type(afterBest.at(bm.to))] || !afterBest.isAttacked(it, afterBest.turn) && P.type(p) != P.PAWN }
        if (valuable >= 2) return Motif.MISSED_FORK
        // Hung piece: after played move, opponent can win material on a square we don't defend.
        val afterPlayed = before.play(played)
        for (s in 0 until 64) { val p = afterPlayed.at(s); if (p != 0 && P.color(p) == before.turn && P.type(p) != P.KING && P.type(p) != P.PAWN && afterPlayed.isAttacked(s, afterPlayed.turn) && !defended(afterPlayed, s)) return Motif.HUNG_PIECE }
        return Motif.GENERIC
    }

    /** Enemy pieces attacked by the piece standing on [s] (the side who just moved). */
    private fun attackedBy(pos: Position, s: Int): List<Int> {
        val mover = P.color(pos.at(s))
        val asMover = pos.copyWithTurn(mover)
        return asMover.pseudoMoves(onlyFrom = s).filter { asMover.at(it.to) != 0 }.map { it.to }.distinct()
    }
}
