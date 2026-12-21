@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.Phrases
import com.example.audio.Sfx
import com.example.chess.Move
import com.example.chess.Outcome
import com.example.chess.P
import com.example.chess.Position
import com.example.data.Course
import com.example.data.Lesson
import com.example.data.Step
import com.example.engine.Ladder
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Result of one task step: whether it was done right on the first try. */
typealias StepDone = (firstTry: Boolean) -> Unit

/** N-15: on a phone on its side the lesson header is drawn at the top of the side panel instead of above the board. */
private val LocalLessonHeader = compositionLocalOf<(@Composable () -> Unit)?> { null }

/**
 * Plays a lesson step by step. In [reviewSteps] mode only those steps are shown and nothing is scored
 * (used for the mastery review loop). [placement] marks a unit test-out attempt.
 */
@Composable
fun LessonPlayer(state: AppState, lesson: Lesson, onExit: () -> Unit, reviewSteps: List<Int>? = null, placement: Boolean = false,
                 onSeeMaster: ((com.example.data.GmGame) -> Unit)? = null,
                 /** Leaving for good (X, "Back to map"). Defaults to [onExit]; the Practise loop passes its own so that leaving does not restart the test (A-05). */
                 onLeave: (() -> Unit)? = null) {
    val order = remember(lesson.id, reviewSteps) { reviewSteps ?: lesson.steps.indices.toList() }
    var pos by remember(lesson.id, reviewSteps) { mutableIntStateOf(0) }
    val results = remember(lesson.id, reviewSteps) { mutableStateMapOf<Int, Boolean>() }
    var stepFinished by remember(lesson.id, reviewSteps, pos) { mutableStateOf(false) }
    var finished by remember(lesson.id, reviewSteps) { mutableStateOf(false) }
    var confetti by remember { mutableIntStateOf(0) }
    var praise by remember(pos) { mutableStateOf<String?>(null) }
    var attempt by remember(lesson.id) { mutableIntStateOf(0) }  // bump to restart

    if (finished) {
        LessonFinish(state, lesson, results, order, reviewSteps != null, placement, onExit, onLeave ?: onExit, onSeeMaster,
            onReview = { missed -> state.say(Phrases.reviewTricky); /* handled by parent via route */ },
            onRetry = { results.clear(); pos = 0; finished = false; attempt++ })
        return
    }
    val idx = order[pos]
    val step = lesson.steps[idx]
    LaunchedEffect(lesson.id, idx, attempt) { state.say(step.say) }

    val done: StepDone = { first ->
        if (!stepFinished) {
            results[idx] = first; stepFinished = true
            state.sound(Sfx.Kind.STAR); confetti++
            praise = step.praise?.let { null } ?: (if (first) state.praise() else "You got it this time!")   // N-14: a task that needed a second try is not called Fantastic
            if (step.praise != null) state.say(step.praise) else state.say(praise!!)
        }
    }
    fun next() {
        if (pos + 1 >= order.size) finished = true else pos++
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // N-15: a phone on its side has no room for a header row above the board; the close key, the name and the dots move into the side panel so the board gets the full height
        val shortLand = maxWidth > maxHeight && maxHeight < 520.dp
        val header: @Composable () -> Unit = {
            if (shortLand) Column(Modifier.fillMaxWidth().testTag("lessonHeader"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RoundIconButton(KidIcons.close, "Close lesson", tint = Kid.soft, size = 52.dp) { state.voice?.stop(); (onLeave ?: onExit)() }
                    Spacer(Modifier.width(8.dp))
                    Text("${lesson.emoji}  ${lesson.title}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 2)
                }
                ProgressDots(pos, order.size)
            } else Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIconButton(KidIcons.close, "Close lesson", tint = Kid.soft, size = 52.dp) { state.voice?.stop(); (onLeave ?: onExit)() }
                Spacer(Modifier.width(8.dp))
                Text("${lesson.emoji}  ${lesson.title}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                ProgressDots(pos, order.size)
            }
        }
        Column(Modifier.fillMaxSize()) {
            if (!shortLand) header()
            CompositionLocalProvider(LocalLessonHeader provides (if (shortLand) header else null)) {
                key(lesson.id, idx, attempt) {
                    StepView(state, step, done, stepFinished, praise, onNext = { next() })
                }
            }
        }
        Confetti(confetti)
    }
}

@Composable
private fun StepView(state: AppState, step: Step, done: StepDone, finished: Boolean, praise: String?, onNext: () -> Unit) {
    val nextButton: @Composable () -> Unit = {
        val enabled = finished || !step.isTask
        BigButton(if (enabled) "Next" else "Your turn!", emoji = if (enabled) "▶" else "👆", color = if (enabled) Kid.green else Kid.locked, enabled = enabled,
            modifier = Modifier.fillMaxWidth(), onClick = onNext)
    }
    when (step.type) {
        "quiz" -> QuizStep(state, step, done, finished, praise, nextButton)
        "game" -> GameStep(state, step, done, finished, praise, nextButton)
        else -> BoardStep(state, step, done, finished, praise, nextButton)
    }
}

@Composable
private fun ColumnScope.Panel(state: AppState, step: Step, praise: String?, extra: @Composable ColumnScope.() -> Unit, nextButton: @Composable () -> Unit) {
    LocalLessonHeader.current?.invoke()
    CoachBubble(step.say, state)
    Box(Modifier.fillMaxWidth().heightIn(min = 60.dp), contentAlignment = Alignment.Center) { PraiseBanner(praise) }
    if (praise != null && step.praise != null) Text("🦉 " + step.praise, style = MaterialTheme.typography.bodyLarge, color = Kid.primary)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp), content = extra)
    Spacer(Modifier.weight(1f, fill = false))
    nextButton()
}

/** talk, demo, stars, tap, move, line, playout */
@Composable
private fun BoardStep(state: AppState, step: Step, done: StepDone, finished: Boolean, praise: String?, nextButton: @Composable () -> Unit) {
    val free = step.type in setOf("talk", "demo", "stars", "tap")
    val start = remember(step) { Position.fromFen(step.fen ?: "8/8/8/8/8/8/8/8 w - - 0 1", requireKings = !free) }
    var position by remember(step) { mutableStateOf(start) }
    var last by remember(step) { mutableStateOf<Move?>(null) }
    val hints = remember(step) { HintState() }
    val scope = rememberCoroutineScope()
    var extraLine by remember(step) { mutableStateOf("") }
    val kidColor = start.turn
    val flipped = step.type in setOf("move", "line", "playout") && kidColor == 1

    // per-type state
    val starsLeft = remember(step) { mutableStateListOf<Int>().apply { addAll(step.stars.map { sq(it) }) } }
    var hero by remember(step) { mutableIntStateOf(step.hero?.let { sq(it) } ?: -1) }
    var starMoves by remember(step) { mutableIntStateOf(0) }
    val tapped = remember(step) { mutableStateListOf<Int>() }
    var tapMiss by remember(step) { mutableIntStateOf(0) }
    var lineIdx by remember(step) { mutableIntStateOf(0) }
    var kidMoves by remember(step) { mutableIntStateOf(0) }
    var retries by remember(step) { mutableIntStateOf(0) }
    var missTick by remember(step) { mutableIntStateOf(0) }   // bumps on every wrong move so the line is scrolled into view each time
    val missView = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    LaunchedEffect(missTick) { if (missTick > 0) { kotlinx.coroutines.delay(60); missView.bringIntoView() } }
    var missLine by remember(step) { mutableStateOf<String?>(null) }   // N-14: a wrong move says so in words on screen too (not only by voice)
    var thinking by remember(step) { mutableStateOf(false) }
    val history = remember(step) { mutableListOf<Position>() }
    // Each restart gets a new epoch so a late reply or a late reset from the old try can never touch the new one (G-17).
    var epoch by remember(step) { mutableIntStateOf(0) }
    var restarting by remember(step) { mutableStateOf(false) }

    val answers: List<Move> = when (step.type) {
        "move" -> step.accept.map { Move.parseUci(it) }
        "line" -> step.moves.getOrNull(lineIdx)?.let { listOf(Move.parseUci(it)) } ?: emptyList()
        else -> emptyList()
    }
    var engineHint by remember(step) { mutableStateOf<Move?>(null) }

    // demo autoplay
    if (step.type == "demo") {
        var replay by remember(step) { mutableIntStateOf(0) }
        LaunchedEffect(step, replay) {
            position = start; last = null; delay(1200)
            for (u in step.moves) { val m = Move.parseUci(u); state.sound(soundFor(position, m)); position = position.play(m); last = m; delay(1000) }
        }
        if (step.moves.isNotEmpty()) extraLine = "replay:${replay}"
        BoardLayout(board = { m -> ChessBoard(position, m, lastMove = last, interactive = false, showCoordinates = state.progress.showCoordinates) }, panel = {
            Panel(state, step, praise, {}, {})
        }, pinned = { Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {   // Watch again sits with Next, so neither is ever below the fold (Q-01)
            if (step.moves.isNotEmpty()) SoftButton("Watch again", emoji = "🔁", modifier = Modifier.fillMaxWidth()) { replay++ }
            nextButton()
        } })
        return
    }

    fun onKidMove(m: Move) {
        when (step.type) {
            "stars" -> {
                position = position.play(m).copyWithTurn(position.turn); last = m; hero = m.to; starMoves++
                state.sound(Sfx.Kind.MOVE)
                if (starsLeft.remove(m.to)) state.sound(Sfx.Kind.STAR)
                if (starsLeft.isEmpty()) { extraLine = if (starMoves <= step.par) "Perfect! Only $starMoves moves!" else "$starMoves moves. Can you do it in ${step.par} next time?"; done(true) }
            }
            "move" -> {
                if (finished) return
                if (m.uci() in step.accept || (m.promo != 0 && Move(m.from, m.to).uci() in step.accept)) {
                    state.sound(soundFor(position, m)); position = position.play(m); last = m; done(hints.misses == 0 && hints.level < 3)
                } else { hints.miss(state, position, answers, step.hint); missLine = "Not that one. Try another move!"; missTick++ }
            }
            "line" -> {
                val want = step.moves[lineIdx]
                if (m.uci() == want) {
                    state.sound(soundFor(position, m)); position = position.play(m); last = m; lineIdx++; hints.level = 0
                    if (lineIdx >= step.moves.size) { done(hints.misses == 0); return }
                    scope.launch {
                        delay(700)
                        val r = Move.parseUci(step.moves[lineIdx]); state.sound(soundFor(position, r)); position = position.play(r); last = r; lineIdx++
                        if (lineIdx >= step.moves.size) done(hints.misses == 0)
                    }
                } else { hints.miss(state, position, answers, step.hint); missLine = "Not that one. Try another move!"; missTick++ }
            }
            "playout" -> {
                if (finished || thinking || restarting) return
                history.add(position)
                val capturedOpp = position.isCapture(m)
                state.sound(soundFor(position, m)); position = position.play(m); last = m; kidMoves++; engineHint = null
                fun restart(line: String) { state.say(line); retries++; restarting = true; val e = ++epoch; scope.launch { delay(2000); if (epoch == e) { position = start; last = null; kidMoves = 0; engineHint = null; restarting = false } } }
                fun oppLeft(pos: Position) = (0 until 64).count { val q = pos.at(it); q != 0 && P.color(q) != kidColor && P.type(q) != P.KING }
                when {
                    position.isCheckmate() -> { done(retries == 0); return }
                    step.goal == "promote" && m.promo != 0 -> { done(retries == 0); return }
                    step.goal == "clear" && capturedOpp && oppLeft(position) == 0 -> { done(retries == 0); return }
                    position.isStalemate() -> { restart(Phrases.stalemate); return }
                    step.goal == "mate" && position.insufficientMaterial() -> { restart(Phrases.deadPosition); return }
                    kidMoves >= step.maxMoves -> { restart(Phrases.playoutRetry); return }
                }
                thinking = true
                val e = epoch
                scope.launch {
                    delay(350)
                    if (epoch != e) return@launch
                    val g = com.example.chess.Game(position.fen())
                    val reply = if (step.ladderBot) state.engines.chooseMove(g, com.example.engine.Ladder.rung(step.rung)) else state.engines.strongMove(g, 150)
                    if (epoch != e) return@launch   // the child pressed "Start again" while the bot was thinking
                    if (reply != null) {
                        state.sound(soundFor(position, reply)); position = position.play(reply); last = reply
                        when {
                            position.isCheckmate() -> restart(Phrases.playoutRetry)
                            reply.promo != 0 && step.goal in setOf("promote", "clear") -> restart(Phrases.botQueened)
                        }
                    }
                    thinking = false
                }
            }
        }
    }

    val highlights = when (step.type) {
        "talk" -> step.marks.map { sq(it) }.toSet()
        "move", "line" -> hints.highlights(answers) + (step.heroSquare?.takeIf { hints.level == 0 && step.type == "move" }?.let { emptySet<Int>() } ?: emptySet())
        else -> emptySet()
    }
    val arrows = when (step.type) {
        "talk" -> step.arrows.map { BoardArrow(sq(it.first), sq(it.second)) }
        "move", "line" -> hints.arrows(answers)
        "playout" -> listOfNotNull(engineHint?.let { BoardArrow(it.from, it.to, BoardColors.arrowCoach) })
        else -> emptyList()
    }

    BoardLayout(board = { mod ->
        when (step.type) {
            "talk" -> ChessBoard(position, mod, interactive = false, highlights = highlights, arrows = arrows, showCoordinates = state.progress.showCoordinates || step.arrows.isNotEmpty())
            "stars" -> ChessBoard(position, mod, lastMove = last, interactive = !finished, stars = starsLeft.toSet(),
                movable = { it == hero }, moves = { s -> if (s == hero) position.copyWithTurn(P.color(position.at(s))).pseudoMoves(onlyFrom = s).filter { position.at(it.to) == 0 || P.color(position.at(it.to)) != P.color(position.at(s)) }.distinctBy { it.to } else emptyList() },
                onMove = { onKidMove(it) })
            "tap" -> ChessBoard(position, mod, interactive = !finished, highlights = setOf(sq(step.hero!!)), goodMarks = tapped.toSet(),
                onSquareTap = { s ->
                    val name = com.example.chess.Sq.name(s)
                    when {
                        s in tapped -> {}
                        name in step.tapAnswer -> { tapped.add(s); state.sound(Sfx.Kind.TAP); if (tapped.size == step.tapAnswer.size) { state.say(Phrases.tapDone); done(tapMiss == 0) } }
                        s == sq(step.hero!!) -> {}
                        else -> { tapMiss++; state.sound(Sfx.Kind.OOPS); state.say(Phrases.tapWrong) }
                    }
                })
            else -> ChessBoard(position, mod, flipped = flipped, lastMove = last, interactive = !finished && !thinking && !restarting,
                movable = { s -> val p = position.at(s); p != 0 && P.color(p) == kidColor && position.turn == kidColor },
                onMove = { onKidMove(it) }, highlights = highlights, arrows = arrows, showCoordinates = state.progress.showCoordinates)
        }
    }, panel = {
        Panel(state, step, praise, {
            when (step.type) {
                "stars" -> Text("⭐ ${step.stars.size - starsLeft.size} / ${step.stars.size}    👣 $starMoves", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                "tap" -> Text("✅ ${tapped.size} / ${step.tapAnswer.size}", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                "playout" -> Text(if (thinking) "🤔 Bot is thinking…" else "Moves: $kidMoves / ${step.maxMoves}", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            if (extraLine.isNotEmpty() && !extraLine.startsWith("replay")) Text(extraLine, style = MaterialTheme.typography.bodyLarge)
            if (!finished) missLine?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = Kid.pink, modifier = Modifier.testTag("wrongMoveLine").bringIntoViewRequester(missView)) }
            if (!finished && step.type in setOf("move", "line")) SoftButton("Hint", emoji = "💡") { hints.next(state, position, answers, step.hint) }
            if (!finished && step.type == "playout") Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SoftButton("Hint", emoji = "💡") { scope.launch { engineHint = state.engines.analyse(position, 1, 10).firstOrNull()?.move; state.say(Phrases.hintArrow) } }
                SoftButton("Start again", emoji = "🔄") { epoch++; restarting = false; thinking = false; position = start; last = null; kidMoves = 0; engineHint = null }
            }
        }, {})
    }, pinned = nextButton)
}

@Composable
private fun QuizStep(state: AppState, step: Step, done: StepDone, finished: Boolean, praise: String?, nextButton: @Composable () -> Unit) {
    var wrong by remember(step) { mutableStateOf(setOf<Int>()) }
    var chosen by remember(step) { mutableIntStateOf(-1) }
    val options: @Composable ColumnScope.() -> Unit = {
        step.options.forEachIndexed { i, o ->
            val isRight = finished && i == step.answerIndex
            val bg = when { isRight -> Kid.green; i in wrong -> Kid.locked; else -> Kid.primary }
            Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).background(bg, RoundedCornerShape(20.dp)).clickable(enabled = !finished && i !in wrong) {
                chosen = i
                if (i == step.answerIndex) done(wrong.isEmpty()) else { wrong = wrong + i; state.sound(Sfx.Kind.OOPS); state.say(Phrases.quizWrong) }
            }.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                step.icons.getOrNull(i)?.let { Text(it, fontSize = 34.sp); Spacer(Modifier.width(12.dp)) }
                Text(o, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                if (isRight) { Spacer(Modifier.weight(1f)); Text("✔", color = Color.White, fontSize = 30.sp) }
            }
        }
    }
    if (step.fen != null) {
        val p = remember(step) { Position.fromFen(step.fen, requireKings = false) }
        BoardLayout(board = { m -> ChessBoard(p, m, interactive = false, showCoordinates = state.progress.showCoordinates) }, panel = { Panel(state, step, praise, options, {}) }, pinned = nextButton)
    } else {
        Column(Modifier.fillMaxSize().padding(24.dp).widthIn(max = 900.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Panel(state, step, praise, options, nextButton)
        }
    }
}

/** A full game against a ladder bot inside a lesson (e.g. the Mastery Party). Success = a win. */
@Composable
private fun GameStep(state: AppState, step: Step, done: StepDone, finished: Boolean, praise: String?, nextButton: @Composable () -> Unit) {
    var tries by remember(step) { mutableIntStateOf(0) }
    val rung = Ladder.rung(step.rung)
    Column(Modifier.fillMaxSize()) {
        if (finished) {
            Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { Panel(state, step, praise, {}, nextButton) }
        } else {
            key(tries) {
                BotMatch(state, rung, step.kidColor, clockSeconds = null, saveSlot = false, header = { CoachBubble(step.say, state) }, onEnd = { winner, _ ->
                    if (winner == step.kidColor) done(tries == 0) else tries++
                }, allowReview = false)
            }
        }
    }
}

@Composable
private fun LessonFinish(state: AppState, lesson: Lesson, results: Map<Int, Boolean>, order: List<Int>, review: Boolean, placement: Boolean,
                         onExit: () -> Unit, onLeave: () -> Unit, onSeeMaster: ((com.example.data.GmGame) -> Unit)?, onReview: (List<Int>) -> Unit, onRetry: () -> Unit) {
    val tasks = order.filter { lesson.steps[it].isTask }
    val right = tasks.count { results[it] == true }
    val score = if (tasks.isEmpty()) 1.0 else right.toDouble() / tasks.size
    val passed = !lesson.isMastery || score >= lesson.pass - 1e-9
    val stars = Course.stars(tasks.size - right, tasks.size)
    var reviewing by remember { mutableStateOf<List<Int>?>(null) }
    LaunchedEffect(Unit) {
        if (review || lesson.kind == "practice") { state.sound(Sfx.Kind.SUCCESS); state.say(if (review) Phrases.praise[0] else state.praise()); return@LaunchedEffect }
        state.update { p ->
            if (lesson.isMastery) {
                if (passed) { p.masteryPassed.add(lesson.unit); if (placement) p.testedOut.add(lesson.unit); p.missedSteps.remove(lesson.id) }
                else p.missedSteps[lesson.id] = tasks.filter { results[it] != true }.toMutableList()
                if (passed) { val old = p.lessonStars[lesson.id] ?: 0; if (stars > old) { p.totalStars += stars - old; p.lessonStars[lesson.id] = stars } }
            } else {
                val old = p.lessonStars[lesson.id] ?: 0
                if (old == 0) p.lessonsToday++
                if (stars > old) { p.totalStars += stars - old; p.lessonStars[lesson.id] = stars }
            }
            p.classLog.add("${lesson.id}|${p.today}|$stars|$passed")
            lesson.steps.mapNotNull { it.fen }.lastOrNull()?.let { com.example.data.Scrapbook.add(p, lesson.title, it) }
        }
        state.sound(Sfx.Kind.SUCCESS)
        state.say(when { review -> Phrases.praise[0]; lesson.isMastery && passed -> Phrases.masteryPass; lesson.isMastery -> Phrases.masteryFail; else -> Phrases.lessonDone })
    }
    reviewing?.let { steps -> LessonPlayer(state, lesson, onExit = { reviewing = null; onRetry() }, reviewSteps = steps, onLeave = { reviewing = null; onLeave() }); return }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp), modifier = Modifier.padding(24.dp)) {
            Text(if (passed) "🏆" else "💪", fontSize = 110.sp)
            Text(when { review -> "Practice done!"; lesson.isMastery && passed -> "You passed!"; lesson.isMastery -> "Almost there!"; else -> "Lesson complete!" },
                style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
            if (!review) {
                if (passed) StarRow(stars, size = 56)
                if (lesson.isMastery) Text("$right of ${tasks.size} right first time", style = MaterialTheme.typography.titleLarge)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (!review && lesson.isMastery && !passed) {
                    BigButton("Practise", emoji = "🔁", color = Kid.orange) { reviewing = tasks.filter { results[it] != true } }
                    BigButton("Try again", emoji = "▶", color = Kid.primary) { state.tryStart(com.example.data.TimeGate.Kind.LESSON) { onRetry() } }   // a new test attempt is a new round (Q-10)
                } else if (review) {
                    BigButton("Try the test", emoji = "▶", color = Kid.primary, onClick = onExit)
                }
                BigButton(if (passed || review) "Back to map" else "Later", icon = KidIcons.map, color = Kid.green, onClick = onLeave)
            }
            // v3: link the idea to a real master game (GmLinks synonym table). Read after the update above so a lesson that opens an island counts.
            @Suppress("UNUSED_VARIABLE") val v = state.version
            val master = remember(state.version) { if (passed && !review && onSeeMaster != null) GmLinks.gameFor(state, lesson) else null }
            if (master != null) Row(Modifier.softShadow(8.dp).background(TabColors.MASTERS.tintColor, Kid.radius).pressable(shape = Kid.radius) { onSeeMaster!!(master) }
                .padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                KIcon(KidIcons.cCrown, TabColors.MASTERS.color, 34.dp)
                Column {
                    Text("See a master do it", fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, color = TabColors.MASTERS.color)
                    Text("${master.legend} · ${master.year} · ${master.title}", fontSize = 18.sp, color = Kid.ink, maxLines = 2)
                }
                KIcon(KidIcons.chevronRight, TabColors.MASTERS.color, 30.dp)
            }
        }
    }
    Confetti(if (passed) 1 else 0)
}
