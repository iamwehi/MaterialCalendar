package app.materialcalendar.ui

import app.materialcalendar.data.Slot

/** Where a timed entry goes in its column: a share of the width, after an indent in dp. */
data class Placed(
    val slot: Slot,
    val from: Float,
    val part: Float,
    val inset: Int,
    /** Minute at which the title can start, when a shorter event lies over the top. 0 for the top itself. */
    val push: Int,
)

/** Minute at which a later event starts to cover this one, below its title. Null when nothing does. */
fun Placed.coveredFrom(all: List<Placed>): Int? = all.dropWhile { it !== this }.drop(1)
    .filter { it.slot.start > slot.start + push && it.slot.start < slot.end && it.from < from + part && from < it.from + it.part }
    .minOfOrNull { it.slot.start }

/**
 * Later events lie over earlier ones, indented, once the earlier title is clear.
 * Only events that start together share the width.
 *
 * @param clear minutes that a title takes
 * @param step indent in dp for each event underneath
 * @param narrow in narrow columns a longer event stays whole behind a shorter one, and its title moves below it
 */
fun layer(slots: List<Slot>, clear: Float, step: Int, narrow: Boolean): List<Placed> {
    val out = mutableListOf<Placed>()
    val rest = slots.toMutableList()
    while (rest.isNotEmpty()) {
        val lead = rest.first()
        // The lead always joins its own group, also when it has no length.
        val group = rest.filterIndexed { i, it -> i == 0 || (it.start < lead.start + clear && it.start < lead.end) }
        rest.removeAll { slot -> group.any { it === slot } }

        val under = out.filter { it.slot.end > lead.start }
        var from = 0f
        var part = 1f
        var inset = 0
        if (under.isNotEmpty()) {
            val left = under.minOf { it.from }
            val right = under.maxOf { it.from + it.part }
            when {
                left > 0.3f -> part = left
                right < 0.7f -> { from = right; part = 1 - right }
                else -> inset = under.maxOf { it.inset } + step
            }
        }
        val long = group.sortedByDescending { it.end }
        if (narrow && long.zipWithNext().all { (a, b) -> a.end - b.end >= clear }) {
            long.forEachIndexed { i, slot ->
                out += Placed(slot, from, part, inset + i * step, long.getOrNull(i + 1)?.let { it.end - slot.start } ?: 0)
            }
        } else {
            group.forEachIndexed { i, slot -> out += Placed(slot, from + part * i / group.size, part / group.size, inset, 0) }
        }
    }
    return out
}
