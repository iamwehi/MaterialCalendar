package app.materialcalendar.data

import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Apps that keep tasks for DAVx⁵ and let other apps change them. Both have the same tables.
 * jtx Board works with DAVx⁵ too, but it only lets sync apps in.
 */
enum class TaskApp(val packageName: String, val authority: String, permission: String) {
    TasksOrg("org.tasks", "org.tasks.opentasks", "org.tasks.permission"),
    OpenTasks("org.dmfs.tasks", "org.dmfs.tasks", "org.dmfs.permission"),
    ;

    val permissions = listOf("$permission.READ_TASKS", "$permission.WRITE_TASKS")

    companion object {
        fun installed(context: Context) = entries.filter { context.packageManager.resolveContentProvider(it.authority, 0) != null }
    }
}

/** Tasks, in the provider of [app]. Its columns are described in the OpenTasks TaskContract. */
class TaskStore(private val resolver: ContentResolver, val app: TaskApp) {
    val uri: Uri = Uri.parse("content://${app.authority}")
    private val lists = Uri.withAppendedPath(uri, "tasklists")
    private val tasks = Uri.withAppendedPath(uri, "tasks")
    private val instances = Uri.withAppendedPath(uri, "instances")

    fun lists(): List<Source> = resolver.query(
        lists, arrayOf("_id", "list_name", "list_color", "account_name", "list_access_level"),
        "account_type = ? AND visible = 1 AND sync_enabled = 1", arrayOf(DAVX5_ACCOUNT_TYPE), "account_name, list_name",
    ).map { c ->
        // Below 500 the list can only be read. 0 means that nothing is known.
        Source(c.getLong(0), c.text(1), c.getInt(2), c.text(3), tasks = true, writable = c.getInt(4).let { it == 0 || it >= 500 })
    }

    fun all(lists: List<Source>): List<Entry> {
        if (lists.isEmpty()) return emptyList()
        val byId = lists.associateBy { it.id }
        // The instances always say that they have no rule, so it comes from the task itself.
        val rules = resolver.query(tasks, arrayOf("_id", "rrule"), "rrule IS NOT NULL", null, null).map { it.getLong(0) to it.text(1) }.toMap()
        return resolver.query(
            instances,
            arrayOf(
                "_id", "task_id", "list_id", "title", "description", "instance_start", "instance_due", "is_allday",
                "status", "completed", "original_instance_id",
            ),
            "list_id IN (${byId.keys.joinToString()}) AND status != $CANCELLED", null, null,
        ).map { c ->
            val source = byId[c.getLong(2)] ?: return@map null
            val at = c.longOrNull(6) ?: c.longOrNull(5)
            val allDay = at == null || c.getInt(7) == 1
            val time = at?.let { if (allDay) utcDate(it).atStartOfDay() else localDateTime(it) }
            val start = if (allDay) 0 else time!!.toLocalTime().minutes()
            val done = c.getInt(8) == COMPLETED
            Entry(
                id = c.getLong(0), rowId = c.getLong(1), seriesId = c.longOrNull(10), source = source, title = c.text(3),
                day = time?.toLocalDate(), start = start, end = if (allDay) DAY_MINUTES else start + 30, allDay = allDay,
                notes = c.text(4), rule = rules[c.getLong(1)]?.ifBlank { null },
                doneOn = if (done) (c.longOrNull(9)?.let { localDateTime(it).toLocalDate() } ?: time?.toLocalDate() ?: java.time.LocalDate.now()) else null,
            )
        }.filterNotNull()
    }

    fun setDone(entry: Entry, done: Boolean) {
        if (done && entry.rule != null && entry.allDay) return finishDay(entry)
        val values = ContentValues().apply {
            put("status", if (done) COMPLETED else NEEDS_ACTION)
            if (done) put("completed", System.currentTimeMillis()) else putNull("completed")
            put("percent_complete", if (done) 100 else 0)
        }
        // On the instance, so that a repeating task moves on to its next day.
        check(resolver.update(ContentUris.withAppendedId(instances, entry.id), values, null, null) > 0) { "The task was not changed" }
    }

    /**
     * Ticks off one day of a repeating task without a time.
     *
     * The provider would split that day off by itself, but it forgets on the way that the task has no
     * time, and then refuses its own change. So the finished day becomes a task here, and the series skips it.
     */
    private fun finishDay(entry: Entry) {
        val copied = arrayOf("list_id", "title", "description", "location", "url", "priority")
        val copy = resolver.query(ContentUris.withAppendedId(tasks, entry.rowId), copied, null, null, null)
            .map { c -> copied.mapIndexed { i, name -> name to c.getString(i) } }.firstOrNull() ?: error("The task is gone")
        val finished = ContentProviderOperation.newInsert(tasks).withValue("is_allday", 1).withValue("due", entry.day!!.utcMillis())
            .withValue("status", COMPLETED).withValue("completed", System.currentTimeMillis()).withValue("percent_complete", 100)
        copy.forEach { (name, value) -> if (value != null) finished.withValue(name, value) }
        val skipped = ContentProviderOperation.newDelete(ContentUris.withAppendedId(instances, entry.id))
        resolver.applyBatch(app.authority, arrayListOf(finished.build(), skipped.build()))
    }

    fun delete(entry: Entry, all: Boolean) {
        val target = if (all) ContentUris.withAppendedId(tasks, entry.seriesId ?: entry.rowId) else ContentUris.withAppendedId(instances, entry.id)
        resolver.delete(target, null, null)
    }

    fun draft(rowId: Long): Draft? = row(rowId)?.let { row ->
        val at = row.getAsLong("due") ?: row.getAsLong("dtstart")
        val allDay = row.getAsInteger("is_allday") == 1
        val start = when {
            at == null -> LocalDateTime.now().toLocalDate().atTime(9, 0)
            allDay -> utcDate(at).atTime(9, 0)
            else -> localDateTime(at)
        }
        val rule = row.getAsString("rrule")?.ifBlank { null }
        Draft(
            id = rowId, task = true, title = row.getAsString("title").orEmpty(), sourceId = row.getAsLong("list_id"), start = start,
            hasDay = at != null, hasTime = at != null && !allDay, rule = rule, repeat = Repeat.of(rule, start.toLocalDate()),
            canRepeat = row.getAsLong("original_instance_id") == null, canMove = row.getAsLong("original_instance_id") == null,
            notes = row.getAsString("description").orEmpty(),
        ).let { it.copy(original = it) }
    }

    fun save(draft: Draft): Undo {
        val before = draft.id?.let { row(it) ?: error("The task is gone") }
        val values = values(draft, before)
        if (before == null) {
            val uri = resolver.insert(tasks, values) ?: error("The task was not added")
            return { resolver.delete(uri, null, null) }
        }
        val uri = ContentUris.withAppendedId(tasks, draft.id)
        check(resolver.update(uri, values, null, null) > 0) { "The task was not changed" }
        return { resolver.update(uri, before.apply { remove("original_instance_id") }, null, null) }
    }

    private fun values(draft: Draft, before: ContentValues?) = ContentValues().apply {
        put("list_id", draft.sourceId)
        put("title", draft.title.trim())
        put("description", draft.notes.trim())
        val old = draft.original
        val sameTime = old != null && old.hasDay == draft.hasDay && old.hasTime == draft.hasTime && old.start == draft.start
        val rule = if (draft.hasDay && draft.canRepeat) draft.ruleToSave() else null
        if (sameTime && rule == before?.getAsString("rrule")?.ifBlank { null }) return@apply
        if (draft.canRepeat) put("rrule", rule)
        putNull("duration")
        if (!draft.hasDay) {
            putNull("due"); putNull("dtstart"); put("is_allday", 0); putNull("tz")
            return@apply
        }
        val due = if (draft.hasTime) draft.start.millis() else draft.start.toLocalDate().utcMillis()
        // Keep the lead time of a task that has a start of its own. A repeating task must have a start.
        val lead = before?.takeIf { old?.hasTime == draft.hasTime }?.let { row ->
            val from = row.getAsLong("dtstart")
            val to = row.getAsLong("due")
            if (from != null && to != null) maxOf(0, to - from) else null
        } ?: if (rule != null) 0L else null
        put("due", due)
        put("dtstart", lead?.let { due - it })
        put("is_allday", if (draft.hasTime) 0 else 1)
        put("tz", if (draft.hasTime) before?.getAsString("tz")?.takeIf { old?.hasTime == true } ?: ZoneId.systemDefault().id else null)
    }

    private fun row(id: Long): ContentValues? =
        resolver.query(ContentUris.withAppendedId(tasks, id), ROW, null, null, null).map { c ->
            ContentValues().apply {
                ROW.forEachIndexed { i, name ->
                    if (c.isNull(i)) putNull(name) else if (name in NUMBERS) put(name, c.getLong(i)) else put(name, c.getString(i))
                }
            }
        }.firstOrNull()

    private companion object {
        const val NEEDS_ACTION = 0
        const val COMPLETED = 2
        const val CANCELLED = 3
        val NUMBERS = setOf("list_id", "due", "dtstart", "is_allday", "original_instance_id")
        val ROW = arrayOf("list_id", "title", "description", "due", "dtstart", "duration", "is_allday", "tz", "rrule", "original_instance_id")
    }
}
