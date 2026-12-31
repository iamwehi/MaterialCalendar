package app.materialcalendar.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** What the editor holds. */
data class Draft(
    /** The event or task being changed. Null for a new one. */
    val id: Long? = null,
    /** Set when only one occurrence of the series [id] is changed: the provider's name for it. */
    val instance: Long? = null,
    val task: Boolean = false,
    val title: String = "",
    val sourceId: Long? = null,
    val allDay: Boolean = false,
    val start: LocalDateTime,
    val end: LocalDateTime = start.plusHours(1),
    /** Tasks only: whether the day and the time of [start] count. */
    val hasDay: Boolean = true,
    val hasTime: Boolean = false,
    val repeat: Repeat = Repeat.Never,
    /** The rule that came from the server, kept unless the user picks another repeat. */
    val rule: String? = null,
    /** False for a single changed occurrence, which cannot repeat by itself. */
    val canRepeat: Boolean = true,
    /** False when moving to another calendar would lose something. */
    val canMove: Boolean = true,
    val place: String = "",
    val notes: String = "",
    /** Events only: minutes before the start. For an all-day event the start is midnight, so a negative one is later that day. */
    val reminders: Set<Int> = emptySet(),
    val original: Draft? = null,
) {
    val isNew get() = id == null

    val endsBeforeStart
        get() = !task && if (allDay) end.toLocalDate() < start.toLocalDate() else end < start

    fun withStartDay(day: LocalDate): Draft = moveStart(start.toLocalTime().atDate(day))
    fun withStartTime(time: LocalTime): Draft = moveStart(start.toLocalDate().atTime(time))

    /** A reminder means something else without a time, so another takes its place. */
    fun withAllDay(on: Boolean): Draft = if (on == allDay) this else copy(
        allDay = on,
        reminders = when {
            original != null && original.allDay == on -> original.reminders
            reminders.isEmpty() -> reminders
            else -> setOf(if (on) SAME_MORNING else 10)
        },
    )

    /** The event keeps its length when its start moves. */
    private fun moveStart(to: LocalDateTime) = copy(start = to, end = end.plus(java.time.Duration.between(start, to)))

    /** The rule to save. */
    fun ruleToSave(): String? {
        val before = original
        val untouched = before != null && before.repeat == repeat && before.start.toLocalDate() == start.toLocalDate()
        return if (repeat == Repeat.Custom || (untouched && repeat != Repeat.Never)) rule?.let { matchUntil(it, if (task) !hasTime else allDay) } else repeat.rule()
    }

    /** A weekday repeat cannot start in a weekend, so it starts on the Monday after. */
    fun settled(): Draft {
        if (repeat != Repeat.Weekdays) return this
        return when (start.dayOfWeek) {
            DayOfWeek.SATURDAY -> withStartDay(start.toLocalDate().plusDays(2))
            DayOfWeek.SUNDAY -> withStartDay(start.toLocalDate().plusDays(1))
            else -> this
        }
    }
}
