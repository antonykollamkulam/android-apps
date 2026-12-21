package com.example.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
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
import com.example.chess.P
import com.example.data.GmGame
import com.example.data.Totals
import com.example.chess.Position
import kotlinx.coroutines.delay

object GmRules {
    val phaseNames = mapOf(1 to "Pieces & Mates", 2 to "Openings", 3 to "Middlegame", 4 to "Endgames", 5 to "Tournament")
    /** Games unlock with the course: a game's phase must be reached. */
    fun unlocked(state: AppState, g: GmGame) = g.phase <= state.course.currentPhase(state.progress)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GrandmasterScreen(state: AppState) {
    var playing by remember { mutableStateOf<GmGame?>(null) }
    var watch by remember { mutableStateOf(false) }
    var phase by remember { mutableIntStateOf(0) }
    var theme by remember { mutableStateOf<String?>(null) }
    @Suppress("UNUSED_VARIABLE") val v = state.version
    // The master library is read on a background thread (QA Q-25); until then show a loading card instead of freezing the app.
    var ready by remember { mutableStateOf(state.content.gmReady) }
    if (!ready) {
        LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { state.content.gmGames }; ready = true }
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("♟️", fontSize = 64.sp)
            Spacer(Modifier.height(12.dp))
            Text("Getting the master games ready…", fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            CircularProgressIndicator(Modifier.size(40.dp))
        }
        return
    }
    playing?.let { g -> GmPlay(state, g, watch = watch) { playing = null }; return }
    var howTo by remember { mutableStateOf(!state.mastersHowToSeen) }
    if (howTo) { MastersHowTo(state) { state.mastersHowToSeen = true; howTo = false }; return }
    val games = state.content.gmGames
    var showFilter by remember { mutableStateOf(false) }
    val accent = TabColors.MASTERS.color
    val p = state.progress
    val canPlay = games.count { GmRules.unlocked(state, it) }
    val resumeGame = games.firstOrNull { it.id in p.gmResume && GmRules.unlocked(state, it) }
    val nextGame = resumeGame ?: games.filter { GmRules.unlocked(state, it) && it.id !in p.gmDone }.sortedWith(compareBy({ it.phase }, { it.year })).firstOrNull()
    val shown = games.filter { (phase == 0 || it.phase == phase) && (theme == null || theme in it.themes) }.sortedWith(compareBy({ !GmRules.unlocked(state, it) }, { it.phase }, { it.year }))
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyVerticalGrid(GridCells.Adaptive(320.dp), Modifier.widthIn(max = 1200.dp).fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ChoiceChip("Find the move", !watch, accent = TabColors.MASTERS.color) { watch = false }
                ChoiceChip("Watch and learn", watch, accent = TabColors.MASTERS.color) { watch = true }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            TopBar("Masters", onHelp = LocalKidHelp.current) {
                StatChip(KidIcons.cCrown, accent, "${Totals.gmDone(p)} of ${games.size}", "games done") { state.sayRequested("${Totals.gmDone(p)} of ${games.size} games done") }
            }
        }
        if (nextGame != null) item(span = { GridItemSpan(maxLineSpan) }) { MastersHero(state, nextGame, resumeGame != null) { state.tryStart(com.example.data.TimeGate.Kind.LESSON) { playing = nextGame } } }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val on = showFilter || theme != null || phase != 0
                    Row(Modifier.heightIn(min = 56.dp).softShadow(4.dp, RoundedCornerShape(50)).clip(RoundedCornerShape(50)).background(if (on) accent else Kid.card)
                        .border(2.dp, if (on) accent else Kid.line, RoundedCornerShape(50)).pressable(shape = RoundedCornerShape(50)) { showFilter = !showFilter }
                        .semantics(mergeDescendants = true) { contentDescription = if (showFilter) "Hide themes" else "Pick a theme"; role = Role.Button }
                        .padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        KIcon(KidIcons.tune, if (on) Color.White else Kid.ink, 26.dp); Spacer(Modifier.width(10.dp))
                        Text("Themes", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, color = if (on) Color.White else Kid.ink)
                    }
                    // UI-41: a crown and "N ready" instead of "Can play · N"
                    Row(Modifier.background(TabColors.MASTERS.tintColor, RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 10.dp).semantics(mergeDescendants = true) { contentDescription = "$canPlay games ready" },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        KIcon(KidIcons.cCrown, accent, 22.dp)
                        Text("$canPlay ready", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = accent)
                    }
                }
                androidx.compose.animation.AnimatedVisibility(showFilter) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pill("All", accent, selected = phase == 0) { phase = 0 }
                            games.map { it.phase }.distinct().sorted().forEach { ph -> Pill(GmRules.phaseNames[ph] ?: "Island $ph", accent, selected = phase == ph) { phase = ph } }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pill("Any theme", Kid.orange, selected = theme == null) { theme = null }
                            games.flatMap { it.themes }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.forEach { t ->
                                Pill(t.replaceFirstChar { it.uppercase() }, Kid.orange, selected = theme == t) { theme = if (theme == t) null else t }
                            }
                        }
                    }
                }
            }
        }
        items(shown, key = { it.id }) { g -> GameCard(state, g, onPlay = { state.tryStart(com.example.data.TimeGate.Kind.LESSON) { playing = g } }) }
    }
    }
}

/** "Keep going" / "Up next" card: a little board of where the game stands, and one big white button. */
@Composable
private fun MastersHero(state: AppState, g: GmGame, resume: Boolean, onGo: () -> Unit) {
    val accent = TabColors.MASTERS.color
    val at = state.progress.gmResume[g.id]
    val pos = remember(g.id, at) {
        runCatching { val gm = com.example.chess.Game(g.pgn!!.startFen); g.pgn!!.toMoves().take(g.stops.getOrNull(at ?: 0)?.ply ?: 0).forEach { gm.play(it) }; gm.position }.getOrNull()
    }
    Column(Modifier.fillMaxWidth().softShadow(14.dp).clip(RoundedCornerShape(32.dp)).background(Brush.linearGradient(listOf(Color(0xFFC0478F), Color(0xFF9C2F87)))).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (pos != null) Box(Modifier.size(118.dp).clip(RoundedCornerShape(16.dp))) { ChessBoard(pos, Modifier.fillMaxSize(), interactive = false, animate = false) }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (resume) "Keep going" else "Up next", color = Color.White, fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                Text(g.title, fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 27.sp, lineHeight = 30.sp, color = Color.White, maxLines = 2)
                Text(if (at != null) "Moment ${at + 1} of ${g.stops.size}" else "${g.legend} · ${g.year}", color = Color.White, fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
            }
        }
        BigButton(if (resume) "Go on" else "Start", icon = KidIcons.playArrow, color = Color.White, contentColor = accent, height = 68.dp, modifier = Modifier.fillMaxWidth(), onClick = onGo)
    }
}

/** One master game: a letter avatar (lock badge when closed), title, progress dots and stars, and a round play button. */
@Composable
private fun GameCard(state: AppState, g: GmGame, onPlay: () -> Unit) {
    val accent = TabColors.MASTERS.color
    val p = state.progress
    val open = GmRules.unlocked(state, g)
    val found = p.gmDone[g.id]
    val at = p.gmResume[g.id]
    Row(Modifier.fillMaxWidth().softShadow(if (open) 8.dp else 3.dp, RoundedCornerShape(28.dp)).clip(RoundedCornerShape(28.dp)).background(Kid.card)
        .pressable { if (open) onPlay() else state.say(Phrases.mastersLocked) }.semantics(mergeDescendants = true) { role = Role.Button }
        .padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(68.dp)) {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).background(if (open) TabColors.MASTERS.tintColor else Kid.card2), contentAlignment = Alignment.Center) {
                val thumb = remember(g.id) { gmKeyPosition(g) }
                if (thumb != null) ChessBoard(thumb, Modifier.fillMaxSize(), interactive = false, animate = false)
                else KIcon(KidIcons.cCrown, if (open) accent else Kid.soft, 32.dp)
            }
            if (!open) Box(Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-6).dp).size(32.dp).background(Kid.ink, CircleShape), contentAlignment = Alignment.Center) {
                KIcon(KidIcons.lock, Color.White, 18.dp)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(g.title, style = MaterialTheme.typography.titleLarge, color = if (open) Kid.ink else Kid.soft, maxLines = 2)
            Text("${g.legend} · ${g.year}", fontFamily = Nunito, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Kid.ink)
            if (open) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                val done = found ?: at ?: 0
                repeat(minOf(g.stops.size, 8)) { i -> Box(Modifier.size(12.dp).background(if (i < done) accent else Kid.line, CircleShape)) }
                if (found != null) { Spacer(Modifier.width(6.dp)); StarRow(starsFor(found, g.stops.size), size = 20) }
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                KIcon(KidIcons.cCrown, Kid.soft, 18.dp); Spacer(Modifier.width(6.dp))
                Text("Opens at Island ${g.phase}", fontFamily = Nunito, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Kid.ink)
            }
        }
        if (open) { Spacer(Modifier.width(10.dp))
            Box(Modifier.size(60.dp).background(accent, CircleShape), contentAlignment = Alignment.Center) { KIcon(KidIcons.playArrow, Color.White, 32.dp) }
        }
    }
}

/** First visit: three swipe-free cards (Watch, Guess, Stars) with a little board, "n of 3", read-aloud, dots, Skip and Next. */
@Composable
private fun MastersHowTo(state: AppState, onDone: () -> Unit) {
    var i by remember { mutableIntStateOf(0) }
    val accent = TabColors.MASTERS.color
    val pos = remember { Position.fromFen("rn2kb1r/p3qppp/2p2n2/1N2p1B1/2B1P3/1Q6/PPP2PPP/R3K2R b KQkq - 0 10") }
    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Box(Modifier.height(56.dp).softShadow(4.dp, RoundedCornerShape(50)).clip(RoundedCornerShape(50)).background(Kid.card).border(2.dp, Kid.line, RoundedCornerShape(50))
                .pressable(onClick = onDone).semantics { role = Role.Button }.padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
                Text("Skip", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, color = Kid.ink)
            }
        }
        Spacer(Modifier.height(20.dp))
        AnimatedContent(i, label = "howto") { k ->
            val (title, line) = Phrases.mastersHowTo[k]
            Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().softShadow(16.dp, RoundedCornerShape(32.dp)).clip(RoundedCornerShape(32.dp)).background(Kid.card).verticalScroll(rememberScrollState()).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("${k + 1} of 3", Modifier.background(TabColors.MASTERS.tintColor, RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 5.dp),
                    fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = accent)
                Box(Modifier.widthIn(max = 270.dp).fillMaxWidth(0.86f).aspectRatio(1f).clip(RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                    ChessBoard(pos, Modifier.fillMaxSize(), interactive = false, animate = false,
                        highlights = if (k == 1) setOf(com.example.chess.Sq.parse("b5")) else emptySet())
                    Box(Modifier.size(92.dp).background(Color.White.copy(alpha = 0.88f), CircleShape), contentAlignment = Alignment.Center) {
                        KIcon(when (k) { 0 -> KidIcons.playArrow; 1 -> KidIcons.psychology; else -> KidIcons.cStar }, if (k == 2) Kid.gold else accent, 52.dp)
                    }
                }
                Text(title, fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 32.sp, color = Kid.ink, textAlign = TextAlign.Center)
                Text(line, style = MaterialTheme.typography.bodyLarge, color = Kid.soft, textAlign = TextAlign.Center)
                RoundIconButton(KidIcons.volumeUp, "Read aloud", tint = accent, bg = TabColors.MASTERS.tintColor) { state.sayRequested(Phrases.mastersHowToSpoken(k)) }
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(3) { d -> Box(Modifier.size(width = if (d == i) 34.dp else 12.dp, height = 12.dp).background(if (d == i) accent else Kid.line, RoundedCornerShape(50))) }
        }
        Spacer(Modifier.weight(1f, fill = true).heightIn(min = 16.dp))
        BigButton(if (i < 2) "Next" else "Let's watch!", icon = if (i < 2) KidIcons.arrowForward else null, iconAtEnd = true, color = accent, height = 72.dp,
            modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp)) { if (i < 2) i++ else onDone() }
    }
}

@Composable
private fun HowStep(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, line: String, modifier: Modifier) {
    Column(modifier.background(Kid.card, RoundedCornerShape(20.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        KIcon(icon, TabColors.MASTERS.color, 30.dp)
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(line, style = MaterialTheme.typography.bodySmall)
    }
}

fun starsFor(found: Int, total: Int) = when { total == 0 -> 0; found * 1.0 / total >= 0.99 -> 3; found * 2 >= total -> 2; else -> 1 }

private fun noSuffix(x: String) = x.trimEnd('+', '#', '!', '?')

/**
 * Replays the game; at each moment the child guesses. The master's move or any move in the moment's accept list
 * (engine-equal, pre-checked by validate_content.py) counts. Hint 1 = the moment's text clue ("look at your knight"),
 * hint 2 = the piece's square glows, hint 3 = the arrow. Long games are split into sittings of [GmGame.segmentSize] moments.
 */
@Composable
fun GmPlay(state: AppState, g: GmGame, watch: Boolean = false, onExit: () -> Unit) {
    val moves = remember(g) { runCatching { g.pgn!!.toMoves() }.getOrDefault(emptyList()) }
    val holder = remember(g) { GameHolder(g.pgn!!.startFen) }
    val startIdx = remember(g) { if (watch) 0 else (state.progress.gmResume[g.id] ?: 0).coerceIn(0, g.stops.size) }   // watching always starts at the beginning
    var stopIdx by remember(g) { mutableIntStateOf(startIdx) }
    var waiting by remember(g) { mutableStateOf(false) }
    var found by remember(g) { mutableIntStateOf(if (startIdx > 0) state.progress.gmFound[g.id] ?: 0 else 0) }
    var line by remember(g) { mutableStateOf(if (startIdx > 0) Phrases.gmResume else g.intro) }
    var praise by remember(g) { mutableStateOf<String?>(null) }
    var done by remember(g) { mutableStateOf(false) }
    var fast by remember(g) { mutableStateOf(false) }
    var segmentBreak by remember(g) { mutableStateOf(false) }
    var resume by remember(g) { mutableIntStateOf(0) }
    var hintLevel by remember(g) { mutableIntStateOf(0) }
    var misses by remember(g) { mutableIntStateOf(0) }
    var confetti by remember { mutableIntStateOf(0) }
    val kidColor = g.kidColor
    val rev = holder.rev
    val stop = g.stops.getOrNull(stopIdx)
    val seg = g.segmentSize

    LaunchedEffect(g, resume) {
        if (resume == 0) {
            if (startIdx > 0) {
                // jump back to where we stopped: replay silently up to a few moves before the next moment
                val target = (g.stops[minOf(startIdx, g.stops.lastIndex)].ply - 4).coerceAtLeast(0)
                while (holder.game.ply < target && holder.game.ply < moves.size) holder.play(moves[holder.game.ply])
                state.say(Phrases.gmResume); delay(2500)
            } else { state.say(g.intro); delay(4500) }
        }
        while (true) {
            val ply = holder.game.ply
            val s = g.stops.getOrNull(stopIdx)
            if (s != null && ply == s.ply && !watch) { waiting = true; hintLevel = 0; misses = 0; line = "Can you find the move ${g.legend} played?"; state.say(Phrases.gmFind); break }
            var narrated = false
            if (s != null && ply == s.ply && watch) { line = s.say; state.say(s.say); stopIdx++; narrated = true }   // A-01: move on to the next key moment
            if (ply >= moves.size) { done = true; line = g.outro; state.say(g.outro); break }
            delay(if (narrated) 4500 else if (fast || s == null) 250 else 1100)
            val m = moves[ply]; state.sound(soundFor(holder.position, m)); holder.play(m)
        }
    }
    fun afterStop(firstTry: Boolean, alsoGood: Boolean, s: com.example.data.GmStop) {
        waiting = false; if (firstTry) found++
        state.sound(Sfx.Kind.STAR); confetti++
        praise = if (firstTry) state.praise() else null
        line = (if (alsoGood) "${Phrases.gmAlsoGood} " else "") + s.say
        state.say(line)
        stopIdx++
        val more = stopIdx < g.stops.size
        state.update { p ->
            if (more) { p.gmResume[g.id] = stopIdx; p.gmFound[g.id] = found }
            else { p.gmDone[g.id] = maxOf(p.gmDone[g.id] ?: 0, found); p.gmResume.remove(g.id); p.gmFound.remove(g.id) }   // G-09: the last answer completes the game, even if the child leaves now
        }
        if (more && (stopIdx - startIdx) % seg == 0) segmentBreak = true
        if (praise == null) praise = "👍"
    }
    if (done && !watch) LaunchedEffect(Unit) { state.update { p -> p.gmDone[g.id] = maxOf(p.gmDone[g.id] ?: 0, found); p.gmResume.remove(g.id); p.gmFound.remove(g.id) } }
    fun firstTry() = misses == 0 && hintLevel < 3
    fun nextHint(s: com.example.data.GmStop, master: Move) {
        hintLevel = (hintLevel + 1).coerceAtMost(3)
        // Hint ladder from the library: 1 = what kind of move, 2 = which piece (+ glow), 3 = where it goes; then "show me".
        val piece = Phrases.pieceHint(P.name(P.type(holder.position.at(master.from))))
        val t = s.hints.getOrNull(hintLevel - 1) ?: when (hintLevel) { 1 -> s.hint1.ifBlank { piece }; 2 -> Phrases.gmPieceHint; else -> Phrases.hintArrow }
        line = t; state.say(t)
    }
    Box(Modifier.fillMaxSize()) {
        BoardLayout(board = { mod ->
            val master = stop?.let { moves.getOrNull(it.ply) }
            val hintSq = stop?.hintSquare?.let { runCatching { sq(it) }.getOrNull() } ?: master?.from
            ChessBoard(holder.position, mod, flipped = kidColor == 1, lastMove = holder.game.lastMove, interactive = waiting,
                movable = { q -> val p = holder.position.at(q); p != 0 && P.color(p) == holder.position.turn },
                onMove = { m ->
                    val s = stop ?: return@ChessBoard
                    val mm = master ?: return@ChessBoard
                    val san = noSuffix(holder.position.san(m))
                    val ok = s.accept.any { noSuffix(it) == san || it == m.uci() }
                    when {
                        m == mm -> { holder.play(m); afterStop(firstTry(), false, s) }
                        ok -> { afterStop(firstTry(), true, s); holder.play(mm) }  // equally good: praise it, then the master's move
                        else -> {
                            misses++; state.sound(Sfx.Kind.OOPS)
                            if (hintLevel >= 3 && misses >= 4) { state.say(Phrases.showMove); holder.play(mm); afterStop(false, false, s) }
                            else if (misses >= 2 && hintLevel < 3) nextHint(s, mm)
                            else state.say(Phrases.oops[(misses - 1) % Phrases.oops.size])
                        }
                    }
                },
                highlights = if (waiting && hintLevel >= 2 && hintSq != null) setOf(hintSq) else emptySet(),
                arrows = if (waiting && master != null && hintLevel >= 3 && stop?.hints.isNullOrEmpty()) listOf(BoardArrow(master.from, master.to)) else emptyList(),
                showCoordinates = state.progress.showCoordinates)
        }, panel = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(g.title, style = MaterialTheme.typography.headlineSmall); Text("${g.white} vs ${g.black}, ${g.event} ${g.year}", color = Kid.soft) }
                SoftButton("Leave", icon = KidIcons.home, onClick = onExit)
            }
            CoachBubble(line, state, mood = "🎩")
            Box(Modifier.fillMaxWidth().heightIn(min = 56.dp), contentAlignment = Alignment.Center) { PraiseBanner(praise?.takeIf { it != "👍" }) }
            if (!watch) Text("🎯 Found $found of ${g.stops.size}", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            else Text("👀 Watching: key moment ${minOf(stopIdx + 1, g.stops.size)} of ${g.stops.size}", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f, fill = false))
            when {
                done -> { if (!watch) StarRow(starsFor(found, g.stops.size), size = 48); BigButton("Finish", emoji = "✔", color = Kid.green, modifier = Modifier.fillMaxWidth(), onClick = onExit) }
                waiting -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val s = stop!!; val mm = moves[s.ply]
                    SoftButton("Hint", emoji = "💡") { nextHint(s, mm) }
                    SoftButton("Show me", emoji = "👀") { holder.play(mm); afterStop(false, false, s) }
                }
                segmentBreak && praise != null -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(Phrases.gmSegmentEnd, fontSize = 20.sp)
                    BigButton("Next time", emoji = "🔖", color = Kid.green, modifier = Modifier.fillMaxWidth()) { state.say(Phrases.gmSegmentEnd); onExit() }
                    SoftButton("Keep going", emoji = "▶") { segmentBreak = false; praise = null; resume++ }
                }
                praise != null -> BigButton("Keep watching", emoji = "▶", color = Kid.primary, modifier = Modifier.fillMaxWidth()) { praise = null; resume++ }
                else -> SoftButton(if (fast) "Normal speed" else "Faster", emoji = "⏩") { fast = !fast }
            }
        })
        Confetti(confetti)
    }
    @Suppress("UNUSED_EXPRESSION") rev
}

/** Position at the first key moment, for the card thumbnail. */
internal fun gmKeyPosition(g: GmGame): com.example.chess.Position? = runCatching {
    val pgn = g.pgn ?: return null
    val gm = com.example.chess.Game(pgn.startFen)
    pgn.toMoves().take(g.stops.firstOrNull()?.ply ?: 0).forEach { gm.play(it) }
    gm.position
}.getOrNull()
