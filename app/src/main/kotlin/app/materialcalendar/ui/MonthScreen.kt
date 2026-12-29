package app.materialcalendar.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.materialcalendar.data.Slot
import app.materialcalendar.data.fullText
import app.materialcalendar.data.isoWeek
import app.materialcalendar.data.monday
import app.materialcalendar.data.plural
import app.materialcalendar.data.weekday
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.drop

private val WeekColumn = 34.dp
private val WeekHeight = 58.dp
private val WeekGap = 2.dp

private fun page(month: YearMonth) = month.year * 12 + month.monthValue - 1
private fun month(page: Int): YearMonth = YearMonth.of(page / 12, page % 12 + 1)
private fun weeks(month: YearMonth): Int =
    ((month.atEndOfMonth().monday().toEpochDay() - month.atDay(1).monday().toEpochDay()) / 7 + 1).toInt()

@Composable
fun MonthScreen(model: CalendarModel) {
    val colors = MaterialTheme.colorScheme
    val shown = YearMonth.from(model.cursor)
    val pager = rememberPagerState(page(shown)) { 12 * 4000 }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.drop(1).collect { model.showMonth(month(it)) } }
    LaunchedEffect(shown) {
        val target = page(shown)
        if (target != pager.settledPage && target != pager.targetPage) {
            if (kotlin.math.abs(target - pager.currentPage) > 2) pager.scrollToPage(target) else pager.animateScrollToPage(target)
        }
    }
    val rows = weeks(month(pager.targetPage))
    val height by animateDpAsState(WeekHeight * rows + WeekGap * (rows - 1), label = "weeks")

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 10.dp, bottom = 2.dp).silent()) {
            Spacer(Modifier.width(WeekColumn))
            val monday = model.cursor.monday()
            for (i in 0L until 7) {
                Text(monday.plusDays(i).weekday(), Modifier.weight(1f), colors.onSurfaceVariant, style = Type.label, textAlign = TextAlign.Center)
            }
        }
        HorizontalPager(pager, Modifier.fillMaxWidth().height(height), verticalAlignment = Alignment.Top) { MonthGrid(model, month(it)) }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.weight(1f).clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(colors.surfaceContainer)) { Agenda(model) }
    }
}

@Composable
private fun MonthGrid(model: CalendarModel, month: YearMonth) {
    val colors = MaterialTheme.colorScheme
    val first = month.atDay(1).monday()
    Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 10.dp), Arrangement.spacedBy(WeekGap)) {
        for (w in 0L until weeks(month)) {
            val monday = first.plusWeeks(w)
            Row(Modifier.height(WeekHeight), verticalAlignment = Alignment.CenterVertically) {
                Text("W${monday.isoWeek()}", Modifier.width(WeekColumn), colors.onSurfaceVariant, style = Type.hour, textAlign = TextAlign.Center, maxLines = 1)
                for (i in 0L until 7) MonthDay(model, monday.plusDays(i), month, Modifier.weight(1f).height(WeekHeight))
            }
        }
    }
}

@Composable
private fun MonthDay(model: CalendarModel, day: LocalDate, month: YearMonth, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val slots = model.slots(day)
    val on = day == model.cursor
    val today = day == model.today
    val inside = YearMonth.from(day) == month
    val tasks = slots.count { it.entry.isTask }
    val label = day.fullText() + ", " + plural(slots.size - tasks, "event") + if (tasks > 0) ", " + plural(tasks, "task") else ""
    val fill = if (on) colors.secondaryContainer else colors.secondaryContainer.copy(alpha = 0f)
    Box(modifier) {
        Press({ model.jump(day) }, Modifier.fillMaxSize(), Corners(18.dp), fill, colors.onSurface, label, on) { DayContent(slots, day, today, on, inside) }
        // Outside the rounded button, whose edge would cut the line between two days.
        Bar(slots, day)
    }
}

@Composable
private fun DayContent(slots: List<Slot>, day: LocalDate, today: Boolean, on: Boolean, inside: Boolean) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().silent(), Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
        DayNumber(
            day, today, 36.dp, if (today) Type.monthToday else if (inside) Type.monthDay else Type.monthDayOut,
            if (on) colors.onSecondaryContainer else if (inside) colors.onSurface else colors.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Row(Modifier.height(6.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
            for (slot in slots.filter { it.entry.isTask || !it.flat }.take(4)) {
                val mark = LocalTints.current(slot.entry.source.color).mark
                if (slot.entry.isTask) Box(Modifier.size(6.dp).border(1.5.dp, mark, RoundedCornerShape(3.dp)))
                else Box(Modifier.size(8.dp, 5.dp).background(mark, RoundedCornerShape(3.dp)))
            }
        }
    }
}

/** The line of an all-day event, which runs on through the days it covers. */
@Composable
private fun Bar(slots: List<Slot>, day: LocalDate) {
    val entry = slots.firstOrNull { it.flat && !it.entry.isTask }?.entry ?: return
    val start = if (entry.day == day) 2.dp else 0.dp
    val end = if (entry.lastDay == day) 2.dp else 0.dp
    Box(
        Modifier.padding(top = 42.dp).fillMaxWidth().height(4.dp).padding(start = start * 4, end = end * 4)
            .background(LocalTints.current(entry.source.color).mark, RoundedCornerShape(start, end, end, start)),
    )
}

/** Everything on the chosen day. */
@Composable
private fun Agenda(model: CalendarModel) = Refreshable(model) {
    val colors = MaterialTheme.colorScheme
    val clock = LocalClock.current
    val day = model.cursor
    val slots = model.slots(day)
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, top = 20.dp, end = 16.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        item { Text(day.fullText(), Modifier.padding(start = 4.dp, end = 4.dp, bottom = 9.dp).semantics { heading() }, colors.onSurface, style = Type.heading) }
        itemsIndexed(slots, key = { _, slot -> slot.entry.key.toString() }) { i, slot ->
            EntryCard(
                slot, Corners.row(i, slots.size), clock.meta(slot, day), { model.open(slot.entry) }, { model.toggle(slot.entry) },
                Modifier.animateItem(), showRepeat = false, taskColor = colors.surface,
            )
        }
        if (slots.isEmpty()) item { Text("Nothing planned.", Modifier.padding(horizontal = 4.dp), colors.onSurfaceVariant, style = Type.bodySmall) }
    }
}
