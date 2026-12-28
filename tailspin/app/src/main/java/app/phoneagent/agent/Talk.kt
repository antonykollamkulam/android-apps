package app.phoneagent.agent

/** Short spoken lines. Timing and payload numbers stay on screen. */
object Talk {
    fun ack(command: String): String {
        val trip = TrainBooking.parse(command)
        if (trip != null && trip.destination.isNullOrBlank()) return "Where?"
        if (trip != null) return "Looking up trains."
        if (SpeechAddress.isStop(command)) return "Stopped."
        val step = CommandParser.parse(command).steps?.firstOrNull()
        return when (step?.op) {
            "open" -> "Opening ${step.app}."
            "tap" -> "Tapping."
            "type" -> "Typing."
            "scroll" -> "Scrolling."
            "back" -> "Going back."
            "home" -> "Going home."
            "swipe" -> "Swiping."
            "describe", "screenshot" -> "Looking."
            "feature" -> "Doing that."
            "clear", "erase" -> "Cleared."
            "guide" -> "There."
            else -> "On it."
        }
    }

    fun reply(message: String): String {
        val line = message.lineSequence()
            .map { it.trim() }
            .firstOrNull { kept(it) }
            .orEmpty()
        return line.take(90)
    }

    private fun kept(line: String): Boolean {
        if (line.isEmpty()) return false
        if (line.startsWith("region ")) return false
        if (line.startsWith("payload ")) return false
        if (line.startsWith("reply ") || line.startsWith("spoken ") || line.startsWith("action ")) return false
        if (line.contains(" observe ") && line.contains("ms")) return false
        return true
    }
}
