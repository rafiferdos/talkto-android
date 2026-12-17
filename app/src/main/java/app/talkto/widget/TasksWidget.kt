package app.talkto.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import app.talkto.MainActivity
import app.talkto.R
import app.talkto.data.TaskRepository
import app.talkto.model.Task
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Today's tasks (and what is overdue) on the home screen, five at most. A tap opens talkto. */
class TasksWidget : AppWidgetProvider() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps { fun tasks(): TaskRepository }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    companion object {
        fun refresh(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(app, TasksWidget::class.java))
            if (ids.isEmpty()) return
            CoroutineScope(Dispatchers.IO).launch {
                val open = EntryPointAccessors.fromApplication(app, Deps::class.java).tasks().open()
                val tap = PendingIntent.getActivity(app, 5, Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
                val views = RemoteViews(app.packageName, R.layout.widget_tasks).apply {
                    setOnClickPendingIntent(R.id.tasks_widget_root, tap)
                    setTextViewText(R.id.tasks_widget_list, lines(open, app.getString(R.string.tasks_widget_empty)))
                }
                ids.forEach { manager.updateAppWidget(it, views) }
            }
        }

        fun lines(open: List<Task>, empty: String, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): String {
            val due = open.filter { t -> t.dueAt != null && Instant.ofEpochMilli(t.dueAt!!).atZone(zone).toLocalDate() <= today }
            val shown = due.take(5).joinToString("\n") { t ->
                "○ " + t.title + if (t.dueHasTime) "  " + Instant.ofEpochMilli(t.dueAt!!).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm")) else ""
            }
            return when {
                due.isEmpty() -> empty
                due.size > 5 -> "$shown\n+${due.size - 5}"
                else -> shown
            }
        }
    }
}
