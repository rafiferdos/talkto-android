package app.talkto.rn

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.gallery.TestDeps
import app.talkto.model.Activity
import app.talkto.model.Label
import app.talkto.model.Project
import app.talkto.model.Section
import app.talkto.model.Task
import app.talkto.model.TaskBoard
import app.talkto.model.TaskView
import dagger.hilt.android.EntryPointAccessors
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What the Tasks page is given and gives back, without a window. The last test empties nothing: it removes the one task it makes. */
@RunWith(AndroidJUnit4::class)
class TasksBridgeTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val zone = ZoneId.of("Asia/Dhaka")
    private val now = ZonedDateTime.of(2026, 12, 16, 10, 0, 0, 0, zone)
    private fun at(day: Int, hour: Int = 0) = ZonedDateTime.of(2026, 12, day, hour, 0, 0, 0, zone).toInstant().toEpochMilli()

    private val board = TaskBoard(
        tasks = listOf(
            Task(1, "yesterday all day", dueAt = at(15)),
            Task(2, "nine today", dueAt = at(16, 9), dueHasTime = true),
            Task(3, "today all day", dueAt = at(16), priority = 3, labels = listOf("home")),
            Task(4, "friday", dueAt = at(18), projectId = 7, sectionId = 70),
            Task(5, "someday", projectId = 7),
            Task(6, "finished", doneAt = at(15, 12)),
        ),
        projects = listOf(Project.inbox, Project(7, "Home", "green"), Project(8, "Kitchen", parentId = 7), Project(9, "Old", archived = true)),
        sections = listOf(Section(70, 7, "Weekend")),
        labels = listOf(Label(1, "home", "blue")),
        activity = listOf(Activity(1, "completed", 6, "finished", at(15, 12))),
    )

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.list(key: String) = get(key) as List<Map<String, Any?>>
    private fun page(view: TaskView, b: TaskBoard = board) = tasksPage(context, b, view, now, null)
    private fun Map<String, Any?>.keys() = list("blocks").map { it["key"] }
    private fun Map<String, Any?>.titles() = list("blocks").flatMap { it.list("rows") }.map { it["title"] }

    @Test fun the_first_page_is_cut_like_the_old_one() {
        val p = page(TaskView.All)
        assertEquals(listOf("overdue", "today", "day-2026-12-18", "someday", "done"), p.keys())
        assertEquals("5 open · 2 overdue", p["summary"])
        assertFalse(p.list("blocks")[0]["canReschedule"] as Boolean)
    }

    @Test fun overdue_all_day_and_timed() {
        val rows = page(TaskView.All).list("blocks")[0].list("rows")
        assertEquals(listOf("yesterday all day", "nine today"), rows.map { it["title"] })
        assertTrue(rows.all { it["late"] as Boolean })
        assertFalse(page(TaskView.All).list("blocks")[1].list("rows").single()["late"] as Boolean)
        assertEquals("09:00", rows[1]["due"])
    }

    @Test fun today_view() {
        val p = page(TaskView.Today)
        assertEquals(listOf("overdue", "today"), p.keys())
        assertTrue(p.list("blocks")[0]["canReschedule"] as Boolean)
    }

    @Test fun upcoming_view_has_a_week() {
        val week = page(TaskView.Upcoming).list("week")
        assertEquals("2026-12-16", week[0]["day"])
        assertEquals(2, week[0]["tasks"])
        assertEquals(1, week[2]["tasks"])
        val events = tasksPage(context, board, TaskView.Upcoming, now, listOf(at(17, 15) to "dentist"))
        assertTrue((events.list("week")[1]["events"] as List<*>).single().toString().endsWith("dentist"))
    }

    @Test fun projects_view_lists_the_tree() {
        val p = page(TaskView.Projects)
        assertEquals(listOf("Inbox", "Home", "Kitchen", "Old"), p.list("projects").map { it["name"] })
        assertEquals(1, p.list("projects")[2]["depth"])
        assertEquals(2, p.list("projects")[1]["count"])
        assertTrue(p.list("blocks").isEmpty())
    }

    @Test fun filters_view_counts_labels_and_saved_filters() {
        val b = board.copy(prefs = board.prefs.copy(filters = listOf(app.talkto.model.SavedFilter("urgent", "p1"))))
        val p = page(TaskView.Browse, b)
        assertEquals(1, p.list("labels").single()["count"])
        assertEquals(1, p.list("filters").single()["count"])
    }

    @Test fun completed_view_has_the_log() {
        val p = page(TaskView.Completed)
        assertEquals(listOf("finished"), p.titles())
        assertEquals("completed", p.list("activity").single()["kind"])
    }

    @Test fun productivity_view_has_the_goals() {
        @Suppress("UNCHECKED_CAST") val g = page(TaskView.Productivity)["goals"] as Map<String, Any?>
        assertEquals(5, g["daily"])
        assertEquals(5, g["points"])
    }

    @Test fun project_view_as_list_board_and_calendar() {
        val list = page(TaskView.Project(7))
        assertEquals(listOf("none", "section-70"), list.keys())
        assertTrue(list["manual"] as Boolean)
        fun laid(layout: String) = board.copy(projects = board.projects.map { if (it.id == 7L) it.copy(view = layout) else it }, prefs = board.prefs.copy(sort = mapOf("project:7" to "name")))
        assertEquals(listOf("none", "section-70"), page(TaskView.Project(7), laid("board")).keys())
        val cal = page(TaskView.Project(7), laid("calendar"))
        assertEquals(listOf("day-2026-12-18"), cal.keys())
        assertEquals(1, cal.list("month").single()["tasks"])
    }

    @Test fun label_filter_and_search_views() {
        assertEquals(listOf("today all day"), page(TaskView.Label("home")).titles())
        assertEquals(listOf("today all day"), page(TaskView.Filter("p1")).titles())
        assertEquals(listOf("friday"), page(TaskView.Search("fri")).titles())
        assertTrue(page(TaskView.Search("")).list("blocks").isEmpty())
        listOf(TaskView.All, TaskView.Today, TaskView.Project(7), TaskView.Label("home"), TaskView.Filter("p1 & today"), TaskView.Search("a:b")).forEach { assertEquals(it, viewOf(it.key)) }
    }

    @Test fun a_day_from_the_menu_is_the_one_said() {
        assertEquals(at(19), dueOf("saturday", now)!!.at)
        assertEquals(at(21), dueOf("next monday", now)!!.at)
        assertEquals(at(24), dueOf("2026-12-24", now)!!.at)
    }

    @Test fun a_bangla_date_is_read_while_typing() {
        val read = read("কাল বাজার করব #Home", board, now)
        assertEquals("Thu 17 Dec", read.first { it["tag"] == "quickadd-date" }["value"])
        assertEquals("#Home", read.first { it["tag"] == "quickadd-project" }["value"])
        assertTrue(marks("call mom tomorrow", board, now).isNotEmpty())
    }

    @Test fun the_sheet_gives_back_what_it_was_given() {
        val t = Task(1, "pay rent", "cash", dueAt = at(20, 17), dueHasTime = true, remindAt = at(20, 17), repeat = "monthly", priority = 2, durationMin = 30, labels = listOf("home"), deadlineAt = at(22), reminders = listOf(app.talkto.model.Reminder(offsetMin = 10)))
        val d = checkNotNull(taskDetail(context, TaskBoard(tasks = listOf(t, Task(2, "bank", parentId = 1))), 1, EntryPointAccessors.fromApplication(context, TestDeps::class.java).files(), zone))
        assertEquals(t, edited(t, d, zone))
        assertEquals("bank", subtasksOf(d).single().title)
        val cleared = edited(t, d + mapOf("day" to null, "time" to null), zone)
        assertNull(cleared.dueAt); assertNull(cleared.remindAt); assertNull(cleared.repeat)
    }

    @Test fun a_change_can_be_taken_back_with_its_alarm() = runBlocking {
        val deps = EntryPointAccessors.fromApplication(context, TestDeps::class.java)
        val capture = deps.taskCapture()
        val later = System.currentTimeMillis() + 3 * 3_600_000
        val saved = capture.save(Task(title = "bridge test ${System.nanoTime()}", dueAt = later, dueHasTime = true, remindAt = later))
        try {
            assertTrue(deps.reminderScheduler().isSet(saved.id))
            val change = capture.setDone(saved, true)
            assertFalse(deps.reminderScheduler().isSet(saved.id))
            capture.revert(change)
            assertNotNull(deps.tasks().get(saved.id))
            assertNull(deps.tasks().get(saved.id)!!.doneAt)
            assertTrue(deps.reminderScheduler().isSet(saved.id))
        } finally { capture.delete(saved.id) }
    }
}
