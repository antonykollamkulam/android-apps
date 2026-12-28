package app.phoneagent.agent

import org.json.JSONArray
import org.json.JSONObject

fun interface ModelGateway {
    /** Returns the model text. Must not log the key. */
    fun complete(provider: Provider, apiKey: String, prompt: String): String
}

sealed class Plan {
    data class Ready(val steps: List<Step>, val viaModel: Boolean) : Plan()
    data class NeedKey(val message: String) : Plan()
    data class Failed(val message: String) : Plan()

    /** The model reply is streamed. Each finished line runs before the rest arrives. */
    data class Stream(val prompt: String) : Plan()
}

/**
 * A request the grammar already understands never calls a model.
 * Anything else needs the selected provider and that provider's own key.
 */
class RequestPlanner(private val gateway: ModelGateway) {
    fun plan(
        command: String,
        provider: Provider,
        apiKey: String?,
        screen: String?,
        instructions: String,
        lastResult: String? = null,
    ): Plan {
        val local = CommandParser.parse(command)
        if (local.steps != null) return Plan.Ready(local.steps, viaModel = false)
        if (apiKey.isNullOrBlank()) {
            return Plan.NeedKey(
                "That is not a simple command, and no ${provider.label} key is saved. " +
                    "Open Model, pick Gemini, Grok, OpenAI, or Claude, and save your own key. " +
                    "Tailspin does not sign you up for a paid plan. " +
                    "Scroll, back, home, and the phone features you turned on do not need a key.",
            )
        }
        val raw = try {
            gateway.complete(provider, apiKey, PromptContext.prompt(command, screen, lastResult, instructions))
        } catch (e: Exception) {
            return Plan.Failed(e.message ?: "The model could not be reached.")
        }
        val parsed = ModelReplies.commands(raw)
        return if (parsed.steps == null) {
            Plan.Failed(parsed.error ?: "The model did not return a command Tailspin can run.")
        } else {
            Plan.Ready(parsed.steps, viaModel = true)
        }
    }
}

object ModelReplies {
    fun commands(text: String): ParseResult {
        val cleaned = text.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("```") }
            .joinToString("\n")
        val whole = CommandParser.parse(cleaned)
        if (whole.steps != null) return whole
        val steps = ArrayList<Step>()
        for (line in cleaned.lines()) {
            val bare = line.removePrefix("- ").removePrefix("* ").trim()
            if (bare.isEmpty()) continue
            val one = CommandParser.one(bare) ?: continue
            steps.add(one)
        }
        return if (steps.isEmpty()) {
            ParseResult(null, "The model did not return a command Tailspin can run.")
        } else {
            ParseResult(steps, null)
        }
    }

    fun textFromChatCompletions(json: String): String? = try {
        val root = JSONObject(json)
        val choices = root.optJSONArray("choices") ?: return null
        val message = choices.optJSONObject(0)?.optJSONObject("message") ?: return null
        message.optString("content").ifBlank { null }
    } catch (_: Exception) {
        null
    }

    /** One piece of a streaming chat completion. `[DONE]` and empty deltas are ignored; whitespace/newlines are preserved. */
    fun deltaFromChat(json: String): String? {
        return try {
            if (json == "[DONE]") return null
            val choices = JSONObject(json).optJSONArray("choices") ?: return null
            val delta = choices.optJSONObject(0)?.optJSONObject("delta") ?: return null
            if (delta.isNull("content")) return null
            delta.optString("content").ifEmpty { null }
        } catch (_: Exception) {
            null
        }
    }

    /** One piece of a streaming Claude message. Preserves whitespace and newline tokens. */
    fun deltaFromClaude(json: String): String? {
        return try {
            val root = JSONObject(json)
            if (root.optString("type") != "content_block_delta") return null
            val delta = root.optJSONObject("delta") ?: return null
            if (delta.optString("type") != "text_delta") return null
            if (delta.isNull("text")) return null
            delta.optString("text").ifEmpty { null }
        } catch (_: Exception) {
            null
        }
    }

    fun textFromClaude(json: String): String? = try {
        val content = JSONObject(json).optJSONArray("content")
        if (content == null) {
            null
        } else {
            val parts = ArrayList<String>()
            for (i in 0 until content.length()) {
                val block = content.optJSONObject(i) ?: continue
                if (block.optString("type") == "text") parts.add(block.optString("text"))
            }
            parts.joinToString("\n").ifBlank { null }
        }
    } catch (_: Exception) {
        null
    }

    fun textFromGemini(json: String): String? = try {
        val candidates = JSONObject(json).optJSONArray("candidates") ?: return null
        val parts = candidates.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?: JSONArray()
        val texts = ArrayList<String>()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            if (part.optBoolean("thought", false)) continue
            val t = part.optString("text")
            if (t.isNotEmpty()) texts.add(t)
        }
        texts.joinToString("\n").ifBlank { null }
    } catch (_: Exception) {
        null
    }

    /** One piece of a streaming Gemini SSE event. Preserves whitespace/newlines and skips thought parts. */
    fun deltaFromGemini(json: String): String? = try {
        val candidates = JSONObject(json).optJSONArray("candidates") ?: return null
        val parts = candidates.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?: JSONArray()
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            if (part.optBoolean("thought", false)) continue
            val t = part.optString("text")
            if (t.isNotEmpty()) sb.append(t)
        }
        sb.toString().ifEmpty { null }
    } catch (_: Exception) {
        null
    }

    private val doneRe = Regex("""^done(?:\s*[:\-]?\s*(.*))?$""", RegexOption.IGNORE_CASE)
    private val askRe = Regex("""^ask(?:\s*[:\-]?\s*(.+))$""", RegexOption.IGNORE_CASE)
    private val waitRe = Regex("""^wait(?:\s+(\d+))?$""", RegexOption.IGNORE_CASE)

    /** Parses a streamed model control line that isn't a local phone grammar command. */
    fun directive(line: String): ModelDirective? {
        val text = line.trim()
        if (text.isEmpty()) return null
        doneRe.matchEntire(text)?.let {
            val summary = it.groupValues[1].trim().ifBlank { "Done." }
            return ModelDirective.Done(summary)
        }
        askRe.matchEntire(text)?.let {
            val question = it.groupValues[1].trim()
            if (question.isNotEmpty()) return ModelDirective.Ask(question)
        }
        waitRe.matchEntire(text)?.let {
            val raw = it.groupValues[1].toLongOrNull()
            val ms = when {
                raw == null -> 1_000L
                raw <= 10L -> raw * 1_000L
                else -> raw
            }.coerceIn(200L, 5_000L)
            return ModelDirective.Wait(ms)
        }
        return null
    }
}

sealed class ModelDirective {
    data class Done(val summary: String) : ModelDirective()
    data class Ask(val question: String) : ModelDirective()
    data class Wait(val ms: Long) : ModelDirective()
}
