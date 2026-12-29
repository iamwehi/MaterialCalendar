package app.materialcalendar.widget

import android.content.Context
import android.os.Build
import android.text.format.DateFormat
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.materialcalendar.MainActivity
import app.materialcalendar.R
import app.materialcalendar.data.Access
import app.materialcalendar.data.Clock
import app.materialcalendar.data.Contents
import app.materialcalendar.data.Entry
import app.materialcalendar.data.Repository
import app.materialcalendar.data.Slot
import app.materialcalendar.data.minutes
import app.materialcalendar.data.on
import app.materialcalendar.data.shownTitle
import app.materialcalendar.data.weekday
import app.materialcalendar.ui.MossDark
import app.materialcalendar.ui.MossLight
import app.materialcalendar.ui.onBlack
import app.materialcalendar.ui.tint
import app.materialcalendar.ui.wantsBlack
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

private val Small = DpSize(110.dp, 110.dp)
private val Wide = DpSize(250.dp, 110.dp)
private val Tall = DpSize(250.dp, 280.dp)

private val LocalPrimary = staticCompositionLocalOf { MossLight.primary to MossDark.primary }

/** Whether the dark widget is pure black, like the app. */
private val LocalBlack = staticCompositionLocalOf { false }

/** An event that is still to come. [day] is the day it is shown for. */
private class Next(val slot: Slot, val day: LocalDate)

/** What is next: two entries when small, with a button when wide, and with all-day events and tasks when tall. */
class CalendarWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(Small, Wide, Tall))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val first = read(context)
        val dynamic = Build.VERSION.SDK_INT >= 31
        val primary = if (dynamic) {
            Color(context.getColor(android.R.color.system_accent1_600)) to Color(context.getColor(android.R.color.system_accent1_200))
        } else MossLight.primary to MossDark.primary
        provideContent {
            // While a widget is in use, an update does not come through provideGlance again.
            val change by changes.collectAsState()
            val contents by produceState(first, change) { value = read(context) }
            val black = remember(change) { wantsBlack(context) }
            val colors = when {
                black && dynamic -> ColorProviders(dynamicLightColorScheme(context), dynamicDarkColorScheme(context).onBlack())
                black -> ColorProviders(MossLight, MossDark.onBlack())
                dynamic -> GlanceTheme.colors
                else -> ColorProviders(MossLight, MossDark)
            }
            GlanceTheme(colors) {
                CompositionLocalProvider(LocalPrimary provides primary, LocalBlack provides black) { Content(contents, LocalDateTime.now()) }
            }
        }
    }
}

/** Counts up when the widgets have to read the calendar again. */
private val changes = MutableStateFlow(0)

private suspend fun read(context: Context): Contents = withContext(Dispatchers.IO) {
    val today = LocalDate.now()
    try {
        Repository(context).load(today, today.plusDays(7))
    } catch (e: RuntimeException) {
        Log.w("CalendarWidget", "The calendar could not be read", e)
        Contents(Access.NoPermission)
    }
}

@Composable
private fun Content(contents: Contents, now: LocalDateTime) {
    val context = LocalContext.current
    val size = LocalSize.current
    val tall = size.height >= Tall.height
    val wide = size.width >= Wide.width
    val today = now.toLocalDate()
    val minute = now.toLocalTime().minutes()
    val slots = contents.entries.on(today, today)
    // Later days fill the rows that today leaves free.
    val events = (0L..7).flatMap { ahead ->
        val day = today.plusDays(ahead)
        contents.entries.on(day, today).filter { !it.entry.isTask && !it.flat && (ahead > 0 || it.end > minute) }
            // The rest of an event that began before is not something new.
            .filter { ahead == 0L || it.entry.day == day }.map { Next(it, day) }
    }.take(if (tall) 3 else 2)
    val allDay = slots.firstOrNull { it.flat && !it.entry.isTask }
    val tasks = slots.filter { it.entry.isTask && !it.entry.done }.take(2)

    val background = when {
        !LocalBlack.current -> GlanceTheme.colors.widgetBackground
        // By day it stays what it is without black: that is the colour Glance takes.
        Build.VERSION.SDK_INT >= 31 -> ColorProvider(Color(context.getColor(android.R.color.system_accent2_50)), Color.Black)
        else -> ColorProvider(MossLight.surfaceContainer, Color.Black)
    }
    Box(
        GlanceModifier.fillMaxSize().appWidgetBackground().background(ImageProvider(R.drawable.widget_background), colorFilter = ColorFilter.tint(background))
            .padding(12.dp).clickable(actionStartActivity(android.content.Intent(context, MainActivity::class.java))),
    ) {
        if (contents.access != Access.Ready) return@Box Notice("Open the calendar to set it up")
        if (tall) {
            Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth().height(48.dp)) {
                    if (allDay != null) AllDay(allDay) else Today(today)
                    Spacer(GlanceModifier.width(8.dp))
                    Add(GlanceModifier.width(56.dp).fillMaxHeight())
                }
                Spacer(GlanceModifier.height(8.dp))
                Events(events, today, minute, short = false, GlanceModifier.defaultWeight().fillMaxWidth())
                if (tasks.isNotEmpty()) Spacer(GlanceModifier.height(8.dp))
                tasks.forEachIndexed { i, slot ->
                    if (i > 0) Spacer(GlanceModifier.height(3.dp))
                    Task(slot, row(i, tasks.size))
                }
            }
        } else Row(GlanceModifier.fillMaxSize()) {
            Events(events, today, minute, short = !wide, GlanceModifier.defaultWeight().fillMaxHeight())
            if (wide) {
                Spacer(GlanceModifier.width(8.dp))
                Add(GlanceModifier.width(56.dp).fillMaxHeight())
            }
        }
    }
}

/** Glance rounds all corners alike, so rows that belong together have a drawn background. */
@DrawableRes
private fun row(i: Int, n: Int) = when {
    n == 1 -> R.drawable.row_single
    i == 0 -> R.drawable.row_first
    i == n - 1 -> R.drawable.row_last
    else -> R.drawable.row_middle
}

private fun GlanceModifier.shape(@DrawableRes shape: Int, color: ColorProvider) = background(ImageProvider(shape), colorFilter = ColorFilter.tint(color))

private class Tones(val mark: ColorProvider, val card: ColorProvider, val onCard: ColorProvider)

@Composable
private fun tones(entry: Entry): Tones {
    val (day, night) = LocalPrimary.current
    val light = tint(entry.source.color, day, false)
    val dark = tint(entry.source.color, night, true, LocalBlack.current)
    return Tones(ColorProvider(light.mark, dark.mark), ColorProvider(light.card, dark.card), ColorProvider(light.onCard, dark.onCard))
}

private fun title(color: ColorProvider) = TextStyle(color, 15.sp, FontWeight.Medium)
private fun meta(color: ColorProvider) = TextStyle(color, 13.sp)

@Composable
private fun Notice(text: String) = Box(GlanceModifier.fillMaxSize(), Alignment.Center) { Text(text, style = title(GlanceTheme.colors.onSurfaceVariant)) }

@Composable
private fun Events(events: List<Next>, today: LocalDate, now: Int, short: Boolean, modifier: GlanceModifier) {
    val context = LocalContext.current
    val clock = Clock(DateFormat.is24HourFormat(context))
    Column(modifier) {
        if (events.isEmpty()) Notice("Nothing planned")
        events.forEachIndexed { i, next ->
            val entry = next.slot.entry
            val tones = tones(entry)
            val running = next.day == today && next.slot.start <= now
            val at = if (running) "Until " + clock.time(entry.end) else if (short) clock.time(next.slot.start) else clock.range(entry)
            val text = listOfNotNull(
                if (next.day == today) at else next.day.weekday() + " " + at, entry.place.lineSequence().first().takeIf { !short && it.isNotBlank() },
            ).joinToString()
            if (i > 0) Spacer(GlanceModifier.height(3.dp))
            Column(
                GlanceModifier.fillMaxWidth().defaultWeight().shape(row(i, events.size), tones.card).padding(horizontal = 14.dp, vertical = 4.dp)
                    .clickable(actionStartActivity(MainActivity.openIntent(context, entry))),
                Alignment.CenterVertically,
            ) {
                Text(entry.shownTitle, style = title(tones.onCard), maxLines = 1)
                Text(text, style = meta(tones.onCard), maxLines = 1)
            }
        }
    }
}

@Composable
private fun RowScope.AllDay(slot: Slot) {
    val tones = tones(slot.entry)
    Row(
        GlanceModifier.defaultWeight().fillMaxHeight().shape(R.drawable.row_single, tones.card).padding(horizontal = 16.dp)
            .clickable(actionStartActivity(MainActivity.openIntent(LocalContext.current, slot.entry))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(slot.entry.shownTitle, GlanceModifier.defaultWeight(), title(tones.onCard), 1)
        Text("All day", style = meta(tones.onCard))
    }
}

@Composable
private fun RowScope.Today(today: LocalDate) = Row(GlanceModifier.defaultWeight().fillMaxHeight().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(today.weekday() + " " + today.dayOfMonth, style = TextStyle(GlanceTheme.colors.onSurface, 20.sp, FontWeight.Bold))
}

@Composable
private fun Add(modifier: GlanceModifier) = Box(
    modifier.shape(R.drawable.row_single, GlanceTheme.colors.tertiaryContainer).clickable(actionStartActivity(MainActivity.newIntent(LocalContext.current)))
        .semantics { contentDescription = "New event or task" },
    Alignment.Center,
) { Image(ImageProvider(R.drawable.ic_add), null, GlanceModifier.size(24.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.onTertiaryContainer)) }

@Composable
private fun Task(slot: Slot, @DrawableRes shape: Int) {
    val entry = slot.entry
    val context = LocalContext.current
    val clock = Clock(DateFormat.is24HourFormat(context))
    Row(GlanceModifier.fillMaxWidth().height(48.dp).shape(shape, GlanceTheme.colors.surface), verticalAlignment = Alignment.CenterVertically) {
        Box(
            GlanceModifier.size(48.dp).clickable(actionRunCallback<TaskDone>(actionParametersOf(TaskDone.Id to entry.id)))
                .semantics { contentDescription = entry.shownTitle + ", mark as done" },
            Alignment.Center,
        ) { Image(ImageProvider(R.drawable.ic_circle), null, GlanceModifier.size(24.dp), colorFilter = ColorFilter.tint(tones(entry).mark)) }
        Row(
            GlanceModifier.defaultWeight().fillMaxHeight().padding(end = 14.dp).clickable(actionStartActivity(MainActivity.openIntent(context, entry))),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(entry.shownTitle, GlanceModifier.defaultWeight(), title(GlanceTheme.colors.onSurface), 1)
            Text(if (slot.late) "From " + entry.day!!.weekday() else clock.meta(slot, entry.day!!), style = meta(GlanceTheme.colors.onSurfaceVariant), maxLines = 1)
        }
    }
}

/** Ticks a task off from the home screen. */
class TaskDone : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[Id] ?: return
        withContext(Dispatchers.IO) {
            try {
                val repository = Repository(context)
                val today = LocalDate.now()
                repository.load(today, today).entries.firstOrNull { it.isTask && it.id == id && !it.done && it.source.writable }?.let { repository.setDone(it, true) }
            } catch (e: Exception) {
                Log.w("CalendarWidget", "The task was not changed", e)
            }
        }
        refreshWidgets(context)
    }

    companion object { val Id = ActionParameters.Key<Long>("id") }
}

class CalendarWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = CalendarWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetUpdates.watch(context)
    }
}

suspend fun refreshWidgets(context: Context) {
    changes.update { it + 1 }
    CalendarWidget().updateAll(context)
}
