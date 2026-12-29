package app.talkto.rn

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.model.TaskView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Every case of the old TasksParityTest, spoken to the new page and checked in the database and on screen. */
@RunWith(AndroidJUnit4::class)
class TasksParityRnTest : TasksBase() {
    private val view get() = capture.view.value
    private fun start() { workBoard(); page() }
    private fun say(sentence: String, done: () -> Boolean) { speak(sentence); until(sentence, ok = done); Thread.sleep(400) }

    @Test fun add_with_project_label_priority_and_time() {
        start()
        say("add buy stamps to project Work label errands priority 1 tomorrow at 5 pm") { every().size > 2 }
        val b = board()
        val t = b.tasks.single { it.title == "Buy stamps" }
        assertEquals("Work", b.project(t.projectId)!!.name); assertEquals(listOf("errands"), t.labels); assertEquals(3, t.priority)
        assertTrue(t.dueHasTime)
    }

    @Test fun edit_a_task() {
        start()
        say("rename call mom to call dad") { named("Call dad") != null }
        assertEquals(null, named("Call mom"))
    }

    @Test fun complete_and_undo() {
        start()
        say("mark call mom as done") { named("Call mom")!!.done }
        say("undo") { !named("Call mom")!!.done }
        assertTrue(board().activity.isEmpty())
    }

    @Test fun a_sub_task_and_a_comment() {
        start()
        val parent = named("Call mom")!!.id
        say("add a sub-task to call mom: find the number") { board().subtasks(parent).isNotEmpty() }
        say("comment on call mom: she is away till five") { board().comments(parent).isNotEmpty() }
        assertEquals("Find the number", board().subtasks(parent).single().title)
    }

    @Test fun reschedule_overdue() {
        start()
        say("reschedule all overdue to tomorrow") { named("Send report")!!.dueAt == day(1) }
    }

    @Test fun filter_view() {
        start()
        say("show today") { view == TaskView.Today }
        rn.see("tasks-reschedule-all")
        say("show filter overdue & #Work") { view is TaskView.Filter }
        rn.see("task-${named("Send report")!!.id}")
        assertTrue(!exists("task-${named("Call mom")!!.id}"))
    }

    @Test fun board_move() {
        start()
        say("show project Work as a board") { view is TaskView.Project }
        val doing = board().sections.single { it.name == "Doing" }.id
        rn.see("tasks-board")
        val id = named("Send report")!!.id
        say("move send report to section Doing") { named("Send report")!!.sectionId == doing }
        val todo = board().sections.single { it.name == "Todo" }.id
        // the second column stands past the right edge
        val y = rn.see("board-column-0").visibleCenter.y
        repeat(4) { if (!exists("board-move-$id")) { rn.device.swipe(rn.device.displayWidth * 4 / 5, y, rn.device.displayWidth / 5, y, 30); Thread.sleep(600) } }
        rn.tap("board-move-$id"); rn.tap("board-move-$id-1")
        until("back in Todo") { named("Send report")!!.sectionId == todo }
    }

    @Test fun projects_and_sections_by_voice() {
        start()
        say("create a project called Garden") { board().projectNamed("Garden") != null }
        say("create a section called Seeds in project Garden") { board().sections.any { it.name == "Seeds" } }
        rn.see("tasks-project-head")
        say("archive project Garden") { board().projectNamed("Garden")!!.archived }
    }

    @Test fun whats_due_is_answered_on_screen() {
        start()
        say("what's due today") { view == TaskView.Today }
        rn.see("tasks-answer")
    }

    @Test fun a_reminder_before_the_due_time() {
        start()
        say("move call mom to tomorrow at 5 pm") { named("Call mom")!!.dueHasTime }
        say("remind me 30 minutes before call mom") { named("Call mom")!!.reminders.size == 1 }
        until("the alarm is set", 5_000) { scheduler.isSet(named("Call mom")!!.id) }
    }

    @Test fun priority_and_delete_then_undo() {
        start()
        say("make call mom priority 2") { named("Call mom")!!.priority == 2 }
        say("delete the task call mom") { named("Call mom") == null }
        say("undo") { named("Call mom") != null }
    }

    @Test fun calendar_layout() {
        start()
        say("show project Work as a calendar") { board().projectNamed("Work")!!.view == "calendar" }
        rn.see("tasks-calendar-month")
    }

    @Test fun a_picture_on_a_comment() {
        start()
        val files = rn.deps.files()
        val path = files.imagePath("png")
        files.file(path).outputStream().use { android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        val id = named("Call mom")!!.id
        kotlinx.coroutines.runBlocking { capture.comment(id, "here is the photo", filePath = path) }
        sheet(id)
        rn.scrollTo("task-detail-comment-image-${board().comments(id).single().id}")
    }

    @Test fun a_spoken_comment_keeps_its_audio() {
        start()
        val id = named("Call mom")!!.id
        sheet(id)
        app.talkto.di.SpeechModule.demoScript.apply { clear(); add("she is away till five") }
        inSheet("task-detail-comment-mic")
        rn.see("tasks-live-panel")
        until("a settled sentence") { voice.live.value.segments.isNotEmpty() }
        rn.tap("tasks-stop")
        until("a comment") { board().comments(id).isNotEmpty() }
        val audio = board().comments(id).single().audioPath!!
        assertTrue(rn.deps.files().resolve(audio).length() > 44)
        assertEquals(2, board().tasks.size)
    }

    @Test fun dragging_a_grip_past_a_heading_moves_the_task() {
        start()
        say("show project Work") { view is TaskView.Project }
        val id = named("Send report")!!.id
        val doing = board().sections.single { it.name == "Doing" }.id
        val grip = rn.see("task-grip-$id").visibleCenter
        rn.device.swipe(grip.x, grip.y, grip.x, grip.y + 300, 60)
        until("in Doing") { named("Send report")!!.sectionId == doing }
    }

    @Test fun a_dragged_task_lands_where_it_was_dropped_and_stays_there_after_a_restart() {
        val a = seed("First") { copy(sort = 1) }; val b = seed("Second") { copy(sort = 2) }; val c = seed("Third") { copy(sort = 3) }
        page()
        capture.go(TaskView.Project(app.talkto.model.Project.INBOX))
        val grip = rn.see("task-grip-${a.id}").visibleCenter
        val step = rn.see("task-${b.id}").visibleCenter.y - rn.see("task-${a.id}").visibleCenter.y
        rn.device.swipe(grip.x, grip.y, grip.x, grip.y + step * 2, 80)
        fun order() = open().sortedBy { it.sort }.map { it.id }
        until("last") { order() == listOf(b.id, c.id, a.id) }
        page(); capture.go(TaskView.Project(app.talkto.model.Project.INBOX))
        until("still last on screen") { exists("task-${a.id}") && rn.see("task-${a.id}").visibleCenter.y > rn.see("task-${c.id}").visibleCenter.y }
    }

    @Test fun a_goal_and_the_productivity_page() {
        start()
        say("set my daily goal to 8 tasks") { settings.taskPrefs.karma.dailyGoal == 8 }
        rn.see("tasks-productivity")
    }
}
