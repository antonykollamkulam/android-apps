package com.example.ui

import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.example.chess.Move
import com.example.chess.P
import com.example.chess.Position
import com.example.data.Course
import com.example.data.Progress
import com.example.data.Puzzle
import com.example.data.Srs
import com.example.data.SrsCard
import com.example.data.PuzzleStat
import com.example.data.Totals
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A puzzle to play: Lichess puzzles start with the opponent's move; Coach Review homework starts with the child to move. */
data class PuzzleTask(val id: String, val fen: String, val moves: List<String>, val opponentFirst: Boolean, val mateFinish: Boolean, val theme: String)

data class ThemeInfo(val key: String, val title: String, val emoji: String, val unlockLesson: String?)

object PuzzleBook {
    /** Sentinel: the teaching lesson does not exist yet. Do not point the child at a missing id. */
    const val NOT_YET = "not-yet"
    const val RATING_UP = 4
    const val RATING_DOWN = 16
    const val RATING_MIN = 400
    const val RATING_MAX = 1800

    /** Themed sets, in teaching order. null = open from the start. [NOT_YET] = no new opens until v3.2. */
    val themes = listOf(
        ThemeInfo("hangingPiece", "Free Pieces", "candy", null),
        ThemeInfo("mateIn1", "Mate in 1", "mate", "p1-mate1"),
        ThemeInfo("backRankMate", "Back-Rank Mate", "backrank", NOT_YET),
        ThemeInfo("promotion", "Make a Queen", "promo", "p1-promo"),
        ThemeInfo("endgame", "Endgame Wins", "endgame", "unit:p4u1"),
        ThemeInfo("fork", "Forks", "fork", "p3-fork"),
        ThemeInfo("mateIn2", "Mate in 2", "mate2", "p1u3-check"),
        ThemeInfo("trappedPiece", "Trap a Piece", "trap", "p1u3-check"),
        ThemeInfo("opening", "Opening Tricks", "opening", "p2-develop"),
        ThemeInfo("kingsideAttack", "King Attack", "attack", "p2-castle-early"),
        ThemeInfo("smotheredMate", "Smothered Mate", "smothered", NOT_YET),
        ThemeInfo("pin", "Pins", "pin", "p3-pin"),
        ThemeInfo("skewer", "Skewers", "skewer", "p3-skewer"),
        ThemeInfo("discoveredAttack", "Surprise Attack", "discover", "p3-discover"),
        ThemeInfo("doubleCheck", "Double Check", "double", "p3-discover"),
        ThemeInfo("deflection", "Deflection", "deflect", NOT_YET),
        ThemeInfo("attraction", "Attraction", "attract", NOT_YET),
        ThemeInfo("capturingDefender", "Take the Guard", "guard", NOT_YET),
        ThemeInfo("intermezzo", "Sneaky In-Between", "quiet", "p2u1-check"),
        ThemeInfo("quietMove", "Quiet Moves", "quiet", "p2u1-check"),
        ThemeInfo("xRayAttack", "X-Ray", "xray", "p2u1-check"),
        ThemeInfo("arabianMate", "Arabian Mate", "pattern", NOT_YET),
        ThemeInfo("anastasiaMate", "Anastasia's Mate", "pattern", NOT_YET),
        ThemeInfo("bodenMate", "Boden's Mate", "pattern", NOT_YET),
    )

    /**
     * First try means no wrong move and Show me was not used.
     * Hint levels 1 and 2 (the piece, then the square) still count. Level 3 is the arrow.
     */
    fun isFirstTry(misses: Int, hintLevel: Int) = misses == 0 && hintLevel < 3

    /** Daily puzzles sit about 100 points below the child's rating. Mate pages do not use this. */
    fun dailyTarget(rating: Int) = (rating - 100).coerceIn(RATING_MIN, RATING_MAX)

    /**
     * Chance a child whose true strength is [trueLevel] solves a puzzle of [puzzleRating],
     * anchored so equal ratings are 80% (not 50%).
     */
    fun solveChance(puzzleRating: Int, trueLevel: Int): Double {
        val offset = 400.0 * kotlin.math.log10(4.0) // 10^(-offset/400) = 0.25 → 80% at equal rating
        return 1.0 / (1.0 + Math.pow(10.0, (puzzleRating - trueLevel - offset) / 400.0))
    }

    fun unlocked(state: AppState, t: ThemeInfo) = PuzzleUnlocks.unlocked(state, t)

    /** On-screen reason a set is closed. Never names a lesson that is not in the course. */
    fun lockLine(state: AppState, t: ThemeInfo): String {
        val gate = t.unlockLesson
        if (gate == null || gate == NOT_YET) return "Not open yet"
        if (gate.startsWith("unit:")) {
            val id = gate.removePrefix("unit:")
            val title = state.content.units.firstOrNull { it.id == id }?.title
            return if (title != null) "Finish: $title" else "Not open yet"
        }
        val title = state.content.lesson(gate)?.title
        return if (title != null) "Finish: $title" else "Not open yet"
    }

    fun task(p: Puzzle) = PuzzleTask(p.id, p.fen, p.moves, true, p.isMate, p.theme)
    fun taskForId(state: AppState, id: String): PuzzleTask? =
        if (id.startsWith("c:")) id.removePrefix("c:").split("|").let { PuzzleTask(id, it[0], listOf(it[1]), false, false, "coach") }
        else (state.content.puzzleById[id] ?: state.content.matePuzzleById[id])?.let { task(it) }

    /** Picks [n] unsolved puzzles from [themes] closest to [targetRating], easiest first. */
    fun pick(state: AppState, themes: Set<String>, n: Int, exclude: Set<String> = emptySet(), targetRating: Int = state.progress.puzzleRating): List<Puzzle> {
        val p = state.progress
        val pool = state.content.puzzles.filter { it.theme in themes && it.id !in p.puzzleSolved && it.id !in exclude }
        return pool.sortedBy { kotlin.math.abs(it.rating - targetRating) + (it.id.hashCode() and 63) }.take(n).sortedBy { it.rating }
    }

    /** A daily id resolves in the puzzle sets or on the mate pages (the 3.2.0 dedupe moved some ids to the mate pages). */
    fun dailyPuzzle(state: AppState, id: String): Puzzle? = state.content.puzzleById[id] ?: state.content.matePuzzleById[id]

    fun ensureDaily(state: AppState) {
        val p = state.progress; val today = Course.epochDay()
        if (p.dailyDay == today && p.dailyIds.isNotEmpty()) {
            // R-02: ids saved by an older build may name puzzles that no longer exist; swap those for fresh ones, keep the rest.
            val bad = p.dailyIds.filter { dailyPuzzle(state, it) == null }
            if (bad.isEmpty()) return
            val keep = p.dailyIds.filter { it !in bad }
            val themes = themes.filter { unlocked(state, it) }.map { it.key }.toMutableSet().apply { add("hangingPiece"); add("mateIn1") }
            val extra = pick(state, themes, bad.size, exclude = keep.toSet(), targetRating = dailyTarget(p.puzzleRating))
            p.dailyIds.clear(); p.dailyIds.addAll(keep + extra.map { it.id }); p.dailyDone.retainAll(p.dailyIds.toSet())
            return
        }
        val themes = themes.filter { unlocked(state, it) }.map { it.key }.toMutableSet().apply { add("hangingPiece"); add("mateIn1") }
        val picked = pick(state, themes, 3, targetRating = dailyTarget(p.puzzleRating))
        p.dailyDay = today; p.dailyIds.clear(); p.dailyIds.addAll(picked.map { it.id }); p.dailyDone.clear()
    }

    fun due(p: Progress, now: Long = System.currentTimeMillis()) = p.srs.values.filter { it.due <= now && !it.id.startsWith("own:") }.sortedBy { it.due }

    /** Records a puzzle result: rating, streak, theme stats, the weekly log and the Chessable-style review queue (a miss resets to 4 h). */
    fun record(p: Progress, t: PuzzleTask, firstTry: Boolean, ms: Long = 0, now: Long = System.currentTimeMillis(), today: Long = Course.epochDay()) {
        val theme = t.theme
        if (!t.id.startsWith("own:")) {
            p.puzzleTried[theme] = (p.puzzleTried[theme] ?: 0) + 1
            if (firstTry) p.puzzleRight[theme] = (p.puzzleRight[theme] ?: 0) + 1
        }
        p.rollDay(today); p.bump(p.attemptsByDay); if (firstTry) p.bump(p.puzzlesByDay)
        if (!t.id.startsWith("c:") && !t.id.startsWith("own:")) {   // "own:" positions from the child's games have no stats or review card (G-08, A-04)
            if (firstTry) p.puzzleSolved.add(t.id)
            p.puzzleRating = (p.puzzleRating + if (firstTry) RATING_UP else -RATING_DOWN).coerceIn(RATING_MIN, RATING_MAX)
            val old = p.puzzleStats[t.id]
            p.puzzleStats[t.id] = PuzzleStat(today, (old?.misses ?: 0) + if (firstTry) 0 else 1, ms)
        }
        if (firstTry) { p.puzzleStreak++; p.bestPuzzleStreak = maxOf(p.bestPuzzleStreak, p.puzzleStreak) } else p.puzzleStreak = 0
        val card = p.srs[t.id]
        if (t.id.startsWith("own:")) { if (p.dailyDay == today && t.id in p.dailyIds) p.dailyDone.add(t.id); return }
        when {
            card != null -> { val g = Srs.graded(card, firstTry, now); if (g == null) p.srs.remove(t.id) else p.srs[t.id] = g }
            !firstTry -> p.srs[t.id] = Srs.new(t.id, now)
        }
        if (p.dailyDay == today && t.id in p.dailyIds) p.dailyDone.add(t.id)
    }

    /** Woodpecker: every 4 weeks, re-solve the month's hardest puzzles (most misses, then slowest), up to 100. */
    fun woodpeckerDue(p: Progress, today: Long = Course.epochDay()) =
        (p.woodpeckerDay < 0 && p.puzzleStats.keys.count { !it.startsWith("own:") } >= 40) || (p.woodpeckerDay >= 0 && today - p.woodpeckerDay >= 28)
    fun woodpeckerSet(state: AppState, today: Long = Course.epochDay()): List<PuzzleTask> =
        state.progress.puzzleStats.entries.filter { today - it.value.day <= 28 && !it.key.startsWith("own:") }
            .sortedWith(compareByDescending<Map.Entry<String, PuzzleStat>> { it.value.misses }.thenByDescending { it.value.ms })
            .mapNotNull { taskForId(state, it.key) }.take(100)
}

/**
 * v3.1 theme gates. Themes whose teaching lesson already exists follow that lesson.
 * Themes waiting on a v3.2 lesson stay closed for new saves, and stay open when a v3.0 save already had them.
 */
object PuzzleUnlocks {
    private fun legacyLesson(key: String): String? = when (key) {
        "fork" -> "p1u3-check"
        "pin", "skewer", "discoveredAttack", "doubleCheck" -> "p2u1-check"
        "deflection", "attraction", "capturingDefender" -> "p2u1-check"
        "arabianMate", "anastasiaMate", "bodenMate" -> "p2u1-check"
        "backRankMate" -> "p1-mate1"
        "smotheredMate" -> "p2-opera"
        "endgame" -> "p1-ladder"
        "opening" -> "p2-develop"
        else -> null
    }

    /** One pass for a save that has never been through v3.1. Later lessons do not add themes here. */
    fun migrate(course: Course, p: Progress) {
        if (p.puzzleThemesKeptReady) return
        for (t in PuzzleBook.themes) {
            val id = legacyLesson(t.key) ?: continue
            val lesson = course.content.lesson(id) ?: continue
            if (course.lessonDone(p, lesson)) p.puzzleThemesKept.add(t.key)
        }
        p.puzzleThemesKeptReady = true
    }

    fun unlocked(state: AppState, t: ThemeInfo): Boolean {
        if (t.key in state.progress.puzzleThemesKept) return true
        val gate = t.unlockLesson ?: return true
        if (gate == PuzzleBook.NOT_YET) return false
        if (gate.startsWith("unit:")) return gate.removePrefix("unit:") in state.progress.masteryPassed
        val lesson = state.content.lesson(gate) ?: return false
        return state.course.lessonDone(state.progress, lesson)
    }
}

private sealed class PuzzleMode {
    object Home : PuzzleMode()
    data class Playing(val tasks: List<PuzzleTask>, val title: String, val woodpecker: Boolean = false, val numberFrom: Int = 0, val numberOf: Int = tasks.size) : PuzzleMode()
    data class Page(val page: com.example.data.MatePage) : PuzzleMode()
    object Squares : PuzzleMode()
    object Knight : PuzzleMode()
    object Detective : PuzzleMode()
}

@Composable
fun PuzzlesScreen(state: AppState) {
    var mode by remember { mutableStateOf<PuzzleMode>(PuzzleMode.Home) }
    var seg by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    @Suppress("UNUSED_VARIABLE") val v = state.version
    /** A new puzzle set, page, brain game or Detective waits for the clock; one already running is never stopped. */
    fun startMode(next: PuzzleMode) { state.tryStart(com.example.data.TimeGate.Kind.LESSON) { mode = next } }
    LaunchedEffect(Unit) { state.ensureToday() }
    when (val m = mode) {
        is PuzzleMode.Playing -> {
            val started = remember { System.currentTimeMillis() }
            PuzzlePlayer(state, m.tasks, m.title, onComplete = {
                // Only a Woodpecker round that was played to the end counts as done (G-07).
                if (m.woodpecker) state.update { it.woodpeckerDay = Course.epochDay(); it.woodpeckerSeconds.add(((System.currentTimeMillis() - started) / 1000).toInt()) }
            }, numberFrom = m.numberFrom, numberOf = m.numberOf) { mode = PuzzleMode.Home }
        }
        is PuzzleMode.Page -> PagePlayer(state, m.page) { mode = PuzzleMode.Home }
        PuzzleMode.Squares -> SquareColourGame(state) { mode = PuzzleMode.Home }
        PuzzleMode.Knight -> KnightRouteGame(state) { mode = PuzzleMode.Home }
        PuzzleMode.Detective -> DetectivePlay(state) { mode = PuzzleMode.Home }
        PuzzleMode.Home -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) { Column(Modifier.widthIn(max = 980.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)) {
            val p = state.progress
            TopBar("Puzzles", onHelp = LocalKidHelp.current) {
                StatChip(KidIcons.bolt, Color(0xFFB7791F), "${p.puzzleStreak}", "in a row") { state.sayRequested("${p.puzzleStreak} in a row") }
                StatChip(KidIcons.extensionFill, TabColors.PUZZLES.color, "${Totals.puzzlesSolved(p)}", "solved") { state.sayRequested("${Totals.puzzlesSolved(p)} solved") }
            }
            Segmented(listOf("Today", "Collection", "Brain games"), seg, TabColors.PUZZLES.color, Modifier.fillMaxWidth().widthIn(max = 560.dp), icons = listOf(KidIcons.calendarMonth, KidIcons.gridView, KidIcons.psychology)) { seg = it }
            when (seg) {
                0 -> {
                    val daily = p.dailyIds.mapNotNull { PuzzleBook.dailyPuzzle(state, it) }
                    val dailyLeft = daily.filter { it.id !in p.dailyDone }
                    val due = PuzzleBook.due(p)
                    val accent = TabColors.PUZZLES.color
                    DailyCard(state) { if (dailyLeft.isNotEmpty()) startMode(PuzzleMode.Playing(dailyLeft.map { PuzzleBook.task(it) }, "Daily Puzzles", numberFrom = daily.size - dailyLeft.size, numberOf = daily.size)) else state.say(Phrases.dailyDone) }
                    val own = p.practiceQueue.mapNotNull { raw ->
                        val pair = com.example.data.PracticeSpots.legal(raw) ?: return@mapNotNull null
                        PuzzleTask("own:${pair.first}", pair.first, listOf(pair.second), false, false, "from-your-games")
                    }
                    if (own.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("From your games", style = MaterialTheme.typography.titleMedium)
                            Pill("${own.size} new", accent, selected = true)
                        }
                        SoftButton("Play these positions") {
                            startMode(PuzzleMode.Playing(own, "From your games"))
                        }
                    }
                    if (detectiveOpen(state).isNotEmpty()) ActionRow(KidIcons.search, accent, "Chess Detective", "Find the unguarded pieces") { startMode(PuzzleMode.Detective) }
                    ActionRow(KidIcons.refresh, accent, "Try again", if (due.isEmpty()) "Nothing to try again" else "${due.size} waiting", enabled = due.isNotEmpty()) {
                        val tasks = due.mapNotNull { PuzzleBook.taskForId(state, it.id) }.take(8)
                        if (tasks.isNotEmpty()) startMode(PuzzleMode.Playing(tasks, "Review")) else state.notice(Phrases.reviewEmpty)
                    }
                    state.course.nextPage(p)?.let { pg ->
                        ActionRow(KidIcons.description, accent, "My page", "Page ${pg.page} · ${pg.puzzles.size} puzzles") { startMode(PuzzleMode.Page(pg)) }
                    }
                    if (PuzzleBook.woodpeckerDue(p)) ActionRow(KidIcons.cWoodpecker, Kid.orange, "Woodpecker", "Fast round" + (p.woodpeckerSeconds.lastOrNull()?.let { " · last ${it / 60} min" } ?: "")) {
                        val set = PuzzleBook.woodpeckerSet(state)
                        if (set.isNotEmpty()) { state.say(Phrases.woodpecker); startMode(PuzzleMode.Playing(set, "Woodpecker", woodpecker = true)) } else state.notice("No tricky puzzles from the last 4 weeks yet. Solve a few more puzzles and this round will open.")
                    }
                    if (state.content.units.any { it.pages != null && state.course.unitUnlocked(p, it.id) }) {
                        Text("All pages", fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, color = Kid.ink, modifier = Modifier.padding(top = 6.dp))
                        PagesSection(state) { startMode(PuzzleMode.Page(it)) }
                    }
                }
                1 -> PuzzleSetGrid(state) { tasks, title -> startMode(PuzzleMode.Playing(tasks, title)) }
                else -> AdaptivePair({ m ->
                    BrainCard(state, m, KidIcons.gridView, "Light or dark?", "No board! Say if a square is light or dark.", Phrases.brainSquares) { startMode(PuzzleMode.Squares) }
                }, { m ->
                    BrainCard(state, m, KidIcons.cRoute, "Knight trips", "Hop to the star in the fewest moves.", Phrases.brainKnight) { startMode(PuzzleMode.Knight) }
                })
            }

        } }
    }
}

@Composable
fun StatChip(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, value: String, label: String, onSpeak: (() -> Unit)? = null) {
    Row(Modifier.heightIn(min = 56.dp).background(Kid.card, RoundedCornerShape(24.dp)).border(1.5.dp, Kid.line, RoundedCornerShape(24.dp))
        .then(if (onSpeak != null) Modifier.pressable(shape = RoundedCornerShape(24.dp), onClick = onSpeak) else Modifier).padding(horizontal = 14.dp, vertical = 8.dp)
        .semantics(mergeDescendants = true) { contentDescription = "$value $label"; if (onSpeak != null) role = Role.Button }, verticalAlignment = Alignment.CenterVertically) {
        KIcon(icon, tint, 28.dp); Spacer(Modifier.width(8.dp))
        Column {
            Text(value, fontFamily = Nunito, fontSize = 20.sp, fontWeight = FontWeight.Black, color = Kid.ink, maxLines = 1)
            Text(label, fontFamily = Nunito, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.ExtraBold, color = Kid.ink, maxLines = 2)
        }
    }
}

@Composable
private fun AdaptivePair(a: @Composable (Modifier) -> Unit, b: @Composable (Modifier) -> Unit) {
    BoxWithConstraints {
        if (maxWidth >= 600.dp) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { a(Modifier.weight(1f)); b(Modifier.weight(1f)) }
        else Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { a(Modifier.fillMaxWidth()); b(Modifier.fillMaxWidth()) }
    }
}

@Composable
fun BigTile(modifier: Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector, accent: Color, tint: Color, title: String, line: String, sub: String? = null,
            stars: Pair<Int, Int>? = null, locked: Boolean = false, onClick: () -> Unit) {
    Row(modifier.heightIn(min = 120.dp).softShadow(10.dp).clip(Kid.radius).background(if (locked) Kid.card2 else Kid.card).pressable(onClick = onClick)
        .semantics(mergeDescendants = true) { role = Role.Button }.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(68.dp).background(if (locked) Kid.locked else tint, RoundedCornerShape(22.dp)), contentAlignment = Alignment.Center) {
            KIcon(if (locked) KidIcons.lock else icon, if (locked) Kid.lockedInk else accent, 36.dp)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = if (locked) Kid.soft else Kid.ink)
            Text(line, style = MaterialTheme.typography.bodyLarge, color = Kid.soft)
            sub?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            stars?.let { StarRow(it.first, it.second, 26) }
        }
        KIcon(KidIcons.chevronRight, Kid.soft, 28.dp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PuzzleSetGrid(state: AppState, onPlay: (List<PuzzleTask>, String) -> Unit) {
    val p = state.progress
    val accent = TabColors.PUZZLES.color
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cols = maxOf(2, (maxWidth / 230.dp).toInt())
        val w = (maxWidth - 12.dp * (cols - 1)) / cols
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (t in PuzzleBook.themes) {
                val open = PuzzleBook.unlocked(state, t)
                val total = state.content.puzzles.count { it.theme == t.key }
                val solved = state.content.puzzles.count { it.theme == t.key && it.id in p.puzzleSolved }
                Column(Modifier.width(w).heightIn(min = 168.dp).softShadow(if (open) 8.dp else 3.dp).clip(Kid.radius).background(if (open) Kid.card else Kid.card2)
                    .pressable {
                        if (open) { val pick = PuzzleBook.pick(state, setOf(t.key), 12); if (pick.isNotEmpty()) onPlay(pick.map { PuzzleBook.task(it) }, t.title) else state.notice("You solved every puzzle in ${t.title}. Try another set!") }
                        else state.notice(PuzzleBook.lockLine(state, t))
                    }.semantics(mergeDescendants = true) { role = Role.Button }.padding(14.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Box(Modifier.size(62.dp).clip(RoundedCornerShape(18.dp)).background(if (open) TabColors.PUZZLES.tintColor else Kid.locked), contentAlignment = Alignment.Center) {
                            ThemeMark(t.key, Modifier.size(52.dp).alpha(if (open) 1f else 0.45f))
                        }
                        Spacer(Modifier.weight(1f))
                        if (open) ProgressRing(if (total == 0) 0f else solved.toFloat() / total, accent)
                        else Box(Modifier.size(44.dp).background(Kid.locked, CircleShape), contentAlignment = Alignment.Center) { KIcon(KidIcons.lock, Kid.lockedInk, 22.dp) }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(t.title, fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, lineHeight = 24.sp, color = if (open) Kid.ink else Kid.soft, maxLines = 2)
                    Text(if (open) "$solved of $total" else PuzzleBook.lockLine(state, t), fontFamily = Nunito, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Kid.ink, maxLines = 2)
                }
            }
        }
    }
}

@Composable
fun PuzzlePlayer(state: AppState, tasks: List<PuzzleTask>, title: String, onComplete: () -> Unit = {}, numberFrom: Int = 0, numberOf: Int = tasks.size, onExit: () -> Unit) {
    var i by remember { mutableIntStateOf(0) }
    var right by remember { mutableIntStateOf(0) }
    var countedAt by remember { mutableIntStateOf(-1) }   // one puzzle counts once, however many times Next is tapped while the clock holds the next one back
    if (i >= tasks.size) {
        LaunchedEffect(Unit) { onComplete(); state.sound(Sfx.Kind.SUCCESS); state.say(Phrases.praise[3]) }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("🧩", fontSize = 100.sp); Text("$right of ${tasks.size} first try!", style = MaterialTheme.typography.displaySmall)
                StarRow(Course.stars(tasks.size - right, tasks.size), size = 56)
                BigButton("Done", emoji = "✔", color = Kid.green, onClick = onExit)
            }
        }
        Confetti(1)
        return
    }
    key(i) { /* Q-12: the header counts like the card ("1 of 3"), not only the puzzles still to do */ OnePuzzle(state, tasks[i], "$title  ${numberFrom + i + 1}/$numberOf", onExit) { first, _ ->
        if (tasks[i].id.startsWith("own:")) {
            val fen = tasks[i].fen
            state.update { q -> q.practiceQueue.removeAll { it.startsWith("$fen|") } }
        }
        if (countedAt != i) { countedAt = i; if (first) right++ }
        // N-03: the puzzle in hand is finished; the NEXT puzzle is a new start and waits behind the explained time-up card. The result screen after the last one is not a new start.
        if (i + 1 < tasks.size) state.tryStart(com.example.data.TimeGate.Kind.LESSON) { i++ } else i++
    } }
}

/**
 * One puzzle. With [thinkSeconds] > 0 the board is locked first ("think first"): the child may only tap candidate
 * moves (drawn as arrows). With [thinkPlies] >= 2 he then enters the start of his plan blind (his move, Black's
 * reply, ...), and only after that sees the real answer. [onDone] gets (first try, milliseconds taken).
 */
@Composable
fun OnePuzzle(state: AppState, t: PuzzleTask, title: String, onExit: () -> Unit, thinkSeconds: Int = 0, thinkPlies: Int = 0,
              header: (@Composable () -> Unit)? = null, onDone: (Boolean, Long) -> Unit) {
    val start = remember(t) { Position.fromFen(t.fen) }
    var pos by remember(t) { mutableStateOf(start) }
    var last by remember(t) { mutableStateOf<Move?>(null) }
    var idx by remember(t) { mutableIntStateOf(0) }
    var ready by remember(t) { mutableStateOf(!t.opponentFirst) }
    var solved by remember(t) { mutableStateOf(false) }
    var recorded by remember(t) { mutableStateOf(false) }
    var confetti by remember { mutableIntStateOf(0) }
    val praiseText = remember(t) { state.praise() }
    val hints = remember(t) { HintState() }
    val scope = rememberCoroutineScope()
    val kidColor = if (t.opponentFirst) 1 - start.turn else start.turn
    val kidPlies = (t.moves.size - (if (t.opponentFirst) 1 else 0))
    val useThink = thinkSeconds > 0 && kidPlies >= 3
    // 0 = think (locked), 1 = enter the line blind, 2 = normal play
    var mode by remember(t) { mutableIntStateOf(if (useThink) 0 else 2) }
    var countdown by remember(t) { mutableIntStateOf(thinkSeconds) }
    val candidates = remember(t) { mutableStateListOf<Move>() }
    val ghost = remember(t) { mutableStateListOf<Move>() }
    var line by remember(t) { mutableStateOf<String?>(null) }
    var startedAt by remember(t) { mutableStateOf(0L) }
    LaunchedEffect(t) {
        if (t.opponentFirst) {
            delay(900); val m = Move.parseUci(t.moves[0]); state.sound(soundFor(pos, m)); pos = pos.play(m); last = m; idx = 1; ready = true
        }
        startedAt = System.currentTimeMillis()
        if (useThink) { state.say(Phrases.thinkFirst); while (countdown > 0) { delay(1000); countdown-- }; line = Phrases.thinkCandidates }
        else state.say(Phrases.puzzleStart)
    }
    // Time on the puzzle counts only while the app is in front and no grown-up card is open, so "in time" never loses to a phone call (G-18).
    var activeMs by remember(t) { mutableLongStateOf(0L) }
    LaunchedEffect(t) { while (true) { delay(250); if (startedAt > 0 && state.foreground && !state.gateOpen && !state.clocksHeld && !solved) activeMs += 250 } }
    val want = t.moves.getOrNull(idx)?.let { Move.parseUci(it) }
    fun firstTry() = PuzzleBook.isFirstTry(hints.misses, maxOf(hints.level, hints.peak))
    fun complete() {
        solved = true; confetti++; state.sound(Sfx.Kind.SUCCESS); state.say(Phrases.puzzleSolved)
        if (!recorded) { recorded = true; val ms = activeMs; state.update { PuzzleBook.record(it, t, firstTry(), ms) } }
    }
    fun matches(p0: Position, m: Move, wantMove: Move, isLast: Boolean) =
        m == wantMove || (m.from == wantMove.from && m.to == wantMove.to && m.promo == wantMove.promo) || (isLast && p0.play(m).isCheckmate())
    fun playReply() {
        ready = false
        scope.launch {
            delay(700); val r = Move.parseUci(t.moves[idx + 1]); state.sound(soundFor(pos, r)); pos = pos.play(r); last = r; idx += 2; ready = true
            if (idx >= t.moves.size) complete()
        }
    }
    // UI-39: a wrong move shakes the board a little and shows a short "✗" chip; sound and voice stay as they were.
    var missTick by remember { mutableIntStateOf(0) }
    var missChip by remember { mutableStateOf(false) }
    val shake = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(missTick) {
        if (missTick > 0) {
            missChip = true
            repeat(3) { shake.animateTo(9f, androidx.compose.animation.core.tween(45)); shake.animateTo(-9f, androidx.compose.animation.core.tween(45)) }
            shake.animateTo(0f, androidx.compose.animation.core.tween(45))
            kotlinx.coroutines.delay(1100); missChip = false
        }
    }
    fun kidMove(m: Move) {
        if (!ready || solved || want == null) return
        val isLast = idx == t.moves.lastIndex
        if (!matches(pos, m, want, isLast)) { hints.miss(state, pos, listOf(want), null); missTick++; return }
        state.sound(soundFor(pos, m)); pos = pos.play(m); last = m; hints.level = 0
        if (isLast || idx + 1 >= t.moves.size) { complete(); return }
        state.say(Phrases.puzzleKeepGoing)
        playReply()
    }
    /** Checks the blind line against the solution, then plays the real moves. */
    fun checkPlan() {
        mode = 2
        var p0 = pos; var i = idx; var allRight = true
        val g = ghost.toList(); ghost.clear()
        scope.launch {
            for ((k, m) in g.withIndex()) {
                val w = Move.parseUci(t.moves.getOrNull(i) ?: break)
                if (k % 2 == 0) {
                    val isLast = i == t.moves.lastIndex
                    if (!matches(p0, m, w, isLast)) { allRight = false; hints.miss(state, p0, listOf(w), null); break }
                    state.sound(soundFor(p0, m)); p0 = p0.play(m); pos = p0; last = m; i++; idx = i
                    if (isLast || i >= t.moves.size) { complete(); break }
                } else {
                    delay(700)
                    state.sound(soundFor(p0, w)); p0 = p0.play(w); pos = p0; last = w; i++; idx = i
                    if (m == w) state.say(Phrases.thinkGoodGuess) else { state.say(Phrases.thinkOtherReply); break }
                    delay(900)
                }
            }
            // after a kid move whose reply was not guessed yet, the reply still has to be played
            if (!solved && idx < t.moves.size && pos.turn != kidColor) {
                delay(700); val r = Move.parseUci(t.moves[idx]); state.sound(soundFor(pos, r)); pos = pos.play(r); last = r; idx++
            }
            if (allRight && g.size >= 2) state.update {
                it.thinkLinesRight++
                if (it.thinkLinesRight % 15 == 0 && it.thinkPlies < 5) it.thinkPlies++
            }
            ready = true
        }
    }
    val ghostPos = remember(t, ghost.size, pos) { ghost.fold(pos) { p0, m -> p0.play(m) } }
    Box(Modifier.fillMaxSize()) {
        BoardLayout(board = { mod ->
            when (mode) {
                0 -> ChessBoard(pos, if (countdown > 0) mod.border(5.dp, Kid.orange, RoundedCornerShape(12.dp)) else mod, flipped = kidColor == 1, lastMove = last, interactive = ready,
                    movable = { s -> val p = pos.at(s); p != 0 && P.color(p) == kidColor },
                    onMove = { m -> if (candidates.none { it == m }) { if (candidates.size >= 3) candidates.removeAt(0); candidates.add(m); state.sound(Sfx.Kind.TAP) } },
                    arrows = candidates.map { BoardArrow(it.from, it.to, BoardColors.arrowCoach) }, showCoordinates = state.progress.showCoordinates)
                1 -> ChessBoard(ghostPos, mod, flipped = kidColor == 1, lastMove = ghost.lastOrNull(), interactive = ghost.size < thinkPlies,
                    movable = { s -> val p = ghostPos.at(s); p != 0 && P.color(p) == ghostPos.turn },
                    onMove = { m -> ghost.add(m); state.sound(Sfx.Kind.TAP); line = if (ghost.size % 2 == 1 && ghost.size < thinkPlies) Phrases.thinkGuessReply else null },
                    showCoordinates = state.progress.showCoordinates, animate = false)
                else -> ChessBoard(pos, mod.offset { androidx.compose.ui.unit.IntOffset(shake.value.dp.roundToPx(), 0) }, flipped = kidColor == 1, lastMove = last, interactive = ready && !solved,
                    movable = { s -> val p = pos.at(s); p != 0 && P.color(p) == kidColor && pos.turn == kidColor },
                    onMove = { kidMove(it) }, highlights = want?.let { hints.highlights(listOf(it)) } ?: emptySet(), arrows = want?.let { hints.arrows(listOf(it)) } ?: emptyList(),
                    showCoordinates = state.progress.showCoordinates)
            }
        }, panel = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                SoftButton("Leave", icon = KidIcons.home, onClick = onExit)
            }
            header?.invoke()
            val side = if (kidColor == 0) "⚪ White" else "⚫ Black"
            val mateN = (kidPlies + 1) / 2
            CoachBubble(when {
                solved -> Phrases.puzzleSolved
                mode == 0 && countdown > 0 -> "🤔 ${Phrases.thinkFirst}"
                mode == 0 -> line ?: Phrases.thinkCandidates
                mode == 1 -> line ?: Phrases.thinkEnterLine
                t.mateFinish && t.theme != "coach" -> "$side to move. Checkmate in $mateN!"
                t.theme == "from-your-games" -> "$side to move. This position is from your game. Only the better move solves it."
                else -> "$side to move. Find the best move!"
            }, state)
            Box(Modifier.fillMaxWidth().heightIn(min = 60.dp), contentAlignment = Alignment.Center) {
                PraiseBanner(if (solved) praiseText else null)
                if (missChip && !solved) Pill("✗ Not that one. Try again!", Kid.pink, selected = true)
            }
            when {
                mode == 0 -> {
                    if (countdown > 0) Text("✋ Hands off! Look at the board: $countdown", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Kid.orange)
                    else BigButton("I have a plan!", emoji = "💡", color = Kid.primary, modifier = Modifier.fillMaxWidth()) {
                        candidates.clear(); if (thinkPlies >= 2) { mode = 1; line = Phrases.thinkEnterLine; state.say(Phrases.thinkEnterLine) } else mode = 2
                    }
                }
                mode == 1 -> {
                    Text("Your plan: ${ghost.size} / $thinkPlies moves", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SoftButton("Start over", emoji = "🔄") { ghost.clear(); line = Phrases.thinkEnterLine }
                        if (ghost.isNotEmpty()) BigButton("Check my plan", emoji = "✔", color = Kid.green) { checkPlan() }
                    }
                }
                !solved -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftButton("Hint", emoji = "💡") { want?.let { hints.next(state, pos, listOf(it), null) } }
                    SoftButton("Show me", emoji = "👀") { hints.level = 3; hints.peak = 3; hints.misses++; state.say(Phrases.showMove) }
                }
                else -> BigButton("Next puzzle", emoji = "▶", color = Kid.green, modifier = Modifier.fillMaxWidth()) { onDone(firstTry(), activeMs) }
            }
        })
        Confetti(confetti)
    }
}

/** A Today row: tinted icon, title and a short line, and a round-ended "Go" button. */
@Composable
private fun ActionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, accent: Color, title: String, line: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().softShadow(8.dp).clip(Kid.radius).background(Kid.card).pressable(onClick = onClick)
        .semantics(mergeDescendants = true) { role = Role.Button }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(60.dp).background(accent.copy(alpha = if (Kid.dark) 0.22f else 0.12f), RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) { KIcon(icon, accent, 32.dp) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 23.sp, color = Kid.ink)
            Text(line, fontFamily = Nunito, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Kid.ink)
        }
        Row(Modifier.height(56.dp).background(if (enabled) accent else accent.copy(alpha = 0.16f), RoundedCornerShape(50)).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            KIcon(KidIcons.playArrow, if (enabled) Color.White else accent, 24.dp); Spacer(Modifier.width(6.dp))
            Text("Go", fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, color = if (enabled) Color.White else accent)
        }
    }
}

/** A Brain game card: icon, name, a short line, read-aloud, and a full-width Play button. */
@Composable
private fun BrainCard(state: AppState, modifier: Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, line: String, spoken: String, onPlay: () -> Unit) {
    val accent = TabColors.PUZZLES.color
    Column(modifier.softShadow(10.dp).clip(Kid.radius).background(Kid.card).padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(84.dp).background(TabColors.PUZZLES.tintColor, RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) { KIcon(icon, accent, 46.dp) }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 25.sp, color = Kid.ink)
                Text(line, fontFamily = Nunito, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Kid.ink)
            }
            RoundIconButton(KidIcons.volumeUp, "Read aloud", tint = accent, bg = TabColors.PUZZLES.tintColor, size = 52.dp) { state.sayRequested(spoken) }
        }
        BigButton("Play", icon = KidIcons.playArrow, color = accent, height = 64.dp, modifier = Modifier.fillMaxWidth(), onClick = onPlay)
    }
}

/** Ring that fills with the share solved, with the percent in the middle. */
@Composable
private fun ProgressRing(frac: Float, accent: Color) {
    Box(Modifier.size(58.dp).drawBehind {
        val w = 6.dp.toPx(); val r = androidx.compose.ui.geometry.Size(size.width - w, size.height - w); val o = androidx.compose.ui.geometry.Offset(w / 2, w / 2)
        drawArc(accent.copy(alpha = 0.16f), 0f, 360f, false, o, r, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
        if (frac > 0f) drawArc(accent, -90f, 360f * frac, false, o, r, style = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    }, contentAlignment = Alignment.Center) {
        if (frac >= 1f) KIcon(KidIcons.check, accent, 28.dp)
        else Text("${(frac * 100).toInt()}%", fontFamily = Nunito, fontWeight = FontWeight.Black, fontSize = 18.sp, color = accent)
    }
}
