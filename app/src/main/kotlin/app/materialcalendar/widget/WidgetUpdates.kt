package app.materialcalendar.widget

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.provider.CalendarContract
import android.util.Log
import app.materialcalendar.data.TaskApp
import app.materialcalendar.data.TaskStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Redraws the widgets when DAVx⁵ brings something in while the app is closed.
 * The passing of time is covered by updatePeriodMillis of the widget.
 */
class WidgetUpdates : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            try {
                refreshWidgets(this@WidgetUpdates)
            } catch (e: RuntimeException) {
                Log.w("WidgetUpdates", "The widgets were not redrawn", e)
            }
            jobFinished(params, false)
            // A job that waits for a change runs once.
            watch(this@WidgetUpdates, again = true)
        }
        return true
    }

    override fun onStopJob(params: JobParameters) = true

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        /** Far from the numbers that WorkManager, which Glance uses, hands out from 0. */
        private const val ID = 2_000_000_000

        fun watch(context: Context, again: Boolean = false) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            val widgets = AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, CalendarWidgetReceiver::class.java))
            if (widgets.isEmpty()) return jobs.cancel(ID)
            if (!again && jobs.getPendingJob(ID) != null) return
            val job = JobInfo.Builder(ID, ComponentName(context, WidgetUpdates::class.java))
                .setTriggerContentUpdateDelay(1_000).setTriggerContentMaxDelay(10_000)
            val uris = listOf(CalendarContract.CONTENT_URI) + TaskApp.installed(context).map { TaskStore(context.contentResolver, it).uri }
            uris.forEach { job.addTriggerContentUri(JobInfo.TriggerContentUri(it, JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS)) }
            jobs.schedule(job.build())
        }
    }
}
