package app.phoneagent.agent

/**
 * A request to point, circle, or leave a note. These draw on an overlay and do not tap.
 */
object GuideIntent {
    private val where = Regex(
        """^(?:please\s+)?(?:where(?:\s+do\s+i|\s+is|\s+can\s+i)?|how\s+do\s+i|show\s+me(?:\s+where)?|point(?:\s+to)?)\s+(.+)$""",
        RegexOption.IGNORE_CASE,
    )
    private val circle = Regex(
        """^(?:please\s+)?circle\s+(.+)$""",
        RegexOption.IGNORE_CASE,
    )
    private val note = Regex(
        """^(?:please\s+)?(?:note|leave\s+a\s+note)\s+(.+)$""",
        RegexOption.IGNORE_CASE,
    )
    private val clear = Regex(
        """^(?:please\s+)?clear(?:\s+(?:the\s+)?(?:pointer|drawing|drawings|note|marks|mark|overlay))?$""",
        RegexOption.IGNORE_CASE,
    )
    private val leadIn = Regex(
        """^(?:please\s+)?(?:turn\s+on|turn\s+off|enable|disable|open|find|use|the|a|an)\s+""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(chunk: String): Step? {
        val text = chunk.trim()
        if (clear.matches(text)) return Step("clear")
        note.matchEntire(text)?.let { return Step("guide", text = it.groupValues[1].trim(), direction = "note") }
        circle.matchEntire(text)?.let {
            return Step("guide", text = target(it.groupValues[1]), direction = "circle")
        }
        where.matchEntire(text)?.let {
            return Step("guide", text = target(it.groupValues[1]), direction = "point")
        }
        return null
    }

    /** Words to look for on the screen, with the question words removed. */
    fun target(raw: String): String {
        var left = raw.trim().trimEnd('?')
        repeat(3) {
            val next = leadIn.replaceFirst(left, "")
            if (next == left) return@repeat
            left = next.trim()
        }
        return left.ifBlank { raw.trim() }
    }

    /** Commands that are complete as soon as they parse, so speech can start them early. */
    fun isInstant(steps: List<Step>): Boolean {
        if (steps.isEmpty()) return false
        return steps.all { it.op == "scroll" || it.op == "back" || it.op == "home" || it.op == "feature" || it.op == "clear" }
    }
}
