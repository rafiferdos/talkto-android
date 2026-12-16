package app.talkto.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.cleanup.CleanupService
import app.talkto.cleanup.UnavailableLocalCleanup
import app.talkto.data.DictationRepository
import app.talkto.model.RefineAction
import app.talkto.model.Wav
import app.talkto.refine.Refiner
import app.talkto.speech.FakeSpeechEngine
import app.talkto.speech.ModelStore
import app.talkto.ui.settings.SettingsRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Refine: hear a saved recording again, write a title, and say plainly when no AI is set up. */
@RunWith(AndroidJUnit4::class)
class RefineTest {
    private val fx = HomeFixture()
    private val settings = SettingsRepository(fx.context)
    private val store = ModelStore(fx.context)
    private val refiner = Refiner(FakeSpeechEngine(script = listOf("[Angry]I am so angry about this[/Angry]"), pauseMs = 0), store, fx.files, DictationRepository(fx.db), CleanupService(settings, store, UnavailableLocalCleanup), settings, fx.context)

    @After fun reset() { settings.cleanupSource = "device"; settings.refineStyles = emptyList() }

    @Test fun a_saved_recording_is_heard_again_with_its_tone() = runBlocking {
        val path = fx.files.dictationAudioPath().also { fx.files.file(it).writeBytes(Wav.toWavBytes(ByteArray(Wav.BYTES_PER_SECOND * 2))) }
        val heard = refiner.hearAgain(path, "kitten-asr-small-enhanced").getOrThrow()
        assertEquals("I am so angry about this", heard.text)
        assertTrue(heard.enrich.contains("[Angry]"))
    }

    @Test fun a_missing_recording_is_a_failure_not_a_crash() = runBlocking {
        assertTrue(refiner.hearAgain("audio/none.wav", "kitten-asr-small-enhanced").isFailure)
    }

    @Test fun without_an_ai_the_title_is_the_first_words_and_cleanup_says_it_is_not_ready() = runBlocking {
        settings.cleanupSource = "device"
        assertFalse(refiner.cleanup.aiReady)
        assertEquals("Call the dentist about Tuesday", refiner.title("um so call the dentist about Tuesday. Then buy milk."))
        assertTrue(refiner.run(RefineAction.Polish, "hello there").error != null)
        assertTrue(refiner.custom("make it rhyme", "hello there").error != null)
    }
}
