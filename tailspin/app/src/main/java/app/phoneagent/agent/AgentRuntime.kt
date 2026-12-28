package app.phoneagent.agent

import android.content.Context
import android.content.Intent
import android.os.PowerManager
import app.phoneagent.PhoneAgentApp
import app.phoneagent.a11y.AgentAccessibilityService
import app.phoneagent.a11y.ScreenActions
import app.phoneagent.data.KeyVault
import app.phoneagent.data.SettingsStore
import app.phoneagent.remote.MailboxClient
import app.phoneagent.remote.RemoteForegroundService
import app.phoneagent.ui.ConfirmActivity
import app.phoneagent.ui.ConfirmPrompt
import app.phoneagent.ui.Speaker
import app.phoneagent.ui.TaskNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

class AgentRuntime(private val app: Context) {
    val settings = SettingsStore(app)
    private val vault = KeyVault(app)
    private val gateway = HttpModelGateway()
    private val clock = ReplyClock()
    private val speaker = Speaker(app, { settings.speakReplies }) { at -> clock.markSpoken(at) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutex = Mutex()
    private val stop = AtomicBoolean(false)
    private val pause = AtomicBoolean(false)
    private val redirect = AtomicBoolean(false)

    @Volatile
    private var pendingCommand: String? = null

    @Volatile
    private var pendingSource: String? = null

    @Volatile
    private var lastGuideTarget: String? = null

    @Volatile
    private var pendingHeardAt: Long = 0L

    @Volatile
    private var awaitingPlace = false

    @Volatile
    private var awaitingLogin = false

    @Volatile
    private var awaitingAnswer = false

    @Volatile
    private var pendingGoal: String? = null

    /** Answers already given to earlier "ask" questions of [pendingGoal]. */
    @Volatile
    private var pendingReplies: String? = null

    /** Answers that belong to the goal now running, kept so a further "ask" does not lose them. */
    @Volatile
    private var goalReplies: String? = null

    @Volatile
    private var tripDestination: String? = null

    @Volatile
    private var lastResultLine: String? = null

    @Volatile
    private var lastPayload: Int = 0

    @Volatile
    var killed: Boolean = false
        private set

    fun awaitingPlace(): Boolean = awaitingPlace

    fun awaitingReply(): Boolean = awaitingPlace || awaitingAnswer

    /** True while Tailspin waits for the answer to its own "ask" question. */
    fun awaitingAnswer(): Boolean = awaitingAnswer

    fun releaseKill() {
        killed = false
    }

    @Volatile
    var lastText: String = "Nothing has run yet."

    @Volatile
    var running: Boolean = false

    var onStatus: (String) -> Unit = {}

    private val resultListeners = CopyOnWriteArrayList<(String) -> Unit>()
    private val runningListeners = CopyOnWriteArrayList<(Boolean) -> Unit>()

    fun listenResult(listener: (String) -> Unit) {
        resultListeners.add(listener)
    }

    fun unlistenResult(listener: (String) -> Unit) {
        resultListeners.remove(listener)
    }

    fun listenRunning(listener: (Boolean) -> Unit) {
        runningListeners.add(listener)
    }

    fun unlistenRunning(listener: (Boolean) -> Unit) {
        runningListeners.remove(listener)
    }

    fun requestStop() {
        android.util.Log.i("PhoneAgentStop", "killed")
        killed = true
        pendingCommand = null
        pendingSource = null
        pendingHeardAt = 0L
        awaitingPlace = false
        awaitingLogin = false
        awaitingAnswer = false
        pendingGoal = null
        pendingReplies = null
        goalReplies = null
        redirect.set(false)
        pause.set(false)
        stop.set(true)
        gateway.cancel()
        if (ConfirmPrompt.decline()) {
            app.startActivity(
                Intent(app, ConfirmActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra(ConfirmActivity.EXTRA_FINISH, true)
                },
            )
        }
        app.stopService(Intent(app, RemoteForegroundService::class.java))
        AgentAccessibilityService.instance?.hideStop()
        TaskNotifier.hide(app)
        publish("Stopped.")
        speak("Stopped.")
    }

    /** A touch that was not one of our gestures. Halts the task and does not upload a screen. */
    fun pauseFromTouch() {
        if (!running || stop.get()) return
        pendingCommand = null
        pendingSource = null
        redirect.set(false)
        pause.set(true)
        stop.set(true)
        ConfirmPrompt.decline()
        publish("Paused because you touched the screen. Nothing else will run until you ask again.")
        speak("Paused because you touched the screen.")
    }

    fun clearMarks() {
        val service = AgentAccessibilityService.instance
        if (service?.guide == null) {
            publish("Turn on accessibility in Setup before clearing marks.")
            return
        }
        service.clearGuide()
        publish("Cleared the pointer and notes.")
        speak("Cleared.")
    }

    fun submit(command: String, source: String, heardAt: Long = android.os.SystemClock.uptimeMillis()) {
        if (SpeechAddress.isStop(command)) {
            requestStop()
            return
        }
        killed = false
        scope.launch {
            if (!mutex.tryLock()) {
                pendingCommand = command
                pendingSource = source
                pendingHeardAt = heardAt
                redirect.set(true)
                pause.set(false)
                stop.set(true)
                gateway.cancel()
                ConfirmPrompt.decline()
                publish("Changing direction.")
                speak("Changing direction.")
                return@launch
            }
            try {
                runHoldingLock(command, source, remoteId = null, heardAt = heardAt)
            } finally {
                markRunning(false)
                onStatus(idleStatus())
                mutex.unlock()
            }
        }
    }

    suspend fun runRemote(taskId: String, steps: List<Step>) {
        if (killed) {
            reportInvalid(taskId, "Tailspin is stopped. Start it on the phone before sending another task.")
            return
        }
        if (!mutex.tryLock()) {
            reportInvalid(taskId, "Tailspin is already running. Press Stop, then send the task again.")
            return
        }
        try {
            gateway.reset()
            stop.set(false)
            pause.set(false)
            redirect.set(false)
            markRunning(true)
            onStatus("Running a remote task")
            val result = if (settings.dryRun) dryResult(steps) else execute(steps, remoteWaiting(taskId))
            deliverRemote(taskId, result)
            val next = takePending()
            if (next != null) runHoldingLock(next.first, next.second, remoteId = null, heardAt = pendingHeardAt)
        } finally {
            markRunning(false)
            onStatus(idleStatus())
            mutex.unlock()
        }
    }

    suspend fun runRemoteCommand(taskId: String, command: String) {
        if (killed) {
            reportInvalid(taskId, "Tailspin is stopped. Start it on the phone before sending another task.")
            return
        }
        if (SpeechAddress.isStop(command)) {
            requestStop()
            return
        }
        if (!mutex.tryLock()) {
            reportInvalid(taskId, "Tailspin is already running. Press Stop, then send the task again.")
            return
        }
        try {
            gateway.reset()
            stop.set(false)
            pause.set(false)
            redirect.set(false)
            markRunning(true)
            onStatus("Running a remote task")
            val result = actOn(command, remoteWaiting(taskId))
            deliverRemote(taskId, result)
            val next = takePending()
            if (next != null) runHoldingLock(next.first, next.second, remoteId = null, heardAt = pendingHeardAt)
        } finally {
            markRunning(false)
            onStatus(idleStatus())
            mutex.unlock()
        }
    }

    suspend fun reportInvalid(taskId: String, message: String) {
        val client = MailboxClient(settings)
        val result = TaskResult("error", message, null, null)
        report(client, taskId, result)
        publish(format("Remote $taskId", result))
    }

    private suspend fun runHoldingLock(command: String, source: String, remoteId: String?, heardAt: Long) {
        if (killed || SpeechAddress.isStop(command)) {
            requestStop()
            return
        }
        stop.set(false)
        pause.set(false)
        redirect.set(false)
        gateway.reset()
        clock.reset(if (heardAt > 0L) heardAt else android.os.SystemClock.uptimeMillis())
        markRunning(true)
        onStatus(if (remoteId == null) "Running a request" else "Running a remote task")
        val ack = Talk.ack(command)
        speak(ack)
        val result = actOn(command, if (remoteId == null) null else remoteWaiting(remoteId))
        noteTrainWait(result)
        val shown = withClock(result)
        if (result.status != "redirected" && !killed) {
            if (remoteId != null) deliverRemote(remoteId, shown) else {
                publish(format(source, shown))
                val reply = Talk.reply(shown.message)
                if (reply.isNotBlank() && reply != ack.trimEnd('.')) speak(reply)
            }
        }
        val next = takePending()
        if (next != null && !killed) {
            runHoldingLock(next.first, next.second, remoteId = null, heardAt = pendingHeardAt)
        }
    }

    private fun takePending(): Pair<String, String>? {
        val command = pendingCommand ?: return null
        val source = pendingSource ?: "On the phone"
        pendingCommand = null
        pendingSource = null
        return command to source
    }

    private suspend fun actOn(command: String, reportWaiting: (suspend (String) -> Unit)?): TaskResult {
        if (awaitingLogin && TrainBooking.isResume(command)) {
            awaitingLogin = false
            val place = tripDestination
            if (place.isNullOrBlank()) {
                awaitingPlace = true
                return TaskResult("ok", TrainBooking.ASK, null, null)
            }
            val step = Step("train", text = place, direction = "resume")
            return if (settings.dryRun) dryResult(listOf(step)) else execute(listOf(step), reportWaiting)
        }
        if (awaitingLogin && CommandParser.parse(command).steps != null) awaitingLogin = false
        if (awaitingPlace) {
            val trip = TrainBooking.parse(command)
            val local = CommandParser.parse(command)
            if (trip?.destination == null && local.steps == null) {
                val place = SpeechAddress.placeName(command)
                if (place == null) {
                    awaitingPlace = true
                    return TaskResult("ok", TrainBooking.ASK, null, null)
                }
                awaitingPlace = false
                tripDestination = place
                val step = Step("train", text = place)
                return if (settings.dryRun) dryResult(listOf(step)) else execute(listOf(step), reportWaiting)
            }
            awaitingPlace = false
        }
        var effectiveCommand = command
        goalReplies = null
        if (awaitingAnswer) {
            val local = CommandParser.parse(command).steps != null
            val original = pendingGoal
            val earlier = pendingReplies
            awaitingAnswer = false
            pendingGoal = null
            pendingReplies = null
            when (val decision = AgentLoop.pendingReply(command, local)) {
                is AgentLoop.PendingReply.Cancel ->
                    return TaskResult("cancelled", "Okay, I dropped that question. Nothing else was done.", null, null)
                is AgentLoop.PendingReply.NewTask -> effectiveCommand = decision.command
                is AgentLoop.PendingReply.Answer -> {
                    if (!original.isNullOrBlank()) {
                        effectiveCommand = AgentLoop.withReply(original, earlier, decision.text)
                        goalReplies = AgentLoop.splitReply(effectiveCommand).second
                    }
                }
            }
        }
        val plan = resolve(effectiveCommand)
        val result = when (plan) {
            is Plan.NeedKey -> TaskResult("error", plan.message, null, null)
            is Plan.Failed -> {
                val status = if (plan.message.startsWith("Nothing relevant")) "ok" else "error"
                TaskResult(status, plan.message, null, null)
            }
            is Plan.Ready -> {
                val trip = plan.steps.singleOrNull()
                if (trip?.op == "train" && trip.text.isNullOrBlank()) {
                    awaitingPlace = true
                    TaskResult("ok", TrainBooking.ASK, null, null)
                } else if (trip?.op == "train") {
                    tripDestination = trip.text
                    if (settings.dryRun) dryResult(plan.steps) else execute(plan.steps, reportWaiting)
                } else if (settings.dryRun) {
                    dryResult(plan.steps)
                } else {
                    execute(plan.steps, reportWaiting)
                }
            }
            is Plan.Stream -> streamModel(effectiveCommand, plan.prompt, reportWaiting)
        }
        val bytes = when (plan) {
            is Plan.Ready -> if (plan.viaModel) lastPayload else 0
            is Plan.Stream -> lastPayload
            else -> 0
        }
        return result.copy(message = applyPayload(result.message, bytes))
    }

    private fun applyPayload(message: String, bytes: Int): String {
        val replaced = message.replace(Regex("""payload \d+ bytes"""), "payload $bytes bytes")
        return if (replaced.contains("payload ")) replaced else "$replaced\npayload $bytes bytes"
    }

    private suspend fun resolve(command: String): Plan {
        val followed = Conversation.target(command, ScreenMemory.labels)
        if (followed != null) return Plan.Ready(listOf(Step("tap", text = followed)), viaModel = false)
        val local = CommandParser.parse(command)
        if (local.steps != null) {
            val bound = bindFollowUp(local.steps)
                ?: return Plan.Failed("I don't know which control you mean. Ask where it is, or name it.")
            return Plan.Ready(bound, viaModel = false)
        }
        val provider = Provider.fromId(settings.providerId)
        val key = vault.read(provider)
        if (key.isNullOrBlank()) {
            lastPayload = 0
            return Plan.NeedKey(
                "That is not a simple command, and no ${provider.label} key is saved. " +
                    "Open Model, pick Gemini, Grok, OpenAI, or Claude, and save your own key. " +
                    "Tailspin does not sign you up for a paid plan. " +
                    "Scroll, back, home, and the phone features you turned on do not need a key.",
            )
        }
        val allowedApps = allowedAppLabels()
        val allowedFeatures = allowedFeatureLabels()
        val screen = readAllowedScreen(forceFull = true)
        val currentApp = safeFrontLabel()
        val prompt = PromptContext.prompt(
            request = command,
            region = screen,
            lastResult = lastResultLine,
            instructions = settings.instructions,
            allowedApps = allowedApps,
            currentApp = currentApp,
            history = emptyList(),
            allowedFeatures = allowedFeatures,
        )
        lastPayload = prompt.toByteArray(Charsets.UTF_8).size
        if (stop.get()) return Plan.Failed("Stopped.")
        return Plan.Stream(prompt)
    }

    /**
     * Multi-turn Observe -> Plan -> Act loop across any allowed third-party apps.
     * Each turn streams complete command lines while the model replies, executes them through
     * TaskExecutor (enforcing allowlist, confirmations, and Stop/touch-pause), then re-observes
     * the new allowed screen until the model says done/ask or reaches the safety turn cap.
     */
    private suspend fun streamModel(
        goal: String,
        initialPrompt: String,
        reportWaiting: (suspend (String) -> Unit)?,
    ): TaskResult {
        val provider = Provider.fromId(settings.providerId)
        val key = vault.read(provider).orEmpty()
        if (key.isBlank()) {
            return TaskResult("error", "No ${provider.label} key is saved.", null, null)
        }
        if (settings.dryRun) {
            val steps = ArrayList<Step>()
            val failure = streamLines(provider, key, initialPrompt) { line ->
                when (val dir = ModelReplies.directive(line)) {
                    is ModelDirective.Wait -> steps.add(Step("wait", ms = dir.ms))
                    null -> CommandParser.one(line)?.let { steps.add(it) }
                    else -> Unit
                }
                null
            }
            if (failure != null && steps.isEmpty()) return TaskResult("error", failure, null, null)
            if (steps.isEmpty()) {
                return TaskResult("error", "The model did not return a command Tailspin can run.", null, null)
            }
            return dryResult(steps)
        }
        val wake = acquireScreen()
        try {
            val executor = makeExecutor(reportWaiting)
            executor.prepare()?.let { return it }
            val allowedApps = allowedAppLabels()
            val allowedFeatures = allowedFeatureLabels()
            val history = ArrayList<String>()
            var totalRan = 0
            var consecutiveErrors = 0
            var consecutiveUnchanged = 0
            var forceFullNext = false

            for (turn in 1..MAX_AGENT_TURNS) {
                if (stop.get() || pause.get() || killed) {
                    return executor.withTiming(haltedResult())
                }
                val prompt = if (turn == 1) {
                    initialPrompt
                } else {
                    var observed = readAllowedScreen(forceFull = forceFullNext)
                    if (observed == UNCHANGED) {
                        // Give a slow screen time to settle, then look again before counting no progress.
                        delay(SETTLE_RECHECK_MS)
                        if (stop.get() || pause.get() || killed) return executor.withTiming(haltedResult())
                        observed = readAllowedScreen(forceFull = false)
                    }
                    val screenText = if (observed == UNCHANGED) {
                        consecutiveUnchanged++
                        if (consecutiveUnchanged >= MAX_UNCHANGED_TURNS) {
                            return AgentLoop.unfinished(executor.finish(), AgentLoop.STUCK)
                        }
                        readAllowedScreen(forceFull = true)
                    } else {
                        consecutiveUnchanged = 0
                        observed
                    }
                    PromptContext.prompt(
                        request = goal,
                        region = screenText,
                        lastResult = lastResultLine,
                        instructions = settings.instructions,
                        allowedApps = allowedApps,
                        currentApp = safeFrontLabel(),
                        history = history,
                        allowedFeatures = allowedFeatures,
                    ).also { lastPayload = it.toByteArray(Charsets.UTF_8).size }
                }

                var hardTerminal: TaskResult? = null
                var turnError: TaskResult? = null
                var doneSummary: String? = null
                var askQuestion: String? = null
                var turnSteps = 0

                gateway.reset()
                val failure = streamLines(provider, key, prompt) { line ->
                    when (val dir = ModelReplies.directive(line)) {
                        is ModelDirective.Done -> {
                            doneSummary = dir.summary
                            return@streamLines TaskResult("ok", dir.summary, null, null)
                        }
                        is ModelDirective.Ask -> {
                            askQuestion = dir.question
                            return@streamLines TaskResult("paused", dir.question, null, null)
                        }
                        is ModelDirective.Wait -> {
                            val outcome = executor.perform(Step("wait", ms = dir.ms))
                            turnSteps++
                            totalRan++
                            if (outcome != null) {
                                hardTerminal = outcome
                                return@streamLines outcome
                            }
                            history.add("Waited")
                            return@streamLines null
                        }
                        null -> Unit
                    }
                    val step = CommandParser.one(line) ?: return@streamLines null
                    android.util.Log.i("PhoneAgentStream", "turn $turn line ${step.op}")
                    val beforeNotes = executor.recentNotes().size
                    val outcome = executor.perform(step)
                    turnSteps++
                    totalRan++
                    if (outcome != null) {
                        if (AgentLoop.isRecoverable(outcome)) {
                            history.add("Error (${step.op}): ${outcome.message.lineSequence().firstOrNull().orEmpty()}")
                            turnError = outcome
                        } else {
                            hardTerminal = outcome
                        }
                        outcome
                    } else {
                        val afterNotes = executor.recentNotes()
                        val note = afterNotes.drop(beforeNotes).lastOrNull() ?: describeStep(step)
                        history.add(note)
                        null
                    }
                }

                hardTerminal?.let { return executor.withTiming(it) }
                askQuestion?.let { q ->
                    val (originalGoal, answers) = AgentLoop.splitReply(goal)
                    pendingGoal = originalGoal
                    pendingReplies = answers ?: goalReplies
                    awaitingAnswer = true
                    return executor.withTiming(TaskResult("paused", q, null, null))
                }
                doneSummary?.let { summary ->
                    val finished = executor.finish()
                    val combined = if (summary.isBlank() || summary == "Done.") {
                        finished.message
                    } else {
                        "$summary\n${finished.message}"
                    }
                    return finished.copy(message = combined)
                }
                if (failure == "Stopped." || stop.get() || pause.get() || killed) {
                    return executor.withTiming(haltedResult())
                }
                if (turnError != null) {
                    consecutiveErrors++
                    forceFullNext = true
                    if (consecutiveErrors >= MAX_CONSECUTIVE_ERRORS) {
                        return executor.withTiming(turnError!!)
                    }
                    delay(200)
                    continue
                }
                if (turnSteps == 0) {
                    if (totalRan == 0) {
                        val message = failure ?: "The model did not return a command Tailspin can run."
                        return TaskResult("error", message, null, null)
                    }
                    if (!failure.isNullOrBlank()) {
                        return AgentLoop.unfinished(executor.finish(), AgentLoop.MODEL_FAILED + "\n" + failure, "error")
                    }
                    return AgentLoop.unfinished(executor.finish(), AgentLoop.NO_MORE_STEPS)
                }
                consecutiveErrors = 0
                forceFullNext = false
                if (!failure.isNullOrBlank()) {
                    return AgentLoop.unfinished(executor.finish(), AgentLoop.MODEL_FAILED + "\n" + failure, "error")
                }
                delay(250)
            }
            return AgentLoop.unfinished(executor.finish(), AgentLoop.TURN_LIMIT)
        } finally {
            if (wake.isHeld) wake.release()
        }
    }

    private fun haltedResult(): TaskResult = when {
        redirect.get() -> TaskResult("redirected", "Changing direction.", null, null)
        pause.get() -> TaskResult("paused", "Paused because you touched the screen.", null, null)
        else -> TaskResult("stopped", "Stopped.", null, null)
    }

    private fun allowedAppLabels(): List<String> = Apps.launchable(app.packageManager)
        .filter { it.packageName in settings.allowed && it.packageName != AllowlistPolicy.OWN_PACKAGE }
        .map { it.label }

    private fun allowedFeatureLabels(): List<String> = PhoneFeatures.ALL
        .filter { it.id in settings.phoneFeatures }
        .map { it.label }

    private fun safeFrontLabel(): String? {
        val service = AgentAccessibilityService.instance ?: return null
        val front = ScreenActions(service) { stop.get() || pause.get() }.front()
        val pkg = front.packageName ?: return null
        return when {
            pkg == AllowlistPolicy.OWN_PACKAGE -> "Tailspin"
            pkg in Apps.launchers(app.packageManager) -> "Home screen"
            pkg in settings.allowed -> front.label
            else -> "Not an allowed app"
        }
    }

    /**
     * Calls [onLine] as soon as a line is complete. Returns an error message, or null.
     * A non-null result from [onLine] stops the stream.
     */
    private suspend fun streamLines(
        provider: Provider,
        key: String,
        prompt: String,
        onLine: suspend (String) -> TaskResult?,
    ): String? {
        val lines = Channel<String>(Channel.UNLIMITED)
        val failure = java.util.concurrent.atomic.AtomicReference<String?>(null)
        val job = scope.launch(Dispatchers.IO) {
            val buffer = LineBuffer()
            try {
                gateway.stream(provider, key, prompt) { delta ->
                    if (stop.get()) throw IllegalStateException("Stopped.")
                    for (line in buffer.push(delta)) lines.trySend(line)
                }
                for (line in buffer.finish()) lines.trySend(line)
            } catch (e: Exception) {
                val message = if (stop.get() || e.message == "Stopped.") "Stopped." else safeModelError(e.message, key)
                failure.set(message)
            } finally {
                lines.close()
            }
        }
        try {
            for (line in lines) {
                if (stop.get()) {
                    gateway.cancel()
                    return "Stopped."
                }
                val outcome = onLine(line)
                if (outcome != null) {
                    gateway.cancel()
                    return if (outcome.status == "stopped") "Stopped." else null
                }
            }
        } finally {
            if (job.isActive) {
                gateway.cancel()
                job.cancel()
            }
            job.join()
        }
        return failure.get()
    }

    private fun safeModelError(message: String?, key: String): String {
        val text = message?.takeIf { it.isNotBlank() } ?: "The model could not be reached."
        if (key.isNotBlank() && text.contains(key)) return "The model could not be reached."
        return text
    }

    private fun bindFollowUp(steps: List<Step>): List<Step>? {
        if (steps.none { it.text == "@last" }) return steps
        val target = lastGuideTarget ?: return null
        return steps.map { if (it.text == "@last") it.copy(text = target) else it }
    }

    private suspend fun readAllowedScreen(forceFull: Boolean = false): String? {
        val service = AgentAccessibilityService.instance ?: return null
        val actions = ScreenActions(service) { stop.get() || pause.get() }
        val front = actions.front()
        val gate = AllowlistPolicy.readDecision(
            front.packageName,
            front.label,
            settings.allowed,
            Apps.launchers(app.packageManager),
        )
        if (gate !is AllowlistPolicy.Decision.Allow) return null
        actions.observeRegion(forceFull = forceFull)
        if (!forceFull && ScreenMemory.nothingRelevant) return UNCHANGED
        val text = ScreenMemory.modelText
        return text.ifBlank { null }
    }

    private fun dryResult(steps: List<Step>): TaskResult {
        val lines = steps.joinToString("\n") { describeStep(it) }
        return TaskResult("ok", "Dry run. Nothing was tapped.\n$lines", null, null)
    }

    private fun describeStep(step: Step): String = when (step.op) {
        "open" -> "Open ${step.app}"
        "tap" -> "Tap ${step.text}"
        "type" -> "Type into the text field"
        "scroll" -> "Scroll ${step.direction}"
        "back" -> "Go back"
        "home" -> "Go home"
        "describe" -> "Read the screen"
        "screenshot" -> "Look at the screen"
        "clear" -> "Clear the pointer and notes"
        "erase" -> "Erase the last mark"
        "swipe" -> "Swipe ${step.direction}"
        "undo" -> "Tap Undo if this app offers it"
        "media" -> "Use the ${step.direction} control in the allowed app"
        "mark" -> if (step.direction == "color") "Recolour the marks ${step.text}" else "Enlarge the marks"
        "guide" -> when (step.direction) {
            "circle" -> "Circle ${step.text}"
            "note" -> "Leave a note"
            else -> "Point at ${step.text}"
        }
        "feature" -> "${PhoneFeatures.label(step.feature ?: "")} ${step.direction.orEmpty()}".trim()
        "train" -> if (step.text.isNullOrBlank()) {
            "Ask where"
        } else {
            "Search trains to ${step.text}. Use a saved login only if the phone offers it. Wait before payment."
        }
        "stop" -> "Stop"
        else -> step.op
    }

    private fun remoteWaiting(taskId: String): suspend (String) -> Unit = { waiting ->
        publish(waiting)
        speak(waiting)
        onStatus("Waiting for you to confirm")
        val client = MailboxClient(settings)
        withContext(Dispatchers.IO) {
            client.publish(
                settings.outbox,
                client.resultJson(taskId, "waiting_for_confirmation", waiting, null, "omitted"),
                "result:$taskId",
            )
        }
    }

    private suspend fun deliverRemote(taskId: String, result: TaskResult) {
        if (result.status == "redirected") return
        val finalResult = if (result.captureLater && result.screenshot == null && !stop.get() && !pause.get()) {
            val service = AgentAccessibilityService.instance
            val shot = if (service != null) {
                val actions = ScreenActions(service) { stop.get() || pause.get() }
                val front = actions.front()
                val gate = AllowlistPolicy.readDecision(
                    front.packageName,
                    front.label,
                    settings.allowed,
                    Apps.launchers(app.packageManager),
                )
                if (gate is AllowlistPolicy.Decision.Allow) actions.screenshotJpeg() else null
            } else {
                null
            }
            if (shot != null) result.copy(screenshot = shot) else result
        } else {
            result
        }
        report(MailboxClient(settings), taskId, finalResult)
        publish(format("Remote $taskId", finalResult))
        speak(Talk.reply(finalResult.message))
    }

    private fun makeExecutor(reportWaiting: (suspend (String) -> Unit)?): TaskExecutor = TaskExecutor(
        context = app,
        settings = settings,
        stopped = { stop.get() },
        paused = { pause.get() },
        confirm = { headline, body ->
            speak(body)
            ConfirmPrompt.ask(app, headline, body)
        },
        onWaiting = { message -> reportWaiting?.invoke(message) },
        onSpeak = { speak(it) },
        onGuideTarget = { lastGuideTarget = it },
        redirecting = { redirect.get() },
        onFirstAction = { clock.markAction(android.os.SystemClock.uptimeMillis()) },
    )

    private suspend fun execute(steps: List<Step>, reportWaiting: (suspend (String) -> Unit)?): TaskResult {
        val wake = acquireScreen()
        try {
            return makeExecutor(reportWaiting).run(steps)
        } finally {
            if (wake.isHeld) wake.release()
        }
    }

    private fun speak(text: String) {
        val line = Talk.reply(text)
        if (line.isBlank()) return
        clock.markQueued(android.os.SystemClock.uptimeMillis())
        speaker.say(line)
    }

    private fun noteTrainWait(result: TaskResult) {
        lastResultLine = Talk.reply(result.message)
        if (result.message.startsWith(TrainBooking.TYPE_YOURSELF) || result.message.startsWith(TrainBooking.OTP)) {
            awaitingLogin = true
        }
        if (result.message.startsWith(TrainBooking.ASK)) awaitingPlace = true
    }

    private fun withClock(result: TaskResult): TaskResult {
        val line = clock.line()
        if (line.isBlank()) return result
        return result.copy(message = result.message + "\n" + line)
    }

    @Suppress("DEPRECATION")
    private fun acquireScreen(): PowerManager.WakeLock {
        val pm = app.getSystemService(PowerManager::class.java)
        val wake = pm.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                PowerManager.ACQUIRE_CAUSES_WAKEUP or
                PowerManager.ON_AFTER_RELEASE,
            "phoneagent:task",
        )
        wake.acquire(3 * 60 * 1000L)
        return wake
    }

    private suspend fun report(client: MailboxClient, id: String, result: TaskResult) = withContext(Dispatchers.IO) {
        val shot = result.screenshot
        client.publish(
            settings.outbox,
            client.resultJson(id, result.status, result.message, result.screen, if (shot == null) "omitted" else "attempted"),
            "result:$id",
        )
        if (shot != null) {
            val published = client.publishJpeg(settings.outbox, shot, "screenshot:$id", "screen-$id.jpg")
            if (published.code !in 200..299) {
                val why = published.error ?: "HTTP ${published.code}"
                client.publish(
                    settings.outbox,
                    client.resultJson(
                        id,
                        result.status,
                        "Screenshot was not accepted ($why). The screen description is in the result.",
                        null,
                        "rejected",
                    ),
                    "screenshot:$id",
                )
            }
        }
    }

    private fun format(source: String, result: TaskResult): String {
        val screen = result.screen?.takeIf { it.isNotBlank() }?.let { "\n\n$it" }.orEmpty()
        return "$source · ${result.status}\n${result.message}$screen"
    }

    private fun publish(text: String) {
        lastText = text
        resultListeners.forEach { it(text) }
    }

    private fun markRunning(value: Boolean) {
        running = value
        runningListeners.forEach { it(value) }
        val service = AgentAccessibilityService.instance
        if (value) {
            service?.showStop { requestStop() }
            TaskNotifier.show(app)
        } else if (!killed) {
            service?.hideStop()
            TaskNotifier.hide(app)
        }
    }

    private fun idleStatus(): String =
        if (RemoteForegroundService.isRunning) "Listening for tasks" else "Idle"

    companion object {
        private const val UNCHANGED = "\u0000unchanged"
        private const val MAX_AGENT_TURNS = 10
        private const val MAX_CONSECUTIVE_ERRORS = 2
        private const val MAX_UNCHANGED_TURNS = 2
        private const val SETTLE_RECHECK_MS = 1_000L

        fun from(context: Context): AgentRuntime = (context.applicationContext as PhoneAgentApp).runtime
    }
}
