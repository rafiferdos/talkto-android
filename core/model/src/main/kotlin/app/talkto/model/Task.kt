package app.talkto.model

/**
 * A to-do. Times are epoch milliseconds. [dueHasTime] is false for an all-day date. [remindAt] is the alert at the task's time, set only when the person
 * asked for a reminder (a due date alone never makes one); [reminders] are the extra ones. [priority] is a weight: 3 is Todoist's p1, 0 is p4 (none).
 * [repeat] is a rule [Repeats] reads ("daily", "every 2 weeks", "every last friday"). A sub-task has a [parentId] and its own done state.
 */
data class Task(
    val id: Long = 0,
    val title: String,
    val detail: String = "",
    val dueAt: Long? = null,
    val dueHasTime: Boolean = false,
    val remindAt: Long? = null,
    val repeat: String? = null,
    val priority: Int = 0,
    val doneAt: Long? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val sourceDictationId: Long? = null,
    val sort: Int = 0,
    val projectId: Long = Project.INBOX,
    val sectionId: Long? = null,
    val parentId: Long? = null,
    val labels: List<String> = emptyList(),
    val deadlineAt: Long? = null,
    val durationMin: Int? = null,
    val repeatFromDone: Boolean = false,
    val reminders: List<Reminder> = emptyList(),
) {
    val done get() = doneAt != null
    val hasReminder get() = remindAt != null || reminders.isNotEmpty()

    /** Every time this task wants an alert: at its time, at a fixed time, or minutes before it is due (an all-day task counts from [allDayMinute]). */
    fun alerts(zone: java.time.ZoneId, allDayMinute: Int = Repeats.ALL_DAY_MINUTE): List<Long> = buildList {
        remindAt?.let(::add)
        for (r in reminders) (r.at ?: dueAt?.let { Repeats.alertAt(it, dueHasTime, zone, allDayMinute) - (r.offsetMin ?: 0) * 60_000L })?.let(::add)
    }.sorted()
}

/** An extra alert: at the fixed time [at], or [offsetMin] minutes before the task is due (it then moves with the due date). */
data class Reminder(val at: Long? = null, val offsetMin: Int? = null)

data class Project(
    val id: Long = 0,
    val name: String,
    val color: String = "grey",
    val favorite: Boolean = false,
    val archived: Boolean = false,
    val parentId: Long? = null,
    /** "list" or "board". */
    val view: String = "list",
    val sort: Int = 0,
) {
    companion object {
        const val INBOX = 1L
        val inbox = Project(INBOX, "Inbox")
        val colors = listOf("grey", "red", "orange", "yellow", "green", "teal", "blue", "purple", "pink")
    }
}

data class Section(val id: Long = 0, val projectId: Long, val name: String, val sort: Int = 0)

data class Label(val id: Long = 0, val name: String, val color: String = "grey", val favorite: Boolean = false)

/** A note on a task; a spoken one keeps its recording at [audioPath]. */
data class Comment(val id: Long = 0, val taskId: Long, val text: String, val audioPath: String? = null, val createdAt: Long = 0, val filePath: String? = null)

/** One line of the activity log. [kind] is "added", "completed" or "deleted"; completions are what karma, goals and streaks count. */
data class Activity(val id: Long = 0, val kind: String, val taskId: Long, val title: String, val at: Long, val priority: Int = 0, val projectId: Long = Project.INBOX)
