package app.phoneagent.agent

import app.phoneagent.perception.Bounds

/**
 * Keeps the previous screen and returns only what changed.
 * Password text is never part of a node label, so it cannot be sent or logged from here.
 */
object ChangedRegion {
    data class Node(
        val key: String,
        val label: String,
        val bounds: Bounds,
        val checked: Boolean,
    )

    data class Diff(
        val changedCount: Int,
        val totalCount: Int,
        val changedChars: Int,
        val fullChars: Int,
        val nothingRelevant: Boolean,
        val fullScreen: Boolean,
        val crop: Bounds?,
        val labels: List<String>,
    )

    fun diff(previous: List<Node>?, current: List<Node>, width: Int, height: Int): Diff {
        val fullChars = current.sumOf { it.label.length }
        if (previous == null) {
            return Diff(
                changedCount = current.size,
                totalCount = current.size,
                changedChars = fullChars,
                fullChars = fullChars,
                nothingRelevant = false,
                fullScreen = true,
                crop = if (width > 0 && height > 0) Bounds(0, 0, width, height) else null,
                labels = current.map { it.label }.filter { it.isNotBlank() },
            )
        }
        val before = previous.associateBy { it.key }
        val changed = ArrayList<Node>()
        for (node in current) {
            val old = before[node.key]
            if (old == null || !same(old, node)) changed.add(node)
        }
        for (old in previous) {
            if (current.none { it.key == old.key }) changed.add(old)
        }
        if (changed.isEmpty()) {
            return Diff(0, current.size, 0, fullChars, true, false, null, emptyList())
        }
        val crop = cropOf(changed.map { it.bounds }, width, height)
        val full = crop != null && width > 0 && height > 0 &&
            crop.left == 0 && crop.top == 0 && crop.right == width && crop.bottom == height
        val labels = if (full || crop == null) {
            current.map { it.label }.filter { it.isNotBlank() }
        } else {
            current.filter { it.bounds.intersects(crop) || crop.contains(it.bounds) }
                .map { it.label }
                .filter { it.isNotBlank() }
        }
        return Diff(
            changedCount = changed.size,
            totalCount = current.size,
            changedChars = labels.sumOf { it.length },
            fullChars = fullChars,
            nothingRelevant = false,
            fullScreen = full,
            crop = crop,
            labels = labels,
        )
    }

    fun stats(diff: Diff, diffMs: Long): String {
        val saved = (diff.fullChars - diff.changedChars).coerceAtLeast(0)
        return "region nodes ${diff.changedCount}/${diff.totalCount}, text ${diff.changedChars} vs ${diff.fullChars} chars, saved $saved chars, diff ${diffMs}ms"
    }

    private fun same(a: Node, b: Node): Boolean {
        if (a.label != b.label || a.checked != b.checked) return false
        return kotlin.math.abs(a.bounds.left - b.bounds.left) <= 4 &&
            kotlin.math.abs(a.bounds.top - b.bounds.top) <= 4 &&
            kotlin.math.abs(a.bounds.right - b.bounds.right) <= 4 &&
            kotlin.math.abs(a.bounds.bottom - b.bounds.bottom) <= 4
    }

    private fun cropOf(rects: List<Bounds>, width: Int, height: Int): Bounds? {
        val usable = rects.filter { !it.isEmpty }
        if (usable.isEmpty() || width <= 0 || height <= 0) return null
        val padX = (width * 0.08f).toInt()
        val padY = (height * 0.08f).toInt()
        val padded = Bounds(
            usable.minOf { it.left } - padX,
            usable.minOf { it.top } - padY,
            usable.maxOf { it.right } + padX,
            usable.maxOf { it.bottom } + padY,
        ).clippedTo(width, height)
        val area = (padded.right - padded.left).toLong() * (padded.bottom - padded.top)
        val full = width.toLong() * height
        if (full == 0L || area * 10 >= full * 6) return Bounds(0, 0, width, height)
        return padded
    }
}
