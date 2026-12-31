package app.materialcalendar.ui

import android.accounts.AccountManager
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.materialcalendar.data.Access
import app.materialcalendar.data.Draft
import app.materialcalendar.data.fullText
import app.materialcalendar.data.isoWeek
import app.materialcalendar.data.monday
import app.materialcalendar.data.monthName
import app.materialcalendar.data.taskGroups

/** Room for the buttons that float over the end of every list. */
val FloatingSpace = 128.dp

@Composable
fun CalendarApp(model: CalendarModel, onAskPermission: (List<String>) -> Unit, onAskNotifications: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val contents = model.contents
    val picker = rememberLauncherForActivityResult(StartActivityForResult()) { model.accountPicked(it.resultCode == Activity.RESULT_OK) }
    val toPick = model.accountToPick
    LaunchedEffect(toPick) {
        if (toPick != null) picker.launch(
            AccountManager.newChooseAccountIntent(
                toPick, listOf(toPick), arrayOf(toPick.type), "Pick your DAVx⁵ account once, so that pulling down can sync it.", null, null, null,
            ),
        )
    }
    val events = contents?.calendars.orEmpty().isNotEmpty()
    LaunchedEffect(events) { if (events && model.firstAskForNotifications()) onAskNotifications() }
    Surface(Modifier.fillMaxSize(), color = colors.surface) {
        when {
            contents == null -> Unit
            contents.access != Access.Ready -> SetupScreen(contents.access, onAskPermission)
            else -> Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().statusBarsPadding()) {
                    Header(model)
                    Box(Modifier.weight(1f)) {
                        when (model.view) {
                            View.Schedule -> ScheduleScreen(model)
                            View.Days -> DaysScreen(model)
                            View.Month -> MonthScreen(model)
                            View.Tasks -> TasksScreen(model, onAskPermission)
                        }
                    }
                }
                Column(
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
                    Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally,
                ) {
                    SnackLine(model)
                    Tabs(model)
                }
                // The sheet is a window of its own, so it would lie over the editor.
                model.open?.takeIf { model.draft == null }?.let { EventSheet(model, it) }
                Editor(model, onAskNotifications)
            }
        }
    }
}

@Composable
private fun Header(model: CalendarModel) {
    val colors = MaterialTheme.colorScheme
    val tasks = model.view == View.Tasks
    // A week belongs to the month that has its Thursday.
    val week = model.view == View.Days && model.span == 7
    val shown = when {
        week -> model.cursor.monday().plusDays(3)
        model.view == View.Schedule -> model.scheduleTop ?: model.cursor
        else -> model.cursor
    }
    val title = if (tasks) "Tasks" else shown.monthName()
    val line = if (tasks) {
        val open = remember(model.entries, model.today) { model.entries.taskGroups(model.today).filter { it.name != "Done" }.sumOf { it.slots.size } }
        "$open to do"
    } else "${shown.year}, week ${shown.isoWeek()}"

    Row(Modifier.fillMaxWidth().padding(start = 8.dp, top = 4.dp, end = 12.dp, bottom = 12.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Press(
            { model.show(View.Month) }, Modifier.weight(1f).heightIn(min = 52.dp).semantics { heading() }, Corners(16.dp),
            label = "$title, $line. Open the month", align = Alignment.CenterStart,
        ) {
            Column(Modifier.padding(horizontal = 12.dp).silent()) {
                Text(title, style = Type.month, maxLines = 1)
                Text(line, style = Type.meta, color = colors.onSurfaceVariant)
            }
        }
        if (!tasks) {
            IconPress(Icons.Back, "Back", { model.step(-1) })
            IconPress(Icons.Forward, "Forward", { model.step(1) })
            Box(contentAlignment = Alignment.Center) {
                Box(Modifier.size(48.dp).background(colors.primaryContainer, Cookie))
                Press(model::goToday, Modifier.size(48.dp), Corners(24.dp), contentColor = colors.onPrimaryContainer, label = "Go to today, " + model.today.fullText()) {
                    Text("${model.today.dayOfMonth}", Modifier.silent(), style = Type.tab)
                }
            }
        }
    }
}

@Composable
private fun Tabs(model: CalendarModel) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.shadow(6.dp, RoundedCornerShape(32.dp)).background(colors.surfaceContainerHighest, RoundedCornerShape(32.dp)).padding(8.dp),
            Arrangement.spacedBy(4.dp),
        ) {
            for ((view, icon) in listOf(View.Schedule to Icons.Schedule, View.Days to Icons.Days, View.Month to Icons.Month, View.Tasks to Icons.Tasks)) {
                val on = model.view == view
                Press(
                    { model.show(view) }, Modifier.height(48.dp).widthIn(min = 48.dp), Corners(24.dp),
                    color = if (on) colors.primary else colors.primary.copy(alpha = 0f), contentColor = if (on) colors.onPrimary else colors.onSurface,
                    label = view.name, selected = on,
                ) {
                    Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, null)
                        AnimatedVisibility(on, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
                            Text(view.name, Modifier.padding(start = 8.dp).silent(), style = Type.tab, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
        Press(
            { model.create() }, Modifier.shadow(6.dp, RoundedCornerShape(22.dp)).size(64.dp), Corners(22.dp), colors.tertiaryContainer, colors.onTertiaryContainer,
            label = if (model.view == View.Tasks) "New task" else "New event or task",
        ) { Icon(Icons.Add, null, Modifier.size(28.dp)) }
    }
}

@Composable
private fun SnackLine(model: CalendarModel) {
    val colors = MaterialTheme.colorScheme
    // The last text stays while the line slides away.
    var last by remember { mutableStateOf<Snack?>(null) }
    model.snack?.let { last = it }
    AnimatedVisibility(model.snack != null, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
        Row(
            Modifier.padding(horizontal = 16.dp).widthIn(max = 560.dp).fillMaxWidth().shadow(6.dp, RoundedCornerShape(16.dp))
                .background(colors.inverseSurface, RoundedCornerShape(16.dp)).heightIn(min = 52.dp).padding(start = 20.dp, end = 8.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(last?.text.orEmpty(), Modifier.weight(1f), colors.inverseOnSurface, style = Type.bodySmall)
            if (last?.undo != null) {
                Press(model::undo, Modifier.height(48.dp), Corners(14.dp), contentColor = colors.inversePrimary) {
                    Text("Undo", Modifier.padding(horizontal = 14.dp), style = Type.chip)
                }
            }
        }
    }
}

/** The editor covers everything and slides up. */
@Composable
private fun Editor(model: CalendarModel, onAskNotifications: () -> Unit) {
    var last by remember { mutableStateOf<Draft?>(null) }
    val draft = model.draft
    draft?.let { last = it }
    AnimatedVisibility(draft != null, enter = slideInVertically { it / 4 } + fadeIn(), exit = slideOutVertically { it / 4 } + fadeOut()) {
        last?.let { EditorScreen(it, model, onAskNotifications) }
    }
    BackHandler(draft != null) { model.draft = null }
}
