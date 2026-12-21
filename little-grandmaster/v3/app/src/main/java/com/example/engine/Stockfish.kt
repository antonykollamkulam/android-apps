package com.example.engine

import com.example.chess.Move
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Minimal UCI client for the bundled Stockfish 11 executable (GPL-3, see assets/licenses).
 * All calls are blocking; call them from a background dispatcher. Thread-safe via @Synchronized.
 */
class Stockfish(private val binary: File) {
    private var process: Process? = null
    private var input: BufferedReader? = null
    private var output: BufferedWriter? = null
    private val options = HashMap<String, String>()

    data class Line(val move: Move, val cp: Int?, val mate: Int?) {
        /** Score in centipawns from the side to move, mates mapped to ±(100000 - distance). */
        val score: Int get() = when { mate != null && mate > 0 -> 100_000 - mate; mate != null -> -100_000 - mate; else -> cp ?: 0 }
    }

    @Synchronized fun start(): Boolean {
        if (process?.isAlive == true) return true
        return try {
            if (!binary.exists()) return false
            binary.setExecutable(true)
            val p = ProcessBuilder(binary.absolutePath).redirectErrorStream(true).start()
            process = p; input = p.inputStream.bufferedReader(); output = p.outputStream.bufferedWriter()
            options.clear()
            send("uci"); waitFor("uciok", 5000) ?: run { stop(); return false }
            send("setoption name Hash value 16"); send("setoption name Threads value 1")
            ready()
        } catch (e: Exception) { stop(); false }
    }
    @Synchronized fun stop() {
        try { send("quit") } catch (_: Exception) {}
        process?.let { if (!runCatching { it.waitFor(300, TimeUnit.MILLISECONDS) }.getOrDefault(false)) runCatching { it.destroyForcibly() } }
        process = null; input = null; output = null; options.clear()
    }
    private fun send(cmd: String) { output!!.write(cmd); output!!.newLine(); output!!.flush() }
    private fun waitFor(prefix: String, timeoutMs: Long, onLine: (String) -> Unit = {}): String? {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            val line = input!!.readLine() ?: return null
            onLine(line)
            if (line.startsWith(prefix)) return line
        }
        return null
    }
    private fun ready(): Boolean { send("isready"); return waitFor("readyok", 5000) != null }

    @Synchronized fun setOption(name: String, value: String) {
        if (options[name] == value) return
        send("setoption name $name value $value"); options[name] = value
    }
    /** Strength: skill 0..20, or elo 1350..2850 (limits strength). null elo = unlimited. */
    @Synchronized fun configure(skill: Int = 20, elo: Int? = null) {
        if (!start()) return
        setOption("Skill Level", skill.toString())
        setOption("UCI_LimitStrength", if (elo != null) "true" else "false")
        if (elo != null) setOption("UCI_Elo", elo.toString())
    }

    /** Analyse with MultiPV; returns lines best-first. */
    @Synchronized fun analyse(fen: String, depth: Int = 0, movetimeMs: Long = 0, multiPv: Int = 1, searchMoves: List<Move> = emptyList()): List<Line> {
        if (!start()) return emptyList()
        // Anything that goes wrong (a hung or dead engine, a timeout) kills the process; the next call starts a clean one (G-24, A-13).
        val proc = process
        val finished = java.util.concurrent.atomic.AtomicBoolean(false)
        val timeout = maxOf(15_000L, movetimeMs * 4)
        val watchdog = Thread {
            try { Thread.sleep(timeout + 3000) } catch (_: InterruptedException) { return@Thread }
            if (!finished.get()) runCatching { proc?.destroyForcibly() }
        }.apply { isDaemon = true; start() }
        try {
            return analyseLocked(fen, depth, movetimeMs, multiPv, searchMoves, timeout)
        } catch (e: Exception) {
            stop(); return emptyList()
        } finally { finished.set(true); watchdog.interrupt() }
    }

    private fun analyseLocked(fen: String, depth: Int, movetimeMs: Long, multiPv: Int, searchMoves: List<Move>, timeout: Long): List<Line> {
        setOption("MultiPV", multiPv.toString())
        if (!ready()) { stop(); return emptyList() }
        send("position fen $fen")
        val go = StringBuilder("go")
        if (depth > 0) go.append(" depth ").append(depth)
        if (movetimeMs > 0) go.append(" movetime ").append(movetimeMs)
        if (searchMoves.isNotEmpty()) go.append(" searchmoves ").append(searchMoves.joinToString(" ") { it.uci() })
        send(go.toString())
        val latest = HashMap<Int, Line>()
        val best = waitFor("bestmove", timeout) { l ->
            if (l.startsWith("info") && l.contains(" pv ")) {
                val t = l.split(' ')
                fun after(k: String) = t.indexOf(k).let { if (it >= 0 && it + 1 < t.size) t[it + 1] else null }
                val mpv = after("multipv")?.toIntOrNull() ?: 1
                val cp = if (t.contains("cp")) after("cp")?.toIntOrNull() else null
                val mate = if (t.contains("mate")) after("mate")?.toIntOrNull() else null
                val mv = after("pv") ?: return@waitFor
                if (l.contains("lowerbound") || l.contains("upperbound")) return@waitFor
                latest[mpv] = runCatching { Line(Move.parseUci(mv), cp, mate) }.getOrNull() ?: return@waitFor
            }
        } ?: run { stop(); return emptyList() }   // timed out or the engine died: do not reuse a process that may still be searching
        val bm = best.split(' ').getOrNull(1)
        if (latest.isEmpty() && bm != null && bm != "(none)") return listOfNotNull(runCatching { Line(Move.parseUci(bm), 0, null) }.getOrNull())
        return latest.toSortedMap().values.toList()
    }

    fun bestMove(fen: String, movetimeMs: Long = 200, depth: Int = 0): Move? = analyse(fen, depth = depth, movetimeMs = movetimeMs).firstOrNull()?.move
}
