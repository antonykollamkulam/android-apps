package app.phoneagent.agent

/**
 * Pure decisions for the multi-turn agent loop and for a reply while Tailspin waits for an answer.
 * Kept free of Android types so each rule can be unit tested.
 */
object AgentLoop {
    /**
     * Only an ordinary step error (a missing label, a failed swipe) may be retried on the next turn.
     * Every other outcome ends the loop: refused (a disallowed app, or a media control that looks
     * like send, post, delete or pay), cancelled (a declined confirmation), stopped, paused
     * (screen touch), redirected (a new command), and the train-login pauses.
     */
    fun isRecoverable(outcome: TaskResult): Boolean = outcome.status == "error"

    const val STUCK =
        "Stopped because the screen did not change after repeated steps, even after waiting for it to settle. " +
            "The task may be stuck and was not finished."
    const val NO_MORE_STEPS =
        "Stopped because the model gave no further step and did not say the task was done. The task was not finished."
    const val TURN_LIMIT =
        "Stopped because the task reached the step limit before the model said it was done. The task was not finished."
    const val MODEL_FAILED =
        "Stopped because the model reply failed before it said the task was done. The task was not finished."

    /**
     * Turns the screen summary that [TaskExecutor.finish] builds into an honest "not finished" result.
     * A halt that happened meanwhile (Stop, touch, new command) is kept as it is.
     */
    fun unfinished(finished: TaskResult, reason: String, status: String = "stopped"): TaskResult {
        if (finished.status != "ok") return finished
        val notes = finished.message.trim()
        val message = if (notes.isEmpty() || notes == "Done." || notes.startsWith("Done.\n")) {
            reason
        } else {
            reason + "\n" + notes
        }
        return finished.copy(status = status, message = message)
    }

    sealed class PendingReply {
        /** Use the text as the answer to the pending question. */
        data class Answer(val text: String) : PendingReply()

        /** Drop the pending question and run [command] as a new request. */
        data class NewTask(val command: String) : PendingReply()

        /** Drop the pending question and do nothing else. */
        object Cancel : PendingReply()
    }

    private val cancelRe = Regex(
        """(?i)^(?:please\s+)?(?:cancel|cancel\s+(?:that|it|this)|never\s*mind|forget\s+it)[.!]*$""",
    )
    private val newTaskRe = Regex(
        """(?i)^(?:please\s+)?(?:new\s+task|new\s+request|start\s+over)\b[,:]?\s*(.*)$""",
    )
    private val requestVerbRe = Regex(
        """(?i)^(?:please\s+|can\s+you\s+|could\s+you\s+)?(?:open|launch|search|find|book|order|show|play|call|download|install|navigate|go\s+to|check|look\s+up|send|message|text|buy|add|set|turn|switch|change|read|take|make|create|delete|share|post|upload)\b""",
    )

    /**
     * Rule while an answer is pending:
     * - "cancel", "cancel that", "never mind", "forget it" drop the question.
     * - "new task ..." (or "new request", "start over") drops the question and runs the rest as a new request.
     * - A command the phone grammar understands on its own (open X, tap X, scroll up, ...) is a new request.
     * - A sentence of four or more words that starts with a request verb (open, search, book, find, ...) is a new request.
     * - Everything else, including short replies such as "yes", "no", "ok", "sure" and plain answers, is the answer.
     */
    fun pendingReply(text: String, localCommand: Boolean): PendingReply {
        val reply = text.trim()
        if (cancelRe.matches(reply)) return PendingReply.Cancel
        newTaskRe.matchEntire(reply)?.let { match ->
            val rest = match.groupValues[1].trim()
            return if (rest.isEmpty()) PendingReply.Cancel else PendingReply.NewTask(rest)
        }
        if (localCommand) return PendingReply.NewTask(reply)
        val words = reply.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size >= 4 && requestVerbRe.containsMatchIn(reply)) return PendingReply.NewTask(reply)
        return PendingReply.Answer(reply)
    }

    private const val REPLY_MARK = " (User reply: "

    /** Joins the goal and the user's answer. [splitReply] takes them apart again for the prompt. */
    fun withReply(goal: String, earlier: String?, reply: String): String {
        val answers = if (earlier.isNullOrBlank()) reply.trim() else earlier.trim() + "; " + reply.trim()
        return goal.trim() + REPLY_MARK + answers + ")"
    }

    /** Returns the goal and the latest answers, or the text and null when there is no answer. */
    fun splitReply(request: String): Pair<String, String?> {
        val at = request.lastIndexOf(REPLY_MARK)
        if (at < 0 || !request.trimEnd().endsWith(")")) return request to null
        val goal = request.substring(0, at)
        val answers = request.trimEnd().removeSuffix(")").substring(at + REPLY_MARK.length)
        return goal to answers
    }
}
