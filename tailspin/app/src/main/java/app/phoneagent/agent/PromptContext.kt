package app.phoneagent.agent

/**
 * What a model call is allowed to contain: the new request, the changed region, and the last result.
 * Unchanged screens are not included.
 */
object PromptContext {
    fun build(request: String, region: String?, lastResult: String?): String {
        val last = lastResult
            ?.lineSequence()
            ?.map { it.trim() }
            ?.firstOrNull { it.isNotEmpty() && !it.startsWith("region ") && !it.contains(" observe ") }
            ?.take(80)
            .orEmpty()
        val changed = if (region.isNullOrBlank()) "none" else region
        return "Request: ${request.trim().take(180)}\nLast: $last\nChanged:\n$changed"
    }

    fun prompt(request: String, region: String?, lastResult: String?, instructions: String): String {
        val notes = instructions.trim().take(120)
        val note = if (notes.isEmpty()) "" else "Note: $notes\n"
        return "One command per line, each line ended with a newline: open, tap, type, scroll up, scroll down, back, home. No explanation.\n" +
            note +
            build(request, region, lastResult)
    }

    fun bytes(request: String, region: String?, lastResult: String?, instructions: String): Int =
        prompt(request, region, lastResult, instructions).toByteArray(Charsets.UTF_8).size
}
