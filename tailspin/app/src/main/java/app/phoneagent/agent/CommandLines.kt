package app.phoneagent.agent

/** Turns a streamed model reply into command lines as soon as each line is complete. */
class LineBuffer {
    private val pending = StringBuilder()

    fun push(delta: String): List<String> {
        if (delta.isEmpty()) return emptyList()
        pending.append(delta)
        val ready = ArrayList<String>()
        while (true) {
            val breakAt = pending.indexOf('\n')
            if (breakAt < 0) break
            val raw = pending.substring(0, breakAt)
            pending.delete(0, breakAt + 1)
            val line = CommandLines.clean(raw)
            if (line.isNotEmpty()) ready.add(line)
        }
        return ready
    }

    fun finish(): List<String> {
        val line = CommandLines.clean(pending.toString())
        pending.clear()
        return if (line.isEmpty()) emptyList() else listOf(line)
    }
}

object CommandLines {
    private val number = Regex("""^\d+[\).\]]\s+""")

    fun clean(raw: String): String {
        var line = raw.trim().trimEnd('\r')
        if (line.isEmpty() || line.startsWith("```")) return ""
        line = line.removePrefix("- ").removePrefix("* ").trim()
        line = number.replace(line, "")
        return line.trim().trimEnd('.')
    }
}
