package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.chess.P
import com.example.chess.Position

/** Pieces of [color] that are no longer on the board (types, most valuable first). A promoted pawn never shows as "extra". */
fun capturedOf(pos: Position, color: Int): List<Int> {
    val have = IntArray(7)
    for (s in 0 until 64) { val p = pos.at(s); if (p != 0 && P.color(p) == color) have[P.type(p)]++ }
    val start = intArrayOf(0, 8, 2, 2, 2, 1, 1)
    val out = ArrayList<Int>()
    for (t in intArrayOf(P.QUEEN, P.ROOK, P.BISHOP, P.KNIGHT, P.PAWN)) repeat((start[t] - have[t]).coerceAtLeast(0)) { out += t }
    return out
}

internal fun glyph(type: Int) = when (type) { P.QUEEN -> "♛"; P.ROOK -> "♜"; P.BISHOP -> "♝"; P.KNIGHT -> "♞"; else -> "♟" } + "\uFE0E"
private fun word(type: Int) = when (type) { P.QUEEN -> "queen"; P.ROOK -> "rook"; P.BISHOP -> "bishop"; P.KNIGHT -> "knight"; else -> "pawn" }

/** UI-29: instead of "1. e4 e5 2. Nf3" (letters a 7-year-old cannot read) the game panel shows the pieces each side has taken. */
@Composable
fun CapturedTray(pos: Position, kidColor: Int, modifier: Modifier = Modifier, mineLabel: String = "You took", theirsLabel: String = "Taken from you") {
    val mine = capturedOf(pos, 1 - kidColor)    // enemy pieces I have taken
    val theirs = capturedOf(pos, kidColor)
    if (mine.isEmpty() && theirs.isEmpty()) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((who, list) in listOf(mineLabel to mine, theirsLabel to theirs)) {
            if (list.isEmpty()) continue
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = who + ": " + list.joinToString(", ") { word(it) } }) {
                Text(who, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Kid.soft)
                Text(list.joinToString("") { glyph(it) }, fontSize = 28.sp, color = Kid.ink, letterSpacing = 2.sp)
            }
        }
    }
}

/** UI-11: a big clock pill with a king glyph for the side (no "White"/"Black" words). The side to move is lit; under a minute it turns red. */
@Composable
fun ClockPill(black: Boolean, seconds: Int, active: Boolean, modifier: Modifier = Modifier) {
    val low = seconds < 60
    val accent = if (low) Kid.pink else TabColors.PLAY.color
    val txt = "${seconds / 60}:${"%02d".format(seconds % 60)}"
    androidx.compose.foundation.layout.Row(
        modifier.heightIn(min = 56.dp).androidxClip().background(if (active) Kid.tint(accent.copy(alpha = 0.16f).compositeOver(androidx.compose.ui.graphics.Color.White)) else Kid.card2)
            .border(if (active) 3.dp else 1.5.dp, if (active) accent else Kid.line, androidx.compose.foundation.shape.RoundedCornerShape(50))
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .semantics(mergeDescendants = true) { contentDescription = (if (black) "Black" else "White") + " clock " + txt + if (active) ", running" else "" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (black) "♚\uFE0E" else "♔\uFE0E", fontSize = 28.sp, color = Kid.ink)
        Text(txt, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = if (low) Kid.pink else Kid.ink, maxLines = 1, softWrap = false)
    }
}
private fun Modifier.androidxClip(): Modifier = this.clip(androidx.compose.foundation.shape.RoundedCornerShape(50))


/**
 * Tablet panel filler: the last moves as a picture strip (piece, from -> to), newest first, so the big empty part of the panel tells the child
 * what just happened without a column of letters (UI-29 stays: no "1. e4 e5").
 */
@Composable
fun MoveStory(game: com.example.chess.Game, modifier: Modifier = Modifier, max: Int = 6, ply: Int = game.ply, fitHeight: Boolean = false) {   // `ply` is passed by the caller: the Game object is the same instance after a move, so it alone would not redraw
    val n = ply
    if (n == 0) return
    if (!fitHeight) { MoveStoryCard(game, n, max, modifier); return }
    // fitHeight: as many of the last moves as the free height holds (owner review: the tablet's empty half shows the move list)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val fs = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
        val rows = ((maxHeight - 52.dp * fs) / (38.dp * fs)).toInt().coerceAtMost(14)
        if (rows >= 1) MoveStoryCard(game, n, minOf(rows, n), Modifier, compact = true)
    }
}

@Composable
private fun MoveStoryCard(game: com.example.chess.Game, n: Int, max: Int, modifier: Modifier, compact: Boolean = false) {
    Column(modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)).background(Kid.card).padding(if (compact) 10.dp else 14.dp).testTag("moveStory"), verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)) {
        Text("Last moves", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Kid.soft)
        for (i in n - 1 downTo maxOf(0, n - max)) {
            val before = game.positionAt(i); val m = game.moves[i]
            val white = P.color(before.at(m.from)) == 0
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (white) "⚪" else "⚫", fontSize = 18.sp)
                Text(glyph(P.type(before.at(m.from))), fontSize = if (compact) 24.sp else 28.sp, color = Kid.ink)
                Text(com.example.chess.Sq.name(m.from) + "  →  " + com.example.chess.Sq.name(m.to), fontSize = if (compact) 20.sp else 22.sp, fontWeight = FontWeight.ExtraBold, color = Kid.ink)
                if (before.at(m.to) != 0) Text("took " + word(P.type(before.at(m.to))), fontSize = 18.sp, color = Kid.pink, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** A short, plain reminder in the empty part of a roomy panel. */
@Composable
fun CoachTip(text: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)).background(Kid.tint(androidx.compose.ui.graphics.Color(0xFFFFF3C4))).padding(14.dp).testTag("coachTip"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("🦉", fontSize = 32.sp)
        Text(text, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Kid.ink)
    }
}
