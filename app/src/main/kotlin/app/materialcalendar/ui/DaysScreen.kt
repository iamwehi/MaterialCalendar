package app.materialcalendar.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import app.materialcalendar.data.Entry
import app.materialcalendar.data.fullText
import app.materialcalendar.data.minutes
import app.materialcalendar.data.monday
import app.materialcalendar.data.plural
import app.materialcalendar.data.shownTitle
import app.materialcalendar.data.weekday
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private val Gutter = 56.dp
private const val MIDDLE = 10_000

@Composable
fun DaysScreen(model: CalendarModel) {
    val span = model.span
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    fun top(hour: Float) = with(density) { (hour * model.hourHeight).dp.roundToPx() }.coerceAtLeast(0)
    LaunchedEffect(Unit) { scroll.scrollTo(top(model.now.toLocalTime().minutes() / 60f - 2)) }
    LaunchedEffect(Unit) {
        snapshotFlow { model.todayAsked }.drop(1).collect { scroll.animateScrollTo(top(model.now.toLocalTime().minutes() / 60f - 2)) }
    }

    /** Keeps the hour under [at] (pixels from the top of the view) where it is. */
    fun zoom(height: Float, at: Float) {
        val before = model.hourHeight
        model.zoom(height)
        val target = (scroll.value + at) * model.hourHeight / before - at
        scope.launch { scroll.scrollTo(target.roundToInt().coerceAtLeast(0)) }
    }

    Column(Modifier.fillMaxSize()) {
        Controls(model) { factor -> zoom(model.hourHeight * factor, scroll.viewportSize / 3f) }
        // A jump starts a new row of pages; swiping only moves along it.
        key(model.anchor, span) {
            val anchor = model.anchor
            val pager = rememberPagerState(MIDDLE) { 2 * MIDDLE }
            fun dayOf(page: Int): LocalDate = anchor.plusDays((page - MIDDLE).toLong() * span)
            LaunchedEffect(pager) {
                snapshotFlow { pager.settledPage }.drop(1).distinctUntilChanged().collect { model.settle(dayOf(it)) }
            }
            LaunchedEffect(model.cursor) {
                val page = MIDDLE + Math.floorDiv(model.cursor.toEpochDay() - anchor.toEpochDay(), span.toLong()).toInt()
                if (page != pager.settledPage && page != pager.targetPage) pager.animateScrollToPage(page)
            }
            val first = dayOf(pager.currentPage)
            val shown = (0L until span).map { first.plusDays(it) }
            DayStrip(model, shown, first)
            AllDay(model, shown)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Hours(model, scroll, shown, ::zoom) {
                HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
                    Row(Modifier.fillMaxSize()) {
                        for (i in 0L until span) DayColumn(model, dayOf(page).plusDays(i), Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun Controls(model: CalendarModel, onZoom: (Float) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), Arrangement.SpaceBetween) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            listOf(1 to "1 day", 3 to "3 days", 7 to "Week").forEachIndexed { i, (days, name) ->
                val on = model.span == days
                Press(
                    { model.showDays(days) }, Modifier.height(44.dp), Corners.side(i, 3, on),
                    if (on) colors.secondaryContainer else colors.surfaceContainer, if (on) colors.onSecondaryContainer else colors.onSurface, selected = on,
                ) { Text(name, Modifier.padding(horizontal = 16.dp), style = Type.chip) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Press({ onZoom(1 / 1.3f) }, Modifier.size(46.dp, 44.dp), Corners.side(0, 2), colors.surfaceContainer, label = "Shorter hours") {
                Icon(Icons.Shorter, null, Modifier.size(22.dp))
            }
            Press({ onZoom(1.3f) }, Modifier.size(46.dp, 44.dp), Corners.side(1, 2), colors.surfaceContainer, label = "Taller hours") {
                Icon(Icons.Taller, null, Modifier.size(22.dp))
            }
        }
    }
}

/** The days over the columns. With one day it is the week around it, to pick another. */
@Composable
private fun DayStrip(model: CalendarModel, shown: List<LocalDate>, first: LocalDate) {
    val colors = MaterialTheme.colorScheme
    val one = shown.size == 1
    val days = if (one) (0L until 7).map { first.monday().plusDays(it) } else shown
    Row(Modifier.fillMaxWidth().padding(start = if (one) 8.dp else Gutter, end = 8.dp, bottom = 8.dp)) {
        for (day in days) {
            val text = if (one && day == first) colors.onSecondaryContainer else colors.onSurface
            Press(
                { model.showDays(1, day) }, Modifier.weight(1f).height(66.dp), Corners(20.dp),
                if (one && day == first) colors.secondaryContainer else colors.secondaryContainer.copy(alpha = 0f), text,
                label = day.fullText(), selected = if (one) day == first else null,
            ) {
                Column(Modifier.silent(), Arrangement.spacedBy(1.dp), Alignment.CenterHorizontally) {
                    Text(day.weekday(), color = if (text == colors.onSurface) colors.onSurfaceVariant else text, style = Type.label)
                    DayNumber(day, day == model.today, 38.dp, Type.stripNumber, text)
                }
            }
        }
    }
}

private class Strip(val at: Int, val length: Int, val corners: Corners, val label: String, val content: @Composable () -> Unit, val onClick: () -> Unit, val color: Color, val outline: Color?)

@Composable
private fun AllDay(model: CalendarModel, shown: List<LocalDate>) {
    val colors = MaterialTheme.colorScheme
    val strips = mutableListOf<Strip>()
    shown.forEachIndexed { i, day ->
        for (slot in model.slots(day)) {
            val entry = slot.entry
            val from = entry.day ?: continue
            // An event that began earlier is drawn once, from the first day in view.
            if (!slot.flat || entry.isTask || (i > 0 && from < day)) continue
            val last = entry.lastDay!!
            val length = (minOf(last, shown.last()).toEpochDay() - day.toEpochDay()).toInt() + 1
            val start = if (from < day) 4.dp else 12.dp
            val end = if (last > shown.last()) 4.dp else 12.dp
            val tint = LocalTints.current(entry.source.color)
            strips += Strip(
                i, length, Corners(start, end, end, start), entry.shownTitle + ", all day",
                { Text(entry.shownTitle, color = tint.onCard, style = Type.strip, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                { model.open(entry) }, tint.card, null,
            )
        }
    }
    shown.forEachIndexed { i, day ->
        val tasks = model.slots(day).filter { it.flat && it.entry.isTask }.map { it.entry }
        val open = tasks.count { !it.done }
        if (shown.size < 7) {
            for (task in tasks) {
                val mark = LocalTints.current(task.source.color).mark
                strips += Strip(
                    i, 1, Corners(14.dp), task.shownTitle + ", task" + if (task.done) ", done" else "",
                    { TaskTitle(task, 14.dp) }, { model.open(task) }, colors.surface, mark,
                )
            }
        } else if (open > 0) {
            strips += Strip(i, 1, Corners(14.dp), day.fullText() + ", " + plural(open, "task"), {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Check(false, colors.onSurfaceVariant, colors.surface, 13.dp)
                    Text("$open", style = Type.strip)
                }
            }, { model.showDays(1, day) }, colors.surface, colors.outlineVariant)
        }
    }
    if (strips.isEmpty()) return

    Row(Modifier.fillMaxWidth().heightIn(max = 130.dp).verticalScroll(rememberScrollState()).padding(end = 8.dp, bottom = 8.dp)) {
        Box(Modifier.width(Gutter).height(28.dp).padding(end = 8.dp), Alignment.CenterEnd) {
            Text("All day", color = colors.onSurfaceVariant, style = Type.hour, maxLines = 1)
        }
        Layout(
            content = {
                for (strip in strips) {
                    Press(
                        strip.onClick,
                        Modifier.padding(horizontal = 1.dp).then(if (strip.outline == null) Modifier else Modifier.border(1.5.dp, strip.outline, RoundedCornerShape(strip.corners.topStart))),
                        strip.corners, strip.color, colors.onSurface, label = strip.label, align = Alignment.CenterStart,
                    ) { Box(Modifier.padding(horizontal = 8.dp).silent()) { strip.content() } }
                }
            },
            modifier = Modifier.weight(1f),
        ) { measurables, constraints ->
            val column = constraints.maxWidth / shown.size
            val height = 28.dp.roundToPx()
            val gap = 3.dp.roundToPx()
            // Each strip takes the first row that is free over its whole length.
            val taken = mutableListOf<BooleanArray>()
            val rows = strips.map { strip ->
                val span = strip.at until strip.at + strip.length
                var row = taken.indexOfFirst { used -> span.none { used[it] } }
                if (row < 0) { row = taken.size; taken += BooleanArray(shown.size) }
                span.forEach { taken[row][it] = true }
                row
            }
            val placeables = measurables.mapIndexed { i, it -> it.measure(Constraints.fixed(column * strips[i].length, height)) }
            layout(constraints.maxWidth, taken.size * (height + gap) - gap) {
                placeables.forEachIndexed { i, it -> it.place(strips[i].at * column, rows[i] * (height + gap)) }
            }
        }
    }
}

@Composable
private fun TaskTitle(task: Entry, size: Dp) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Check(task.done, LocalTints.current(task.source.color).mark, colors.surface, size)
        Text(
            task.shownTitle, color = if (task.done) colors.onSurfaceVariant else colors.onSurface, style = Type.strip, maxLines = 1,
            overflow = TextOverflow.Ellipsis, textDecoration = if (task.done) TextDecoration.LineThrough else null,
        )
    }
}

/** The hours at the side and the grid next to it, which scroll together. */
@Composable
private fun Hours(model: CalendarModel, scroll: ScrollState, shown: List<LocalDate>, onZoom: (Float, Float) -> Unit, columns: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val clock = LocalClock.current
    val hour = model.hourHeight.dp
    val now = model.now.toLocalTime().minutes()
    val today = model.today in shown
    val zoom by rememberUpdatedState(onZoom)
    Box(
        Modifier.fillMaxSize().pinch({ model.hourHeight }, { height, at -> zoom(height, at) }) { wider ->
            val steps = listOf(1, 3, 7)
            val next = steps.getOrNull(steps.indexOf(model.span) + if (wider) -1 else 1)
            if (next != null) model.showDays(next)
        }.verticalScroll(scroll).padding(bottom = 120.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(hour * 24).padding(end = 8.dp)) {
            Box(Modifier.width(Gutter).fillMaxHeight()) {
                for (h in 1..23) {
                    if (today && abs(h * 60 - now) / 60f * model.hourHeight <= 17) continue
                    Text(
                        clock.hour(h), Modifier.align(Alignment.TopEnd).offset(y = hour * h - 8.dp).padding(end = 8.dp),
                        colors.onSurfaceVariant, style = Type.hour, maxLines = 1,
                    )
                }
                if (today) {
                    Text(
                        clock.pill(now),
                        Modifier.align(Alignment.TopEnd).offset(y = hour * (now / 60f) - 10.dp).padding(end = 3.dp)
                            .background(colors.primary, RoundedCornerShape(10.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                        colors.onPrimary, style = Type.now, maxLines = 1, softWrap = false,
                    )
                }
            }
            Box(Modifier.weight(1f).fillMaxHeight().clipToBounds()) { columns() }
        }
    }
}

/** Two fingers: up and down makes the hours taller, sideways shows fewer or more days. */
private fun Modifier.pinch(height: () -> Float, onHeight: (Float, Float) -> Unit, onSpan: (wider: Boolean) -> Unit) = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var from: Offset? = null
        var tall = 0f
        var turned = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val fingers = event.changes.filter { it.pressed }
            if (fingers.isEmpty()) break
            if (fingers.size != 2) { from = null; continue }
            val (a, b) = fingers.map { it.position }
            val gap = Offset(abs(a.x - b.x), abs(a.y - b.y))
            val start = from ?: gap.also { from = it; tall = height() }
            val least = 40.dp.toPx()
            if (start.y >= start.x) {
                onHeight(tall * gap.y / maxOf(least, start.y), (a.y + b.y) / 2)
            } else if (!turned) {
                val ratio = gap.x / maxOf(least, start.x)
                if (ratio > 1.35f || ratio < 0.74f) { turned = true; onSpan(ratio > 1) }
            }
            event.changes.forEach { it.consume() }
        }
    }
}

@Composable
private fun DayColumn(model: CalendarModel, day: LocalDate, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val hour = model.hourHeight
    val slots = model.slots(day).filter { !it.flat }
    val span = model.span
    val step = when (span) { 1 -> 28; 3 -> 14; else -> 8 }
    val placed = layer(slots, (if (span == 7) 20f else 26f) / hour * 60, step, narrow = span > 1)
    val line = colors.outlineVariant
    BoxWithConstraints(
        modifier.fillMaxHeight()
            .semantics { contentDescription = day.fullText() + ", " + plural(slots.size, "event") }
            .drawBehind {
                val width = 1.dp.toPx()
                drawLine(line, Offset(width / 2, 0f), Offset(width / 2, size.height), width)
                for (h in 1..23) drawLine(line, Offset(0f, h * size.height / 24), Offset(size.width, h * size.height / 24), width)
            }
            .pointerInput(day) { detectTapGestures { at -> model.create(day, LocalTime.of((at.y / size.height * 24).toInt().coerceIn(0, 23), 0)) } },
    ) {
        val now = if (day == model.today) model.now.toLocalTime().minutes() else null
        for (item in placed) {
            val room = maxWidth - item.inset.dp
            val height = max(20.dp, ((item.slot.end - item.slot.start) / 60f * hour).dp)
            Block(
                model, item, item.coveredFrom(placed), now, hour,
                Modifier.offset(item.inset.dp + room * item.from, (item.slot.start / 60f * hour).dp).size(room * item.part - 1.dp, height), height,
            )
        }
        if (now != null) Box(Modifier.offset(y = (now / 60f * hour).dp - 1.dp).fillMaxWidth().height(2.dp).background(colors.primary))
    }
}

/** An event on the grid. It shows the time and the place when they fit under the title. */
@Composable
private fun Block(model: CalendarModel, item: Placed, covered: Int?, now: Int?, hour: Float, modifier: Modifier, height: Dp) {
    val colors = MaterialTheme.colorScheme
    val clock = LocalClock.current
    val entry = item.slot.entry
    val tint = LocalTints.current(entry.source.color)
    val small = model.span == 7
    val tight = height < 36.dp
    val shape = RoundedCornerShape(if (tight || small) 8.dp else 14.dp)
    val push = (item.push / 60f * hour).dp
    val side = if (small) 3.dp else 10.dp
    val above = when {
        item.push > 0 -> push + if (small) 1.dp else 4.dp
        tight -> if (height > 26.dp && !small) 6.dp else 0.dp
        else -> if (small) 3.dp else 6.dp
    }
    val style = if (small) Type.blockSmall else if (tight) Type.blockTight else Type.block
    val content = if (entry.isTask) (if (entry.done) colors.onSurfaceVariant else colors.onSurface) else tint.onCard
    // A rim in the colour of the page keeps events apart where they lie over each other.
    Box(modifier.background(colors.surface, shape).padding(1.dp)) {
        Press(
            { model.open(entry) },
            Modifier.fillMaxSize().then(if (entry.isTask) Modifier.border(1.5.dp, tint.mark, shape) else Modifier),
            Corners(if (tight || small) 8.dp else 14.dp), if (entry.isTask) colors.surface else tint.card, content,
            label = listOf(entry.shownTitle, clock.range(entry), entry.place).filter { it.isNotBlank() }.joinToString(),
            align = if (tight && item.push == 0) Alignment.CenterStart else Alignment.TopStart,
        ) {
            FittingLines(
                Modifier.fillMaxSize().padding(start = side, end = side, top = if (tight && item.push == 0) 0.dp else above).silent(),
                centered = tight && item.push == 0,
                nowAt = if (now != null && now in item.slot.start until item.slot.end) ((now - item.slot.start) / 60f * hour).dp - above else null,
                room = covered?.let { ((it - item.slot.start) / 60f * hour).dp - above },
            ) {
                if (entry.isTask) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Check(entry.done, tint.mark, colors.surface, 13.dp)
                        Text(entry.shownTitle, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, textDecoration = if (entry.done) TextDecoration.LineThrough else null)
                    }
                } else {
                    Text(
                        entry.shownTitle, style = style.copy(hyphens = Hyphens.Auto), maxLines = if (tight) 1 else Int.MAX_VALUE,
                        overflow = if (small) TextOverflow.Clip else TextOverflow.Ellipsis, softWrap = !tight,
                    )
                }
                if (!small && !tight) {
                    Text(clock.range(entry), style = Type.hour, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (entry.place.isNotBlank()) Text(entry.place, style = Type.hour)
                }
            }
        }
    }
}

/** Puts lines under each other. The first is cut to the space there is; the others show only when they fit whole and clear of the now line. */
@Composable
private fun FittingLines(modifier: Modifier, centered: Boolean, nowAt: Dp?, room: Dp?, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.mapIndexed { i, it -> it.measure(if (i == 0) loose else loose.copy(maxHeight = Constraints.Infinity)) }
        val bottom = minOf(constraints.maxHeight, room?.roundToPx() ?: Int.MAX_VALUE)
        layout(constraints.maxWidth, constraints.maxHeight) {
            var y = 0
            for ((i, placeable) in placeables.withIndex()) {
                val crossed = nowAt != null && nowAt.roundToPx() in y - 2..y + placeable.height + 2
                if (i > 0 && (y + placeable.height > bottom || crossed)) break
                placeable.place(0, if (centered) (constraints.maxHeight - placeable.height) / 2 else y)
                y += placeable.height
            }
        }
    }
}
