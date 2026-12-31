package app.materialcalendar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.materialcalendar.data.Entry
import app.materialcalendar.data.describeRule
import app.materialcalendar.data.reminder
import app.materialcalendar.data.shortText
import app.materialcalendar.data.shownTitle

private const val DELETE = "Delete"
private const val EDIT = "Edit"
private val WEB = Regex("""https?://[^\s<>"]+""")

/** Makes web addresses, such as a video call, open on a tap. */
@Composable
private fun linked(text: String): AnnotatedString {
    val style = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline))
    return buildAnnotatedString {
        append(text)
        for (match in WEB.findAll(text)) {
            val url = match.value.trimEnd('.', ',', ';', ')', ']')
            addLink(LinkAnnotation.Url(url, style), match.range.first, match.range.first + url.length)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventSheet(model: CalendarModel, entry: Entry) {
    val colors = MaterialTheme.colorScheme
    val clock = LocalClock.current
    val tint = LocalTints.current(entry.source.color)
    val reminders by produceState(emptyList<Int>(), entry) { value = model.reminders(entry) }
    // Delete or Edit, while it asks which ones.
    var asking by remember(entry) { mutableStateOf<String?>(null) }
    ModalBottomSheet(
        { model.open(null) }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp), containerColor = colors.surfaceContainerLow,
        dragHandle = { Box(Modifier.padding(vertical = 12.dp).size(36.dp, 4.dp).background(colors.outline, RoundedCornerShape(2.dp))) },
    ) {
        Column(Modifier.padding(horizontal = 24.dp).navigationBarsPadding().padding(bottom = 16.dp), Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), Arrangement.spacedBy(20.dp)) {
                Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(12.dp)) {
                    Text(
                        entry.source.name, style = Type.chip, color = tint.onCard,
                        modifier = Modifier.background(tint.card, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                    SelectionContainer { Text(entry.shownTitle, Modifier.semantics { heading() }, style = Type.sheetTitle) }
                }
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    val day = entry.day
                    Detail(Icons.Clock) {
                        Text(if (day == null) "No day set" else clock.range(entry), style = Type.bodyStrong)
                        if (day != null) {
                            val last = entry.lastDay!!
                            Text(day.shortText(true) + if (last > day) " – " + last.shortText(true) else "", color = colors.onSurfaceVariant, style = Type.bodySmall)
                        }
                    }
                    if (entry.repeats) Detail(Icons.Repeat) {
                        Text(entry.rule?.let { describeRule(it, day) } ?: "Changed from the others in its series", style = Type.body)
                    }
                    if (reminders.isNotEmpty()) Detail(Icons.Bell) {
                        for (minutes in reminders) Text(clock.reminder(minutes, entry.allDay), style = Type.body)
                    }
                    if (entry.place.isNotBlank()) Detail(Icons.Place) { SelectionContainer { Text(linked(entry.place), style = Type.body) } }
                    if (entry.notes.isNotBlank()) Detail(Icons.Notes) { SelectionContainer { Text(linked(entry.notes.trim()), style = Type.body) } }
                }
            }
            if (!entry.source.writable) {
                Text("This calendar can only be read.", color = colors.onSurfaceVariant, style = Type.bodySmall)
                return@Column
            }
            val question = asking
            if (question != null) {
                fun answer(all: Boolean) = if (question == EDIT) model.edit(entry, all) else model.delete(entry, all)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "This ${if (entry.isTask) "task" else "event"} repeats. $question which ones?",
                        Modifier.padding(bottom = 8.dp), style = Type.bodyStrong,
                    )
                    SheetButton("Only this one", Corners(28.dp, 10.dp), Modifier.fillMaxWidth()) { answer(false) }
                    SheetButton("All of them", Corners(10.dp, 28.dp), Modifier.fillMaxWidth()) { answer(true) }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (entry.isTask) {
                        SheetButton(if (entry.done) "Mark as open" else "Mark as done", Corners(28.dp), Modifier.fillMaxWidth(), main = true) { model.toggle(entry) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SheetButton(DELETE, Corners.side(0, 2, outer = 28.dp, inner = 10.dp), Modifier.weight(1f)) {
                            if (entry.repeats) asking = DELETE else model.delete(entry, true)
                        }
                        SheetButton(EDIT, Corners.side(1, 2, outer = 28.dp, inner = 10.dp), Modifier.weight(1f), main = !entry.isTask) {
                            // A changed copy is already apart from its series.
                            if (!entry.isTask && entry.rule != null) asking = EDIT else model.edit(entry, true)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Detail(icon: ImageVector, content: @Composable ColumnScope.() -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(content = content)
    }
}

@Composable
private fun SheetButton(text: String, corners: Corners, modifier: Modifier, main: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val fill: Color = if (main) colors.primary else colors.secondaryContainer
    Press(onClick, modifier.height(56.dp), corners, fill, if (main) colors.onPrimary else colors.onSecondaryContainer) { Text(text, style = Type.button) }
}
