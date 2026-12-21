@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.Phrases
import com.example.audio.Sfx
import com.example.chess.Game
import com.example.chess.Move
import com.example.chess.Outcome
import com.example.chess.P
import com.example.chess.Position
import com.example.data.SrsCard
import com.example.data.Course
import com.example.engine.CoachReview
import com.example.engine.Ladder
import com.example.engine.Mistake
import com.example.engine.Rung
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A game against the computer. [mover] picks the bot's move (default: the ladder rung).
 * [judge] can end the game early (Challenges); it returns the winner (0/1/-1) or null to continue.
 */
@Composable
fun BotMatch(
    state: AppState, rung: Rung?, kidColor: Int, clockSeconds: Int?, startFen: String = Position.START,
    baseSeconds: Int = 0, increment: Int = 0, resume: com.example.data.SavedMatch? = null,
    header: @Composable () -> Unit = {}, allowReview: Boolean = true, maxHints: Int = 3,
    /** Research §3D: "Check? Capture? Threat?" strip and a blunder check when a move leaves a piece hanging; both fade as he improves. */
    coachPrompts: Boolean = false,
    mover: (suspend (Game) -> Move?)? = null,
    /** Leave this game (it stays saved so the child can come back). Null for challenges, which have their own Exit. */
    onLeave: (() -> Unit)? = null,
    /** False for challenges: they never touch the saved-game slot (G-03). */
    saveSlot: Boolean = true,
    /** Count this game against the daily game count at its first move (D-13). Off for challenges and lessons. */
    countGame: Boolean = saveSlot,
    judge: ((Game, Int) -> Int?)? = null,
    status: @Composable (Game, Int) -> Unit = { _, _ -> },
    onEnd: (winner: Int, game: Game) -> Unit,
) {
    val holder = remember {
        state.lastEndTitle = null; state.lastEndWhy = null   // a stale "time ran out" from an earlier game must not describe this one (G-02)
        val h = GameHolder(resume?.fen ?: startFen)
        if (resume != null) h.load(resume.fen, resume.uci)
        h
    }
    val scope = rememberCoroutineScope()
    var leaveAsk by remember { mutableStateOf(false) }
    var resignAsk by remember { mutableStateOf(false) }
    var thinking by remember { mutableStateOf(false) }
    var over by remember { mutableStateOf(false) }
    if (onLeave != null) {
        val gameToken = remember { Any() }
        DisposableEffect(over) { state.claimGame(gameToken, if (over) null else "ai"); onDispose { state.releaseGame(gameToken) } }
        androidx.activity.compose.BackHandler { if (leaveAsk) leaveAsk = false else if (resignAsk) resignAsk = false else if (!over) leaveAsk = true else onLeave() }
    }
    val matchId = remember { resume?.id ?: "ai-${System.currentTimeMillis()}" }
    var spent by remember { mutableStateOf(resume?.spent == true) }
    var hush by remember { mutableStateOf(resume != null) }
    val liveBase = resume?.baseSeconds ?: baseSeconds
    val liveInc = resume?.increment ?: increment
    var hintsLeft by remember { mutableIntStateOf(resume?.hints?.takeIf { it >= 0 && it <= maxHints } ?: maxHints) }
    var hintBusy by remember { mutableStateOf(false) }
    var hintMove by remember { mutableStateOf<Move?>(null) }
    var clock by remember { mutableIntStateOf(clockSeconds ?: 0) }
    val dual = liveBase > 0
    var whiteMs by remember { mutableIntStateOf(if (resume != null) resume.whiteMs else liveBase * 1000) }
    var blackMs by remember { mutableIntStateOf(if (resume != null) resume.blackMs else liveBase * 1000) }
    fun sideMs(side: Int) = if (side == 0) whiteMs else blackMs
    // clocks as they stood before each ply, so Undo can give the time back (QA nit: 2P/AI Undo did not restore clocks)
    val clockHist = remember { HashMap<Int, Pair<Int, Int>>() }
    fun addInc(side: Int) { if (dual && liveInc > 0) { if (side == 0) whiteMs += liveInc * 1000 else blackMs += liveInc * 1000 } }
    var kidMoves by remember { mutableIntStateOf(resume?.replay()?.let { g -> (0 until g.ply).count { i -> g.positionAt(i).turn == kidColor } } ?: 0) }
    var dangerSpoken by remember { mutableStateOf(false) }
    var pendingBlunder by remember { mutableStateOf<Move?>(null) }
    var checklistSpoken by remember { mutableStateOf(false) }
    val rev = holder.rev
    val pos = holder.position
    val kidTurn = pos.turn == kidColor && !over

    val bag = remember { object { var done = false; var snap: com.example.data.SavedMatch? = null } }
    fun snapshot() = com.example.data.SavedMatch(
        matchId, "ai", holder.game.startPosition.fen(), holder.game.moves.map { it.uci() },
        kidColor, whiteMs, blackMs, liveBase, liveInc, spent, state.adultPlay, rung?.level ?: 0, false, hintsLeft,
    )
    fun persist(critical: Boolean) {
        if (bag.done || !saveSlot) return
        val s = snapshot()
        if (s.uci.isEmpty()) { com.example.data.Checkpoints.clear(state.progress, "ai"); return }   // UI-F: no move yet (or all undone) = nothing to wait for
        bag.snap = s
        com.example.data.Checkpoints.put(state.progress, s)
        if (critical) state.saveCritical() else state.save()
    }
    bag.snap = snapshot()
    DisposableEffect(Unit) {
        onDispose {
            val s = bag.snap
            if (!bag.done && s != null && saveSlot && s.uci.isNotEmpty()) {
                com.example.data.Checkpoints.put(state.progress, s)
                state.saveCritical()
            } else if (!bag.done && s != null && saveSlot) { com.example.data.Checkpoints.clear(state.progress, "ai"); state.saveCritical() }
        }
    }
    fun finish(w: Int) {
        if (bag.done) return
        bag.done = true
        over = true
        if (saveSlot) com.example.data.Checkpoints.clear(state.progress)
        state.saveCritical()
        state.sound(if (w == kidColor) Sfx.Kind.SUCCESS else Sfx.Kind.MOVE)
        onEnd(w, holder.game.copy())
    }
    fun spend(side: Int, ms: Int) {
        if (!dual || ms <= 0) return
        if (side == 0) whiteMs -= ms else blackMs -= ms
        if (sideMs(side) <= 0) {
            val (w, why) = Endings.flag(holder.position, side)
            state.lastEndWhy = why; state.lastEndTitle = "Time ran out"
            finish(w)
        }
    }

    LaunchedEffect(Unit) {
        val already = (0 until holder.game.ply).any { holder.game.positionAt(it).turn == kidColor }
        if (already && !spent) { com.example.data.Allowances.noteFirstMove(state.progress, matchId); spent = true; persist(true) }
    }
    LaunchedEffect(state.clocksHeld) { if (state.clocksHeld && !over) persist(true) }
    LaunchedEffect(rev, state.clocksHeld) {
        if (over || state.clocksHeld) return@LaunchedEffect
        val g = holder.game
        judge?.invoke(g, kidMoves)?.let { finish(it); return@LaunchedEffect }
        g.winner()?.let { finish(it); return@LaunchedEffect }
        if (g.position.turn != kidColor) {
            thinking = true
            delay(if (rung != null && rung.level <= 3) 500 else 250)
            val t0 = System.nanoTime()
            val m = mover?.invoke(g.copy()) ?: rung?.let { state.engines.chooseMove(g.copy(), it) }
            val spent = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(0)
            thinking = false
            if (m != null && !over) {
                spend(1 - kidColor, spent)
                if (!over) { state.sound(soundFor(holder.position, m)); clockHist[holder.game.ply] = whiteMs to blackMs; holder.play(m); addInc(1 - kidColor); persist(true) }
            } else if (m == null && !over) judge?.invoke(holder.game, kidMoves)?.let { finish(it) }
        }
    }
    if (dual) LaunchedEffect(kidTurn, over, state.clocksHeld, rev, state.foreground) {
        if (state.clocksHeld || !kidTurn || over || !state.foreground) return@LaunchedEffect
        var ticks = 0
        while (kidTurn && !over && !state.clocksHeld && state.foreground && sideMs(kidColor) > 0) {
            delay(1000); spend(kidColor, 1000); ticks++
            if (!over && ticks % 10 == 0) persist(false)   // G-32: one write every 10 s, not every second; leaving/pausing/backgrounding writes at once
        }
    }
    // kid clock
    if (clockSeconds != null && !dual) LaunchedEffect(kidTurn, over, state.clocksHeld, state.foreground) {
        if (state.clocksHeld || !state.foreground) return@LaunchedEffect
        while (kidTurn && !over && clock > 0 && !state.clocksHeld && state.foreground) { delay(1000); clock-- }
        if (clock <= 0 && !over) {
            val (w, why) = Endings.flag(holder.position, kidColor)
            state.lastEndWhy = why; state.lastEndTitle = "Time ran out"
            finish(w)
        }
    }
    val danger = if (rung?.dangerGlow == true && kidTurn) hangingSquares(pos, kidColor) else emptySet()
    LaunchedEffect(danger.isNotEmpty(), rev) { if (danger.isNotEmpty() && !dangerSpoken) { dangerSpoken = true; state.say(Phrases.dangerWarn) } }

    /** The one way a child's move is played, whether it came from the board or from "Play it anyway" (T-12, G-16). */
    fun playKid(mv: Move) {
        val pos0 = holder.position
        state.sound(soundFor(pos0, mv)); hintMove = null; hintBusy = false; kidMoves++; clockHist[holder.game.ply] = whiteMs to blackMs; holder.play(mv); if (clockSeconds != null && !dual) clock += 10
        if (!spent) {
            com.example.data.Allowances.noteFirstMove(state.progress, matchId); spent = true
            com.example.data.Allowances.noteStarted(state.progress, countGame && saveSlot && !state.adultPlay)
        }
        addInc(kidColor)
        persist(true)
    }

    val modalUp = leaveAsk || resignAsk
    DisposableEffect(modalUp) { state.modalOpen = modalUp; onDispose { state.modalOpen = false } }
    Box(Modifier.fillMaxSize()) {
    Box(Modifier.fillMaxSize().hiddenFromReaders(modalUp)) {
    BoardLayout(board = { m ->
        ChessBoard(pos, m, flipped = kidColor == 1, lastMove = holder.game.lastMove, interactive = kidTurn && !thinking && !leaveAsk && !resignAsk,
            movable = { s -> val p = pos.at(s); p != 0 && P.color(p) == kidColor },
            onMove = { mv ->
                if (kidTurn) {
                    val before = hangingSquares(pos, kidColor)
                    val after = pos.play(mv).let { if (it.isCheckmate()) emptySet() else hangingSquares(it, kidColor) }
                    val hung = (after - before.map { if (it == mv.from) mv.to else it }.toSet()).isNotEmpty()
                    if (coachPrompts && hung && state.progress.showBlunderCheck && pendingBlunder == null) { pendingBlunder = mv; state.say(Phrases.blunderCheck) }
                    else {
                        if (coachPrompts) state.progress.logMove(hung)
                        playKid(mv)
                    }
                }
            },
            arrows = listOfNotNull(hintMove?.let { BoardArrow(it.from, it.to, BoardColors.arrowCoach) }), danger = danger, showCoordinates = state.progress.showCoordinates)
    }, panel = {
        header()
        // narrow panel (tablet landscape): the clocks sit on their own line under the name instead of squeezing it into one letter per line
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stackClocks = maxWidth < 330.dp || (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f && maxWidth < 480.dp)
            val clocks: @Composable () -> Unit = {
                if (dual) { ClockPill(false, whiteMs / 1000, pos.turn == 0 && !over); ClockPill(true, blackMs / 1000, pos.turn == 1 && !over) }
                else if (clockSeconds != null) Text("⏳ ${clock / 60}:${"%02d".format(clock % 60)}", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false,
                    color = if (clock < 60) Kid.pink else Kid.ink)
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(rung?.emoji ?: "🤖", fontSize = 48.sp); Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(rung?.name ?: "Challenge Bot", style = MaterialTheme.typography.titleLarge)
                    Text(when { over -> "Game over"; thinking -> "🤔 Thinking…"; kidTurn -> "👉 Your move!"; else -> "…" }, style = MaterialTheme.typography.bodyLarge)
                }
                RoundIconButton(KidIcons.volumeUp, "Say it again", tint = Kid.sky, bg = Kid.skyTint, size = 56.dp) {   // UI-27
                    state.sayRequested(when { over -> state.lastEndWhy ?: "Game over"; thinking -> "I am thinking"; kidTurn -> "Your move"; else -> "Wait for the bot" })
                }
                if (!stackClocks) { Spacer(Modifier.width(8.dp)); if (dual) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { clocks() } else clocks() }
            }
            if (stackClocks && (dual || clockSeconds != null)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { clocks() }
            }
        }
        status(holder.game, kidMoves)
        if (coachPrompts && kidTurn && state.progress.showChecklist && pendingBlunder == null) {
            LaunchedEffect(Unit) { if (!checklistSpoken) { checklistSpoken = true; state.say(Phrases.checklist) } }
            FlowRow(Modifier.fillMaxWidth().background(Kid.tint(Color(0xFFFFF3C4)), RoundedCornerShape(16.dp)).padding(10.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("👑 Check?", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Kid.ink, softWrap = false); Text("⚔️ Capture?", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Kid.ink, softWrap = false); Text("🎯 Threat?", fontSize = 20.sp, fontWeight = FontWeight.Bold, softWrap = false, color = Kid.ink)
            }
        }
        pendingBlunder?.let { mv ->
            Column(Modifier.fillMaxWidth().background(Kid.tint(Color(0xFFFFE0E0)), RoundedCornerShape(16.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("🛑 Safe? Could a piece of yours be taken?", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Kid.ink)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton("Think again", emoji = "🤔", color = Kid.primary) { state.progress.logMove(false); pendingBlunder = null }
                    SoftButton("Play it anyway", emoji = "▶") {
                        state.progress.logMove(true); pendingBlunder = null
                        playKid(mv)
                    }
                }
            }
        }
        if (danger.isNotEmpty()) Text("🟠 A glowing piece can be taken", color = Kid.orange, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        if (state.adultPlay) Text("Grown-up game", Modifier.background(Kid.skyTint, RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 6.dp), color = Kid.sky, fontWeight = FontWeight.ExtraBold)
        CapturedTray(pos, kidColor)   // UI-29: pieces taken, not letters
        // a roomy panel (tablet): the empty part tells what just happened and what to look for (Q-05/06/07 owner decision: use the space)
        if (LocalPanelRoom.current >= 520.dp) {
            if (kidTurn) CoachTip("Before you move: can they take something of yours? Can you take something of theirs?")
        }
    }, pinned = {   // Undo / Hint / Leave / Resign stay on screen at every font size (Q-23)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {   // design: Undo, Hint, Leave, Resign wrap as whole buttons in one block
                SoftButton("Undo", emoji = "↩️") {
                    if (thinking || over) return@SoftButton
                    val g = holder.game
                    val n = if (g.position.turn == kidColor) 2 else 1
                    if (g.ply - n >= 0 && g.ply >= n) { val back = clockHist[g.ply - n]; holder.undo(n); if (dual && back != null) { whiteMs = back.first; blackMs = back.second };  kidMoves = (kidMoves - 1).coerceAtLeast(0); hintMove = null; hintBusy = false; pendingBlunder = null; persist(true) }
                }
                SoftButton("Hint ($hintsLeft)", emoji = "💡") {
                    if (hintsLeft <= 0 || !kidTurn || hintBusy) return@SoftButton   // one hint at a time (G-19)
                    hintBusy = true; hintsLeft--; persist(false)
                    val asked = holder.game.ply; val askedPos = holder.position
                    scope.launch {
                        val m = state.engines.analyse(askedPos, 1, 10).firstOrNull()?.move
                        hintBusy = false
                        if (!over && holder.game.ply == asked) { hintMove = m; state.say(Phrases.hintArrow) }   // an answer for an old position is dropped
                    }
                }
                if (onLeave != null && !over) {
                    SoftButton("Leave", icon = KidIcons.arrowBack) { leaveAsk = true }
                    SoftButton("Resign", icon = KidIcons.flag) { resignAsk = true }
                }
            }
    }, fill = { MoveStory(holder.game, ply = holder.game.ply, fitHeight = true) })
    }
    if (leaveAsk) ModalCard("Leave this game?", if (holder.game.ply > 0) "Your game is saved. You can come back to it with Continue." else "No move has been played yet, so there is nothing to save.", "Stay", "Leave", onNo = { leaveAsk = false }) { leaveAsk = false; persist(true); onLeave?.invoke() }
    if (resignAsk) ModalCard("Give up this game?", "The game ends and the computer wins.", "No, keep playing", "Yes, give up", onNo = { resignAsk = false }, danger = true) {
        resignAsk = false
        state.lastEndWhy = "You gave up this game."; state.lastEndTitle = "You gave up"
        finish(1 - kidColor)
    }
    }
}

private enum class MatchStage { SETUP, PLAYING, RESULT, REVIEW, TWO }

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun MatchScreen(state: AppState, header: @Composable () -> Unit = { ScreenTitle("⚔️", "Play") }) {
    // Q-04: rotating the phone re-creates the screen; the stage, colour and game number survive, and the game itself comes back from its checkpoint (saved at every move)
    var stage by rememberSaveable { mutableStateOf(MatchStage.SETUP) }
    var colorChoice by remember { mutableIntStateOf(2) } // 0 white 1 black 2 surprise
    var kidColor by rememberSaveable { mutableIntStateOf(0) }
    // The last choice is remembered (G-28): timed or not, minutes, extra seconds.
    var timed by remember { mutableStateOf(state.progress.clockDefault) }
    var baseMin by remember { mutableIntStateOf(state.progress.twoClockMinutes.takeIf { it in listOf(5, 10, 15) } ?: if (state.progress.clockDefault) 15 else 5) }
    var incSec by remember { mutableIntStateOf(if (state.progress.clockDefault || state.progress.twoClockMinutes > 0) state.progress.twoClockIncrement.takeIf { it in listOf(0, 3, 10) } ?: 10 else 0) }
    // N-09: "With a clock" is chosen separately for vs a person and vs Computer, so a clocked 2P game never makes the next Computer game clocked
    var timed2 by remember { mutableStateOf(state.progress.twoClockOn) }
    fun rememberChoice() = state.update { it.clockDefault = timed; it.twoClockMinutes = baseMin; it.twoClockIncrement = incSec }
    fun rememberChoice2() = state.update { it.twoClockOn = timed2; it.twoClockMinutes = baseMin; it.twoClockIncrement = incSec }
    LaunchedEffect(Unit) { state.expireAdultIfOld() }
    var result by remember { mutableStateOf<Pair<Int, Game>?>(null) }
    var resumeMatch by remember { mutableStateOf<com.example.data.SavedMatch?>(when (stage) { MatchStage.PLAYING -> com.example.data.Checkpoints.ai(state.progress); MatchStage.TWO -> com.example.data.Checkpoints.twoPlayer(state.progress); else -> null }) }
    var gameNo by rememberSaveable { mutableIntStateOf(0) }
    var replaceAsk by remember { mutableStateOf<Pair<() -> Unit, () -> Unit>?>(null) }   // UI-16: Play! over a saved game asks first
    var levelChange by remember { mutableIntStateOf(0) }
    var vsPerson by rememberSaveable { mutableStateOf(false) }
    var flipEach by rememberSaveable { mutableStateOf(false) }
    // Back from Grown-ups opened inside a game: the game is shown again, not the setup page (D-04).
    LaunchedEffect(Unit) {
        val back = state.returnToGame   // not cleared at once: the screen can be re-created during the transition and the new one must see it too
        if (back == "ai") com.example.data.Checkpoints.ai(state.progress)?.let { s -> if (!s.adult || state.adultPlay) { resumeMatch = s; kidColor = s.kidColor; gameNo++; stage = MatchStage.PLAYING } }
        else if (back == "2p") com.example.data.Checkpoints.twoPlayer(state.progress)?.let { s -> if (!s.adult || state.adultPlay) { vsPerson = true; resumeMatch = s; flipEach = s.flip; gameNo++; stage = MatchStage.TWO } }
        if (back != null) { kotlinx.coroutines.delay(2500); state.returnToGame = null }
    }
    @Suppress("UNUSED_VARIABLE") val v = state.version
    val rung = Ladder.rung((state.progress.ladderLevel + state.progress.matchBias).coerceIn(0, Ladder.rungs.lastIndex))

    // after a rotation a finished game's result is gone: go back to the setup page; a game with no move yet simply starts again with the same colour
    val shownStage = if ((stage == MatchStage.RESULT || stage == MatchStage.REVIEW) && result == null) MatchStage.SETUP else stage
    when (shownStage) {
        MatchStage.SETUP -> BoxWithConstraints(Modifier.fillMaxSize()) { val wideSetup = maxWidth >= 840.dp && maxWidth > maxHeight; val pinPlay = maxWidth > maxHeight; val playH = if (maxHeight < 480.dp) 60.dp else 76.dp; // N-06: on a wide (landscape) screen Play! is pinned under the scrolling setup, so it is on screen at any font size and on a phone on its side
            var pinnedPlay: (@Composable () -> Unit)? = null
            Column(Modifier.fillMaxSize()) { Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            header()
            val accent = TabColors.PLAY.color
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                OpponentTile(KidIcons.smartToy, "vs Computer", !vsPerson, accent, Modifier.weight(1f)) { vsPerson = false }
                OpponentTile(KidIcons.group, "vs a person", vsPerson, accent, Modifier.weight(1f)) { vsPerson = true }
            }
            // A saved game is offered first, high on the screen, never hidden below the fold (UI-16).
            val savedAi = com.example.data.Checkpoints.ai(state.progress)
            val savedTwo = com.example.data.Checkpoints.twoPlayer(state.progress)
            val savedHere = if (vsPerson) savedTwo else savedAi
            // A saved grown-up game needs the grown-up check first (G-05). Resuming is never blocked by the clock.
            val resumeSaved: () -> Unit = {
                if (savedHere != null) {
                    val go = if (vsPerson) ({ resumeMatch = savedHere; flipEach = savedHere.flip; gameNo++; stage = MatchStage.TWO }) else ({ resumeMatch = savedHere; kidColor = savedHere.kidColor; gameNo++; stage = MatchStage.PLAYING })
                    if (savedHere.adult && !state.adultPlay) state.requireGrownUp("Resume the grown-up game") { state.adultPlay = true; go() } else go()
                }
            }
            if (savedHere != null) BigButton(if (vsPerson) "Continue your two-player game" else "Continue your game", icon = KidIcons.playArrow, color = Kid.sky, modifier = Modifier.fillMaxWidth().testTag(if (vsPerson) "resumeBtn2" else "resumeBtn")) { resumeSaved() }
            if (!vsPerson) {
                val oppCard: @Composable () -> Unit = {
                Column(Modifier.fillMaxWidth().softShadow(10.dp).clip(Kid.radius).background(TabColors.PLAY.tintColor).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(96.dp).background(Kid.card, RoundedCornerShape(28.dp)), contentAlignment = Alignment.Center) { Text(if (state.adultPlay) "♟" else rung.emoji, fontSize = 60.sp) }
                    Spacer(Modifier.width(18.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(if (state.adultPlay) "Adult computer" else "Today you play", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Kid.ink)
                        Text(if (state.adultPlay) "Strong setting. Not a rating." else rung.name, style = MaterialTheme.typography.headlineMedium)
                        if (state.adultPlay) Text("The child's level, stars, and minutes stay as they were.", style = MaterialTheme.typography.bodyLarge)
                        // level dots, wrapped 7 to a row so they stay big enough to count (as in the mockup)
                        if (!state.adultPlay) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            (0 until Ladder.rungs.size).chunked(7).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    row.forEach { i -> Box(Modifier.size(16.dp).background(if (i <= rung.level) accent else Kid.line, CircleShape)) }
                                }
                            }
                        }
                        if (!state.adultPlay) Text("Level ${rung.level + 1} of ${Ladder.rungs.size}", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Kid.ink)
                    }
                }
                    if (!state.adultPlay) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val bias = state.progress.matchBias
                        ChoiceChip("Easier", bias < 0, accent = TabColors.PLAY.color) { state.update { it.matchBias = -1 } }
                        ChoiceChip("Balanced", bias == 0, accent = TabColors.PLAY.color) { state.update { it.matchBias = 0 } }
                        ChoiceChip("Challenge me", bias > 0, accent = TabColors.PLAY.color) { state.update { it.matchBias = 1 } }
                    }
                }
                }
                val aiPlay: @Composable () -> Unit = {
                // Always enabled: if time is up or today's games are used, the grown-up screen explains it and offers "Ask a grown-up" (never a dead button).
                BigButton("Play!", icon = KidIcons.playArrow, color = accent, modifier = Modifier.fillMaxWidth().testTag("playBtn"), height = playH) {
                    val begin: () -> Unit = { state.tryStart(com.example.data.TimeGate.Kind.GAME) {
                        rememberChoice()
                        resumeMatch = null
                        kidColor = if (colorChoice == 2) (0..1).random() else colorChoice
                        gameNo++; stage = MatchStage.PLAYING; state.say(if (state.adultPlay) "Adult computer. Strong setting. Not a rating." else "You are playing ${rung.name}!")
                    } }
                    if (savedHere != null) replaceAsk = begin to resumeSaved else begin()
                }
                }
                val setupRest: @Composable () -> Unit = {
                Text("Pick your army", style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    ArmyTile("White", com.example.R.drawable.piece_wk, colorChoice == 0, accent, Modifier.weight(1f)) { colorChoice = 0 }
                    ArmyTile("Black", com.example.R.drawable.piece_bk, colorChoice == 1, accent, Modifier.weight(1f)) { colorChoice = 1 }
                    ArmyTile("Surprise", null, colorChoice == 2, accent, Modifier.weight(1f)) { colorChoice = 2 }
                }
                TimePick(timed, baseMin, incSec, { timed = it }, { baseMin = it }, { incSec = it })
                if (!pinPlay) aiPlay()
                }
                // a wide tablet: the opponent card on the left, army + clock + Play! on the right, so Play! never sits below the fold
                if (pinPlay) pinnedPlay = aiPlay
                if (wideSetup) Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) { oppCard() }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) { setupRest() }
                } else { oppCard(); setupRest() }
            } else {
                // N-06: a wide tablet puts the clock and Play! on the right, so Play! is on screen without scrolling
                val friendTop: @Composable () -> Unit = {
                Column(Modifier.fillMaxWidth().softShadow(10.dp).clip(Kid.radius).background(TabColors.PLAY.tintColor).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(72.dp).background(Kid.card, RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) { KIcon(KidIcons.handshake, accent, 40.dp) }
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text("Play with a friend", style = MaterialTheme.typography.headlineSmall)
                            Text("Take turns on this screen. White goes first.", style = MaterialTheme.typography.bodyMedium, color = Kid.soft)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().softShadow(6.dp).clip(Kid.radius).background(Kid.card).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    KIcon(KidIcons.swapVert, Kid.soft, 28.dp); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Turn the board each move", style = MaterialTheme.typography.titleMedium)
                        Text("Best when you sit across from each other.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(flipEach, { flipEach = it })
                }
                }
                val twoPlay: @Composable () -> Unit = {
                BigButton("Play!", icon = KidIcons.playArrow, color = accent, modifier = Modifier.fillMaxWidth().testTag("playBtn2"), height = playH) {
                    val begin: () -> Unit = { state.tryStart(com.example.data.TimeGate.Kind.GAME) {
                        rememberChoice2()
                        resumeMatch = null
                        gameNo++; stage = MatchStage.TWO; state.say(Phrases.twoPlayerStart)
                    } }
                    if (savedHere != null) replaceAsk = begin to resumeSaved else begin()
                }
                }
                val friendPlay: @Composable () -> Unit = {
                TimePick(timed2, baseMin, incSec, { timed2 = it }, { baseMin = it }, { incSec = it })
                    if (!pinPlay) twoPlay()
                }
                val friendTalk: @Composable () -> Unit = {
                val pr2 = state.progress
                Column(Modifier.fillMaxWidth().softShadow(6.dp).clip(Kid.radius).background(Kid.card).padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Talking during the game", style = MaterialTheme.typography.titleMedium)
                    Text("Both switches work without internet and use this device's voice.", style = MaterialTheme.typography.bodySmall)
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SwitchChip("Say whose turn", pr2.turnAnnounceOn, "setupTurnSwitch") { state.update { it.turnAnnounceOn = !it.turnAnnounceOn } }
                        SwitchChip("Commentary", pr2.commentary2On, "setupCommentSwitch") { state.update { it.commentary2On = !it.commentary2On } }
                    }
                }
                }
                if (pinPlay) pinnedPlay = twoPlay
                if (wideSetup) Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) { friendTop(); friendTalk() }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) { friendPlay() }
                } else { friendTop(); friendPlay(); friendTalk() }
            }
        }
            pinnedPlay?.let { pp -> Box(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = if (playH < 76.dp) 6.dp else 12.dp), contentAlignment = Alignment.Center) { Box(Modifier.widthIn(max = 560.dp)) { pp() } } }
            }
        // UI-F: "Keep my old game" goes straight back to it; "Start new" really replaces it (so an empty new game leaves nothing behind)
        replaceAsk?.let { (go, keep) -> ModalCard("Start a new game?", "Your saved game will be replaced. Keep it, or start a new one?", "Keep my old game", "Start new", onNo = { replaceAsk = null; keep() }) {
            replaceAsk = null; com.example.data.Checkpoints.clear(state.progress, if (vsPerson) "2p" else "ai"); state.saveCritical(); go()
        } }
        }
        MatchStage.TWO -> key(gameNo) { TwoPlayerGame(state, if (resumeMatch?.kind == "2p") resumeMatch!!.flip else flipEach, onExit = { stage = MatchStage.SETUP }, onAgain = { state.tryStart(com.example.data.TimeGate.Kind.GAME) { resumeMatch = null; gameNo++ } }, baseSeconds = if (timed2) baseMin * 60 else 0, increment = if (timed2) incSec else 0, resume = resumeMatch?.takeIf { it.kind == "2p" }) }
        MatchStage.PLAYING -> key(gameNo) {
            val adultResume = resumeMatch?.adult == true
            SideEffect { if (adultResume) state.adultPlay = true }
            val playRung = if (state.adultPlay || adultResume) Ladder.adult else resumeMatch?.takeIf { it.kind == "ai" }?.let { Ladder.rung(it.rung) } ?: rung
            BotMatch(state, playRung, kidColor, null, baseSeconds = if (timed) baseMin * 60 else 0, increment = if (timed) incSec else 0, resume = resumeMatch?.takeIf { it.kind == "ai" }, coachPrompts = true, onLeave = { stage = MatchStage.SETUP }, onEnd = { w, g ->
                result = w to g
                val r = when (w) { kidColor -> 1; -1 -> 0; else -> -1 }
                val before = state.progress.ladderLevel
                state.update { p ->
                    if (!state.adultPlay) {
                        p.ladderResults.add(r); p.gamesPlayed++
                        com.example.data.Scrapbook.add(p, "Game", g.position.fen())
                    }
                    if (!state.adultPlay && r == 1) p.maxLadderBeaten = maxOf(p.maxLadderBeaten, playRung.level)
                    if (!state.adultPlay) {
                        val nl = Ladder.adjust(p.ladderLevel, p.ladderResults)
                        if (nl != p.ladderLevel) { p.ladderLevel = nl; p.ladderResults.clear() }
                    }
                }
                levelChange = state.progress.ladderLevel - before
                val explain = state.lastEndWhy ?: Endings.reason(g.outcome())
                state.lastEndWhy = explain
                state.say(explain)
                stage = MatchStage.RESULT
            })
        }
        MatchStage.RESULT -> {
            val (w, g) = result!!
            val why = state.lastEndWhy ?: Endings.reason(g.outcome())
            var sand by remember(g) { mutableStateOf<com.example.chess.Position?>(null) }
            var teach by remember(g) { mutableStateOf(false) }
            BoxWithConstraints(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                val wide = maxWidth >= 720.dp && sand == null
                val big = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f
                val boardSize = if (wide && maxHeight < 480.dp) 240.dp else if (wide) minOf(460.dp, maxHeight - 32.dp).coerceAtLeast(300.dp) else if (big) 120.dp else 200.dp   // big words need the room (Q-15); a tablet fills its empty half with a bigger board (Q-17)
                val info: @Composable () -> Unit = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {   // UI-17: a picture first
                        KIcon(when (w) { kidColor -> KidIcons.trophy; -1 -> KidIcons.handshake; else -> KidIcons.favorite }, when (w) { kidColor -> Kid.gold; -1 -> Kid.sky; else -> Kid.pink }, 56.dp)
                        Text(when (w) { kidColor -> "You won!"; -1 -> "A draw!"; else -> "Good game!" }, style = MaterialTheme.typography.headlineMedium)
                    }
                    // Q-17: say it once. The line under the picture is dropped when the reason already says the same ("You gave up" / "You gave up this game.")
                    (state.lastEndTitle ?: outcomeText(g)).let { head -> if (!why.contains(head, ignoreCase = true)) Text(head, style = MaterialTheme.typography.titleLarge, color = Kid.ink) }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(why, style = MaterialTheme.typography.bodyLarge, textAlign = if (wide) TextAlign.Start else TextAlign.Center, modifier = Modifier.weight(1f, fill = false))
                        RoundIconButton(KidIcons.volumeUp, "Say it again", tint = Kid.sky, bg = Kid.skyTint, size = 56.dp) { state.sayRequested("${state.lastEndTitle ?: outcomeText(g)}. $why") }
                    }
                    if (teach) Text("Show a grown-up this board, then tap Done. Nothing is scored.", style = MaterialTheme.typography.bodyLarge)
                    if (levelChange > 0 && !state.adultPlay) Text("Next time you meet ${Ladder.rung(state.progress.ladderLevel).name}!", style = MaterialTheme.typography.titleLarge, color = Kid.primary)
                }
                val short = maxHeight < 480.dp
                val buttons: @Composable () -> Unit = {
                    // on a phone every button is full width (even widths, one under the other); on a tablet they wrap side by side (Q-15, Q-17)
                    val bm = if (!wide || (short && big)) Modifier.fillMaxWidth() else Modifier
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (w != kidColor) BigButton("Find my mistake", modifier = bm, emoji = "🦉", color = Kid.primary) { stage = MatchStage.REVIEW }
                        BigButton("Play again", modifier = bm, emoji = "🔁", color = Kid.green) { stage = MatchStage.SETUP }
                        SoftButton("Try another move", modifier = bm) { sand = if (g.ply > 0) g.positionAt(g.ply - 1) else g.position }
                        SoftButton(if (teach) "Done" else "Show a grown-up", modifier = bm) { teach = !teach }
                    }
                }
                val words: @Composable () -> Unit = { info(); buttons() }
                if (sand != null) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                        Text("Trying another move. The saved result does not change.", style = MaterialTheme.typography.titleLarge)
                        Box(Modifier.size(260.dp)) { ChessBoard(sand!!, Modifier.fillMaxSize(), interactive = true, onMove = { m -> if (sand!!.isLegal(m)) sand = sand!!.play(m) }) }
                        SoftButton("Back to the result") { sand = null }
                    }
                } else if (wide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(boardSize)) { ChessBoard(g.position, Modifier.fillMaxSize(), interactive = false) }
                        // the words scroll, the buttons stay pinned under them (Q-15)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) { info() }
                            buttons()
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(boardSize)) { ChessBoard(g.position, Modifier.fillMaxSize(), interactive = false) }
                            info()
                        }
                        buttons()   // the four buttons are pinned under the scrolling words (Q-15)
                    }
                }
            }
            Confetti(if (w == kidColor && sand == null) 1 else 0)
        }
        MatchStage.REVIEW -> CoachReviewView(state, result!!.second, kidColor, creditChild = !state.adultPlay) { stage = MatchStage.SETUP }
    }
}

fun outcomeText(g: Game) = Endings.short(g.outcome())

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun TimePick(timed: Boolean, baseMin: Int, incSec: Int, onTimed: (Boolean) -> Unit, onBase: (Int) -> Unit, onInc: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip("No clock", !timed, accent = TabColors.PLAY.color) { onTimed(false) }
            ChoiceChip("With a clock", timed, accent = TabColors.PLAY.color) { onTimed(true) }
        }
        if (timed) {
            Text("Each side gets the same time. Extra seconds are added once, after a legal move.", style = MaterialTheme.typography.bodyLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip("5 min", baseMin == 5, accent = TabColors.PLAY.color) { onBase(5) }
                ChoiceChip("10 min", baseMin == 10, accent = TabColors.PLAY.color) { onBase(10) }
                ChoiceChip("15 min", baseMin == 15, accent = TabColors.PLAY.color) { onBase(15) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip("No extra seconds", incSec == 0, accent = TabColors.PLAY.color) { onInc(0) }
                ChoiceChip("+3 seconds", incSec == 3, accent = TabColors.PLAY.color) { onInc(3) }
                ChoiceChip("+10 seconds", incSec == 10, accent = TabColors.PLAY.color) { onInc(10) }
            }
        }
    }
}

@Composable
fun ChoiceTile(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) Kid.primary else Kid.card, label = "tile")
    Box(modifier.heightIn(min = 76.dp).softShadow(if (selected) 10.dp else 4.dp, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp)).background(bg).pressable(onClick = onClick).padding(12.dp),
        contentAlignment = Alignment.Center) {
        Text(label, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = if (selected) Color.White else Kid.ink, textAlign = TextAlign.Center)
    }
}

@Composable
private fun OpponentTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, selected: Boolean, accent: Color, modifier: Modifier, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) accent else Kid.card, label = "opp")
    // QA UI-D: at big fonts the icon sits above the words so a word is never split ("vs Compu")
    val bigFont = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f
    BoxWithConstraints(modifier) {
    // Q-19: stack icon over words whenever the tile is narrow, so "vs Computer" never wraps onto two lines
    val big = bigFont || maxWidth < 190.dp
    val content: @Composable () -> Unit = {
        KIcon(icon, if (selected) Color.White else accent, 30.dp)
        if (big) Spacer(Modifier.height(4.dp)) else Spacer(Modifier.width(10.dp))
        Text(label, fontFamily = Nunito, fontSize = if (big) 16.sp else 18.sp, lineHeight = if (big) 19.sp else 21.sp, fontWeight = FontWeight.ExtraBold, color = if (selected) Color.White else Kid.ink,
            maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier)
    }
    val m = Modifier.fillMaxWidth().heightIn(min = 72.dp).softShadow(if (selected) 10.dp else 4.dp, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp)).background(bg)
        .pressable(onClick = onClick).semantics(mergeDescendants = true) { this.selected = selected; role = Role.RadioButton }.padding(horizontal = if (big) 8.dp else 16.dp, vertical = 12.dp)
    if (big) Column(m, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) { content() }
    else Row(m, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) { content() }
    }
}

@Composable
private fun ArmyTile(label: String, piece: Int?, selected: Boolean, accent: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.heightIn(min = 120.dp).softShadow(if (selected) 10.dp else 4.dp, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp)).background(Kid.card)
        .border(3.dp, if (selected) accent else Color.Transparent, RoundedCornerShape(24.dp)).pressable(onClick = onClick)
        .semantics(mergeDescendants = true) { this.selected = selected; role = Role.RadioButton }.padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
        if (piece != null) androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(piece), contentDescription = null, modifier = Modifier.size(52.dp))
        else KIcon(KidIcons.shuffle, if (selected) accent else Kid.soft, 44.dp)
        Text(label, fontFamily = Nunito, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Kid.ink)
        // a filled tick under the chosen army, so the choice reads without relying on colour alone
        Box(Modifier.size(26.dp).background(if (selected) accent else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
            if (selected) KIcon(KidIcons.check, Color.White, 18.dp)
        }
    }
}

/**
 * Own-game review (research §3G): 1) the child scrubs through his moves and marks where he thinks he went wrong,
 * 2) the coach shows the biggest swing and compares, 3) he solves each mistake position as a puzzle. All go to SRS.
 */
@Composable
fun CoachReviewView(state: AppState, game: Game, kidColor: Int, creditChild: Boolean = true, onDone: () -> Unit) {
    var mistakes by remember { mutableStateOf<List<Mistake>?>(null) }
    var idx by remember { mutableIntStateOf(0) }
    var marked by remember { mutableStateOf<Int?>(null) }  // ply index, -1 = "no mistake"
    var compared by remember { mutableStateOf(false) }
    LaunchedEffect(game) {
        state.say(Phrases.reviewMark)
        mistakes = runCatching { CoachReview(state.engines).review(game, kidColor) }.getOrDefault(emptyList())
        val ms = mistakes!!
        if (!creditChild) return@LaunchedEffect
        state.update { p ->
            p.bump(p.reviewsByDay)
            ms.forEach { m ->
                p.coachMotifs[m.motif.name] = (p.coachMotifs[m.motif.name] ?: 0) + 1
                val id = "c:${m.fenBefore}|${m.better.uci()}"
                p.srs[id] = com.example.data.Srs.new(id, System.currentTimeMillis())
                if (creditChild) {
                    val packed = com.example.data.PracticeSpots.pack(m.fenBefore, m.better.uci())
                    if (com.example.data.PracticeSpots.legal(packed) != null && packed !in p.practiceQueue && p.practiceQueue.size < 12) p.practiceQueue.add(packed)
                }
            }
        }
    }
    val ms = mistakes
    val biggest = ms?.maxByOrNull { if (it.motif == com.example.engine.Motif.MISSED_MATE || it.motif == com.example.engine.Motif.ALLOWED_MATE) 100_000 + it.loss else it.loss }
    val ordered = ms?.let { l -> listOfNotNull(biggest) + l.filter { it != biggest } }
    when {
        marked == null -> MarkMistake(state, game, kidColor) { marked = it }
        ms == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("🦉", fontSize = 100.sp); CircularProgressIndicator(); Text("Coach is looking at your game…", style = MaterialTheme.typography.titleLarge) }
        }
        !compared -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val spotted = biggest != null && marked == biggest.ply
            val none = biggest == null
            LaunchedEffect(Unit) { state.say(when { none -> Phrases.coachNone; spotted -> Phrases.reviewYouSpotted; else -> Phrases.reviewCoachSees }) }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(24.dp)) {
                Text(if (spotted || (none && marked == -1)) "🎯" else "🦉", fontSize = 100.sp)
                val moveNo: (Int) -> String = { ply -> "move ${ply / 2 + 1}" }
                Text(when {
                    none && marked == -1 -> "You said no big mistake, and the coach agrees!"
                    none -> "The coach found no big mistakes. Super playing!"
                    spotted -> "Yes! You spotted it: ${moveNo(biggest!!.ply)}."
                    marked == -1 -> "The coach found one: ${moveNo(biggest!!.ply)}."
                    else -> "You picked ${moveNo(marked!!)}. The coach's biggest one was ${moveNo(biggest!!.ply)}."
                }, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                BigButton(if (none) "Done" else "Solve it!", emoji = if (none) "✔" else "🧩", color = Kid.green) { if (none) onDone() else { compared = true; state.say(Phrases.reviewSolve) } }
            }
        }
        idx >= ordered!!.size -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            LaunchedEffect(idx) { state.say(Phrases.coachOutro) }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("🦉", fontSize = 100.sp)
                Text("Great job! These are in your review list now.", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                BigButton("Done", emoji = "✔", color = Kid.green, onClick = onDone)
            }
        }
        else -> key(idx) { MistakeCard(state, ordered[idx], kidColor, idx, ordered.size) { idx++ } }
    }
}

/** Step 1 of the review: scrub through the game; tap "This one!" on the move you think was the mistake. */
@Composable
private fun MarkMistake(state: AppState, game: Game, kidColor: Int, onMark: (Int) -> Unit) {
    val kidPlies = remember(game) { (0 until game.ply).filter { game.positionAt(it).turn == kidColor } }
    if (kidPlies.isEmpty()) { LaunchedEffect(Unit) { onMark(-1) }; return }
    var k by remember(game) { mutableIntStateOf(kidPlies.lastIndex) }
    val ply = kidPlies[k]
    val after = remember(ply) { game.positionAt(ply).play(game.moves[ply]) }
    BoardLayout(board = { mod ->
        ChessBoard(after, mod, flipped = kidColor == 1, lastMove = game.moves[ply], interactive = false, showCoordinates = state.progress.showCoordinates)
    }, panel = {
        Text("🦉 Find your mistake", style = MaterialTheme.typography.titleLarge, color = Kid.primary)
        CoachBubble(Phrases.reviewMark, state)
        Text("Move ${k + 1} of ${kidPlies.size}", style = MaterialTheme.typography.headlineSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftButton("Back", emoji = "◀") { if (k > 0) k-- }
            SoftButton("Next", emoji = "▶") { if (k < kidPlies.lastIndex) k++ }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("This one!", emoji = "👆", color = Kid.orange) { onMark(ply) }
            SoftButton("No mistake", emoji = "😎") { onMark(-1) }
        }
    })
}

@Composable
private fun MistakeCard(state: AppState, m: Mistake, kidColor: Int, i: Int, n: Int, onNext: () -> Unit) {
    val pos = remember(m) { Position.fromFen(m.fenBefore) }
    var shown by remember(m) { mutableStateOf(pos) }
    var last by remember(m) { mutableStateOf<Move?>(m.played) }
    var solved by remember(m) { mutableStateOf(false) }
    var revealed by remember(m) { mutableStateOf(false) }
    var stage by remember(m) { mutableIntStateOf(0) } // 0 show played, 1 try
    val hints = remember(m) { HintState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(m) {
        state.say(Phrases.coachIntro)
        shown = pos.play(m.played); delay(1800)
        shown = pos; last = null; stage = 1; state.say(Phrases.coachTry)
    }
    fun reveal(found: Boolean) {
        solved = true; revealed = true; shown = pos.play(m.better); last = m.better
        if (found) { state.sound(Sfx.Kind.STAR); state.say(Phrases.coachYouFoundIt + " " + m.explanation) } else state.say(m.explanation)
    }
    BoardLayout(board = { mod ->
        ChessBoard(shown, mod, flipped = kidColor == 1, lastMove = last, interactive = stage == 1 && !solved,
            movable = { s -> val p = shown.at(s); p != 0 && P.color(p) == kidColor },
            onMove = { mv ->
                if (mv == m.better) reveal(true)
                else scope.launch {
                    // accept any move that is about as good as the engine's choice
                    val good = state.engines.analyse(pos, 1, 10, listOf(mv)).firstOrNull()
                    val best = state.engines.analyse(pos, 1, 10).firstOrNull()
                    if (good != null && best != null && good.score >= best.score - 50) { reveal(true) }
                    else if (hints.miss(state, pos, listOf(m.better), null) && hints.level >= 3) {}
                }
            },
            highlights = if (!solved) hints.highlights(listOf(m.better)) else emptySet(),
            arrows = if (revealed) listOf(BoardArrow(m.better.from, m.better.to, BoardColors.arrowCoach)) else hints.arrows(listOf(m.better)))
    }, panel = {
        Text("Coach Review  ${i + 1} / $n", style = MaterialTheme.typography.titleLarge, color = Kid.primary)
        CoachBubble(when { revealed -> m.explanation; stage == 0 -> "Let's look at this moment!"; else -> Phrases.coachTry }, state)
        Spacer(Modifier.weight(1f, fill = false))
        if (!revealed && stage == 1) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftButton("Hint", emoji = "💡") { hints.next(state, pos, listOf(m.better), null) }
            SoftButton("Show me", emoji = "👀") { reveal(false) }
        }
        if (revealed) BigButton(if (i + 1 < n) "Next" else "Finish", emoji = "▶", color = Kid.green, modifier = Modifier.fillMaxWidth(), onClick = onNext)
    })
}
