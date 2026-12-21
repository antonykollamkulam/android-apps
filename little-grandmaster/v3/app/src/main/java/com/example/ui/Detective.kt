package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import com.example.chess.P
import com.example.chess.Position
import com.example.chess.Sq

/** A piece of [color] that is attacked and not defended. Kings are not asked about. */
fun unprotectedSquares(pos: Position, color: Int): Set<Int> = buildSet {
    for (s in 0 until 64) {
        val pc = pos.at(s)
        if (pc == 0 || P.color(pc) != color || P.type(pc) == P.KING) continue
        if (pos.isAttacked(s, 1 - color) && !pos.isAttacked(s, color)) add(s)
    }
}

data class DetectiveCase(val id: String, val fen: String, val say: String, val needsLesson: String) {
    fun position() = Position.fromFen(fen)
    fun answers() = unprotectedSquares(position(), position().turn)
}

/** Q-21: why a tap on [sq] is not an answer, in words a 7-year-old knows. UI feedback only (no lesson text). */
fun detectiveReason(pos: Position, sq: Int, alreadyFound: Boolean): String {
    val pc = pos.at(sq)
    val side = if (pos.turn == 0) "white" else "black"
    return when {
        alreadyFound -> "You already found that one."
        pc == 0 -> "That square is empty. Tap one of your $side pieces."
        P.color(pc) != pos.turn -> "That piece is not yours. Look at your $side pieces."
        P.type(pc) == P.KING -> "The king is safe in this game. Look at your other $side pieces."
        !pos.isAttacked(sq, 1 - pos.turn) -> "No enemy can grab that piece, so it is safe. Look for a piece an enemy can grab."
        else -> "An enemy could grab it, but one of your friends guards it, so it is safe. Look for one that nobody guards."
    }
}

/** A case is open when its lesson is done. A lesson passed through "I know this! Take the test" has no star but is done (A-14). */
fun detectiveOpen(state: AppState) = detectiveCases.filter { c ->
    (state.progress.lessonStars[c.needsLesson] ?: 0) > 0 ||
        state.content.lessons.firstOrNull { it.id == c.needsLesson }?.let { state.course.lessonDone(state.progress, it) } == true
}

fun detectiveAvailable(stars: Map<String, Int>) = detectiveCases.filter { (stars[it.needsLesson] ?: 0) > 0 }

/** Curated positions. The test checks that [answers] matches the rules, so a pin cannot sneak in as a wrong "unprotected". */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun DetectivePlay(state: AppState, onExit: () -> Unit) {
    val open = detectiveOpen(state)
    if (open.isEmpty()) { LaunchedEffect(Unit) { onExit() }; return }
    var idx by remember { mutableIntStateOf(0) }
    var hint by remember { mutableIntStateOf(0) }
    var found by remember { mutableStateOf(setOf<Int>()) }
    var missChip by remember { mutableStateOf(false) }   // UI-40: a wrong tap shows a ✗ chip, not only a voice line
    var reason by remember { mutableStateOf<String?>(null) }   // Q-21: the reason is written on screen too, in words a 7-year-old knows
    val case = open[idx.coerceIn(0, open.lastIndex)]
    val answers = case.answers()
    val solvedBefore = case.id in state.progress.detectiveSolved
    val doneNow = answers.all { it in found }
    val onTap: (Int) -> Unit = { sq ->
            if (sq in answers) {
                val next = found + sq
                found = next; missChip = false
                state.say("Yes! Nobody guards that one."); reason = null
                if (answers.all { it in next } && case.id !in state.progress.detectiveSolved) state.update { it.detectiveSolved.add(case.id) }
            } else {
                missChip = sq !in found
                val why = detectiveReason(case.position(), sq, sq in found)
                reason = why; state.say(why)
            }
        }
    // Board-dominant layout (same as every other board screen): the board is as big as the screen allows, the words sit in the panel.
    BoardLayout(board = { m -> ChessBoard(position = case.position(), modifier = m, onSquareTap = onTap, interactive = true, highlights = (if (hint >= 2) answers else emptySet()) + found) }, panel = {
        Text(case.say, style = MaterialTheme.typography.titleLarge)
        if (missChip && !doneNow) { Pill("✗ Not this one", Kid.pink, selected = true); reason?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = Kid.ink) } }
        Text(if (solvedBefore) "You did this one already. Want to play it again?" else "Find the lonely pieces! Tap each of your pieces that an enemy could grab and none of your friends guards.", style = MaterialTheme.typography.bodyLarge)
        if (hint >= 1) Text("Hint: look for a piece that an enemy can grab and none of your friends guard.", style = MaterialTheme.typography.bodyLarge)
        if (doneNow) Text("✓ Solved!", style = MaterialTheme.typography.titleLarge, color = Kid.meadowStrong)
    }, pinned = {   // Hint / Next / Leave stay on screen at every font size (N-01: the words scroll, the board stays big)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftButton("Hint", icon = KidIcons.lightbulb) { hint = (hint + 1).coerceAtMost(2) }
            // Q-10: the case in hand can always be finished; a NEW case (Next) waits behind the same time-up card as a new game, lesson or puzzle set
            if (idx + 1 < open.size) SoftButton("Next", icon = KidIcons.arrowForward) { state.tryStart(com.example.data.TimeGate.Kind.LESSON) { idx++; found = emptySet(); hint = 0; missChip = false; reason = null } }
            SoftButton("Leave", icon = KidIcons.home) { onExit() }
        }
    })
}

val detectiveCases = listOf(
    DetectiveCase("det-knight", "4k3/8/8/8/1p6/2N5/8/4K3 w - - 0 1", "Which white piece is unprotected?", "p1-knight1"),
    DetectiveCase("det-rook", "4k3/8/8/7r/8/8/7P/4K3 w - - 0 1", "Which white piece is unprotected?", "p1-rook1"),
    DetectiveCase("det-two", "4k3/8/8/7r/1p6/2N5/7P/4K3 w - - 0 1", "Which white pieces are unprotected? There may be more than one.", "p1-rook1"),
)
