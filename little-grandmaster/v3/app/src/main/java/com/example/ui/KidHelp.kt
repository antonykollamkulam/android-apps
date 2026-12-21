package com.example.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.border
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One picture card in the kid Help sheet. [dest] null = Home. */
data class KidHelpCard(val icon: () -> ImageVector, val color: TabColors, val title: String, val line: String, val dest: Dest?, val go: Boolean = true)

/** A question the child can tap. Spoken first, then shown as a card. */
data class KidQuestion(val title: String, val spoken: String)

/** The kid Help sheet: his questions first, then the screen cards. */
object KidHelp {
    val questions = listOf(
        KidQuestion("What do I do today?", "Tap Start on Home. That is today's chess."),
        KidQuestion("Why is this locked?", "Finish the lesson before this one. A locked card says what opens it."),
        KidQuestion("How do I get stars?", "Finish a lesson or solve a puzzle. No mistakes means more stars."),
        KidQuestion("I'm stuck!", "Tap Hint. If you still need it, tap Show me."),
        KidQuestion("What does the flame mean?", "The flame is how many days in a row. The bolt is puzzles in a row."),
        KidQuestion("Why did my game stop?", "A game is never stopped in the middle. If the time is up, you can finish the game you are in. A new game waits until a grown-up adds time."),
        KidQuestion("Where is my game?", "Tap the Play tab, or the Continue card on Home. Your game is saved there, just as you left it."),
        KidQuestion("How do I play a friend?", "Tap the Play tab, then tap vs a person. Take turns on the same screen."),
    )
    private val looks = listOf<Triple<() -> ImageVector, TabColors, Pair<Dest?, Boolean>>>(
        Triple({ KidIcons.homeFill }, TabColors.HOME, null to true), Triple({ KidIcons.mapFill }, TabColors.LEARN, Dest.LEARN to true),
        Triple({ KidIcons.extensionFill }, TabColors.PUZZLES, Dest.PUZZLES to true), Triple({ KidIcons.cKnight }, TabColors.PLAY, Dest.MATCH to true),
        Triple({ KidIcons.group }, TabColors.PLAY, Dest.MATCH to true), Triple({ KidIcons.cCastle }, TabColors.PLAY, Dest.CHALLENGES to true),
        Triple({ KidIcons.cCrown }, TabColors.MASTERS, Dest.GM to true), Triple({ KidIcons.lightbulb }, TabColors.LEARN, null to false),
        Triple({ KidIcons.volumeUp }, TabColors.HOME, null to false), Triple({ KidIcons.trophy }, TabColors.HOME, Dest.TROPHIES to true))
    val cards = com.example.audio.Phrases.kidHelp.mapIndexed { i, (t, l) -> KidHelpCard(looks[i].first, looks[i].second, t, l, looks[i].third.first, looks[i].third.second) }
}

@Composable
fun KidHelpSheet(state: AppState, open: Boolean, onClose: () -> Unit, onGo: (Dest?) -> Unit) {
    AnimatedVisibility(open, enter = fadeIn(tween(180)), exit = fadeOut(tween(160))) {
        Box(Modifier.fillMaxSize().background(Color(0x991F2A44)).pointerInput(Unit) { detectTapGestures { onClose() } })
    }
    AnimatedVisibility(open, enter = slideInVertically(spring(dampingRatio = 0.82f, stiffness = 380f)) { it } + fadeIn(),
        exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(200))) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Column(Modifier.widthIn(max = 900.dp).fillMaxWidth().fillMaxHeight(0.88f).softShadow(24.dp, RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(Kid.bg).pointerInput(Unit) { detectTapGestures { } }.testTag("kidHelp")
                .padding(horizontal = 20.dp)) {
                Box(Modifier.padding(top = 10.dp).size(width = 48.dp, height = 6.dp).background(Kid.line, RoundedCornerShape(3.dp)).align(Alignment.CenterHorizontally))
                Row(Modifier.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("🦉", fontSize = 40.sp); Spacer(Modifier.width(10.dp))
                    Text("How can I help?", style = androidx.compose.material3.MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                    RoundIconButton(KidIcons.close, "Close help", tint = Kid.soft, onClick = onClose)
                }
                Row(Modifier.padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    KIcon(KidIcons.touchApp, Kid.ink, 22.dp); Spacer(Modifier.width(6.dp))
                    Text("Tap a question to hear it", fontFamily = Nunito, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Kid.ink)
                }
                LazyVerticalGrid(GridCells.Adaptive(168.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 28.dp)) {
                    items(KidHelp.questions.size) { i -> val q = KidHelp.questions[i]
                        Column(Modifier.fillMaxWidth().heightIn(min = 120.dp).softShadow(8.dp).clip(Kid.radius).background(Kid.tint(Color(0xFFFFF1C7)))
                            .pressable { state.sayRequested(q.spoken) }.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(q.title, fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 26.sp, color = Kid.ink)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                KIcon(KidIcons.volumeUp, Kid.meadowStrong, 22.dp); Spacer(Modifier.width(6.dp))
                                Text("Hear it", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = Kid.ink)
                            }
                        }
                    }
                    items(1) {
                        Text("Screens", fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, color = Kid.ink, modifier = Modifier.padding(top = 8.dp))
                    }
                    items(KidHelp.cards.size) { i -> val c = KidHelp.cards[i]
                        Column(Modifier.fillMaxWidth().heightIn(min = 200.dp).softShadow(8.dp).clip(Kid.radius).background(Kid.card)
                            .pressable { state.sayRequested(com.example.audio.Phrases.kidHelpSpoken(i)) }.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.Top) {
                                Box(Modifier.size(56.dp).background(c.color.tintColor, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) { KIcon(c.icon(), c.color.color, 30.dp) }
                                Spacer(Modifier.weight(1f))
                                RoundIconButton(KidIcons.volumeUp, "Read ${c.title} aloud", tint = c.color.color, bg = c.color.tintColor, size = 44.dp) { state.sayRequested(com.example.audio.Phrases.kidHelpSpoken(i)) }
                            }
                            Text(c.title, fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 23.sp, color = Kid.ink)
                            Text(c.line, fontFamily = Nunito, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp, color = Kid.ink)
                            Spacer(Modifier.weight(1f))
                            if (c.go) Row(Modifier.fillMaxWidth().height(56.dp).background(c.color.color, RoundedCornerShape(50)).pressable(shape = RoundedCornerShape(50)) { onGo(c.dest) }
                                .semantics { contentDescription = "Go to ${c.title}"; role = Role.Button }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                Text("Go", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Color.White); Spacer(Modifier.width(6.dp))
                                KIcon(KidIcons.arrowForward, Color.White, 20.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

data class KidTourStep(val title: String, val line: String, val target: String?)

/** The 4-step kid tour, shown once on Home (own pref key, separate from the grown-up tour). */
object KidTour {
    val steps = com.example.audio.Phrases.kidTour.mapIndexed { i, (t, l) -> KidTourStep(t, l, when (i) { 0 -> "START"; 1 -> "LEARN"; 2 -> "PUZZLES"; else -> "HELP" }) }
}

@Composable
fun KidTourOverlay(state: AppState, step: Int, mode: NavMode, target: Rect?, onNext: () -> Unit, onSkip: () -> Unit) {
    val pulse = rememberInfiniteTransition(label = "ring").animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "p")
    BoxWithConstraints(Modifier.fillMaxSize().testTag("kidTour").pointerInput(Unit) { detectTapGestures { } }) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val hPx = with(density) { maxHeight.toPx() }
        // a target in the top part of the screen (the Start card, the ? button) gets the card under it with an arrow up;
        // a nav tab gets the card just above the bar (phone) or beside the rail (tablet)
        val below = target != null && target.bottom < hPx * 0.62f
        Canvas(Modifier.fillMaxSize()) {
            val pad = 8.dp.toPx(); val r = CornerRadius(26.dp.toPx())
            val dim = Path().apply {
                fillType = PathFillType.EvenOdd; addRect(Rect(Offset.Zero, size))
                if (target != null) addRoundRect(RoundRect(Rect(target.left - pad, target.top - pad, target.right + pad, target.bottom + pad), r))
            }
            drawPath(dim, Color(0xB31F2A44))
            if (target != null) {
                val grow = pulse.value * 4.dp.toPx()
                drawRoundRect(Color(0xFFFFC83D).copy(alpha = 0.35f), Offset(target.left - pad - grow - 4.dp.toPx(), target.top - pad - grow - 4.dp.toPx()),
                    Size(target.width + 2 * (pad + grow + 4.dp.toPx()), target.height + 2 * (pad + grow + 4.dp.toPx())), CornerRadius(30.dp.toPx()), style = Stroke(3.dp.toPx()))
                drawRoundRect(Color(0xFFFFC83D), Offset(target.left - pad, target.top - pad), Size(target.width + 2 * pad, target.height + 2 * pad), r, style = Stroke(5.dp.toPx()))
                if (below) {   // the little arrow from the card up to the spotlight
                    val x = target.center.x.coerceIn(60.dp.toPx(), size.width - 60.dp.toPx()); val y0 = target.bottom + pad + 10.dp.toPx(); val y1 = y0 + 34.dp.toPx()
                    drawLine(Color(0xFFFFC83D), Offset(x, y1), Offset(x, y0), 5.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    drawLine(Color(0xFFFFC83D), Offset(x, y0), Offset(x - 12.dp.toPx(), y0 + 12.dp.toPx()), 5.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    drawLine(Color(0xFFFFC83D), Offset(x, y0), Offset(x + 12.dp.toPx(), y0 + 12.dp.toPx()), 5.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                }
            }
        }
        val topPad = if (below) with(density) { (target!!.bottom).toDp() } + 58.dp else 20.dp
        val align = when { target == null -> Alignment.Center; below -> Alignment.TopCenter; mode == NavMode.BAR -> Alignment.BottomCenter; else -> Alignment.CenterEnd }
        Box(Modifier.fillMaxSize().padding(start = if (mode != NavMode.BAR && target != null && !below) 130.dp else 20.dp, end = 20.dp,
            bottom = if (mode == NavMode.BAR && target != null && !below) 120.dp else 20.dp, top = topPad), contentAlignment = align) {
            AnimatedContent(step, transitionSpec = { (fadeIn(tween(200)) + scaleIn(spring(dampingRatio = 0.7f), initialScale = 0.92f)) togetherWith fadeOut(tween(120)) }, label = "kt") { i ->
                val st = KidTour.steps[i]
                val last = i == KidTour.steps.lastIndex
                Column(Modifier.widthIn(max = 520.dp).softShadow(20.dp, RoundedCornerShape(32.dp)).clip(RoundedCornerShape(32.dp)).background(Kid.card).padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(76.dp).background(Color(0xFFFFE7B8), CircleShape), contentAlignment = Alignment.Center) { Text("🦉", fontSize = 46.sp) }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${i + 1} of ${KidTour.steps.size}", Modifier.background(Kid.meadow.copy(alpha = 0.16f), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 4.dp),
                                fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Kid.meadowStrong)
                            Text(st.title, fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 27.sp, lineHeight = 31.sp, color = Kid.ink)
                        }
                        RoundIconButton(KidIcons.volumeUp, "Read aloud", tint = Kid.meadowStrong, bg = Kid.meadow.copy(alpha = 0.16f)) { state.sayRequested(com.example.audio.Phrases.kidTourSpoken(i)) }
                    }
                    Text(st.line, style = androidx.compose.material3.MaterialTheme.typography.bodyLarge, color = Kid.ink)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {   // progress dots
                        repeat(KidTour.steps.size) { d ->
                            Box(Modifier.padding(horizontal = 4.dp).size(width = if (d == i) 30.dp else 12.dp, height = 12.dp)
                                .background(if (d == i) Kid.meadowStrong else Kid.line, RoundedCornerShape(50)))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.weight(1f).height(64.dp).clip(RoundedCornerShape(32.dp)).background(Kid.card).border(2.dp, Kid.line, RoundedCornerShape(32.dp))
                            .clickable(onClick = onSkip).semantics { role = Role.Button }, contentAlignment = Alignment.Center) {
                            Text("Skip", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, color = Kid.ink)
                        }
                        BigButton(if (last) "Let's go!" else "Next", icon = if (last) null else KidIcons.arrowForward, iconAtEnd = true, color = Kid.meadowStrong, height = 64.dp,
                            modifier = Modifier.weight(1.4f), onClick = onNext)
                    }
                }
            }
        }
    }
}
