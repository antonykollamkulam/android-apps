package app.phoneagent.agent

/**
 * Spoken text is used only when it is addressed to Tailspin.
 * A button press counts as addressing it. Side remarks and one-word chatter do not.
 */
object SpeechAddress {
    private val wake = Regex("""(?i)^(?:hey\s+|ok\s+)?tailspin\b[,:]?\s*(.*)$""")
    private val chatter = Regex(
        """(?i)^(yeah|yep|yes|no|ok|okay|uh+|um+|hmm+|hello|hi|hey|what|huh|thanks|thank you|sorry|right|sure|cool|nice|wow|i don't know|i dont know)[.!?]*$""",
    )
    private val aside = Regex("""(?i)^(did you|are you|how are you|what's up|whats up|what do you want)\b""")

    fun isStop(transcript: String): Boolean {
        val text = typed(transcript).trim().lowercase().trimEnd('.', '!')
        return text == "stop" || text == "please stop"
    }

    /** A short reply while Tailspin is waiting for a place name. Chatter is not a place. */
    fun placeName(transcript: String): String? {
        val text = typed(transcript).trim()
        if (text.length < 2 || isStop(text) || chatter.matches(text) || aside.containsMatchIn(text)) return null
        return text
    }

    /**
     * A reply while Tailspin waits for the answer to its own "ask" question.
     * Short replies such as "yes", "no", "ok" or "sure" are answers here, not chatter.
     */
    fun answerReply(transcript: String): String? {
        val text = typed(transcript).trim()
        if (text.isEmpty() || isStop(text)) return null
        return text
    }

    /** Text the person typed and submitted. The wake word is optional. */
    fun typed(transcript: String): String {
        val text = transcript.trim()
        return wake.matchEntire(text)?.groupValues?.get(1)?.trim()?.ifBlank { text } ?: text
    }

    /**
     * Text from the microphone after they opened listening.
     * Null means it was not a request and must not be run.
     */
    fun spoken(transcript: String): String? {
        val text = transcript.trim()
        if (text.isEmpty()) return null
        val named = wake.matchEntire(text)
        if (named != null) return named.groupValues[1].trim().ifBlank { null }
        if (CommandParser.parse(text).steps != null) return text
        if (chatter.matches(text) || aside.containsMatchIn(text)) return null
        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return if (words.size >= 3) text else null
    }
}
