package com.example.ui

import androidx.compose.runtime.*
import com.example.audio.Phrases
import com.example.audio.Sfx
import com.example.chess.Game
import com.example.chess.Move
import com.example.chess.P
import com.example.chess.Position
import com.example.chess.Sq

/**
 * Gentle 3-level hints shared by lessons, puzzles, GM games and the Coach Review.
 * 1: spoken clue + the piece to move glows. 2: the target squares glow. 3: an arrow shows the move.
 * After two misses the next hint appears on its own.
 */
class HintState {
    var level by mutableIntStateOf(0)
    var misses by mutableIntStateOf(0)
    /** The highest hint step shown for this puzzle. [level] goes back to 0 after each move; credit looks at [peak] (G-06). */
    var peak = 0
    fun reset() { level = 0; misses = 0; peak = 0 }
    fun next(state: AppState, pos: Position, answers: List<Move>, clue: String?) {
        if (answers.isEmpty()) return
        level = (level + 1).coerceAtMost(3); peak = maxOf(peak, level)
        when (level) {
            1 -> state.say(clue ?: Phrases.pieceHint(P.name(P.type(pos.at(answers[0].from)))))
            2 -> state.say(Phrases.hintLook)
            else -> state.say(Phrases.hintArrow)
        }
    }
    /** Returns true when the miss triggered an automatic hint. */
    fun miss(state: AppState, pos: Position, answers: List<Move>, clue: String?): Boolean {
        misses++
        state.sound(Sfx.Kind.OOPS)
        if (misses >= 2 && level < 3) { next(state, pos, answers, clue); return true }
        state.say(Phrases.oops[(misses - 1) % Phrases.oops.size])
        return false
    }
    fun highlights(answers: List<Move>): Set<Int> = when {
        answers.isEmpty() || level == 0 -> emptySet()
        level == 1 -> setOf(answers[0].from)
        else -> answers.map { it.to }.toSet() + answers[0].from
    }
    fun arrows(answers: List<Move>): List<BoardArrow> = if (level >= 3 && answers.isNotEmpty()) listOf(BoardArrow(answers[0].from, answers[0].to)) else emptyList()
}

/** Observable wrapper around a mutable [Game] for Compose. */
class GameHolder(startFen: String) {
    var game: Game = Game(startFen); private set
    var rev by mutableIntStateOf(0); private set
    val position get() = game.position
    fun play(m: Move): Boolean { val ok = game.play(m); if (ok) rev++; return ok }
    fun undo(n: Int = 1) { repeat(n) { game.undo() }; rev++ }
    fun reset(fen: String) { game = Game(fen); rev++ }
    fun load(startFen: String, ucis: List<String>) {
        game = Game(startFen)
        for (u in ucis) game.playUci(u)
        rev++
    }
    fun touch() { rev++ }
}

fun soundFor(pos: Position, m: Move) = if (pos.isCapture(m)) Sfx.Kind.CAPTURE else Sfx.Kind.MOVE
fun sq(name: String) = Sq.parse(name)
