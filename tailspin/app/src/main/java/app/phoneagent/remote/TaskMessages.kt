package app.phoneagent.remote

import app.phoneagent.agent.CommandParser
import app.phoneagent.agent.Step
import org.json.JSONArray
import org.json.JSONObject

data class NtfyMessage(
    val id: String,
    val time: Long,
    val event: String,
    val title: String,
    val message: String,
)

sealed class IncomingTask {
    data class Ready(val id: String?, val steps: List<Step>) : IncomingTask()
    data class NeedsModel(val id: String?, val command: String) : IncomingTask()
    data class Invalid(val id: String?, val message: String) : IncomingTask()
}

/**
 * The mailbox speaks a small slice of the ntfy protocol: one JSON object per line on poll,
 * and a task body of either {"command":"..."} or {"steps":[...]}.
 */
object TaskMessages {
    const val UNAUTHENTICATED = "This task is not authenticated. Tailspin did not run it."

    private val ops = setOf(
        "open", "tap", "type", "scroll", "back", "home", "describe", "screenshot", "wait",
        "feature", "guide", "clear", "swipe", "undo", "media", "erase", "mark", "train", "stop",
    )

    fun parsePoll(body: String): List<NtfyMessage> = body.lineSequence().mapNotNull { line ->
        val trimmed = line.trim()
        if (!trimmed.startsWith("{")) return@mapNotNull null
        val obj = try {
            JSONObject(trimmed)
        } catch (_: Exception) {
            return@mapNotNull null
        }
        val event = obj.optString("event")
        if (event != "message") return@mapNotNull null
        val id = obj.optString("id")
        if (id.isBlank()) return@mapNotNull null
        NtfyMessage(
            id = id,
            time = obj.optLong("time"),
            event = event,
            title = obj.optString("title"),
            message = obj.optString("message"),
        )
    }.toList()

    /**
     * Null when this mailbox message is not a task (a result, a screenshot, or chatter).
     * A task without the phone's key is rejected and is not run. The key is never copied
     * into the error text.
     */
    fun parseTask(title: String?, body: String, expectedKey: String): IncomingTask? {
        val trimmedTitle = title?.trim().orEmpty()
        if (trimmedTitle.startsWith("result:", ignoreCase = true) ||
            trimmedTitle.startsWith("screenshot:", ignoreCase = true)
        ) {
            return null
        }
        if (trimmedTitle.isNotEmpty() && !trimmedTitle.equals("task", ignoreCase = true)) return null
        val obj = try {
            JSONObject(body)
        } catch (_: Exception) {
            return null
        }
        val id = obj.optString("id").ifBlank { null }
        if (!TaskAuth.matches(expectedKey, obj.optString("key").ifBlank { null })) {
            return IncomingTask.Invalid(id, UNAUTHENTICATED)
        }
        if (obj.has("steps")) {
            val steps = obj.optJSONArray("steps") ?: JSONArray()
            val parsed = ArrayList<Step>()
            for (i in 0 until steps.length()) {
                val step = steps.optJSONObject(i) ?: return IncomingTask.Invalid(id, "Step ${i + 1} is not an object.")
                val op = step.optString("op").lowercase()
                if (op !in ops) return IncomingTask.Invalid(id, "Unknown step \"$op\".")
                parsed.add(
                    Step(
                        op = op,
                        app = step.optString("app").ifBlank { null },
                        text = step.optString("text").ifBlank { null },
                        direction = step.optString("direction").ifBlank { null },
                        ms = if (step.has("ms")) step.optLong("ms") else null,
                        feature = step.optString("feature").ifBlank { null },
                    ),
                )
            }
            if (parsed.isEmpty()) return IncomingTask.Invalid(id, "The task has no steps.")
            return IncomingTask.Ready(id, parsed)
        }
        if (obj.has("command")) {
            val command = obj.optString("command")
            val parsed = CommandParser.parse(command)
            return if (parsed.steps == null) {
                IncomingTask.NeedsModel(id, command)
            } else {
                IncomingTask.Ready(id, parsed.steps)
            }
        }
        return null
    }
}
