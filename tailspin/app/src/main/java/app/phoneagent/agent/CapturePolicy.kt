package app.phoneagent.agent

/**
 * A full screenshot is only for a screen whose accessibility tree is empty.
 * Anything the tree already describes stays on the phone.
 */
object CapturePolicy {
    fun shouldCapture(nodeCount: Int): Boolean = nodeCount <= 0
}
