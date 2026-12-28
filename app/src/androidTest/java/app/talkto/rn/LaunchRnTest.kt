package app.talkto.rn

import android.content.Intent
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.LaunchRequest
import app.talkto.MainActivity
import app.talkto.model.Note
import app.talkto.model.Task
import app.talkto.tasks.ReminderReceiver
import app.talkto.voice.VoiceState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The ways in from outside: tile, share, reminder, meeting notification. */
@RunWith(AndroidJUnit4::class)
class LaunchRnTest {
    @get:Rule val rn = RnRule()
    private val app get() = rn.app

    @After fun quiet() { if (recording()) rn.deps.voice().discard() }

    private fun recording() = rn.deps.voice().state.value is VoiceState.Recording
    private fun ask(block: Intent.() -> Unit) = Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK).apply(block)
    private fun tile(token: String) = ask { action = LaunchRequest.ACTION_START_VOICE; putExtra(LaunchRequest.EXTRA_TOKEN, token) }

    /** The times a recording began within [ms], and whether JavaScript was still not there at the first. */
    private fun watch(ms: Long): Pair<Int, Boolean> {
        var began = 0; var before = false; var was = false
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) {
            val now = recording()
            if (now && !was && ++began == 1) before = !Launches.asked
            was = now; Thread.sleep(20)
        }
        return began to before
    }

    @Test fun a_tile_tap_records_once_before_javascript_is_ready() {
        val cold = !Launches.asked   // only the first window of a process can show the order; run this one alone to prove it
        app.startActivity(tile(LaunchRequest.token(app)))
        val (began, beforeJs) = watch(8_000)
        assertEquals("recordings begun", 1, began)
        if (cold) assertTrue("JavaScript was ready first", beforeJs)
    }

    @Test fun a_wrong_token_records_nothing() {
        app.startActivity(tile("not-the-token")); rn.see("home", 30_000)
        assertEquals(0, watch(3_000).first)
    }

    @Test fun a_reminder_opens_its_task() {
        val task = runBlocking { rn.deps.tasks().upsert(Task(title = "water the plants")) }
        try {
            app.startActivity(ask { putExtra(ReminderReceiver.EXTRA_ID, task.id) })
            // the sheet is its own window, where test ids are not resource ids: its own words show it is open
            rn.text("Add a sub-task", 30_000); rn.text("water the plants")
        } finally { runBlocking { rn.deps.tasks().delete(task.id) } }
    }

    @Test fun a_shared_note_opens() {
        val note = runBlocking { rn.deps.notes().upsert(Note.blank().copy(title = "Shared one", body = "words from outside")) }
        try {
            app.startActivity(ask { putExtra(LaunchRequest.EXTRA_NOTE_ID, note.id) })
            rn.see("editor-title", 30_000); rn.text("words from outside")
        } finally { runBlocking { rn.deps.notes().deletePermanently(note.id) } }
    }

    @Test fun a_meeting_notification_opens_the_list() {
        app.startActivity(ask { action = LaunchRequest.ACTION_MEETING; putExtra(LaunchRequest.EXTRA_MEETING_ID, 0L) })
        rn.see("meetings-screen", 30_000)
    }

    @Test fun a_restart_by_android_does_not_record_again() {
        ActivityScenario.launch<MainActivity>(tile(LaunchRequest.token(app))).use { s ->
            assertEquals(1, watch(5_000).first)
            rn.deps.voice().discard()
            watch(1_000)
            assertFalse(recording())
            s.recreate()
            assertEquals("the old tile tap recorded again", 0, watch(3_000).first)
        }
    }

    /** Android gives the old intent again when the app is opened from Recents after its window was closed. */
    @Test fun a_tile_tap_replayed_from_recents_records_nothing() {
        app.startActivity(tile(LaunchRequest.token(app)).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))
        rn.see("home", 30_000)
        assertEquals(0, watch(3_000).first)
    }

    /** The launcher activity is exported: a link from another app must not choose the page. */
    @Test fun a_link_from_outside_opens_nothing_but_home() {
        app.startActivity(ask { action = Intent.ACTION_VIEW; data = android.net.Uri.parse("talkto:///old?route=settings") })
        Thread.sleep(8_000)
        rn.see("home"); rn.gone("settings-search", 500)
    }
}
