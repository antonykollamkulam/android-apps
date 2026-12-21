package com.example.ui

import com.example.chess.Outcome
import com.example.chess.Position

/** Plain endings. Stalemate and a dead position are different sentences. */
object Endings {
    fun reason(outcome: Outcome): String = when (outcome) {
        Outcome.CHECKMATE -> "Checkmate. The king is attacked and there is no legal reply."
        Outcome.STALEMATE -> "Stalemate. The side to move has no legal move, and the king is not in check. It is a draw."
        Outcome.INSUFFICIENT -> "Not enough pieces. These pieces cannot checkmate. It is a draw, and it is not a stalemate."
        Outcome.FIFTY_MOVES -> "Fifty moves each, with no capture and no pawn move. A capture or a pawn move starts that count again. This app draws by itself at 50. It does not use a 75-move rule."
        Outcome.REPETITION -> "The same position came up three times. This app draws by itself then. It does not wait for five times."
        Outcome.ONGOING -> "Time ran out."
    }

    const val agreed = "You both agreed to a draw. The pieces did not force it."

    fun short(outcome: Outcome): String = when (outcome) {
        Outcome.CHECKMATE -> "Checkmate"
        Outcome.STALEMATE -> "Stalemate"
        Outcome.INSUFFICIENT -> "Not enough pieces to checkmate"
        Outcome.FIFTY_MOVES -> "50 moves with no capture or pawn move"
        Outcome.REPETITION -> "The same position three times"
        Outcome.ONGOING -> "Time ran out"
    }

    /** Flag fall. [flagged] is the side whose clock hit zero. */
    fun flag(pos: Position, flagged: Int): Pair<Int, String> {
        val other = 1 - flagged
        return if (pos.canPossiblyMate(other)) other to "Time ran out. The other side can still checkmate, so they win."
        else -1 to "Time ran out. The other side has no way to checkmate, so it is a draw."
    }
}
