package com.example.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.audio.Phrases
import com.example.audio.Sfx
import com.example.audio.Voice
import com.example.data.ContentRepo
import com.example.data.Course
import com.example.data.KeyValue
import com.example.data.Progress
import com.example.engine.EngineService
import java.io.File

class PrefsKeyValue(context: Context) : KeyValue {
    private val sp = context.getSharedPreferences("chess_sparks", Context.MODE_PRIVATE)
    override fun get(key: String): String? = sp.getString(key, null)
    override fun put(key: String, value: String) { sp.edit().putString(key, value).apply() }
    /** For a restore, a grant, or a checkpoint just before leaving the screen. Not used on every tick. */
    fun putNow(key: String, value: String) { sp.edit().putString(key, value).commit() }
}

/** App-wide state holder (single activity). Compose readers observe [version] to refresh after progress changes. */
class AppState(val context: Context, val content: ContentRepo, private val kv: KeyValue, val engines: EngineService, val voice: Voice?, val sfx: Sfx?) {
    val course = Course(content)
    val progress: Progress = com.example.data.SaveStore.load(kv)
    /** Direct access for safety copies (Reset / Restore keep a copy first). */
    val store: KeyValue get() = kv
    var version by mutableIntStateOf(0); private set
    var newTrophies by mutableStateOf<List<Trophy>>(emptyList())
    /** Set by screens that should not count towards the child's time (the Parents area). */
    var timerPaused = false

    init {
        Kid.dark = kv.get("dark_mode") == "1"
        GateLock.attach(kv)
        BoardColors.themeIndex = progress.boardTheme
        progress.rollDay(Course.epochDay())
        PuzzleUnlocks.migrate(course, progress)
        if (!content.deferHeavy) runCatching { PuzzleBook.ensureDaily(this) }   // at a real start this waits for the background preload (N-10)
        voice?.enabled = progress.voiceOn
        var lastVoiceNotice = 0L
        voice?.onProblem = {   // G-21: the child is told, once in a while, instead of the voice just going quiet
            val n = System.currentTimeMillis()
            if (progress.voiceOn && n - lastVoiceNotice > 600_000L) { lastVoiceNotice = n; toast = "The voice is not working on this device right now. The words are on the screen." }
        }
        sfx?.enabled = progress.soundOn
    }

    fun update(block: (Progress) -> Unit) {
        block(progress)
        val earned = Trophies.check(this)
        if (earned.isNotEmpty()) { newTrophies = newTrophies + earned; say(Phrases.newTrophy) }
        save(); version++
    }
    fun refresh() { version++ }
    /** Rolls the day and makes sure today's daily puzzles exist, then tells every screen that reads them (A-03). */
    fun ensureToday() {
        val before = progress.dailyDay; val idsBefore = progress.dailyIds.toList()
        progress.rollDay(Course.epochDay())
        PuzzleBook.ensureDaily(this)
        if (progress.dailyDay != before || progress.dailyIds != idsBefore) { save(); version++ }
    }
    fun save() = kv.put("progress", progress.toJson())
    /** Waits for the disk write. Used before navigation that must not lose a grant or an open game. */
    fun saveCritical() {
        val json = progress.toJson()
        val prefs = kv
        if (prefs is PrefsKeyValue) prefs.putNow("progress", json) else prefs.put("progress", json)
    }
    /** Which bucket the next tick belongs to. Null pauses the count. "class", "play", or "other". */
    var usageBucket: String? = "other"
    /** Grown-up play is uncounted and expires after an hour (N-04). */
    private var adultFlag by mutableStateOf(false)
    /** Observable, so the time pill says "Grown-up game" the moment it is true (D-05). */
    var adultPlay: Boolean
        get() = adultFlag
        set(v) { if (v && !adultFlag) adultSince = android.os.SystemClock.elapsedRealtime(); adultFlag = v }
    private var adultSince = 0L
    fun expireAdultIfOld() { if (adultPlay && android.os.SystemClock.elapsedRealtime() - adultSince > 60 * 60_000L) adultPlay = false }
    var clocksHeld by mutableStateOf(false)
    /** True while a modal question sits over a game; the tabs are then hidden from screen readers too (D-08). */
    var modalOpen by mutableStateOf(false)
    /** Which kind of game is open and unfinished right now ("ai" or "2p"), so Grown-ups can hand back to it (D-04). */
    var activeGame: String? = null
    /** Set when Grown-ups was opened from inside a game: Play shows that game again when the grown-up comes back. */
    var returnToGame: String? = null
    /** Which screen instance owns [activeGame]: a screen that is torn down late must not clear its successor's claim (R-01). */
    private var gameOwner: Any? = null
    fun claimGame(owner: Any, kind: String?, hideTabsToo: Boolean = false) {
        gameOwner = owner; activeGame = kind; backOwned = true; if (hideTabsToo) hideTabs = true
    }
    fun releaseGame(owner: Any, hideTabsToo: Boolean = false) {
        if (gameOwner !== owner) return   // a newer screen has taken over
        gameOwner = null; activeGame = null; backOwned = false; if (hideTabsToo) hideTabs = false
    }
    /** True while a grown-up check or the time-up card is on screen: the child's clocks wait (T-21). */
    val gateOpen get() = startRequest != null || checkRequest != null
    var hideTabs by mutableStateOf(false)
    var lastEndWhy: String? = null
    /** Short result title when the game ended off the board: "Time ran out" or "You gave up". Null when the board decided it. */
    var lastEndTitle: String? = null

    /** First-launch tour flag. Its own key in the same prefs file, so it never touches (or resets) progress. */
    var tourSeen: Boolean
        get() = kv.get(Tour.SEEN_KEY) == "1"
        set(v) { kv.put(Tour.SEEN_KEY, if (v) "1" else "0") }

    /** v3: the 4-step kid tour (Home, Learn, Puzzles, Help), shown once on Home. Own key; never touches progress. */
    var kidTourSeen: Boolean
        get() = kv.get(KID_TOUR_KEY) == "1"
        set(v) { kv.put(KID_TOUR_KEY, if (v) "1" else "0") }
    /** v3: Masters how-to cards seen. */
    var mastersHowToSeen: Boolean
        get() = kv.get("masters_howto_seen") == "1"
        set(v) { kv.put("masters_howto_seen", if (v) "1" else "0") }
    /** v3: dark colours (Parents switch). Its own key, outside the Progress save. */
    var darkMode: Boolean
        get() = kv.get("dark_mode") == "1"
        set(v) { kv.put("dark_mode", if (v) "1" else "0"); Kid.dark = v }

    /**
     * Audio gate (v2.3). Nothing may play until the person has touched the screen at least once this launch
     * ([audioUnlocked], set by MainActivity on the first touch), and nothing plays while the tour is open,
     * except an explicit tap on the tour's own Read aloud ([sayRequested]). Every request is logged under "LGAudio".
     */
    var audioUnlocked = false
    var tourOpen = false
        set(v) { field = v; if (v) voice?.stop() }

    private fun allowed(kind: String, what: String, explicit: Boolean = false): Boolean {
        val ok = audioUnlocked && (explicit || !tourOpen)
        runCatching { android.util.Log.i("LGAudio", "${if (ok) "PLAY" else "BLOCKED"} $kind: ${what.take(70)}") }
        return ok
    }
    fun say(text: String) { if (allowed("voice", text)) voice?.say(text) }
    /** Speech the user explicitly asked for with a button (still needs the first touch, ignores the tour block). */
    fun sayRequested(text: String) { if (allowed("voice", text, explicit = true)) voice?.say(text, force = true) }
    /** Device text-to-speech only (no recorded clip). Used for new commentary lines. */
    fun sayDevice(text: String) { if (allowed("voice", text)) voice?.sayDevice(text) }
    fun stopVoice() { voice?.stop() }
    /** A screen that handles Back itself (a game) sets this, so the app shell does not also act on Back. */
    var backOwned by mutableStateOf(false)
    fun sound(k: Sfx.Kind) { if (allowed("sfx", k.name)) sfx?.play(k) }
    fun praise(): String = Phrases.praise.random()

    /** True while the app is on screen. Time and game clocks stop when it is not (T-25, G-31). */
    var foreground by mutableStateOf(true)
    /** Goes up once per counted second so the time pill and Home refresh without touching the save. */
    var clockTick by mutableIntStateOf(0); private set
    /** Set by the app shell: opens the Grown-ups area (already checked). */
    var openParentsHook: (() -> Unit)? = null

    /** A new game, lesson or puzzle that the clock is holding back, waiting for a grown-up (null when nothing waits). */
    var startRequest by mutableStateOf<StartRequest?>(null)
    /** Asks for the grown-up check, then runs the action. Used by Grown-ups, adult resume and the time-up card. */
    var checkRequest by mutableStateOf<CheckRequest?>(null)
    /** A short message shown for a few seconds at the bottom of the screen (confirmations, "added 10 minutes"). */
    var toast by mutableStateOf<String?>(null)

    /**
     * The single door for every NEW game, lesson, puzzle or session. Allowed: [go] runs. Held back: the time-up card shows
     * (picture, voice, next step) and [go] waits for a grown-up. Never a silent tap, never a blocked game in progress.
     */
    fun tryStart(kind: com.example.data.TimeGate.Kind, go: () -> Unit): Boolean {
        expireAdultIfOld()
        val block = com.example.data.TimeGate.blockFor(progress, kind, adultPlay)
        if (block == null) { go(); return true }
        startRequest = StartRequest(kind, block, go)
        sayRequested(if (block.gameCount) Phrases.gameCountDone else Phrases.timeUpNew)
        return false
    }
    fun requireGrownUp(why: String, onPass: () -> Unit) { checkRequest = CheckRequest(why, onPass) }
    fun showToast(text: String) { toast = text }
    /** A message on screen AND spoken, for anything that would otherwise be a silent dead end. */
    fun notice(text: String) { toast = text; say(text) }

    /** One tick per second of child-facing screen time. Time is always counted (past the limit it is overtime); it never blocks. */
    fun tick(): Pause? {
        if (timerPaused || !foreground || gateOpen) return null
        val p = progress
        val dayBefore = p.today
        p.rollDay(Course.epochDay())
        if (p.today != dayBefore) { runCatching { PuzzleBook.ensureDaily(this) }; save(); version++ }
        if (adultPlay) return null
        if (p.secondsToday < p.breakUntilSecond) return null
        val before = p.dailyLimitSeconds - p.secondsToday
        clockTick++
        p.secondsToday++
        // A day counts for the streak only after real use: a minute of screen time, or an answered puzzle or finished lesson (A-16).
        if (p.secondsToday >= 60 || (p.attemptsByDay[p.today] ?: 0) > 0 || p.lessonsToday > 0) p.activeDays.add(p.today)
        p.minutesByDay[p.today] = p.secondsToday / 60
        if (p.usageSplit) when (usageBucket) {
            "class" -> p.classSecondsToday++
            "play" -> p.playSecondsToday++
            "other" -> p.otherSecondsToday++
        }
        if (p.overtimeSeconds > 0) {
            p.overtimeByDay[p.today] = p.overtimeSeconds
            while (p.overtimeByDay.size > 14) p.overtimeByDay.remove(p.overtimeByDay.keys.first())
        }
        if (p.secondsToday % 15 == 0) save()
        // The clock crossing a line changes what Home and the pill show, so refresh readers once.
        if (before == 121 || before == 1) { save(); version++ }
        if (before == 120) { notice(Phrases.twoMinutesLeft) }
        if (p.pace.blocks > 1 && p.secondsToday % p.blockSeconds == 0) { save(); version++; return Pause.WIGGLE }
        return null
    }

    companion object {
        const val KID_TOUR_KEY = "kid_tour_seen"
        fun create(context: Context): AppState {
            val content = ContentRepo { path -> context.assets.open(path).bufferedReader().use { it.readText() } }.also { it.deferHeavy = true }
            val kv = PrefsKeyValue(context)
            val progress = Progress.fromJson(kv.get("progress"))
            val sf = File(context.applicationInfo.nativeLibraryDir, "libstockfish.so")
            val st = AppState(context, content, kv, EngineService(sf.takeIf { it.exists() }), Voice(context, progress.voiceOn), Sfx(context, progress.soundOn))
            // Master library is read on a background thread, never on the main thread (QA Q-25); screens refresh when it is ready.
            content.preloadAll { android.os.Handler(android.os.Looper.getMainLooper()).post { runCatching { st.ensureToday() }; st.refresh() } }
            return st
        }
    }
}

enum class Pause { WIGGLE, REST }

/** A new start the clock is holding back. [go] runs once a grown-up adds time (or a grant is armed). */
class StartRequest(val kind: com.example.data.TimeGate.Kind, val block: com.example.data.TimeGate.Block, val go: () -> Unit)
/** A request for the grown-up check. [why] is one kid-sized line shown on the check. */
class CheckRequest(val why: String, val onPass: () -> Unit)
