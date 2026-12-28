package app.phoneagent.agent

/**
 * Local timings for one task. The step name is the action (open, tap, back), never the text
 * that was typed and never a remote key.
 */
class TimingLog {
    data class Row(
        val step: String,
        val observeMs: Long,
        val decideMs: Long,
        val actMs: Long,
        val settleMs: Long,
        val confirmMs: Long = 0,
    )

    private val rows = ArrayList<Row>()

    fun add(row: Row) {
        rows.add(row)
    }

    fun summary(): String {
        if (rows.isEmpty()) return ""
        return rows.joinToString("\n") { row ->
            val confirm = if (row.confirmMs > 0) ", confirm ${row.confirmMs}ms" else ""
            "${row.step} observe ${row.observeMs}ms, decide ${row.decideMs}ms, act ${row.actMs}ms, settle ${row.settleMs}ms$confirm"
        }
    }
}
