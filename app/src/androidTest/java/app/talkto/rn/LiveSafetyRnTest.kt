package app.talkto.rn

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import app.talkto.MainActivity
import app.talkto.model.Note
import app.talkto.model.NoteKind
import app.talkto.voice.RecordingService
import app.talkto.voice.VoiceState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Nothing said or typed is lost, whatever closes the recording page. */
@RunWith(AndroidJUnit4::class)
class LiveSafetyRnTest : LiveBase() {
    private fun edit(words: String) {
        record(); words(); paused()
        rn.tap("live-edit"); rn.see("live-edit-field").text = words
        waitFor("the edit", 5_000) { voice.live.value.head?.text == words }
    }

    private fun body() = notes().filter { !it.pinned }.let { n -> check(n.size == 1) { "notes: " + n.map { "${it.id} [${it.title}] [${it.body}] ${it.audioPath}" } }; n[0].body }

    @Test fun an_edit_survives_home_and_back() {
        edit("Kept words.")
        rn.device.pressHome(); Thread.sleep(1_500)
        rn.app.startActivity(Intent(rn.app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        rn.see("live-page", 15_000)
        assertEquals("Kept words.", voice.live.value.head?.text)
        assertEquals("Kept words.", rn.see("live-edit-field").text)
        rn.tap("live-edit-done"); rn.tap("live-done"); rn.see("editor-title", 30_000)
        assertTrue(body(), body().startsWith("Kept words."))
    }

    @Test fun an_edit_survives_stop_from_the_notification() {
        edit("Kept words.")
        rn.app.startService(Intent(rn.app, RecordingService::class.java).setAction(RecordingService.ACTION_STOP))
        rn.see("editor-title", 30_000)
        assertTrue(body(), body().startsWith("Kept words."))
    }

    @Test fun back_during_the_flight_opens_the_note_once() {
        record(); words()
        rn.tap("live-done")
        waitFor("saved") { notes().isNotEmpty() }
        rn.device.pressBack()
        rn.see("editor-title", 30_000)
        rn.leave(); rn.see("home"); Thread.sleep(1_500); rn.gone("editor-title")   // one note page, not two
        assertEquals(1, notes().size)
    }

    @Test fun with_ten_pinned_notes_the_new_one_still_opens_from_its_card() {
        runBlocking { repeat(10) { rn.deps.notes().upsert(Note.blank(NoteKind.Text).copy(title = "Pinned $it", body = "stays on top\nof the list", pinned = true)) } }
        record(); words()
        rn.tap("live-done"); rn.see("editor-title", 30_000)
        val new = notes().single { !it.pinned }
        rn.leave(); rn.see("home"); rn.see("note-${new.id}")   // Home had scrolled to it, under the recording page
    }
}
