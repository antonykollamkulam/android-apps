package app.phoneagent.agent

/** Follow-ups that use the last screen, so the person does not have to repeat it. */
object Conversation {
    private val which = Regex(
        """^(?:please\s+)?(?:tap\s+)?(?:the\s+)?(first|second|third|1st|2nd|3rd|that|this)\s+one$""",
        RegexOption.IGNORE_CASE,
    )

    fun target(text: String, labels: List<String>): String? {
        val match = which.matchEntire(text.trim()) ?: return null
        val index = when (match.groupValues[1].lowercase()) {
            "first", "1st" -> 0
            "second", "2nd" -> 1
            "third", "3rd" -> 2
            "that", "this" -> labels.lastIndex
            else -> return null
        }
        if (index < 0) return null
        return labels.getOrNull(index)
    }
}
