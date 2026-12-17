package app.talkto.model

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

/** A page of the Tasks area. */
sealed interface TaskView {
    /** The default page: overdue, today, upcoming, no date, done. */
    data object All : TaskView
    data object Today : TaskView
    data object Upcoming : TaskView
    data object Projects : TaskView
    data object Browse : TaskView
    data object Completed : TaskView
    data object Productivity : TaskView
    data class Project(val id: Long) : TaskView
    data class Label(val name: String) : TaskView
    data class Filter(val query: String) : TaskView
    data class Search(val query: String) : TaskView

    /** Short and stable, for tags ("tasks-view-today"), saved sort and group, and test tables. */
    val key: String
        get() = when (this) {
            All -> "all"; Today -> "today"; Upcoming -> "upcoming"; Projects -> "projects"; Browse -> "filters"; Completed -> "completed"
            Productivity -> "productivity"; is Project -> "project:$id"; is Label -> "label:$name"; is Filter -> "filter:$query"; is Search -> "search:$query"
        }
}

/**
 * Todoist's filter language, the part that needs no account: `today`, `tomorrow`, `overdue`, `no date`, `7 days`, `p1`-`p4`, `no priority`,
 * `@label`, `no labels`, `#project`, `/section`, `due before: X`, `due after: X`, `deadline before: X`, `recurring`, `subtask`, `search: words`,
 * combined with `&`, `|`, `!` and brackets. Anything else is looked for in the title and description.
 */
object TaskFilter {
    fun matches(query: String, t: Task, board: TaskBoard, now: ZonedDateTime): Boolean {
        val tokens = Regex("""[&|!()]|[^&|!()]+""").findAll(query).map { it.value.trim() }.filter { it.isNotEmpty() }.toList()
        var i = 0
        lateinit var or: () -> Boolean
        fun atom(): Boolean {
            val tok = tokens.getOrNull(i++) ?: return true
            return when (tok) {
                "!" -> !atom()
                "(" -> or().also { if (tokens.getOrNull(i) == ")") i++ }
                else -> term(tok, t, board, now)
            }
        }
        fun and(): Boolean { var v = atom(); while (tokens.getOrNull(i) == "&") { i++; val n = atom(); v = v && n }; return v }
        or = { var v = and(); while (tokens.getOrNull(i) == "|") { i++; val n = and(); v = v || n }; v }
        return or()
    }

    private fun term(raw: String, t: Task, board: TaskBoard, now: ZonedDateTime): Boolean {
        val q = raw.lowercase(Locale.ROOT).replace(Regex("""\s+"""), " ")
        val zone = now.zone
        val today = now.toLocalDate()
        fun day(ms: Long?): LocalDate? = ms?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        val due = day(t.dueAt)
        fun date(text: String) = day(WhenParser.parse(text.trim(), now)?.at)
        return when {
            q == "all" || q == "view all" -> true
            q == "today" -> due == today
            q == "tomorrow" -> due == today.plusDays(1)
            q == "yesterday" -> due == today.minusDays(1)
            q == "overdue" || q == "od" -> t.dueAt != null && (if (t.dueHasTime) t.dueAt < now.toInstant().toEpochMilli() else due!! < today)
            q == "no date" -> t.dueAt == null
            q == "no time" -> t.dueAt != null && !t.dueHasTime
            q == "recurring" -> t.repeat != null
            q == "subtask" -> t.parentId != null
            q == "no priority" || q == "p4" -> t.priority == 0
            q.matches(Regex("p[123]")) -> t.priority == 4 - q[1].digitToInt()
            q == "no labels" || q == "no label" -> t.labels.isEmpty()
            q.matches(Regex("""(next )?\d+ days""")) -> due != null && due >= today && due < today.plusDays(Regex("""\d+""").find(q)!!.value.toLong())
            q.startsWith("@") -> t.labels.any { it.equals(q.drop(1), true) }
            q.startsWith("#") -> board.project(t.projectId)?.name?.equals(q.drop(1), true) == true
            q.startsWith("/") -> t.sectionId != null && board.sections.any { it.id == t.sectionId && it.name.equals(q.drop(1), true) }
            q.startsWith("due before:") -> due != null && date(q.substringAfter(':'))?.let { due < it } == true
            q.startsWith("due after:") -> due != null && date(q.substringAfter(':'))?.let { due > it } == true
            q.startsWith("deadline before:") -> day(t.deadlineAt)?.let { d -> date(q.substringAfter(':'))?.let { d < it } } == true
            q == "no deadline" -> t.deadlineAt == null
            else -> q.removePrefix("search:").trim().let { w -> t.title.lowercase(Locale.ROOT).contains(w) || t.detail.lowercase(Locale.ROOT).contains(w) }
        }
    }
}

/** How a view is ordered: "smart" (the date order of the sections), "manual" (drag), "date", "priority", "name", "added". */
object TaskSort {
    val keys = listOf("manual", "date", "priority", "name", "added")
    fun by(key: String): Comparator<Task> = when (key) {
        "date" -> compareBy<Task>({ it.dueAt ?: Long.MAX_VALUE }, { -it.priority }, { it.sort }, { it.id })
        "priority" -> compareBy<Task>({ -it.priority }, { it.dueAt ?: Long.MAX_VALUE }, { it.sort }, { it.id })
        "name" -> compareBy<Task>({ it.title.lowercase(Locale.ROOT) }, { it.id })
        "added" -> compareBy<Task>({ it.createdAt }, { it.id })
        else -> compareBy<Task>({ it.sort }, { it.createdAt }, { it.id })
    }
}

/** One block of a view. [sectionId] is set for a project's sections (where a dragged task lands). */
data class TaskBlock(val key: String, val title: String, val tasks: List<Task>, val sectionId: Long? = null)

object TaskList {
    val groupKeys = listOf("none", "section", "date", "priority", "label", "project")

    /** The open tasks (and, for [TaskView.Completed], the finished ones) a view shows, grouped and sorted. */
    fun build(view: TaskView, board: TaskBoard, now: ZonedDateTime, sort: String? = null, group: String? = null): List<TaskBlock> {
        val zone = now.zone
        val archived = board.projects.filter { it.archived }.map { it.id }.toSet()
        val open = board.tasks.filter { !it.done && it.projectId !in archived }
        val top = open.filter { it.parentId == null }
        fun day(t: Task) = Instant.ofEpochMilli(t.dueAt!!).atZone(zone).toLocalDate()
        val (tasks, grouping) = when (view) {
            TaskView.Today -> open.filter { it.dueAt != null && day(it) <= now.toLocalDate() } to "date"
            TaskView.Upcoming -> open.filter { it.dueAt != null && day(it) >= now.toLocalDate() } to "date"
            is TaskView.Project -> top.filter { it.projectId == view.id } to "section"
            is TaskView.Label -> open.filter { t -> t.labels.any { it.equals(view.name, true) } } to "none"
            is TaskView.Filter -> open.filter { TaskFilter.matches(view.query, it, board, now) } to "none"
            is TaskView.Search -> board.tasks.filter { TaskFilter.matches("search: " + view.query, it, board, now) } to "none"
            TaskView.Completed -> board.tasks.filter { it.done }.sortedByDescending { it.doneAt } to "none"
            else -> top to "date"
        }
        val order = sort ?: if (grouping == "date") "date" else "manual"
        val sorted = if (view == TaskView.Completed && sort == null) tasks else tasks.sortedWith(TaskSort.by(order))
        val by = group ?: grouping
        return when (by) {
            "section" -> {
                val projectId = (view as? TaskView.Project)?.id
                val sections = board.sections.filter { projectId == null || it.projectId == projectId }.sortedBy { it.sort }
                listOf(TaskBlock("none", "", sorted.filter { t -> sections.none { it.id == t.sectionId } })) +
                    sections.map { s -> TaskBlock("section-${s.id}", s.name, sorted.filter { it.sectionId == s.id }, s.id) }
            }
            "date" -> {
                val today = now.toLocalDate()
                val late = sorted.filter { it.dueAt != null && if (it.dueHasTime) it.dueAt < now.toInstant().toEpochMilli() else day(it) < today }
                val rest = sorted.filter { it.dueAt != null && it !in late }
                listOf(TaskBlock("overdue", "Overdue", late)) +
                    rest.groupBy(::day).toSortedMap().map { (d, l) -> TaskBlock(if (d == today) "today" else "day-$d", if (d == today) "Today" else d.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())), l) } +
                    TaskBlock("someday", "No date", sorted.filter { it.dueAt == null })
            }
            "priority" -> (3 downTo 0).map { w -> TaskBlock("p${4 - w}", "Priority ${4 - w}", sorted.filter { it.priority == w }) }
            "label" -> sorted.flatMap { it.labels }.distinct().sorted().map { l -> TaskBlock("label-$l", "@$l", sorted.filter { l in it.labels }) } + TaskBlock("none", "No label", sorted.filter { it.labels.isEmpty() })
            "project" -> board.projects.sortedBy { it.sort }.map { p -> TaskBlock("project-${p.id}", p.name, sorted.filter { it.projectId == p.id }) }
            else -> listOf(TaskBlock("all", "", sorted))
        }.filter { it.tasks.isNotEmpty() || it.sectionId != null }
    }
}

@Serializable
data class KarmaSettings(val dailyGoal: Int = 5, val weeklyGoal: Int = 25, val vacation: Boolean = false, val daysOff: Set<Int> = setOf(6, 7))

data class KarmaReport(val points: Int, val level: String, val today: Int, val week: Int, val dailyStreak: Int, val weeklyStreak: Int)

/**
 * Points for finished tasks (5, plus the priority weight), goals and streaks, all counted from the activity log. A day off or a vacation
 * never breaks a streak; a day off that meets the goal still counts.
 */
object Karma {
    private val levels = listOf(0 to "Beginner", 500 to "Novice", 2500 to "Intermediate", 5000 to "Professional", 7500 to "Expert", 10000 to "Master", 20000 to "Grandmaster", 50000 to "Enlightened")

    fun report(activity: List<Activity>, s: KarmaSettings, now: ZonedDateTime): KarmaReport {
        val done = activity.filter { it.kind == "completed" }
        val zone: ZoneId = now.zone
        val days = done.groupingBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }.eachCount()
        val today = now.toLocalDate()
        fun monday(d: LocalDate) = d.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weeks = days.entries.groupBy { monday(it.key) }.mapValues { (_, v) -> v.sumOf { it.value } }
        val first = days.keys.minOrNull() ?: today
        var daily = 0
        var d = today
        while (!d.isBefore(first)) {
            val met = (days[d] ?: 0) >= s.dailyGoal
            if (met) daily++ else if (d != today && d.dayOfWeek.value !in s.daysOff && !s.vacation) break
            d = d.minusDays(1)
        }
        var weekly = 0
        var w = monday(today)
        while (!w.isBefore(monday(first))) {
            if ((weeks[w] ?: 0) >= s.weeklyGoal) weekly++ else if (w != monday(today) && !s.vacation) break
            w = w.minusWeeks(1)
        }
        val points = done.sumOf { 5 + it.priority }
        return KarmaReport(points, levels.last { points >= it.first }.second, days[today] ?: 0, weeks[monday(today)] ?: 0, daily, weekly)
    }
}

/** A project saved to start others from. */
@Serializable
data class Template(val name: String, val sections: List<String> = emptyList(), val tasks: List<TemplateTask> = emptyList())

@Serializable
data class TemplateTask(val title: String, val detail: String = "", val section: String? = null, val priority: Int = 0, val labels: List<String> = emptyList(), val subtasks: List<String> = emptyList())

/** A filter query kept under a name. */
@Serializable
data class SavedFilter(val name: String, val query: String)

/** What the person chose in the Tasks area; kept as one JSON string in the settings. */
@Serializable
data class TaskPrefs(
    val karma: KarmaSettings = KarmaSettings(),
    val templates: List<Template> = emptyList(),
    val sort: Map<String, String> = emptyMap(),
    val group: Map<String, String> = emptyMap(),
    val filters: List<SavedFilter> = emptyList(),
) {
    fun toJson(): String = kotlinx.serialization.json.Json.encodeToString(serializer(), this)

    companion object {
        /** Unreadable or missing text gives the defaults. */
        fun of(json: String?): TaskPrefs = json?.let { runCatching { kotlinx.serialization.json.Json.decodeFromString(serializer(), it) }.getOrNull() } ?: TaskPrefs()
    }
}
