package com.example.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.Phrases
import com.example.data.Course
import com.example.data.Lesson
import com.example.data.Totals

internal val sessionIcons: List<Pair<() -> ImageVector, String>> = listOf(
    { KidIcons.refresh } to "Warm-up", { KidIcons.menuBook } to "Lesson",
    { KidIcons.extension } to "Puzzles", { KidIcons.cKnight } to "Game", { KidIcons.cStar } to "Stars")


@Composable
internal fun DailyCard(state: AppState, onPuzzles: () -> Unit) {
    val p = state.progress
    val fresh = p.dailyDay == com.example.data.Course.epochDay() && p.dailyIds.isNotEmpty()
    val daily = if (fresh) p.dailyIds.toList() else List(3) { "" }
    val solved = if (fresh) daily.count { it in p.dailyDone } else 0
    val accent = TabColors.PUZZLES.color
    KidCard(Modifier.fillMaxWidth(), onClick = onPuzzles) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            KIcon(KidIcons.calendarMonth, accent, 30.dp); Spacer(Modifier.width(12.dp))
            Text("Daily puzzles", fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 25.sp, color = Kid.ink, modifier = Modifier.weight(1f))
            Text("$solved of ${daily.size}", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = Kid.soft)
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val n = daily.size.coerceAtLeast(3)
            for (i in 0 until minOf(n, 3)) {
                val state2 = when { i < solved -> 0; i == solved -> 1; else -> 2 }
                val label = when (state2) { 0 -> "Solved"; 1 -> "Next"; else -> "Later" }
                // UI-51: pictures only: green check = solved, outlined puzzle piece = next, grey = later
                Column(Modifier.weight(1f).heightIn(min = 88.dp).clip(RoundedCornerShape(20.dp)).semantics(mergeDescendants = true) { contentDescription = label }
                    .background(when (state2) { 0 -> Kid.meadow; 1 -> Kid.card; else -> TabColors.PUZZLES.tintColor })
                    .then(if (state2 == 1) Modifier.border(3.dp, accent, RoundedCornerShape(20.dp)) else Modifier),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    KIcon(if (state2 == 0) KidIcons.check else KidIcons.extensionFill, if (state2 == 0) Color.White else if (state2 == 1) accent else Kid.lockedInk, 38.dp)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        WeekDots(state)
    }
}

/** Monday-to-Sunday dots for this week: gold check = played, ring = today, dashed = missed. */
@Composable
internal fun WeekDots(state: AppState) {
    val p = state.progress
    val today = Course.epochDay()
    val dow = (((today + 3) % 7 + 7) % 7 + 1).toInt()   // 1 = Monday (1970-01-01 was a Thursday)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su").forEachIndexed { i, d ->
            val day = today - (dow - 1) + i
            val played = day in p.activeDays
            val full = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")[i]
            Column(Modifier.pressable { state.sayRequested(full + if (played) ", you played" else "") }.semantics(mergeDescendants = true) { contentDescription = full + if (played) ", played" else if (day == today) ", today" else "" },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(38.dp).clip(CircleShape).background(when { played -> Kid.gold; day == today -> Kid.card; else -> Kid.card2 })
                    .then(if (day == today && !played) Modifier.border(3.dp, Kid.meadow, CircleShape) else Modifier), contentAlignment = Alignment.Center) {
                    if (played) KIcon(KidIcons.check, Kid.onGold, 22.dp) else if (day == today) KIcon(KidIcons.today, Kid.meadow, 20.dp)
                }
                Text(d, fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = Kid.ink)
            }
        }
    }
}

/**
 * Home (owner-approved 3.2.2 design A, UI-20 remainder): Home that never scrolls. Every block gets a share of the height (weights), nothing is hidden below the fold,
 * "?" and the two streak chips share the title row, and the Grown-ups key + time pill stay where they always are (rail / bottom bar).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(state: AppState, onStart: () -> Unit, onLesson: (Lesson) -> Unit, onPuzzles: () -> Unit, onTrophies: () -> Unit, onParents: () -> Unit, onMasters: () -> Unit = {}, onContinue: (String) -> Unit = {},
               gearModifier: Modifier = Modifier, heroModifier: Modifier = Modifier, helpModifier: Modifier = Modifier,
               scrollBoardIntoView: Boolean = false) {   // onParents / onMasters / gearModifier / scrollBoardIntoView: kept for callers; the Grown-ups key and Masters live in the rail / bar
    @Suppress("UNUSED_VARIABLE") val v = state.version
    val p = state.progress
    val next = state.course.nextLesson(p)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val mw = maxWidth; val mh = maxHeight
        val land = mw > mh
        val short = mh < 520.dp
        val pad = if (short) 12.dp else 20.dp
        val gap = if (short) 10.dp else 16.dp
        // Home does not scroll. Only when the font is so big that the cards cannot keep their words on a phone-size screen (font > 1.3) the cards are laid out
        // on a taller page (same proportions) and the page scrolls, so Start and every word stay whole.
        val fs = androidx.compose.ui.platform.LocalDensity.current.fontScale
        val fsf = maxOf(1f, fs / 1.15f)
        // Q-02: a short phone window (or a bigger font) gets a taller page that scrolls a little, so the hero keeps the 56 dp Start button whole
        val page = when {
            // N-18: a wide tablet on its side (up to font 1.5) keeps the whole Home on one screen; only a phone-size window gets the taller scrolling page
            land -> if (fs > 1.15f && (mw < 600.dp || (mh < 700.dp && !(mw >= 900.dp && fs <= 1.5f)))) mh * fsf else mh
            mw < 600.dp -> maxOf(mh, 790.dp * minOf(fsf, 1.5f))
            else -> if (fs > 1.15f && mh < 700.dp) mh * fsf else mh
        }
        Column(Modifier.fillMaxSize().then(if (page > mh) Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()) else Modifier)) {
        // phone on its side at a big font: the first screen is the title row and the hero with Start; the other cards follow below (Q-02, Q-16)
        val landBig = land && page > mh
        Column(Modifier.fillMaxWidth().then(if (landBig) Modifier else Modifier.height(page)).padding(horizontal = pad, vertical = if (short) 8.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(gap)) {
            if (landBig) FixedHero(state, next, short, Modifier.fillMaxWidth().height(maxOf(mh - 16.dp, 330.dp)).then(heroModifier), onStart, onLesson)   // Start is on the first screen; the title row follows
            FixedTopRow(state, short, trophyChip = short && land, title = land || mw >= 500.dp, onTrophies = onTrophies, helpModifier = helpModifier)
            if (landBig) {
                FixedDaily(state, short, Modifier.fillMaxWidth().height(230.dp), onPuzzles)
                FixedContinueOrBoard(state, true, Modifier.fillMaxWidth().height(200.dp), onContinue)
                FixedTrophies(state, true, Modifier.fillMaxWidth().height(110.dp), onTrophies, slim = true)
            } else if (land) Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(gap)) {
                FixedHero(state, next, short, Modifier.weight(1.15f).fillMaxHeight().then(heroModifier), onStart, onLesson)
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    FixedDaily(state, short, Modifier.weight(1.25f).fillMaxWidth(), onPuzzles)
                    FixedContinueOrBoard(state, short, Modifier.weight(1f).fillMaxWidth(), onContinue)
                    if (!short) FixedTrophies(state, short, Modifier.weight(0.7f).fillMaxWidth(), onTrophies)
                }
            } else {
                FixedHero(state, next, short, Modifier.weight(1.3f).fillMaxWidth().then(heroModifier), onStart, onLesson)
                FixedDaily(state, short, Modifier.weight(0.85f).fillMaxWidth(), onPuzzles)
                if (mw < 500.dp || fs > 1.3f) {   // narrow or big font: Continue above a slim Trophies row, so no word is cut
                    FixedContinueOrBoard(state, true, Modifier.weight(0.7f).fillMaxWidth(), onContinue)
                    FixedTrophies(state, true, Modifier.weight(0.38f).fillMaxWidth(), onTrophies, slim = true)
                } else Row(Modifier.fillMaxWidth().weight(0.75f), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    FixedContinueOrBoard(state, true, Modifier.weight(1.5f).fillMaxHeight(), onContinue)
                    FixedTrophies(state, true, Modifier.weight(1f).fillMaxHeight(), onTrophies)
                }
            }
        }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FixedTopRow(state: AppState, short: Boolean, trophyChip: Boolean = false, title: Boolean = true, onTrophies: () -> Unit = {}, helpModifier: Modifier = Modifier) {
    val p = state.progress
    FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
        if (title) Text("Home", style = if (short) androidx.compose.material3.MaterialTheme.typography.headlineMedium else androidx.compose.material3.MaterialTheme.typography.headlineLarge, color = Kid.ink, modifier = Modifier.weight(1f), maxLines = 1)
        StatChip(KidIcons.localFireDepartment, Color(0xFFD9560B), "${p.streakDays}", if (p.streakDays == 1) "day" else "days") { state.sayRequested("${p.streakDays} ${if (p.streakDays == 1) "day" else "days"} in a row") }
        StatChip(KidIcons.bolt, Color(0xFFB7791F), "${p.puzzleStreak}", "in a row") { state.sayRequested("${p.puzzleStreak} puzzles in a row") }
        if (trophyChip) StatChip(KidIcons.trophy, Color(0xFFB7791F), "${Totals.trophiesEarned(p)}", "trophies") { onTrophies() }
        HelpButton(helpModifier, onClick = LocalKidHelp.current)
    }
}

@Composable
private fun FixedHero(state: AppState, next: Lesson?, short: Boolean, modifier: Modifier, onStart: () -> Unit, onLesson: (Lesson) -> Unit) {
    val p = state.progress
    val sessionsLeft = (p.pace.sessions - p.sessionsToday).coerceAtLeast(0)
    // between lessons the child may be working through a unit of mate pages (Polgar/Steps); that is today's chess, not "all done"
    val pageUnit = if (next != null) null else state.content.units.firstOrNull { it.pages != null && it.id !in p.masteryPassed && state.course.unitUnlocked(p, it.id) }
    val title = next?.title ?: pageUnit?.title ?: "All lessons done!"
    BoxWithConstraints(modifier.testTag("heroCard").softShadow(18.dp, RoundedCornerShape(32.dp)).clip(RoundedCornerShape(32.dp)).background(Brush.linearGradient(listOf(Color(0xFF45A066), Color(0xFF2F7347))))) {
        val fs = androidx.compose.ui.platform.LocalDensity.current.fontScale
        // the full hero (session line, labelled steps) needs about 400 dp at the normal font size; below that the short hero keeps Start whole
        val compact = maxHeight < 430.dp * fs.coerceIn(1f, 1.6f)
        val narrowHero = maxWidth < 440.dp
        val heroH = maxHeight
        val showSession = !compact || (maxWidth >= 480.dp && maxHeight >= 260.dp * fs.coerceIn(1f, 1.6f))
        // QA UI-A: the mascot never sits on the Start / "Just the lesson" keys: it is only drawn where there is free width beside them, and not at big fonts on a phone
        val startRowW = (if (narrowHero) 150.dp else 190.dp) + 12.dp + 56.dp
        val roomBesideKeys = maxWidth - 48.dp - startRowW
        val big = !compact && maxHeight >= 520.dp && maxWidth > 560.dp && roomBesideKeys >= 190.dp
        // design critique: on a roomy tablet hero the knight grows with the card instead of floating in empty green
        val knight = if (big) minOf(maxWidth * 0.3f, maxHeight * 0.27f, 190.dp).coerceAtLeast(150.dp)   /* owner review: fully inside the card, clear of the steps row and Start */
            else if (!compact && fs <= 1.25f && roomBesideKeys >= 84.dp) minOf(96.dp, roomBesideKeys - 14.dp) else 0.dp   // never over "Just the lesson" (it is tilted, so a margin stays)
        // every step named when each has room for its word; on a roomy tablet hero the steps sit in the middle of the card at full width
        val knightRoom = if (knight > 0.dp && !big) knight + 12.dp else 0.dp   // N-07: the steps row stops short of the mascot, so it never covers a step label
        val stepsW = maxWidth - 48.dp - knightRoom
        val tallHero = maxHeight > 380.dp && stepsW / 5 > 84.dp * fs
        // a tall hero at a big font (tablet landscape): the labelled steps sit in the middle of the card instead of leaving a green void
        val midSteps = compact && fs > 1.3f && heroH >= 380.dp && maxWidth >= 600.dp
        if (knight > 0.dp) /* Q-06: inset, never over the card corner */ Box(Modifier.align(Alignment.BottomEnd).padding(end = 24.dp, bottom = 24.dp).rotate(-8f)) {
            Image(painterResource(com.example.R.drawable.brand_super_knight), null, contentScale = ContentScale.Crop,
                modifier = Modifier.testTag("heroMascot").size(knight).softShadow(14.dp, RoundedCornerShape(30.dp)).clip(RoundedCornerShape(30.dp)).border(5.dp, Color.White, RoundedCornerShape(30.dp)))
        }
        val steps: @Composable (Modifier) -> Unit = { m ->
                Row(m.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    sessionIcons.forEachIndexed { i, (ic, label) ->
                        val current = sessionsLeft > 0 && i == 0
                        val d = if (midSteps) 64.dp else if (compact) 40.dp else if (big) 72.dp else if (tallHero) 60.dp else 48.dp
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(d).semantics(mergeDescendants = true) { contentDescription = label }
                                .background(Color.White.copy(alpha = if (current) 0.95f else 0.18f), CircleShape), contentAlignment = Alignment.Center) {
                                KIcon(ic(), if (current) Kid.meadowStrong else Color.White, if (midSteps) 32.dp else if (compact) 24.dp else if (big) 36.dp else 28.dp)
                            }
                            if ((current || tallHero || midSteps) && (!compact || midSteps)) Text(label, color = Color.White.copy(alpha = if (current) 1f else 0.9f), fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = if (big) 20.sp else if (tallHero) 17.sp else 18.sp, maxLines = 1)
                        }
                    }
                }
        }
        Column(Modifier.fillMaxSize().padding(if (compact) 14.dp else 24.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.background(Color.White.copy(alpha = 0.2f), RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KIcon(KidIcons.wbSunny, Color.White, 22.dp)
                        Text("Today", color = Color.White, fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.size(56.dp).background(Color.White.copy(alpha = 0.2f), CircleShape).pressable(shape = CircleShape) { state.say(if (next != null || pageUnit != null) Phrases.homeToday else Phrases.homeAllDone) }
                        .semantics { contentDescription = "Read aloud"; role = Role.Button }, contentAlignment = Alignment.Center) { KIcon(KidIcons.volumeUp, Color.White, 28.dp) }
                }
                Text(title, color = Color.White, fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = if (compact) 28.sp else if (big) (if (title.length > 22) 40.sp else 48.sp) else if (title.length > 22) 32.sp else 40.sp,
                    lineHeight = if (compact) 32.sp else if (big) (if (title.length > 22) 46.sp else 54.sp) else 42.sp, maxLines = if (compact && fs > 1.3f && heroH < 400.dp) 1 else 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = if (knight > 0.dp && !compact) minOf(60.dp, knight * 0.4f) else 0.dp))
                // the session line is kept on a wide short hero (tablet at a big font) so the card is not left empty
                if (showSession) Text(TimeWords.homeLine(p, sessionsLeft), color = Color.White, fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = if (big) 24.sp else 20.sp, maxLines = 2)
            }
            if (big || midSteps) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { steps(Modifier) }
            Column(verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 12.dp)) {
                if (!big && !midSteps && !(compact && fs > 1.3f && heroH < 400.dp)) steps(Modifier.padding(end = knightRoom))
                if (compact && !midSteps && sessionsLeft > 0 && fs > 1.3f) Text(sessionIcons[0].second, color = Color.White, fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, maxLines = 1)   // big font: the current step is named under the steps, not squeezed beside Start
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BigButton(if (sessionsLeft > 0) "Start" else "Play again", icon = KidIcons.playArrow, color = Color.White, contentColor = Color(0xFF2F7347), height = if (compact) 56.dp else if (big) 84.dp else 76.dp,
                        modifier = Modifier.widthIn(min = if (narrowHero) 150.dp else 190.dp), onClick = onStart)
                    if (next != null) Box(Modifier.size(56.dp).background(Color.White.copy(alpha = 0.2f), CircleShape).pressable(shape = CircleShape) { onLesson(next) }.semantics { contentDescription = "Just the lesson"; role = Role.Button }, contentAlignment = Alignment.Center) { KIcon(KidIcons.menuBook, Color.White, 28.dp) }
                    // short hero (phone landscape): the steps have no labels, so the current step is named here
                    if (compact && sessionsLeft > 0 && fs <= 1.3f) Text(sessionIcons[0].second, color = Color.White, fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                }
            }
        }
    }
}

@Composable
private fun CardShell(modifier: Modifier, color: Color = Kid.card, pad: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.softShadow(10.dp, Kid.radius).clip(Kid.radius).background(color).padding(pad), verticalArrangement = Arrangement.SpaceBetween, content = content)
}

@Composable
private fun CardTitle(icon: ImageVector, tint: Color, title: String, right: String?) {
    val stacked = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f   // big font: the count sits under the title, so neither is cut
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        KIcon(icon, tint, 30.dp)
        if (stacked) Column(Modifier.weight(1f)) {
            Text(title, fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, color = Kid.ink, maxLines = 1, softWrap = false)
            if (right != null) Text(right, fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Kid.ink, maxLines = 1)
        } else {
            Text(title, fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, color = Kid.ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (right != null) Text(right, fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Kid.ink, maxLines = 1)
        }
    }
}

@Composable
private fun FixedDaily(state: AppState, short: Boolean, modifier: Modifier, onPuzzles: () -> Unit) {
    val p = state.progress
    val fresh = p.dailyDay == com.example.data.Course.epochDay() && p.dailyIds.isNotEmpty()
    val daily = if (fresh) p.dailyIds.toList() else List(3) { "" }
    val solved = if (fresh) daily.count { it in p.dailyDone } else 0
    val accent = TabColors.PUZZLES.color
    BoxWithConstraints(modifier) {
        val tall = maxHeight > 250.dp
        // N-08: at a big font the title takes two lines; the week dots only stay when the puzzle tiles above them can still be real tiles
        val fsD = androidx.compose.ui.platform.LocalDensity.current.fontScale
        val showDots = fsD <= 1.3f || maxHeight > 430.dp
        CardShell(Modifier.fillMaxSize().pressable(onClick = onPuzzles), pad = if (short) 12.dp else 16.dp) {
            CardTitle(KidIcons.calendarMonth, accent, "Daily puzzles", "$solved of 3")
            // owner review: the tiles fill the card's free height (up to 150 dp) and sit in the middle, so there is no empty band under the title
            Row(Modifier.fillMaxWidth().weight(1f).padding(vertical = if (short) 6.dp else 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                for (i in 0 until 3) {
                    val st = when { i < solved -> 0; i == solved -> 1; else -> 2 }
                    Column(Modifier.weight(1f).heightIn(min = 64.dp, max = if (short && !tall) 120.dp else 150.dp).fillMaxHeight().testTag("dailyTile").clip(RoundedCornerShape(20.dp))
                        .semantics(mergeDescendants = true) { contentDescription = when (st) { 0 -> "Solved"; 1 -> "Next"; else -> "Later" } }
                        .background(when (st) { 0 -> Kid.meadow; 1 -> Kid.card; else -> TabColors.PUZZLES.tintColor })
                        .then(if (st == 1) Modifier.border(3.dp, accent, RoundedCornerShape(20.dp)) else Modifier),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        KIcon(if (st == 0) KidIcons.check else KidIcons.extensionFill, if (st == 0) Color.White else if (st == 1) accent else Kid.lockedInk, if (short && !tall) 44.dp else 52.dp)
                    }
                }
            }
            if (tall && !short && showDots) WeekDots(state)
        }
    }
}

@Composable
private fun FixedContinueOrBoard(state: AppState, short: Boolean, modifier: Modifier, onContinue: (String) -> Unit) {
    val p = state.progress
    val ai = com.example.data.Checkpoints.ai(p)?.takeIf { !it.adult || state.adultPlay }
    val two = com.example.data.Checkpoints.twoPlayer(p)?.takeIf { !it.adult || state.adultPlay }
    val (kind, saved) = when { ai != null -> "ai" to ai; two != null -> "2p" to two; else -> "" to null }
    val accent = TabColors.PLAY.color
    if (saved != null) {
        val pos = androidx.compose.runtime.remember(saved.id, saved.uci.size) { runCatching { GameHolder(saved.fen).also { it.load(saved.fen, saved.uci) }.position }.getOrNull() }
        CardShell(modifier.testTag("continueCard").pressable { onContinue(kind) }, pad = 12.dp) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
              val side = minOf(maxHeight, 120.dp, maxWidth * 0.26f)
              val tight = maxHeight < 150.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
              Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (pos != null) Box(Modifier.size(side)) { ChessBoard(pos, Modifier.fillMaxSize(), interactive = false, showCheck = false, animate = false) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!tight) Text("Your game is waiting", fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, color = Kid.ink, maxLines = 2, lineHeight = 26.sp)
                    Row(Modifier.heightIn(min = 56.dp).background(accent, RoundedCornerShape(50)).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        KIcon(KidIcons.playArrow, Color.White, 28.dp)
                        Text(if (tight) "Continue game" else "Continue", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Color.White, maxLines = 1)
                    }
                }
            }
            }
        }
    } else {
        val lessons = Totals.lessons(state.content); val doneN = Totals.lessonsDone(state.content, state.course, p)
        BoxWithConstraints(modifier) {
            // N-05: no empty band: when the card is tall enough the little 8 x 8 board fills it, beside the bar; otherwise the bar alone, centred
            val fs = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
            val free = maxHeight - 32.dp - 44.dp * fs
            val cell = ((free - 14.dp) / 8).coerceAtMost(24.dp)
            val showGrid = cell >= 10.dp && maxWidth >= 200.dp
            CardShell(Modifier.fillMaxSize()) {
                CardTitle(KidIcons.cBoard, Kid.meadow, "My board", "$doneN of ${lessons.size}")
                val bar: @Composable (Modifier) -> Unit = { m -> Box(m.fillMaxWidth().height(14.dp).background(Kid.line, RoundedCornerShape(50))) { Box(Modifier.fillMaxWidth(doneN / lessons.size.toFloat()).fillMaxHeight().background(Kid.meadow, RoundedCornerShape(50))) } }
                if (showGrid) Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    MiniBoard(state, cell)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("lessons done", fontFamily = Nunito, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Kid.soft, maxLines = 1)
                        bar(Modifier)
                    }
                } else Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { bar(Modifier) }
            }
        }
    }
}

@Composable
private fun FixedTrophies(state: AppState, short: Boolean, modifier: Modifier, onTrophies: () -> Unit, slim: Boolean = false) {
    val p = state.progress
    val all = Trophies.list(state).map { it.first }
    val earned = Totals.trophiesEarned(p)
    val known = all.filter { it.id in p.trophies }.sortedByDescending { p.trophies[it.id] ?: 0 }
    CardShell(modifier.pressable(onClick = onTrophies), pad = if (short) 10.dp else 14.dp) {
        if (slim) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KIcon(KidIcons.trophy, Color(0xFFB7791F), 32.dp)
            if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) Column(Modifier.weight(1f)) {
                Text("Trophies", fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, color = Kid.ink, maxLines = 1, softWrap = false)
                Text("$earned of ${all.size}", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Kid.ink, maxLines = 1)
            } else {
                Text("Trophies", fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, color = Kid.ink, modifier = Modifier.weight(1f), maxLines = 1)
                Text("$earned of ${all.size}", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Kid.ink, maxLines = 1)
            }
            KIcon(KidIcons.chevronRight, Kid.soft, 28.dp)
        } else Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KIcon(KidIcons.trophy, Color(0xFFB7791F), 32.dp)
            Column(Modifier.weight(1f)) {
                Text("Trophies", fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, color = Kid.ink, maxLines = 1)
                Text("$earned of ${all.size}", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Kid.ink, maxLines = 1)
            }
            if (!short) known.take(3).forEach { t -> Box(Modifier.size(56.dp).background(Kid.tint(Color(0xFFFFF4D6)), RoundedCornerShape(18.dp)).semantics { contentDescription = t.title }, contentAlignment = Alignment.Center) { Text(t.emoji, fontSize = 28.sp) } }
            KIcon(KidIcons.chevronRight, Kid.soft, 28.dp)
        }
    }
}
