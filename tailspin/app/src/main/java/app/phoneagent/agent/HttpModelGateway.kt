package app.phoneagent.agent

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicReference

/**
 * Calls the provider the person picked. The key is a header, never part of the URL, and nothing
 * from this call is written to the log. A failure here is not proof the provider works or does not.
 */
class HttpModelGateway : ModelGateway {
    private val current = AtomicReference<HttpURLConnection?>(null)

    @Volatile
    private var cancelled = false

    /** Unblocks a call that is stuck on the network. The next task starts clean. */
    fun cancel() {
        cancelled = true
        current.getAndSet(null)?.disconnect()
    }

    fun reset() {
        cancelled = false
    }

    override fun complete(provider: Provider, apiKey: String, prompt: String): String {
        if (cancelled) throw IllegalStateException("Stopped.")
        val url = when (provider) {
            Provider.GEMINI ->
                "https://generativelanguage.googleapis.com/v1beta/models/${provider.wiredModel}:generateContent"
            Provider.OPENAI -> "https://api.openai.com/v1/chat/completions"
            Provider.GROK -> "https://api.x.ai/v1/chat/completions"
            Provider.CLAUDE -> "https://api.anthropic.com/v1/messages"
        }
        val body = when (provider) {
            Provider.GEMINI -> JSONObject()
                .put(
                    "generationConfig",
                    JSONObject()
                        .put("maxOutputTokens", 256)
                        .put("thinkingConfig", JSONObject().put("thinkingBudget", 0)),
                )
                .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                .toString()
            Provider.CLAUDE -> JSONObject()
                .put("model", provider.wiredModel)
                .put("max_tokens", 256)
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
                .toString()
            else -> JSONObject()
                .put("model", provider.wiredModel)
                .put("max_tokens", 256)
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
                .toString()
        }
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 40_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            when (provider) {
                Provider.GEMINI -> setRequestProperty("x-goog-api-key", apiKey)
                Provider.CLAUDE -> {
                    setRequestProperty("x-api-key", apiKey)
                    setRequestProperty("anthropic-version", "2023-06-01")
                }
                else -> setRequestProperty("Authorization", "Bearer $apiKey")
            }
        }
        current.set(connection)
        try {
            if (cancelled) throw IllegalStateException("Stopped.")
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            if (cancelled) throw IllegalStateException("Stopped.")
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("${provider.label} returned HTTP $code.")
            return when (provider) {
                Provider.GEMINI -> ModelReplies.textFromGemini(text)
                Provider.CLAUDE -> ModelReplies.textFromClaude(text)
                else -> ModelReplies.textFromChatCompletions(text)
            } ?: throw IllegalStateException("${provider.label} returned no text.")
        } finally {
            current.compareAndSet(connection, null)
            connection.disconnect()
        }
    }

    /**
     * Reads the provider's event stream and calls [onDelta] with new text as it arrives.
     * The caller runs a command line before this returns the rest of the reply.
     */
    fun stream(provider: Provider, apiKey: String, prompt: String, onDelta: (String) -> Unit) {
        if (cancelled) throw IllegalStateException("Stopped.")
        val (connection, body) = openStream(provider, apiKey, prompt)
        current.set(connection)
        try {
            if (cancelled) throw IllegalStateException("Stopped.")
            connection.outputStream.use { it.write(body) }
            if (cancelled) throw IllegalStateException("Stopped.")
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("${provider.label} returned HTTP $code.")
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                StreamPump.pump(reader, provider, { cancelled }, onDelta)
            }
        } catch (e: Exception) {
            if (cancelled) throw IllegalStateException("Stopped.")
            throw e
        } finally {
            current.compareAndSet(connection, null)
            connection.disconnect()
        }
    }

    private fun openStream(provider: Provider, apiKey: String, prompt: String): Pair<HttpURLConnection, ByteArray> {
        val url = when (provider) {
            Provider.GEMINI ->
                "https://generativelanguage.googleapis.com/v1beta/models/${provider.wiredModel}:streamGenerateContent?alt=sse"
            Provider.OPENAI -> "https://api.openai.com/v1/chat/completions"
            Provider.GROK -> "https://api.x.ai/v1/chat/completions"
            Provider.CLAUDE -> "https://api.anthropic.com/v1/messages"
        }
        val body = when (provider) {
            Provider.GEMINI -> JSONObject()
                .put(
                    "generationConfig",
                    JSONObject()
                        .put("maxOutputTokens", 256)
                        .put("thinkingConfig", JSONObject().put("thinkingBudget", 0)),
                )
                .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                .toString()
            Provider.CLAUDE -> JSONObject()
                .put("model", provider.wiredModel)
                .put("max_tokens", 256)
                .put("stream", true)
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
                .toString()
            else -> JSONObject()
                .put("model", provider.wiredModel)
                .put("max_tokens", 256)
                .put("stream", true)
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
                .toString()
        }
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 40_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "text/event-stream")
            when (provider) {
                Provider.GEMINI -> setRequestProperty("x-goog-api-key", apiKey)
                Provider.CLAUDE -> {
                    setRequestProperty("x-api-key", apiKey)
                    setRequestProperty("anthropic-version", "2023-06-01")
                }
                else -> setRequestProperty("Authorization", "Bearer $apiKey")
            }
        }
        return connection to body.toByteArray(Charsets.UTF_8)
    }
}
