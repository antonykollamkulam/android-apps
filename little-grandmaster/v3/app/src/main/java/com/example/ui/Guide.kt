package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Pace
import com.example.engine.Ladder

/** How the main navigation is laid out right now; decides the tour's "how to get there" wording and highlight target. */
enum class NavMode { RAIL, RAIL_COMPACT, BAR }

/** v3: there is no More drawer any more; kept (empty) so older call sites still compile. */
val moreDests = emptyList<Dest>()

data class TourStep(val title: String, val body: String, val dest: Dest?)

/** The first-launch tour for a grown-up. One plain sentence per section; [howTo] adds where to tap for the current layout. */
object Tour {
    const val SEEN_KEY = "guide_tour_seen"

    val steps = listOf(
        TourStep("Welcome to Little Grandmaster",
            "This quick tour shows a grown-up where everything is; it takes about a minute and works fully offline.", null),
        TourStep("Learn",
            "The course map: five islands of lessons in order, from the pieces to checkmates, openings, tactics, endgames and tournament manners. Today's guided session starts from the big Start button on Home.", Dest.LEARN),
        TourStep("Puzzles",
            "Extra practice: daily puzzles, a review of tricky ones, 12-puzzle checkmate pages, puzzle sets and two brain games.", Dest.PUZZLES),
        TourStep("Play",
            "A full game against a friendly computer that gets harder after wins and easier after losses, or pass-and-play against a person on the same device.", Dest.MATCH),
        TourStep("Challenges",
            "Special positions to win or hold against the computer, each one opening after a related lesson, with up to three stars.", Dest.CHALLENGES),
        TourStep("Grandmaster Games",
            "Replay famous games and guess the master's next move, with hints; all 165 games open island by island as your child moves through the course.", Dest.GM),
        TourStep("Trophies",
            "Every trophy your child has earned so far, plus the ones still to win. The trophy shelf is on Home.", Dest.TROPHIES),
        TourStep("Grown-ups",
            "Grown-up settings behind a lock (press and hold, then answer a sum): daily time, voice and sound, match level, weekly report, backup, dark colours and Help.", Dest.PARENTS),
        TourStep("You're all set",
            "Help and Show the tour again are at the top of the Parents area whenever you need them.", null),
    )

    /** v3 wording: every destination is reached from one of the 5 tabs (Home, Learn, Puzzles, Play, Masters). */
    fun howTo(step: TourStep, mode: NavMode): String? {
        val d = step.dest ?: return if (step == steps.last()) howTo(steps.first { it.dest == Dest.PARENTS }, mode) else null
        val where = if (mode == NavMode.BAR) "at the bottom of the screen" else "on the left of the screen"
        return when (d) {
            Dest.LEARN -> "To get there: tap Learn $where."
            Dest.PUZZLES -> "To get there: tap Puzzles $where."
            Dest.GM -> "To get there: tap Masters $where."
            Dest.MATCH -> "To get there: tap Play $where, then Match."
            Dest.CHALLENGES -> "To get there: tap Play $where, then Challenges."
            Dest.TROPHIES -> "To get there: tap Home $where, then Trophies."
            Dest.PARENTS -> "To get there: tap Home $where, then the gear button at the top."
        }
    }

    /** Which tab to highlight for a step. */
    fun targetKey(step: TourStep, mode: NavMode): String? {
        val d = step.dest ?: return null
        return d.tab().name
    }
}

/**
 * Coach-mark overlay: dims the app, cuts a glowing hole around [target] (in this overlay's own pixels) and places the
 * explanation card beside it (rail) or above it (bottom bar), or centred when there is no target.
 */
@Composable
fun TourOverlay(state: AppState, step: Int, mode: NavMode, target: Rect?, onBack: () -> Unit, onNext: () -> Unit, onSkip: () -> Unit) {
    val s = Tour.steps[step]
    val total = Tour.steps.size
    val last = step == total - 1
    BackHandler { if (step > 0) onBack() else onSkip() }
    val ring = Kid.gold
    Box(Modifier.fillMaxSize().testTag("tour").pointerInput(Unit) { detectTapGestures { } }) {
        Canvas(Modifier.fillMaxSize()) {
            // Dim everything except a rounded hole around the target (even-odd path: no blend modes, works on every GPU).
            val dim = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(Offset.Zero, size))
                if (target != null) {
                    val pad = 6.dp.toPx()
                    addRoundRect(RoundRect(Rect(target.left - pad, target.top - pad, target.right + pad, target.bottom + pad), CornerRadius(18.dp.toPx())))
                }
            }
            drawPath(dim, Color(0xB3000000))
            if (target != null) {
                val pad = 6.dp.toPx()
                drawRoundRect(ring, Offset(target.left - pad, target.top - pad), Size(target.width + 2 * pad, target.height + 2 * pad), CornerRadius(18.dp.toPx()), style = Stroke(4.dp.toPx()))
            }
        }
        Layout(content = {
            Column(Modifier.shadow(8.dp, RoundedCornerShape(24.dp)).background(Kid.card, RoundedCornerShape(28.dp)).padding(24.dp)
                .verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Step ${step + 1} of $total", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Kid.primary, modifier = Modifier.weight(1f))
                    TextButton(onClick = onSkip, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (last) "Close" else "Skip tour", fontSize = 18.sp, color = Kid.soft) }
                }
                LinearProgressIndicator(progress = { (step + 1f) / total }, modifier = Modifier.fillMaxWidth().height(8.dp), color = Kid.primary, trackColor = Kid.locked)
                Text(s.title, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Kid.ink, lineHeight = 32.sp)
                Text(s.body, fontSize = 20.sp, lineHeight = 28.sp, color = Kid.ink)
                Tour.howTo(s, mode)?.let { Text(it, fontSize = 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = Kid.primary) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { state.sayRequested(s.title + ". " + s.body) }, modifier = Modifier.heightIn(min = 48.dp)) { KIcon(KidIcons.volumeUp, Kid.soft, 20.dp); Spacer(Modifier.width(6.dp)); Text("Read aloud", fontSize = 18.sp, color = Kid.soft) }
                    Spacer(Modifier.weight(1f))
                    if (step > 0) OutlinedButton(onClick = onBack, modifier = Modifier.heightIn(min = 52.dp), shape = RoundedCornerShape(50)) {
                        Text("Back", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(onClick = onNext, modifier = Modifier.heightIn(min = 52.dp), shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = Kid.primary)) {
                        Text(if (last) "Finish" else "Next", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
        }, modifier = Modifier.fillMaxSize()) { measurables, c ->
            val w = c.maxWidth; val h = c.maxHeight
            val m = 16.dp.roundToPx(); val gap = 20.dp.roundToPx()
            val maxCard = 600.dp.roundToPx()
            val t = target
            // Beside a rail item when there is room, otherwise centred / above.
            val besideRail = t != null && mode != NavMode.BAR && (w - t.right.toInt() - gap - m) >= 320.dp.roundToPx()
            val cw = when {
                besideRail -> minOf(maxCard, w - t!!.right.toInt() - gap - m)
                else -> minOf(maxCard, w - 2 * m)
            }
            val maxH = when {
                t != null && mode == NavMode.BAR -> (t.top.toInt() - gap - m).coerceAtLeast(200)
                else -> h - 2 * m
            }
            val p = measurables.first().measure(Constraints(minWidth = cw, maxWidth = cw, maxHeight = maxH.coerceAtMost(h - 2 * m)))
            val (x, y) = when {
                t == null -> (w - p.width) / 2 to (h - p.height) / 2
                besideRail -> (t.right.toInt() + gap) to (t.center.y.toInt() - p.height / 2).coerceIn(m, (h - m - p.height).coerceAtLeast(m))
                mode == NavMode.BAR -> (t.center.x.toInt() - p.width / 2).coerceIn(m, (w - m - p.width).coerceAtLeast(m)) to (t.top.toInt() - gap - p.height).coerceAtLeast(m)
                else -> (w - p.width) / 2 to (h - p.height) / 2
            }
            layout(w, h) { p.place(x, y) }
        }
    }
}

/** Plain-English help for grown-ups. Everything here describes what the app really does today. */
@Composable
fun HelpScreen(state: AppState, onReplayTour: () -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val rungs = Ladder.rungs.size
    val units = state.content.units
    val phases = state.content.phases
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 820.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Help for grown-ups", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SoftButton("Back to Parents", onClick = onClose)
                SoftButton("Show the tour again", onClick = onReplayTour)
            }
            HelpSection("Getting around",
                "Five tabs are always shown: Home, Learn, Puzzles, Play and Masters (at the bottom on a phone, down the left side on a tablet or in landscape).",
                "Home has today's session, daily puzzles, streaks and the trophy shelf; the gear button at the top of Home opens this Parents area. Play holds Match (computer or two players) and Challenges.",
                "Every main screen has a round ? button that opens a short picture help for your child, with Read aloud.",
                "The arrow at the top of Grown-ups leaves that screen. The child's daily minutes do not run while Grown-ups or this guide is open.")
            HelpSection("How the course is ordered",
                *(listOf("The Learn map is a set of islands. Units open one after another: finish a unit's lessons, then pass its castle test to open the next unit.") +
                    phases.map { ph ->
                        val names = ph.units.map { u -> units.first { it.id == u }.title }
                        "Island ${ph.id}, ${ph.title}: " + names.joinToString(", ") + "."
                    } + listOf(
                    "Practice is built in: the checkmate units have 12-puzzle pages, and the Puzzles section adds review and themed sets that open as lessons are finished.",
                    "If your child already knows a unit, \"I know this! Take the test\" lets them skip ahead by passing its test.",
                    "The big Start button on Home runs one guided session of about 25 minutes: warm-up, a short lesson, a puzzle page, a game, then stars.")).toTypedArray())
            HelpSection("Puzzles",
                "Daily Puzzles (a fresh few each day), Review (puzzles your child got wrong come back later), checkmate puzzle pages, Brain games (Blindfold Squares, Knight Routes) and Puzzle sets that unlock with lessons.",
                "After enough puzzles, and then every 4 weeks, a Woodpecker Week card appears to re-solve the month's trickiest puzzles faster.")
            HelpSection("Play",
                "Choose vs Computer or vs a person. On that same screen choose Untimed or Timed. Timed shows the minutes and the extra seconds for both sides before Play!.",
                "vs a person is pass-and-play on one device: the screen says whose turn it is, the board can turn round for each player, and there are Undo, Draw and Resign buttons (each asks first). The computer does not move and nothing changes the match level.",
                "The computer has $rungs levels, from ${Ladder.rungs.first().name} to ${Ladder.rungs.last().name}. It moves up a level after 3 wins in 5 games and down after 3 losses in a row.",
                "After a game, Find my mistake has the coach point out up to 3 of your child's biggest mistakes to try again.")
            HelpSection("Challenges",
                "Special positions such as Queen Checkmate or Promote the Pawn, to win or hold against the computer. Each one opens after a named lesson (the locked card says which) and gives up to 3 stars.")
            HelpSection("Grandmaster Games",
                "Home has a Grandmaster games button, and so does the Masters tab. Find the move asks your child before it explains. Watch and learn speaks the note as the move is played.",
                "Games unlock with the course: opening games on Island 2, middlegames on Island 3, endgames on Island 4. A locked card names the island. The course tests are not skipped.")
            HelpSection("Parental controls",
                "Open Parents, press and hold the hand button for 3 seconds, then answer the sum. No PIN or password is stored.",
                "Pace: ${Pace.GENTLE.label} is ${Pace.GENTLE.minutes} minutes and ${Pace.GENTLE.newLessons} new lesson a day; ${Pace.INTENSIVE.label} is ${Pace.INTENSIVE.minutes} minutes and ${Pace.INTENSIVE.newLessons} new lessons, with a short wiggle break between sessions.",
                "When the day's minutes are used, the app shows a rest screen. On the Grown-ups today card, +5, +10 and +15 add minutes for today only. Allow one game starts one match after the minutes are used. It is spent on the first move. Neither one changes the everyday pace.",
                "Course tests cannot be skipped in either pace. Adult play, under More settings, does not add those minutes to the child's day and does not claim a grandmaster strength.")
            HelpSection("Checking progress and the weekly report",
                "In Parents, the This week card shows minutes played, active days, puzzles right first try, games reviewed and how often a piece was left hanging, plus the next goal.",
                "\"Save report as a text file\" saves the week's summary on the device. Below it are honest milestones and a full progress report (lessons, tests, puzzles, match level, challenges, Grandmaster games, trophies, minutes per day).")
            HelpSection("Backing up and restoring progress",
                "In Parents, under Backup, \"Save backup file\" writes all progress to little-grandmaster-backup.json in the app's own folder (Android/data/com.aistudio.chesssparks.kdzwvy/files). The screen shows the full path.",
                "Restore backup reads that file. A broken file is refused and the current save stays. An empty-looking file asks before it replaces anything. Older chess-sparks-backup.json files are still looked for.",
                "Android deletes this folder if the app is uninstalled, so copy the file to a computer (USB file transfer) if you want a safe copy. To restore on another device, put the file in the same folder first.",
                "\"Reset all progress\" asks for confirmation and clears stars, lessons, puzzles and trophies.")
            HelpSection("Voice, sound and difficulty",
                "In Parents, under Sound and board: turn the lesson voice on or off, and turn sound effects on or off. The timer for a match is chosen on the Play screen, not here. Board colours are under More settings. Two-player commentary is a separate switch and is off until you turn it on.",
                "Match difficulty is set automatically, but under Play level you can make it Easier or One step harder (harder only once the current level has been beaten).",
                "Lesson and puzzle difficulty follow the course order and cannot be changed by hand.")
            HelpSection("Installing updates",
                "An update signed with the same key installs over the app and keeps progress. If Android says the signatures do not match, do not uninstall a device that has a saved game until the backup file has been copied off it.",
                "Android may ask you to allow installing apps from your file manager or browser; allow it for that app only.",
                "Tip: tap Save backup file before updating, just in case.")
            HelpSection("Privacy",
                "Little Grandmaster works fully offline: no accounts, no internet and no personal data.")
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun HelpSection(title: String, vararg paras: String) {
    KidCard(Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        paras.forEach { Text(it, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 3.dp)) }
    }
}
