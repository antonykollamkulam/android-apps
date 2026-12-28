package app.phoneagent.agent

/**
 * The last allowed screen, kept on the phone so the next model call sends only the change.
 * Labels never include password field contents.
 */
object ScreenMemory {
    var labels: List<String> = emptyList()
        private set
    var modelText: String = ""
        private set
    var stats: String = ""
        private set
    var nothingRelevant: Boolean = false
        private set

    private val previous = HashMap<String, List<ChangedRegion.Node>>()

    fun previous(packageName: String): List<ChangedRegion.Node>? = previous[packageName]

    fun remember(
        packageName: String,
        nodes: List<ChangedRegion.Node>,
        diff: ChangedRegion.Diff,
        diffMs: Long,
        lines: List<ScreenDigest.Line>,
        treeChars: Int,
    ) {
        previous[packageName] = nodes
        labels = lines.map { it.label }.filter { it.isNotBlank() && it != "password field" }
        modelText = ScreenDigest.text(lines)
        nothingRelevant = diff.nothingRelevant
        val saved = (treeChars - modelText.length).coerceAtLeast(0)
        stats = ChangedRegion.stats(diff, diffMs) +
            ", tree $treeChars chars, sent ${modelText.length} chars, saved $saved chars"
    }

    fun clear() {
        labels = emptyList()
        modelText = ""
        stats = ""
        nothingRelevant = false
        previous.clear()
    }
}
