package com.example.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.Density
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.random.Random

/** Soft, layered elevation used by every card (premium look: low-alpha ambient + key shadow). */
fun Modifier.softShadow(elev: Dp = 10.dp, shape: androidx.compose.ui.graphics.Shape = Kid.radius): Modifier =
    if (Kid.dark) this else this.shadow(elev, shape, ambientColor = Color(0xFF1F2A44).copy(alpha = 0.10f), spotColor = Color(0xFF1F2A44).copy(alpha = 0.16f))

/** Springy press feedback (scale 0.96) for anything tappable. */
@Composable
fun Modifier.pressable(enabled: Boolean = true, shape: androidx.compose.ui.graphics.Shape? = null, onClick: () -> Unit): Modifier {
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.96f else 1f, spring(dampingRatio = 0.55f, stiffness = 600f), label = "press")
    // N-11: a rounded thing passes its shape, so the press ripple and the keyboard focus highlight follow it instead of drawing a square
    return this.graphicsLayer { scaleX = sc; scaleY = sc }.let { if (shape != null) it.clip(shape) else it }.clickable(interactionSource = src, indication = androidx.compose.material3.ripple(), enabled = enabled, onClick = onClick)
}

/** A vector icon, tinted. */
@Composable
fun KIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color = Kid.ink, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    Icon(icon, contentDescription = null, tint = tint, modifier = modifier.size(size))

/** Round icon button (56dp, ≥ touch target) with a label for accessibility. */
@Composable
fun RoundIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier = Modifier, tint: Color = Kid.ink,
                    bg: Color = Kid.card, size: Dp = 56.dp, onClick: () -> Unit) {
    Box(modifier.size(size).softShadow(6.dp, CircleShape).background(bg, CircleShape).pressable(shape = CircleShape, onClick = onClick)
        .semantics { contentDescription = label; role = Role.Button }, contentAlignment = Alignment.Center) {
        KIcon(icon, tint, size * 0.5f)
    }
}

/** The "?" help button that sits top-right on every main screen. */
@Composable
fun HelpButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.size(56.dp).softShadow(6.dp, CircleShape).background(Kid.card, CircleShape).pressable(shape = CircleShape, onClick = onClick)
        .semantics { contentDescription = "Help"; role = Role.Button }, contentAlignment = Alignment.Center) {
        Text("?", fontFamily = Fredoka, fontWeight = FontWeight.Bold, fontSize = 28.sp, color = Kid.meadowStrong)
    }
}

/** Segmented control (Today / Sets / Brain, Match / Challenges). Each label can wrap; the chips wrap onto a second row instead of clipping. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun Segmented(options: List<String>, selected: Int, accent: Color, modifier: Modifier = Modifier,
              icons: List<androidx.compose.ui.graphics.vector.ImageVector>? = null, onSelect: (Int) -> Unit) {
    // N-13: the chips are a little tighter so three fit a phone at the normal font; when they still do not fit (big font) the strip scrolls and a fade on the right edge says so
    val trackBg = accent.copy(alpha = if (Kid.dark) 0.18f else 0.10f).compositeOver(Kid.card2)
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(trackBg)) {
        // N-13: at a big font the chips wrap onto a second row instead of running off the right edge
        androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEachIndexed { i, o ->
                Column(Modifier.widthIn(min = 84.dp).heightIn(min = 56.dp).clip(RoundedCornerShape(22.dp))
                    .background(if (i == selected) Kid.card else Color.Transparent)
                    .clickable { onSelect(i) }
                    .semantics { this.selected = i == selected; role = Role.Tab }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    icons?.getOrNull(i)?.let { KIcon(it, if (i == selected) accent else Kid.ink, 24.dp) }
                    Text(o, fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, lineHeight = 22.sp,
                        color = if (i == selected) accent else Kid.ink, textAlign = TextAlign.Center, maxLines = 2)
                }
            }
        }
    }
}

/** Screen header: big Fredoka title, optional back arrow, trailing slot and the "?" help button. */
@Composable
fun TopBar(title: String, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null, onHelp: (() -> Unit)? = null, helpModifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}, trailing: @Composable RowScope.() -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onBack != null) RoundIconButton(KidIcons.arrowBack, "Back", onClick = onBack)
            Text(title, style = MaterialTheme.typography.headlineLarge, color = Kid.ink, modifier = Modifier.weight(1f), maxLines = 3, overflow = TextOverflow.Ellipsis)
            actions()
            if (onHelp != null) HelpButton(helpModifier, onClick = onHelp)
        }
        // Chips wrap onto a second line instead of running off the screen at large font sizes.
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            trailing()
        }
    }
}

/** Piper the owl coach with a speech bubble and a big "say it again" button. */
@Composable
fun CoachBubble(text: String, state: AppState, modifier: Modifier = Modifier, mood: String = "🦉") {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(72.dp).softShadow(8.dp, CircleShape).background(Brush.linearGradient(listOf(Color(0xFFFFE7B8), Color(0xFFFFCF7A))), CircleShape),
            contentAlignment = Alignment.Center) {
            Text(mood, fontSize = 40.sp)
        }
        Spacer(Modifier.width(12.dp))
        Row(Modifier.weight(1f).softShadow(8.dp, RoundedCornerShape(24.dp)).background(Kid.card, RoundedCornerShape(24.dp)).padding(start = 18.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            AnimatedContent(text, transitionSpec = { (fadeIn(tween(220)) + slideInVertically(spring(dampingRatio = 0.8f)) { it / 4 }) togetherWith fadeOut(tween(120)) },
                modifier = Modifier.weight(1f), label = "coach") { t ->
                Text(t, style = MaterialTheme.typography.bodyLarge, color = Kid.ink)
            }
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(56.dp).background(Kid.skyTint, CircleShape).pressable(shape = CircleShape) { state.say(text) }
                .semantics { contentDescription = "Say it again"; role = Role.Button }, contentAlignment = Alignment.Center) {
                KIcon(KidIcons.volumeUp, Kid.sky, 28.dp)
            }
        }
    }
}

/** UI-19: buttons that still pass a common emoji get the matching drawn icon instead, so one icon style shows everywhere. */
fun emojiIcon(e: String?): androidx.compose.ui.graphics.vector.ImageVector? = when (e) {
    "▶" -> KidIcons.playArrow; "✔", "😎" -> KidIcons.check; "💡" -> KidIcons.lightbulb; "✖" -> KidIcons.close
    "🔁" -> KidIcons.replay; "🔄", "🤔" -> KidIcons.refresh; "👀" -> KidIcons.visibility; "↩️" -> KidIcons.undo
    "◀" -> KidIcons.arrowBack; "⏭", "⏩" -> KidIcons.arrowForward; "👆" -> KidIcons.touchApp; "🧩" -> KidIcons.extensionFill
    else -> null
}

@Composable
fun BigButton(label: String, modifier: Modifier = Modifier, emoji: String? = null, color: Color = Kid.primary, enabled: Boolean = true, height: Dp = 64.dp,
              icon: androidx.compose.ui.graphics.vector.ImageVector? = null, contentColor: Color = Color.White, iconAtEnd: Boolean = false, onClick: () -> Unit) {
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.96f else 1f, spring(dampingRatio = 0.55f, stiffness = 600f), label = "press")
    Button(onClick = onClick, enabled = enabled, interactionSource = src, modifier = modifier.heightIn(min = height).graphicsLayer { scaleX = sc; scaleY = sc }
        .then(if (enabled) Modifier.softShadow(8.dp, RoundedCornerShape(50)) else Modifier), shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(containerColor = color, disabledContainerColor = Kid.locked),
        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp)) {
        val icon = icon ?: emojiIcon(emoji)
        if (icon != null && !iconAtEnd) { KIcon(icon, if (enabled) contentColor else Kid.lockedInk, 28.dp); Spacer(Modifier.width(10.dp)) }
        else if (emoji != null) { Text(emoji, fontSize = 24.sp, color = contentColor); Spacer(Modifier.width(8.dp)) }
        Text(label, fontFamily = Nunito, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = if (enabled) contentColor else Kid.lockedInk)
        if (icon != null && iconAtEnd) { Spacer(Modifier.width(10.dp)); KIcon(icon, if (enabled) contentColor else Kid.lockedInk, 26.dp) }
    }
}

@Composable
fun SoftButton(label: String, modifier: Modifier = Modifier, emoji: String? = null, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, compact: Boolean = false, onClick: () -> Unit) {
    Row(modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(50)).background(Kid.card).border(1.5.dp, Kid.line, RoundedCornerShape(50))
        .pressable(onClick = onClick).semantics(mergeDescendants = true) { role = Role.Button }.padding(horizontal = if (compact) 6.dp else 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        val icon = icon ?: emojiIcon(emoji)
        if (icon != null) { KIcon(icon, Kid.ink, 22.dp); Spacer(Modifier.width(8.dp)) }
        else if (emoji != null) { Text(emoji, fontSize = 20.sp); Spacer(Modifier.width(6.dp)) }
        Text(label, fontFamily = Nunito, fontSize = if (compact) 18.sp else 20.sp, fontWeight = FontWeight.ExtraBold, color = Kid.ink, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** UI-13: a choice with a real selected state (tinted fill, outline, check icon). The label never changes. */
@Composable
fun ChoiceChip(label: String, selected: Boolean, modifier: Modifier = Modifier, accent: Color = Kid.green, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(modifier.heightIn(min = 56.dp).clip(shape).background(if (selected) Kid.tint(accent.copy(alpha = 0.16f).compositeOver(Color.White)) else Kid.card)
        .border(if (selected) 3.dp else 1.5.dp, if (selected) accent else Kid.line, shape)
        .pressable(onClick = onClick).semantics(mergeDescendants = true) { role = Role.RadioButton; this.selected = selected }.padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        if (selected) { KIcon(KidIcons.check, accent, 22.dp); Spacer(Modifier.width(6.dp)) }
        Text(label, fontFamily = Nunito, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Kid.ink, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
fun StarRow(stars: Int, max: Int = 3, size: Int = 28) {
    Row(horizontalArrangement = Arrangement.spacedBy((size / 8).dp), modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "$stars of $max stars" }) {
        repeat(max) { i ->
            // UI-53: an earned star has a darker gold rim, so it still reads on a white card
            if (i < stars) Box(contentAlignment = Alignment.Center) { KIcon(KidIcons.cStar, Color(0xFFB7791F), size.dp); KIcon(KidIcons.cStar, Kid.gold, (size * 0.86f).dp) }
            else KIcon(KidIcons.cStar, Kid.line, size.dp)
        }
    }
}

@Composable
fun ProgressDots(done: Int, total: Int, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(total) { i ->
            val w by animateDpAsState(if (i == done) 28.dp else 12.dp, spring(dampingRatio = 0.7f), label = "dot")
            Box(Modifier.height(12.dp).width(w).background(if (i < done) Kid.green else if (i == done) Kid.orange else Kid.locked, RoundedCornerShape(6.dp)))
        }
    }
}

@Composable
fun KidCard(modifier: Modifier = Modifier, color: Color = Kid.card, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val m = modifier.softShadow(10.dp, Kid.radius).clip(Kid.radius).background(Kid.tint(color))
    Column((if (onClick != null) m.pressable(onClick = onClick) else m).padding(20.dp), content = content)
}

@Composable
fun ScreenTitle(emoji: String, title: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (emoji.isNotEmpty()) {
            Box(Modifier.size(52.dp).background(Kid.card2, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) { Text(emoji, fontSize = 28.sp) }
            Spacer(Modifier.width(14.dp))
        }
        Text(title, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.weight(1f))
        trailing()
    }
}

/**
 * Board-dominant layout (owner-approved 3.2.2 design): the board is as large as the screen allows and the words live in a compact panel.
 * Landscape: board = full height (or the width left after a 320 dp panel); the panel gets the rest.
 * Portrait: board = full width (or the height left after a 280 dp panel), panel below it.
 * On a tablet in landscape the panel is wider than it needs to be, so its text and buttons are scaled up (up to 1.35x, never at big font sizes)
 * so the panel is not left half empty.
 */
/** Height of the panel next to / under the board: a roomy panel (a tablet) shows extra things in its empty part (move story, coach tip). */
internal val LocalPanelRoom = compositionLocalOf { 0.dp }

@Composable
fun BoardLayout(board: @Composable (Modifier) -> Unit, panel: @Composable ColumnScope.() -> Unit, top: (@Composable () -> Unit)? = null, pinned: (@Composable () -> Unit)? = null, fill: (@Composable () -> Unit)? = null) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(4.dp)) {   // slim padding: on 16:10 the board is height-bound, so every dp counts (Q-05..07)
        val mw = maxWidth; val mh = maxHeight
        val d = LocalDensity.current
        if (mw > mh) {
            val side = minOf(mh, mw - 320.dp * (1f + (d.fontScale.coerceIn(1f, 1.6f) - 1f) * 0.8f))   // N-01: the panel text scrolls, so a big font takes only part of the extra width   // a bigger font needs a wider panel, so the words never break inside a word
            val panelW = mw - side - 14.dp
            val k = if (mh >= 600.dp && d.fontScale <= 1.0f && panelW >= 340.dp) (if (panelW >= 420.dp) 1.25f else 1.15f) else 1f   // tablet landscape at the normal font size: bigger move / coach text and buttons, still no clutter
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(side).testTag("designBoard"), contentAlignment = Alignment.Center) { board(Modifier.fillMaxSize()) }
                CompositionLocalProvider(LocalDensity provides Density(d.density * k, d.fontScale), LocalPanelRoom provides mh) {
                    PanelColumn(Modifier.weight(1f).fillMaxHeight(), 10.dp, top, panel, pinned, fill)   // pinned: the one button that moves the child on (Next) never scrolls away (Q-01)
                }
            }
        } else {
            // A bigger font needs more room under the board, so the board gives some up and Undo / Hint / Leave / Resign stay on screen (Q-23)
            val reserve = 280.dp * d.fontScale.coerceIn(1f, 2f).let { 1f + (it - 1f) * 0.4f }   // N-01: the buttons stay pinned, the words scroll; the board keeps most of the width
            val side = minOf(mw, (mh - reserve).coerceAtLeast(200.dp))
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(side).testTag("designBoard"), contentAlignment = Alignment.Center) { board(Modifier.fillMaxSize()) }
                CompositionLocalProvider(LocalPanelRoom provides (mh - side)) {
                PanelColumn(Modifier.fillMaxWidth().weight(1f), 8.dp, top, panel, pinned, fill)
                }
            }
        }
    }
}

/**
 * The panel beside / under the board: the words scroll, the pinned buttons never do. With a `fill` slot (the tablet's move list) whatever height is
 * left after the words takes the fill slot, so the empty half of the panel is used (owner review). Heights are measured, so there is no guessing.
 */
@Composable
private fun PanelColumn(modifier: Modifier, gap: androidx.compose.ui.unit.Dp, top: (@Composable () -> Unit)?, panel: @Composable ColumnScope.() -> Unit, pinned: (@Composable () -> Unit)?, fill: (@Composable () -> Unit)?) {
    if (fill == null || LocalPanelRoom.current < 520.dp) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(gap)) { top?.invoke(); panel() }
            pinned?.invoke()
        }
        return
    }
    // three slots measured in order: the pinned buttons first (they always fit), then the words (scrolling if they must), and the fill slot gets what is left
    val gapPx = with(LocalDensity.current) { gap.roundToPx() }
    androidx.compose.ui.layout.Layout(content = {
        Box(Modifier.fillMaxWidth()) { Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(gap)) { top?.invoke(); panel() } }
        Box(Modifier.fillMaxWidth().clipToBounds()) { fill() }
        Box(Modifier.fillMaxWidth()) { pinned?.invoke() }
    }, modifier = modifier) { ms, c ->
        val w = c.maxWidth; val h = c.maxHeight
        val fixedW = androidx.compose.ui.unit.Constraints(minWidth = w, maxWidth = w, minHeight = 0, maxHeight = h)
        val pin = ms[2].measure(fixedW)
        val body = ms[0].measure(fixedW.copy(maxHeight = (h - pin.height - 2 * gapPx).coerceAtLeast(0)))
        val fillH = (h - pin.height - body.height - 2 * gapPx).coerceAtLeast(0)
        val fl = ms[1].measure(androidx.compose.ui.unit.Constraints(minWidth = w, maxWidth = w, minHeight = fillH, maxHeight = fillH))
        layout(w, h) { body.place(0, 0); fl.place(0, body.height + gapPx); pin.place(0, h - pin.height) }
    }
}

/** Celebration: stars and confetti burst. */
@Composable
fun Confetti(trigger: Int) {
    if (trigger == 0 || LocalReduceMotion.current) return
    val anim = remember(trigger) { Animatable(0f) }
    LaunchedEffect(trigger) { anim.animateTo(1f, tween(1600, easing = LinearOutSlowInEasing)) }
    if (anim.value >= 1f) return
    val bits = remember(trigger) { List(70) { Triple(Random.nextFloat(), Random.nextFloat() * 0.6f + 0.4f, listOf(Kid.gold, Kid.pink, Kid.sky, Kid.green, Kid.orange, Kid.primary).random()) } }
    Canvas(Modifier.fillMaxSize()) {
        val t = anim.value
        bits.forEachIndexed { i, (x, speed, c) ->
            val px = size.width * (0.5f + (x - 0.5f) * (0.3f + t * 1.4f))
            val py = size.height * (0.55f - speed * t * 0.9f + t * t * 0.9f)
            drawCircle(c.copy(alpha = 1f - t), radius = 9f + (i % 3) * 4f, center = Offset(px, py))
        }
    }
}

/** A friendly praise banner that pops in. */
@Composable
fun PraiseBanner(text: String?, modifier: Modifier = Modifier) {
    if (text == null) return
    val s = remember(text) { Animatable(0.6f) }
    LaunchedEffect(text) { s.animateTo(1f, spring(dampingRatio = 0.4f)) }
    Box(modifier.scale(s.value).softShadow(12.dp, RoundedCornerShape(50)).background(Kid.green, RoundedCornerShape(50)).padding(horizontal = 26.dp, vertical = 14.dp)) {
        Text("🌟 $text", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
fun Pill(text: String, color: Color = Kid.primary, selected: Boolean = false, onClick: (() -> Unit)? = null) {
    val bg by animateColorAsState(if (selected) color else color.copy(alpha = 0.12f), spring(), label = "pill")
    val m = Modifier.heightIn(min = if (onClick != null) 56.dp else 48.dp).clip(RoundedCornerShape(50)).background(bg).let { if (onClick != null) it.pressable(onClick = onClick) else it }
    Box(m.padding(horizontal = 18.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
        Text(text, color = if (selected) Color.White else color, fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, maxLines = 2)
    }
}

/** Swallows every touch on this area, so nothing behind a pop-up can be tapped (H-3, G-14). */
fun Modifier.blockTouches(): Modifier = this.pointerInput(Unit) {
    awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); e.changes.forEach { it.consume() } } }
}

/** Hides a subtree from screen readers while a modal sits on top of it (D-08). The pointer side is handled by [blockTouches]. */
fun Modifier.hiddenFromReaders(hidden: Boolean): Modifier = if (hidden) this.clearAndSetSemantics { } else this

/** A real modal: dimmed screen that blocks everything behind it, one question, two buttons. */
@Composable
fun ModalCard(title: String, body: String?, no: String, yes: String, onNo: () -> Unit, danger: Boolean = false, onYes: () -> Unit) {
    // Q-24: both buttons are pinned under a scrolling body and stack full-width once the text is big, so they are on screen at every font size.
    val big = LocalDensity.current.fontScale > 1.15f
    Box(Modifier.fillMaxSize().background(Color(0x991F2A44)).blockTouches().testTag("modal").semantics { isTraversalGroup = true; traversalIndex = -1f }, contentAlignment = Alignment.Center) {
        Column(Modifier.padding(16.dp).widthIn(max = 480.dp).softShadow(20.dp, RoundedCornerShape(32.dp)).clip(RoundedCornerShape(32.dp)).background(Kid.card).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = Kid.ink)
            if (body != null) Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { Text(body, style = MaterialTheme.typography.bodyLarge, color = Kid.ink) }
            if (big) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton(yes, color = if (danger) Kid.pink else Kid.primary, modifier = Modifier.fillMaxWidth().testTag("modalYes"), onClick = onYes)
                SoftButton(no, modifier = Modifier.fillMaxWidth().testTag("modalNo"), onClick = onNo)
            } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                SoftButton(no, modifier = Modifier.weight(1f, fill = false).testTag("modalNo"), onClick = onNo)
                BigButton(yes, color = if (danger) Kid.pink else Kid.primary, modifier = Modifier.weight(1f, fill = false).testTag("modalYes"), onClick = onYes)
            }
        }
    }
}

/** Full-screen gentle stop: wiggle break with countdown, or done for today. */
@Composable
fun PauseOverlay(pause: Pause, state: AppState, onResume: () -> Unit, onParents: () -> Unit) {
    var left by remember(pause) { mutableIntStateOf(if (pause == Pause.WIGGLE) 90 else 0) }
    LaunchedEffect(pause) {
        state.say(if (pause == Pause.WIGGLE) com.example.audio.Phrases.wiggle else com.example.audio.Phrases.restTime)
        while (left > 0) { delay(1000); left-- }
        if (pause == Pause.WIGGLE) state.say(com.example.audio.Phrases.wiggleDone)
    }
    val wobAnim = rememberInfiniteTransition(label = "w").animateFloat(-12f, 12f, infiniteRepeatable(tween(500), RepeatMode.Reverse), label = "r")
    val wob = if (LocalReduceMotion.current) 0f else wobAnim.value
    Box(Modifier.fillMaxSize().background(if (Kid.dark) Color(0xF20F1628) else Color(0xF2FFF6E8)).clickable(enabled = false) {}, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(24.dp).verticalScroll(rememberScrollState())) {
            Text(if (pause == Pause.WIGGLE) "🐛" else "😴", fontSize = 120.sp, modifier = Modifier.graphicsLayer { rotationZ = wob })
            Text(if (pause == Pause.WIGGLE) "Wiggle break!" else "Great work today!", style = MaterialTheme.typography.displaySmall)
            Text(if (pause == Pause.WIGGLE) "Stand up, stretch high, and wiggle like a worm!" else "Let's rest our brain. See you tomorrow!",
                style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            RoundIconButton(KidIcons.volumeUp, "Say it again", tint = Kid.sky, bg = Kid.skyTint, size = 56.dp) {   // UI-27
                state.sayRequested(if (pause == Pause.WIGGLE) com.example.audio.Phrases.wiggle else com.example.audio.Phrases.restTime)
            }
            val stars = com.example.data.Totals.stars(state.progress)
            if (pause == Pause.REST) Text("⭐ $stars stars so far", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            if (pause == Pause.WIGGLE) {
                if (left > 0) Text("⏳ $left", fontSize = 44.sp, fontWeight = FontWeight.ExtraBold, color = Kid.orange)
                else BigButton("I'm ready!", emoji = "▶", color = Kid.green, onClick = onResume)
            }
            Text("Grown-ups", Modifier.heightIn(min = 56.dp).wrapContentHeight(Alignment.CenterVertically).clickable(onClick = onParents).padding(horizontal = 12.dp), color = Kid.ink, fontSize = 18.sp)
        }
    }
}
