package app.materialcalendar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.materialcalendar.data.Slot
import app.materialcalendar.data.describeRule
import app.materialcalendar.data.fullText
import app.materialcalendar.data.minutes
import app.materialcalendar.data.taskGroups
import app.materialcalendar.data.weekday
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Refreshable(model: CalendarModel, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    PullToRefreshBox(model.syncing, model::sync, modifier.fillMaxSize()) { content() }
}

/** Key of the part of today that is over. The other keys in the schedule are days. */
private const val EARLIER = "earlier"

@Composable
fun ScheduleScreen(model: CalendarModel) = Refreshable(model) {
    val colors = MaterialTheme.colorScheme
    val clock = LocalClock.current
    val days = model.schedule
    val list = rememberLazyListState()
    // What is over today is an item of its own, so that the list can start below it.
    val minute = model.now.toLocalTime().minutes()
    val (earlier, ahead) = model.slots(model.today).partition { it.over(minute) }
    val startsToday = days.firstOrNull() == model.today
    // Asked for before the new days are laid out: otherwise the list holds on to the day it showed.
    LaunchedEffect(model.anchor, model.todayAsked) { list.requestScrollToItem(if (startsToday && earlier.isNotEmpty()) 1 else 0) }
    LaunchedEffect(model, list) {
        snapshotFlow { list.layoutInfo.visibleItemsInfo.firstOrNull()?.let { if (it.key == EARLIER) model.today else (it.key as? Long)?.let(LocalDate::ofEpochDay) } }
            .collect { model.scheduleTop = it }
    }
    LaunchedEffect(model, list) {
        snapshotFlow { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= list.layoutInfo.totalItemsCount - 3 }
            .collect { nearEnd -> if (nearEnd) model.showMore() }
    }

    /** Cards of [day]. [from] of its [total] cards are in the item above. */
    @Composable
    fun Cards(day: LocalDate, slots: List<Slot>, from: Int, total: Int, modifier: Modifier) = Column(modifier, Arrangement.spacedBy(3.dp)) {
        slots.forEachIndexed { i, slot ->
            EntryCard(
                slot, Corners.row(from + i, total), clock.meta(slot, day), { model.open(slot.entry) }, { model.toggle(slot.entry) },
                now = model.now.takeIf { day == model.today },
            )
        }
    }
    LazyColumn(
        // No more room at the top than between cards, or the edge of an earlier card shows there.
        Modifier.fillMaxSize(), list, PaddingValues(start = 12.dp, top = 3.dp, end = 16.dp, bottom = FloatingSpace),
    ) {
        for (day in days) {
            val today = day == model.today
            if (today && earlier.isNotEmpty()) item(EARLIER) {
                Cards(day, earlier, 0, earlier.size + ahead.size, Modifier.animateItem().fillMaxWidth().padding(start = 62.dp, bottom = 3.dp))
            }
            item(day.toEpochDay()) {
                val slots = if (today) ahead else model.slots(day)
                val above = if (today) earlier.size else 0
                Row(Modifier.animateItem().padding(bottom = 20.dp), Arrangement.spacedBy(10.dp)) {
                    Column(
                        Modifier.width(52.dp).semantics(mergeDescendants = true) { heading(); contentDescription = day.fullText() },
                        Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally,
                    ) {
                        Text(day.weekday(), Modifier.silent(), if (today) colors.primary else colors.onSurfaceVariant, style = Type.label)
                        Box(Modifier.silent()) { DayNumber(day, today, 46.dp, Type.dayNumber) }
                    }
                    if (slots.isEmpty()) {
                        Box(Modifier.weight(1f).heightIn(min = 64.dp).padding(start = 4.dp), Alignment.CenterStart) {
                            Text(if (above > 0) "Nothing more today." else "Nothing planned.", color = colors.onSurfaceVariant, style = Type.bodySmall)
                        }
                    } else Cards(day, slots, above, above + slots.size, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun TasksScreen(model: CalendarModel, onAskPermission: (List<String>) -> Unit) {
    val contents = model.contents ?: return
    if (contents.lists.isEmpty()) return TasksSetup(contents.taskPermissions, onAskPermission)
    Refreshable(model) {
        val colors = MaterialTheme.colorScheme
        val clock = LocalClock.current
        val today = model.today
        val groups = remember(model.entries, today) { model.entries.taskGroups(today) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = FloatingSpace)) {
            groups.forEachIndexed { g, group ->
                item(group.name) {
                    val color = when (group.name) {
                        "Late" -> colors.error
                        "Today" -> colors.primary
                        else -> colors.onSurfaceVariant
                    }
                    Text(
                        group.name, Modifier.animateItem().padding(start = 4.dp, top = if (g == 0) 0.dp else 20.dp, bottom = 8.dp).semantics { heading() },
                        color, style = Type.group,
                    )
                }
                itemsIndexed(group.slots, key = { _, slot -> slot.entry.id }) { i, slot ->
                    val entry = slot.entry
                    val meta = listOfNotNull(
                        entry.day?.takeIf { it > today }?.fullText(),
                        clock.meta(slot, today).ifEmpty { null },
                        entry.rule?.let { rule -> describeRule(rule, entry.day).substringBefore(" on ").replaceFirstChar { it.lowercase() } },
                    ).joinToString().replaceFirstChar { it.uppercase() }
                    EntryCard(
                        slot, Corners.row(i, group.slots.size), meta, { model.open(entry) }, { model.toggle(entry) },
                        Modifier.animateItem().padding(bottom = 3.dp),
                    )
                }
            }
            if (groups.isEmpty()) item { Text("Nothing to do.", Modifier.fillMaxWidth().padding(4.dp), colors.onSurfaceVariant, style = Type.bodySmall) }
        }
    }
}
