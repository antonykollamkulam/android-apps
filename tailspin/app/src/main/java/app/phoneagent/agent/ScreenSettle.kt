package app.phoneagent.agent

/**
 * After an app opens, continue once its window is up and the screen has gone quiet.
 * There is no fixed pause before that window exists. [BUSY_CAP_MS] only stops an animation
 * from holding the next step after the window is already visible. [CAP_MS] is only the
 * give-up time when the window never appears.
 */
object ScreenSettle {
    const val QUIET_MS = 80L
    const val BUSY_CAP_MS = 400L
    const val CAP_MS = 15_000L

    fun ready(visible: Boolean, quietMs: Long, sinceVisibleMs: Long): Boolean {
        if (!visible) return false
        if (quietMs >= QUIET_MS) return true
        return sinceVisibleMs >= BUSY_CAP_MS
    }
}
