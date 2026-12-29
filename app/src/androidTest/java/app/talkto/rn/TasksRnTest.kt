package app.talkto.rn

import android.content.Intent
import android.graphics.Point
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import app.talkto.MainActivity
import app.talkto.di.SpeechModule
import app.talkto.model.NoteFilter
import app.talkto.model.Project
import app.talkto.model.Section
import app.talkto.model.Task
import app.talkto.model.TaskBoard
import app.talkto.model.TaskPrefs
import app.talkto.model.TaskView
import app.talkto.speech.FakeSpeechEngine
import app.talkto.voice.VoiceState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/** What both Tasks test classes need: the real window, the pretend voice with a scripted sentence, and an empty task list. Emulator only. */
abstract class TasksBase {
    @get:Rule val rn = RnRule()
    protected val voice get() = rn.deps.voice()
    protected val tasks get() = rn.deps.tasks()
    protected val capture get() = rn.deps.taskCapture()
    protected val scheduler get() = rn.deps.reminderScheduler()
    protected val settings get() = rn.deps.settings()
    protected val zone: ZoneId = ZoneId.systemDefault()
    protected fun day(offset: Long) = LocalDate.now().plusDays(offset).atStartOfDay(zone).toInstant().toEpochMilli()

    private fun empty() = runBlocking {
        voice.discard()
        tasks.all().forEach { scheduler.cancel(it.id) }
        val b = tasks.board()
        tasks.commit(b, TaskBoard(projects = b.projects.filter { it.id == Project.INBOX }, prefs = b.prefs))
        rn.deps.notes().let { n -> n.all().forEach { n.deletePermanently(it.id) } }
        capture.go(TaskView.All); capture.clear(); capture.commentFor = null
        settings.taskPrefs = TaskPrefs()
    }

    private lateinit var microphone: () -> app.talkto.speech.PcmSource
    /** One sentence and then quiet for the rest of the recording: however slowly the test taps Stop, the words are said once. */
    @Before fun quiet() { microphone = voice.sourceFactory; voice.sourceFactory = { app.talkto.speech.DemoSource(speechMs = 1200, pauseMs = 600_000) }; empty(); settings.reminderPermissionAsked = true; TasksModule.missingForTests = null }

    @After fun putBack() {
        Thread.sleep(300); voice.show(VoiceState.Idle, pending = 0)
        empty()
        voice.sourceFactory = microphone
        SpeechModule.demoScript.apply { clear(); addAll(FakeSpeechEngine.DEMO_SCRIPT) }
        settings.reminderPermissionAsked = false; TasksModule.missingForTests = null
    }

    protected fun board(): TaskBoard = runBlocking { tasks.board() }
    protected fun every() = runBlocking { tasks.all() }
    protected fun open() = runBlocking { tasks.open() }
    protected fun named(title: String) = every().firstOrNull { it.title == title }
    protected fun seed(title: String, build: Task.() -> Task = { this }) = runBlocking { tasks.upsert(Task(title = title).build()) }
    /** A project "Work" with sections "Todo" and "Doing", one task due today and one two days late inside it. */
    protected fun workBoard() = runBlocking {
        val b = tasks.board()
        tasks.commit(b, b.copy(
            projects = b.projects + Project(-2, "Work"), sections = listOf(Section(-1, -2, "Todo"), Section(-2, -2, "Doing", 1)),
            tasks = listOf(Task(-1, "Call mom", dueAt = day(0), createdAt = 1, sort = 1), Task(-2, "Send report", dueAt = day(-2), createdAt = 2, sort = 2, projectId = -2, sectionId = -1)),
        ))
    }

    protected fun until(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!ok()) {
            if (System.currentTimeMillis() > end) { rn.device.takeScreenshot(java.io.File(rn.app.getExternalFilesDir(null), "missing-wait.png")); throw AssertionError("never: $what; tasks ${every().map { it.title to it.done }}; voice ${voice.state.value}") }
            Thread.sleep(100)
        }
    }
    protected fun exists(id: String) = rn.device.hasObject(By.res(id))
    protected fun page(extra: Intent.() -> Unit = {}) {
        rn.open(Intent(rn.app, MainActivity::class.java).apply(extra))
        if (!exists("tasks-screen")) { Thread.sleep(500); rn.tap("open-tasks") }
        rn.see("tasks-screen", 20_000); Thread.sleep(600)
    }
    /** Speaks [said] on the page that is already open. */
    protected fun speak(said: String) {
        SpeechModule.demoScript.apply { clear(); add(said) }
        rn.tap("tasks-mic")
        rn.see("tasks-live-panel")
        until("a settled sentence") { voice.live.value.segments.isNotEmpty() }
        rn.tap("tasks-stop")
    }
    /** Right of the row's check box, so the swipe does not start on it, and clear of the Back gesture at the edges. */
    protected fun swipe(id: Long, right: Boolean, far: Boolean = true) {
        val y = rn.see("task-$id").visibleCenter.y
        val w = rn.device.displayWidth
        val (from, to) = if (right) 0.2 to 0.8 else if (far) 0.9 to 0.1 else 0.9 to 0.6
        rn.device.swipe((w * from).toInt(), y, (w * to).toInt(), y, 30)
    }
    protected fun write(id: String, words: String) { rn.scrollTo(id).text = words; Thread.sleep(200) }
    /** A field or a button of the sheet, brought up if it is below the fold. */
    protected fun inSheet(id: String) { rn.scrollTo(id); Thread.sleep(300); rn.tap(id); Thread.sleep(200) }
    protected fun sheet(id: Long) { rn.tap("task-open-$id"); rn.see("task-edit-sheet"); Thread.sleep(700) }
}

/** Every case of the old TasksScreenTest, on the new page. */
@RunWith(AndroidJUnit4::class)
class TasksRnTest : TasksBase() {
    @Test fun speaking_makes_two_tasks_and_only_the_one_that_asked_for_a_reminder_has_a_bell() {
        page()
        speak("buy milk tomorrow and remind me to call mom at 6 pm")
        rn.see("tasks-review"); rn.text("Added 2 tasks")
        val t = open()
        assertEquals(listOf("Buy milk", "Call mom"), t.map { it.title }.sorted())
        val milk = t.single { it.title == "Buy milk" }; val mom = t.single { it.title == "Call mom" }
        assertNull("a date alone is not a reminder", milk.remindAt)
        assertNotNull("'remind me' makes one", mom.remindAt)
        rn.see("task-${milk.id}"); rn.see("task-bell-${mom.id}")
        assertTrue(!exists("task-bell-${milk.id}"))
        assertEquals("the words were saved for the history, and no note was made", 0, runBlocking { rn.deps.notes().query(NoteFilter()).size })
        assertEquals("tasks", runBlocking { rn.deps.dictations().search(null) }.first().origin)
        assertTrue("the recording never took the app to the live page", !exists("live-page"))
    }

    @Test fun an_empty_page_offers_sentences_and_a_tapped_one_becomes_a_task() {
        page()
        rn.see("tasks-empty"); rn.text("Remind me to call the clinic").click()
        until("the sentence is in the field") { rn.see("task-new-field").text == "Remind me to call the clinic tomorrow at 10" }
        rn.tap("task-new-add")
        until("a task") { open().isNotEmpty() }
        val t = open().single()
        assertEquals("Call the clinic", t.title); assertNotNull(t.remindAt)
        rn.gone("tasks-empty")
    }

    @Test fun a_time_said_the_way_an_engine_writes_it_is_not_lost() {
        page()
        speak("Call the dentist at 5 p.m. tomorrow.")
        rn.see("tasks-review")
        val t = open().single()
        assertEquals("Call the dentist", t.title)
        assertEquals(LocalDate.now().plusDays(1).atTime(17, 0).atZone(zone).toInstant().toEpochMilli(), t.dueAt); assertTrue(t.dueHasTime)
    }

    @Test fun saying_mark_it_done_finishes_that_task_and_makes_no_new_one_and_undo_reopens_it() {
        val milk = seed("Buy milk")
        page()
        speak("mark buy milk done")
        rn.see("tasks-review")
        until("done") { every().single().done }
        rn.tap("tasks-undo")
        until("open again") { !every().single().done }
        assertEquals(milk.id, every().single().id)
    }

    @Test fun saying_move_it_to_friday_changes_the_day_and_keeps_one_task() {
        seed("Call the dentist") { copy(dueAt = day(1)) }
        page()
        speak("move dentist to friday")
        rn.see("tasks-review")
        assertEquals(java.time.DayOfWeek.FRIDAY, java.time.Instant.ofEpochMilli(every().single().dueAt!!).atZone(zone).dayOfWeek)
    }

    @Test fun two_tasks_that_fit_are_asked_about_never_guessed_and_nothing_new_is_made() {
        val mom = seed("Call mom"); seed("Call dad")
        page()
        speak("mark call done")
        rn.see("tasks-which")
        assertEquals(2, every().size); assertTrue(every().none { it.done })
        rn.tap("tasks-which-${mom.id}")
        until("mom is done") { every().single { it.id == mom.id }.done }
        assertEquals(2, every().size)
    }

    @Test fun an_edit_that_names_no_task_asks_instead_of_adding() {
        seed("Buy milk")
        page()
        speak("delete the gym")
        rn.see("tasks-which")
        assertEquals(1, every().size)
        rn.tap("tasks-which-dismiss"); rn.gone("tasks-which")
    }

    @Test fun undo_on_the_strip_takes_the_new_tasks_back() {
        page()
        speak("water the plants and call the bank")
        rn.see("tasks-review")
        assertEquals(2, open().size)
        rn.tap("tasks-undo")
        until("gone") { open().isEmpty() }
        rn.gone("tasks-review")
    }

    @Test fun nothing_to_do_in_the_words_adds_nothing_and_says_so() {
        page()
        speak("okay please")
        rn.see("tasks-review"); rn.text("No task in that. Nothing was added.")
        assertTrue(open().isEmpty())
    }

    @Test fun a_typed_task_reads_its_date() {
        page()
        rn.tap("task-new-field"); rn.type("renew the passport tomorrow")
        rn.tap("task-new-add")
        until("a task") { open().isNotEmpty() }
        val t = open().single()
        assertEquals("Renew the passport", t.title); assertEquals(day(1), t.dueAt)
        assertTrue("a date alone is not a time", !t.dueHasTime)
        rn.see("task-${t.id}"); rn.see("tasks-section-upcoming")
    }

    @Test fun checking_a_task_moves_it_to_done_and_the_check_can_be_undone_from_done() {
        val t = seed("Pay rent")
        page()
        rn.tap("task-check-${t.id}")
        until("done") { open().isEmpty() }
        rn.gone("task-${t.id}")
        rn.tap("tasks-section-done")
        rn.tap("task-check-${t.id}")
        until("open again") { open().size == 1 }
    }

    @Test fun ticking_twice_fast_is_one_change() {
        val t = seed("Water the plants") { copy(dueAt = day(0), repeat = "daily") }
        page()
        val check = rn.see("task-check-${t.id}").visibleCenter
        rn.device.click(check.x, check.y); rn.device.click(check.x, check.y)
        Thread.sleep(1_500)
        assertEquals("the second tap took the first back", day(0), every().single().dueAt)
        rn.tap("task-check-${t.id}")
        until("moved on once") { every().single().dueAt == day(1) }
        Thread.sleep(1_000)
        assertEquals(day(1), every().single().dueAt)
    }

    @Test fun a_swipe_right_just_after_a_tick_is_one_change() {
        val t = seed("Water the plants") { copy(dueAt = day(0), repeat = "daily") }
        page()
        val check = rn.see("task-check-${t.id}").visibleCenter
        val w = rn.device.displayWidth
        rn.device.click(check.x, check.y)
        rn.device.swipe((w * 0.2).toInt(), check.y, (w * 0.8).toInt(), check.y, 10)
        until("moved on") { every().single().dueAt != day(0) }
        Thread.sleep(1_500)
        assertEquals("one tick, however it was given", day(1), every().single().dueAt)
    }

    @Test fun swiping_right_finishes_and_undo_brings_it_back() {
        val t = seed("Pay rent")
        page()
        swipe(t.id, right = true)
        until("done") { open().isEmpty() }
        rn.tap("tasks-undo")
        until("open again") { open().size == 1 }
        Thread.sleep(1_500)
        assertTrue("a quick Undo must not let the swipe finish it again", !open().single().done)
    }

    @Test fun swiping_far_left_deletes_and_undo_brings_it_back_with_its_alarm() {
        val at = System.currentTimeMillis() + 3_600_000
        val t = seed("Call mom") { copy(dueAt = at, dueHasTime = true, remindAt = at) }
        page()
        swipe(t.id, right = false)
        until("deleted") { open().isEmpty() }
        rn.tap("tasks-undo")
        until("back") { open().size == 1 }
        val back = open().single()
        assertEquals("Call mom", back.title); assertNotNull(back.remindAt)
        until("the alarm is set", 5_000) { scheduler.isSet(back.id) }
    }

    @Test fun swiping_left_a_little_asks_when_and_the_day_changes() {
        val t = seed("Pay rent")
        page()
        swipe(t.id, right = false, far = false)
        rn.tap("when-tomorrow")
        until("tomorrow") { open().single().dueAt == day(1) }
        rn.tap("tasks-undo")
        until("no date again") { open().single().dueAt == null }
    }

    @Test fun the_edit_sheet_changes_everything_and_the_alarm_follows() {
        val t = seed("Call mom")
        page()
        sheet(t.id)
        write("task-edit-title", "Call mom today")
        write("task-edit-detail", "her new number")
        inSheet("task-edit-step-add")
        write("task-edit-step-0", "find the number")
        inSheet("task-due-tomorrow"); inSheet("task-time-nine"); inSheet("task-edit-reminder"); inSheet("task-repeat-weekly"); inSheet("task-priority-2")
        rn.tap("task-edit-save")
        until("saved with its sub-task") { open().any { it.parentId != null } && open().single { it.parentId == null }.title == "Call mom today" }
        val s = open().single { it.parentId == null }
        assertEquals("her new number", s.detail); assertEquals(listOf("find the number"), every().filter { it.parentId == s.id }.map { it.title })
        assertTrue(s.dueHasTime); assertEquals("weekly", s.repeat); assertEquals(2, s.priority)
        assertEquals(LocalDate.now().plusDays(1).atTime(9, 0).atZone(zone).toInstant().toEpochMilli(), s.dueAt)
        assertEquals("a timed task alerts at its time", s.dueAt, s.remindAt)
        rn.see("task-bell-${s.id}"); rn.see("task-repeat-${s.id}")
        until("the alarm is set", 5_000) { scheduler.isSet(s.id) }
    }

    @Test fun removing_the_date_removes_the_reminder_and_the_alarm() {
        val at = System.currentTimeMillis() + 3_600_000
        val t = seed("Call mom") { copy(dueAt = at, dueHasTime = true, remindAt = at) }
        scheduler.schedule(t)
        assertTrue(scheduler.isSet(t.id))
        page()
        sheet(t.id)
        inSheet("task-due-none")
        rn.tap("task-edit-save")
        until("no date") { open().single().dueAt == null }
        assertNull(open().single().remindAt)
        until("no alarm", 5_000) { !scheduler.isSet(t.id) }
        rn.see("tasks-section-someday")
    }

    @Test fun the_page_groups_by_the_clock_and_counts() {
        val day = 24 * 3_600_000L
        seed("Old") { copy(dueAt = System.currentTimeMillis() - 2 * day) }
        seed("Soon") { copy(dueAt = System.currentTimeMillis() + 60_000, dueHasTime = true) }
        seed("Later") { copy(dueAt = System.currentTimeMillis() + 3 * day) }
        seed("Maybe")
        page()
        listOf("overdue", "today", "upcoming", "someday").forEach { rn.scrollTo("tasks-section-$it") }
        page()
        rn.text("4 open · 1 overdue")
    }

    @Test fun a_tapped_reminder_notification_opens_that_task_s_sheet_once() {
        val t = seed("Call mom")
        // not rn.open: the reminder goes past Home, so Home may never be seen
        rn.app.startActivity(Intent(rn.app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK).putExtra(app.talkto.tasks.ReminderReceiver.EXTRA_ID, t.id))
        rn.see("task-edit-sheet", 20_000)
        Thread.sleep(700)
        rn.device.pressBack(); rn.gone("task-edit-sheet")
        Thread.sleep(800); rn.see("tasks-screen")   // that Back closed the sheet, not the page under it
        seed("Another one"); Thread.sleep(1_000)
        assertTrue("it does not come back", !exists("task-edit-sheet"))
    }

    @Test fun the_first_reminder_explains_the_permissions_once_when_one_is_missing() {
        settings.reminderPermissionAsked = false
        TasksModule.missingForTests = true
        page()
        speak("call mom at 6 pm and remind me")
        rn.see("reminder-permission-sheet")
        rn.text("Reminders need two permissions"); rn.text("Alarms and reminders")
        Thread.sleep(700); rn.tap("perm-later")
        rn.gone("reminder-permission-sheet")
        assertTrue("it is not shown again", settings.reminderPermissionAsked)
    }
}
