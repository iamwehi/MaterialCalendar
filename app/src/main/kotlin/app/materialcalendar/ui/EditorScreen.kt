package app.materialcalendar.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.materialcalendar.data.Draft
import app.materialcalendar.data.Repeat
import app.materialcalendar.data.describeRule
import app.materialcalendar.data.reminder
import app.materialcalendar.data.reminderChoices
import app.materialcalendar.data.shortText
import app.materialcalendar.data.utcDate
import app.materialcalendar.data.utcMillis
import app.materialcalendar.reminder.ReminderReceiver
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(draft: Draft, model: CalendarModel, onAskNotifications: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    fun set(next: Draft) { if (model.draft != null) model.draft = next }
    val title = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (draft.isNew) title.requestFocus() }

    Surface(Modifier.fillMaxSize(), color = colors.surface) {
        Column(Modifier.statusBarsPadding().imePadding()) {
            Row(Modifier.padding(start = 8.dp, top = 4.dp, end = 16.dp, bottom = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                IconPress(Icons.Close, "Close without saving", { model.draft = null })
                Text(if (draft.instance != null) "Edit only this one" else (if (draft.isNew) "New " else "Edit ") + if (draft.task) "task" else "event", Modifier.weight(1f).semantics { heading() }, style = Type.button)
                Press(model::save, Modifier.height(48.dp), Corners(24.dp), colors.primary, colors.onPrimary) {
                    Text("Save", Modifier.padding(horizontal = 26.dp), style = Type.button)
                }
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp).navigationBarsPadding().padding(bottom = 24.dp),
                Arrangement.spacedBy(20.dp),
            ) {
                val kinds = listOf(false, true).filter { model.sources(it).isNotEmpty() }
                if (draft.isNew && kinds.size > 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        kinds.forEachIndexed { i, task ->
                            val on = draft.task == task
                            Press(
                                { if (!on) set(draft.copy(task = task, sourceId = model.usualSource(task))) }, Modifier.weight(1f).height(48.dp),
                                Corners.side(i, 2, on, 24.dp), if (on) colors.primary else colors.surfaceContainer, if (on) colors.onPrimary else colors.onSurface, selected = on,
                            ) { Text(if (task) "Task" else "Event", style = Type.button) }
                        }
                    }
                }
                Field(draft.title, { set(draft.copy(title = it)) }, "Title", "Add a title", Type.sheetTitle, Modifier.padding(horizontal = 8.dp).heightIn(min = 52.dp).focusRequester(title))
                Sources(draft, model, ::set)
                if (draft.task) TaskTimes(draft, ::set) else EventTimes(draft, ::set)
                if (draft.canRepeat && (!draft.task || draft.hasDay)) Repeats(draft, ::set)
                if (!draft.task) Reminders(draft, ::set, onAskNotifications)
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (!draft.task) Box(Modifier.fillMaxWidth().background(colors.surfaceContainer, RoundedCornerShape(24.dp, 24.dp, 6.dp, 6.dp)).padding(horizontal = 20.dp, vertical = 10.dp)) {
                        Labelled("Place") { Field(draft.place, { set(draft.copy(place = it)) }, "Place", "Add a place or a link", Type.body) }
                    }
                    val shape = if (draft.task) RoundedCornerShape(24.dp) else RoundedCornerShape(6.dp, 6.dp, 24.dp, 24.dp)
                    Box(Modifier.fillMaxWidth().background(colors.surfaceContainer, shape).padding(start = 20.dp, top = 10.dp, end = 20.dp, bottom = 14.dp)) {
                        Labelled("Notes") { Field(draft.notes, { set(draft.copy(notes = it)) }, "Notes", "Notes, agenda, links", Type.body, Modifier.heightIn(min = 96.dp), lines = Int.MAX_VALUE) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Labelled(name: String, content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(name, Modifier.silent(), MaterialTheme.colorScheme.onSurfaceVariant, style = Type.label)
    content()
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, name: String, hint: String, style: TextStyle, modifier: Modifier = Modifier, lines: Int = 3) {
    val colors = MaterialTheme.colorScheme
    BasicTextField(
        value, { text -> onChange(if (lines == Int.MAX_VALUE) text else text.replace('\n', ' ')) },
        modifier.fillMaxWidth().semantics { contentDescription = name }, textStyle = style.copy(color = colors.onSurface), maxLines = lines,
        cursorBrush = SolidColor(colors.primary), keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
    ) { field ->
        Box {
            if (value.isEmpty()) Text(hint, Modifier.silent(), colors.onSurfaceVariant, style = style)
            field()
        }
    }
}

@Composable
private fun Chip(text: String, on: Boolean, onClick: () -> Unit, tint: Tint? = null, role: Role = Role.RadioButton) {
    val colors = MaterialTheme.colorScheme
    val fill = if (!on) colors.surfaceContainer else tint?.card ?: colors.secondaryContainer
    val content = if (!on) colors.onSurface else tint?.onCard ?: colors.onSecondaryContainer
    Press(onClick, Modifier.height(44.dp), Corners(if (on) 14.dp else 22.dp), fill, content, selected = on, role = role) {
        Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            if (tint != null) Box(Modifier.size(10.dp).background(tint.mark, CircleShape))
            Text(text, style = Type.chip, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Sources(draft: Draft, model: CalendarModel, set: (Draft) -> Unit) {
    val all = model.sources(draft.task)
    val accounts = all.map { it.account }.distinct()
    val shown = if (draft.canMove) all else all.filter { it.id == draft.sourceId }
    for (account in accounts) {
        val here = shown.filter { it.account == account }
        if (here.isEmpty()) continue
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Two accounts often have a calendar with the same name.
            if (accounts.size > 1) Text(account, Modifier.padding(horizontal = 4.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = Type.label)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (source in here) Chip(source.name, source.id == draft.sourceId, { set(draft.copy(sourceId = source.id)) }, LocalTints.current(source.color))
            }
        }
    }
}

@Composable
private fun SwitchRow(name: String, on: Boolean, corners: Corners, onChange: (Boolean) -> Unit, value: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(corners.topStart, corners.topEnd, corners.bottomEnd, corners.bottomStart))
            .background(MaterialTheme.colorScheme.surfaceContainer).toggleable(on, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 64.dp).padding(start = 20.dp, end = 14.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        Text(name, Modifier.weight(1f), style = Type.body)
        value()
        Switch(on, null)
    }
}

@Composable
private fun EventTimes(draft: Draft, set: (Draft) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        SwitchRow("All day", draft.allDay, Corners(24.dp, 6.dp), { set(draft.withAllDay(it)) })
        @Composable
        fun end(name: String, at: LocalDateTime, corners: Corners, onDay: (LocalDate) -> Unit, onTime: (LocalTime) -> Unit) = Row(
            Modifier.fillMaxWidth().background(colors.surfaceContainer, RoundedCornerShape(corners.topStart, corners.topEnd, corners.bottomEnd, corners.bottomStart))
                .padding(start = 20.dp, top = 8.dp, end = 12.dp, bottom = 8.dp),
            Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
        ) {
            Text(name, Modifier.weight(1f), style = Type.body)
            DayButton("$name, date", at.toLocalDate(), onDay)
            if (!draft.allDay) TimeButton("$name, time", at.toLocalTime(), onTime)
        }
        end("Starts", draft.start, Corners(6.dp), { set(draft.withStartDay(it)) }, { set(draft.withStartTime(it)) })
        end("Ends", draft.end, Corners(6.dp, 24.dp), { set(draft.copy(end = it.atTime(draft.end.toLocalTime()))) }, { set(draft.copy(end = draft.end.toLocalDate().atTime(it))) })
        if (draft.endsBeforeStart) {
            Text(
                "The event ends before it starts.", Modifier.padding(start = 20.dp, top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                colors.error, style = Type.chip,
            )
        }
    }
}

@Composable
private fun TaskTimes(draft: Draft, set: (Draft) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        SwitchRow("Day", draft.hasDay, Corners.row(0, if (draft.hasDay) 2 else 1, 24.dp), { set(draft.copy(hasDay = it, hasTime = it && draft.hasTime)) }) {
            if (draft.hasDay) DayButton("Day", draft.start.toLocalDate()) { set(draft.withStartDay(it)) }
        }
        if (draft.hasDay) SwitchRow("Time", draft.hasTime, Corners(6.dp, 24.dp), { set(draft.copy(hasTime = it)) }) {
            if (draft.hasTime) TimeButton("Time", draft.start.toLocalTime()) { set(draft.withStartTime(it)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Repeats(draft: Draft, set: (Draft) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val custom = draft.original?.repeat == Repeat.Custom
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Repeat", Modifier.padding(horizontal = 4.dp).semantics { heading() }, style = Type.chip)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (repeat in Repeat.entries) {
                if (repeat != Repeat.Custom) Chip(repeat.label, draft.repeat == repeat, { set(draft.copy(repeat = repeat)) })
                else if (custom) Chip(describeRule(draft.rule.orEmpty(), draft.start.toLocalDate()), draft.repeat == repeat, { set(draft.copy(repeat = repeat)) })
            }
        }
        if (draft.original?.rule != null) {
            Text("Changes apply every time this repeats.", Modifier.padding(horizontal = 4.dp), colors.onSurfaceVariant, style = Type.meta)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Reminders(draft: Draft, set: (Draft) -> Unit, onAskNotifications: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val clock = LocalClock.current
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(true) }
    // Looked at again on the way back from the question or from the settings.
    LifecycleResumeEffect(Unit) {
        allowed = ReminderReceiver.notificationsAllowed(context)
        onPauseOrDispose {}
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Remind me", Modifier.padding(horizontal = 4.dp).semantics { heading() }, style = Type.chip)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (minutes in reminderChoices(draft)) {
                val on = minutes in draft.reminders
                Chip(clock.reminder(minutes, draft.allDay), on, {
                    set(draft.copy(reminders = if (on) draft.reminders - minutes else draft.reminders + minutes))
                    if (!on && !allowed) onAskNotifications()
                }, role = Role.Checkbox)
            }
        }
        if (!allowed && draft.reminders.isNotEmpty()) {
            Press(
                { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) },
                Modifier.fillMaxWidth().heightIn(min = 48.dp), Corners(14.dp), contentColor = colors.error, align = Alignment.CenterStart,
            ) { Text("Notifications are off, so this phone stays quiet. Tap to turn them on.", Modifier.padding(horizontal = 4.dp), style = Type.meta) }
        }
    }
}

@Composable
private fun ValueButton(text: String, label: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Press(onClick, Modifier.height(48.dp), Corners(14.dp), colors.surfaceContainerHighest, colors.onSurface, label = "$label, $text") {
        Text(text, Modifier.padding(horizontal = 14.dp).silent(), style = Type.bodyStrong, maxLines = 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayButton(label: String, day: LocalDate, onPick: (LocalDate) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    ValueButton(day.shortText(), label) { picking = true }
    if (!picking) return
    val state = rememberDatePickerState(day.utcMillis())
    DatePickerDialog(
        { picking = false },
        confirmButton = { TextButton({ picking = false; state.selectedDateMillis?.let { onPick(utcDate(it)) } }) { Text("OK") } },
        dismissButton = { TextButton({ picking = false }) { Text("Cancel") } },
    ) { DatePicker(state) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeButton(label: String, time: LocalTime, onPick: (LocalTime) -> Unit) {
    val clock = LocalClock.current
    var picking by remember { mutableStateOf(false) }
    ValueButton(clock.time(time), label) { picking = true }
    if (!picking) return
    val state = rememberTimePickerState(time.hour, time.minute, clock.is24Hour)
    TimePickerDialog(
        { picking = false },
        confirmButton = { TextButton({ picking = false; onPick(LocalTime.of(state.hour, state.minute)) }) { Text("OK") } },
        title = { Text(label.substringBefore(','), Modifier.padding(bottom = 16.dp)) },
        dismissButton = { TextButton({ picking = false }) { Text("Cancel") } },
    ) { TimePicker(state) }
}
