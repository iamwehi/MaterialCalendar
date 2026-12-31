package app.materialcalendar

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.viewModels
import app.materialcalendar.data.Entry
import app.materialcalendar.ui.CalendarApp
import app.materialcalendar.ui.CalendarModel
import app.materialcalendar.ui.CalendarTheme
import app.materialcalendar.widget.WidgetUpdates
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private val model: CalendarModel by viewModels()

    private val askPermission = registerForActivityResult(RequestMultiplePermissions()) { result ->
        // After a second refusal Android no longer asks, and only its settings can change it.
        val refused = result.filterValues { !it }.keys
        if (refused.isNotEmpty() && refused.none(::shouldShowRequestPermissionRationale)) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
        WidgetUpdates.watch(this)
        model.start()
    }

    /** Not needed to use the calendar, so a refusal is left at that. The editor says what it means. */
    private val askNotifications = registerForActivityResult(RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { CalendarTheme { CalendarApp(model, ::ask, ::askForNotifications) } }
        if (savedInstanceState == null) handle(intent)
    }

    private fun ask(permissions: List<String>) =
        askPermission.launch(permissions.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }.toTypedArray())

    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onStart() {
        super.onStart()
        model.start()
        WidgetUpdates.watch(this)
    }

    override fun onStop() {
        model.stop()
        super.onStop()
    }

    private fun handle(intent: Intent) {
        when (intent.action) {
            ACTION_NEW -> model.createWhenLoaded()
            ACTION_OPEN -> model.openFromOutside(
                intent.getBooleanExtra("task", false), intent.getLongExtra("id", -1),
                intent.getLongExtra("day", Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }?.let(LocalDate::ofEpochDay),
            )
        }
    }

    companion object {
        private const val ACTION_NEW = "app.materialcalendar.NEW"
        private const val ACTION_OPEN = "app.materialcalendar.OPEN"

        fun newIntent(context: Context): Intent = Intent(context, MainActivity::class.java).setAction(ACTION_NEW)

        /** The address keeps the intents of different entries apart. */
        fun openIntent(context: Context, entry: Entry): Intent = Intent(context, MainActivity::class.java).setAction(ACTION_OPEN)
            .setData(Uri.parse("calendar://entry/${entry.isTask}/${entry.id}/${entry.day?.toEpochDay()}"))
            .putExtra("task", entry.isTask).putExtra("id", entry.id).putExtra("day", entry.day?.toEpochDay() ?: Long.MIN_VALUE)
    }
}
