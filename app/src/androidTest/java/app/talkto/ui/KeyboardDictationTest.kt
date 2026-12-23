package app.talkto.ui

import android.view.inputmethod.EditorInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.data.DictationRepository
import app.talkto.ime.KeyboardDictation
import app.talkto.ime.enterAction
import app.talkto.model.EngineException
import app.talkto.model.TranscriptionResult
import app.talkto.model.UnsupportedLanguageException
import app.talkto.speech.FakeSpeechEngine
import app.talkto.speech.SpeechEngine
import app.talkto.voice.Failure
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 0.7 P1 bug H: the keyboard hears the pinned model once, keeps the audio, and says what really failed. */
@RunWith(AndroidJUnit4::class)
class KeyboardDictationTest {
    private val fx = HomeFixture()
    private val dict = DictationRepository(fx.db)
    private fun tone(seconds: Double = 1.0): ByteArray {
        val n = (seconds * 16000).toInt(); val b = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until n) b.putShort((8000 * Math.sin(i / 20.0)).toInt().toShort()); return b.array()
    }
    private class Spy(val inner: SpeechEngine = FakeSpeechEngine(pauseMs = 1)) : SpeechEngine {
        val models = mutableListOf<String>()
        override suspend fun transcribe(pcm: FloatArray, modelId: String, language: String?, partial: Boolean): TranscriptionResult { models += modelId; return inner.transcribe(pcm, modelId, language, partial) }
        override fun unload() = Unit
    }

    @Test fun it_uses_the_given_model_once_and_saves_the_text_with_its_audio() = runBlocking {
        val spy = Spy()
        val r = KeyboardDictation(spy, dict, fx.files).run(tone(), "dolphin-small", "en", hidden = false, target = null)
        assertTrue("$r", r is KeyboardDictation.Result.Typed)
        assertEquals(listOf("dolphin-small"), spy.models)
        val row = dict.search(null).single()
        assertEquals("keyboard", row.origin); assertEquals("dolphin-small", row.model)
        assertTrue(fx.files.file(row.audioPath!!).length() > 44)
    }

    @Test fun a_password_or_no_history_field_keeps_nothing() = runBlocking {
        val r = KeyboardDictation(Spy(), dict, fx.files) { _, _, _ -> "never" }.run(tone(), "m", "en", hidden = true, target = null)
        assertEquals("Please remind me to send the report to Sarah.", (r as KeyboardDictation.Result.Typed).text)   // no tidy for a hidden field
        assertEquals(0, dict.search(null).size)
    }

    @Test fun an_engine_failure_is_an_engine_error_and_the_recording_is_kept_in_history() = runBlocking {
        val broken = object : SpeechEngine { override suspend fun transcribe(pcm: FloatArray, modelId: String, language: String?, partial: Boolean): TranscriptionResult = throw EngineException("boom"); override fun unload() = Unit }
        val r = KeyboardDictation(broken, dict, fx.files).run(tone(), "m", "en", hidden = false, target = null)
        assertEquals(KeyboardDictation.Result.Failed(Failure.Engine), r)
        val row = dict.search(null).single()
        assertEquals("failed", row.status); assertNotNull(row.audioPath); assertEquals("boom", row.error)
    }

    @Test fun a_model_that_cannot_hear_the_language_is_a_language_error() = runBlocking {
        val refuses = object : SpeechEngine { override suspend fun transcribe(pcm: FloatArray, modelId: String, language: String?, partial: Boolean): TranscriptionResult = throw UnsupportedLanguageException(modelId, "bn"); override fun unload() = Unit }
        assertEquals(KeyboardDictation.Result.Failed(Failure.Language), KeyboardDictation(refuses, dict, fx.files).run(tone(), "kitten-asr-small-enhanced", "bn", false, null))
        assertEquals(KeyboardDictation.Result.Failed(Failure.Language), KeyboardDictation(Spy(), dict, fx.files).run(tone(), "", "bn", false, null))   // no model speaks it
    }

    @Test fun short_and_silent_clips_are_reported_and_not_kept() = runBlocking {
        assertEquals(KeyboardDictation.Result.Failed(Failure.TooShort), KeyboardDictation(Spy(), dict, fx.files).run(tone(0.1), "m", "en", false, null))
        assertEquals(KeyboardDictation.Result.Failed(Failure.Silent), KeyboardDictation(Spy(), dict, fx.files).run(ByteArray(32000), "m", "en", false, null))
        assertNull(dict.search(null).firstOrNull())
    }

    @Test fun enter_is_a_new_line_where_the_field_says_so() {
        assertEquals("a search field", EditorInfo.IME_ACTION_SEARCH, enterAction(EditorInfo.IME_ACTION_SEARCH))
        assertNull("a chat: Send has its own button", enterAction(EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION))
        assertNull(enterAction(EditorInfo.IME_ACTION_NONE)); assertNull(enterAction(EditorInfo.IME_ACTION_UNSPECIFIED))
    }

    /** What a backup brings back: the words, and the name of a recording that is not on this phone. */
    @Test fun a_dictation_whose_recording_is_gone_still_becomes_a_note() = runBlocking {
        val id = dict.insert(app.talkto.model.DictationRecord(0, java.time.Instant.now(), 1000, "hello there", "hello there", emptyList(), "m", "audio/gone.wav", 0, "ok", null, null, "bubble"))
        val note = fx.repo.get(fx.controller.saveAsNote(id)!!)!!
        assertEquals("hello there", note.body); assertNull(note.audioPath)
        assertTrue(fx.controller.retryWith("audio/gone.wav", "m") is app.talkto.voice.VoiceState.Failed)
        assertTrue("not stuck on Transcribing", fx.controller.state.value is app.talkto.voice.VoiceState.Failed)
    }
}
