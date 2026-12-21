@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.example.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.Phrases
import kotlinx.coroutines.delay
import com.example.audio.Sfx
import com.example.chess.Outcome
import com.example.chess.Position

/** How a two-player game ended. winner: 0 white, 1 black, -1 draw. */
data class TwoPlayerEnd(val winner: Int, val why: String, val explain: String = why)

/** Pure helper (unit-tested): the end state of a pass-and-play game, using only the unmodified chess rules. */
object TwoPlayer {
    fun turnLabel(turn: Int) = if (turn == 0) "White's turn" else "Black's turn"
    fun turnPhrase(turn: Int) = if (turn == 0) Phrases.whiteTurn else Phrases.blackTurn
    fun flipped(turn: Int, flipEach: Boolean, manualFlip: Boolean) = (flipEach && turn == 1) xor manualFlip
    fun ended(g: com.example.chess.Game): TwoPlayerEnd? {
        val outcome = g.outcome()
        if (outcome == Outcome.ONGOING) return null
        val winner = if (outcome == Outcome.CHECKMATE) 1 - g.position.turn else -1
        return TwoPlayerEnd(winner, Endings.short(outcome), Endings.reason(outcome))
    }
    fun resigned(by: Int) = TwoPlayerEnd(1 - by, if (by == 0) "White gave up" else "Black gave up", if (by == 0) Phrases.whiteResigned else Phrases.blackResigned)
    val agreed = TwoPlayerEnd(-1, "Draw agreed", Endings.agreed)
    fun title(e: TwoPlayerEnd) = when (e.winner) { 0 -> "White wins!"; 1 -> "Black wins!"; else -> "It's a draw!" }
    /** The words on the result card. Speech uses this same sentence. */
    fun phrase(e: TwoPlayerEnd) = e.explain
    /** Q-17: the line under the headline on screen says each thing once ("Black gave up" is not followed by "Black gives up. White wins! Shake hands."). Speech still uses the full phrase. */
    fun screenExplain(e: TwoPlayerEnd): String? {
        if (e.why.endsWith("gave up")) return "Shake hands. Well played!"
        val rest = if (e.explain.startsWith(e.why, ignoreCase = true)) e.explain.drop(e.why.length).trimStart('.', ' ', ',', ':') else e.explain
        return rest.takeIf { it.isNotBlank() && !it.equals(e.why, ignoreCase = true) }
    }
}

private enum class Confirm(val q: String, val yes: String) { UNDO("Take back the last move?", "Yes, take it back"), DRAW("Do you both agree to a draw?", "Yes, it's a draw"), RESIGN("", "Yes, give up") }

/**
 * Pass-and-play: two people share one board. No engine moves at all; legal moves, check, mate and draws come from the
 * unmodified chess rules (Game/Position). Undo, Draw and Resign each ask to confirm first.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun TwoPlayerGame(state: AppState, flipEach: Boolean, onExit: () -> Unit, onAgain: () -> Unit, startFen: String = Position.START, baseSeconds: Int = 0, increment: Int = 0, resume: com.example.data.SavedMatch? = null) {
    val holder = remember {
        val h = GameHolder(resume?.fen ?: startFen)
        if (resume != null) h.load(resume.fen, resume.uci)
        h
    }
    var end by remember { mutableStateOf<TwoPlayerEnd?>(null) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    var manualFlip by remember { mutableStateOf(false) }
    val clockStart = resume?.baseSeconds ?: baseSeconds
    val liveInc = resume?.increment ?: increment
    var whiteClock by remember { mutableIntStateOf(if (resume != null) resume.whiteMs / 1000 else clockStart) }
    var blackClock by remember { mutableIntStateOf(if (resume != null) resume.blackMs / 1000 else clockStart) }
    var tools by remember { mutableStateOf(false) }
    val clockHist = remember { HashMap<Int, Pair<Int, Int>>() }   // clocks before each ply: Undo gives the time back
    var leaveAsk by remember { mutableStateOf(false) }
    val gameToken = remember { Any() }
    DisposableEffect(end == null) { state.claimGame(gameToken, if (end == null) "2p" else null, hideTabsToo = true); onDispose { state.releaseGame(gameToken, hideTabsToo = true) } }
    // Hardware Back always asks first while a game is on (NEW-05); with a question open it means "no, stay".
    BackHandler { if (confirm != null) confirm = null else if (leaveAsk) leaveAsk = false else if (end == null) leaveAsk = true else onExit() }
    var caption by remember { mutableStateOf<String?>(null) }
    var showCaption by remember { mutableStateOf(true) }
    var muted by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    val matchId = remember { resume?.id ?: "2p-${System.currentTimeMillis()}" }
    var spent by remember { mutableStateOf(resume?.spent == true) }
    var hush by remember { mutableStateOf(resume != null) }
    var announceResume by remember { mutableStateOf(resume != null) }
    val bag = remember { object { var done = false; var snap: com.example.data.SavedMatch? = null } }
    fun snapshot() = com.example.data.SavedMatch(
        matchId, "2p", holder.game.startPosition.fen(), holder.game.moves.map { it.uci() },
        0, whiteClock * 1000, blackClock * 1000, clockStart, liveInc, spent, state.adultPlay, 0, flipEach,
    )
    fun persist(critical: Boolean) {
        if (bag.done) return
        val s = snapshot()
        if (s.uci.isEmpty()) { com.example.data.Checkpoints.clear(state.progress, "2p"); return }   // UI-F
        bag.snap = s
        com.example.data.Checkpoints.put(state.progress, s)
        if (critical) state.saveCritical() else state.save()
    }
    bag.snap = snapshot()
    DisposableEffect(Unit) {
        onDispose {
            val s = bag.snap
            if (!bag.done && s != null && s.uci.isNotEmpty()) {
                com.example.data.Checkpoints.put(state.progress, s)
                state.saveCritical()
            } else if (!bag.done && s != null) { com.example.data.Checkpoints.clear(state.progress, "2p"); state.saveCritical() }
        }
    }
    fun finishWith(e: TwoPlayerEnd, speak: String = TwoPlayer.phrase(e)) {
        if (end != null) return
        end = e
        hush = false
        confirm = null; leaveAsk = false; paused = false
        bag.done = true
        com.example.data.Checkpoints.clear(state.progress, "2p")
        com.example.audio.Commentary2.stop(state)
        state.sound(if (e.winner >= 0) Sfx.Kind.SUCCESS else Sfx.Kind.MOVE)
        state.say(speak)
        com.example.data.Allowances.noteFinished(state.progress, matchId)
        // A game that ended before anyone moved (D-15) is not a finished game: no scrapbook page, and it was never counted.
        if (!state.adultPlay && holder.game.ply > 0) com.example.data.Scrapbook.add(state.progress, "Two players", holder.game.position.fen())
        state.saveCritical()
    }
    val rev = holder.rev
    val pos = holder.position
    val turn = pos.turn
    val check = end == null && pos.inCheck()

    LaunchedEffect(rev) {
        if (end != null) return@LaunchedEffect
        val e = TwoPlayer.ended(holder.game)
        if (e != null) {
            // The last move's own comment first (so a mate is described), then the result.
            val ply = holder.game.ply
            val line = if (ply > 0 && state.progress.commentary2On) CommentaryEngine.describe(holder.game.positionAt(ply - 1), holder.game.lastMove!!, ply) else null
            if (line != null) caption = line.text
            finishWith(e, speak = if (line != null && !muted) line.text + " " + TwoPlayer.phrase(e) else TwoPlayer.phrase(e))
        } else if (hush) {
            hush = false
            // A resumed game says whose turn it is (H-8), obeying the turn switch. Undo stays quiet.
            if (announceResume) {
                announceResume = false
                if (holder.game.ply > 0 && state.progress.turnAnnounceOn && !muted) state.say(if (pos.inCheck()) Phrases.sayCheck else TwoPlayer.turnPhrase(turn))
            }
        } else if (holder.game.ply > 0) {
            val ply = holder.game.ply
            val p = state.progress
            val line = CommentaryEngine.describe(holder.game.positionAt(ply - 1), holder.game.lastMove!!, ply)
            caption = if (p.commentary2On) line.text else null
            if (!spent) {
                com.example.data.Allowances.noteFirstMove(state.progress, matchId); spent = true
                com.example.data.Allowances.noteStarted(state.progress, !state.adultPlay)   // counted at the first move (D-13)
            }
            persist(true)
            com.example.audio.Commentary2.speakMove(state, muted, p.commentary2On, p.turnAnnounceOn, line.text, TwoPlayer.turnLabel(turn), if (pos.inCheck()) Phrases.sayCheck else TwoPlayer.turnPhrase(turn))
        }
    }

    // The clock starts with White's first move (NEW-07) and stops whenever the app is not on screen (G-31).
    LaunchedEffect(state.clocksHeld) { if (state.clocksHeld && end == null && holder.game.ply > 0) persist(true) }   // backgrounded or in Grown-ups: write now (G-32)
    LaunchedEffect(turn, end, confirm, leaveAsk, paused, state.clocksHeld, clockStart, rev, state.foreground) {
        if (clockStart <= 0 || end != null || confirm != null || leaveAsk || paused || state.clocksHeld || !state.foreground || holder.game.ply == 0) return@LaunchedEffect
        var ticks = 0
        while (true) {
            delay(1000)
            if (end != null || confirm != null || leaveAsk || paused || state.clocksHeld || !state.foreground) return@LaunchedEffect
            if (turn == 0) whiteClock-- else blackClock--
            val left = if (turn == 0) whiteClock else blackClock
            ticks++
            if (left > 0 && ticks % 10 == 0) persist(false)   // G-32
            if (left <= 0) {
                val (w, why) = Endings.flag(holder.position, turn)
                finishWith(TwoPlayerEnd(w, "Time ran out", why), why)
                return@LaunchedEffect
            }
        }
    }

    Box(Modifier.fillMaxSize().testTag("twoPlayer")) {
        val modalUp = (paused && end == null) || leaveAsk || confirm != null
        DisposableEffect(modalUp) { state.modalOpen = modalUp; onDispose { state.modalOpen = false } }
        Box(Modifier.fillMaxSize().hiddenFromReaders(modalUp)) {
        BoardLayout(board = { m ->
            ChessBoard(pos, m, flipped = TwoPlayer.flipped(turn, flipEach, manualFlip), lastMove = holder.game.lastMove, interactive = end == null && confirm == null && !paused && !leaveAsk,
                onMove = { mv ->
                    val side = turn
                    state.sound(soundFor(pos, mv)); clockHist[holder.game.ply] = whiteClock to blackClock; holder.play(mv)
                    if (clockStart > 0 && liveInc > 0) { if (side == 0) whiteClock += liveInc else blackClock += liveInc }
                }, showCoordinates = state.progress.showCoordinates)
        }, panel = {
            val bigFont = LocalDensity.current.fontScale > 1.25f   // QA UI-E: at big fonts the title gets its own line instead of being squeezed to "Tw…"
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundIconButton(KidIcons.arrowBack, "Back to Play", onClick = { if (end == null) leaveAsk = true else onExit() })
                Spacer(Modifier.width(12.dp))
                if (bigFont) Spacer(Modifier.weight(1f)) else Text("Two players", style = MaterialTheme.typography.titleLarge, color = Kid.ink, modifier = Modifier.weight(1f), maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                // D-07: the key lives here while the tabs are hidden; when the tab bar is showing it has its own, so only one is ever on screen
                if (state.hideTabs) { GrownUpsKey({ state.requireGrownUp("Grown-ups area") { state.openParentsHook?.invoke() } }, label = false); Spacer(Modifier.width(8.dp)) }
                SoftButton(if (tools) "Hide" else "Controls") { tools = !tools }
            }
            if (bigFont) Text("Two players", style = MaterialTheme.typography.titleLarge, color = Kid.ink, maxLines = 1)
            TurnBanner(turn, check, end)
            end?.let { e ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(TwoPlayer.title(e), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.testTag("twoPlayerResult").weight(1f, fill = false))
                    RoundIconButton(KidIcons.volumeUp, "Say it again", tint = Kid.sky, bg = Kid.skyTint, size = 56.dp) { state.sayRequested("${TwoPlayer.title(e)}. ${e.why}") }
                }
                Text(e.why, style = MaterialTheme.typography.titleLarge, color = Kid.ink)
                TwoPlayer.screenExplain(e)?.let { Text(it, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("twoPlayerExplain")) }
            }
            if (clockStart > 0 && end == null) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {   // QA UI-E / design: pills never squeezed into wrapped digits
                ClockPill(false, whiteClock, turn == 0)
                ClockPill(true, blackClock, turn == 1)
                if (holder.game.ply == 0) Text("Clock starts with White's first move", fontSize = 14.sp, color = Kid.soft, modifier = Modifier.align(Alignment.CenterVertically))
            }
            end?.let {
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton("Play again", icon = KidIcons.replay, color = TabColors.PLAY.color, onClick = onAgain)
                    SoftButton("Leave", icon = KidIcons.home, onClick = onExit)
                }
            }
            if (tools && end == null) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SoftButton("Undo", icon = KidIcons.undo) { if (end == null && holder.game.ply > 0) confirm = Confirm.UNDO }
                SoftButton("Draw", icon = KidIcons.handshake) { if (end == null) confirm = Confirm.DRAW }
                SoftButton("Resign", icon = KidIcons.flag) { if (end == null) confirm = Confirm.RESIGN }
                SoftButton("Flip", icon = KidIcons.swapVert) { manualFlip = !manualFlip }
                if (clockStart > 0) SoftButton(if (paused) "Resume clock" else "Pause clock", icon = KidIcons.pause) { paused = !paused; if (paused) persist(true) }
                SoftButton(if (muted) "Sound on" else "Mute all", icon = KidIcons.volumeOff) { muted = !muted; if (muted) com.example.audio.Commentary2.stop(state) }
                SoftButton("Leave", icon = KidIcons.home) { leaveAsk = true }
            }
            @Suppress("UNUSED_VARIABLE") val ver = state.version   // the switches below must redraw when they are toggled
            val pr = state.progress
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {   // QA UI-E: wraps as whole chips at large fonts
                SwitchChip("Say whose turn", pr.turnAnnounceOn, "turnSwitch") { state.update { it.turnAnnounceOn = !it.turnAnnounceOn }; if (!pr.turnAnnounceOn) com.example.audio.Commentary2.stop(state) }
                SwitchChip("Commentary", pr.commentary2On, "commentSwitch") { state.update { it.commentary2On = !it.commentary2On }; if (!pr.commentary2On) { caption = null; com.example.audio.Commentary2.stop(state) } }
            }
            if (pr.commentary2On && showCaption && end == null) Text(caption ?: (if (holder.game.ply > 0) "Commentary is on. I will tell you about the next move." else "Commentary is on. Make a move and I will tell you what happened."), fontSize = 18.sp, color = Kid.ink, modifier = Modifier.testTag("caption"))
            CapturedTray(pos, 0, mineLabel = "White took", theirsLabel = "Black took")
        }, fill = { MoveStory(holder.game, ply = holder.game.ply, fitHeight = true) })
        }
        if (paused && end == null && !leaveAsk && confirm == null) Box(Modifier.fillMaxSize().background(Color(0x991F2A44)).blockTouches().testTag("pausedScrim"), contentAlignment = Alignment.Center) {
            Column(Modifier.padding(24.dp).clip(RoundedCornerShape(32.dp)).background(Kid.card).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Clock paused", style = MaterialTheme.typography.headlineSmall, color = Kid.ink)
                Text("The board is locked until you start the clock again.", color = Kid.ink)
                BigButton("Start the clock", color = TabColors.PLAY.color) { paused = false }
            }
        }
        if (leaveAsk) {
            Box(Modifier.fillMaxSize().background(Color(0x991F2A44)).blockTouches().testTag("leaveAsk"), contentAlignment = Alignment.Center) {
                Column(Modifier.padding(24.dp).widthIn(max = 460.dp).clip(RoundedCornerShape(32.dp)).background(Kid.card).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Leave this game?", style = MaterialTheme.typography.headlineSmall)
                    Text(if (holder.game.ply > 0) "Your game is saved. You can come back to it with Continue in the Play tab." else "No move has been played yet, so there is nothing to save.", style = MaterialTheme.typography.bodyLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SoftButton("Stay") { leaveAsk = false }
                        BigButton("Leave", color = Kid.pink) { leaveAsk = false; onExit() }
                    }
                }
            }
        }
        confirm?.let { c ->
            Box(Modifier.fillMaxSize().background(Color(0x991F2A44)).blockTouches(), contentAlignment = Alignment.Center) {
                Column(Modifier.padding(24.dp).widthIn(max = 460.dp).softShadow(20.dp, RoundedCornerShape(32.dp)).clip(RoundedCornerShape(32.dp)).background(Kid.card).padding(24.dp)
                    .testTag("confirm"), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(if (c == Confirm.RESIGN) "Does ${if (turn == 0) "White" else "Black"} want to give up?" else c.q, style = MaterialTheme.typography.headlineSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        SoftButton("No", onClick = { confirm = null })
                        BigButton(c.yes, color = if (c == Confirm.RESIGN) Kid.pink else TabColors.PLAY.color) {
                            confirm = null
                            when (c) {
                                Confirm.UNDO -> if (holder.game.ply > 0) {
                                    hush = true; com.example.audio.Commentary2.stop(state)
                                    val back = clockHist[holder.game.ply - 1]
                                    holder.undo(1); caption = null
                                    if (clockStart > 0 && back != null) { whiteClock = back.first; blackClock = back.second }
                                }
                                Confirm.DRAW -> finishWith(TwoPlayer.agreed)
                                Confirm.RESIGN -> finishWith(TwoPlayer.resigned(turn))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TurnBanner(turn: Int, check: Boolean, end: TwoPlayerEnd?) {
    AnimatedContent(Triple(turn, check, end != null), transitionSpec = { (fadeIn(tween(180)) + scaleIn(spring(dampingRatio = 0.6f), initialScale = 0.9f)) togetherWith fadeOut(tween(120)) },
        label = "turn") { (t, ch, over) ->
        val white = t == 0
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Kid.card)
            .border(2.dp, Kid.line, RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 10.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).background(if (white) Color(0xFFF0D9B5) else Color(0xFFB58863), CircleShape), contentAlignment = Alignment.Center) {
                androidx.compose.foundation.Image(painterResource(if (white) com.example.R.drawable.piece_wk else com.example.R.drawable.piece_bk), null, Modifier.size(40.dp))
            }
            Spacer(Modifier.width(14.dp))
            Text(if (over) "Game over" else TwoPlayer.turnLabel(t), fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 26.sp,
                color = Kid.ink, modifier = Modifier.weight(1f).testTag("turnLabel"))
            if (ch && !over) Text("Check!", Modifier.background(Color(0xFFE5484D), RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 6.dp),
                color = Color.White, fontFamily = Nunito, fontWeight = FontWeight.Black, fontSize = 18.sp)
        }
    }
}

@Composable
fun SwitchChip(label: String, on: Boolean, tag: String, onToggle: () -> Unit) {
    Row(Modifier.testTag(tag).heightIn(min = 56.dp).clip(RoundedCornerShape(50)).background(if (on) Kid.skyTint else Kid.card2).border(2.dp, if (on) Kid.sky else Kid.line, RoundedCornerShape(50))
        .pressable(onClick = onToggle).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (on) "✔" else "✕", fontWeight = FontWeight.Black, color = Kid.ink)
        Text("$label: ${if (on) "On" else "Off"}", fontWeight = FontWeight.Bold, color = Kid.ink, fontSize = 16.sp, softWrap = false, maxLines = 1)
    }
}
