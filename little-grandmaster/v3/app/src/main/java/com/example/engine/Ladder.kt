package com.example.engine

import com.example.chess.Game
import com.example.chess.Move
import com.example.chess.P
import com.example.chess.Position
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.random.Random

data class Rung(
    val level: Int, val name: String, val emoji: String,
    val useStockfish: Boolean, val skill: Int = 0, val elo: Int? = null,
    val builtinDepth: Int = 1, val randomRate: Double = 0.0,
    val avoidMate: Boolean = false, val dangerGlow: Boolean = false,
)

object Ladder {
    val rungs = listOf(
        Rung(0, "Sleepy Bot", "😴", false, builtinDepth = 1, randomRate = 0.45, avoidMate = true, dangerGlow = true),
        Rung(1, "Puppy Bot", "🐶", true, skill = 0, randomRate = 0.40, dangerGlow = true),
        Rung(2, "Kitten Bot", "🐱", true, skill = 1, randomRate = 0.30, dangerGlow = true),
        Rung(3, "Bunny Bot", "🐰", true, skill = 2, randomRate = 0.20, dangerGlow = true),
        Rung(4, "Fox Bot", "🦊", true, skill = 3, randomRate = 0.15),
        Rung(5, "Owl Bot", "🦉", true, skill = 3, randomRate = 0.10),
        Rung(6, "Bear Bot", "🐻", true, skill = 4),
        Rung(7, "Eagle Bot", "🦅", true, skill = 6),
        Rung(8, "Lion Bot", "🦁", true, skill = 8),
        Rung(9, "Dragon Bot", "🐲", true, skill = 20, elo = 1350),
        Rung(10, "Wizard Bot", "🧙", true, skill = 20, elo = 1450),
        Rung(11, "Robot Knight", "🤖", true, skill = 20, elo = 1550),
        Rung(12, "Grandmaster Bot", "👑", true, skill = 20, elo = 1700),
    )
    fun rung(level: Int) = rungs[level.coerceIn(0, rungs.lastIndex)]
    /** Strongest setting used for Adult play. The name is not a rating and there is no Elo. */
    val adult = Rung(level = 12, name = "Adult computer", emoji = "♟", useStockfish = true, skill = 20, randomRate = 0.0, builtinDepth = 4)

    /** Up one rung after 3 wins in the last 5, down after 3 losses in a row. results: 1 win, 0 draw, -1 loss (newest last). */
    fun adjust(level: Int, results: List<Int>): Int {
        val last5 = results.takeLast(5)
        if (last5.size >= 3 && last5.count { it == 1 } >= 3) return (level + 1).coerceAtMost(rungs.lastIndex)
        val last3 = results.takeLast(3)
        if (last3.size == 3 && last3.all { it == -1 }) return (level - 1).coerceAtLeast(0)
        return level
    }
}

/** Single owner of the engines. Everything runs on Dispatchers.Default and is cancellable by the caller's job. */
class EngineService(stockfishBinary: File?) {
    val stockfish: Stockfish? = stockfishBinary?.let { Stockfish(it) }
    private val builtin = BuiltinEngine()
    var random: Random = Random.Default

    private var sfFailedAt = 0L
    /** A clock seam for tests. */
    internal var clock: () -> Long = { System.currentTimeMillis() }
    /**
     * True when Stockfish is running or can be (re)started. A failed start is not remembered for good (A-13):
     * it is tried again after 20 s, and meanwhile the built-in engine plays.
     */
    val stockfishAvailable: Boolean get() {
        val sf = stockfish ?: return false
        if (sfFailedAt != 0L && clock() - sfFailedAt < 20_000L) return false
        val ok = sf.start()
        sfFailedAt = if (ok) 0L else clock()
        return ok
    }

    suspend fun chooseMove(game: Game, rung: Rung): Move? = withContext(Dispatchers.Default) {
        val pos = game.position
        val legal = pos.legalMoves(); if (legal.isEmpty()) return@withContext null
        if (rung.avoidMate) {
            // Sleepy Bot never finishes the kid off with a surprise mate-in-1 unless it is the only move.
            val nonMating = legal.filter { !pos.play(it).isCheckmate() }
            if (random.nextDouble() < rung.randomRate) return@withContext (nonMating.ifEmpty { legal }).random(random)
            val scored = builtin.scoreRoot(pos, rung.builtinDepth.coerceAtLeast(1), 300, historyKeys(game))
            return@withContext scored.firstOrNull { it.move in nonMating }?.move ?: scored.first().move
        }
        if (random.nextDouble() < rung.randomRate) {
            // A "blunder": random legal move, preferring ones that leave something hanging so the kid can practise spotting free pieces.
            return@withContext legal.random(random)
        }
        if (rung.useStockfish && stockfishAvailable) {
            val sf = stockfish!!
            sf.configure(skill = rung.skill, elo = rung.elo)
            val mv = sf.bestMove(fenWithHistory(game), movetimeMs = if (rung.level <= 5) 80 else 250)
            if (mv != null && mv in legal) return@withContext mv
        }
        val depth = when { rung.level <= 2 -> 1; rung.level <= 5 -> 2; rung.level <= 8 -> 3; else -> 4 }
        builtin.bestMove(pos, depth, 1200, historyKeys(game)) ?: legal.random(random)
    }

    /** Strong analysis lines (side-to-move POV). Falls back to the built-in engine. */
    suspend fun analyse(pos: Position, multiPv: Int = 1, depth: Int = 12, searchMoves: List<Move> = emptyList()): List<Stockfish.Line> = withContext(Dispatchers.Default) {
        if (stockfishAvailable) {
            val sf = stockfish!!
            sf.configure(skill = 20, elo = null)
            val lines = sf.analyse(pos.fen(), depth = depth, multiPv = multiPv, searchMoves = searchMoves)
            if (lines.isNotEmpty()) return@withContext lines
        }
        val cand = if (searchMoves.isEmpty()) pos.legalMoves() else searchMoves
        val scored = builtin.scoreRoot(pos, 3, 1500).filter { it.move in cand }
        scored.take(multiPv).map {
            val mate = if (it.score >= BuiltinEngine.MATE - 100) (BuiltinEngine.MATE - it.score + 1) / 2 else if (it.score <= -BuiltinEngine.MATE + 100) -(BuiltinEngine.MATE + it.score) / 2 else null
            Stockfish.Line(it.move, if (mate == null) it.score else null, mate)
        }
    }

    /** Defender/opponent at full strength for Challenges (Stockfish limited by movetime only). */
    suspend fun strongMove(game: Game, movetimeMs: Long = 300, skill: Int = 20): Move? = withContext(Dispatchers.Default) {
        val legal = game.legalMoves(); if (legal.isEmpty()) return@withContext null
        if (stockfishAvailable) {
            stockfish!!.configure(skill = skill, elo = null)
            val mv = stockfish.bestMove(fenWithHistory(game), movetimeMs)
            if (mv != null && mv in legal) return@withContext mv
        }
        builtin.bestMove(game.position, 4, 1500, historyKeys(game))
    }

    private fun historyKeys(g: Game): Set<String> = (0 until g.ply).map { g.positionAt(it).repetitionKey() }.toSet()
    private fun fenWithHistory(g: Game) = g.position.fen()

    fun shutdown() { stockfish?.stop() }

    companion object {
        fun pieceName(p: Int) = P.name(P.type(p))
    }
}
