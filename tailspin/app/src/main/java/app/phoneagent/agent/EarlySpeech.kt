package app.phoneagent.agent

/** The first step that can start while the person is still talking. */
object EarlySpeech {
    private val safe = setOf("scroll", "back", "home", "feature", "clear", "open", "stop")

    fun firstSafe(command: String): String? {
        val steps = CommandParser.parse(command).steps ?: return null
        if (steps.size != 1) return null
        val step = steps.first()
        if (step.op !in safe) return null
        if (SensitiveAction.requiresConfirmation(step.text.orEmpty())) return null
        if (SensitiveAction.requiresConfirmation(step.app.orEmpty())) return null
        return command.trim()
    }
}
