package com.example.ui

import com.example.chess.Move
import com.example.chess.P
import com.example.chess.Position
import com.example.chess.Sq

/**
 * Two-player commentary (v3.2). Pure Kotlin, offline, no engine: every sentence is a fact read from the real position.
 * Nothing is ever said about a piece that is not on the board. No best-move hints, no insults.
 * [claims] lists "this piece stands on this square after the move" for every piece the sentence names;
 * the tests replay random legal games and check every claim against the position.
 */
object CommentaryEngine {
    data class Claim(val sq: Int, val piece: Int)
    data class Comment(val text: String, val claims: List<Claim>, val kind: String)

    private fun side(c: Int) = if (c == 0) "White" else "Black"
    private fun nameOf(piece: Int) = P.name(P.type(piece))
    private fun art(piece: Int) = nameOf(piece).let { "the $it" }

    /** Material in whole points (pawn 1, knight/bishop 3, rook 5, queen 9). */
    fun points(pos: Position, color: Int): Int {
        var t = 0
        for (s in 0 until 64) { val p = pos.at(s); if (p != 0 && P.color(p) == color) t += when (P.type(p)) { P.PAWN -> 1; P.KNIGHT, P.BISHOP -> 3; P.ROOK -> 5; P.QUEEN -> 9; else -> 0 } }
        return t
    }
    /** Non-pawn, non-king material of both sides, in hundredths of a pawn. */
    private fun pieceMaterial(pos: Position): Int {
        var t = 0
        for (s in 0 until 64) { val p = pos.at(s); if (p != 0 && P.type(p) != P.PAWN && P.type(p) != P.KING) t += P.VALUE[P.type(p)] }
        return t
    }
    enum class Phase { OPENING, MIDDLEGAME, ENDGAME }
    fun phase(pos: Position, ply: Int): Phase = when {
        pieceMaterial(pos) <= 2600 -> Phase.ENDGAME
        ply < 20 -> Phase.OPENING
        else -> Phase.MIDDLEGAME
    }

    /** A piece of [color] that the opponent attacks and nobody of [color] guards (never the king). */
    private fun loose(after: Position, sq: Int, color: Int) = after.isAttacked(sq, 1 - color) && !after.isAttacked(sq, color)

    /** Describes [move], played from [before] as the [ply]-th half-move (1-based count of moves made including this one). */
    fun describe(before: Position, move: Move, ply: Int): Comment {
        val mover = before.turn
        val opp = 1 - mover
        val moving = before.at(move.from)
        val type = P.type(moving)
        val after = before.play(move)
        val captured = before.isCapture(move)
        val capPiece = if (captured) before.capturedPiece(move) else 0
        val landed = after.at(move.to)               // the piece standing on the target square now (promoted piece if any)
        val sqName = Sq.name(move.to)
        val claims = ArrayList<Claim>()
        claims += Claim(move.to, landed)
        val who = side(mover)
        val swing = points(after, mover) - points(after, opp)
        val swingBefore = points(before, mover) - points(before, opp)
        val parts = ArrayList<String>()
        var kind = "quiet"

        // 1. The big events
        if (after.isCheckmate()) {
            return Comment("Checkmate! $who wins with the ${nameOf(landed)} to $sqName.", claims, "mate")
        }
        val castle = before.isCastle(move)
        if (castle) {
            kind = "castle"
            val kingside = Sq.file(move.to) > Sq.file(move.from)
            claims += Claim(move.to, moving)
            val rookSq = if (kingside) move.to - 1 else move.to + 1
            claims += Claim(rookSq, P.make(P.ROOK, mover))
            parts += "$who castles ${if (kingside) "kingside" else "queenside"}. The king tucks away safely behind the rook."
        } else if (move.promo != 0) {
            kind = "promo"
            parts += (if (captured) "The pawn takes the ${nameOf(capPiece)} and reaches the last rank. It becomes a ${nameOf(landed)}!" else "A pawn reaches the last rank and becomes a ${nameOf(landed)}!")
        } else if (before.isEnPassant(move)) {
            kind = "enpassant"
            parts += "En passant! $who's pawn takes the pawn that just moved two squares."
        } else if (captured) {
            kind = "capture"
            parts += "$who's ${nameOf(moving)} takes the ${nameOf(capPiece)} on $sqName."
            if (type != P.KING && loose(after, move.to, mover)) { claims += Claim(move.to, landed); parts += "Careful: the ${nameOf(landed)} on $sqName is attacked and nothing guards it." }
            else if (type != P.KING && after.isAttacked(move.to, opp) && P.VALUE[type] > P.VALUE[P.type(capPiece)]) parts += "But it can be taken back."
        }

        // 2. Check
        if (after.inCheck()) {
            if (kind == "quiet") kind = "check"
            val ks = after.kingSquare(opp)
            claims += Claim(ks, P.make(P.KING, opp))
            // A discovered check is named as one: the moved piece is not the one giving check (D-14).
            val givesCheckItself = after.copyWithTurn(mover).pseudoMoves(onlyFrom = move.to).any { it.to == ks }
            parts += when {
                !givesCheckItself && !castle -> (if (parts.isEmpty()) "" else "And ") + "Discovered check! Moving the ${nameOf(landed)} uncovered an attack on ${side(opp)}'s king."
                parts.isEmpty() -> "${nameOf(landed).replaceFirstChar { it.uppercase() }} to $sqName, check! ${side(opp)}'s king must respond."
                else -> "And it is check!"
            }
        }

        // 3. Threats made by the moved piece (only if nothing bigger was said)
        if (parts.isEmpty() && type != P.KING) {
            val targets = after.copyWithTurn(mover).pseudoMoves(onlyFrom = move.to).map { it.to }.filter { t ->
                val tp = after.at(t); tp != 0 && P.color(tp) == opp && P.type(tp) != P.KING && (P.VALUE[P.type(tp)] > P.VALUE[type] || !after.isAttacked(t, opp))
            }
            val best = targets.maxByOrNull { P.VALUE[P.type(after.at(it))] }
            if (best != null) {
                val tp = after.at(best)
                claims += Claim(best, tp)
                kind = "threat"
                parts += "${nameOf(landed).replaceFirstChar { it.uppercase() }} to $sqName, and now it eyes the ${nameOf(tp)} on ${Sq.name(best)}."
            }
        }
        // 4. Pieces left hanging by this move (a fact about the mover's own side)
        if (parts.isEmpty() && type != P.KING && P.type(landed) != P.PAWN && loose(after, move.to, mover)) {
            kind = "loose"
            parts += "The ${nameOf(landed)} lands on $sqName, where it is attacked and nothing guards it."
        }
        // 5. Plain, true observations
        if (parts.isEmpty()) {
            val backRank = if (mover == 0) 0 else 7
            val fromRank = Sq.rank(move.from); val toRank = Sq.rank(move.to)
            val forward = if (mover == 0) toRank - fromRank else fromRank - toRank
            val toFile = Sq.file(move.to)
            when {
                type == P.PAWN && forward == 2 && (toFile == 3 || toFile == 4) -> { kind = "center"; parts += "$who claims the center with a pawn to $sqName." }
                type == P.PAWN && forward == 2 -> { kind = "pawn2"; parts += "$who pushes a pawn two squares to $sqName." }
                type == P.PAWN && isPassed(after, move.to, mover) -> {
                    val steps = if (mover == 0) 7 - toRank else toRank
                    kind = "passed"
                    parts += "That pawn on $sqName is a passed pawn: no enemy pawn stands in front of it or beside its path." + if (steps <= 3) " It is $steps steps from becoming a queen." else ""
                }
                (type == P.KNIGHT || type == P.BISHOP) && fromRank == backRank && ply <= 24 -> { kind = "develop"; parts += "$who develops the ${nameOf(moving)} to $sqName." }
                type == P.ROOK && openFile(after, toFile) -> { kind = "openfile"; parts += "$who's rook takes the open ${'a' + toFile}-file." }
                type == P.QUEEN && ply <= 10 -> { kind = "queen"; parts += "$who brings the queen out early to $sqName." }
                type == P.KING && !castle -> {
                    kind = "king"
                    parts += if (phase(after, ply) == Phase.ENDGAME) "$who walks the king to $sqName. In the endgame the king is a strong piece." else "$who moves the king to $sqName."
                }
                forward < 0 && type != P.PAWN -> { kind = "retreat"; parts += "$who's ${nameOf(moving)} steps back to $sqName." }
                else -> { kind = "move"; parts += "$who plays the ${nameOf(moving)} to $sqName." }
            }
        }
        // 6. Turning points and phase changes (true statements about material and piece count)
        val text = StringBuilder(parts.filter { it.isNotBlank() }.joinToString(" "))
        val bigSwing = (swing - swingBefore).let { kotlin.math.abs(it) >= 3 }
        if (captured && bigSwing && swing != swingBefore) {
            text.append(if (swing > 0) " $who is now ahead by $swing ${pts(swing)}." else if (swing < 0) " ${side(opp)} is now ahead by ${-swing} ${pts(-swing)}." else " Material is level again.")
        }
        val pb = phase(before, ply - 1); val pa = phase(after, ply)
        if (pa != pb) {
            text.append(when (pa) {
                Phase.ENDGAME -> " We are in the endgame now: few pieces are left, so pawns and kings matter more."
                Phase.MIDDLEGAME -> " The middlegame begins: the pieces are out and the plans start."
                Phase.OPENING -> ""
            })
        }
        return Comment(text.toString().trim(), claims, kind)
    }

    private fun pts(n: Int) = if (n == 1) "point" else "points"

    /** True when no enemy pawn stands ahead on this file or the files beside it. */
    fun isPassed(pos: Position, sq: Int, color: Int): Boolean {
        val f = Sq.file(sq); val r = Sq.rank(sq)
        for (s in 0 until 64) {
            val p = pos.at(s)
            if (p == 0 || P.type(p) != P.PAWN || P.color(p) == color) continue
            if (kotlin.math.abs(Sq.file(s) - f) > 1) continue
            val ahead = if (color == 0) Sq.rank(s) > r else Sq.rank(s) < r
            if (ahead) return false
        }
        return true
    }

    /** No pawn of either colour on the file. */
    fun openFile(pos: Position, file: Int): Boolean {
        for (r in 0..7) { val p = pos.at(Sq.of(file, r)); if (p != 0 && P.type(p) == P.PAWN) return false }
        return true
    }

    /** One line for the end of the game. */
    fun ending(g: com.example.chess.Game): String {
        val o = g.outcome()
        return when (o) {
            com.example.chess.Outcome.CHECKMATE -> "Checkmate! ${side(1 - g.position.turn)} wins after ${(g.ply + 1) / 2} moves."
            com.example.chess.Outcome.STALEMATE -> "Stalemate. It is a draw."
            com.example.chess.Outcome.INSUFFICIENT -> "Not enough pieces to checkmate. It is a draw."
            com.example.chess.Outcome.FIFTY_MOVES -> "Fifty moves without a capture or a pawn move. It is a draw."
            com.example.chess.Outcome.REPETITION -> "The same position three times. It is a draw."
            else -> ""
        }
    }
}
