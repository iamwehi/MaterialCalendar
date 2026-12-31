package app.materialcalendar.data

/** 9:00 on the day itself, for an all-day event. */
const val SAME_MORNING = -9 * 60

private val TIMED = listOf(0, 5, 10, 30, 60, DAY_MINUTES)

/** The same morning, the evening before, the morning before and the morning a week before. */
private val ALL_DAY = listOf(SAME_MORNING, 6 * 60, DAY_MINUTES + SAME_MORNING, 7 * DAY_MINUTES + SAME_MORNING)

/** The reminders that the editor offers. Any other that the event came with stays among them. */
fun reminderChoices(draft: Draft): List<Int> {
    val before = draft.original?.takeIf { it.allDay == draft.allDay }?.reminders.orEmpty()
    return ((if (draft.allDay) ALL_DAY else TIMED) + before + draft.reminders).distinct().sorted()
}

fun Clock.reminder(minutes: Int, allDay: Boolean): String {
    if (allDay) {
        val at = time(Math.floorMod(-minutes, DAY_MINUTES))
        return when (val days = -Math.floorDiv(-minutes, DAY_MINUTES)) {
            0 -> "On the day, $at"
            1 -> "The day before, $at"
            7 -> "A week before, $at"
            else -> if (days > 0) "$days days before, $at" else plural(-days, "day") + " after, $at"
        }
    }
    if (minutes == 0) return "At the start"
    val length = Math.abs(minutes)
    val text = listOfNotNull(
        (length / DAY_MINUTES).takeIf { it > 0 }?.let { plural(it, "day") },
        (length % DAY_MINUTES / 60).takeIf { it > 0 }?.let { plural(it, "hour") },
        (length % 60).takeIf { it > 0 }?.let { "$it min" },
    ).joinToString(" ")
    return text + if (minutes > 0) " before" else " after the start"
}
