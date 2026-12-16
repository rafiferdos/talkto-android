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

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, 0L)
        if (id == 0L) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { handle(context, intent, id) } finally { pending.finish() }
        }
    }

    private suspend fun handle(context: Context, intent: Intent, id: Long) {
        val nm = context.getSystemService(NotificationManager::class.java)
        when (intent.action) {
            ACTION_FIRE -> {
                val task = runCatching { tasks.get(id) }.getOrNull()
                if (task?.done == true) return
                notify(context, nm, id, task?.title ?: intent.getStringExtra(EXTRA_TITLE).orEmpty())
                val due = task?.dueAt
                if (task?.repeat != null && due != null) {
                    // the next time is worked out now, so a repeating reminder never depends on the person opening the app
                    val next = Repeats.next(due, task.repeat!!, ZoneId.systemDefault(), System.currentTimeMillis())
                    if (next != null) scheduler.schedule(tasks.upsert(task.copy(dueAt = next, remindAt = task.remindAt?.let { Repeats.alertAt(next, task.dueHasTime, ZoneId.systemDefault()) })))
                }
            }
            ACTION_DONE -> {
                nm.cancel(id.toInt())
                // a repeating task has already moved on to its next time; checking it off for today leaves it open
                val task = tasks.get(id)
                if (task != null && task.repeat == null) { tasks.setDone(id, true); scheduler.cancel(id) }
            }
            ACTION_SNOOZE -> {
                nm.cancel(id.toInt())
                val at = System.currentTimeMillis() + intent.getIntExtra(EXTRA_MINUTES, 10) * 60_000L
                val task = tasks.get(id)
                if (task != null) scheduler.schedule(tasks.upsert(task.copy(remindAt = at)))
                else scheduler.schedule(id, intent.getStringExtra(EXTRA_TITLE).orEmpty(), at)
            }
        }
    }

    private fun notify(context: Context, nm: NotificationManager, id: Long, title: String) {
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
            .setSmallIcon(R.mipmap.ic_launcher).setContentTitle(title).setContentText(context.getString(R.string.reminder_text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER).setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).setContentIntent(open)
            .addAction(0, context.getString(R.string.reminder_done), action(ACTION_DONE, (id.toInt() * 4) + 1))
            .addAction(0, context.getString(R.string.reminder_snooze_10), action(ACTION_SNOOZE, (id.toInt() * 4) + 2, 10))
            .addAction(0, context.getString(R.string.reminder_snooze_hour), action(ACTION_SNOOZE, (id.toInt() * 4) + 3, 60))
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

        fun ensureChannel(context: Context) {
            context.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_HIGH))
        }
    }
}
