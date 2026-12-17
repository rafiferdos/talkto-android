package app.talkto.tasks

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import app.talkto.MainActivity
import app.talkto.R
import app.talkto.data.TaskRepository
import app.talkto.model.Repeats
import app.talkto.ui.settings.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.ZoneId
import javax.inject.Inject

/**
 * A reminder's alarm goes off: the notification (high importance, Done, Snooze 10 min and 1 h; a tap opens the app), then, for a repeating task, the
 * next occurrence is worked out and set. The title travels in the alarm's extras, so the notification does not depend on the database.
 */
@AndroidEntryPoint
class ReminderReceiver : BroadcastReceiver() {
    @Inject lateinit var tasks: TaskRepository
    @Inject lateinit var scheduler: ReminderScheduler
    @Inject lateinit var settings: SettingsRepository

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, 0L)
        if (id == 0L) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { handle(context, intent, id) } finally { pending.finish() }
        }
    }

    internal suspend fun handle(context: Context, intent: Intent, id: Long) {
        val nm = context.getSystemService(NotificationManager::class.java)
        when (intent.action) {
            ACTION_FIRE -> {
                val task = runCatching { tasks.get(id) }.getOrNull()
                if (task?.done == true) return
                notify(context, nm, id, task?.title ?: intent.getStringExtra(EXTRA_TITLE).orEmpty(), settings.snoozeShort, settings.snoozeLong)
                if (task == null) return
                val now = System.currentTimeMillis()
                val minute = settings.allDayMinute
                val due = task.dueAt
                // a later alert of the same task (another reminder, or the next occurrence's after a snooze) takes the alarm
                if (scheduler.nextAlert(task, now + 1_000, minute) != null) scheduler.schedule(task, minute)
                else if (task.repeat != null && due != null) {
                    // the next time is worked out now, so a repeating reminder never depends on the person opening the app
                    val next = Repeats.next(due, task.repeat!!, ZoneId.systemDefault(), now) ?: return
                    val moved = task.copy(dueAt = next, remindAt = task.remindAt?.let { Repeats.alertAt(next, task.dueHasTime, ZoneId.systemDefault(), minute) })
                    // the task itself only moves once it is due; an alert ahead of the due time just books the next one
                    if (task.remindAt != null || due <= now) scheduler.schedule(tasks.upsert(moved), minute) else scheduler.schedule(moved, minute)
                }
            }
            ACTION_DONE -> {
                nm.cancel(id.toInt())
                // a repeating task has already moved on to its next time; checking it off for today leaves it open, and counts
                val board = tasks.board()
                val task = board.task(id) ?: return
                val now = java.time.ZonedDateTime.now()
                val after = if (task.repeat == null) app.talkto.model.TaskEngine.setDone(board, id, true, now, settings.allDayMinute)
                else board.copy(activity = board.activity + app.talkto.model.Activity(-1, "completed", id, task.title, now.toInstant().toEpochMilli(), task.priority, task.projectId))
                scheduler.sync(board, tasks.commit(board, after), settings.allDayMinute)
            }
            ACTION_SNOOZE -> {
                nm.cancel(id.toInt())
                val at = System.currentTimeMillis() + intent.getIntExtra(EXTRA_MINUTES, 10) * 60_000L
                val task = tasks.get(id)
                // a repeating task's saved time is already its next occurrence: the snooze only borrows the alarm, it never rewrites the series
                if (task != null && task.repeat != null) scheduler.schedule(id, task.title, at)
                else if (task != null) scheduler.schedule(tasks.upsert(task.copy(remindAt = at)))
                else scheduler.schedule(id, intent.getStringExtra(EXTRA_TITLE).orEmpty(), at)
            }
        }
    }

    private fun notify(context: Context, nm: NotificationManager, id: Long, title: String, snoozeShort: Int, snoozeLong: Int) {
        ensureChannel(context)
        fun action(action: String, requestCode: Int, minutes: Int = 0) = PendingIntent.getBroadcast(
            context, requestCode,
            Intent(context, ReminderReceiver::class.java).setAction(action).setData(Uri.parse("talkto://task/$id/$action$minutes")).putExtra(EXTRA_ID, id).putExtra(EXTRA_TITLE, title).putExtra(EXTRA_MINUTES, minutes),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val open = PendingIntent.getActivity(
            context, id.toInt(), Intent(context, MainActivity::class.java).putExtra(EXTRA_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_trace).setContentTitle(title).setContentText(context.getString(R.string.reminder_text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER).setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).setContentIntent(open)
            .addAction(0, context.getString(R.string.reminder_done), action(ACTION_DONE, (id.toInt() * 4) + 1))
            .addAction(0, snoozeLabel(context, snoozeShort), action(ACTION_SNOOZE, (id.toInt() * 4) + 2, snoozeShort))
            .addAction(0, snoozeLabel(context, snoozeLong), action(ACTION_SNOOZE, (id.toInt() * 4) + 3, snoozeLong))
            .build()
        runCatching { nm.notify(id.toInt(), n) }   // without the notification permission Android drops it; the app asks for it with the first reminder
    }

    companion object {
        const val CHANNEL = "reminders"
        const val ACTION_FIRE = "app.talkto.REMINDER_FIRE"
        const val ACTION_DONE = "app.talkto.REMINDER_DONE"
        const val ACTION_SNOOZE = "app.talkto.REMINDER_SNOOZE"
        const val EXTRA_ID = "app.talkto.TASK_ID"
        const val EXTRA_TITLE = "app.talkto.TASK_TITLE"
        const val EXTRA_MINUTES = "app.talkto.SNOOZE_MINUTES"

        /** "Snooze 10 min", "Snooze 1 h" (whole hours read as hours). */
        fun snoozeLabel(context: Context, minutes: Int): String =
            if (minutes % 60 == 0) context.getString(R.string.reminder_snooze_h, minutes / 60) else context.getString(R.string.reminder_snooze_min, minutes)

        fun ensureChannel(context: Context) {
            context.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_HIGH))
        }
    }
}
