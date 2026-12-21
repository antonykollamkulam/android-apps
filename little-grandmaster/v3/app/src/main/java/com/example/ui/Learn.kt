package com.example.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.launch
import com.example.audio.Phrases
import com.example.data.Lesson
import com.example.data.MatePage
import com.example.data.Totals

/** Learn: the course map. Island markers per phase, a unit header card and a zigzag path of lessons per unit, a castle test at the end. */
@Composable
fun LearnScreen(state: AppState, onSession: () -> Unit = {}, onPage: (MatePage) -> Unit = {}, onOpen: (Lesson, Boolean) -> Unit) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    val p = state.progress
    val course = state.course
    val next = course.nextLesson(p)
    val scroll = rememberScrollState()
    val help = LocalKidHelp.current
    var columnTop by remember { mutableIntStateOf(0) }
    var nextY by remember { mutableIntStateOf(-1) }
    // N-04: a slim My board strip sits above the path (the 8 x 8 opens from it), so the next lesson stone is in view when Learn opens; only if it still would not be, the page scrolls just far enough
    var nextOff by remember { mutableIntStateOf(-1) }
    var scrolled by remember { mutableStateOf(false) }
    var boardOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(nextY, columnTop) {
        if (nextY >= 0 && nextOff < 0) nextOff = (nextY - columnTop).coerceAtLeast(0)
    }
    val stars = Totals.stars(p)
    val expanded = remember { mutableStateOf(setOf<String>()) }
    // N-12: the island tab that is lit is the island whose list is under the strip (or at the top of the screen once the strip has scrolled away), and tapping a tab scrolls to that island
    val markerY = remember { androidx.compose.runtime.mutableStateMapOf<Int, Int>() }
    var stripBottom by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val firstPhase = state.content.phases.firstOrNull { it.units.isNotEmpty() }?.id
    val visibleIsland by remember { derivedStateOf {
        val ref = maxOf(scroll.value, stripBottom) + 24
        markerY.entries.filter { it.value <= ref }.maxByOrNull { it.value }?.key ?: firstPhase
    } }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        // owner-approved design (option 1): on a tablet in landscape the map is a row of islands (not at the biggest fonts); everywhere else the vertical path below
        if (maxWidth >= 760.dp && maxWidth > maxHeight && maxHeight >= 600.dp && androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.3f) { LearnIsland(state, onPage, onOpen); return@BoxWithConstraints }
        val viewPx = with(androidx.compose.ui.platform.LocalDensity.current) { maxHeight.toPx() }
        LaunchedEffect(nextOff, viewPx) {
            if (nextOff >= 0 && !scrolled) { scrolled = true; if (nextOff > viewPx - 320f) scroll.scrollTo((nextOff - viewPx * 0.5f).toInt().coerceAtLeast(0)) }
        }
        Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 24.dp, vertical = 20.dp)
            .onGloballyPositioned { columnTop = it.positionInRoot().y.toInt() }) {
            TopBar("Learn", onHelp = help) {
                Row(Modifier.heightIn(min = 48.dp).background(Kid.tint(Color(0xFFFFF1C7)), RoundedCornerShape(50)).pressable(shape = RoundedCornerShape(50)) { state.sayRequested("$stars stars") }
                    .padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    KIcon(KidIcons.cStar, Kid.gold, 24.dp); Spacer(Modifier.width(6.dp))
                    Text("$stars stars", fontFamily = Nunito, fontSize = 20.sp, fontWeight = FontWeight.Black, color = Kid.ink)
                }
            }
            Spacer(Modifier.height(12.dp))
            if (boardOpen) {
                MyBoard(state, compact = true)   // owner decision: the 8 x 8 board of every lesson, opened from the strip
                Spacer(Modifier.height(8.dp))
                SoftButton("Hide my board") { boardOpen = false }
            } else MyBoardStrip(state) { boardOpen = true }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.onGloballyPositioned { stripBottom = it.positionInParent().y.toInt() + it.size.height }) {
                IslandStrip(state, next, selected = visibleIsland, onPick = { id -> markerY[id]?.let { y -> scope.launch { scroll.animateScrollTo((y - 8).coerceAtLeast(0)) } } })
            }
            Spacer(Modifier.height(8.dp))
            val gmNames = mapOf(2 to "Opening", 3 to "Middlegame", 4 to "Endgame")
            for (phase in state.content.phases) {
                if (phase.units.isEmpty()) continue
                val anyOpen = phase.units.any { course.unitUnlocked(p, it) }
                Box(Modifier.onGloballyPositioned { markerY[phase.id] = it.positionInParent().y.toInt() }) { IslandMarker(phase.id, phase.title, phase.emoji, anyOpen) }
                gmNames[phase.id]?.let { nm ->
                    val n = state.content.gmGamesNow.count { it.phase == phase.id }
                    if (n > 0) GmMarker(if (anyOpen) "$nm master games open!" else "Island ${phase.id} opens $n $nm master games", anyOpen)
                }
                for (uid in phase.units) {
                    val unit = state.content.unit(uid)
                    val open = course.unitUnlocked(p, uid)
                    val color = Color(unit.color)
                    val lessons = unit.lessons.mapNotNull { state.content.lesson(it) }
                    val doneCount = lessons.count { course.lessonDone(p, it) }
                    val passed = uid in p.masteryPassed
                    val showPath = !passed || uid in expanded.value
                    if (!showPath) {
                        Column(Modifier.fillMaxWidth().heightIn(min = 72.dp).softShadow(8.dp).clip(Kid.radius).background(Kid.card)
                            .pressable { expanded.value = expanded.value + uid }.padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                KIcon(KidIcons.check, Kid.meadowStrong, 28.dp); Spacer(Modifier.width(10.dp))
                                Text(unit.title, fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, lineHeight = 26.sp, color = Kid.ink, modifier = Modifier.weight(1f))
                            }
                            Text("✓ Done  ·  ↻ Play again", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Kid.meadowStrong)
                        }
                    } else {
                    UnitHeader(state, unit.title, unit.emoji, color, open, doneCount, lessons.size, passed,
                        testPill = if (!passed && open && course.canTestOut(p, uid) && lessons.any { !it.isMastery && !course.lessonDone(p, it) })
                            ({ onOpen(lessons.last { it.isMastery }, true) }) else null)
                    LessonPath(state, lessons, color, next, onNextPlaced = { y -> if (nextY < 0) nextY = y }, onOpen = onOpen)
                    if (passed) Text("Hide", Modifier.heightIn(min = 56.dp).wrapContentHeight(Alignment.CenterVertically).pressable { expanded.value = expanded.value - uid }.padding(horizontal = 4.dp),
                        fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = Kid.meadowStrong)
                    }
                    if (unit.pages != null) PageUnitStrip(state, unit.pages, color, open, onPage)
                    Spacer(Modifier.height(24.dp))
                }
            }
            Spacer(Modifier.height(96.dp))   // the last stone's name is never under the bottom bar (N-12)
        }
    }
}

@Composable
internal fun IslandStrip(state: AppState, next: Lesson?, selected: Int? = null, onPick: ((Int) -> Unit)? = null) {
    val phases = state.content.phases.filter { it.units.isNotEmpty() }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (phase in phases) {
            val open = phase.units.any { state.course.unitUnlocked(state.progress, it) }
            val current = if (selected != null) phase.id == selected else next != null && state.content.unit(next.unit).phase == phase.id
            Column(Modifier.widthIn(min = 88.dp).heightIn(min = 64.dp).clip(RoundedCornerShape(16.dp))
                .background(if (current) Kid.meadow else if (open) Kid.card else Kid.card2)
                .border(if (current) 0.dp else 1.dp, Kid.line, RoundedCornerShape(16.dp)).then(if (onPick != null) Modifier.pressable { onPick(phase.id) } else Modifier).padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${phase.id}", fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, color = if (current) Color.White else Kid.ink)
                val short = when (phase.id) { 1 -> "Pieces"; 2 -> "Openings"; 3 -> "Tactics"; 4 -> "Endings"; else -> "Play" }
                Text(short, fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, lineHeight = 22.sp,
                    color = if (current) Color.White else Kid.ink, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

@Composable
private fun IslandMarker(id: Int, title: String, emoji: String, open: Boolean) {
    Row(Modifier.padding(vertical = 10.dp).alpha(if (open) 1f else 0.6f), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).softShadow(6.dp, RoundedCornerShape(16.dp)).background(Kid.card, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
            Text("$id", fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, color = Kid.ink)
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text("ISLAND $id", fontFamily = Nunito, fontWeight = FontWeight.Black, fontSize = 18.sp, letterSpacing = 1.5.sp, color = Kid.ink)
            Text(title, style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
private fun GmMarker(text: String, open: Boolean) {
    Row(Modifier.padding(bottom = 12.dp).background(if (open) Kid.tint(Color(0xFFFCE4F1)) else Kid.card2, RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        KIcon(if (open) KidIcons.cCrown else KidIcons.lock, if (open) TabColors.MASTERS.color else Kid.soft, 22.dp); Spacer(Modifier.width(8.dp))
        Text(text, fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = if (open) TabColors.MASTERS.color else Kid.ink)
    }
}

@Composable
private fun UnitHeader(state: AppState, title: String, emoji: String, color: Color, open: Boolean, done: Int, total: Int, passed: Boolean, testPill: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth().softShadow(10.dp).clip(Kid.radius).background(if (open) Kid.card else Kid.card2).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).background(if (open) Kid.tint(color.copy(alpha = 0.16f).compositeOver(Color.White)) else Kid.locked, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                if (open) Text(emoji, fontSize = 30.sp) else KIcon(KidIcons.lock, Kid.lockedInk, 26.dp)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = if (open) Kid.ink else Kid.soft)
                Text(if (passed) "Test passed!" else "$done of $total", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = if (passed) Kid.meadowStrong else Kid.ink)
            }
            if (passed) KIcon(KidIcons.cCastle, Kid.gold, 32.dp)
        }
        val prog by animateFloatAsState(if (total == 0) 0f else done.toFloat() / total, spring(stiffness = 120f), label = "unit")
        Box(Modifier.fillMaxWidth().height(12.dp).background(Kid.line, RoundedCornerShape(50))) {
            Box(Modifier.fillMaxWidth(prog).fillMaxHeight().background(if (open) color else Kid.locked, RoundedCornerShape(50)))
        }
        if (testPill != null) Row(Modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.12f)).pressable(onClick = testPill)
            .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            KIcon(KidIcons.bolt, color, 20.dp); Spacer(Modifier.width(6.dp))
            Text("I know this! Take the test", color = color, fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
        }
    }
}

private val zig = listOf(0f, 0.55f, 0.85f, 0.55f, 0f, -0.55f, -0.85f, -0.55f)

/** Duolingo-style single-column zigzag path: gold done stones with a star badge, the current stone glows, locked stones carry a lock badge. */
@Composable
private fun LessonPath(state: AppState, lessons: List<Lesson>, color: Color, next: Lesson?, onNextPlaced: (Int) -> Unit, onOpen: (Lesson, Boolean) -> Unit) {
    val p = state.progress
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        val amp = ((maxWidth.value - 190f) / 2f).coerceIn(30f, 110f)
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            lessons.forEachIndexed { i, l ->
                val off = zig[i % zig.size] * amp
                if (i > 0) {
                    val prev = zig[(i - 1) % zig.size] * amp
                    Canvas(Modifier.fillMaxWidth().height(30.dp)) {
                        val cx = size.width / 2
                        val a = Offset(cx + prev.dp.toPx(), 0f); val b = Offset(cx + off.dp.toPx(), size.height)
                        val n = 4
                        for (k in 0..n) { val t = k / n.toFloat(); drawCircle(Kid.line, 4.dp.toPx(), Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)) }
                    }
                }
                val unlocked = state.course.lessonUnlocked(p, l)
                val done = state.course.lessonDone(p, l)
                val current = l.id == next?.id
                val stars = p.lessonStars[l.id] ?: 0
                Column(Modifier.offset(x = off.dp).width(180.dp).then(if (current) Modifier.onGloballyPositioned { onNextPlaced(it.positionInRoot().y.toInt()) } else Modifier),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    if (current) StartHereBubble()
                    PathNode(l, unlocked, done, current, stars, color) {
                        if (!unlocked) state.notice(if (l.isMastery) "Finish the lessons first, then take the test!" else "Finish the lesson before this one first!") else onOpen(l, false)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(if (l.isMastery) "Big test" else l.title, textAlign = TextAlign.Center, fontFamily = Nunito, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 3,
                        lineHeight = 24.sp, color = if (unlocked) Kid.ink else Kid.ink.copy(alpha = 0.7f))
                    if (done && !l.isMastery) StarRow(stars, size = 16)
                }
            }
        }
    }
}

@Composable
internal fun StartHereBubble() {
    val t = rememberInfiniteTransition(label = "bob")
    val dyAnim by t.animateFloat(0f, -6f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "dy")
    val dy = if (LocalReduceMotion.current) 0f else dyAnim
    Column(Modifier.graphicsLayer { translationY = dy * density }.padding(bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Start here!", Modifier.softShadow(6.dp, RoundedCornerShape(14.dp)).background(Kid.card, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
            fontFamily = Nunito, fontWeight = FontWeight.Black, fontSize = 20.sp, color = Kid.sky)
        Canvas(Modifier.size(16.dp, 8.dp)) { drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width / 2, size.height); close() }, Kid.card) }
    }
}

@Composable
private fun PathNode(l: Lesson, unlocked: Boolean, done: Boolean, current: Boolean, stars: Int, color: Color, onClick: () -> Unit) {
    val d = if (l.isMastery) 96.dp else 84.dp
    val bg = when { done -> Kid.gold; current -> Kid.sky; unlocked -> Kid.card; else -> Kid.locked }
    val glow = rememberInfiniteTransition(label = "glow")
    val gAnim by glow.animateFloat(0.25f, 0.6f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "g")
    val g = if (LocalReduceMotion.current) 0.45f else gAnim
    Box(Modifier.size(d + 20.dp), contentAlignment = Alignment.Center) {
        if (current) Box(Modifier.size(d + 20.dp).background(Kid.sky.copy(alpha = g * 0.45f), CircleShape))
        Box(Modifier.size(d).softShadow(if (unlocked) 10.dp else 0.dp, CircleShape).clip(CircleShape)
            .background(Brush.verticalGradient(listOf(bg, bg.copy(red = bg.red * 0.9f, green = bg.green * 0.9f, blue = bg.blue * 0.9f))))
            .border(if (unlocked && !done && !current) 4.dp else 0.dp, if (unlocked && !done && !current) color else Color.Transparent, CircleShape)
            .pressable(onClick = onClick).semantics { contentDescription = l.title + when { done -> ", done"; current -> ", start here"; !unlocked -> ", locked"; else -> "" } },
            contentAlignment = Alignment.Center) {
            when {
                l.isMastery -> KIcon(KidIcons.cCastle, if (done) Kid.onGold else if (unlocked) Color.White.takeIf { current } ?: color else Kid.lockedInk, 46.dp)
                !unlocked -> Text(l.emoji, fontSize = 34.sp, modifier = Modifier.alpha(0.35f))
                else -> Text(l.emoji, fontSize = 36.sp)
            }
        }
        val badgeMod = Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 8.dp).size(30.dp)
        if (done) Box(badgeMod.softShadow(4.dp, CircleShape).background(Kid.card, CircleShape), contentAlignment = Alignment.Center) { KIcon(KidIcons.cStar, Kid.gold, 20.dp) }
        else if (!unlocked) Box(badgeMod.background(Kid.ink, CircleShape), contentAlignment = Alignment.Center) { KIcon(KidIcons.lock, Color.White, 17.dp) }
    }
}

/** The checkmate-ladder pages of a page unit as a row of small stones, ending in the castle (all gate pages mastered). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun PageUnitStrip(state: AppState, kind: String, color: Color, unitOpen: Boolean, onPage: (MatePage) -> Unit) {
    val p = state.progress
    val core = state.content.matePages.filter { it.kind == kind && it.core }
    Spacer(Modifier.height(8.dp))
    // N-12: the stones wrap onto more rows instead of running off the edge, and each name has room for its longest word at the current font (no mid-word breaks, no clipped names)
    val fsP = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f, 1.7f)
    val itemW = 100.dp * fsP
    androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (pg in core) {
            val open = unitOpen && state.course.pageUnlocked(p, pg)
            val mastered = p.pageMastered(pg.id)
            val half = (p.pageGoodDays[pg.id]?.size ?: 0) == 1
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(itemW)) {
                Box(Modifier.size(60.dp).softShadow(if (open) 6.dp else 0.dp, CircleShape).background(when { mastered -> Kid.gold; open -> Kid.card; else -> Kid.locked }, CircleShape)
                    .border(3.dp, if (open && !mastered) color else Color.Transparent, CircleShape)
                    .pressable { if (open) onPage(pg) else state.notice("Finish the lessons and pages before this one first!") }, contentAlignment = Alignment.Center) {
                    if (!open) KIcon(KidIcons.lock, Kid.lockedInk, 24.dp) else Text(pg.emoji, fontSize = 26.sp)
                }
                Text(if (mastered) "Done" else if (half) "1 of 2" else pg.title, fontSize = 18.sp, textAlign = TextAlign.Center, maxLines = 3, color = Kid.ink, modifier = Modifier.testTag("pageStoneLabel"))
            }
        }
        val passed = core.isNotEmpty() && core.all { p.pageMastered(it.id) }
        Box(Modifier.height(60.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) { KIcon(KidIcons.cCastle, if (passed) Kid.gold else Kid.locked, 40.dp) }
    }
    Spacer(Modifier.height(8.dp))
    Text("Pages done: ${core.count { p.pageMastered(it.id) }} of ${core.size}. Each page needs 11 of 12 right, on two different days.", color = Kid.ink, fontSize = 20.sp)
}

/** Guard for starting a new lesson under the pace's daily limit. Replays and mastery checks are always allowed. */
fun canStartNew(state: AppState, l: Lesson): Boolean {
    val p = state.progress
    if (l.isMastery || state.course.lessonDone(p, l)) return true
    return p.lessonsToday < p.pace.newLessons + p.extraLessonsToday
}
