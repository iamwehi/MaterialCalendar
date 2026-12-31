package app.materialcalendar.reminder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.text.format.DateFormat
import android.util.Log
import app.materialcalendar.MainActivity
import app.materialcalendar.R
import app.materialcalendar.data.Clock
import app.materialcalendar.data.Entry
import app.materialcalendar.data.Repository
import app.materialcalendar.data.shortText
import app.materialcalendar.data.shownTitle
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Shows the reminders of events. Android's calendar provider keeps the time, also over a restart,
 * and tells every calendar app when one is due.
 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != CalendarContract.ACTION_EVENT_REMINDER) return
        val time = intent.getLongExtra(CalendarContract.CalendarAlerts.ALARM_TIME, -1)
        // Any app can send this, so it only counts for a moment that has come.
        if (time !in 0..System.currentTimeMillis() || !notificationsAllowed(context)) return
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repository = Repository(context)
                val due = repository.remindedAt(time)
                due.forEach { show(context, it) }
                if (due.isNotEmpty()) repository.reminded(time)
            } catch (e: RuntimeException) {
                Log.w("ReminderReceiver", "A reminder was not shown", e)
            } finally {
                result.finish()
            }
        }
    }

    private fun show(context: Context, entry: Entry) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.reminders), NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(
            context, 0, MainActivity.openIntent(context, entry), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_reminder)
            .setColor(entry.source.color)
            .setContentTitle(entry.shownTitle)
            .setContentText(Clock(DateFormat.is24HourFormat(context)).reminded(entry, LocalDate.now()))
            .setCategory(Notification.CATEGORY_EVENT)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        // A later reminder of the same occurrence takes the place of the first.
        manager.notify("${entry.id}/${entry.instanceTime}", 0, notification)
    }

    companion object {
        private const val CHANNEL = "reminders"

        fun notificationsAllowed(context: Context) = context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    }
}

/** When and where, for the notification of [entry]. */
fun Clock.reminded(entry: Entry, today: LocalDate): String {
    val day = when (val first = entry.day) {
        null, today -> if (entry.allDay) "Today" else null
        today.plusDays(1) -> "Tomorrow"
        else -> first.shortText()
    }
    return listOfNotNull(day, range(entry).takeUnless { entry.allDay }, entry.place.lineSequence().first().ifBlank { null }).joinToString()
}
