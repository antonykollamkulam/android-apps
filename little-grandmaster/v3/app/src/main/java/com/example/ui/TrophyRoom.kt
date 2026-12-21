package com.example.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Totals
import com.example.engine.Ladder

@Composable
fun TrophyRoomScreen(state: AppState, onBack: (() -> Unit)? = null) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    val p = state.progress
    val all = Trophies.list(state).map { it.first }
    val stars = Totals.stars(p)
    val earned = Totals.trophiesEarned(p)
    val (tree, treeName) = Trophies.tree(stars)
    LazyVerticalGrid(GridCells.Adaptive(170.dp), Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) { TopBar("Trophies", onBack = onBack) {
            Text("$earned of ${all.size}", fontFamily = Nunito, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Kid.ink,
                modifier = Modifier.pressable { state.sayRequested("$earned of ${all.size} trophies. $stars stars") })
        } }
        item(span = { GridItemSpan(maxLineSpan) }) {
            KidCard(Modifier.fillMaxWidth(), color = Color(0xFFFFF8E1)) {
                Text("Scrapbook", style = MaterialTheme.typography.titleLarge)
                if (p.classLog.isEmpty() && p.trophies.isEmpty()) Text("Nothing dated yet. Lessons you finish from now on are written here with today's date.", color = Kid.ink, fontSize = 18.sp)
                var showAll by remember { mutableStateOf(false) }
                p.classLog.takeLast(if (showAll) 60 else 6).reversed().forEach { row ->
                    val bits = row.split("|")
                    val les = bits.getOrNull(0)?.let { state.content.lesson(it) }
                    Text(if (bits.size >= 4) "${com.example.data.Scrapbook.dayLabel(bits[1])} · ${les?.let { "${it.emoji} ${it.title}" } ?: "A class"} · ${bits[2]}★" else row, color = Kid.ink, fontSize = 18.sp)
                }
                // NEW-08: each entry is its own row with a small fixed-size board next to the words, so nothing can overlap.
                p.scrap.takeLast(if (showAll) 24 else 4).reversed().forEach { row ->
                    val bits = com.example.data.Scrapbook.parts(row)
                    if (bits != null) {
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            val pos = runCatching { com.example.chess.Position.fromFen(bits.third, false) }.getOrNull()
                            if (pos != null) Box(Modifier.size(112.dp)) { ChessBoard(pos, Modifier.fillMaxSize(), interactive = false, showCheck = false, animate = false) }
                            Column(Modifier.weight(1f)) {
                                Text("${com.example.data.Scrapbook.dayLabel(bits.first)} · ${bits.second}", color = Kid.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                Text("Final board", color = Kid.soft, fontSize = 16.sp)
                            }
                        }
                    }
                }
                if (p.scrap.size > 4 || p.classLog.size > 6) SoftButton(if (showAll) "Show fewer" else "Show everything (${p.scrap.size} boards, ${p.classLog.size} classes)") { showAll = !showAll }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            BoxWithConstraints { val narrow = maxWidth < 600.dp
            val content: @Composable (Modifier, Modifier, Modifier) -> Unit = { m1, m2, m3 ->
                KidCard(m1, color = Kid.tint(Color(0xFFE8F5E9))) {
                    Text("Your chess tree", style = MaterialTheme.typography.titleLarge)
                    Text(tree, fontSize = 64.sp); Text("$treeName · $stars stars", color = Kid.ink, fontSize = 18.sp)
                }
                KidCard(m2, color = Color(0xFFFFF3E0)) {
                    Text("Bots you beat", style = MaterialTheme.typography.titleLarge)
                    Text(Ladder.rungs.joinToString(" ") { if (p.maxLadderBeaten >= it.level) it.emoji else "❔" }.take(60), fontSize = 30.sp)
                    Text("Now playing: ${Ladder.rung(p.ladderLevel).name}", color = Kid.soft)
                }
                KidCard(m3, color = Color(0xFFE3F2FD)) {
                    Text("Streaks", style = MaterialTheme.typography.titleLarge)
                    Text("${p.streakDays} ${if (p.streakDays == 1) "day" else "days"}", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Kid.ink,
                        modifier = Modifier.pressable { state.sayRequested("${p.streakDays} ${if (p.streakDays == 1) "day" else "days"}") })
                    Text("Best ${p.bestPuzzleStreak} puzzles in a row", color = Kid.ink, fontSize = 18.sp,
                        modifier = Modifier.pressable { state.sayRequested("Best ${p.bestPuzzleStreak} puzzles in a row") })
                }
            }
            if (narrow) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { content(Modifier.fillMaxWidth(), Modifier.fillMaxWidth(), Modifier.fillMaxWidth()) }
            else Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { content(Modifier.weight(1f), Modifier.weight(1f), Modifier.weight(1f)) }
            }
        }
        for (group in all.map { it.group }.distinct()) {
            item(span = { GridItemSpan(maxLineSpan) }) { Text(group, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 10.dp)) }
            items(all.filter { it.group == group }, key = { it.id }) { t ->
                val got = t.id in p.trophies
                var clue by remember { mutableStateOf(false) }   // UI-52: picture + name; the clue only shows (and is spoken) when tapped
                KidCard(Modifier.fillMaxWidth().heightIn(min = 120.dp).alpha(if (got) 1f else 0.8f).pressable { clue = !clue; if (clue) state.sayRequested(if (got) "${t.title}. You earned it. ${t.how}" else "${t.title}. ${t.how}") }
                    .semantics { contentDescription = (if (got) "" else "Locked. ") + t.title + ". " + t.how }, color = if (got) Color(0xFFFFF8E1) else Color.White) {
                    if (got) Text(t.emoji, fontSize = 42.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                    else Icon(KidIcons.lock, null, Modifier.size(42.dp).align(Alignment.CenterHorizontally), tint = Kid.ink)
                    Text(t.title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    if (clue) Text(t.how, color = Kid.ink, fontSize = 18.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
