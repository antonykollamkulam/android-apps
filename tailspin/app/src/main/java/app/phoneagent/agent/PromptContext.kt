package app.phoneagent.agent

/**
 * What a model call is allowed to contain: the new request, allowed app/feature names,
 * recent step outcomes, and the visible allowed screen (never passwords or disallowed apps).
 */
object PromptContext {
    fun build(
        request: String,
        region: String?,
        lastResult: String?,
        allowedApps: List<String> = emptyList(),
        currentApp: String? = null,
        history: List<String> = emptyList(),
        allowedFeatures: List<String> = emptyList(),
    ): String {
        val last = lastResult
            ?.lineSequence()
            ?.map { it.trim() }
            ?.firstOrNull { it.isNotEmpty() && !it.startsWith("region ") && !it.contains(" observe ") }
            ?.take(80)
            .orEmpty()
        val changed = if (region.isNullOrBlank()) "none" else region
        // A reply to an "ask" question is kept whole; only the original goal is shortened.
        val (goal, reply) = AgentLoop.splitReply(request)
        val sb = StringBuilder()
        sb.append("Request: ").append(goal.trim().take(220))
        if (!reply.isNullOrBlank()) {
            sb.append("\nUser reply: ").append(reply.trim().take(220))
        }
        if (!currentApp.isNullOrBlank()) {
            sb.append("\nFront: ").append(currentApp.take(60))
        }
        if (allowedApps.isNotEmpty()) {
            sb.append("\nAllowed apps: ").append(allowedApps.take(30).joinToString(", "))
        }
        if (allowedFeatures.isNotEmpty()) {
            sb.append("\nAllowed features: ").append(allowedFeatures.take(15).joinToString(", "))
        }
        if (history.isNotEmpty()) {
            sb.append("\nDone so far:\n")
            history.takeLast(6).forEachIndexed { i, entry ->
                sb.append(i + 1).append(". ").append(entry.take(100)).append('\n')
            }
            sb.setLength(sb.length - 1)
        } else {
            sb.append("\nLast: ").append(last)
        }
        sb.append("\nScreen:\n").append(changed)
        return sb.toString()
    }

    fun prompt(request: String, region: String?, lastResult: String?, instructions: String): String =
        prompt(request, region, lastResult, instructions, emptyList(), null, emptyList(), emptyList())

    fun prompt(
        request: String,
        region: String?,
        lastResult: String?,
        instructions: String,
        allowedApps: List<String>,
        currentApp: String?,
        history: List<String>,
        allowedFeatures: List<String> = emptyList(),
    ): String {
        val notes = instructions.trim().take(120)
        val note = if (notes.isEmpty()) "" else "Note: $notes\n"
        return "Control the phone using ONLY allowed apps and features. One command per line, each ended with a newline, no explanation:\n" +
            "open <allowed app> | tap <visible label> | type <text> | scroll up | scroll down | swipe left | swipe right | back | home | wait | done <summary> | ask <question for user>\n" +
            "Stop after opening an app or changing screens so you see the next screen. Use ask for login/OTP or missing details.\n" +
            note +
            build(request, region, lastResult, allowedApps, currentApp, history, allowedFeatures)
    }

    fun bytes(request: String, region: String?, lastResult: String?, instructions: String): Int =
        prompt(request, region, lastResult, instructions).toByteArray(Charsets.UTF_8).size

    fun bytes(
        request: String,
        region: String?,
        lastResult: String?,
        instructions: String,
        allowedApps: List<String>,
        currentApp: String?,
        history: List<String>,
        allowedFeatures: List<String> = emptyList(),
    ): Int = prompt(
        request,
        region,
        lastResult,
        instructions,
        allowedApps,
        currentApp,
        history,
        allowedFeatures,
    ).toByteArray(Charsets.UTF_8).size
}
