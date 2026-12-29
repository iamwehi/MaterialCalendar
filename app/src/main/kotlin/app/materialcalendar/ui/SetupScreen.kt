package app.materialcalendar.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.materialcalendar.data.Access
import app.materialcalendar.data.CALENDAR_PERMISSIONS
import app.materialcalendar.data.DAVX5_PACKAGE
import app.materialcalendar.data.TaskApp

private class Action(val name: String, val run: () -> Unit)

private fun Context.start(vararg intents: Intent) {
    for (intent in intents) try { return startActivity(intent) } catch (_: ActivityNotFoundException) {} catch (_: SecurityException) {}
}

private fun Context.openStore(app: String) = start(
    Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$app")),
    Intent(Intent.ACTION_VIEW, Uri.parse("https://f-droid.org/packages/$app/")),
)

private fun Context.openDavx5() = packageManager.getLaunchIntentForPackage(DAVX5_PACKAGE)?.let { start(it) }

/** What to do before there is a calendar to show. One step at a time. */
@Composable
fun SetupScreen(access: Access, onAskPermission: (List<String>) -> Unit) {
    val context = LocalContext.current
    when (access) {
        Access.NoPermission -> Message(
            Icons.Month, "Your calendars",
            "DAVx⁵ keeps your calendars on this phone. Allow access to show and change them here.",
            Action("Allow access") { onAskPermission(CALENDAR_PERMISSIONS) },
        )
        Access.NoDavx5 -> Message(
            Icons.Repeat, "Get DAVx⁵ first",
            "This calendar has no account of its own. DAVx⁵ syncs it with your CalDAV server, such as Nextcloud, Fastmail or Radicale.",
            Action("Get DAVx⁵") { context.openStore(DAVX5_PACKAGE) },
        )
        Access.NoCalendars -> Message(
            Icons.Repeat, "Choose your calendars",
            "Add your account in DAVx⁵ and tick the calendars to sync. They show up here by themselves.",
            Action("Open DAVx⁵") { context.openDavx5() },
        )
        Access.Ready -> Unit
    }
}

@Composable
fun TasksSetup(permissions: List<String>, onAskPermission: (List<String>) -> Unit) {
    val context = LocalContext.current
    when {
        permissions.isNotEmpty() -> Message(
            Icons.Tasks, "Your tasks", "Your tasks app keeps the tasks that DAVx⁵ syncs. Allow access to show and change them here.",
            Action("Allow access") { onAskPermission(permissions) },
        )
        TaskApp.installed(context).isEmpty() -> Message(
            Icons.Tasks, "Tasks need one more app",
            "Android has no place of its own for tasks. Install Tasks.org or OpenTasks and DAVx⁵ will sync your task lists into it.",
            Action("Get Tasks.org") { context.openStore(TaskApp.TasksOrg.packageName) },
        )
        else -> Message(
            Icons.Tasks, "Choose your task lists", "Turn on tasks in DAVx⁵ and tick the lists to sync. They show up here by themselves.",
            Action("Open DAVx⁵") { context.openDavx5() },
        )
    }
}

@Composable
private fun Message(icon: ImageVector, title: String, text: String, action: Action) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(start = 24.dp, top = 48.dp, end = 24.dp, bottom = FloatingSpace),
        Arrangement.spacedBy(20.dp),
    ) {
        Box(Modifier.size(96.dp).background(colors.primaryContainer, Cookie), Alignment.Center) {
            Icon(icon, null, Modifier.size(40.dp), colors.onPrimaryContainer)
        }
        Text(title, Modifier.semantics { heading() }, style = Type.sheetTitle)
        Text(text, color = colors.onSurfaceVariant, style = Type.body)
        Press(action.run, Modifier.fillMaxWidth().height(56.dp), Corners(28.dp), colors.primary, colors.onPrimary) { Text(action.name, style = Type.button) }
    }
}
