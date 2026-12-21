package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.TimeGate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The words the child sees for the clock. Pure, so tests can pin them. */
object TimeWords {
    fun pill(secondsLeft: Int, over: Boolean, adult: Boolean, short: Boolean = false): String = when {
        adult -> if (short) "Grown-up" else "Grown-up game"
        over -> if (short) "Time's up" else "Time's up for today"
        secondsLeft <= 120 -> "${secondsLeft / 60}:${"%02d".format(secondsLeft % 60)} left"
        else -> "${(secondsLeft + 59) / 60} min left"
    }
}

/** Home's "Session 1 · 3 of 25 min" line, which must stay true after the limit (D-01). */
fun TimeWords.homeLine(p: com.example.data.Progress, sessionsLeft: Int): String = when {
    TimeGate.isTimeUp(p) -> "Chess time is up for today"
    sessionsLeft > 0 -> "Session ${p.sessionsToday + 1} · ${minOf((p.secondsToday % p.blockSeconds) / 60, p.blockSeconds / 60)} of ${p.blockSeconds / 60} min"
    else -> "Today's sessions are done!"
}

/** A small, calm countdown. App.kt reserves a strip for it above game and lesson screens; it never blocks a tap. */
@Composable
fun TimePill(state: AppState, modifier: Modifier = Modifier, small: Boolean = false, iconless: Boolean = false) {
    @Suppress("UNUSED_VARIABLE") val tick = state.clockTick
    @Suppress("UNUSED_VARIABLE") val v = state.version
    val p = state.progress
    val left = TimeGate.secondsLeft(p)
    val over = TimeGate.isTimeUp(p)
    val adult = state.adultPlay
    val text = TimeWords.pill(left, over, adult, short = iconless)
    val bg = when { adult -> Kid.skyTint; over -> Kid.card2; left <= 120 -> Color(0xFFFFE3CC); else -> Kid.card }
    val fg = when { adult -> Kid.sky; over -> Kid.ink; left <= 120 -> Kid.orange; else -> Kid.ink }
    Row(modifier.clip(RoundedCornerShape(50)).background(bg).semantics(mergeDescendants = true) { contentDescription = "Time: $text" }
        .padding(horizontal = if (iconless) 6.dp else if (small) 10.dp else 14.dp, vertical = if (small) 4.dp else 8.dp).testTag("timePill"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!iconless) KIcon(if (adult) KidIcons.group else KidIcons.timer, fg, if (small) 16.dp else 22.dp)
        Text(text, fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = if (iconless) 12.sp else if (small) 14.sp else 17.sp, color = fg, maxLines = 1, softWrap = false, textAlign = TextAlign.Center)
    }
}

/** The always-there key to the Grown-ups area. [vertical] stacks the label under the icon (for the narrow rail). */
@Composable
fun GrownUpsKey(onClick: () -> Unit, modifier: Modifier = Modifier, label: Boolean = true, vertical: Boolean = false) {
    val m = modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(if (vertical) 20.dp else 50.dp)).background(Kid.skyTint).clickable(onClick = onClick)
        .semantics(mergeDescendants = true) { contentDescription = "Grown-ups" }.testTag("grownUpsKey")
    if (vertical) Column(m.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        KIcon(KidIcons.lock, Kid.sky, 24.dp)
        Text("Grown-ups", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = Kid.sky, maxLines = 1, softWrap = false)
    } else Row(m.padding(horizontal = if (label) 14.dp else 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        KIcon(KidIcons.lock, Kid.sky, 22.dp)
        if (label) Text("Grown-ups", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = Kid.sky, maxLines = 1, softWrap = false)
    }
}

/**
 * The time-up card (child picture + words, "Ask a grown-up", the check, the add-time sheet). It is drawn over the CONTENT area only,
 * so the tabs and the Grown-ups key stay usable and the words on it are true (D-02).
 */
@Composable
fun TimeUpHost(state: AppState) {
    val req = state.startRequest ?: return
    androidx.activity.compose.BackHandler { state.startRequest = null }
    var checking by remember(req) { mutableStateOf(false) }
    var unlocked by remember(req) { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xB31F2A44)).clickable(enabled = true) {}.testTag("timeUpCard"), contentAlignment = Alignment.Center) {
        val short = maxHeight < 480.dp   // phone on its side (D-11)
        if (!unlocked) {
            if (!checking) {
                Column(Modifier.padding(if (short) 8.dp else 20.dp).widthIn(max = if (short) 640.dp else 520.dp).softShadow(20.dp, RoundedCornerShape(32.dp)).clip(RoundedCornerShape(32.dp)).background(Kid.card).padding(if (short) 16.dp else 28.dp)
                    .verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (short) 8.dp else 14.dp)) {
                    val head: @Composable () -> Unit = {
                        Text(if (req.block.gameCount) "🏁" else "😴", fontSize = if (short) 44.sp else 84.sp)
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(if (req.block.gameCount) "That was the last game for today!" else "Chess time is up for today", style = if (short) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, color = Kid.ink)
                            Text(if (req.block.gameCount) "Ask a grown-up if you would like one more." else "You can finish the game you are in. To start something new, ask a grown-up.",
                                style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = Kid.ink)
                        }
                    }
                    if (short) Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) { head() } else head()
                    BigButton("Ask a grown-up", icon = KidIcons.lock, color = Kid.sky, modifier = Modifier.fillMaxWidth().testTag("askGrownUp")) { checking = true }
                    SoftButton("OK, not now", modifier = Modifier.fillMaxWidth().testTag("timeUpOk")) { state.startRequest = null }
                    LocalNavShown.current?.let { nm -> if (!short) Text(if (nm == NavMode.BAR) "The buttons at the bottom still work. Tap one to go there." else "The buttons on the left still work. Tap one to go there.", style = MaterialTheme.typography.bodyMedium, color = Kid.soft, textAlign = TextAlign.Center) }
                }
            } else Box(Modifier.padding(if (short) 6.dp else 12.dp).widthIn(max = 560.dp).clip(RoundedCornerShape(32.dp)).background(Kid.bg)) {
                // The check sits on its own card here too, so no word is ever drawn straight over the screen behind it (D-10).
                GrownUpGate(why = "Add time so ${if (req.kind == TimeGate.Kind.GAME) "a game" else "a lesson or puzzle"} can start", onCancel = { checking = false }) { unlocked = true }
            }
        } else AddTimeSheet(state, req) { state.startRequest = null }
    }
}

/** The grown-up check opened from the lock key / Grown-ups / adult resume, and the toast. Above everything. */
@Composable
fun StartGateHost(state: AppState, nav: NavMode? = null) {
    val chk = state.checkRequest
    androidx.activity.compose.BackHandler(enabled = chk != null) { state.checkRequest = null }
    if (chk != null) {
        Box(Modifier.fillMaxSize().background(Color(0xB31F2A44)).clickable(enabled = true) {}.testTag("grownUpCheck"), contentAlignment = Alignment.Center) {
            Box(Modifier.padding(12.dp).widthIn(max = 560.dp).clip(RoundedCornerShape(32.dp)).background(Kid.bg)) {
                GrownUpGate(why = chk.why, onCancel = { state.checkRequest = null }) { state.checkRequest = null; chk.onPass() }
            }
        }
    }
    val t = state.toast
    if (t != null) {
        LaunchedEffect(t) { delay(5000); if (state.toast == t) state.toast = null }
        // Q-20: the toast sits above the bottom bar / beside the side rail, never over the time pill, the tabs or the Grown-ups key
        Box(Modifier.fillMaxSize().padding(bottom = if (nav == NavMode.BAR) 128.dp else 28.dp, start = if (nav != null && nav != NavMode.BAR) 120.dp else 16.dp, end = 16.dp), contentAlignment = Alignment.BottomCenter) {
            Row(Modifier.widthIn(max = 560.dp).softShadow(14.dp, RoundedCornerShape(28.dp)).background(Kid.ink, RoundedCornerShape(28.dp)).clickable { state.toast = null }.padding(horizontal = 20.dp, vertical = 14.dp).testTag("toast"),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KIcon(KidIcons.check, Color(0xFF7FD39B), 24.dp)
                Text(t, color = Color.White, fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
            }
        }
    }
}

/** After the grown-up check: add time (today only) so the waiting start can go on. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AddTimeSheet(state: AppState, req: StartRequest, onClose: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    val p = state.progress
    var note by remember { mutableStateOf<String?>(null) }
    fun finishIfFree(msg: String) {
        state.saveCritical()
        val still = TimeGate.blockFor(p, req.kind, state.adultPlay)
        if (still == null) {
            state.showToast(msg + " Let's play!")
            state.sayRequested(msg)
            onClose(); req.go()
        } else { note = msg + " Still not enough: add more." }
    }
    // QA UI-C: the card is as tall as the screen allows; the middle scrolls, "Close" and the Grown-ups link are pinned at the bottom so they are never cut off
    Column(Modifier.padding(16.dp).widthIn(max = 560.dp).softShadow(20.dp, RoundedCornerShape(32.dp)).clip(RoundedCornerShape(32.dp)).background(Kid.card).padding(24.dp)
        .testTag("addTimeSheet"), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    val sheetScroll = rememberScrollState()
    val sheetScope = rememberCoroutineScope()
    Column(Modifier.weight(1f, fill = false).verticalScroll(sheetScroll), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        KIcon(KidIcons.timer, Kid.sky, 48.dp)
        Text("Grown-ups: add time", style = MaterialTheme.typography.headlineSmall, color = Kid.ink)
        Text(TimeGate.summaryPlain(p), style = MaterialTheme.typography.bodyLarge, color = Kid.ink, textAlign = TextAlign.Center, modifier = Modifier.testTag("timeSummaryPlain"))
        val timeIsUp = TimeGate.isTimeUp(p) || (p.playQuotaMinutes > 0 && p.playSecondsToday >= p.playQuotaMinutes * 60)
        if (req.block.gameCount) {
            // The block was the game count, so the matching button comes first and minutes are only offered if time is also used up (D-06).
            Text("More games", style = MaterialTheme.typography.titleMedium, color = Kid.ink)
            BigButton("One more game today", color = Kid.sky, modifier = Modifier.fillMaxWidth().testTag("oneMoreGame")) {
                val msg = TimeGate.addOneGame(p); state.update { }; finishIfFree(msg)
            }
            SoftButton("Every day: allow ${p.gamesPerDay + 1} games", modifier = Modifier.fillMaxWidth().testTag("dailyGame")) {
                val msg = TimeGate.setGamesPerDay(p, p.gamesPerDay + 1); state.update { }; finishIfFree(msg)
            }
        }
        if (!req.block.gameCount || timeIsUp) {
            Text("Just for today · add minutes", style = MaterialTheme.typography.titleMedium, color = Kid.ink)
            Text("Add minutes to today only. Tomorrow goes back to ${p.baseMinutes} minutes.", style = MaterialTheme.typography.bodyMedium, color = Kid.soft, textAlign = TextAlign.Center)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in listOf(5, 10, 15, 30)) SoftButton("+$m", modifier = Modifier.weight(1f).testTag("add$m"), compact = true) {
                    val msg = TimeGate.addToday(p, m); state.update { }; finishIfFree(msg)
                }
            }
            Text("Every day · add minutes", style = MaterialTheme.typography.titleMedium, color = Kid.ink)
            Text("Changes the daily limit from now on (now ${p.baseMinutes} minutes).", style = MaterialTheme.typography.bodyMedium, color = Kid.soft, textAlign = TextAlign.Center)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in listOf(5, 10)) SoftButton("+$m min", modifier = Modifier.weight(1f).testTag("daily$m"), compact = true) {
                    val msg = TimeGate.changeDaily(p, m); state.update { }; finishIfFree(msg)
                }
            }
        }
        note?.let { Text(it, color = Kid.orange, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) }
    }
        // N-02: there is more above the footer (the "Every day" buttons): a tappable cue shows while the middle can still scroll
        if (sheetScroll.canScrollForward) Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable { sheetScope.launch { sheetScroll.animateScrollTo(sheetScroll.maxValue) } }.testTag("moreBelowCue").semantics { contentDescription = "More below. Tap to see it." },
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text("More below ↓  (Every day buttons)", color = Kid.sky, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.bodyMedium)
        }
        SoftButton("Open the Grown-ups area", icon = KidIcons.settings) { onClose(); state.openParentsHook?.invoke() }
        SoftButton("Close", modifier = Modifier.testTag("addTimeClose")) { onClose() }
    }
}
