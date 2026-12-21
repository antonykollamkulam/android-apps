package com.example.ui

import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Course
import com.example.data.Pace
import com.example.data.BackupRead
import com.example.data.Progress
import com.example.data.WeeklyReport
import com.example.data.Milestones
import com.example.data.Totals
import com.example.engine.Ladder
import com.example.engine.Motif
import kotlinx.coroutines.launch
import java.io.File

/** The grown-up puzzle: a two-step sum that a 7-year-old cannot do by guessing. No PIN is stored anywhere. */
/** How long the grown-up check must be held. Tests shorten it; the app always uses 3 seconds. */
object GateConfig { @JvmField var holdMillis = 3000; /** Test seam only: skips the hold step. Always false in the app. */ @JvmField var skipHold = false }

object GrownUpPuzzle {
    data class Q(val a: Int, val b: Int, val c: Int) { val answer get() = a * b - c; val text get() = "What is $a × $b − $c ?" }
    fun make(rnd: kotlin.random.Random = kotlin.random.Random.Default) = Q(rnd.nextInt(6, 10), rnd.nextInt(6, 10), rnd.nextInt(11, 30))
}

/**
 * Lock-out after wrong answers (T-21): three wrong sums in a row lock the check for 30 seconds, then 1 minute, then 2, up to 5.
 * It lives for the process, so closing and reopening the check does not reset it. A right answer clears it.
 */
object GateLock {
    @JvmField var clock: () -> Long = { System.currentTimeMillis() }
    private var wrong = 0
    private var rounds = 0
    private var until = 0L
    private var kv: com.example.data.KeyValue? = null
    /** The lock-out survives the app being closed and re-opened: it is kept beside the progress, never inside it. */
    fun attach(store: com.example.data.KeyValue) {
        kv = store
        val parts = store.get(KEY)?.split(",")?.mapNotNull { it.toLongOrNull() }
        if (parts != null && parts.size == 3) {
            wrong = parts[0].toInt().coerceIn(0, 2); rounds = parts[1].toInt().coerceIn(0, 12)
            // a clock set backwards must not turn a short lock-out into a long one
            until = minOf(parts[2], clock() + 300_000L)
        } else { wrong = 0; rounds = 0; until = 0L }
    }
    private fun save() { kv?.put(KEY, "$wrong,$rounds,$until") }
    private const val KEY = "gate_lock"
    fun secondsLeft(): Int = ((until - clock() + 999) / 1000).toInt().coerceAtLeast(0)
    fun locked() = secondsLeft() > 0
    /** Records a wrong answer. Returns true when this one started a lock-out. */
    fun wrongAnswer(): Boolean {
        wrong++
        if (wrong < 3) { save(); return false }
        wrong = 0; rounds++
        val secs = minOf(300, 30 * (1 shl (minOf(rounds, 12) - 1)))
        until = clock() + secs * 1000L
        save()
        return true
    }
    fun passed() { wrong = 0; rounds = 0; until = 0L; save() }
    fun reset() = passed()
}

/** Grown-up check: hold for 3 seconds, then solve a small sum. Nothing is stored (no PIN). [onCancel] adds a Cancel button. */
@Composable
fun GrownUpGate(why: String? = null, onCancel: (() -> Unit)? = null, onUnlocked: () -> Unit) {
    var held by remember { mutableStateOf(GateConfig.skipHold) }
    var q by remember { mutableStateOf(GrownUpPuzzle.make()) }
    var typed by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var lockLeft by remember { mutableIntStateOf(GateLock.secondsLeft()) }
    val prog = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(lockLeft > 0) { while (GateLock.locked()) { lockLeft = GateLock.secondsLeft(); kotlinx.coroutines.delay(500) }; lockLeft = 0 }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val short = maxHeight < 480.dp   // phone on its side: two columns so Hold, the keys and Cancel are all on screen (D-10, D-11)
        val tight = short || held   // once the sum is showing, the picture shrinks so the whole keypad and Cancel fit (Q-14)
        val top: @Composable (Boolean) -> Unit = { compact ->
            if (!compact) Box(Modifier.size(if (tight) 56.dp else 96.dp).background(Kid.skyTint, RoundedCornerShape(28.dp)), contentAlignment = Alignment.Center) { KIcon(KidIcons.group, Kid.sky, if (tight) 32.dp else 54.dp) }
            Text("Grown-ups only", fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = if (tight) 22.sp else 30.sp, color = Kid.ink)
            if (why != null && !compact) Text(why, style = MaterialTheme.typography.bodyLarge, color = Kid.ink, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        // N-16: the sum and the typed number are one block, the keypad another, so phone landscape can put the keypad (0, OK, delete) and Cancel in their own column
        val sumBlock: @Composable () -> Unit = {
                Text(q.text, modifier = Modifier.testTag("gateSum"), style = if (short) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall)
                // the typed number and the "not quite" line each keep their own space, so a wrong answer never pushes the keypad down (Q-14)
                Box(Modifier.heightIn(min = if (short) 36.dp else 52.dp), contentAlignment = Alignment.Center) { Text(typed.ifEmpty { " " }, fontSize = if (short) 28.sp else 40.sp, fontWeight = FontWeight.Bold, color = if (wrong) Kid.pink else Kid.ink) }
                Text(if (wrong) "Not quite. Try this one!" else " ", color = Kid.pink, fontSize = 16.sp, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        val keypad: @Composable () -> Unit = {
                for (row in listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", "OK"))) {
                    Row(horizontalArrangement = Arrangement.spacedBy(if (short) 6.dp else 10.dp)) {
                        for (k in row) Box(Modifier.testTag("gateKey_$k").size(if (short) 72.dp else 84.dp, 56.dp).softShadow(4.dp, RoundedCornerShape(18.dp)).background(Kid.card, RoundedCornerShape(18.dp)).clickable {
                            if (GateLock.locked()) { lockLeft = GateLock.secondsLeft(); return@clickable }
                            wrong = false
                            when (k) {
                                "⌫" -> typed = typed.dropLast(1)
                                "OK" -> if (typed.toIntOrNull() == q.answer) { GateLock.passed(); onUnlocked() } else {
                                    wrong = true; typed = ""; q = GrownUpPuzzle.make()
                                    if (GateLock.wrongAnswer()) { lockLeft = GateLock.secondsLeft(); wrong = false }
                                }
                                else -> if (typed.length < 3) typed += k
                            }
                        }, contentAlignment = Alignment.Center) { Text(k, fontFamily = Nunito, fontSize = if (short) 22.sp else 26.sp, fontWeight = FontWeight.ExtraBold, color = Kid.ink) }
                    }
                }
        }
        val action: @Composable () -> Unit = {
            if (lockLeft > 0) {
                Text("Too many tries. Please wait $lockLeft seconds, then try again.", style = MaterialTheme.typography.bodyLarge, color = Kid.pink, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.testTag("gateLocked"))
            } else if (!held) {
                if (!short) Text("Press and hold the button for 3 seconds, then solve a puzzle. (No PIN needed: this just keeps little fingers out.)", style = MaterialTheme.typography.bodyLarge, color = Kid.soft, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                else Text("Hold the button for 3 seconds, then solve a puzzle.", style = MaterialTheme.typography.bodyMedium, color = Kid.soft, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Box(Modifier.size(if (short) 130.dp else 190.dp).background(Kid.sky.copy(alpha = 0.14f), CircleShape).padding(if (short) 10.dp else 14.dp).drawBehind {
                        drawArc(Kid.sky, -90f, 360f * prog.value, false, style = androidx.compose.ui.graphics.drawscope.Stroke(10.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
                    }.padding(if (short) 6.dp else 10.dp).background(Color(0xFF1F2A44), CircleShape)
                    .semantics { contentDescription = "Hold for 3 seconds"; role = Role.Button }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown()
                            val job = scope.launch { prog.snapTo(0f); prog.animateTo(1f, tween(GateConfig.holdMillis, easing = LinearEasing)); held = true }
                            waitForUpOrCancellation()
                            if (!held) { job.cancel(); scope.launch { prog.snapTo(0f) } }
                        }
                    }, contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        KIcon(KidIcons.touchApp, Color.White, if (short) 36.dp else 54.dp)
                        Text("Hold", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = Color.White)
                    }
                }
            } else {
                sumBlock()
                keypad()
            }
        }
        val cancel: @Composable () -> Unit = { if (onCancel != null) SoftButton("Cancel", modifier = Modifier.testTag("gateCancel"), onClick = onCancel) }
        if (short && held && lockLeft == 0) Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            // phone on its side, sum showing: the picture, words and typed number on the left; the whole keypad with Cancel under it on the right
            Column(Modifier.weight(0.8f).fillMaxHeight().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) { top(true); sumBlock() }
            Column(Modifier.weight(1f).fillMaxHeight().testTag("gateKeypadColumn"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) { keypad(); cancel() }
        } else if (short) Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(0.8f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) { top(false) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) { action() }
                cancel()
            }
        } else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.widthIn(max = 520.dp).padding(16.dp)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (held) 8.dp else 18.dp)) { top(false); action() }
            cancel()   // Cancel is pinned under the scrolling part, so it is always on screen
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ParentsScreen(state: AppState, startUnlocked: Boolean = false, startOnMore: Boolean = false, onHelp: () -> Unit = {}, onReplayTour: () -> Unit = {}, onReplayKidTour: () -> Unit = {}, onBack: (() -> Unit)? = null, onAdult: () -> Unit = {}) {
    var unlocked by remember { mutableStateOf(startUnlocked) }
    DisposableEffect(Unit) { state.timerPaused = true; onDispose { state.timerPaused = false } }
    if (!unlocked) {
        Box(Modifier.fillMaxSize()) {
            GrownUpGate { unlocked = true }
            if (onBack != null) RoundIconButton(KidIcons.arrowBack, "Back", Modifier.padding(16.dp).align(Alignment.TopStart), onClick = onBack)
        }
        return
    }
    @Suppress("UNUSED_VARIABLE") val v = state.version
    val p = state.progress
    var message by remember { mutableStateOf<String?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(startOnMore) }
    var pendingEmpty by remember { mutableStateOf<Progress?>(null) }
    var epoch by remember { mutableIntStateOf(0) }              // bumped after Reset / Restore / Undo so every number is read again (NEW-03)
    var undoJson by remember { mutableStateOf<String?>(null) }
    key(epoch) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        TopBar("Grown-ups", onBack = onBack)
        TodayCard(state)
        LearningSnapshot(state)
        if (!more) SoftButton("More settings", modifier = Modifier.testTag("more-settings"), onClick = { more = true })
        if (more) {
        SoftButton("Back to today", onClick = { more = false })
        SoftButton("Adult play", onClick = onAdult)
        KidCard(Modifier.fillMaxWidth(), color = Kid.tint(Color(0xFFEDE7FF))) {
            Text("Help & guide", style = MaterialTheme.typography.titleLarge)
            Text("New here? Read how everything works, or replay the short tour of the app.", style = MaterialTheme.typography.bodyLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SoftButton("Open Help", onClick = onHelp)
                SoftButton("Show the tour again", onClick = onReplayTour)
                SoftButton("Piper's kid tour", icon = KidIcons.pets, onClick = onReplayKidTour)
            }
        }
        WeeklyCard(state) { message = it }
        KidCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                KIcon(KidIcons.darkMode, Kid.sky, 28.dp); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Dark colours", style = MaterialTheme.typography.titleLarge)
                    Text("Softer screen for evenings. Board colours are the next card.", style = MaterialTheme.typography.bodyMedium)
                }
                Switch(state.darkMode, { state.darkMode = it })
            }
        }
        KidCard(Modifier.fillMaxWidth()) {
            Text("Board colours", style = MaterialTheme.typography.titleLarge)
            Text("Pieces stay the same. Learning is not locked behind a colour.", color = Kid.ink, fontSize = 18.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BoardColors.palettes.forEachIndexed { i, pal ->
                    ChoiceChip(pal.name, p.boardTheme == i) {
                        state.update { it.boardTheme = i }
                        BoardColors.themeIndex = i
                    }
                }
            }
        }
        ParentsFaq()
        AdaptiveRow {
            KidCard(it) {
                Text("Pace", style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (pace in Pace.values()) ChoiceTile("${pace.label}\n${pace.sessions} × 25 min", p.pace == pace, Modifier.weight(1f)) { var m = ""; state.update { p2 -> m = com.example.data.TimeGate.setPace(p2, pace) }; state.saveCritical(); state.showToast(m) }
                }
                Text("A session is about ${com.example.data.Pace.GENTLE.minutes} minutes: review, a short lesson, a 12-puzzle page, a game, then stars. Gentle = 1 session a day; Intensive = 2 with a wiggle break. Mastery gates can't be skipped in either.", color = Kid.ink, fontSize = 18.sp)
                Spacer(Modifier.height(8.dp))
                Text("Today: ${p.secondsToday / 60} of ${p.dailyLimitSeconds / 60} min · ${p.lessonsToday} new lessons. Change time at the top of this screen, under Time & games today.", style = MaterialTheme.typography.bodyLarge)
            }
            KidCard(it) {
                Text("Sound & board", style = MaterialTheme.typography.titleLarge)
                Toggle("Voice (spoken instructions)", p.voiceOn) { on -> state.update { it.voiceOn = on }; state.voice?.enabled = on }
                Toggle("Sound effects", p.soundOn) { on -> state.update { it.soundOn = on }; state.sfx?.enabled = on }
                Toggle("Show board coordinates", p.showCoordinates) { on -> state.update { it.showCoordinates = on } }
                Toggle("Clock on by default in matches", p.clockDefault) { on -> state.update { it.clockDefault = on } }
                Text("Sounds and voice only play after someone taps the screen; nothing plays when the app opens. Recorded voice lines: ${state.voice?.clipCount ?: 0}; other lines use the device's text-to-speech.", color = Kid.soft, fontSize = 18.sp)
            }
        }
        KidCard(Modifier.fillMaxWidth()) {
            Text("Play level", style = MaterialTheme.typography.titleLarge)
            val r = Ladder.rung(p.ladderLevel)
            Text("${r.emoji} ${r.name} (level ${r.level + 1} of ${Ladder.rungs.size}). Moves up after 3 wins in 5 games, down after 3 losses in a row.", style = MaterialTheme.typography.bodyLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SoftButton("Easier", emoji = "⬇️") { state.update { it.ladderLevel = (it.ladderLevel - 1).coerceAtLeast(0); it.ladderResults.clear() } }
                val upOk = p.ladderLevel < Ladder.rungs.lastIndex && p.ladderLevel <= p.maxLadderBeaten + 1
                SoftButton(if (upOk) "One step harder" else "Harder (win more first)", emoji = "⬆️") {
                    if (upOk) state.update { it.ladderLevel = it.ladderLevel + 1; it.ladderResults.clear() }
                }
            }
        }
        MilestonesCard(state)
        ProgressReport(state)
        KidCard(Modifier.fillMaxWidth()) {
            Text("Backup", style = MaterialTheme.typography.titleLarge)
            val dir = state.context.getExternalFilesDir(null) ?: state.context.filesDir
            val file = File(dir, "little-grandmaster-backup.json")
            val legacy = File(dir, "chess-sparks-backup.json")   // backups saved before the rename
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SoftButton("Save backup file", emoji = "💾") { runCatching { file.writeText(p.toJson()) }.onSuccess { message = "Saved a copy at ${file.absolutePath}" }.onFailure { message = "Could not save: ${it.message}" } }
                SoftButton("Restore backup", emoji = "📂") {
                    val src = if (file.exists() || !legacy.exists()) file else legacy
                    if (!src.exists()) { message = "No backup found at ${file.absolutePath}"; return@SoftButton }
                    val text = runCatching { src.readText() }.getOrElse { message = "Could not read the backup."; return@SoftButton }
                    when (val read = Progress.readBackup(text)) {
                        is BackupRead.Bad -> message = read.reason + " Your saved game was not changed."
                        is BackupRead.Ok -> if (read.empty) pendingEmpty = read.progress else {
                            com.example.data.SaveStore.keepCopy(state.store, com.example.data.SaveStore.BEFORE_RESTORE, p)
                            undoJson = p.toJson()
                            state.update { cur -> copyProgress(read.progress, cur, keepTodayAndSettings = true) }; state.saveCritical(); epoch++
                            message = "Restored from ${src.name}. Today's time and your settings were kept. You can undo this."
                        }
                    }
                }
            }
            SoftButton("Reset all progress", emoji = "🗑️", modifier = Modifier.testTag("resetAll")) { confirmReset = true }
            message?.let { Text(it, color = Kid.soft, modifier = Modifier.testTag("backupMsg")) }
            if (undoJson != null) SoftButton("Undo (bring the old progress back)", modifier = Modifier.testTag("undoReset")) {
                val j = undoJson; undoJson = null
                if (j != null) { state.update { cur -> copyProgress(Progress.fromJson(j), cur) }; state.saveCritical(); epoch++; message = "Brought the old progress back." }
            }
        }
        }
        KidCard(Modifier.fillMaxWidth()) {
            Text("About & licences", style = MaterialTheme.typography.titleLarge)
            Text("Works fully offline: no accounts, no internet, no personal data.\n" +
                "Chess engine: Stockfish 11 (GPL-3.0, source: github.com/official-stockfish/Stockfish, licence text in the app).\n" +
                "Puzzles: Lichess puzzle database (CC0). Pieces: cburnett set (CC BY-SA 3.0, Colin M.L. Burnett).\n" +
                "Voice: Kokoro text-to-speech (Apache-2.0), recorded offline; no cloud voice. Grandmaster game scores are historical facts; commentary is our own.", color = Kid.soft, fontSize = 18.sp)
        }
    }
    }
    pendingEmpty?.let { empty ->
        AlertDialog(onDismissRequest = { pendingEmpty = null }, title = { Text("This backup looks empty") },
            text = { Text("Restoring it will replace stars, lessons, and trophies with an empty save. Only continue if that is what you saved.") },
            confirmButton = { TextButton({ pendingEmpty = null
                com.example.data.SaveStore.keepCopy(state.store, com.example.data.SaveStore.BEFORE_RESTORE, p); undoJson = p.toJson()
                state.update { cur -> copyProgress(empty, cur, keepTodayAndSettings = true) }; state.saveCritical(); epoch++ }) { Text("Restore empty save") } },
            dismissButton = { TextButton({ pendingEmpty = null }) { Text("Keep current save") } })
    }
    if (confirmReset) AlertDialog(onDismissRequest = { confirmReset = false }, title = { Text("Reset all progress?") },
        text = { Text("Stars, lessons, puzzles and trophies will be cleared. Today's time, the daily limit and your settings stay. A safety copy is kept, and you can undo right after.") },
        confirmButton = { TextButton({
            confirmReset = false
            com.example.data.SaveStore.keepCopy(state.store, com.example.data.SaveStore.BEFORE_RESET, p)
            undoJson = p.toJson()
            state.update { copyProgress(Progress(), it, keepTodayAndSettings = true) }; state.saveCritical(); epoch++
            message = "Progress was reset. Today's time and settings were kept. You can undo this."
        }, modifier = Modifier.testTag("resetConfirm")) { Text("Reset") } },
        dismissButton = { TextButton({ confirmReset = false }) { Text("Cancel") } })
}

@Composable
private fun LearningSnapshot(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    val p = state.progress
    val next = state.course.nextLesson(p)
    val tried = p.puzzleTried.values.sum()
    val right = p.puzzleRight.values.sum()
    KidCard(Modifier.fillMaxWidth()) {
        Text("How it's going", style = MaterialTheme.typography.titleLarge)
        Text(if (next != null) "Next class: ${next.title}" else "Every class on the map is finished.", style = MaterialTheme.typography.bodyLarge)
        Text("Classes finished: ${Totals.lessonsDone(state.content, state.course, p)} of ${Totals.lessonsTotal(state.content)}.", style = MaterialTheme.typography.bodyLarge)
        if (tried < 8) Text("Not enough puzzle tries yet to name a strength.", style = MaterialTheme.typography.bodyLarge)
        else Text("Puzzle first tries: $right of $tried. That is what he has done, not a rating of him.", style = MaterialTheme.typography.bodyLarge)
        if (p.classLog.isEmpty()) Text("The app remembers his best stars for each class, not the day he took it.", color = Kid.soft, fontSize = 18.sp)
        else {
            Text("Recent classes", style = MaterialTheme.typography.titleMedium)
            p.classLog.takeLast(3).reversed().forEach { row ->
                val b = row.split("|")
                Text(if (b.size >= 4) "${com.example.data.Scrapbook.dayLabel(b[1])} · ${state.content.lesson(b[0])?.title ?: "A class"} · ${b[2]}★${if (b[3] == "true" || b[3] == "1") " · test passed" else ""}" else row, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TodayCard(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    val p = state.progress
    var msg by remember { mutableStateOf<String?>(null) }
    /** Every change is applied to the live save at once and written to disk before the call returns: no restart, no waiting. */
    fun change(block: (Progress) -> String) {
        var out = ""
        state.update { out = block(it) }
        state.saveCritical()
        msg = out
        state.showToast(out)   // also at the bottom of the screen, so the answer is seen next to the button that was tapped (D-03)
    }
    KidCard(Modifier.fillMaxWidth(), color = Kid.tint(Color(0xFFE7F3EA))) {
        Text("Time & games today", style = MaterialTheme.typography.titleLarge)
        Text(com.example.data.TimeGate.summaryPlain(p), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("timeSummary"))   // Q-22: plain lines, no arrows or dots
        Text(com.example.data.Allowances.usageLine(p), style = MaterialTheme.typography.bodyMedium, color = Kid.soft)
        val games = com.example.data.Allowances.gamesCap(p)
        Text(if (games == null) "Games: not limited. Started today: ${p.gamesFinishedToday}."
            else "Games: ${p.gamesFinishedToday} started, ${com.example.data.Allowances.gamesLeft(p) ?: 0} left (${games} allowed today).", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("gamesSummary"))
        Text(com.example.data.TimeGate.blockFor(p, com.example.data.TimeGate.Kind.GAME)?.message?.let { "New games are waiting: $it" } ?: "New games and lessons are open.", fontWeight = FontWeight.Bold)
        if (p.overtimeSeconds > 0) Text("Played past the limit today: ${if (p.overtimeSeconds < 60) "under 1" else (p.overtimeSeconds / 60).toString()} min (a game that was already running is allowed to finish).", color = Kid.soft)

        msg?.let { Text(it, fontWeight = FontWeight.Bold, color = Kid.primary, modifier = Modifier.testTag("timeMsg")) }
        Text("Just for today", style = MaterialTheme.typography.titleMedium)
        Text("Changes only today. Tomorrow goes back to the every-day limit.", color = Kid.soft, fontSize = 16.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (m in listOf(5, 10, 15)) SoftButton("+$m min", modifier = Modifier.weight(1f).testTag("today$m"), compact = true) { change { com.example.data.TimeGate.addToday(it, m) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (m in listOf(-5, -10, -15)) SoftButton("−${-m} min", modifier = Modifier.weight(1f).testTag("today$m"), compact = true) { change { com.example.data.TimeGate.addToday(it, m) } }
        }
        Text("Every day", style = MaterialTheme.typography.titleMedium)
        Text("Changes the daily limit for today and all coming days (now ${p.baseMinutes} min).", color = Kid.soft, fontSize = 16.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (m in listOf(5, 10)) SoftButton("+$m min", modifier = Modifier.weight(1f).testTag("daily$m"), compact = true) { change { com.example.data.TimeGate.changeDaily(it, m) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (m in listOf(-5, -10)) SoftButton("−${-m} min", modifier = Modifier.weight(1f).testTag("daily$m"), compact = true) { change { com.example.data.TimeGate.changeDaily(it, m) } }
        }
        Text("Games", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftButton("+1 game today", modifier = Modifier.testTag("gameToday+")) { change { com.example.data.TimeGate.addGamesToday(it, 1) } }
            SoftButton("−1 game today", modifier = Modifier.testTag("gameToday-")) { change { com.example.data.TimeGate.addGamesToday(it, -1) } }
            if (p.gamesPerDay <= 0) SoftButton("Limit to 3 games every day", modifier = Modifier.testTag("gameLimitOn")) { change { com.example.data.TimeGate.setGamesPerDay(it, 3) } }
            else {
                SoftButton("+1 game every day", modifier = Modifier.testTag("gameDaily+")) { change { com.example.data.TimeGate.setGamesPerDay(it, p.gamesPerDay + 1) } }
                SoftButton("−1 game every day", modifier = Modifier.testTag("gameDaily-")) { change { com.example.data.TimeGate.setGamesPerDay(it, p.gamesPerDay - 1) } }
                SoftButton("No game limit", modifier = Modifier.testTag("gameLimitOff")) { change { com.example.data.TimeGate.setGamesPerDay(it, 0) } }
            }
            SoftButton("Allow one more game", modifier = Modifier.testTag("oneGame")) { change { com.example.data.Allowances.armGrant(it); com.example.data.TimeGate.log(it, "One extra game armed"); "One extra game is ready. It is used on the first move." } }
            SoftButton("+1 new lesson today", modifier = Modifier.testTag("extraLesson")) { change { it.extraLessonsToday += 1; com.example.data.TimeGate.log(it, "Today only: +1 lesson"); "One more new lesson is allowed today." } }
            SoftButton("−1 new lesson today", modifier = Modifier.testTag("lessonMinus")) { change { if (p.pace.newLessons + it.extraLessonsToday <= 0) "No new lessons are allowed today already." else { it.extraLessonsToday -= 1; com.example.data.TimeGate.log(it, "Today only: −1 lesson"); "One fewer new lesson today. A lesson already open is never stopped." } } }
        }
        if (p.parentLog.isNotEmpty()) {
            Text("Recent changes", style = MaterialTheme.typography.titleMedium)
            Text(p.parentLog.takeLast(5).reversed().joinToString("\n") { e -> "• " + e.substringAfter('|') + if (e.substringBefore('|').toLongOrNull() == p.today) " (today)" else "" }, fontSize = 16.sp, color = Kid.soft)
        }
        Text("Two-player talking (this device's voice, no internet)", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SwitchChip("Say whose turn", p.turnAnnounceOn, "parentsTurnSwitch") { state.update { it.turnAnnounceOn = !it.turnAnnounceOn } }
            SwitchChip("Commentary", p.commentary2On, "parentsCommentSwitch") { state.update { it.commentary2On = !it.commentary2On } }
        }
        Text("Match timers are chosen on the Play screen.", color = Kid.soft, fontSize = 16.sp)
    }
}

/** This week at a glance: minutes per day as bars, totals, and where the course stands. */
@Composable
private fun WeekChart(state: AppState) {
    val p = state.progress
    val today = Course.epochDay()
    val dow = (((today + 3) % 7 + 7) % 7).toInt()   // 0 = Monday
    val days = (0..6).map { today - dow + it }
    val mins = days.map { p.minutesByDay[it] ?: 0 }
    val puzzles = days.sumOf { p.puzzlesByDay[it] ?: 0 }
    val top = maxOf(20, mins.maxOrNull() ?: 0)
    Column(Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.Bottom) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEachIndexed { i, d ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom, modifier = Modifier.fillMaxHeight()) {
                    Box(Modifier.width(18.dp).height((90f * mins[i] / top).coerceAtLeast(6f).dp)
                        .background(if (mins[i] > 0) Kid.meadow else Kid.line, RoundedCornerShape(50)))
                    Spacer(Modifier.height(6.dp))
                    Text(d, fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = if (days[i] == today) Kid.ink else Kid.ink)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        val lessons = Totals.lessonsDone(state.content, state.course, p)
        Text("Lessons done: $lessons of ${Totals.lessonsTotal(state.content)} · Master games: ${Totals.gmDone(p)} of ${state.content.gmGamesNow.size} · Stars: ${Totals.stars(p)}", style = MaterialTheme.typography.bodyMedium, color = Kid.ink)
    }
}

/** Fields that belong to today's clock and the grown-ups' settings, not to what the child has learned. Reset and Restore keep them. */
private val KEEP_NAMES = listOf("pace", "soundOn", "voiceOn", "musicOn", "clockDefault", "showCoordinates", "boardTheme", "today", "secondsToday", "lessonsToday",
    "extraMinutesToday", "breakUntilSecond", "sessionsToday", "sessionBlock", "usageSplit", "classSecondsToday", "playSecondsToday", "otherSecondsToday",
    "classQuotaMinutes", "playQuotaMinutes", "otherQuotaMinutes", "gamesPerDay", "gamesFinishedToday", "bonusGamesToday", "oneExtraGame", "oneExtraMatchId", "oneExtraMinutes",
    "dailyLimitMinutes", "extraLessonsToday", "parentLog", "turnAnnounceOn", "commentary2On", "commentaryOn", "twoClockMinutes", "twoClockIncrement", "twoClockOn", "matchBias",
    "overtimeByDay", "minutesByDay", "activeDays")

private fun copyProgress(from: Progress, into: Progress, keepTodayAndSettings: Boolean = false) {
    val fresh = Progress.fromJson(from.toJson())
    val kept = if (keepTodayAndSettings) Progress.fromJson(into.toJson()) else null
    // Copy via JSON round trip into the live object.
    val f = Progress::class.java.declaredFields
    for (field in f) { field.isAccessible = true
        val v = if (kept != null && field.name in KEEP_NAMES) field.get(kept) else field.get(fresh)
        when (val cur = field.get(into)) {
            is MutableMap<*, *> -> { @Suppress("UNCHECKED_CAST") (cur as MutableMap<Any?, Any?>).apply { clear(); putAll(v as Map<Any?, Any?>) } }
            is MutableCollection<*> -> { @Suppress("UNCHECKED_CAST") (cur as MutableCollection<Any?>).apply { clear(); addAll(v as Collection<Any?>) } }
            else -> if (!java.lang.reflect.Modifier.isFinal(field.modifiers)) field.set(into, v)
        }
    }
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    // Whole row is the tap target (>= 56dp), not just the small switch.
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onChange(!value) }, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f)); Switch(value, onChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeeklyCard(state: AppState, onMessage: (String) -> Unit) {
    val p = state.progress
    val r = remember(state.version) { WeeklyReport.build(p, state.course, { k -> PuzzleBook.themes.firstOrNull { it.key == k }?.title ?: k }) }
    KidCard(Modifier.fillMaxWidth(), color = Color(0xFFE8F5E9)) {
        Text("This week", style = MaterialTheme.typography.titleLarge)
        WeekChart(state)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("⏱️", "${r.minutes} min", "${r.activeDays} of 7 days")
            Stat("🧩", "${r.puzzlesRight}", "right first try" + (r.accuracy?.let { " ($it%)" } ?: ""))
            Stat("🦉", "${r.gamesReviewed}", "own games reviewed")
            Stat("🛡️", r.hangingRate?.let { "${(it * 100).toInt()}%" } ?: "–", "moves hanging a piece")
        }
        Text("Next gate: ${r.nextGate}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
        Text("Think-first lines: ${r.thinkPlies} moves deep. Check-capture-threat prompts are ${if (p.showChecklist) "on" else "faded out"}; blunder check is ${if (p.showBlunderCheck) "on" else "faded out"}.", color = Kid.soft, fontSize = 18.sp)
        SoftButton("Save report as a text file", emoji = "📝") {
            val f = File(state.context.getExternalFilesDir(null) ?: state.context.filesDir, "little-grandmaster-week-${Course.epochDay()}.txt")
            runCatching { f.writeText(r.asText()) }.onSuccess { onMessage("Saved to ${f.absolutePath}") }.onFailure { onMessage("Could not save: ${it.message}") }
        }
    }
}

@Composable
private fun Stat(emoji: String, big: String, small: String) {
    Column { Text("$emoji $big", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold); Text(small, color = Kid.soft, fontSize = 18.sp) }
}

@Composable
private fun MilestonesCard(state: AppState) {
    val p = state.progress
    KidCard(Modifier.fillMaxWidth()) {
        Text("What to expect (honest milestones)", style = MaterialTheme.typography.titleLarge)
        for (m in Milestones.list) {
            val ok = m.reached(p, state.course)
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(vertical = 2.dp)) {
                Text(if (ok) "✅" else "⬜", fontSize = 20.sp); Spacer(Modifier.width(8.dp))
                Column { Text(m.whenText, fontWeight = FontWeight.Bold); Text(m.goal, color = Kid.soft, fontSize = 18.sp) }
            }
        }
        Spacer(Modifier.height(4.dp))
        Milestones.facts.forEach { Text("• $it", fontSize = 18.sp, color = Kid.soft) }
    }
}

@Composable
private fun ProgressReport(state: AppState) {
    val p = state.progress
    val c = state.content
    KidCard(Modifier.fillMaxWidth()) {
        Text("Progress report", style = MaterialTheme.typography.titleLarge)
        Text("Lessons done: ${Totals.lessonsDone(c, state.course, p)} of ${Totals.lessonsTotal(c)} · Tests passed: ${Totals.unitsMastered(p)} of ${c.units.size}" +
            (if (p.testedOut.isNotEmpty()) " (placement: ${p.testedOut.joinToString { c.unit(it).title }})" else ""), style = MaterialTheme.typography.bodyLarge)
        Text("Puzzles solved: ${Totals.puzzlesSolved(p)} · Stars: ${Totals.stars(p)} · puzzle rating ≈ ${p.puzzleRating} · review queue: ${p.srs.size}", style = MaterialTheme.typography.bodyLarge)
        Text("Ladder: ${Ladder.rung(p.ladderLevel).name} · best bot beaten: ${if (p.maxLadderBeaten >= 0) Ladder.rung(p.maxLadderBeaten).name else "none yet"}", style = MaterialTheme.typography.bodyLarge)
        Text("Challenges: ${p.challengeStars.size} of ${c.challenges.size} · GM games: ${Totals.gmDone(p)} of ${c.gmGamesNow.size} · Trophies: ${Totals.trophiesEarned(p)}", style = MaterialTheme.typography.bodyLarge)
        if (p.puzzleTried.isNotEmpty()) {
            Spacer(Modifier.height(6.dp)); Text("Puzzle accuracy by theme (first try)", style = MaterialTheme.typography.titleMedium)
            p.puzzleTried.entries.sortedByDescending { it.value }.forEach { (t, n) ->
                val r = p.puzzleRight[t] ?: 0
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(PuzzleBook.themes.firstOrNull { it.key == t }?.title ?: t, modifier = Modifier.width(200.dp))
                    LinearProgressIndicator(progress = { r.toFloat() / n }, modifier = Modifier.weight(1f).height(10.dp), color = Kid.green)
                    Text("  $r/$n")
                }
            }
        }
        if (p.coachMotifs.isNotEmpty()) {
            Spacer(Modifier.height(6.dp)); Text("Mistakes the Coach found most", style = MaterialTheme.typography.titleMedium)
            Text(p.coachMotifs.entries.sortedByDescending { it.value }.joinToString(" · ") { "${motifName(it.key)} ×${it.value}" })
        }
        Spacer(Modifier.height(6.dp)); Text("Minutes per day (last 7)", style = MaterialTheme.typography.titleMedium)
        val today = Course.epochDay()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom, modifier = Modifier.height(90.dp)) {
            for (d in today - 6..today) {
                val m = p.minutesByDay[d] ?: 0
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.width(28.dp).height((4 + m * 1.5).coerceAtMost(64.0).dp).background(Kid.sky, RoundedCornerShape(6.dp)))
                    Text("$m", fontSize = 18.sp, color = Kid.ink)
                }
            }
        }
    }
}

private fun motifName(k: String) = when (runCatching { Motif.valueOf(k) }.getOrNull()) {
    Motif.MISSED_MATE -> "missed checkmate"; Motif.ALLOWED_MATE -> "allowed checkmate"; Motif.HUNG_PIECE -> "left a piece unguarded"
    Motif.MISSED_CAPTURE -> "missed a free piece"; Motif.MISSED_FORK -> "missed a fork"; Motif.MISSED_PROMOTION -> "missed a promotion"; else -> "other"
}

/** Two cards side by side on wide screens, stacked on phones. The lambda gets the modifier each card should use. */
@Composable
fun AdaptiveRow(content: @Composable (Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 700.dp) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { content(Modifier.weight(1f)) }
        else Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { content(Modifier.fillMaxWidth()) }
    }
}

/** Answers describe this build only. Times come from [Pace] so the words cannot drift from the clock. */
internal fun parentFaq(): List<Pair<String, String>> = listOf(
    "How long is a day?" to "Gentle is ${Pace.GENTLE.minutes} active minutes and ${Pace.GENTLE.newLessons} new class. Intensive is ${Pace.INTENSIVE.minutes} active minutes and ${Pace.INTENSIVE.newLessons} new classes, with a short wiggle between the two sittings. These minutes count while the child is in the app. They are not a clock time such as 8:15.",
    "What happens when today's time is up?" to "A game, lesson or puzzle that is already running is never stopped or covered. The countdown keeps counting, and the extra minutes show as over the limit. Only starting something new waits. The child sees a picture, hears a short sentence, and can tap Ask a grown-up. Home, Learn, Trophies and every tab keep working. Resuming a saved game is allowed and counts as extra time.",
    "How do I add or take away time?" to "Open Grown-ups from Home or Settings at any time. There are two clearly labelled choices. Just for today changes only today (add or take off 5, 10 or 15 minutes). Every day changes the daily limit for today and all coming days. A change works at once, with no restart, and it never cuts a game that is already running. The grown-up check is a small sum, with no PIN to remember.",
    "What is Allow one game?" to "It lets one match start after today's minutes are used. It is used on the first move. Leaving and coming back to that same unfinished game does not use it again. Play again needs time left, or another Allow one game. It does not open lessons or puzzles, and it does not change Gentle or Intensive.",
    "Do extra minutes add a game?" to "No. The minute buttons change time, not the game count. Games have their own buttons: +1 or -1 game today, and an every-day game limit you can switch on or off. Games are not limited by a daily count unless you have set one. This screen does not add a silent cap.",
    "Where is the timer?" to "On the Play screen, beside vs Computer or vs a person, choose No clock or With a clock before the game starts. With a clock shows the minutes and the extra seconds for both sides, and the clock starts at the first move. No clock shows no clocks. The app remembers your last choice. It is not the day's ${Pace.GENTLE.minutes} or ${Pace.INTENSIVE.minutes} minutes, and Allow one game does not hide a timer inside it.",
    "Where is Back, and what does Save mean?" to "The arrow at the top leaves Grown-ups. Saving the game happens as you go. Save backup file writes a copy on this device. Restore backup refuses a broken file and leaves the current save. An empty-looking file asks before it replaces anything. Reset all progress is its own button and asks first. It keeps a safety copy, keeps today's time and your settings, and offers Undo straight after.",
    "Does an easier computer take away stars?" to "Easier, Balanced and Challenge me pick how hard the computer is for the next game. Lesson stars and the course still follow the map. The computer's level still moves only after several results, not after one game and not from the star total.",
    "What is Adult play?" to "It is under More settings. Minutes played there are not added to the child's day, and it switches itself off after an hour. A saved grown-up game asks for the grown-up check before it can be resumed. It uses the match screen. It is not a separate rating, and it does not claim to play at grandmaster strength.",
    "Where are the master games?" to "Home has Grandmaster games, and the Masters tab does too. Find the move asks before it explains. Watch and learn speaks the note as the move is played. Games stay locked until that island is open. Nothing here skips a castle test.",
    "What is the two-player commentary?" to "There are two separate switches, both on at the start: Say whose turn, and Commentary. You find them on the vs a person screen, in the game, and here under Time & games. Commentary describes what really happened on the board (a capture, a check, castling, a passed pawn) in the device's own voice, with no internet. If speech is not available the words still show. It never says the best move. Mute all silences both.",
    "What happens after a game?" to "The final board stays, with the reason and a short recap of that game. Try another move does not change the result or the stars. Teach a parent has Skip and scores nothing. Find my mistake can add a position under From your games on the Puzzles tab. Play these positions opens them after the match. It does not interrupt the game.",
    "Which draws does the app know?" to "Stalemate means no legal move and the king is not in check. Not enough pieces means these pieces cannot checkmate, and that is not a stalemate. Fifty moves with no capture and no pawn move is a draw; a capture or a pawn move starts the count again. The same position three times is a draw. You can also agree a draw, or run out of time when the other side cannot checkmate. The app does these by itself. It does not ask you to claim them, and it does not use a 75-move rule or a five-time rule.",
    "What if the app closes during a game?" to "The unfinished computer game or two-player game is saved with the moves, whose turn it is, and the clocks. Resume saved game puts that same board back. Allow one game is not used a second time for that game.",
    "Is every game open?" to "Lessons open one after another. Master games open with the islands: openings on Island 2, middlegames on Island 3, endgames on Island 4. A locked card says which island.",
    "Can we play each other?" to "Yes. Play, then vs a person. Pass the tablet. Undo, Draw and Resign each ask first. The computer does not move.",
    "Does it go online?" to "No. Nothing is sent anywhere. There is no account.",
    "Why is there no sound?" to "Sound starts after the first tap. Lesson voice and sound effects can be switched off under More settings, in Sound and board.",
    "Can I change the board colours?" to "Under More settings, Board colours has Classic, Meadow, and High contrast. The pieces stay the same, and a colour never locks a lesson.",
    "What is Chess Detective?" to "On Puzzles, after the matching lesson has a star, Chess Detective asks which piece is unprotected. It is not a new lesson and it does not use a game.",
    "What is the scrapbook?" to "The trophy room lists lessons and child games finished from now on, with the date the app stored and the position when it has one. Older trophies have no date, so none is invented. Adult play is not written into the child's scrapbook.",
    "What do the two-player controls do?" to "A two-player game fills the screen. Controls holds undo, draw, resign, flip, and leave. Captions can be muted. Back asks before leaving.",
)

@Composable
private fun ParentsFaq() {
    KidCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) { KIcon(KidIcons.quiz, Kid.primary, 28.dp); Spacer(Modifier.width(12.dp)); Text("Questions parents ask", style = MaterialTheme.typography.titleLarge) }
        var open by remember { mutableIntStateOf(-1) }
        parentFaq().forEachIndexed { i, (q, a) ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).pressable { open = if (open == i) -1 else i }.padding(vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(q, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    KIcon(KidIcons.chevronRight, Kid.soft, 24.dp, Modifier.graphicsLayer { rotationZ = if (open == i) 90f else 0f })
                }
                androidx.compose.animation.AnimatedVisibility(open == i) { Text(a, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 6.dp)) }
            }
        }
    }
}
