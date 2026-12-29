package app.materialcalendar.data

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.IsoFields
import java.util.Locale

private val WEEKDAY = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)
private val MONTH = DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)
private val FULL = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)
private val SHORT = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
private val SHORT_YEAR = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH)
private val TIME_24 = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
private val TIME_12 = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
private val HOUR_12 = DateTimeFormatter.ofPattern("h a", Locale.ENGLISH)

fun LocalDate.weekday(): String = format(WEEKDAY)
fun LocalDate.monthName(): String = format(MONTH)
fun LocalDate.fullText(): String = format(FULL)
fun LocalDate.shortText(year: Boolean = false): String = format(if (year) SHORT_YEAR else SHORT)
fun LocalDate.isoWeek(): Int = get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
fun LocalDate.monday(): LocalDate = minusDays(dayOfWeek.value - 1L)

/** Writes times the way the phone is set to. */
class Clock(val is24Hour: Boolean) {
    fun time(time: LocalTime): String = time.format(if (is24Hour) TIME_24 else TIME_12)
    fun time(minutes: Int): String = time(minutes.asTime())

    /** Without AM or PM, for the narrow label of the now line. */
    fun pill(minutes: Int): String = if (is24Hour) time(minutes) else time(minutes).substringBefore(' ')
    fun hour(hour: Int): String = LocalTime.of(hour, 0).format(if (is24Hour) TIME_24 else HOUR_12)

    fun range(entry: Entry): String = when {
        entry.isTask -> if (entry.allDay) "Any time" else time(entry.start)
        entry.allDay -> "All day"
        entry.start == entry.end -> time(entry.start)
        else -> time(entry.start) + " – " + time(entry.end)
    }

    /** The second line of an event or task card. */
    fun meta(slot: Slot, date: LocalDate): String {
        val entry = slot.entry
        val day = entry.day
        if (entry.isTask) return when {
            slot.late && day != null -> "From " + day.shortText()
            entry.allDay -> ""
            else -> time(entry.start)
        }
        val days = if (entry.allDay) entry.end / DAY_MINUTES else 1
        val at = if (days > 1 && day != null) "All day, day ${date.toEpochDay() - day.toEpochDay() + 1} of $days" else range(entry)
        return if (entry.place.isBlank()) at else at + ", " + entry.place.lineSequence().first()
    }
}

fun leftText(minutes: Int): String = listOfNotNull(
    (minutes / 60).takeIf { it > 0 }?.let { "$it h" },
    (minutes % 60).takeIf { it > 0 }?.let { "$it min" },
).joinToString(" ") + " left"

val Entry.shownTitle get() = title.ifBlank { "No title" }

fun plural(n: Int, word: String) = "$n $word" + if (n == 1) "" else "s"
