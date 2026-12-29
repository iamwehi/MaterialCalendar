package app.materialcalendar.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

const val DAY_MINUTES = 1440

/** The account type that DAVx⁵ registers. Everything this app shows or changes belongs to such an account. */
const val DAVX5_ACCOUNT_TYPE = "bitfire.at.davdroid"

/** A place where entries are kept: a calendar for events, or a task list. */
data class Source(
    val id: Long,
    val name: String,
    val color: Int,
    val account: String,
    val tasks: Boolean,
    val writable: Boolean,
)

/** One occurrence of an event, or one task. */
data class Entry(
    /** Row to open and change: the event, or the task instance. */
    val id: Long,
    /** The event or task behind it. For a changed occurrence this is the changed copy. */
    val rowId: Long,
    /** The series that a changed occurrence was split from. */
    val seriesId: Long?,
    val source: Source,
    val title: String,
    /** First day. Null for a task without a day. */
    val day: LocalDate?,
    /** Minutes from the start of [day]. An event that ends on a later day has an [end] above [DAY_MINUTES]. */
    val start: Int,
    val end: Int,
    val allDay: Boolean,
    val place: String = "",
    val notes: String = "",
    val rule: String? = null,
    /** The provider's name for this occurrence, needed to delete only this one. */
    val instanceTime: Long = 0,
    val doneOn: LocalDate? = null,
) {
    val isTask get() = source.tasks
    val done get() = doneOn != null
    val repeats get() = rule != null || seriesId != null
    val key get() = Key(isTask, id, day)

    /** Last day it covers. An event that ends at midnight does not cover the next day. */
    val lastDay: LocalDate? get() = day?.plusDays(maxOf(0, (end - 1) / DAY_MINUTES).toLong())
}

data class Key(val task: Boolean, val id: Long, val day: LocalDate?)

/** What one [Entry] looks like on one day. */
data class Slot(
    val entry: Entry,
    val start: Int,
    val end: Int,
    /** Shown without a time: all-day events, tasks without a time and late tasks. */
    val flat: Boolean,
    val late: Boolean = false,
) {
    /** Whether it is behind us at [minute] of its day. An open task never is. */
    fun over(minute: Int) = !flat && end <= minute && (!entry.isTask || entry.done)
}

fun LocalDate.utcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
fun utcDate(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
fun localDateTime(millis: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDateTime =
    Instant.ofEpochMilli(millis).atZone(zone).toLocalDateTime()

fun LocalDateTime.millis(zone: ZoneId = ZoneId.systemDefault()): Long = atZone(zone).toInstant().toEpochMilli()
fun LocalTime.minutes(): Int = hour * 60 + minute
fun Int.asTime(): LocalTime = LocalTime.of(this / 60 % 24, this % 60)

/** Everything on [date], all-day entries first, in the order it is shown. */
fun List<Entry>.on(date: LocalDate, today: LocalDate): List<Slot> = mapNotNull { it.on(date, today) }
    .sortedWith(
        compareBy<Slot> { if (!it.flat) 2 else if (it.entry.isTask) 1 else 0 }
            .thenBy { it.start }.thenByDescending { it.end }.thenBy { it.entry.title },
    )

private fun Entry.on(date: LocalDate, today: LocalDate): Slot? {
    val first = day ?: return null
    if (isTask) {
        // An open task moves along with today until it is done, and then stays on the day it was done.
        val shown = if (first <= today) doneOn?.coerceAtLeast(first) ?: today else first
        return if (shown == date) Slot(this, start, end, allDay || first < date, first < date) else null
    }
    if (date < first || date > lastDay!!) return null
    val before = (date.toEpochDay() - first.toEpochDay()).toInt() * DAY_MINUTES
    return Slot(this, maxOf(0, start - before), minOf(DAY_MINUTES, end - before), allDay)
}

class TaskGroup(val name: String, val slots: List<Slot>)

fun List<Entry>.taskGroups(today: LocalDate): List<TaskGroup> {
    val tasks = filter { it.isTask }.sortedWith(compareBy<Entry, LocalDate?>(nullsLast()) { it.day }.thenBy { it.start }.thenBy { it.title })
    val (done, open) = tasks.partition { it.done }
    fun group(name: String, list: List<Entry>) =
        TaskGroup(name, list.map { Slot(it, it.start, it.end, it.allDay, !it.done && it.day != null && it.day < today) })
    return listOf(
        group("Late", open.filter { it.day != null && it.day < today }),
        group("Today", open.filter { it.day == today }),
        group("Next", open.filter { it.day != null && it.day > today }),
        group("No day set", open.filter { it.day == null }),
        group("Done", done.sortedByDescending { it.doneOn }.take(50)),
    ).filter { it.slots.isNotEmpty() }
}
