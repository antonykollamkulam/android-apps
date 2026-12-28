package app.phoneagent.agent

/** How well a visible label matches the words the person (or the remote assistant) asked to tap. */
object TapMatch {
    private val trailing = Regex("""(?i)\s+(button|icon|tab|link)$""")

    fun score(query: String, label: String, exactOnly: Boolean): Int {
        val q = query.trim()
        val l = label.trim()
        if (q.isEmpty() || l.isEmpty()) return 0
        if (l.equals(q, ignoreCase = true)) return 100
        if (exactOnly) return 0
        val stripped = trailing.replace(q, "").trim()
        if (l.equals(stripped, ignoreCase = true)) return 95
        if (l.contains(stripped, ignoreCase = true)) return 80
        if (stripped.contains(l, ignoreCase = true) && l.length >= 2) return 70
        return 0
    }
}
