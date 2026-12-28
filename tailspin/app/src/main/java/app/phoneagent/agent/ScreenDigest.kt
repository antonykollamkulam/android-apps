package app.phoneagent.agent

import app.phoneagent.perception.Bounds

/** One visible control, with no password text. */
data class DigestNode(
    val key: String,
    val role: String,
    val label: String,
    val bounds: Bounds,
    val clickable: Boolean,
    val editable: Boolean,
    val checked: Boolean,
    val password: Boolean,
)

/**
 * A short screen description: drop invisible, duplicate, and decorative nodes.
 * Ids are 1, 2, 3. Labels are capped. Password fields keep a fixed label, never their contents.
 */
object ScreenDigest {
    data class Line(
        val id: Int,
        val role: String,
        val label: String,
        val x: Int,
        val y: Int,
        val state: String,
    )

    fun lines(nodes: List<DigestNode>): List<Line> {
        val seen = HashSet<String>()
        val kept = ArrayList<DigestNode>()
        for (node in nodes) {
            if (node.bounds.isEmpty) continue
            val decorative = node.label.isBlank() && !node.clickable && !node.editable &&
                !node.checked && !node.password
            if (decorative) continue
            val stamp = "${node.role}|${node.label}|${node.bounds.left},${node.bounds.top}"
            if (!seen.add(stamp)) continue
            kept.add(node)
        }
        return kept.mapIndexed { index, node ->
            val state = buildString {
                if (node.clickable) append("tap ")
                if (node.editable) append("edit ")
                if (node.checked) append("on ")
                if (node.password) append("secret ")
            }.trim()
            Line(
                id = index + 1,
                role = node.role,
                label = node.label.take(40),
                x = node.bounds.centerX,
                y = node.bounds.centerY,
                state = state,
            )
        }
    }

    fun text(lines: List<Line>): String = lines.joinToString("\n") { line ->
        val label = if (line.label.isBlank()) "" else " \"${line.label}\""
        val state = if (line.state.isBlank()) "" else " ${line.state}"
        "${line.id} ${line.role}$label ${line.x},${line.y}$state"
    }
}
