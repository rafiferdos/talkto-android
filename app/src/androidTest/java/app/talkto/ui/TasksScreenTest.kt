package app.talkto.ui

import androidx.compose.ui.test.assertTextContains
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.talkto.cleanup.CleanupService
import app.talkto.cleanup.UnavailableLocalCleanup
import app.talkto.data.DictationRepository
import app.talkto.data.TaskRepository
import app.talkto.design.LocalReducedMotion
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeSettings
import app.talkto.model.NoteFilter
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/** 0.7 P8: the Tasks page on the emulator, with the scripted fake engine, a pretend voice and the plain task reader (no cleanup model). */
@RunWith(AndroidJUnit4::class)
class TasksScreenTest {
    @get:Rule val compose = createComposeRule()
    private val fx = HomeFixture()
    private val settings = SettingsRepository(fx.context)
    private val store = ModelStore(fx.context)
    private val tasks = TaskRepository(fx.db)
    private val scheduler = ReminderScheduler(fx.context, tasks)
    private val dict = DictationRepository(fx.db)
    private val pkg = fx.context.packageName
    private var opened = false

    private fun shell(cmd: String): String {
        val fd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd)
        return android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).bufferedReader().use { it.readText() }
    }

    @Before fun quietPermissions() { settings.reminderPermissionAsked = true; shell("appops set $pkg SCHEDULE_EXACT_ALARM allow") }

    @After fun tearDown() {
        runBlocking { tasks.all().forEach { scheduler.cancel(it.id) } }
        settings.reminderPermissionAsked = false
        shell("appops set $pkg SCHEDULE_EXACT_ALARM allow")
        fx.close()
    }

    private lateinit var controller: VoiceController
    private lateinit var vm: TasksViewModel

    private fun show(said: String = "buy milk tomorrow and remind me to call mom at 6 pm", openTask: Long = 0, permissionMissing: (() -> Boolean)? = null) {
        controller = VoiceController(fx.context, fx.repo, dict, fx.files, FakeSpeechEngine(script = listOf(said), pauseMs = 20), store, settings, CleanupService(settings, store, UnavailableLocalCleanup))
            .also { it.sourceFactory = { DemoSource(speechMs = 1200, pauseMs = 1000) } }
        val capture = TaskCapture(controller, TaskExtractor(CleanupService(settings, store, UnavailableLocalCleanup)), tasks, scheduler, dict, settings)
        vm = TasksViewModel(capture, tasks, scheduler, controller, settings)
        compose.setContent {
            TalktoTheme(ThemeSettings(dynamicColor = false)) {
                CompositionLocalProvider(LocalReducedMotion provides true, LocalFileStore provides fx.files) {
                    TasksScreen(vm, onBack = { opened = true }, openTask = openTask, onMic = { controller.origin = Origin.Tasks; controller.beginRecording() }, permissionMissing = permissionMissing)
                }
            }
        }
    }

    // the rows merge their children into one node, so facts inside a row (a bell, a due chip) are only in the unmerged tree
    private fun exists(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String, ms: Long = 15_000) = compose.waitUntil(ms) { exists(tag) }
    private fun waitGone(tag: String, ms: Long = 8_000) = compose.waitUntil(ms) { !exists(tag) }
    private fun open() = runBlocking { tasks.open() }
    private fun seed(title: String, build: Task.() -> Task = { this }) = runBlocking { tasks.upsert(Task(title = title).build()) }
    private fun tomorrow() = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun scrolled(tag: String) = compose.onNodeWithTag(tag).performScrollTo()

    @Test fun speaking_makes_two_tasks_and_only_the_one_that_asked_for_a_reminder_has_a_bell() {
        show()
        compose.onNodeWithTag("tasks-mic").performClick()
        waitFor("tasks-live-panel")
        compose.waitUntil(20_000) { controller.live.value.segments.isNotEmpty() }
        compose.onNodeWithTag("tasks-stop").performClick()
        waitFor("tasks-review")
        compose.onNodeWithText("Added 2 tasks").assertIsDisplayed()
        val t = open()
        assertEquals(listOf("Buy milk", "Call mom"), t.map { it.title }.sorted())
        val milk = t.single { it.title == "Buy milk" }; val mom = t.single { it.title == "Call mom" }
        assertNull("a date alone is not a reminder", milk.remindAt)
        assertNotNull("'remind me' makes one", mom.remindAt)
        compose.waitUntil(5_000) { exists("task-${milk.id}") && exists("task-${mom.id}") }
        assertFalse(exists("task-bell-${milk.id}")); assertTrue(exists("task-bell-${mom.id}"))
        assertEquals("the words were saved for the history, and no note was made", 0, runBlocking { fx.repo.query(NoteFilter()).size })
        assertEquals("tasks", runBlocking { dict.search(null) }.single().origin)
        assertFalse("the recording never took the app to the live page", opened)
    }

    @Test fun an_empty_page_offers_sentences_and_a_tapped_one_becomes_a_task() {
        show()
        waitFor("tasks-empty")
        compose.onNodeWithText("Remind me to call the clinic", substring = true).performClick()
        compose.onNodeWithTag("task-new-field").assertTextContains("Remind me to call the clinic tomorrow at 10")
        compose.onNodeWithTag("task-new-add").performClick()
        compose.waitUntil(5_000) { open().isNotEmpty() }
        val t = open().single()
        assertEquals("Call the clinic", t.title); assertNotNull(t.remindAt)
        waitGone("tasks-empty")
    }

    private fun speak() {
        compose.onNodeWithTag("tasks-mic").performClick()
        waitFor("tasks-live-panel")
        compose.waitUntil(20_000) { controller.live.value.segments.isNotEmpty() }
        compose.onNodeWithTag("tasks-stop").performClick()
    }
    private fun every() = runBlocking { tasks.all() }

    @Test fun a_time_said_the_way_an_engine_writes_it_is_not_lost() {   // 0.8 P1: "5 p.m." used to cut the sentence in two
        show(said = "Call the dentist at 5 p.m. tomorrow.")
        speak()
        waitFor("tasks-review")
        val t = open().single()
        assertEquals("Call the dentist", t.title)
        val want = LocalDate.now().plusDays(1).atTime(17, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals(want, t.dueAt); assertTrue(t.dueHasTime)
    }

    @Test fun saying_mark_it_done_finishes_that_task_and_makes_no_new_one_and_undo_reopens_it() {
        val milk = seed("Buy milk")
        show(said = "mark buy milk done")
        speak()
        waitFor("tasks-review")
        compose.waitUntil(5_000) { every().single().done }
        assertEquals(1, every().size)
        compose.onNodeWithTag("tasks-undo").performClick()
        compose.waitUntil(5_000) { !every().single().done }
        assertEquals(milk.id, every().single().id)
    }

    @Test fun saying_move_it_to_friday_changes_the_day_and_keeps_one_task() {
        seed("Call the dentist") { copy(dueAt = tomorrow()) }
        show(said = "move dentist to friday")
        speak()
        waitFor("tasks-review")
        val t = every().single()
        assertEquals(java.time.DayOfWeek.FRIDAY, java.time.Instant.ofEpochMilli(t.dueAt!!).atZone(ZoneId.systemDefault()).dayOfWeek)
    }

    @Test fun two_tasks_that_fit_are_asked_about_never_guessed_and_nothing_new_is_made() {
        val mom = seed("Call mom"); seed("Call dad")
        show(said = "mark call done")
        speak()
        waitFor("tasks-which")
        assertEquals(2, every().size); assertTrue(every().none { it.done })
        compose.onNodeWithTag("tasks-which-${mom.id}").performClick()
        compose.waitUntil(5_000) { every().single { it.id == mom.id }.done }
        assertEquals(2, every().size)
    }

    @Test fun an_edit_that_names_no_task_asks_instead_of_adding() {
        seed("Buy milk")
        show(said = "delete the gym")
        speak()
        waitFor("tasks-which")
        assertEquals(1, every().size)
        compose.onNodeWithTag("tasks-which-dismiss").performClick()
        waitGone("tasks-which")
    }

    @Test fun undo_on_the_strip_takes_the_new_tasks_back() {
        show(said = "water the plants and call the bank")
        compose.onNodeWithTag("tasks-mic").performClick()
        compose.waitUntil(20_000) { controller.live.value.segments.isNotEmpty() }
        compose.onNodeWithTag("tasks-stop").performClick()
        waitFor("tasks-review")
        assertEquals(2, open().size)
        compose.onNodeWithTag("tasks-undo").performClick()
        compose.waitUntil(5_000) { open().isEmpty() }
        waitGone("tasks-review")
    }

    @Test fun nothing_to_do_in_the_words_adds_nothing_and_says_so() {
        show(said = "um hmm")
        compose.onNodeWithTag("tasks-mic").performClick()
        compose.waitUntil(20_000) { controller.live.value.segments.isNotEmpty() }
        compose.onNodeWithTag("tasks-stop").performClick()
        waitFor("tasks-review")
        compose.onNodeWithText("No task in that. Nothing was added.").assertIsDisplayed()
        assertTrue(open().isEmpty())
    }

    @Test fun a_typed_task_reads_its_date() {
        show()
        compose.onNodeWithTag("task-new-field").performTextInput("renew the passport tomorrow")
        compose.onNodeWithTag("task-new-field").performImeAction()
        compose.waitUntil(8_000) { open().isNotEmpty() }
        val t = open().single()
        assertEquals("Renew the passport", t.title)
        assertEquals(tomorrow(), t.dueAt)
        assertFalse("a date alone is not a reminder", t.dueHasTime)
        compose.waitUntil(5_000) { exists("task-${t.id}") }
        waitFor("tasks-section-upcoming")
    }

    @Test fun checking_a_task_moves_it_to_done_and_the_check_can_be_undone_from_done() {
        val t = seed("Pay rent")
        show()
        waitFor("task-${t.id}")
        compose.onNodeWithTag("task-check-${t.id}").performClick()
        compose.waitUntil(5_000) { open().isEmpty() }
        waitGone("task-${t.id}")
        waitFor("tasks-section-done")
        compose.onNodeWithTag("tasks-section-done").performClick()
        waitFor("task-${t.id}")
        compose.onNodeWithTag("task-check-${t.id}").performClick()
        compose.waitUntil(5_000) { open().size == 1 }
    }

    @Test fun swiping_right_finishes_and_undo_brings_it_back() {
        val t = seed("Pay rent")
        show()
        waitFor("task-${t.id}")
        compose.onNodeWithTag("task-${t.id}").performTouchInput { swipeRight() }
        compose.waitUntil(5_000) { open().isEmpty() }
        waitFor("tasks-undo")
        compose.onNodeWithTag("tasks-undo").performClick()
        compose.waitUntil(10_000) { open().size == 1 && !open().single().done }   // a quick Undo must not let the swipe finish it again (the box comes back already dismissed)
    }

    @Test fun swiping_left_deletes_and_undo_brings_it_back_with_its_alarm() {
        val t = seed("Call mom") { copy(dueAt = System.currentTimeMillis() + 3_600_000, dueHasTime = true, remindAt = System.currentTimeMillis() + 3_600_000) }
        show()
        waitFor("task-${t.id}")
        compose.onNodeWithTag("task-${t.id}").performTouchInput { swipeLeft() }
        compose.waitUntil(5_000) { open().isEmpty() }
        waitFor("tasks-undo")
        compose.onNodeWithTag("tasks-undo").performClick()
        compose.waitUntil(5_000) { open().size == 1 }
        val back = open().single()
        assertEquals("Call mom", back.title); assertNotNull(back.remindAt)
        compose.waitUntil(5_000) { scheduler.isSet(back.id) }   // the row is back a moment before its alarm is set
    }

    @Test fun the_edit_sheet_changes_everything_and_the_alarm_follows() {
        val t = seed("Call mom")
        show()
        waitFor("task-${t.id}")
        compose.onNodeWithTag("task-${t.id}").performClick()
        waitFor("task-edit-sheet")
        compose.onNodeWithTag("task-edit-title").performTextReplacement("Call mom today")
        compose.onNodeWithTag("task-edit-detail").performTextInput("her new number")
        compose.onNodeWithTag("task-edit-step-add").performClick()
        compose.onNodeWithTag("task-edit-step-0").performTextInput("find the number")
        scrolled("task-due-tomorrow"); compose.onNodeWithTag("task-due-tomorrow").performClick()
        scrolled("task-time-nine"); compose.onNodeWithTag("task-time-nine").performClick()
        scrolled("task-edit-reminder"); compose.onNodeWithTag("task-edit-reminder").performClick()
        scrolled("task-repeat-weekly"); compose.onNodeWithTag("task-repeat-weekly").performClick()
        scrolled("task-priority-2"); compose.onNodeWithTag("task-priority-2").performClick()
        scrolled("task-edit-save"); compose.onNodeWithTag("task-edit-save").performClick()
        compose.waitUntil(5_000) { open().single { it.parentId == null }.title != "Call mom" && open().any { it.parentId != null } }
        val s = open().single { it.parentId == null }
        assertEquals("Call mom today", s.title); assertEquals("her new number", s.detail); assertEquals(listOf("find the number"), runBlocking { tasks.all() }.filter { it.parentId == s.id }.map { it.title })
        assertTrue(s.dueHasTime); assertEquals("weekly", s.repeat); assertEquals(2, s.priority)
        assertEquals(LocalDate.now().plusDays(1).atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), s.dueAt)
        assertEquals("a timed task alerts at its time", s.dueAt, s.remindAt)
        compose.waitUntil(5_000) { exists("task-bell-${s.id}") && exists("task-repeat-${s.id}") }
        assertTrue(scheduler.isSet(s.id))
    }

    @Test fun removing_the_date_removes_the_reminder_and_the_alarm() {
        val at = System.currentTimeMillis() + 3_600_000
        val t = seed("Call mom") { copy(dueAt = at, dueHasTime = true, remindAt = at) }
        scheduler.schedule(t)
        assertTrue(scheduler.isSet(t.id))
        show()
        waitFor("task-${t.id}")
        compose.onNodeWithTag("task-${t.id}").performClick()
        waitFor("task-edit-sheet")
        scrolled("task-due-none"); compose.onNodeWithTag("task-due-none").performClick()
        scrolled("task-edit-save"); compose.onNodeWithTag("task-edit-save").performClick()
        compose.waitUntil(5_000) { open().single().dueAt == null }
        assertNull(open().single().remindAt)
        compose.waitUntil(5_000) { !scheduler.isSet(t.id) }   // the row is saved a moment before its alarm is cancelled
        waitFor("tasks-section-someday")
    }

    @Test fun the_page_groups_by_the_clock_and_counts() {
        val day = 24 * 3_600_000L
        val late = seed("Old") { copy(dueAt = System.currentTimeMillis() - 2 * day) }
        seed("Soon") { copy(dueAt = System.currentTimeMillis() + 60_000, dueHasTime = true) }
        seed("Later") { copy(dueAt = System.currentTimeMillis() + 3 * day) }
        seed("Maybe")
        show()
        waitFor("task-${late.id}")
        listOf("overdue", "today", "upcoming", "someday").forEach { assertTrue("section $it", exists("tasks-section-$it")) }
        compose.onNodeWithTag("tasks-summary").assertIsDisplayed()
        compose.onNodeWithText("4 open · 1 overdue").assertIsDisplayed()
    }

    @Test fun a_tapped_reminder_notification_opens_that_task_s_sheet() {
        val t = seed("Call mom")
        show(openTask = t.id)
        waitFor("task-edit-sheet")
    }

    @Test fun the_first_reminder_explains_the_permissions_once_when_one_is_missing() {   // turning the alarm permission off would stop this process, so the check is injected
        settings.reminderPermissionAsked = false
        show(said = "call mom at 6 pm and remind me", permissionMissing = { true })
        compose.onNodeWithTag("tasks-mic").performClick()
        compose.waitUntil(20_000) { controller.live.value.segments.isNotEmpty() }
        compose.onNodeWithTag("tasks-stop").performClick()
        waitFor("reminder-permission-sheet")
        compose.onNodeWithText("Reminders need two permissions").assertIsDisplayed()
        compose.onNodeWithText("Alarms and reminders").assertIsDisplayed()
        compose.onNodeWithTag("perm-later").performClick()
        waitGone("reminder-permission-sheet")
        assertTrue("it is not shown again", settings.reminderPermissionAsked)
    }
}
