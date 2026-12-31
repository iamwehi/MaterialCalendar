package app.materialcalendar.ui

import android.accounts.Account
import android.app.Application
import android.content.Context
import android.util.Log
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.materialcalendar.data.Access
import app.materialcalendar.data.Contents
import app.materialcalendar.data.Draft
import app.materialcalendar.data.Entry
import app.materialcalendar.data.Key
import app.materialcalendar.data.Repository
import app.materialcalendar.data.Slot
import app.materialcalendar.data.monday
import app.materialcalendar.data.on
import app.materialcalendar.widget.refreshWidgets
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class View { Schedule, Days, Month, Tasks }

/** The line at the bottom, with what Undo does. */
class Snack(val text: String, val undo: (() -> Unit)?)

/** A change that is on the screen, but is written only when Undo is no longer possible. */
private class Pending(val key: Key, val series: Long?, val doneOn: LocalDate?, val delete: Boolean, val write: () -> Unit) {
    /** Makes sure that it is written once, whoever asks first. */
    val started = AtomicBoolean()

    fun covers(entry: Entry) =
        entry.key == key || (series != null && entry.isTask == key.task && (entry.seriesId ?: entry.rowId) == series)
}

class CalendarModel(app: Application) : AndroidViewModel(app) {
    private val repository = Repository(app)
    private val prefs = app.getSharedPreferences("calendar", Context.MODE_PRIVATE)

    var now: LocalDateTime by mutableStateOf(LocalDateTime.now()); private set
    val today: LocalDate by derivedStateOf { now.toLocalDate() }

    var view by mutableStateOf(View.entries.getOrElse(prefs.getInt("view", 0)) { View.Schedule }); private set
    var span by mutableStateOf(prefs.getInt("span", 3)); private set
    var hourHeight by mutableStateOf(prefs.getInt("hour", 64).toFloat()); private set
    var cursor: LocalDate by mutableStateOf(LocalDate.now()); private set

    /** Day from which the pages of the days view are counted. It changes only when the view jumps. */
    var anchor: LocalDate by mutableStateOf(LocalDate.now()); private set

    /** Goes up when the user asks for today, so that the hours scroll there as well. */
    var todayAsked by mutableStateOf(0); private set

    /** The first day in view in the schedule, for the month in the header. */
    var scheduleTop: LocalDate? by mutableStateOf(null)

    /** How many days the schedule reaches. */
    private var horizon by mutableStateOf(60)

    var contents by mutableStateOf<Contents?>(null); private set
    private var pending by mutableStateOf(emptyList<Pending>())
    var open by mutableStateOf<Entry?>(null); private set
    var draft by mutableStateOf<Draft?>(null)
    var snack by mutableStateOf<Snack?>(null); private set
    var syncing by mutableStateOf(false); private set

    val entries: List<Entry> by derivedStateOf {
        val all = contents?.entries.orEmpty()
        if (pending.isEmpty()) all else all.mapNotNull { entry ->
            val change = pending.lastOrNull { it.covers(entry) }
            when {
                change == null -> entry
                change.delete -> null
                else -> entry.copy(doneOn = change.doneOn)
            }
        }
    }
    private val byDay by derivedStateOf {
        val known = mutableMapOf<LocalDate, List<Slot>>()
        val list = entries
        val day = today;
        { date: LocalDate -> known.getOrPut(date) { list.on(date, day) } }
    }
    val schedule: List<LocalDate> by derivedStateOf {
        (0L until horizon).map { cursor.plusDays(it) }.filter { it == today || byDay(it).isNotEmpty() }
    }

    fun slots(date: LocalDate): List<Slot> = byDay(date)

    /** Changes are written here, so that leaving the screen does not cut one off. */
    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writing = Mutex()
    private var watch: Job? = null
    private var loading: Job? = null
    private var snackTimer: Job? = null

    fun start() {
        watch?.cancel()
        watch = viewModelScope.launch {
            launch { repository.changes().collect { load(); delay(300) } }
            load()
            while (true) {
                now = LocalDateTime.now()
                delay(60_000L - now.second * 1000L - now.nano / 1_000_000)
            }
        }
    }

    /** The app is no longer visible: finish what was waiting for Undo. */
    fun stop() {
        watch?.cancel()
        commit()
        snack = null
    }

    private fun load() {
        val from = cursor.minusDays(75)
        val to = cursor.plusDays(maxOf(75, horizon + 15).toLong())
        loading?.cancel()
        loading = viewModelScope.launch {
            contents = withContext(Dispatchers.IO) { writing.withLock { repository.load(from, to) } }
        }
    }

    private fun moveTo(day: LocalDate) {
        cursor = day
        val loaded = contents ?: return
        // Reload before the days run out: a month page needs about five weeks around it.
        if (day.minusDays(45) < loaded.from || day.plusDays(maxOf(45, horizon).toLong()) > loaded.to) load()
    }

    fun show(next: View) {
        view = next
        prefs.edit { putInt("view", next.ordinal) }
        jump(cursor)
    }

    fun jump(day: LocalDate) {
        horizon = 60
        anchor = if (span == 7) day.monday() else day
        moveTo(day)
    }

    /** A page of the days view came to rest. */
    fun settle(day: LocalDate) = moveTo(day)

    fun showDays(days: Int, day: LocalDate = cursor) {
        span = days
        prefs.edit { putInt("span", days) }
        jump(day)
    }

    fun showMore() {
        if (horizon >= 730) return
        horizon += 60
        moveTo(cursor)
    }

    fun goToday() {
        now = LocalDateTime.now()
        todayAsked++
        jump(today)
    }

    fun step(direction: Int) = when (view) {
        View.Month -> moveTo(cursor.plusMonths(direction.toLong()))
        View.Days -> moveTo(cursor.plusDays(direction.toLong() * span))
        else -> jump(cursor.plusWeeks(direction.toLong()))
    }

    fun showMonth(month: YearMonth) {
        if (YearMonth.from(cursor) != month) moveTo(month.atDay(minOf(cursor.dayOfMonth, month.lengthOfMonth())))
    }

    fun zoom(height: Float) {
        hourHeight = height.coerceIn(36f, 192f)
        prefs.edit { putInt("hour", hourHeight.toInt()) }
    }

    fun open(entry: Entry?) { open = entry }

    suspend fun reminders(entry: Entry): List<Int> = withContext(Dispatchers.IO) {
        try {
            repository.reminders(entry)
        } catch (e: RuntimeException) {
            Log.w("CalendarModel", "Reminders could not be read", e)
            emptyList()
        }
    }

    /** True once: events that come in with a reminder need notifications without anyone setting one here. */
    fun firstAskForNotifications(): Boolean = !prefs.getBoolean("notifications", false).also { prefs.edit { putBoolean("notifications", true) } }

    fun openFromOutside(task: Boolean, id: Long, day: LocalDate?) {
        if (day != null) jump(day)
        viewModelScope.launch {
            // What is loaded can be from before the last sync, or from around another day. Then it comes with the next load.
            withTimeoutOrNull(10_000) {
                open = snapshotFlow { contents }.mapNotNull { loaded ->
                    loaded?.entries?.firstOrNull { it.isTask == task && it.id == id && (task || it.day == day) }
                }.first()
            }
        }
    }

    fun createWhenLoaded() = whenLoaded { if (it.access == Access.Ready) create(today) }

    private fun whenLoaded(then: (Contents) -> Unit) {
        viewModelScope.launch { then(snapshotFlow { contents }.filterNotNull().first()) }
    }

    /** Where a new event or task can go. */
    fun sources(task: Boolean) = (if (task) contents?.lists else contents?.calendars).orEmpty().filter { it.writable }

    fun usualSource(task: Boolean): Long? {
        val last = prefs.getLong(if (task) "list" else "calendar", -1)
        return sources(task).let { all -> (all.firstOrNull { it.id == last } ?: all.firstOrNull())?.id }
    }

    fun create(day: LocalDate = cursor, time: LocalTime? = null) {
        val task = sources(false).isEmpty() || (view == View.Tasks && sources(true).isNotEmpty())
        if (sources(task).isEmpty()) return say("There is no calendar that can be changed", null)
        val next = now.plusHours(1).truncatedTo(ChronoUnit.HOURS)
        val start = when {
            time != null -> day.atTime(time)
            task -> today.atTime(9, 0)
            day == today -> next
            else -> day.atTime(9, 0)
        }
        draft = Draft(task = task, start = start, sourceId = usualSource(task))
    }

    fun edit(entry: Entry, all: Boolean) = attempt("This could not be opened") {
        commitNow()
        val loaded = repository.draft(entry, all) ?: error("It is gone")
        withContext(Dispatchers.Main) { draft = loaded }
    }

    fun save() {
        val saving = draft ?: return
        if (saving.endsBeforeStart || saving.sourceId == null) return
        draft = null
        open = null
        val what = if (saving.task) "Task" else "Event"
        prefs.edit { putLong(if (saving.task) "list" else "calendar", saving.sourceId) }
        attempt("$what not saved") {
            commitNow()
            val undo = writing.withLock { repository.save(saving) }
            withContext(Dispatchers.Main) {
                if (saving.isNew && saving.hasDay && view != View.Tasks) jump(saving.settled().start.toLocalDate())
                say(if (saving.isNew) "$what added" else "$what saved") { attempt("Could not undo") { writing.withLock { undo() } } }
            }
        }
    }

    fun delete(entry: Entry, all: Boolean) {
        open = null
        val what = if (entry.isTask) "Task" else "Event"
        later(
            Pending(entry.key, if (all) entry.seriesId ?: entry.rowId else null, null, true) { repository.delete(entry, all) },
            what + (if (all && entry.repeats) "s" else "") + " deleted",
        )
    }

    fun toggle(entry: Entry) {
        open = null
        // A second tap takes back a change that is not written yet.
        if (snack?.undo != null && pending.lastOrNull()?.let { it.key == entry.key && !it.delete && !it.started.get() } == true) return undo()
        val done = !entry.done
        later(
            Pending(entry.key, null, if (done) today else null, false) { repository.setDone(entry, done) },
            if (done) "Task done" else "Task open again",
        )
    }

    private fun later(change: Pending, text: String) {
        commit()
        pending += change
        say(text) { pending -= change }
    }

    fun undo() {
        val undo = snack?.undo
        snackTimer?.cancel()
        snack = null
        undo?.invoke()
    }

    private fun say(text: String, undo: (() -> Unit)?) {
        snackTimer?.cancel()
        snack = Snack(text, undo)
        snackTimer = viewModelScope.launch {
            delay(6000)
            snack = null
            commit()
        }
    }

    private fun commit() {
        val changes = pending
        if (changes.any { !it.started.get() }) attempt("The change was not saved") { commitNow(changes) }
    }

    private suspend fun commitNow(changes: List<Pending> = pending) {
        val mine = changes.filter { it.started.compareAndSet(false, true) }
        if (mine.isEmpty()) return
        try {
            val loaded = contents
            val fresh = writing.withLock {
                mine.forEach { it.write() }
                loaded?.let { repository.load(it.from, it.to) }
            }
            // Show what was written before the change itself is forgotten, so that nothing flickers.
            withContext(Dispatchers.Main) { if (fresh != null && contents?.from == fresh.from) contents = fresh }
        } finally {
            withContext(NonCancellable + Dispatchers.Main) { pending -= mine.toSet() }
        }
    }

    private fun attempt(problem: String, work: suspend () -> Unit) {
        writer.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Providers live in other apps, and can also fail with checked exceptions.
                Log.w("CalendarModel", problem, e)
                withContext(Dispatchers.Main) { say(problem, null) }
            }
            withContext(Dispatchers.Main) { load() }
            refreshWidgets(getApplication())
        }
    }

    /** An account that the user has to pick before it can be synced from here. */
    var accountToPick by mutableStateOf<Account?>(null); private set
    private val notPicked = mutableSetOf<Account>()

    fun accountPicked(picked: Boolean) {
        val account = accountToPick ?: return
        accountToPick = null
        // Asked once each time the app runs, not on every pull.
        if (!picked) notPicked += account
        sync()
    }

    fun sync() {
        val loaded = contents?.takeIf { it.access == Access.Ready } ?: return
        accountToPick = repository.hiddenAccounts(loaded).firstOrNull { it !in notPicked }
        if (accountToPick != null) return
        if (repository.hiddenAccounts(loaded).size == loaded.accounts) return say("Android did not allow a sync from here", null)
        viewModelScope.launch {
            syncing = true
            withContext(Dispatchers.IO) { commitNow(); repository.sync(loaded) }
            // DAVx⁵ does not say when it is finished. What it brings in shows up by itself.
            delay(1200)
            syncing = false
        }
    }
}
