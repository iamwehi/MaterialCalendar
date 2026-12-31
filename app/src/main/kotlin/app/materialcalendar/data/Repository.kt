package app.materialcalendar.data

import android.Manifest
import android.accounts.Account
import android.accounts.AccountManager
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.util.Log
import java.time.LocalDate
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

const val DAVX5_PACKAGE = "at.bitfire.davdroid"
val CALENDAR_PERMISSIONS = listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

/** What is still missing before calendars can be shown. */
enum class Access { NoPermission, NoDavx5, NoCalendars, Ready }

data class Contents(
    val access: Access,
    val calendars: List<Source> = emptyList(),
    val lists: List<Source> = emptyList(),
    val entries: List<Entry> = emptyList(),
    /** Permissions of an installed tasks app that were not given yet. */
    val taskPermissions: List<String> = emptyList(),
    val from: LocalDate = LocalDate.MIN,
    val to: LocalDate = LocalDate.MIN,
) {
    val accounts get() = (calendars + lists).distinctBy { it.account }.size
}

/** The calendars and tasks that DAVx⁵ keeps in sync on this phone. */
class Repository(private val context: Context) {
    private val resolver = context.contentResolver
    private val events = EventStore(resolver)

    private fun granted(permissions: List<String>) =
        permissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun hasDavx5() = runCatching { context.packageManager.getPackageInfo(DAVX5_PACKAGE, 0) }.isSuccess

    /** The tasks app that DAVx⁵ uses is the one with DAVx⁵ lists in it. */
    private fun taskStore(): TaskStore? {
        val stores = TaskApp.installed(context).filter { granted(it.permissions) }.map { TaskStore(resolver, it) }
        return stores.firstOrNull { runCatching { it.lists().isNotEmpty() }.getOrDefault(false) }
    }

    fun load(from: LocalDate, to: LocalDate): Contents {
        if (!granted(CALENDAR_PERMISSIONS)) return Contents(Access.NoPermission)
        val calendars = events.calendars()
        val store = taskStore()
        val lists = store?.lists().orEmpty()
        val access = when {
            calendars.isNotEmpty() || lists.isNotEmpty() -> Access.Ready
            hasDavx5() -> Access.NoCalendars
            else -> Access.NoDavx5
        }
        return Contents(
            access, calendars, lists,
            entries = events.between(from, to, calendars) + tasks(store, lists),
            taskPermissions = if (store != null) emptyList() else TaskApp.installed(context).filterNot { granted(it.permissions) }.flatMap { it.permissions },
            from = from, to = to,
        )
    }

    /** Trouble in the tasks app must not hide the calendar. */
    private fun tasks(store: TaskStore?, lists: List<Source>): List<Entry> = try {
        store?.all(lists).orEmpty()
    } catch (e: RuntimeException) {
        Log.w("Repository", "Tasks could not be read", e)
        emptyList()
    }

    private fun tasksOrFail() = taskStore() ?: error("There is no tasks app")

    /** With [all] the whole series of a repeating event. A repeating task is always changed as a whole. */
    fun draft(entry: Entry, all: Boolean): Draft? = when {
        entry.isTask -> tasksOrFail().draft(entry.seriesId ?: entry.rowId)
        all || entry.rule == null -> events.draft(entry.rowId)
        else -> events.draftOne(entry)
    }
    fun save(draft: Draft): Undo = draft.settled().let { if (it.task) tasksOrFail().save(it) else events.save(it) }
    fun delete(entry: Entry, all: Boolean) = if (entry.isTask) tasksOrFail().delete(entry, all) else events.delete(entry, all)
    fun setDone(entry: Entry, done: Boolean) = tasksOrFail().setDone(entry, done)

    /** A tasks app reminds of its own tasks. */
    fun reminders(entry: Entry): List<Int> = if (entry.isTask) emptyList() else events.reminders(entry.rowId).sorted()

    fun remindedAt(time: Long): List<Entry> = if (granted(CALENDAR_PERMISSIONS)) events.remindedAt(time) else emptyList()
    fun reminded(time: Long) = events.reminded(time)

    /** Emits when DAVx⁵ or another app changes something. */
    fun changes(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { trySend(Unit) }
        }
        if (granted(CALENDAR_PERMISSIONS)) resolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer)
        TaskApp.installed(context).filter { granted(it.permissions) }
            .forEach { resolver.registerContentObserver(TaskStore(resolver, it).uri, true, observer) }
        awaitClose { resolver.unregisterContentObserver(observer) }
    }.conflate()

    /**
     * Accounts with something here that Android keeps hidden from this app. It drops a request to sync
     * those without a word, until the user has picked them once in the system's account list.
     */
    fun hiddenAccounts(contents: Contents): List<Account> {
        val visible = AccountManager.get(context).getAccountsByType(DAVX5_ACCOUNT_TYPE).toSet()
        return (contents.calendars + contents.lists).map { Account(it.account, DAVX5_ACCOUNT_TYPE) }.distinct() - visible
    }

    /** Asks DAVx⁵ to sync now, for every account that has something here. */
    fun sync(contents: Contents) {
        val extras = Bundle().apply {
            putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
            putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
        }
        fun ask(sources: List<Source>, authority: String) = sources.map { it.account }.distinct()
            .forEach { ContentResolver.requestSync(Account(it, DAVX5_ACCOUNT_TYPE), authority, extras) }
        ask(contents.calendars, CalendarContract.AUTHORITY)
        if (contents.lists.isNotEmpty()) taskStore()?.let { ask(contents.lists, it.app.authority) }
    }
}
