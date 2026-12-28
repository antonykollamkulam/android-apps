package app.phoneagent.agent

import java.io.Reader

/** Text seen so far, so a provider that resends the whole reply still yields only the new part. */
class DeltaText {
    private val seen = StringBuilder()

    fun accept(chunk: String): String {
        if (chunk.isEmpty()) return ""
        if (seen.length >= 2 && chunk.length > seen.length && chunk.startsWith(seen.toString())) {
            val delta = chunk.substring(seen.length)
            seen.clear()
            seen.append(chunk)
            return delta
        }
        seen.append(chunk)
        return chunk
    }
}

/** Server-sent events, delivered as each event's data finishes, not when the connection closes. */
class SseEvents {
    private val line = StringBuilder()
    private val data = StringBuilder()

    fun push(chunk: String, onEvent: (String) -> Unit) {
        for (ch in chunk) {
            if (ch == '\n') {
                endLine(onEvent)
            } else {
                line.append(ch)
            }
        }
    }

    fun finish(onEvent: (String) -> Unit) {
        if (line.isNotEmpty()) endLine(onEvent)
        flush(onEvent)
    }

    private fun endLine(onEvent: (String) -> Unit) {
        val text = line.toString().trimEnd('\r')
        line.clear()
        if (text.isEmpty()) {
            flush(onEvent)
            return
        }
        if (!text.startsWith("data:")) return
        val payload = text.removePrefix("data:").trim()
        if (payload.isEmpty()) return
        if (data.isNotEmpty()) data.append('\n')
        data.append(payload)
    }

    private fun flush(onEvent: (String) -> Unit) {
        if (data.isEmpty()) return
        val payload = data.toString()
        data.clear()
        onEvent(payload)
    }
}

object StreamDeltas {
    fun accept(provider: Provider, eventData: String, carry: DeltaText): String {
        return when (provider) {
            Provider.GEMINI -> ModelReplies.deltaFromGemini(eventData)?.let { carry.accept(it) }.orEmpty()
            Provider.CLAUDE -> ModelReplies.deltaFromClaude(eventData).orEmpty()
            else -> ModelReplies.deltaFromChat(eventData).orEmpty()
        }
    }
}

object StreamPump {
    fun pump(reader: Reader, provider: Provider, cancelled: () -> Boolean, onDelta: (String) -> Unit) {
        val events = SseEvents()
        val carry = DeltaText()
        val buf = CharArray(256)
        while (!cancelled()) {
            val n = reader.read(buf)
            if (n < 0) break
            events.push(String(buf, 0, n)) { data ->
                val delta = StreamDeltas.accept(provider, data, carry)
                if (delta.isNotEmpty()) onDelta(delta)
            }
        }
        if (!cancelled()) {
            events.finish { data ->
                val delta = StreamDeltas.accept(provider, data, carry)
                if (delta.isNotEmpty()) onDelta(delta)
            }
        }
    }
}
