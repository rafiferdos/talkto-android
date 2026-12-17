package app.talkto.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.talkto.model.TaskView
import app.talkto.cleanup.CleanupService
import app.talkto.cleanup.UnavailableLocalCleanup
import app.talkto.data.DictationRepository
import app.talkto.data.TaskRepository
import app.talkto.design.LocalReducedMotion
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeSettings
import app.talkto.model.Task
import app.talkto.speech.DemoSource
import app.talkto.speech.FakeSpeechEngine
import app.talkto.speech.ModelStore
import app.talkto.tasks.ReminderScheduler
import app.talkto.tasks.TaskCapture
import app.talkto.tasks.TaskExtractor
import app.talkto.ui.settings.SettingsRepository
import app.talkto.ui.tasks.TasksScreen
import app.talkto.ui.tasks.TasksViewModel
import app.talkto.voice.Origin
import app.talkto.voice.VoiceController
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Not a check: saves screenshots of the Tasks page (full screen, dialogs included) to the app's external files folder, for docs/screenshots/0.7/p8. */
@RunWith(AndroidJUnit4::class)
class TasksShotsTest {
    @get:Rule val compose = createComposeRule()
    private val fx = HomeFixture()
    private val settings = SettingsRepository(fx.context)
    private val store = ModelStore(fx.context)
    private val tasks = TaskRepository(fx.db)
    private val scheduler = ReminderScheduler(fx.context, tasks)
    private val dict = DictationRepository(fx.db)
    private val day = 24 * 3_600_000L

    @After fun tearDown() { runBlocking { tasks.all().forEach { scheduler.cancel(it.id) } }; settings.reminderPermissionAsked = false; fx.close() }

    private fun add(title: String, build: Task.() -> Task = { this }) = runBlocking { tasks.upsert(Task(title = title).build()) }

    private fun show(said: String = "buy milk tomorrow and remind me to call mom at 6 pm", reducedMotion: Boolean = true): Pair<VoiceController, TasksViewModel> {
        settings.reminderPermissionAsked = true
        val controller = VoiceController(fx.context, fx.repo, dict, fx.files, FakeSpeechEngine(script = listOf(said), pauseMs = 20), store, settings, CleanupService(settings, store, UnavailableLocalCleanup))
            .also { it.sourceFactory = { DemoSource(speechMs = 1200, pauseMs = 1000) } }
        val vm = TasksViewModel(TaskCapture(controller, TaskExtractor(CleanupService(settings, store, UnavailableLocalCleanup)), tasks, scheduler, dict, settings), tasks, scheduler, controller, settings)
        compose.setContent {
            TalktoTheme(ThemeSettings(dynamicColor = false)) {
                CompositionLocalProvider(LocalReducedMotion provides reducedMotion, LocalFileStore provides fx.files) {
                    TasksScreen(vm, onBack = {}, onMic = { controller.origin = Origin.Tasks; controller.beginRecording() })
                }
            }
        }
        return controller to vm
    }

    private fun save(name: String) {
        compose.waitForIdle(); Thread.sleep(600)
        val dir = fx.context.getExternalFilesDir(null)!!.also { it.mkdirs() }
        File(dir, "p8-$name.png").outputStream().use { InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun seed() {
        add("Send the invoice") { copy(dueAt = System.currentTimeMillis() - 2 * day, priority = 2) }
        add("Call mom") { copy(dueAt = System.currentTimeMillis() + 3_600_000, dueHasTime = true, remindAt = System.currentTimeMillis() + 3_600_000, priority = 1) }
        add("Water the plants") { copy(dueAt = System.currentTimeMillis() + 5_000) }
        add("Renew the passport") { copy(dueAt = System.currentTimeMillis() + 3 * day) }
        val passport = runBlocking { tasks.open() }.first { it.title == "Renew the passport" }.id
        listOf("photos", "form", "fee").forEach { add(it) { copy(parentId = passport) } }
        add("Team meeting") { copy(dueAt = System.currentTimeMillis() + 3 * day + 3_600_000, dueHasTime = true, repeat = "weekly") }
        add("Read the book")
        add("Pay rent") { copy(doneAt = System.currentTimeMillis()) }
    }

    @Test fun list() { seed(); show(); compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("tasks-section-upcoming")).fetchSemanticsNodes().isNotEmpty() }; save("list") }

    @Test fun edit_sheet() {
        seed(); show()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("tasks-section-someday")).fetchSemanticsNodes().isNotEmpty() }
        val id = runBlocking { tasks.open() }.first { it.title == "Call mom" }.id
        compose.onNodeWithTag("task-$id").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("task-edit-sheet")).fetchSemanticsNodes().isNotEmpty() }
        save("edit")
    }

    @Test fun recording_and_review() {
        val (c, _) = show()
        compose.onNodeWithTag("tasks-mic").performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag("tasks-live-panel")).fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(20_000) { c.live.value.segments.isNotEmpty() }
        save("recording")
        compose.onNodeWithTag("tasks-stop").performClick()
        compose.waitUntil(15_000) { compose.onAllNodes(hasTestTag("tasks-review")).fetchSemanticsNodes().isNotEmpty() }
        save("review")
    }

    /**
     * 0.8 P1: the recording moment with motion on. The shader orb never lets Compose go idle, so the clock is driven by hand: idle, 120 ms after the tap
     * (the orb in flight), and listening (orb large, page blurred).
     */
    @Test fun recording_moment() {
        seed()
        val (c, _) = show(reducedMotion = false)
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(1_000)
        shot("moment-1-idle")
        compose.onNodeWithTag("tasks-mic").performClick()
        repeat(4) { compose.mainClock.advanceTimeByFrame() }   // the Recording state reaches the screen
        compose.mainClock.advanceTimeBy(90)                    // then the spring has run for a moment
        shot("moment-2-flight")
        compose.mainClock.advanceTimeBy(1_500)
        shot("moment-3-listening")
        c.discard()
    }

    private fun shot(name: String) {
        Thread.sleep(300)
        val dir = fx.context.getExternalFilesDir(null)!!.also { it.mkdirs() }
        File(dir, "p8-$name.png").outputStream().use { InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** 0.8 P2: each page of the Tasks area, with a project, sections, labels and finished work to show. */
    @Test fun every_view() {
        seed()
        val (_, vm) = show()
        runBlocking {
            val capture = TaskCapture(VoiceController(fx.context, fx.repo, dict, fx.files, FakeSpeechEngine(), store, settings, CleanupService(settings, store, UnavailableLocalCleanup)), TaskExtractor(CleanupService(settings, store, UnavailableLocalCleanup)), tasks, scheduler, dict, settings)
            for (line in listOf("create project Home", "create section Kitchen in project Home", "add paint the door to project Home label diy priority 1 tomorrow", "add fix the tap to project Home section Kitchen today"))
                capture.add(line, plain = true)
        }
        val home = runBlocking { tasks.board() }.projectNamed("Home")!!
        val pages = listOf(
            "today" to TaskView.Today, "upcoming" to TaskView.Upcoming, "projects" to TaskView.Projects, "project" to TaskView.Project(home.id),
            "filters" to TaskView.Browse, "label" to TaskView.Label("diy"), "search" to TaskView.Search("the"), "completed" to TaskView.Completed, "productivity" to TaskView.Productivity,
        )
        for ((name, page) in pages) { vm.go(page); compose.waitForIdle(); save("view-$name") }
        runBlocking { tasks.commit(tasks.board(), tasks.board().let { b -> b.copy(projects = b.projects.map { if (it.id == home.id) it.copy(view = "board") else it }) }) }
        vm.go(TaskView.Project(home.id)); save("view-board")
        runBlocking { tasks.commit(tasks.board(), tasks.board().let { b -> b.copy(projects = b.projects.map { if (it.id == home.id) it.copy(view = "calendar") else it }) }) }
        save("view-calendar")
    }

    @Test fun empty() { show(); compose.onNodeWithTag("task-new-field").performTextInput(""); save("empty") }
}
