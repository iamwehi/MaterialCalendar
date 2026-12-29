package app.materialcalendar.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** The repeats that the editor offers. Any other rule from the server is [Custom] and is kept as it is. */
enum class Repeat(val label: String) {
    Never("Never"),
    Daily("Every day"),
    Weekdays("Weekdays"),
    Weekly("Every week"),
    Monthly("Every month"),
    Custom("Custom"),
    ;

    fun rule(): String? = when (this) {
        Never, Custom -> null
        Daily -> "FREQ=DAILY"
        Weekdays -> "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR"
        // Without BYDAY or BYMONTHDAY the rule follows the start date, also when that moves.
        Weekly -> "FREQ=WEEKLY"
        Monthly -> "FREQ=MONTHLY"
    }

    companion object {
        fun of(rule: String?, day: LocalDate?): Repeat {
            if (rule.isNullOrBlank()) return Never
            val parts = parts(rule).filterNot { (k, v) -> k == "WKST" || (k == "INTERVAL" && v == "1") }
            val freq = parts["FREQ"]
            val rest = parts - "FREQ"
            return when {
                freq == "DAILY" && rest.isEmpty() -> Daily
                freq == "WEEKLY" && rest.isEmpty() -> Weekly
                freq == "MONTHLY" && rest.isEmpty() -> Monthly
                freq == "WEEKLY" && rest.keys == setOf("BYDAY") -> {
                    val days = rest.getValue("BYDAY").split(',').toSet()
                    when {
                        days == setOf("MO", "TU", "WE", "TH", "FR") -> Weekdays
                        day != null && days == setOf(CODES[day.dayOfWeek.value - 1]) -> Weekly
                        else -> Custom
                    }
                }
                freq == "MONTHLY" && day != null && rest == mapOf("BYMONTHDAY" to day.dayOfMonth.toString()) -> Monthly
                else -> Custom
            }
        }
    }
}

private val CODES = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")

private fun parts(rule: String): Map<String, String> = rule.removePrefix("RRULE:").uppercase(Locale.ROOT).split(';')
    .mapNotNull { part -> part.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].trim() to it[1].trim() } }.toMap()

private fun DayOfWeek.name() = getDisplayName(TextStyle.FULL, Locale.ENGLISH)

/** The rule in words, for the open event. */
fun describeRule(rule: String, day: LocalDate?): String {
    when (Repeat.of(rule, day)) {
        Repeat.Daily -> return "Every day"
        Repeat.Weekdays -> return "Every weekday"
        Repeat.Weekly -> return if (day == null) "Every week" else "Every week on " + day.dayOfWeek.name()
        Repeat.Monthly -> return if (day == null) "Every month" else "Every month on day " + day.dayOfMonth
        else -> Unit
    }
    val parts = parts(rule)
    val unit = when (parts["FREQ"]) {
        "DAILY" -> "day"
        "WEEKLY" -> "week"
        "MONTHLY" -> "month"
        "YEARLY" -> "year"
        else -> return "Repeats"
    }
    val every = parts["INTERVAL"]?.toIntOrNull() ?: 1
    val codes = parts["BYDAY"]?.split(',').orEmpty()
    val days = codes.mapNotNull { code -> CODES.indexOf(code).takeIf { it >= 0 }?.let { DayOfWeek.of(it + 1).name() } }
    return buildString {
        append(if (every == 1) "Every $unit" else "Every $every ${unit}s")
        if (days.isNotEmpty() && days.size == codes.size && unit == "week") {
            append(" on ").append(if (days.size == 1) days[0] else days.dropLast(1).joinToString() + " and " + days.last())
        }
        parts["COUNT"]?.toIntOrNull()?.let { append(if (it == 1) ", once" else ", $it times") }
        parts["UNTIL"]?.take(8)?.let(::basicDate)?.let { append(", until ").append(it.shortText(true)) }
    }
}

private fun basicDate(text: String): LocalDate? =
    runCatching { LocalDate.of(text.substring(0, 4).toInt(), text.substring(4, 6).toInt(), text.substring(6, 8).toInt()) }.getOrNull()

/** UNTIL must be a date when the start is a date, and a UTC time when it has a time (RFC 5545, 3.3.10). */
fun matchUntil(rule: String, allDay: Boolean): String = rule.split(';').joinToString(";") { part ->
    val value = part.substringAfter('=')
    when {
        !part.startsWith("UNTIL=", ignoreCase = true) || value.length < 8 -> part
        allDay -> "UNTIL=" + value.take(8)
        value.length == 8 -> "UNTIL=${value}T235959Z"
        else -> part
    }
}
