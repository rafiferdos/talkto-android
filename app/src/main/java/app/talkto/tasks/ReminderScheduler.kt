package app.talkto.tasks

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import app.talkto.data.TaskRepository
import app.talkto.model.Task
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sets, moves and cancels the phone's alarms for task reminders (AlarmManager only; WorkManager is not in this app). One alarm per task, keyed by the task id.
 * An exact alarm needs the "Alarms & reminders" permission (SCHEDULE_EXACT_ALARM, Android 12 and up, off by default on a new install on Android 14 and up);
 * without it the alarm is inexact (`setAndAllowWhileIdle`) and can be a few minutes late, which [exact] lets the screens say.
 */
@Singleton
class ReminderScheduler @Inject constructor(@ApplicationContext private val context: Context, private val tasks: TaskRepository) {
    private val alarms get() = context.getSystemService(AlarmManager::class.java)

    /** True when alarms are on time; false when they may be a few minutes late. */
    val exact: Boolean get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    /** One alarm per task, at its next alert: a finished task and a task with no alert still ahead are cancelled. */
    fun schedule(t: Task, allDayMinute: Int = app.talkto.model.Repeats.ALL_DAY_MINUTE) {
        val at = if (t.done) null else nextAlert(t, System.currentTimeMillis(), allDayMinute)
        if (at == null) cancel(t.id) else schedule(t.id, t.title, at)
    }

    fun nextAlert(t: Task, after: Long, allDayMinute: Int): Long? = t.alerts(java.time.ZoneId.systemDefault(), allDayMinute).firstOrNull { it > after }

    /** The alarms follow a change: every task that is new or different is set again, every one that is gone is cancelled. */
    fun sync(before: app.talkto.model.TaskBoard, after: app.talkto.model.TaskBoard, allDayMinute: Int) {
        val was = before.tasks.associateBy { it.id }
        val now = after.tasks.map { it.id }.toSet()
        if (before.tasks != after.tasks) app.talkto.widget.TasksWidget.refresh(context)
        before.tasks.filter { it.id !in now }.forEach { cancel(it.id) }
        after.tasks.filter { was[it.id] != it }.forEach { schedule(it, allDayMinute) }
    }

    /** Sets (or moves) the alarm for task [id] to [at] (epoch ms). Returns false when [at] has passed: nothing is set and an older alarm is removed. */
    fun schedule(id: Long, title: String, at: Long): Boolean {
        if (at <= System.currentTimeMillis()) { cancel(id); return false }
        val pi = intent(id, title, PendingIntent.FLAG_UPDATE_CURRENT)!!
        try {
            if (exact) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (_: SecurityException) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)   // the permission was taken away between the check and the call
        }
        return true
    }

    /** True when an alarm is set for task [id]. */
    fun isSet(id: Long): Boolean = intent(id, "", PendingIntent.FLAG_NO_CREATE) != null

    fun cancel(id: Long) { intent(id, "", PendingIntent.FLAG_NO_CREATE)?.let { alarms.cancel(it); it.cancel() } }

    /** After a restart, an update, a clock or zone change or a change of the exact-alarm permission every alarm is set again from the saved tasks. */
    suspend fun rescheduleAll(allDayMinute: Int = app.talkto.model.Repeats.ALL_DAY_MINUTE) {
        val now = System.currentTimeMillis(); val zone = java.time.ZoneId.systemDefault()
        tasks.withReminders().forEach { t ->
            val due = t.dueAt; val at = t.remindAt
            // a repeating reminder that was missed (phone off, alarm lost) moves on to its next time instead of being dropped, or the series would end there
            val missed = !t.done && t.repeat != null && due != null && nextAlert(t, now, allDayMinute) == null && (at != null || due <= now)
            val next = if (missed) app.talkto.model.Repeats.next(due!!, t.repeat!!, zone, now) else null
            if (next != null) schedule(tasks.upsert(t.copy(dueAt = next, remindAt = at?.let { app.talkto.model.Repeats.alertAt(next, t.dueHasTime, zone, allDayMinute) })), allDayMinute) else schedule(t, allDayMinute)
        }
    }

    private fun intent(id: Long, title: String, flag: Int): PendingIntent? =
        PendingIntent.getBroadcast(
            context, id.toInt(),
            Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_FIRE).setData(Uri.parse("talkto://task/$id"))
                .putExtra(ReminderReceiver.EXTRA_ID, id).putExtra(ReminderReceiver.EXTRA_TITLE, title),
            flag or PendingIntent.FLAG_IMMUTABLE,
        )
}
