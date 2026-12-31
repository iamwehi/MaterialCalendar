package app.materialcalendar.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.materialcalendar.data.Entry
import app.materialcalendar.data.Slot
import app.materialcalendar.data.leftText
import app.materialcalendar.data.shownTitle
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private fun icon(path: String, stroke: Float = 2f): ImageVector = ImageVector.Builder(
    defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
).addPath(
    addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = stroke,
    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
).build()

object Icons {
    val Back = icon("M15 5l-7 7 7 7")
    val Forward = icon("M9 5l7 7-7 7")
    val Repeat = icon("M17 2l4 4-4 4M3 11V9a3 3 0 0 1 3-3h15M7 22l-4-4 4-4M21 13v2a3 3 0 0 1-3 3H3")
    val Shorter = icon("M5 12h14M8 3l4 4 4-4M8 21l4-4 4 4")
    val Taller = icon("M5 12h14M8 6l4-4 4 4M8 18l4 4 4-4")
    val Schedule = icon("M4 6h2M10 6h10M4 12h2M10 12h10M4 18h2M10 18h10")
    val Days = icon("M4 4v16M10 4h9v7h-9zM10 15h9v5h-9z")
    val Month = icon("M4 6h16v14H4zM4 11h16M8 3v4M16 3v4")
    val Tasks = icon("M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM8 12.3l2.8 2.8L16 9.5")
    val Add = icon("M12 5v14M5 12h14", 2.25f)
    val Close = icon("M6 6l12 12M18 6L6 18")
    val Clock = icon("M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 7v5l3 2")
    val Bell = icon("M6 16V11a6 6 0 0 1 12 0v5l2 2H4zM10 21h4")
    val Place = icon("M12 21s7-6.2 7-11.5a7 7 0 0 0-14 0C5 14.8 12 21 12 21zM12 12a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5z")
    val Notes = icon("M4 6h16M4 12h16M4 18h10")
    val Tick = icon("M7.8 12.3l2.9 2.9 5.6-6", 2.4f)
}

/** The nine-lobed cookie that marks today. */
object Cookie : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path()
        for (i in 0 until 108) {
            val angle = i / 108.0 * 2 * PI
            val r = 0.464 + 0.027 * cos(9 * angle)
            val x = ((0.5 + r * sin(angle)) * size.width).toFloat()
            val y = ((0.5 - r * cos(angle)) * size.height).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }
}

@Immutable
data class Corners(val topStart: Dp, val topEnd: Dp, val bottomEnd: Dp, val bottomStart: Dp) {
    constructor(all: Dp) : this(all, all, all, all)
    constructor(top: Dp, bottom: Dp) : this(top, top, bottom, bottom)

    companion object {
        /** Row [i] of [n] that belong together: round outside, tight in between. */
        fun row(i: Int, n: Int, outer: Dp = 22.dp, inner: Dp = 6.dp) = Corners(if (i == 0) outer else inner, if (i == n - 1) outer else inner)

        /** The same for buttons next to each other. A chosen one is always round. */
        fun side(i: Int, n: Int, on: Boolean = false, outer: Dp = 22.dp, inner: Dp = 8.dp): Corners {
            val start = if (on || i == 0) outer else inner
            val end = if (on || i == n - 1) outer else inner
            return Corners(start, end, end, start)
        }
    }
}

/** Something to press: its corners tighten under the finger. */
@Composable
fun Press(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    corners: Corners = Corners(22.dp),
    color: Color = Color.Transparent,
    contentColor: Color = LocalContentColor.current,
    label: String? = null,
    selected: Boolean? = null,
    role: Role = Role.RadioButton,
    align: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    @Composable fun corner(rest: Dp) = animateDpAsState(if (pressed) 12.dp else rest, label = "corner").value
    val shape = RoundedCornerShape(corner(corners.topStart), corner(corners.topEnd), corner(corners.bottomEnd), corner(corners.bottomStart))
    val fill by animateColorAsState(color, label = "fill")
    val described = if (label == null) Modifier else Modifier.semantics { contentDescription = label }
    val press = if (selected == null) {
        Modifier.clickable(touch, ripple(), role = Role.Button, onClick = onClick)
    } else {
        Modifier.toggleable(selected, touch, ripple(), role = role, onValueChange = { onClick() })
    }
    Box(modifier.clip(shape).background(fill).then(press).then(described), contentAlignment = align) {
        CompositionLocalProvider(LocalContentColor provides contentColor) { content() }
    }
}

@Composable
fun IconPress(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    Press(onClick, modifier.size(size), Corners(size / 2), label = label) { Icon(icon, null) }
}

/** The number of a day, in a cookie when it is today. */
@Composable
fun DayNumber(day: LocalDate, today: Boolean, size: Dp, style: TextStyle, color: Color = MaterialTheme.colorScheme.onSurface) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.size(size).then(if (today) Modifier.background(colors.primary, Cookie) else Modifier),
        contentAlignment = Alignment.Center,
    ) { Text("${day.dayOfMonth}", style = style, color = if (today) colors.onPrimary else color, maxLines = 1) }
}

/** The round checkbox of a task, in the colour of its list. */
@Composable
fun Check(done: Boolean, color: Color, tick: Color, size: Dp = 26.dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).padding(size / 13).background(if (done) color else Color.Transparent, CircleShape)
            .border(size / 13, color, CircleShape),
        contentAlignment = Alignment.Center,
    ) { if (done) Icon(Icons.Tick, null, tint = tick, modifier = Modifier.size(size)) }
}

/** An event or task in a list: the schedule, the chosen day of the month, or the tasks. */
/** Height in dp of an event in a list. Longer events are taller, but a whole day still fits on the screen. */
fun cardHeight(minutes: Int): Float = (36 + minutes * 0.4f).coerceIn(48f, 180f)

@Composable
fun EntryCard(
    slot: Slot,
    corners: Corners,
    meta: String,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    now: LocalDateTime? = null,
    showRepeat: Boolean = true,
    taskColor: Color = MaterialTheme.colorScheme.surfaceContainer,
) {
    val entry = slot.entry
    if (entry.isTask) return TaskCard(entry, corners, meta, onOpen, onToggle, modifier, taskColor)
    val tint = LocalTints.current(entry.source.color)
    val minute = now?.let { it.hour * 60 + it.minute }
    val left = if (minute != null && !slot.flat && slot.start <= minute && slot.end > minute) slot.end - minute else null
    val height = if (slot.flat) 60f else cardHeight(slot.end - slot.start)
    Press(onOpen, modifier.fillMaxWidth().heightIn(min = height.dp), corners, tint.card, tint.onCard, align = Alignment.CenterStart) {
        val short = height < 60
        Row(Modifier.padding(horizontal = 16.dp, vertical = if (short) 3.dp else 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(if (short) 0.dp else 2.dp)) {
                Text(entry.shownTitle, style = Type.cardTitle)
                Text(meta, style = Type.meta)
            }
            if (left != null) {
                Text(
                    leftText(left), style = Type.left, color = tint.card,
                    modifier = Modifier.background(tint.onCard, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
                )
            } else if (entry.repeats && showRepeat) {
                Icon(Icons.Repeat, "Repeats", Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun TaskCard(entry: Entry, corners: Corners, meta: String, onOpen: () -> Unit, onToggle: () -> Unit, modifier: Modifier, color: Color) {
    val colors = MaterialTheme.colorScheme
    val tint = LocalTints.current(entry.source.color)
    val shape = RoundedCornerShape(corners.topStart, corners.topEnd, corners.bottomEnd, corners.bottomStart)
    Row(modifier.fillMaxWidth().clip(shape).background(color).height(IntrinsicSize.Min).heightIn(min = 56.dp)) {
        Box(
            Modifier.width(54.dp).fillMaxHeight()
                .toggleable(entry.done, enabled = entry.source.writable, role = Role.Checkbox, onValueChange = { onToggle() })
                .semantics { contentDescription = entry.shownTitle + ", done" },
            contentAlignment = Alignment.Center,
        ) { Check(entry.done, tint.mark, colors.surface) }
        Column(
            Modifier.weight(1f).fillMaxHeight().heightIn(min = 56.dp).clickable(onClick = onOpen).padding(top = 8.dp, bottom = 8.dp, end = 16.dp),
            Arrangement.Center,
        ) {
            Text(
                entry.shownTitle, style = Type.taskTitle, color = if (entry.done) colors.onSurfaceVariant else colors.onSurface,
                textDecoration = if (entry.done) TextDecoration.LineThrough else null,
            )
            if (meta.isNotEmpty()) Text(meta, style = Type.meta, color = colors.onSurfaceVariant)
        }
    }
}

/** For what only repeats something that is already read out. */
fun Modifier.silent() = clearAndSetSemantics {}
