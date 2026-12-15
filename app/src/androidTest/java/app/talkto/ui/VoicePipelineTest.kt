package app.talkto.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.data.DictationRepository
import app.talkto.model.NoteFilter
import app.talkto.model.Wav
import app.talkto.speech.FakeSpeechEngine
import app.talkto.speech.ModelStore
import app.talkto.voice.Failure
import app.talkto.voice.VoiceController
import app.talkto.voice.VoiceState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(AndroidJUnit4::class)
class VoicePipelineTest {
    private val fx = HomeFixture()
    private val dict = DictationRepository(fx.db)
    private val controller = VoiceController(fx.context, fx.repo, dict, fx.files, FakeSpeechEngine(), ModelStore(fx.context))

    private fun tone(seconds: Double, amp: Int): ByteArray {
        val n = (seconds * 16000).toInt(); val b = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until n) b.putShort((amp * Math.sin(i / 20.0)).toInt().toShort()); return b.array()
    }

    @Test fun a_recording_becomes_a_voice_note_with_audio_text_and_tone() = runBlocking {
        val s = controller.process(tone(2.0, 8000))
        assertTrue("$s", s is VoiceState.Done)
        val note = fx.repo.get((s as VoiceState.Done).noteId)!!
        assertTrue(note.body.startsWith("Please remind me")); assertNotNull(note.audioPath); assertNotNull(note.enrichText)
        assertTrue(fx.files.resolve(note.audioPath!!).length() > 44)
        assertEquals(note.sourceDictationId, dict.search(null).single().id)
        assertEquals(2000L, dict.search(null).single().durationMs)
    }

    @Test fun the_word_list_is_applied_to_the_text() = runBlocking {
        dict.addWord("sarah", "Sara H.")
        val s = controller.process(tone(1.0, 8000)) as VoiceState.Done
        assertTrue(fx.repo.get(s.noteId)!!.body.contains("Sara H."))
    }

    @Test fun too_short_and_silent_recordings_are_not_kept() = runBlocking {
        assertEquals(VoiceState.Failed(Failure.TooShort), controller.process(tone(0.2, 8000)))
        assertEquals(VoiceState.Failed(Failure.Silent), controller.process(tone(1.0, 20)))
        assertEquals(0, fx.repo.query(NoteFilter()).size); assertEquals(0, dict.search(null).size)
    }
}
