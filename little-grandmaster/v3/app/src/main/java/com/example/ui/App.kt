package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.Phrases
import com.example.data.Lesson
import kotlinx.coroutines.delay
import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import kotlinx.coroutines.launch
import com.example.data.TimeGate

enum class Dest(val label: String, val emoji: String, val spoken: String) {
    LEARN("Learn", "🗺️", "Learn"), PUZZLES("Puzzles", "🧩", "Puzzles"), MATCH("Play", "⚔️", "Play"),
    CHALLENGES("Challenges", "🏰", "Challenges"), GM("Masters", "🎩", "Masters"), TROPHIES("Trophies", "🏆", "Trophy Room"),
    PARENTS("Grown-ups", "🔐", "Grown-ups");
    /** Text in the More drawer (and in the tour's "tap More, then ..." hint). */
    val drawerLabel get() = if (this == PARENTS) label else spoken
}

/**
 * The whole app (v3): 5 tabs (Home, Learn, Puzzles, Play, Masters). Bottom bar on phones (< 600dp wide), a rail on
 * tablets and in landscape. [initial] null opens Home; tests and deep links can open any [Dest]. A small back stack
 * makes the system Back button go back one screen, then Home.
 */
@Composable
fun ChessSparksApp(state: AppState, initial: Dest? = null, tickEnabled: Boolean = true, tourStartStep: Int = 0, initialHelp: Boolean = false, parentsUnlocked: Boolean = false, parentsMore: Boolean = false) {
    var dest by remember { mutableStateOf(if (state.tourSeen) initial else Tour.steps[tourStartStep].dest ?: initial) }
    val stack = remember { mutableStateListOf<Dest?>() }
    var lesson by remember { mutableStateOf<Pair<Lesson, Boolean>?>(null) }
    var pause by remember { mutableStateOf<Pause?>(null) }
    var session by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf<com.example.data.MatePage?>(null) }
    var gmOpen by remember { mutableStateOf<com.example.data.GmGame?>(null) }
    // First-launch guide: shown once (also to people upgrading); null = hidden.
    var tour by remember { mutableStateOf<Int?>(if (state.tourSeen) null else tourStartStep) }
    var help by remember { mutableStateOf(initialHelp) }
    var parentsOpen by remember { mutableStateOf(parentsUnlocked) }
    var kidHelp by remember { mutableStateOf(false) }
    var kidTour by remember { mutableStateOf<Int?>(null) }
    var lastPlay by remember { mutableStateOf(Dest.MATCH) }
    LaunchedEffect(dest, tour) { if (dest == null && tour == null && !state.kidTourSeen && kidTour == null) kidTour = 0 }
    SideEffect { state.tourOpen = tour != null || kidTour != null }
    val navBounds = remember { mutableStateMapOf<String, Rect>() }
    var rootBounds by remember { mutableStateOf(Rect.Zero) }
    val life = LocalLifecycleOwner.current
    DisposableEffect(life) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_STOP -> { state.foreground = false; state.saveCritical() }
                Lifecycle.Event.ON_START -> { state.foreground = true; state.ensureToday(); state.refresh() }
                else -> {}
            }
        }
        life.lifecycle.addObserver(obs)
        onDispose { life.lifecycle.removeObserver(obs) }
    }
    if (tickEnabled) LaunchedEffect(Unit) {
        while (true) { delay(1000); if (tour == null) state.tick()?.let { if (it == Pause.WIGGLE) { pause = it; state.say(Phrases.wiggleBanner) } } }
    }
    fun clearOverlays() { lesson = null; session = false; page = null; help = false; gmOpen = null; kidHelp = false }
    BackHandler(enabled = !state.backOwned && (kidHelp || lesson != null || session || page != null || gmOpen != null || dest != null)) {
        when {
            kidHelp -> kidHelp = false
            lesson != null -> lesson = null; session -> session = false; page != null -> page = null; gmOpen != null -> gmOpen = null
            stack.isNotEmpty() -> { dest = stack.removeAt(stack.lastIndex); parentsOpen = false }
            else -> { dest = null; parentsOpen = false }
        }
    }

    /** Moving between screens is never held back by the clock (T-02). Only starting something new is. */
    fun go(d: Dest?, push: Boolean = true) {
        if (d == dest && !session && lesson == null && page == null && gmOpen == null) return
        clearOverlays(); parentsOpen = false
        state.startRequest = null   // a tab or Back always leaves the time-up card (D-02)
        if (push && dest != null) stack.add(dest) else if (!push) stack.clear()
        if (d == Dest.MATCH || d == Dest.CHALLENGES) lastPlay = d
        dest = d
    }
    /** Opens Grown-ups once the grown-up check has been passed. */
    fun openParents() {
        state.returnToGame = state.activeGame   // a game that was open comes back when the grown-up leaves (D-04)
        clearOverlays()
        if (dest != null && dest != Dest.PARENTS) stack.add(dest)
        parentsOpen = true; dest = Dest.PARENTS
    }
    fun askParents() { if (dest == Dest.PARENTS && parentsOpen) return; state.requireGrownUp("Grown-ups area") { openParents() } }
    SideEffect { state.openParentsHook = { openParents() } }
    /** New lesson / puzzle / session: waits for the clock only when time is up (never blocks one already running). */
    fun startLesson(les: Lesson, placement: Boolean) {
        state.tryStart(TimeGate.Kind.LESSON) { if (!canStartNew(state, les)) lessonLimitNotice(state) else lesson = les to placement }
    }
    fun goTab(t: Tab) = go(when (t) { Tab.HOME -> null; Tab.LEARN -> Dest.LEARN; Tab.PUZZLES -> Dest.PUZZLES; Tab.PLAY -> lastPlay; Tab.MASTERS -> Dest.GM }, push = false)
    fun showTourStep(i: Int) {
        tour = i
        Tour.steps[i].dest?.let { d -> clearOverlays(); parentsOpen = false; dest = d }
    }
    fun endTour(backToParents: Boolean) {
        tour = null; state.tourSeen = true
        clearOverlays(); stack.clear()
        if (backToParents) { parentsOpen = true; dest = Dest.PARENTS } else { parentsOpen = false; dest = null }
    }
    var tourFromParents by remember { mutableStateOf(false) }
    fun Modifier.navTarget(key: String) = onGloballyPositioned { navBounds[key] = it.boundsInWindow() }
    val content: @Composable () -> Unit = {
        CompositionLocalProvider(LocalKidHelp provides { kidHelp = true }) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Kid.bg, Kid.bg2)))) {
            val l = lesson
            val pg = page
            val gm = gmOpen
            val screenKey = when { l != null -> "lesson"; session -> "session"; pg != null -> "page"; gm != null -> "gm"; else -> dest.tab().name + (if (dest == Dest.TROPHIES || dest == Dest.PARENTS) dest!!.name else "") }
            val pillShown = lesson != null || session || page != null || gmOpen != null || state.hideTabs
            AnimatedContent(screenKey, modifier = Modifier.padding(top = if (pillShown) 30.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f, 1.7f) else 0.dp)   /* Q-16: room for the pill at big fonts */.hiddenFromReaders(state.startRequest != null), transitionSpec = {
                (fadeIn(tween(220)) + scaleIn(spring(dampingRatio = 0.85f, stiffness = 380f), initialScale = 0.97f)) togetherWith fadeOut(tween(120))
            }, label = "screen") { k ->
                when (k) {
                    "lesson" -> l?.let { key(it.first.id, it.second) { LessonPlayer(state, it.first, onExit = { lesson = null }, placement = it.second,
                        onSeeMaster = { g -> lesson = null; gmOpen = g }) } }
                    "session" -> SessionRunner(state) { session = false }
                    "page" -> pg?.let { key(it.id) { PagePlayer(state, it) { page = null } } }
                    "gm" -> gm?.let { key(it.id) { GmPlay(state, it) { gmOpen = null } } }
                    else -> when (dest) {
                        null -> HomeScreen(state, onStart = { state.tryStart(TimeGate.Kind.LESSON) { session = true } }, onLesson = { les -> startLesson(les, false) },
                            onPuzzles = { go(Dest.PUZZLES) }, onTrophies = { go(Dest.TROPHIES) }, onParents = { askParents() },
                            gearModifier = Modifier.navTarget("GEAR"), heroModifier = Modifier.navTarget("START"), helpModifier = Modifier.navTarget("HELP"),
                            onMasters = { go(Dest.GM) },
                            onContinue = { kind -> state.returnToGame = kind; go(Dest.MATCH) })
                        Dest.LEARN -> LearnScreen(state, onSession = { state.tryStart(TimeGate.Kind.LESSON) { session = true } }, onPage = { pg -> state.tryStart(TimeGate.Kind.LESSON) { page = pg } }) { les, placement ->
                            startLesson(les, placement)
                        }
                        Dest.PUZZLES -> PuzzlesScreen(state)
                        Dest.MATCH, Dest.CHALLENGES -> PlayScreen(state, dest!!, onSegment = { d -> lastPlay = d; dest = d })
                        Dest.GM -> GrandmasterScreen(state)
                        Dest.TROPHIES -> TrophyRoomScreen(state, onBack = { go(null, push = false) })
                        Dest.PARENTS -> if (help) HelpScreen(state, onReplayTour = { tourFromParents = true; help = false; showTourStep(0) }, onClose = { help = false; parentsOpen = true })
                            else key(parentsOpen) { ParentsScreen(state, startUnlocked = parentsOpen, startOnMore = parentsMore, onHelp = { help = true },
                                onReplayTour = { tourFromParents = true; showTourStep(0) }, onReplayKidTour = { state.kidTourSeen = false; if (stack.isNotEmpty()) dest = stack.removeAt(stack.lastIndex) else dest = null; kidTour = 0 },
                                onBack = { if (stack.isNotEmpty()) dest = stack.removeAt(stack.lastIndex) else dest = null; parentsOpen = false },
                                onAdult = { state.adultPlay = true; dest = Dest.MATCH }) }
                    }
                }
            }
            TimeUpHost(state)
            // Nothing here writes state while composing (T-18, N-09): the shell's values are pushed after the frame.
            val inParents = dest == Dest.PARENTS
            val bucket = when {
                state.adultPlay || inParents -> null
                lesson != null || session || dest == Dest.LEARN -> "class"
                dest == Dest.MATCH -> "play"
                else -> "other"
            }
            val gateUp = state.gateOpen
            SideEffect {
                state.clocksHeld = inParents || !state.foreground || gateUp
                state.usageBucket = bucket
                if (state.adultPlay && dest != Dest.MATCH && dest != Dest.PARENTS) state.adultPlay = false
            }
            if (pause == Pause.WIGGLE && tour == null) WiggleBanner(onSkip = { pause = null })
            if (pillShown) TimePill(state, Modifier.align(Alignment.TopCenter).padding(top = 4.dp), small = true)
            KidHelpSheet(state, kidHelp, onClose = { kidHelp = false }, onGo = { d -> kidHelp = false; go(d) })
            if (tour == null && kidTour == null) TrophyToast(state)   // nothing pops up over a tour; queued trophies show after it
        }
        }
    }
    // Q-04: the screen is moved, not rebuilt, when the nav switches between the bottom bar and the side rail (rotation), so a game in progress stays on screen.
    val latestContent by rememberUpdatedState(content)
    val movableContent = remember { movableContentOf { latestContent() } }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().onGloballyPositioned { rootBounds = it.boundsInWindow() }) {
        // Owner-approved board-dominant design: on a tablet the Play and Puzzles tabs use the slim rail (landscape) or the bottom bar (portrait),
        // so the board gets the room; the time pill and the Grown-ups key stay in both. Chosen by tab, so nothing is rebuilt mid-game.
        val mode = navModeFor(maxWidth, maxHeight, dest == Dest.MATCH || dest == Dest.PUZZLES || dest == Dest.CHALLENGES)
        val current: Tab? = if (dest == Dest.PARENTS) null else dest.tab()   // Q-13: on Grown-ups no kid tab is lit
        val showNav = lesson == null && !session && page == null && gmOpen == null && !state.hideTabs
        CompositionLocalProvider(LocalNavShown provides (if (showNav) mode else null)) {
        if (mode != NavMode.BAR) {
            Row(Modifier.fillMaxSize().background(Kid.bg)) {
                if (showNav) Box(Modifier.hiddenFromReaders(state.modalOpen)) { KidRail(current, compact = mode == NavMode.RAIL_COMPACT, target = { Modifier.navTarget(it.name) }, onTab = ::goTab, state = state, onGrownUps = { askParents() }) }
                Box(Modifier.weight(1f).fillMaxHeight()) { movableContent() }
            }
        } else {
            Column(Modifier.fillMaxSize().background(Kid.bg)) {
                Box(Modifier.weight(1f).fillMaxWidth()) { movableContent() }
                if (showNav) Box(Modifier.hiddenFromReaders(state.modalOpen)) { KidBottomBar(current, target = { Modifier.navTarget(it.name) }, onTab = ::goTab, state = state, onGrownUps = { askParents() }) }
            }
        }
        }
        StartGateHost(state, if (showNav) mode else null)
        val t = tour
        if (t != null) {
            val step = Tour.steps[t]
            val target = Tour.targetKey(step, mode)?.let { navBounds[it] }?.translate(-rootBounds.left, -rootBounds.top)
            TourOverlay(state, t, mode, target,
                onBack = { if (t > 0) showTourStep(t - 1) },
                onNext = { if (t < Tour.steps.lastIndex) showTourStep(t + 1) else { endTour(tourFromParents); tourFromParents = false } },
                onSkip = { endTour(tourFromParents); tourFromParents = false })
        }
        val kt = kidTour
        if (t == null && kt != null) {
            val target = KidTour.steps[kt].target?.let { navBounds[it] }?.translate(-rootBounds.left, -rootBounds.top)
            KidTourOverlay(state, kt, mode, target,
                onNext = { if (kt < KidTour.steps.lastIndex) kidTour = kt + 1 else { kidTour = null; state.kidTourSeen = true } },
                onSkip = { kidTour = null; state.kidTourSeen = true })
        }
    }
}

/** Which navigation is on screen right now (null = none, e.g. inside a lesson): words like "the tabs below" must be true on every device (Q-11). */
internal val LocalNavShown = compositionLocalOf<NavMode?> { null }

internal fun navModeFor(w: androidx.compose.ui.unit.Dp, h: androidx.compose.ui.unit.Dp, boardTab: Boolean): NavMode = when {
    w < 600.dp -> NavMode.BAR
    boardTab && w < h -> NavMode.BAR
    h < 560.dp || boardTab -> NavMode.RAIL_COMPACT
    else -> NavMode.RAIL
}

/** True while a board is on screen: a trophy toast waits (UI-55, QA UI-G). */
internal fun trophyToastHeld(state: AppState) = state.activeGame != null || BoardGuard.boards > 0

@Composable
private fun TrophyToast(state: AppState) {
    val t = state.newTrophies.firstOrNull() ?: return
    @Suppress("UNUSED_VARIABLE") val tick = state.clockTick; @Suppress("UNUSED_VARIABLE") val ver = state.version
    if (trophyToastHeld(state)) return   // UI-55 / QA UI-G: never over a board (any board screen); it shows as soon as the board is left
    LaunchedEffect(t) { delay(3500); state.newTrophies = state.newTrophies.drop(1) }
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.TopCenter) {
        Row(Modifier.softShadow(16.dp, RoundedCornerShape(28.dp)).background(Kid.card, RoundedCornerShape(28.dp)).clickable { state.newTrophies = state.newTrophies.drop(1) }.padding(horizontal = 24.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(t.emoji, fontSize = 44.sp); Spacer(Modifier.width(12.dp))
            Column { Text("New trophy!", fontWeight = FontWeight.Bold, color = Kid.orange); Text(t.title, style = MaterialTheme.typography.titleLarge) }
        }
    }
}

/** A small, skippable note. A wiggle break never covers a game (T-23). */
@Composable
private fun WiggleBanner(onSkip: () -> Unit) {
    LaunchedEffect(Unit) { delay(25_000); onSkip() }
    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.BottomStart) {
        Row(Modifier.softShadow(12.dp, RoundedCornerShape(28.dp)).background(Kid.card, RoundedCornerShape(28.dp)).padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("🐛", fontSize = 32.sp)
            Column { Text("Wiggle break!", fontWeight = FontWeight.Bold, color = Kid.ink); Text("Stand up and stretch. You can keep playing.", fontSize = 16.sp, color = Kid.ink) }
            SoftButton("Skip", onClick = onSkip)
        }
    }
}

/** The "new lessons for today are done" notice: seen as well as heard (no silent taps). */
fun lessonLimitNotice(state: AppState) {
    state.showToast("That is all the new lessons for today. Puzzles and matches are still open.")
    state.say(Phrases.newLessonLimit)
}
