package app.phoneagent.agent

/**
 * Times from the end of speech (or the Run tap) to the reply and the first action.
 * A negative gap means it started before speech ended.
 */
class ReplyClock {
    @Volatile
    var endAt: Long = 0L

    @Volatile
    var queuedAt: Long = 0L

    @Volatile
    var spokenAt: Long = 0L

    @Volatile
    var actionAt: Long = 0L

    fun reset(end: Long) {
        endAt = end
        queuedAt = 0L
        spokenAt = 0L
        actionAt = 0L
    }

    fun markQueued(at: Long) {
        if (queuedAt == 0L) queuedAt = at
    }

    fun markSpoken(at: Long) {
        if (spokenAt == 0L) spokenAt = at
    }

    fun markAction(at: Long) {
        if (actionAt == 0L) actionAt = at
    }

    fun line(): String {
        if (endAt == 0L) return ""
        val parts = ArrayList<String>()
        if (queuedAt != 0L) parts.add("reply queued ${gap(queuedAt)}")
        if (spokenAt != 0L) parts.add("spoken ${gap(spokenAt)}")
        if (actionAt != 0L) parts.add("action ${gap(actionAt)}")
        return parts.joinToString(", ")
    }

    private fun gap(at: Long): String {
        val delta = at - endAt
        return if (delta < 0) "${-delta}ms before speech end" else "${delta}ms"
    }
}
