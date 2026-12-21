package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Lesson
import com.example.data.MatePage
import com.example.data.Totals

/**
 * The Learn map for tablets in landscape (owner-approved 3.2.2 design, option 1 "island", UI-26): the units of one island are side by side,
 * each a left-to-right wave of stones; the current stone is centred and big; swipe sideways for the next unit. The five islands in the strip
 * at the top are buttons that jump to that island. Phones and portrait keep the vertical path (Learn.kt).
 */
@Composable
fun LearnIsland(state: AppState, onPage: (MatePage) -> Unit, onOpen: (Lesson, Boolean) -> Unit) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    val p = state.progress
    val course = state.course
    val next = course.nextLesson(p)
    val stars = Totals.stars(p)
    val curUnit = next?.unit ?: state.content.phases.first { it.units.isNotEmpty() }.units.first()
    val curPhase = state.content.phases.first { curUnit in it.units }
    var sel by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(curPhase.id) }
    val phase = state.content.phases.firstOrNull { it.id == sel && it.units.isNotEmpty() } ?: curPhase
    val gmNames = mapOf(2 to "Opening", 3 to "Middlegame", 4 to "Endgame")
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val short = maxHeight < 520.dp
        Column(Modifier.fillMaxSize().padding(horizontal = if (short) 12.dp else 20.dp, vertical = if (short) 8.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(if (short) 6.dp else 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Learn", style = if (short) androidx.compose.material3.MaterialTheme.typography.headlineMedium else androidx.compose.material3.MaterialTheme.typography.headlineLarge, color = Kid.ink)
                Row(Modifier.heightIn(min = 56.dp).background(Kid.card, RoundedCornerShape(50)).border(1.5.dp, Kid.line, RoundedCornerShape(50)).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(phase.emoji, fontSize = 26.sp)
                    Text("Island ${phase.id}", fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, color = Kid.ink, maxLines = 1)
                }
                Spacer(Modifier.weight(1f))
                gmNames[phase.id]?.let { nm ->
                    val n = state.content.gmGamesNow.count { it.phase == phase.id }
                    val anyOpen = phase.units.any { state.course.unitUnlocked(p, it) }
                    if (n > 0 && !short) Row(Modifier.heightIn(min = 56.dp).background(if (anyOpen) Kid.tint(Color(0xFFFCE4F1)) else Kid.card2, RoundedCornerShape(50)).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        KIcon(if (anyOpen) KidIcons.cCrown else KidIcons.lock, if (anyOpen) TabColors.MASTERS.color else Kid.soft, 22.dp); Spacer(Modifier.width(8.dp))
                        Text(if (anyOpen) "$nm master games open!" else "Opens $n $nm master games", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = if (anyOpen) TabColors.MASTERS.color else Kid.ink, maxLines = 1)
                    }
                }
                Row(Modifier.heightIn(min = 56.dp).background(Kid.tint(Color(0xFFFFF1C7)), RoundedCornerShape(50)).pressable(shape = RoundedCornerShape(50)) { state.sayRequested("$stars stars") }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    KIcon(KidIcons.cStar, Kid.gold, 26.dp); Spacer(Modifier.width(6.dp))
                    Text("$stars", fontFamily = Nunito, fontSize = 22.sp, fontWeight = FontWeight.Black, color = Kid.ink)
                }
                HelpButton(onClick = LocalKidHelp.current)
            }
            // the other islands: five pictures with one word each
            if (!short) IslandStrip(state, next, selected = phase.id, onPick = { sel = it })
            // the 8 x 8 "My board" fills the right-hand side of the map (owner decision), so the tablet screen is not left half empty (Q-07)
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                IslandRow(state, phase.units, next, Modifier.weight(1f).fillMaxHeight(), short, onPage, onOpen, key = phase.id)
                BoxWithConstraints(Modifier.fillMaxHeight()) {   // measured BEFORE the scroll, which would report an unbounded height
                    val cell = (((maxHeight - (if (short) 190.dp else 250.dp)) / 8) - 4.dp).coerceIn(22.dp, 46.dp)   // as big as the screen allows
                    Box(Modifier.fillMaxHeight().verticalScroll(rememberScrollState())) {
                        MyBoard(state, compact = short, modifier = Modifier.width(cell * 8 + 28.dp + 40.dp), cellSize = cell)
                    }
                }
            }
        }
    }
}

private data class StoneInfo(val l: Lesson, val unlocked: Boolean, val done: Boolean, val current: Boolean, val stars: Int)

@Composable
private fun Stone(s: StoneInfo, size: Dp, color: Color, onClick: () -> Unit) {
    val bg = when { s.done -> Kid.gold; s.current -> Kid.sky; s.unlocked -> Kid.card; else -> Kid.locked }
    Box(Modifier.size(size + 18.dp), contentAlignment = Alignment.Center) {
        if (s.current) Box(Modifier.size(size + 18.dp).background(Kid.sky.copy(alpha = 0.25f), CircleShape))
        Box(Modifier.size(size).softShadow(if (s.unlocked) 10.dp else 0.dp, CircleShape).clip(CircleShape)
            .background(Brush.verticalGradient(listOf(bg, bg.copy(red = bg.red * 0.9f, green = bg.green * 0.9f, blue = bg.blue * 0.9f))))
            .border(if (s.unlocked && !s.done && !s.current) 4.dp else 0.dp, if (s.unlocked && !s.done && !s.current) color else Color.Transparent, CircleShape)
            .pressable(onClick = onClick).semantics { contentDescription = s.l.title + when { s.done -> ", done"; s.current -> ", start here"; !s.unlocked -> ", locked"; else -> "" } }, contentAlignment = Alignment.Center) {
            when {
                s.l.isMastery -> KIcon(KidIcons.cCastle, if (s.done) Kid.onGold else if (s.current) Color.White else if (s.unlocked) color else Kid.lockedInk, size * 0.5f)
                !s.unlocked -> Text(s.l.emoji, fontSize = (size.value * 0.4f).sp, modifier = Modifier.alpha(0.45f))
                else -> Text(s.l.emoji, fontSize = (size.value * 0.42f).sp)
            }
        }
        val badge = Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 6.dp).size(30.dp)
        if (s.done) Box(badge.softShadow(4.dp, CircleShape).background(Kid.card, CircleShape), contentAlignment = Alignment.Center) { KIcon(KidIcons.cStar, Kid.gold, 20.dp) }
        else if (!s.unlocked) Box(badge.background(Kid.ink, CircleShape), contentAlignment = Alignment.Center) { KIcon(KidIcons.lock, Color.White, 17.dp) }
    }
}

@Composable
private fun StoneLabel(s: StoneInfo, width: Dp) {
    Column(Modifier.width(width), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (s.l.isMastery) "Big test" else s.l.title, textAlign = TextAlign.Center, fontFamily = Nunito, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 3, lineHeight = 23.sp,
            color = if (s.unlocked) Kid.ink else Kid.ink.copy(alpha = 0.75f))
        if (s.done && !s.l.isMastery) StarRow(s.stars, size = 16)
    }
}

@Composable
private fun UnitBar(state: AppState, uid: String, done: Int, total: Int, passed: Boolean, open: Boolean, canTest: Boolean, modifier: Modifier, onTest: () -> Unit) {
    val u = state.content.unit(uid)
    val color = Color(u.color)
    Row(modifier.heightIn(min = 72.dp).softShadow(8.dp).clip(Kid.radius).background(if (open) Kid.card else Kid.card2).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(52.dp).background(if (open) Kid.tint(color.copy(alpha = 0.16f).compositeOver(Color.White)) else Kid.locked, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
            if (open) Text(u.emoji, fontSize = 28.sp) else KIcon(KidIcons.lock, Kid.lockedInk, 26.dp)
        }
        Column(Modifier.weight(1f)) {
            Text(u.title, fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 26.sp, color = if (open) Kid.ink else Kid.soft, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(if (passed) "Test passed!" else "$done of $total", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = if (passed) Kid.meadowStrong else Kid.ink, maxLines = 1)
        }
        if (canTest) Row(Modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.14f)).pressable(onClick = onTest).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            KIcon(KidIcons.bolt, color, 22.dp); Spacer(Modifier.width(6.dp))
            Text("Test", color = color, fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, maxLines = 1)
        }
        if (passed) KIcon(KidIcons.cCastle, Kid.gold, 34.dp)
    }
}

private fun infos(state: AppState, uid: String, next: Lesson?): List<StoneInfo> {
    val p = state.progress
    return state.content.unit(uid).lessons.mapNotNull { state.content.lesson(it) }.map { l ->
        StoneInfo(l, state.course.lessonUnlocked(p, l), state.course.lessonDone(p, l), l.id == next?.id, p.lessonStars[l.id] ?: 0)
    }
}

/** Option 1: islands side by side, each a wave of stones. The current stone is centred when the screen opens. */
@Composable
private fun IslandRow(state: AppState, units: List<String>, next: Lesson?, modifier: Modifier, short: Boolean, onPage: (MatePage) -> Unit, onOpen: (Lesson, Boolean) -> Unit, key: Int) {
    val p = state.progress
    val dens = LocalDensity.current
    BoxWithConstraints(modifier) {
        val vw = maxWidth
        val bubble = if (short) 44.dp else 56.dp
        // owner review: the stones take the height the screen gives (no empty band above the unit header); the row starts right under the tabs
        val S = if (short) 72.dp else ((maxHeight - (80.dp + bubble + 18.dp + 100.dp)) / 1.72f).coerceIn(96.dp, 136.dp)
        val stride = S + if (short) 40.dp else (S * 0.5f).coerceAtLeast(54.dp)
        val amp = if (short) 14.dp else S * 0.36f
        val topPad = 0.dp
        // x of the current stone from the left edge of the row
        var x = 0.dp; var curX = 0.dp
        for (uid in units) { val st = infos(state, uid, next); val w = maxOf(stride * st.size, 360.dp); st.forEachIndexed { i, s -> if (s.current) curX = x + stride * i + stride / 2 }; x += w + 28.dp }
        val scroll = androidx.compose.runtime.key(key) { rememberScrollState(with(dens) { (curX - vw / 2).coerceAtLeast(0.dp).roundToPx() }) }
        var ux = 0.dp
        Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxHeight().horizontalScroll(scroll).verticalScroll(rememberScrollState()).padding(top = topPad), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            for (uid in units) {
                val st = infos(state, uid, next)
                val open = state.course.unitUnlocked(p, uid)
                val passed = uid in p.masteryPassed
                val color = Color(state.content.unit(uid).color)
                val w = maxOf(stride * st.size, 360.dp)
                val unitStart = ux; ux += w + 28.dp
                val shift = with(dens) { (scroll.value.toDp() - unitStart).coerceIn(0.dp, (w - 330.dp).coerceAtLeast(0.dp)) }
                val canTest = !passed && open && state.course.canTestOut(p, uid) && st.any { !it.l.isMastery && !it.done }
                Column(Modifier.width(w), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    UnitBar(state, uid, st.count { it.done }, st.size, passed, open, canTest, Modifier.fillMaxWidth().padding(start = shift), onTest = { st.lastOrNull { it.l.isMastery }?.let { m -> onOpen(m.l, true) } })
                    val stage = bubble + amp * 2 + S + 18.dp + 100.dp
                    val pages = state.content.unit(uid).pages
                    Box(Modifier.fillMaxWidth().height(stage)) {
                        Canvas(Modifier.fillMaxSize()) {
                            val pts = st.indices.map { i -> Offset((stride * i + stride / 2).toPx(), (bubble + amp + S / 2 + 9.dp + (if (i % 2 == 0) -amp else amp)).toPx()) }
                            for (i in 1 until pts.size) { val a = pts[i - 1]; val b = pts[i]; for (k in 1..5) { val t = k / 6f; drawCircle(Kid.lockedInk.copy(alpha = 0.55f), 4.dp.toPx(), Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)) } }
                        }
                        st.forEachIndexed { i, s ->
                            val big = if (s.current) S * 1.2f else S
                            val cy = bubble + amp + S / 2 + 9.dp + (if (i % 2 == 0) -amp else amp)
                            Column(Modifier.offset(x = stride * i + stride / 2 - stride / 2, y = cy - big / 2 - 9.dp - (if (s.current) bubble else 0.dp)).width(stride), horizontalAlignment = Alignment.CenterHorizontally) {
                                if (s.current) StartHereBubble()
                                Stone(s, big, color) { if (!s.unlocked) state.notice(if (s.l.isMastery) "Finish the lessons first, then take the test!" else "Finish the lesson before this one first!") else onOpen(s.l, false) }
                                StoneLabel(s, stride - 6.dp)
                            }
                        }
                    }
                    if (pages != null) PageUnitStrip(state, pages, color, open, onPage)
                }
            }
        }
        // a fade and an arrow at the edge say "there is more this way": the next unit is never just cut off
        if (scroll.value < scroll.maxValue - 8) Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(88.dp).testTag("moreUnitsCue").background(Brush.horizontalGradient(listOf(Color.Transparent, Kid.bg))), contentAlignment = Alignment.CenterEnd) {
            Text("›", fontSize = 56.sp, fontWeight = FontWeight.Black, color = Kid.soft, modifier = Modifier.padding(end = 8.dp))
        }
        if (scroll.value > 8) Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().width(56.dp).testTag("lessUnitsCue").background(Brush.horizontalGradient(listOf(Kid.bg, Color.Transparent))), contentAlignment = Alignment.CenterStart) {
            Text("‹", fontSize = 56.sp, fontWeight = FontWeight.Black, color = Kid.soft, modifier = Modifier.padding(start = 6.dp))
        }
        }
    }
}
