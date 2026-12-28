package app.phoneagent.agent

import android.content.Context
import android.os.SystemClock
import android.util.Log
import app.phoneagent.a11y.AgentAccessibilityService
import app.phoneagent.a11y.ScreenActions
import app.phoneagent.data.SettingsStore
import kotlinx.coroutines.delay

data class TaskResult(
    val status: String,
    val message: String,
    val screen: String?,
    val screenshot: ByteArray?,
    val captureLater: Boolean = false,
)

class TaskExecutor(
    private val context: Context,
    private val settings: SettingsStore,
    private val stopped: () -> Boolean,
    private val paused: () -> Boolean,
    private val confirm: suspend (headline: String, body: String) -> Boolean,
    private val onWaiting: suspend (String) -> Unit,
    private val onSpeak: (String) -> Unit,
    private val onGuideTarget: (String) -> Unit,
    private val redirecting: () -> Boolean,
    private val onFirstAction: () -> Unit = {},
) {
    private val timing = TimingLog()
    private var acted = false

    private var sessionActions: ScreenActions? = null
    private val sessionNotes = ArrayList<String>()

    suspend fun run(steps: List<Step>): TaskResult {
        if (steps.isEmpty()) return TaskResult("error", "Nothing to do.", null, null)
        prepare()?.let { return it }
        for (step in steps) {
            val outcome = perform(step) ?: continue
            return timed(outcome)
        }
        return finish()
    }

    /** Binds the accessibility service for a streamed run. A non-null result means it cannot start. */
    fun prepare(): TaskResult? {
        val service = AgentAccessibilityService.instance
            ?: return TaskResult(
                "error",
                "The accessibility service is off. Open Setup and turn on Tailspin.",
                null,
                null,
            )
        sessionActions = ScreenActions(service, { stopped() || paused() })
        sessionNotes.clear()
        return null
    }

    /** Runs one command. Null means the task should continue with the next line. */
    suspend fun perform(step: Step): TaskResult? {
        val actions = sessionActions
            ?: return TaskResult("error", "The accessibility service is off. Open Setup and turn on Tailspin.", null, null)
        if (haltedNow()) return halted()
        return runStep(step, actions, sessionNotes)
    }

    suspend fun finish(): TaskResult {
        val actions = sessionActions
            ?: return TaskResult("error", "The accessibility service is off. Open Setup and turn on Tailspin.", null, null)
        if (haltedNow()) return timed(halted())
        return timed(finishOk(actions, sessionNotes))
    }

    fun withTiming(result: TaskResult): TaskResult = timed(result)

    fun recentNotes(): List<String> = sessionNotes.toList()

    private suspend fun runStep(step: Step, actions: ScreenActions, notes: MutableList<String>): TaskResult? {
        return when (step.op) {
            "open" -> open(step, actions, notes)
            "tap" -> tap(step, actions, notes)
            "type" -> type(step, actions, notes)
            "scroll" -> if (step.direction == "left" || step.direction == "right") {
                swipe(step, actions, notes)
            } else {
                scroll(step, actions, notes)
            }
            "swipe" -> swipe(step, actions, notes)
            "undo" -> undo(actions, notes)
            "media" -> media(step, actions, notes)
            "erase" -> erase(actions, notes)
            "mark" -> style(step, actions, notes)
            "back" -> systemBack(actions, notes)
            "home" -> systemHome(actions, notes)
            "feature" -> feature(step, actions, notes)
            "guide" -> guide(step, actions, notes)
            "clear" -> {
                actions.clearGuide()
                say(notes, "Cleared the pointer and notes.")
                null
            }
            "describe" -> describe(actions, notes)
            "screenshot" -> screenshot(actions, notes)
            "train" -> bookTrain(step, actions, notes)
            "stop" -> TaskResult("stopped", "Stopped.", null, null)
            "wait" -> {
                val ms = (step.ms ?: 500L).coerceIn(0L, 10_000L)
                val start = now()
                val ok = pause(ms)
                record("wait", 0, 0, 0, now() - start)
                if (!ok) return halted()
                null
            }
            else -> TaskResult("error", "Unknown step \"${step.op}\".", null, null)
        }
    }

    /** Back and home run immediately. They do not read the tree and they do not call out. */
    private suspend fun global(
        op: String,
        notes: MutableList<String>,
        act: () -> Boolean,
        note: String,
        error: String,
    ): TaskResult? {
        if (haltedNow()) return halted()
        markAct()
        val actStart = now()
        val ok = act()
        val actMs = now() - actStart
        val settleStart = now()
        if (ok) settle()
        record(op, 0, 0, actMs, now() - settleStart)
        if (!ok) return TaskResult("error", error, null, null)
        say(notes, note)
        return null
    }

    private suspend fun systemBack(actions: ScreenActions, notes: MutableList<String>): TaskResult? {
        val front = actions.front()
        val decision = PhoneFeatures.backDecision(front.packageName, settings.allowed, settings.phoneFeatures)
        if (decision is AllowlistPolicy.Decision.Refuse) return TaskResult("refused", decision.message, null, null)
        return global("back", notes, { actions.back() }, "Went back.", "Could not go back.")
    }

    private suspend fun systemHome(actions: ScreenActions, notes: MutableList<String>): TaskResult? {
        val decision = PhoneFeatures.featureDecision("home", settings.phoneFeatures)
        if (decision is AllowlistPolicy.Decision.Refuse) return TaskResult("refused", decision.message, null, null)
        return global("home", notes, { actions.home() }, "Went home.", "Could not go home.")
    }

    private suspend fun feature(step: Step, actions: ScreenActions, notes: MutableList<String>): TaskResult? {
        val id = step.feature?.trim().orEmpty()
        if (id.isEmpty()) return TaskResult("error", "A phone feature step needs a feature name.", null, null)
        val front = actions.front()
        val decision = if (id == "back") {
            PhoneFeatures.backDecision(front.packageName, settings.allowed, settings.phoneFeatures)
        } else {
            PhoneFeatures.featureDecision(id, settings.phoneFeatures)
        }
        if (decision is AllowlistPolicy.Decision.Refuse) return TaskResult("refused", decision.message, null, null)
        if (haltedNow()) return halted()
        val actStart = now()
        val message = when (id) {
            "shade" -> if (actions.notifications()) "Opened notifications." else "Could not open notifications."
            "quick_settings" -> if (actions.quickSettings()) "Opened quick settings." else "Could not open quick settings."
            "recents" -> if (actions.recents()) "Opened recent apps." else "Could not open recent apps."
            "home" -> if (actions.home()) "Went home." else "Could not go home."
            "back" -> if (actions.back()) "Went back." else "Could not go back."
            else -> PhoneController(context).run(id, step.direction)
        }
        val failed = message.startsWith("Could not")
        record("feature", 0, 0, now() - actStart, 0)
        if (failed) return TaskResult("error", message, null, null)
        say(notes, message)
        return null
    }

    private suspend fun guide(step: Step, actions: ScreenActions, notes: MutableList<String>): TaskResult? {
        val text = step.text?.trim().orEmpty()
        if (step.direction == "note") {
            if (text.isEmpty()) return TaskResult("error", "A note needs some words.", null, null)
            actions.showNote(text)
            say(notes, "Left a note on the screen.")
            return null
        }
        if (text.isEmpty()) return TaskResult("error", "Say what to point at.", null, null)
        val front = actions.front()
        val gate = AllowlistPolicy.readDecision(
            front.packageName,
            front.label,
            settings.allowed,
            Apps.launchers(context.packageManager),
        )
        if (gate is AllowlistPolicy.Decision.Refuse) return TaskResult("refused", gate.message, null, null)
        markAct()
        val found = actions.find(text, exactOnly = false)
        if (found == null) {
            return TaskResult("error", "I can't see \"$text\" on this screen.", describeIfAllowed(actions), null)
        }
        val circle = step.direction == "circle"
        actions.showGuide(found.node.bounds.centerX, found.node.bounds.centerY, found.label, circle)
        onGuideTarget(found.label)
        say(notes, if (circle) "Circled ${found.label}." else "Pointed at ${found.label}. Nothing was tapped.")
        return null
    }

    private suspend fun findTwice(actions: ScreenActions, query: String, exact: Boolean): ScreenActions.Found? {
        actions.find(query, exactOnly = exact)?.let { return it }
        delay(150)
        return actions.find(query, exactOnly = exact)
    }

    private suspend fun swipe(step: Step, actions: ScreenActions, notes: MutableList<String>): TaskResult? {
        val direction = step.direction?.lowercase().orEmpty()
        if (direction !in setOf("left", "right", "up", "down")) {
            return TaskResult("error", "Swipe needs left, right, up, or down.", null, null)
        }
        val front = actions.front()
        val gate = gateAct(front, null)
        if (gate is AllowlistPolicy.Decision.Refuse) return TaskResult("refused", gate.message, null, null)
        if (haltedNow()) return halted()
        markAct()
        val ok = actions.swipe(direction)
        if (!ok) return TaskResult("error", "Could not swipe $direction.", null, null)
        say(notes, "Swiped $direction.")
        return null
    }

    private suspend fun undo(actions: ScreenActions, notes: MutableList<String>): TaskResult? {
        val front = actions.front()
        val gate = gateAct(front, "Undo")
        if (gate is AllowlistPolicy.Decision.Refuse) return TaskResult("refused", gate.message, null, null)
        val found = findTwice(actions, "Undo", exact = false)
            ?: return TaskResult(
                "error",
                "This screen is not offering undo. Tailspin looked again and will not guess.",
                describeIfAllowed(actions),
                null,
            )
        if (haltedNow()) return halted()
        val tapped = actions.performTap(found)
        if (!tapped) return TaskResult("error", "Could not tap Undo.", null, null)
        say(notes, "Tapped Undo.")
        return null
    }

    private suspend fun media(step: Step, actions: ScreenActions, notes: MutableList<String>): TaskResult? {
        val front = actions.front()
        val gate = gateAct(front, null)
        if (gate is AllowlistPolicy.Decision.Refuse) return TaskResult("refused", gate.message, null, null)
        val labels = when (step.direction) {
            "play" -> listOf("Play", "Play video")
            "pause" -> listOf("Pause", "Pause video")
            "seek_forward" -> listOf("Seek forward", "Fast forward", "Skip forward")
            "seek_back" -> listOf("Seek back", "Rewind", "Skip back")
            else -> return TaskResult("error", "Say play, pause, seek forward, or seek back.", null, null)
        }
        for (label in labels) {
            val found = findTwice(actions, label, exact = false) ?: continue
            if (haltedNow()) return halted()
            if (SensitiveAction.requiresConfirmation(found.label)) {
                return TaskResult("refused", "That media control looks like a send, delete, or pay. It was not tapped.", null, null)
            }
            val tapped = actions.performTap(found)
            if (tapped) {
                say(notes, "Tapped \"${found.label}\" in ${front.label}.")
                return null
            }
        }
        return TaskResult(
            "error",
            "That media control is not on this allowed app. Tailspin does not use the system media buttons, because those can change an app you did not allow.",
            describeIfAllowed(actions),
            null,
        )
    }

    private fun erase(actions: ScreenActions, notes: MutableList<String>): TaskResult? {
        if (!actions.eraseLastMark()) {
            return TaskResult("error", "There is no mark to erase.", null, null)
        }
        say(notes, "Erased the last mark. The app underneath was not changed.")
        return null
    }

    private fun style(step: Step, actions: ScreenActions, notes: MutableList<String>): TaskResult? {
        return when (step.direction) {
            "enlarge" -> {
                actions.enlargeMarks()
                say(notes, "Enlarged the marks. The app underneath was not changed.")
                null
            }
            "color" -> {
                val name = step.text?.lowercase().orEmpty()
                if (!actions.recolorMarks(name)) {
                    return TaskResult("error", "Use red, green, blue, yellow, black, or white.", null, null)
                }
                say(notes, "Recoloured the marks $name. The app underneath was not changed.")
                null
            }
            else -> TaskResult("error", "That mark change is not available.", null, null)
        }
    }

    private suspend fun open(step: Step, actions: ScreenActions, notes: MutableList<String>): TaskResult? {
        val query = step.app?.trim().orEmpty()
        if (query.isEmpty()) return TaskResult("error", "Open needs an app name.", null, null)
        val decideStart = now()
        val apps = Apps.launchable(context.packageManager)
        val app = Apps.resolve(query, apps)
        if (app == null) {
            record("open", 0, now() - decideStart, 0, 0)
            return TaskResult("error", "No installed app is named \"$query\".", null, null)
        }
        val decision = AllowlistPolicy.openDecision(app.packageName, app.label, settings.allowed)
        val decideMs = now() - decideStart
        if (decision is AllowlistPolicy.Decision.Refuse) {
            record("open", 0, decideMs, 0, 0)
            return TaskResult("refused", decision.message, null, null)
        }
        if (haltedNow()) return halted()
        markAct()
        val actStart = now()
        val launched = actions.launch(app.packageName)
        val actMs = now() - actStart
        val settleStart = now()
        val arrived = launched && actions.waitForPackage(app.packageName, 20_000)
        record("open", 0, decideMs, actMs, now() - settleStart)
        if (!launched) return TaskResult("error", "Could not open ${app.label}.", null, null)
        if (!arrived) {
            if (haltedNow()) return halted()
            return TaskResult("error", "Opened ${app.label}, but it did not come to the front.", null, null)
        }
        say(notes, "Opened ${app.label}.")
        return null
    }

    private suspend fun tap(step: Step, actions: ScreenActions, notes: MutableList<String>): TaskResult? {
        val query = step.text?.trim().orEmpty()
        if (query.isEmpty()) return TaskResult("error", "Tap needs the text on the control.", null, null)
        val observeStart = now()
        val front = actions.front()
        val exact = front.packageName != null && front.packageName in Apps.launchers(context.packageManager)
        val decideStart = now()
        val gate = gateAct(front, query)
        val decideMs = now() - decideStart
        if (gate is AllowlistPolicy.Decision.Refuse) {
            record("tap", now() - observeStart, decideMs, 0, 0)
            return TaskResult("refused", gate.message, null, null)
        }
        val found = findTwice(actions, query, exact)
        val observeMs = now() - observeStart
        if (found == null) {
            record("tap", observeMs, decideMs, 0, 0)
            return TaskResult(
                "error",
                "Could not find \"$query\" on this screen. Tailspin looked again.",
                describeIfAllowed(actions),
                null,
            )
        }
        val sensitive = SensitiveAction.requiresConfirmation(found.label) || SensitiveAction.requiresConfirmation(query)
        var confirmMs = 0L
        val target = if (sensitive) {
            val where = front.label
            val waiting = "Waiting for you to confirm a tap on \"${found.label}\" in $where."
            onWaiting(waiting)
            val confirmStart = now()
            val allowed = confirm("Waiting for you", AllowlistPolicy.confirmBody(found.label, where))
            confirmMs = now() - confirmStart
            if (haltedNow()) {
                record("tap", observeMs, decideMs, 0, 0, confirmMs)
                return halted()
            }
            if (!allowed) {
                record("tap", observeMs, decideMs, 0, 0, confirmMs)
                return TaskResult(
                    "cancelled",
                    "You cancelled the tap on \"${found.label}\" in $where. Nothing was tapped.",
                    null,
                    null,
                )
            }
            val returnTo = front.packageName
            if (returnTo != null) actions.waitForPackage(returnTo, 12_000)
            val again = actions.front()
            val againGate = gateAct(again, query)
            if (againGate is AllowlistPolicy.Decision.Refuse) {
                record("tap", observeMs, decideMs, 0, 0, confirmMs)
                return TaskResult("refused", againGate.message, null, null)
            }
            actions.find(query, exactOnly = exact) ?: run {
                record("tap", observeMs, decideMs, 0, 0, confirmMs)
                return TaskResult("error", "The screen changed and \"$query\" is gone. Nothing was tapped.", null, null)
            }
        } else {
            found
        }
        if (haltedNow()) return halted()
        markAct()
        val actStart = now()
        val tapped = actions.performTap(target)
        val actMs = now() - actStart
        val settleStart = now()
        if (tapped) settle()
        record("tap", observeMs, decideMs, actMs, now() - settleStart, confirmMs)
        if (!tapped) {
            return TaskResult("error", "Could not tap \"${target.label}\".", describeIfAllowed(actions), null)
        }
        say(notes, "Tapped \"${target.label}\".")
        return null
    }

    private suspend fun type(step: Step, actions: ScreenActions, notes: MutableList<String>): TaskResult? {
        val text = step.text ?: return TaskResult("error", "Type needs the text to write.", null, null)
        val observeStart = now()
        val front = actions.front()
        val field = actions.credentialTarget()
        val observeMs = now() - observeStart
        val decideStart = now()
        val gate = gateAct(front, tapText = null)
        val credential = field.password || SensitiveAction.isCredentialPrompt(field.label)
        val decideMs = now() - decideStart
        if (gate is AllowlistPolicy.Decision.Refuse) {
            record("type", observeMs, decideMs, 0, 0)
            return TaskResult("refused", gate.message, null, null)
        }
        var confirmMs = 0L
        if (credential) {
            val waiting = "Waiting for you to confirm typing into a password or code field in ${front.label}."
            onWaiting(waiting)
            val confirmStart = now()
            val allowed = confirm("Waiting for you", AllowlistPolicy.confirmTypeBody(front.label))
            confirmMs = now() - confirmStart
            if (haltedNow()) {
                record("type", observeMs, decideMs, 0, 0, confirmMs)
                return halted()
            }
            if (!allowed) {
                record("type", observeMs, decideMs, 0, 0, confirmMs)
                return TaskResult(
                    "cancelled",
                    "You cancelled typing into a password or code field in ${front.label}. Nothing was typed.",
                    null,
                    null,
                )
            }
            val returnTo = front.packageName
            if (returnTo != null) actions.waitForPackage(returnTo, 12_000)
            if (haltedNow()) {
                record("type", observeMs, decideMs, 0, 0, confirmMs)
                return halted()
            }
            val again = actions.front()
            val againGate = gateAct(again, null)
            if (againGate is AllowlistPolicy.Decision.Refuse) {
                record("type", observeMs, decideMs, 0, 0, confirmMs)
                return TaskResult("refused", againGate.message, null, null)
            }
        }
        if (haltedNow()) return halted()
        markAct()
        val actStart = now()
        val typed = actions.typeText(text, allowCredential = credential)
        val actMs = now() - actStart
        val settleStart = now()
        if (typed.startsWith("Typed")) settle()
        record("type", observeMs, decideMs, actMs, now() - settleStart, confirmMs)
        if (typed.startsWith("Typed")) {
            say(notes, typed)
            return null
        }
        return TaskResult("error", typed, describeIfAllowed(actions), null)
    }

    private suspend fun scroll(step: Step, actions: ScreenActions, notes: MutableList<String>): TaskResult? {
        val direction = step.direction?.lowercase() ?: "down"
        if (direction != "up" && direction != "down") {
            return TaskResult("error", "Scroll needs up or down.", null, null)
        }
        val observeStart = now()
        val front = actions.front()
        val observeMs = now() - observeStart
        val decideStart = now()
        val gate = gateAct(front, tapText = null)
        val decideMs = now() - decideStart
        if (gate is AllowlistPolicy.Decision.Refuse) {
            record("scroll", observeMs, decideMs, 0, 0)
            return TaskResult("refused", gate.message, null, null)
        }
        if (haltedNow()) return halted()
        markAct()
        val actStart = now()
        val ok = actions.scroll(direction)
        val actMs = now() - actStart
        val settleStart = now()
        if (ok) settle()
        record("scroll", observeMs, decideMs, actMs, now() - settleStart)
        if (!ok) return TaskResult("error", "Could not scroll $direction.", null, null)
        say(notes, "Scrolled $direction.")
        return null
    }

    private suspend fun describe(actions: ScreenActions, notes: MutableList<String>): TaskResult? {
        val observeStart = now()
        val front = actions.front()
        val observeMs = now() - observeStart
        val decideStart = now()
        val gate = AllowlistPolicy.readDecision(
            front.packageName,
            front.label,
            settings.allowed,
            Apps.launchers(context.packageManager),
        )
        val decideMs = now() - decideStart
        record("describe", observeMs, decideMs, 0, 0)
        if (gate is AllowlistPolicy.Decision.Refuse) return TaskResult("refused", gate.message, null, null)
        say(notes, "Read the screen.")
        say(notes, "payload 0 bytes")
        return null
    }

    private suspend fun screenshot(actions: ScreenActions, notes: MutableList<String>): TaskResult? {
        val observeStart = now()
        val front = actions.front()
        val observeMs = now() - observeStart
        val decideStart = now()
        val gate = AllowlistPolicy.readDecision(
            front.packageName,
            front.label,
            settings.allowed,
            Apps.launchers(context.packageManager),
        )
        val decideMs = now() - decideStart
        record("screenshot", observeMs, decideMs, 0, 0)
        if (gate is AllowlistPolicy.Decision.Refuse) return TaskResult("refused", gate.message, null, null)
        val count = actions.nodeCount()
        if (CapturePolicy.shouldCapture(count)) {
            say(notes, "The accessibility tree was empty. A crop is measured off to the side and does not hold up the reply.")
        } else {
            say(notes, "Read the screen from the accessibility tree.")
        }
        return null
    }

    private suspend fun finishOk(actions: ScreenActions, notes: List<String>): TaskResult {
        val front = actions.front()
        val gate = AllowlistPolicy.readDecision(
            front.packageName,
            front.label,
            settings.allowed,
            Apps.launchers(context.packageManager),
        )
        val message = if (notes.isEmpty()) "Done." else notes.joinToString("\n")
        if (gate !is AllowlistPolicy.Decision.Allow) {
            return TaskResult("ok", message, (gate as AllowlistPolicy.Decision.Refuse).message, null)
        }
        val count = actions.nodeCount()
        val stats = actions.observeRegion()
        val screen = if (ScreenMemory.modelText.isNotBlank()) ScreenMemory.modelText else actions.describe()
        actions.scheduleShrinkMeasurement()
        val note = if (stats.isBlank()) message else "$message\n$stats\npayload 0 bytes"
        return TaskResult("ok", note, screen, null, captureLater = CapturePolicy.shouldCapture(count))
    }

    private suspend fun describeIfAllowed(actions: ScreenActions): String? {
        val front = actions.front()
        val gate = AllowlistPolicy.readDecision(
            front.packageName,
            front.label,
            settings.allowed,
            Apps.launchers(context.packageManager),
        )
        return if (gate is AllowlistPolicy.Decision.Allow) actions.describe() else null
    }

    private fun gateAct(front: ScreenActions.Front, tapText: String?): AllowlistPolicy.Decision {
        val allowedLabels = Apps.launchable(context.packageManager)
            .filter { it.packageName in settings.allowed }
            .map { it.label }
            .toSet()
        return AllowlistPolicy.actDecision(
            front.packageName,
            front.label,
            settings.allowed,
            Apps.launchers(context.packageManager),
            tapText,
            allowedLabels,
        )
    }

    /** Short settle. Returns as soon as the screen changes, and never waits past the chosen speed. */
    private suspend fun settle() {
        val service = AgentAccessibilityService.instance ?: return
        val start = service.generation
        val end = now() + ActionSpeed.settleMs(settings.actionSpeed)
        while (now() < end) {
            if (haltedNow()) return
            if (service.generation != start) return
            delay(40)
        }
    }

    private suspend fun pause(ms: Long): Boolean {
        var left = ms
        while (left > 0) {
            if (haltedNow()) return false
            val slice = minOf(left, 50L)
            delay(slice)
            left -= slice
        }
        return !haltedNow()
    }

    private suspend fun bookTrain(step: Step, actions: ScreenActions, notes: MutableList<String>): TaskResult? {
        val destination = step.text?.trim().orEmpty()
        if (destination.isBlank()) return TaskResult("ok", TrainBooking.ASK, null, null)
        if (step.direction == "resume") return continueTrain(destination, actions, notes)
        val apps = Apps.launchable(context.packageManager)
        val google = TrainBooking.pickGoogle(apps, settings.allowed)
        val irctc = TrainBooking.pickIrctc(apps, settings.allowed)
        if (irctc is TrainBooking.Pick.NotAllowed) {
            return TaskResult("refused", TrainBooking.irctcRefusal(irctc.label), null, null)
        }
        val searchApp = when (google) {
            is TrainBooking.Pick.NotAllowed -> return TaskResult("refused", TrainBooking.googleRefusal(google.label), null, null)
            is TrainBooking.Pick.Open -> google.app
            is TrainBooking.Pick.NotInstalled -> when (val browser = TrainBooking.pickBrowser(apps, settings.allowed)) {
                is TrainBooking.Pick.NotAllowed ->
                    return TaskResult("refused", TrainBooking.googleRefusal(browser.label), null, null)
                is TrainBooking.Pick.NotInstalled ->
                    return TaskResult("error", TrainBooking.MISSING_SEARCH, null, null)
                is TrainBooking.Pick.Open -> {
                    say(notes, TrainBooking.searchingInBrowser(browser.app.label))
                    browser.app
                }
            }
        }
        markAct()
        val opened = open(Step("open", app = searchApp.label), actions, notes)
        if (opened != null) return opened
        if (haltedNow()) return halted()
        val field = actions.credentialTarget()
        if (!field.password && !SensitiveAction.isCredentialPrompt(field.label)) {
            val typed = type(Step("type", text = TrainBooking.searchQuery(destination)), actions, notes)
            if (typed != null) return typed
            val search = tap(Step("tap", text = "Search"), actions, notes)
            if (search != null && search.status != "error") return search
        }
        if (irctc is TrainBooking.Pick.NotInstalled) {
            say(notes, TrainBooking.NOT_INSTALLED_IRCTC)
        } else if (irctc is TrainBooking.Pick.Open) {
            val openedIrctc = open(Step("open", app = irctc.app.label), actions, notes)
            if (openedIrctc != null) return openedIrctc
        }
        return continueTrain(destination, actions, notes)
    }

    private suspend fun continueTrain(
        destination: String,
        actions: ScreenActions,
        notes: MutableList<String>,
    ): TaskResult? {
        if (haltedNow()) return halted()
        when (actions.savedLogin()) {
            SavedLogin.OTP -> return TaskResult("paused", TrainBooking.OTP, null, null)
            SavedLogin.NONE -> return TaskResult("paused", TrainBooking.TYPE_YOURSELF, null, null)
            SavedLogin.USED -> say(notes, TrainBooking.SAVED_LOGIN)
            else -> {
                val front = actions.front()
                val onIrctc = front.label.contains("IRCTC", true) ||
                    front.packageName in TrainBooking.IRCTC_PACKAGES
                if (onIrctc) say(notes, TrainBooking.ALREADY_IN)
            }
        }
        if (haltedNow()) return halted()
        val link = actions.find("IRCTC", exactOnly = false)
        if (link != null && !SensitiveAction.requiresConfirmation(link.label)) {
            val tapped = tap(Step("tap", text = "IRCTC"), actions, notes)
            if (tapped != null && tapped.status != "error") return tapped
            when (actions.savedLogin()) {
                SavedLogin.OTP -> return TaskResult("paused", TrainBooking.OTP, null, null)
                SavedLogin.NONE -> return TaskResult("paused", TrainBooking.TYPE_YOURSELF, null, null)
                SavedLogin.USED -> say(notes, TrainBooking.SAVED_LOGIN)
                else -> Unit
            }
        }
        val to = actions.find("To", exactOnly = false) ?: actions.find("Destination", exactOnly = false)
        if (to != null && to.node.editable && !to.node.password) {
            val typed = type(Step("type", text = destination), actions, notes)
            if (typed != null && typed.status != "error") return typed
        }
        val search = actions.find("Search", exactOnly = false)
        if (search != null && !SensitiveAction.requiresConfirmation(search.label)) {
            val tapped = tap(Step("tap", text = "Search"), actions, notes)
            if (tapped != null && tapped.status != "error") return tapped
        }
        val pay = actions.find("Pay", exactOnly = false)
        if (pay != null && SensitiveAction.requiresConfirmation(pay.label)) {
            say(notes, TrainBooking.PAY_WAIT)
            return tap(Step("tap", text = pay.label), actions, notes)
        }
        say(notes, "Looking through the booking. Nothing was paid.")
        return null
    }

    private fun markAct() {
        if (acted) return
        acted = true
        onFirstAction()
    }

    private fun haltedNow() = stopped() || paused()

    private fun halted() = when {
        redirecting() -> TaskResult("redirected", "Changing direction.", null, null)
        paused() -> TaskResult("paused", "Paused because you touched the screen.", null, null)
        else -> TaskResult("stopped", "Stopped.", null, null)
    }

    private fun say(notes: MutableList<String>, text: String) {
        notes.add(text)
        onSpeak(text)
    }

    private fun record(
        step: String,
        observeMs: Long,
        decideMs: Long,
        actMs: Long,
        settleMs: Long,
        confirmMs: Long = 0,
    ) {
        val row = TimingLog.Row(step, observeMs, decideMs, actMs, settleMs, confirmMs)
        timing.add(row)
        Log.i(TAG, "${row.step} observe ${row.observeMs}ms, decide ${row.decideMs}ms, act ${row.actMs}ms, settle ${row.settleMs}ms")
    }

    private fun timed(result: TaskResult): TaskResult {
        val summary = timing.summary()
        if (summary.isBlank()) return result
        return result.copy(message = result.message + "\n\n" + summary)
    }

    private fun now() = SystemClock.uptimeMillis()

    companion object {
        private const val TAG = "PhoneAgentTiming"
    }
}
