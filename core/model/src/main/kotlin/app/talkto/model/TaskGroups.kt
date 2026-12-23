package app.talkto.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The open tasks of the Tasks page cut into its sections. An all-day task is overdue only after its day has ended; a task with a time is overdue after that time. */
data class TaskGroups(
    val overdue: List<Task>,
    val today: List<Task>,
    val upcoming: List<Day>,
    val someday: List<Task>,
) {
    data class Day(val date: LocalDate, val tasks: List<Task>)

    val openCount get() = overdue.size + today.size + upcoming.sumOf { it.tasks.size } + someday.size

    companion object {
        /** The rows of the Tasks page: a sub-task stands under its parent unless it has a date of its own, and an archived project is out of sight. Home counts the same ones. */
        fun page(open: List<Task>, archived: Set<Long>, now: Long, zone: ZoneId) = of(open.filter { (it.parentId == null || it.dueAt != null) && it.projectId !in archived }, now, zone)

        fun of(open: List<Task>, now: Long, zone: ZoneId): TaskGroups {
            val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            fun day(t: Task) = Instant.ofEpochMilli(t.dueAt!!).atZone(zone).toLocalDate()
            fun late(t: Task) = if (t.dueHasTime) t.dueAt!! < now else day(t) < today
            val order = compareBy<Task>({ it.dueAt ?: Long.MAX_VALUE }, { -it.priority }, { it.sort }, { it.id })
            val dated = open.filter { it.dueAt != null }.sortedWith(order)
            val (over, rest) = dated.partition(::late)
            return TaskGroups(
                overdue = over,
                today = rest.filter { day(it) == today },
                upcoming = rest.filter { day(it) > today }.groupBy(::day).map { (d, l) -> Day(d, l) }.sortedBy { it.date },
                someday = open.filter { it.dueAt == null }.sortedWith(compareBy({ -it.priority }, { it.sort }, { it.id })),
            )
        }

        private val clock = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

        /**
         * The due chip of a row: the time on today's and day-grouped rows, "Today" for an all-day task due today, otherwise the weekday and day
         * ("Tue 22", plus the time when it has one). Null when the task has no date, or an all-day row sits under its own day heading.
         */
        fun dueLabel(t: Task, now: Long, zone: ZoneId, underDay: Boolean = false, locale: Locale = Locale.getDefault()): String? {
            val at = Instant.ofEpochMilli(t.dueAt ?: return null).atZone(zone)
            val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            val time = if (t.dueHasTime) at.format(clock) else null
            return when {
                underDay -> time
                at.toLocalDate() == today -> time ?: "Today"
                else -> listOfNotNull(at.format(DateTimeFormatter.ofPattern("EEE d", locale)), time).joinToString(" ")
            }
        }
    }
}
