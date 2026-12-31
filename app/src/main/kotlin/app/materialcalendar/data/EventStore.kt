package app.materialcalendar.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.CalendarAlerts
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.provider.CalendarContract.Reminders
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** Puts things back as they were. */
typealias Undo = () -> Unit

fun <T> Cursor?.map(read: (Cursor) -> T): List<T> = this?.use { c -> buildList { while (c.moveToNext()) add(read(c)) } }.orEmpty()
fun Cursor.text(i: Int): String = getString(i).orEmpty()
fun Cursor.longOrNull(i: Int): Long? = if (isNull(i)) null else getLong(i)

/**
 * Events, in Android's calendar provider. DAVx⁵ fills it from the CalDAV server and
 * uploads what is changed here: the provider marks changed rows and starts its sync.
 */
class EventStore(private val resolver: ContentResolver) {

    fun calendars(): List<Source> = resolver.query(
        Calendars.CONTENT_URI,
        arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.CALENDAR_COLOR, Calendars.ACCOUNT_NAME, Calendars.CALENDAR_ACCESS_LEVEL),
        "${Calendars.ACCOUNT_TYPE} = ? AND ${Calendars.VISIBLE} = 1 AND ${Calendars.SYNC_EVENTS} = 1",
        arrayOf(DAVX5_ACCOUNT_TYPE),
        "${Calendars.ACCOUNT_NAME}, ${Calendars.CALENDAR_DISPLAY_NAME} COLLATE NOCASE",
    ).map { c ->
        Source(c.getLong(0), c.text(1), c.getInt(2), c.text(3), tasks = false, writable = c.getInt(4) >= Calendars.CAL_ACCESS_CONTRIBUTOR)
    }

    /** Every occurrence between two days, both included. */
    fun between(from: LocalDate, to: LocalDate, calendars: List<Source>): List<Entry> {
        if (calendars.isEmpty()) return emptyList()
        val byId = calendars.associateBy { it.id }
        // A day more on both sides, because all-day events are kept in UTC.
        val uri = Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from.minusDays(1).utcMillis())
            ContentUris.appendId(it, to.plusDays(2).utcMillis())
        }.build()
        return resolver.query(
            uri,
            arrayOf(
                Instances.EVENT_ID, Instances.CALENDAR_ID, Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY,
                Instances.EVENT_LOCATION, Instances.DESCRIPTION, Instances.RRULE, Instances.ORIGINAL_ID, Instances.STATUS,
            ),
            "${Instances.CALENDAR_ID} IN (${byId.keys.joinToString()})", null, null,
        ).map { c ->
            val source = byId[c.getLong(1)]
            if (source == null || (!c.isNull(10) && c.getInt(10) == Events.STATUS_CANCELED)) return@map null
            val allDay = c.getInt(5) == 1
            val begin = c.getLong(3)
            val finish = maxOf(begin, c.getLong(4))
            val start = if (allDay) utcDate(begin).atStartOfDay() else localDateTime(begin)
            val end = if (allDay) utcDate(finish).atStartOfDay().coerceAtLeast(start.plusDays(1)) else localDateTime(finish).coerceAtLeast(start)
            val day = start.toLocalDate()
            Entry(
                id = c.getLong(0), rowId = c.getLong(0), seriesId = c.longOrNull(9), source = source, title = c.text(2),
                day = day, start = start.toLocalTime().minutes(),
                end = ChronoUnit.DAYS.between(day, end.toLocalDate()).toInt() * DAY_MINUTES + end.toLocalTime().minutes(),
                allDay = allDay, place = c.text(6), notes = c.text(7), rule = c.getString(8)?.ifBlank { null }, instanceTime = begin,
            )
        }.filterNotNull()
    }

    fun draft(id: Long): Draft? {
        val row = row(id) ?: return null
        val allDay = row.getAsInteger(Events.ALL_DAY) == 1
        val begin = row.getAsLong(Events.DTSTART) ?: return null
        val finish = row.getAsLong(Events.DTEND) ?: (begin + durationMillis(row.getAsString(Events.DURATION), allDay))
        val start = if (allDay) utcDate(begin).atTime(9, 0) else localDateTime(begin)
        val end = if (allDay) utcDate(finish).minusDays(1).coerceAtLeast(start.toLocalDate()).atTime(10, 0) else localDateTime(finish)
        val rule = row.getAsString(Events.RRULE)?.ifBlank { null }
        val changedCopy = row.getAsLong(Events.ORIGINAL_ID) != null
        return Draft(
            id = id, title = row.getAsString(Events.TITLE).orEmpty(), sourceId = row.getAsLong(Events.CALENDAR_ID), allDay = allDay,
            start = start, end = end, rule = rule, repeat = Repeat.of(rule, start.toLocalDate()), canRepeat = !changedCopy,
            canMove = !changedCopy && count(Events.CONTENT_URI, Events.ORIGINAL_ID, id) == 0 && count(Attendees.CONTENT_URI, Attendees.EVENT_ID, id) == 0,
            place = row.getAsString(Events.EVENT_LOCATION).orEmpty(), notes = row.getAsString(Events.DESCRIPTION).orEmpty(),
            reminders = reminders(id),
        ).let { it.copy(original = it) }
    }

    /** Only [entry] out of its series. It cannot repeat or move to another calendar by itself. */
    fun draftOne(entry: Entry): Draft? {
        val series = draft(entry.rowId) ?: return null
        val start = if (entry.allDay) utcDate(entry.instanceTime).atTime(9, 0) else localDateTime(entry.instanceTime)
        return series.copy(
            instance = entry.instanceTime, start = start, end = start.plus(Duration.between(series.start, series.end)),
            rule = null, repeat = Repeat.Never, canRepeat = false, canMove = false, original = null,
        ).let { it.copy(original = it) }
    }

    fun save(draft: Draft): Undo {
        val id = draft.id
        if (id == null) {
            val uri = insert(values(draft, null).apply { put(Events.CALENDAR_ID, draft.sourceId) })
            remind(ContentUris.parseId(uri), draft)
            return { resolver.delete(uri, null, null) }
        }
        val before = row(id) ?: error("The event is gone")
        if (draft.instance != null) return saveOne(id, draft.instance, draft, before)
        val after = values(draft, before)
        if (draft.sourceId != before.getAsLong(Events.CALENDAR_ID)) return move(id, before, after, draft)
        // Only what changed, so that an edit of the title does not touch the times of a series.
        val changed = after.keySet().filter { after[it]?.toString() != before[it]?.toString() }
        if (changed.isEmpty()) return remind(id, draft)
        // The provider works out the times from all of these together.
        val keys = if (changed.any { it in TIMING }) changed + TIMING else changed
        val uri = ContentUris.withAppendedId(Events.CONTENT_URI, id)
        check(resolver.update(uri, after.only(keys), null, null) == 1) { "The event was not changed" }
        val unremind = remind(id, draft)
        return { resolver.update(uri, before.only(keys), null, null); unremind() }
    }

    /** Minutes before the start. Android announces only alerts, so any other kind is kept but not shown. */
    fun reminders(id: Long): Set<Int> = resolver.query(Reminders.CONTENT_URI, arrayOf(Reminders.MINUTES), SHOWN_REMINDERS, arrayOf("$id"), null)
        .map { it.getInt(0) }.toSet()

    private fun remind(id: Long, draft: Draft): Undo {
        if (draft.reminders == draft.original?.reminders.orEmpty()) return {}
        val before = reminders(id)
        setReminders(id, before, draft.reminders)
        return { setReminders(id, draft.reminders, before) }
    }

    private fun setReminders(id: Long, from: Set<Int>, to: Set<Int>) {
        for (minutes in from - to) resolver.delete(Reminders.CONTENT_URI, "$SHOWN_REMINDERS AND ${Reminders.MINUTES} = ?", arrayOf("$id", "$minutes"))
        for (minutes in to - from) insertReminder(id, minutes, Reminders.METHOD_ALERT)
    }

    private fun insertReminder(id: Long, minutes: Int, method: Int) {
        resolver.insert(Reminders.CONTENT_URI, ContentValues().apply {
            put(Reminders.EVENT_ID, id); put(Reminders.MINUTES, minutes); put(Reminders.METHOD, method)
        }) ?: error("The reminder was not added")
    }

    /** The occurrences that Android reminds of at [time], a moment that it announced. */
    fun remindedAt(time: Long): List<Entry> {
        val alerts = resolver.query(
            CalendarAlerts.CONTENT_URI, arrayOf(CalendarAlerts.EVENT_ID, CalendarAlerts.BEGIN), "${CalendarAlerts.ALARM_TIME} = ?", arrayOf("$time"), null,
        ).map { it.getLong(0) to it.getLong(1) }.distinct()
        if (alerts.isEmpty()) return emptyList()
        val calendars = calendars()
        return alerts.mapNotNull { (id, begin) -> between(utcDate(begin), utcDate(begin), calendars).firstOrNull { it.id == id && it.instanceTime == begin } }
    }

    /** Otherwise Android announces them again after a restart. */
    fun reminded(time: Long) {
        val fired = ContentValues().apply { put(CalendarAlerts.STATE, CalendarAlerts.STATE_FIRED) }
        resolver.update(
            CalendarAlerts.CONTENT_URI, fired, "${CalendarAlerts.ALARM_TIME} = ? AND ${CalendarAlerts.STATE} = ${CalendarAlerts.STATE_SCHEDULED}", arrayOf("$time"),
        )
    }

    /** Splits one occurrence off its series. What did not change, the provider copies from the series, with the reminders. */
    private fun saveOne(id: Long, instance: Long, draft: Draft, series: ContentValues): Undo {
        val before = values(draft.original!!, series)
        val after = values(draft, series)
        val changed = after.keySet().filter { after[it]?.toString() != before[it]?.toString() }
        if (changed.isEmpty() && draft.reminders == draft.original.reminders) return {}
        if (!uploaded(id)) {
            val apart = copier(id, series)(ContentValues(after).apply { putNull(Events.RDATE); putNull(Events.EXDATE) }, series.getAsLong(Events.CALENDAR_ID))
            val include = try { exclude(id, instance, series) } catch (e: RuntimeException) { resolver.delete(apart, null, null); throw e }
            remind(ContentUris.parseId(apart), draft)
            return { include(); resolver.delete(apart, null, null) }
        }
        val texts = setOf(Events.TITLE, Events.EVENT_LOCATION, Events.DESCRIPTION)
        val exception = after.only(changed.filter { it in texts })
        if (changed.any { it !in texts }) {
            exception.putAll(after.only(listOf(Events.DTSTART, Events.ALL_DAY, Events.EVENT_TIMEZONE)))
            // The provider takes no end here, only a length, and works out the end itself.
            exception.put(Events.DURATION, duration(after.getAsLong(Events.DTEND) - after.getAsLong(Events.DTSTART), draft.allDay))
        }
        exception.put(Events.ORIGINAL_INSTANCE_TIME, instance)
        val uri = resolver.insert(ContentUris.withAppendedId(Events.CONTENT_EXCEPTION_URI, id), exception) ?: error("The event was not changed")
        remind(ContentUris.parseId(uri), draft)
        // Without its changed copy the occurrence is back as it was.
        return { delete(ContentUris.parseId(uri)) }
    }

    /**
     * Whether DAVx⁵ gave the event its name on the server yet. Until then Android does not connect a changed
     * occurrence with its series: it hides the others, or shows the old one as well.
     */
    private fun uploaded(id: Long) = resolver.query(ContentUris.withAppendedId(Events.CONTENT_URI, id), arrayOf(Events._SYNC_ID), null, null, null)
        .map { it.text(0) }.any { it.isNotBlank() }

    /** Takes one occurrence out of a series that is not on the server yet. */
    private fun exclude(id: Long, instance: Long, series: ContentValues): Undo {
        val uri = ContentUris.withAppendedId(Events.CONTENT_URI, id)
        // The times go along, because only they make the provider work out the occurrences again.
        val keys = TIMING + Events.EXDATE
        val without = series.only(keys)
        without.put(Events.EXDATE, listOfNotNull(series.getAsString(Events.EXDATE)?.ifBlank { null }, utcStamp(instance)).joinToString("\n"))
        check(resolver.update(uri, without, null, null) == 1) { "The event was not changed" }
        return { resolver.update(uri, series.only(keys), null, null) }
    }

    /** Writes events that start out as a copy of [id], with its reminders. */
    private fun copier(id: Long, before: ContentValues): (values: ContentValues, into: Long) -> Uri {
        val reminders = resolver.query(
            Reminders.CONTENT_URI, arrayOf(Reminders.MINUTES, Reminders.METHOD), "${Reminders.EVENT_ID} = ?", arrayOf("$id"), null,
        ).map { it.getInt(0) to it.getInt(1) }
        return { values, into ->
            val copy = ContentValues(before).apply { putAll(values); remove(Events.ORIGINAL_ID); put(Events.CALENDAR_ID, into) }
            copy.keySet().filter { copy[it] == null }.forEach(copy::remove)
            val uri = insert(copy)
            reminders.forEach { (minutes, method) -> insertReminder(ContentUris.parseId(uri), minutes, method) }
            uri
        }
    }

    /** DAVx⁵ cannot follow a row to another calendar, so the event is written there anew. */
    private fun move(id: Long, before: ContentValues, after: ContentValues, draft: Draft): Undo {
        val write = copier(id, before)
        val moved = write(after, draft.sourceId!!)
        remind(ContentUris.parseId(moved), draft)
        resolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, id), null, null)
        return {
            write(before, before.getAsLong(Events.CALENDAR_ID))
            resolver.delete(moved, null, null)
        }
    }

    fun delete(entry: Entry, all: Boolean) {
        val series = entry.seriesId
        when {
            all -> delete(series ?: entry.rowId)
            entry.rule != null && !uploaded(entry.rowId) -> exclude(entry.rowId, entry.instanceTime, row(entry.rowId) ?: error("The event is gone"))
            entry.rule != null -> {
                val cancelled = ContentValues().apply {
                    put(Events.ORIGINAL_INSTANCE_TIME, entry.instanceTime)
                    put(Events.STATUS, Events.STATUS_CANCELED)
                }
                resolver.insert(ContentUris.withAppendedId(Events.CONTENT_EXCEPTION_URI, entry.rowId), cancelled) ?: error("The event was not deleted")
            }
            // Deleting a changed copy would bring the original occurrence back, so it is cancelled instead.
            series != null -> resolver.update(
                ContentUris.withAppendedId(Events.CONTENT_URI, entry.rowId),
                ContentValues().apply { put(Events.STATUS, Events.STATUS_CANCELED) }, null, null,
            )
            else -> delete(entry.rowId)
        }
    }

    private fun delete(id: Long) {
        resolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, id), null, null)
    }

    private fun insert(values: ContentValues): Uri = resolver.insert(Events.CONTENT_URI, values) ?: error("The event was not added")

    private fun values(draft: Draft, before: ContentValues?) = ContentValues().apply {
        put(Events.TITLE, draft.title.trim())
        put(Events.EVENT_LOCATION, draft.place.trim())
        put(Events.DESCRIPTION, draft.notes.trim())
        val rule = draft.ruleToSave()
        val begin: Long
        val finish: Long
        if (draft.allDay) {
            begin = draft.start.toLocalDate().utcMillis()
            finish = draft.end.toLocalDate().plusDays(1).utcMillis()
            put(Events.EVENT_TIMEZONE, "UTC")
        } else {
            begin = draft.start.millis()
            finish = draft.end.millis()
            val zone = before?.takeIf { it.getAsInteger(Events.ALL_DAY) != 1 }?.getAsString(Events.EVENT_TIMEZONE)
            put(Events.EVENT_TIMEZONE, zone?.ifBlank { null } ?: ZoneId.systemDefault().id)
        }
        put(Events.ALL_DAY, if (draft.allDay) 1 else 0)
        put(Events.DTSTART, begin)
        // The provider wants a length for a series, and an end for anything else.
        if (rule != null) {
            put(Events.RRULE, rule)
            put(Events.DURATION, duration(finish - begin, draft.allDay))
            putNull(Events.DTEND)
        } else {
            putNull(Events.RRULE)
            putNull(Events.DURATION)
            put(Events.DTEND, finish)
        }
    }

    private fun row(id: Long): ContentValues? = resolver.query(
        ContentUris.withAppendedId(Events.CONTENT_URI, id), ROW, "${Events.DELETED} = 0", null, null,
    ).map { c ->
        ContentValues().apply {
            ROW.forEachIndexed { i, name ->
                when (c.getType(i)) {
                    Cursor.FIELD_TYPE_NULL -> putNull(name)
                    Cursor.FIELD_TYPE_INTEGER -> put(name, c.getLong(i))
                    else -> put(name, c.getString(i))
                }
            }
        }
    }.firstOrNull()

    private fun count(uri: Uri, column: String, id: Long) =
        resolver.query(uri, arrayOf(column), "$column = ?", arrayOf("$id"), null)?.use { it.count } ?: 0

    private companion object {
        const val SHOWN_REMINDERS = "${Reminders.EVENT_ID} = ? AND ${Reminders.METHOD} = ${Reminders.METHOD_ALERT}"
        val TIMING = setOf(Events.DTSTART, Events.DTEND, Events.DURATION, Events.ALL_DAY, Events.EVENT_TIMEZONE, Events.RRULE)
        val ROW = arrayOf(
            Events.CALENDAR_ID, Events.TITLE, Events.EVENT_LOCATION, Events.DESCRIPTION, Events.DTSTART, Events.DTEND, Events.DURATION,
            Events.ALL_DAY, Events.EVENT_TIMEZONE, Events.RRULE, Events.RDATE, Events.EXDATE, Events.ORIGINAL_ID, Events.AVAILABILITY,
            Events.ACCESS_LEVEL, Events.STATUS,
        )
    }
}

private fun ContentValues.only(keys: Collection<String>) = ContentValues().also { out ->
    for (key in keys) when (val value = this[key]) {
        null -> out.putNull(key)
        is Int -> out.put(key, value)
        is Long -> out.put(key, value)
        else -> out.put(key, value.toString())
    }
}

/** A moment the way EXDATE has it. For an all-day event that is midnight in UTC. */
fun utcStamp(millis: Long): String = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC).format(Instant.ofEpochMilli(millis))

private fun duration(millis: Long, allDay: Boolean) = if (allDay) "P${millis / 86_400_000}D" else "PT${millis / 1000}S"

private val DURATION = Regex("""([+-])?P(?:(\d+)W)?(?:(\d+)D)?(?:T?(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?)?""")

/** An iCalendar duration. Android also writes "P3600S", without the T. */
fun durationMillis(text: String?, allDay: Boolean): Long {
    val fallback = if (allDay) 86_400_000L else 0L
    val match = DURATION.matchEntire(text?.trim()?.uppercase() ?: return fallback) ?: return fallback
    val (weeks, days, hours, minutes, seconds) = match.groupValues.drop(2).map { it.toLongOrNull() ?: 0 }
    return maxOf(0, ((((weeks * 7 + days) * 24 + hours) * 60 + minutes) * 60 + seconds) * 1000)
}
