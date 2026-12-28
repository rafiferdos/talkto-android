package app.talkto.rn

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import app.talkto.LaunchRequest
import app.talkto.MainActivity
import app.talkto.model.NoteFilter
import app.talkto.voice.VoiceState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What both recording-page test classes need: the demo voice on the real window. It empties the app's notes: emulator only. */
abstract class LiveBase {
    @get:Rule val rn = RnRule()
    protected val voice get() = rn.deps.voice()

    @Before fun noLeftovers() = runBlocking { rn.deps.notes().let { n -> n.all().forEach { n.deletePermanently(it.id) } } }

    @After fun tearDown() = runBlocking {
        voice.discard(); Thread.sleep(500); voice.show(VoiceState.Idle, pending = 0)   // a state a test made up is not ended by discard
        rn.deps.notes().let { n -> n.all().forEach { n.deletePermanently(it.id) } }
    }

    protected fun notes() = runBlocking { rn.deps.notes().query(NoteFilter()) }
    protected fun waitFor(what: String, ms: Long = 20_000, ok: () -> Boolean) { val end = System.currentTimeMillis() + ms; while (!ok()) { check(System.currentTimeMillis() < end) { rn.device.takeScreenshot(java.io.File(rn.app.getExternalFilesDir(null), "missing-wait.png")); "never: $what; state ${voice.state.value}, live ${voice.live.value}" }; Thread.sleep(100) } }
    /** The page comes by itself when a recording begins. */
    protected fun record() { rn.open(); voice.requestStart(null); rn.see("live-page", 20_000) }
    protected fun words() { waitFor("a settled sentence") { voice.live.value.segments.isNotEmpty() } }
    protected fun paused() { rn.tap("live-pause"); rn.text("Paused"); waitFor("all sentences heard") { voice.pendingCount.value == 0 } }
}

/** The React Native recording page. */
@RunWith(AndroidJUnit4::class)
class LiveRnTest : LiveBase() {
    @Test fun an_empty_page_invites_you_to_speak() {
        rn.open(); voice.show(VoiceState.Recording(0))
        rn.see("live-page"); rn.text("Start speaking")
        assertTrue("the pencil exists only while paused", rn.device.findObject(By.res("live-edit")) == null)
    }

    @Test fun the_words_show_and_done_saves_the_note_and_opens_it() {
        record(); words(); rn.see("tone-paragraph")
        rn.tap("live-done")
        rn.see("editor-title", 30_000)
        assertEquals("one note", 1, notes().size)
        rn.leave(); rn.see("home"); rn.gone("live-page")   // the note stands on Home, not in its place
    }

    @Test fun pause_stops_and_resumes() {
        record(); words(); paused()
        assertTrue((voice.state.value as VoiceState.Recording).paused)
        rn.tap("live-pause"); rn.text("Listening")
        assertFalse((voice.state.value as VoiceState.Recording).paused)
    }

    @Test fun nothing_can_be_pressed_while_transcribing() {
        rn.open(); voice.show(VoiceState.Recording(3)); rn.see("live-page")
        voice.show(VoiceState.Transcribing)
        rn.text("Transcribing")
        for (id in listOf("live-done", "live-pause", "live-discard")) assertFalse(id, rn.see(id).isEnabled)
    }

    @Test fun discard_asks_and_keeps_nothing() {
        record(); words()
        rn.tap("live-discard"); rn.see("live-discard-confirm")
        assertTrue("asks first", voice.state.value is VoiceState.Recording)
        rn.tap("live-discard-confirm")
        rn.see("home"); rn.gone("live-page")
        assertEquals(VoiceState.Idle, voice.state.value)
        assertEquals(0, notes().size)
    }

    @Test fun minimised_it_goes_on_and_the_card_leads_back() {
        record()
        rn.tap("live-minimize"); rn.see("home"); rn.gone("live-page")
        assertTrue(voice.state.value is VoiceState.Recording)
        rn.tap("voice-card"); rn.see("live-page")
    }

    @Test fun a_recording_started_by_the_tile_shows_here() {
        rn.open()
        rn.app.startActivity(Intent(rn.app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK).setAction(LaunchRequest.ACTION_START_VOICE).putExtra(LaunchRequest.EXTRA_TOKEN, LaunchRequest.token(rn.app)))
        rn.see("live-page", 30_000)
    }

    @Test fun while_sentences_are_pending_the_pencil_waits() {
        rn.open(); voice.show(VoiceState.Recording(3, paused = true), pending = 1)
        rn.see("live-pending")
        assertTrue(rn.device.findObject(By.res("live-edit")) == null)
    }

    @Test fun the_field_holds_the_text_so_far_and_done_goes_back_to_the_paused_page() {
        record(); words(); paused()
        val before = voice.live.value.noteText()
        rn.tap("live-edit"); rn.text("Editing")
        assertEquals(before, rn.see("live-edit-field").text)
        rn.type("plus")
        waitFor("the typing reaches the controller", 5_000) { voice.live.value.head?.text?.endsWith("plus") == true }
        rn.tap("live-edit-done"); rn.gone("live-edit-field"); rn.text("Paused")
        assertTrue((voice.state.value as VoiceState.Recording).paused)
        rn.see("live-edit")
    }

    /** The whole path: record, pause, edit, resume, finish; the note is the edit plus the new words. */
    @Test fun a_recording_edited_in_the_middle_ends_as_the_edit_plus_the_new_words() {
        record(); words(); paused()
        rn.tap("live-edit"); rn.see("live-edit-field").text = "What I really meant."
        waitFor("the edit", 5_000) { voice.live.value.head?.text == "What I really meant." }
        rn.tap("live-resume")
        waitFor("new words after the edit") { voice.live.value.later.isNotEmpty() }
        rn.tap("live-done")
        rn.see("editor-title", 30_000)
        val body = notes().single().body
        assertTrue(body, body.startsWith("What I really meant. "))
        assertNotNull(body)
    }
}
