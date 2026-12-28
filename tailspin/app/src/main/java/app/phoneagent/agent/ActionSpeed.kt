package app.phoneagent.agent

/** How long Phone Agent waits after an action before the next one. */
object ActionSpeed {
    const val DELIBERATE = "deliberate"
    const val BALANCED = "balanced"
    const val FAST = "fast"

    fun settleMs(speed: String?): Long = when (speed) {
        FAST -> 80L
        DELIBERATE -> 700L
        else -> 300L
    }
}
