package app.talkto.ui

import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Intent
import app.talkto.data.TaskRepository
import app.talkto.model.Task
import app.talkto.tasks.ReminderReceiver
import app.talkto.tasks.ReminderScheduler
import app.talkto.ui.settings.SettingsRepository
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotEquals
import app.talkto.model.RichHtml
import app.talkto.model.ToneAnchor
import app.talkto.refine.Refinement
import app.talkto.ui.editor.EditorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 0.7 P12, docs/flow.md: the one path that had no instrumented test: Refine applied to a voice note keeps its tone, and Undo puts everything back. */
@RunWith(AndroidJUnit4::class)
class FlowAuditTest {
    private val fx = HomeFixture()
    @After fun tearDown() = fx.close()

    private val taskRepo = TaskRepository(fx.db)
    private val scheduler = ReminderScheduler(fx.context, taskRepo)
    private val hour = 3_600_000L
    private fun daily(dueAt: Long, remindAt: Long) = runBlocking { taskRepo.upsert(Task(title = "Take pills", dueAt = dueAt, dueHasTime = true, remindAt = remindAt, repeat = "daily")) }

    @org.junit.Test fun a_missed_repeating_reminder_moves_to_its_next_time_after_a_restart_instead_of_ending_the_series() {
        val now = System.currentTimeMillis()
        val t = daily(now - 2 * hour, now - 2 * hour)       // the phone was off when it should have rung
        runBlocking { scheduler.rescheduleAll() }
        val after = runBlocking { taskRepo.get(t.id) }!!
        assertTrue("due moved past now", after.dueAt!! > now)
        assertEquals(after.dueAt, after.remindAt)
        assertTrue("an alarm is set again", scheduler.isSet(t.id))
        scheduler.cancel(t.id)
    }

    @org.junit.Test fun snoozing_a_repeating_reminder_keeps_its_series_and_the_snoozed_ring_puts_the_next_alarm_back() {
        val now = System.currentTimeMillis()
        val next = now + 20 * hour
        val t = daily(next, next)                            // it has already rung: the saved time is the next occurrence
        val r = ReminderReceiver().also { it.tasks = taskRepo; it.scheduler = scheduler; it.settings = SettingsRepository(fx.context) }
        runBlocking { r.handle(fx.context, Intent(ReminderReceiver.ACTION_SNOOZE).putExtra(ReminderReceiver.EXTRA_MINUTES, 10), t.id) }
        val snoozed = runBlocking { taskRepo.get(t.id) }!!
        assertEquals("a snooze never rewrites a repeating task", next, snoozed.remindAt); assertEquals(next, snoozed.dueAt)
        assertTrue(scheduler.isSet(t.id))
        // the snoozed ring: the notification shows and the series is not moved a second time
        runBlocking { r.handle(fx.context, Intent(ReminderReceiver.ACTION_FIRE), t.id) }
        val rang = runBlocking { taskRepo.get(t.id) }!!
        assertEquals(next, rang.dueAt); assertEquals(next, rang.remindAt)
        assertTrue("the next occurrence has its alarm back", scheduler.isSet(t.id))
        (fx.context.getSystemService(android.app.NotificationManager::class.java)).cancel(t.id.toInt())
        scheduler.cancel(t.id)
    }

    private val said = "I am so angry about this thing now"
    private val tagged = "[Angry]I am so angry about this thing now[/Angry]"

    private fun open(id: Long): EditorViewModel {
        val v = EditorViewModel(fx.repo, fx.files, fx.context, SavedStateHandle(mapOf("id" to id, "kind" to "Text", "label" to "")), fx.controller)
        val end = System.currentTimeMillis() + 5_000
        while (!v.state.value.loaded && System.currentTimeMillis() < end) Thread.sleep(20)
        assertTrue(v.state.value.loaded)
        return v
    }

    @Test fun refine_keeps_the_tone_and_formatting_is_reset_in_both_columns_and_undo_restores_both() {
        val n = fx.note("V", said) { copy(audioPath = "audio/x.wav", enrichText = tagged, tone = "Angry", model = "kitten-asr-small-enhanced", bodyHtml = "<p><b>I am</b> so angry about this thing now</p>") }
        val v = open(n.id)

        val polished = "I am very angry about this."
        v.applyRefinement(Refinement(text = polished))
        runBlocking { v.flush() }
        val after = runBlocking(Dispatchers.IO) { fx.repo.get(n.id) }!!
        assertEquals(polished, after.body)
        assertEquals(RichHtml.ofPlain(polished), after.bodyHtml)         // body and body_html change together, never one alone
        assertEquals(tagged, after.enrichText)                            // Refine never touches the tone tags
        assertEquals("Angry", after.tone)
        assertTrue("the lens finds the tone again on the new words", ToneAnchor.anchor(after.enrichText, after.body).any { it.tone == "Angry" })
        assertFalse("tone never enters body_html", after.bodyHtml!!.contains("Angry"))

        v.applyRefinement(Refinement(undo = true))
        runBlocking { v.flush() }
        val undone = runBlocking(Dispatchers.IO) { fx.repo.get(n.id) }!!
        assertEquals(said, undone.body)
        assertEquals("<p><b>I am</b> so angry about this thing now</p>", undone.bodyHtml)
        assertEquals(tagged, undone.enrichText)
    }
}
