package app.talkto.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.cleanup.CleanupService
import app.talkto.cleanup.UnavailableLocalCleanup
import app.talkto.speech.FakeSpeechEngine
import app.talkto.speech.ModelStore
import app.talkto.data.DictationRepository
import app.talkto.data.TaskRepository
import app.talkto.design.LocalReducedMotion
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeSettings
import app.talkto.model.Project
import app.talkto.model.Section
import app.talkto.model.Task
import app.talkto.model.TaskBoard
import app.talkto.model.TaskView
import app.talkto.tasks.ReminderScheduler
import app.talkto.tasks.TaskCapture
import app.talkto.tasks.TaskExtractor
import app.talkto.ui.settings.SettingsRepository
import app.talkto.ui.tasks.TasksScreen
import app.talkto.ui.tasks.TasksViewModel
import app.talkto.speech.DemoSource
import app.talkto.voice.Origin
import app.talkto.voice.VoiceController
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/** 0.8 P2: the Todoist-style flows, each spoken to the Tasks page (the fake engine "hears" the sentence) and checked in the database and on screen. */
@RunWith(AndroidJUnit4::class)
class TasksParityTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val fx = HomeFixture()
    private val settings = SettingsRepository(fx.context).also { it.taskPrefs = app.talkto.model.TaskPrefs() }
    private val tasks = TaskRepository(fx.db)
    private val scheduler = ReminderScheduler(fx.context, tasks)
    private val dict = DictationRepository(fx.db)
    private val script = mutableListOf("")
    private lateinit var controller: VoiceController
    private lateinit var vm: TasksViewModel
    private val zone = ZoneId.systemDefault()
    private fun day(offset: Long) = LocalDate.now().plusDays(offset).atStartOfDay(zone).toInstant().toEpochMilli()

    @Before fun show() {
        settings.reminderPermissionAsked = true
        val store = ModelStore(fx.context)
        controller = VoiceController(fx.context, fx.repo, dict, fx.files, FakeSpeechEngine(script = script, pauseMs = 20), store, settings, CleanupService(settings, store, UnavailableLocalCleanup))
            .also { it.sourceFactory = { DemoSource(speechMs = 1200, pauseMs = 1000) } }
        val capture = TaskCapture(controller, TaskExtractor(CleanupService(settings, store, UnavailableLocalCleanup)), tasks, scheduler, dict, settings)
        vm = TasksViewModel(capture, tasks, scheduler, controller, settings)
        runBlocking {
            tasks.commit(
                tasks.board(),
                tasks.board().copy(
                    projects = tasks.board().projects + Project(-2, "Work"),
                    sections = listOf(Section(-1, -2, "Todo"), Section(-2, -2, "Doing", 1)),
                    tasks = listOf(
                        Task(-1, "Call mom", dueAt = day(0), createdAt = 1, sort = 1),
                        Task(-2, "Send report", dueAt = day(-2), createdAt = 2, sort = 2, projectId = -2, sectionId = -1),
                    ),
                ),
            )
        }
        compose.setContent {
            TalktoTheme(ThemeSettings(dynamicColor = false)) {
                CompositionLocalProvider(LocalReducedMotion provides true, app.talkto.ui.LocalFileStore provides fx.files) {
                    TasksScreen(vm, onBack = {}, onMic = { controller.origin = Origin.Tasks; controller.beginRecording() })
                }
            }
        }
    }

    @After fun tearDown() {
        runBlocking { tasks.all().forEach { scheduler.cancel(it.id) } }
        settings.reminderPermissionAsked = false
        settings.taskPrefs = app.talkto.model.TaskPrefs()
        fx.close()
    }

    private fun board(): TaskBoard = runBlocking { tasks.board() }
    private fun task(title: String) = board().tasks.firstOrNull { it.title == title }
    private fun exists(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(20_000) { exists(tag) }

    /** Speaks [sentence] into the Tasks page and waits until [done] is true. */
    private fun say(sentence: String, done: () -> Boolean) {
        script[0] = sentence
        compose.onNodeWithTag("tasks-mic").performClick()
        waitFor("tasks-live-panel")
        compose.waitUntil(20_000) { controller.live.value.segments.isNotEmpty() }
        compose.onNodeWithTag("tasks-stop").performClick()
        compose.waitUntil(20_000) { done() }
    }

    @Test fun add_with_project_label_priority_and_time() {
        say("add buy stamps to project Work label errands priority 1 tomorrow at 5 pm") { task("Buy stamps") != null || board().tasks.size > 2 }
        val b = board()
        val t = b.tasks.single { it.id > 0 && it.createdAt > 10 }
        assertEquals("Work", b.project(t.projectId)!!.name); assertEquals(listOf("errands"), t.labels); assertEquals(3, t.priority)
        assertTrue(t.dueHasTime)
    }

    @Test fun edit_a_task() {
        say("rename call mom to call dad") { task("Call dad") != null }
        assertEquals(null, task("Call mom"))
    }

    @Test fun complete_and_undo() {
        say("mark call mom as done") { task("Call mom")!!.done }
        say("undo") { !task("Call mom")!!.done }
        assertTrue(board().activity.isEmpty())
    }

    @Test fun a_sub_task_and_a_comment() {
        val parent = task("Call mom")!!.id
        say("add a sub-task to call mom: find the number") { board().subtasks(parent).isNotEmpty() }
        say("comment on call mom: she is away till five") { board().comments(parent).isNotEmpty() }
        assertEquals("Find the number", board().subtasks(parent).single().title)
    }

    @Test fun reschedule_overdue() {
        say("reschedule all overdue to tomorrow") { task("Send report")!!.dueAt == day(1) }
    }

    @Test fun filter_view() {
        say("show today") { vm.view.value == TaskView.Today }
        waitFor("tasks-reschedule-all")
        say("show filter overdue & #Work") { vm.view.value is TaskView.Filter }
        waitFor("task-${task("Send report")!!.id}")
        assertTrue(!exists("task-${task("Call mom")!!.id}"))
    }

    @Test fun board_move() {
        say("show project Work as a board") { vm.view.value is TaskView.Project }
        val doing = board().sections.single { it.name == "Doing" }.id
        waitFor("board-column-$doing")
        val id = task("Send report")!!.id
        say("move send report to section Doing") { task("Send report")!!.sectionId == doing }
        val todo = board().sections.single { it.name == "Todo" }.id
        compose.onNodeWithTag("board-move-$id").performScrollTo().performClick()
        compose.onNodeWithTag("board-move-$id-1").performClick()
        compose.waitUntil(10_000) { task("Send report")!!.sectionId == todo }
    }

    @Test fun projects_and_sections_by_voice() {
        say("create a project called Garden") { board().projectNamed("Garden") != null }
        say("create a section called Seeds in project Garden") { board().sections.any { it.name == "Seeds" } }
        waitFor("tasks-project-head")
        say("archive project Garden") { board().projectNamed("Garden")!!.archived }
    }

    @Test fun whats_due_is_answered_on_screen() {
        say("what's due today") { vm.view.value == TaskView.Today }
        waitFor("tasks-answer")
    }

    @Test fun a_reminder_before_the_due_time() {
        say("move call mom to tomorrow at 5 pm") { task("Call mom")!!.dueHasTime }
        say("remind me 30 minutes before call mom") { task("Call mom")!!.reminders.size == 1 }
        compose.waitUntil(5_000) { scheduler.isSet(task("Call mom")!!.id) }
    }

    @Test fun priority_and_delete_then_undo() {
        say("make call mom priority 2") { task("Call mom")!!.priority == 2 }
        say("delete the task call mom") { task("Call mom") == null }
        say("undo") { task("Call mom") != null }
    }

    @Test fun calendar_layout() {
        say("show project Work as a calendar") { board().projectNamed("Work")!!.view == "calendar" }
        waitFor("tasks-calendar-month")
    }

    @Test fun a_picture_on_a_comment() {
        val path = fx.files.imagePath("png")
        fx.files.file(path).outputStream().use { android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        val id = task("Call mom")!!.id
        vm.attach(id, "here is the photo", path)
        compose.waitUntil(10_000) { board().comments(id).any { it.filePath == path } }
        compose.onNodeWithTag("task-$id").performClick()
        waitFor("task-detail-comment-image-${board().comments(id).single().id}")
    }

    @Test fun a_spoken_comment_keeps_its_audio() {
        val id = task("Call mom")!!.id
        compose.onNodeWithTag("task-$id").performClick()
        waitFor("task-edit-sheet")
        script[0] = "she is away till five"
        compose.onNodeWithTag("task-detail-comment-mic").performScrollTo().performClick()
        waitFor("tasks-live-panel")
        compose.waitUntil(20_000) { controller.live.value.segments.isNotEmpty() }
        compose.onNodeWithTag("tasks-stop").performClick()
        compose.waitUntil(20_000) { board().comments(id).isNotEmpty() }
        val audio = board().comments(id).single().audioPath!!
        assertTrue(fx.files.resolve(audio).length() > 44)
        assertEquals(2, board().tasks.size)
    }

    @Test fun dragging_a_grip_past_a_heading_moves_the_task() {
        say("show project Work") { vm.view.value is TaskView.Project }
        val id = task("Send report")!!.id
        val doing = board().sections.single { it.name == "Doing" }.id
        waitFor("task-grip-$id")
        compose.onNodeWithTag("task-grip-$id").performTouchInput { down(center); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(0f, 30f)) }; up() }
        compose.waitUntil(10_000) { task("Send report")!!.sectionId == doing }
    }

    @Test fun a_goal_and_the_productivity_page() {
        say("set my daily goal to 8 tasks") { settings.taskPrefs.karma.dailyGoal == 8 }
        waitFor("tasks-productivity")
    }
}
