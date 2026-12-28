package app.talkto.rn

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.model.NoteFilter
import app.talkto.voice.Failure
import app.talkto.voice.VoiceState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The card and the messages over the new pages, with the demo voice. It empties the app's notes: emulator only. */
@RunWith(AndroidJUnit4::class)
class VoiceRnTest {
    @get:Rule val rn = RnRule()
    private val voice get() = rn.deps.voice()

    @After fun tearDown() = runBlocking {
        voice.discard(); Thread.sleep(500); voice.acknowledge()
        rn.deps.notes().let { n -> n.all().forEach { n.deletePermanently(it.id) } }
    }

    @Test fun a_finished_recording_says_so_and_opens_the_note() {
        rn.open(); voice.requestStart(null)
        Thread.sleep(3_500); rn.device.pressBack()   // the live page came by itself; leaving it keeps recording
        rn.see("home"); rn.tap("voice-stop")
        rn.see("voice-message", 20_000); rn.text("Voice note saved")
        rn.tap("voice-action"); rn.see("editor-title")
        check(runBlocking { rn.deps.notes().query(NoteFilter()) }.size == 1) { "one note" }
    }

    @Test fun a_failed_one_offers_another_model_and_waits() {
        rn.open(); voice.show(VoiceState.Failed(Failure.Engine, "audio/none.wav", null, 0))
        rn.see("voice-message"); rn.text("Your recording is kept"); Thread.sleep(7_000)
        rn.text("Try another model"); rn.tap("voice-action"); rn.see("retry-list")
    }

    @Test fun without_a_model_it_leads_to_the_models_page() {
        rn.open(); voice.show(VoiceState.NoModel)
        rn.see("voice-message"); rn.tap("voice-action"); rn.text("Models"); rn.gone("voice-message")
    }

    @Test fun a_message_goes_away_by_itself() {
        rn.open(); voice.show(VoiceState.Failed(Failure.TooShort))
        rn.see("voice-message"); rn.gone("voice-message", 10_000)
    }
}
