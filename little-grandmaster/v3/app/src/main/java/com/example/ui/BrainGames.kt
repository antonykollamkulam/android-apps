package com.example.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.Phrases
import com.example.audio.Sfx
import com.example.chess.Position
import kotlinx.coroutines.delay

/** Board-vision mini-games ("blindfold squares"): square colours and knight routes, from the research's think-first plan. */
object BrainGames {
    /** Saves a finished game: best stars kept, and the day counts as a day of real practice. */
    fun saveResult(state: AppState, key: String, stars: Int) = state.update { p ->
        p.brainBest[key] = maxOf(p.brainBest[key] ?: 0, stars); p.activeDays.add(p.today)
    }
    fun name(sq: Int) = "${'a' + sq % 8}${sq / 8 + 1}"
    /** a1 is dark: a square is light when file + rank is odd. */
    fun isLight(sq: Int) = (sq % 8 + sq / 8) % 2 == 1
    private val jumps = listOf(1 to 2, 2 to 1, -1 to 2, -2 to 1, 1 to -2, 2 to -1, -1 to -2, -2 to -1)
    fun knightMoves(sq: Int): List<Int> = jumps.mapNotNull { (df, dr) -> val f = sq % 8 + df; val r = sq / 8 + dr; if (f in 0..7 && r in 0..7) r * 8 + f else null }
    /** Fewest knight hops from [a] to [b], avoiding [blocked] squares. */
    fun hops(a: Int, b: Int, blocked: Set<Int> = emptySet()): Int {
        val dist = IntArray(64) { -1 }; dist[a] = 0; val q = ArrayDeque(listOf(a))
        while (q.isNotEmpty()) { val s = q.removeFirst(); if (s == b) return dist[s]; for (n in knightMoves(s)) if (dist[n] < 0 && n !in blocked) { dist[n] = dist[s] + 1; q.add(n) } }
        return -1
    }
}

@Composable
fun SquareColourGame(state: AppState, onExit: () -> Unit) {
    val rounds = 10
    var round by remember { mutableIntStateOf(0) }
    var right by remember { mutableIntStateOf(0) }
    var sq by remember { mutableIntStateOf((0 until 64).random()) }
    var reveal by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) { state.say(Phrases.squareColour) }
    LaunchedEffect(reveal) { if (reveal != null) { delay(1400); reveal = null; round++; sq = (0 until 64).random() } }
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("🙈 Blindfold Squares", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            SoftButton("Leave", icon = KidIcons.home, onClick = onExit)
        }
        if (round >= rounds) {
            val earned = if (right >= 9) 3 else if (right >= 7) 2 else 1
            LaunchedEffect(Unit) { BrainGames.saveResult(state, "squares", earned) }
            Spacer(Modifier.height(40.dp)); Text("$right of $rounds!", style = MaterialTheme.typography.displayMedium)
            StarRow(earned, size = 56)
            Text("Best so far: ${state.progress.brainBest["squares"] ?: earned} of 3 stars", fontSize = 20.sp, color = Kid.soft)
            Spacer(Modifier.height(20.dp)); BigButton("Done", emoji = "✔", color = Kid.green, onClick = onExit); return@Column
        }
        Text("${round + 1} / $rounds", color = Kid.soft, fontSize = 20.sp)
        Spacer(Modifier.height(30.dp))
        Text(BrainGames.name(sq), fontSize = 120.sp, fontWeight = FontWeight.ExtraBold, color = Kid.primary)
        Text("Light or dark?", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            fun answer(light: Boolean) { if (reveal != null) return; val ok = light == BrainGames.isLight(sq); if (ok) { right++; state.sound(Sfx.Kind.STAR) } else state.sound(Sfx.Kind.OOPS); reveal = ok }
            BigButton("Light", emoji = "⬜", color = Color(0xFFE9C989), modifier = Modifier.width(220.dp)) { answer(true) }
            BigButton("Dark", emoji = "⬛", color = Color(0xFF8B5A2B), modifier = Modifier.width(220.dp)) { answer(false) }
        }
        reveal?.let { ok ->
            Spacer(Modifier.height(20.dp))
            Text(if (ok) "✅ Yes! ${BrainGames.name(sq)} is ${if (BrainGames.isLight(sq)) "light" else "dark"}." else "It's ${if (BrainGames.isLight(sq)) "light" else "dark"}. Tip: a1 is dark!", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun KnightRouteGame(state: AppState, onExit: () -> Unit) {
    val rounds = 5
    val kingSquares = setOf(7, 56) // h1 and a8 hold the kings the board needs
    fun newRound(): Pair<Int, Int> {
        while (true) { val a = (0 until 64).random(); val b = (0 until 64).random(); if (a !in kingSquares && b !in kingSquares && a != b && BrainGames.hops(a, b, kingSquares) in 2..4) return a to b }
    }
    var round by remember { mutableIntStateOf(0) }
    var task by remember { mutableStateOf(newRound()) }
    var at by remember { mutableIntStateOf(task.first) }
    var used by remember { mutableIntStateOf(0) }
    var stars by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { state.say(Phrases.knightRoute) }
    val best = remember(task) { BrainGames.hops(task.first, task.second, kingSquares) }
    val fen = remember(at) {
        val board = Array(64) { "" }; board[at] = "N"; board[7] = "K"; board[56] = "k"
        (7 downTo 0).joinToString("/") { r -> var e = 0; val sb = StringBuilder(); for (f in 0..7) { val c = board[r * 8 + f]; if (c.isEmpty()) e++ else { if (e > 0) sb.append(e); e = 0; sb.append(c) } }; if (e > 0) sb.append(e); sb.toString() } + " w - - 0 1"
    }
    val pos = remember(fen) { Position.fromFen(fen, false) }
    Box(Modifier.fillMaxSize()) {
        BoardLayout(board = { mod ->
            if (round < rounds) ChessBoard(pos, mod, interactive = true, movable = { it == at },
                moves = { s -> pos.legalMoves(s).filter { it.to !in kingSquares } },
                onBlockedTap = { sq -> if (sq in kingSquares) state.notice(KNIGHT_KING_NOTICE) },
                onMove = { m ->
                    // The two kings are only there so the board is legal. The knight may not take them (A-09).
                    if (m.to in kingSquares) { state.notice(KNIGHT_KING_NOTICE); return@ChessBoard }
                    at = m.to; used++; state.sound(Sfx.Kind.MOVE)
                    if (at == task.second) {
                        val s = if (used <= best) 3 else if (used <= best + 1) 2 else 1
                        stars += s; state.sound(Sfx.Kind.STAR); state.say(if (s == 3) state.praise() else Phrases.puzzleKeepGoing)
                        round++; if (round < rounds) { task = newRound(); at = task.first; used = 0 }
                    }
                }, stars = setOf(task.second), showCoordinates = true)
        }, panel = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🐴 Knight Routes", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                SoftButton("Leave", icon = KidIcons.home, onClick = onExit)
            }
            if (round >= rounds) {
                val earned = if (stars >= 14) 3 else if (stars >= 10) 2 else 1
                LaunchedEffect(Unit) { BrainGames.saveResult(state, "knight", earned) }
                Text("You collected $stars stars!", style = MaterialTheme.typography.headlineMedium)
                StarRow(earned, size = 56)
                Text("Best so far: ${state.progress.brainBest["knight"] ?: earned} of 3 stars", fontSize = 20.sp, color = Kid.soft)
                BigButton("Done", emoji = "✔", color = Kid.green, onClick = onExit)
            } else {
                CoachBubble(Phrases.knightRoute, state)
                Text("Route ${round + 1} of $rounds", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Hops: $used   •   Best is $best", fontSize = 22.sp)
                SoftButton("Start again", emoji = "🔄") { at = task.first; used = 0 }
            }
        })
    }
}

/** Shown when the knight is pointed at one of the two helper kings (A-09 / G-29). */
internal const val KNIGHT_KING_NOTICE = "A king stands there. Hop somewhere else."
