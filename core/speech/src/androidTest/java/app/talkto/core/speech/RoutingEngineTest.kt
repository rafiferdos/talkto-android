package app.talkto.core.speech

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.model.TranscriptionResult
import app.talkto.model.UnsupportedLanguageException
import app.talkto.speech.RoutingSpeechEngine
import app.talkto.speech.SpeechEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

private class Spy : SpeechEngine {
    var calls = 0; var unloads = 0; var lastLanguage: String? = null
    override suspend fun transcribe(pcm: FloatArray, modelId: String, language: String?, partial: Boolean): TranscriptionResult {
        calls++; lastLanguage = language
        return TranscriptionResult("hi", "hi", null, emptyList(), 1.0)
    }
    override fun unload() { unloads++ }
}

@RunWith(AndroidJUnit4::class)
class RoutingEngineTest {
    private val kitten = Spy(); private val sherpa = Spy()
    private val engine = RoutingSpeechEngine(kitten, sherpa)
    private val pcm = FloatArray(1600)

    @Test fun kitten_is_never_asked_to_hear_bangla_as_english() = runBlocking {   // 0.7 P1 bug I
        try { engine.transcribe(pcm, "kitten-asr-small-enhanced", "bn"); fail("should refuse") } catch (e: UnsupportedLanguageException) { assertEquals("bn", e.language) }
        assertEquals(0, kitten.calls)
        engine.transcribe(pcm, "dolphin-small", "bn")
        assertEquals("bn", sherpa.lastLanguage)
    }

    @Test fun switching_from_one_runner_to_the_other_unloads_the_one_left_behind() = runBlocking {   // bug K
        engine.transcribe(pcm, "kitten-asr-small-enhanced", "en")
        engine.transcribe(pcm, "kitten-asr-tiny", "en")
        assertEquals(0, kitten.unloads + sherpa.unloads)     // same runner: nothing to drop
        engine.transcribe(pcm, "parakeet-v3", "en")
        assertEquals(1, kitten.unloads); assertEquals(0, sherpa.unloads)
        engine.transcribe(pcm, "kitten-asr-small-enhanced", "en")
        assertEquals(1, sherpa.unloads)
    }
}
