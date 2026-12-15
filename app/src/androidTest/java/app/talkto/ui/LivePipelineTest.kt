package app.talkto.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.data.DictationRepository
import app.talkto.model.EngineException
import app.talkto.model.NoteFilter
import app.talkto.model.TranscriptionResult
import app.talkto.speech.DemoSource
import app.talkto.speech.FakeSpeechEngine
import app.talkto.speech.ModelStore
import app.talkto.speech.SpeechEngine
import app.talkto.cleanup.CleanupService
import app.talkto.cleanup.LocalCleanup
import app.talkto.model.CleanupHardware
import app.talkto.model.CleanupModel
import app.talkto.model.CleanupModels
import app.talkto.speech.CleanupPacks
import app.talkto.ui.settings.SettingsRepository
import org.junit.After
import app.talkto.voice.VoiceController
import app.talkto.voice.VoiceState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The live recording path end to end with a pretend voice and the scripted fake engine: sentences appear while recording, one note is saved. */
@RunWith(AndroidJUnit4::class)
class LivePipelineTest {
    private val fx = HomeFixture()
    private val dict = DictationRepository(fx.db)
    private val script = listOf("[Angry]I am so angry about this[/Angry]", "[Laughing]that is hilarious really[/Laughing]")

    private fun controller(engine: SpeechEngine) = VoiceController(fx.context, fx.repo, dict, fx.files, engine, ModelStore(fx.context)).also {
        it.sourceFactory = { DemoSource(speechMs = 1200, pauseMs = 1000) }
    }

    private suspend fun VoiceController.untilDone() = withTimeout(20_000) { state.first { it is VoiceState.Done || it is VoiceState.Failed } }

    @Test fun sentences_appear_while_recording_and_one_note_is_saved() = runBlocking {
        val c = controller(FakeSpeechEngine(script = script, pauseMs = 40))
        c.beginRecording()
        var sawPartial = false
        withTimeout(20_000) { while (c.live.value.segments.size < 2) { if (c.live.value.partial.isNotEmpty()) sawPartial = true; delay(40) } }
        assertTrue("a partial text was shown before the first sentence settled", sawPartial)
        assertEquals("Angry", c.live.value.segments[0].tone)
        assertEquals("Laughing", c.live.value.segments[1].tone)
        c.stop()
        val done = c.untilDone()
        assertTrue("$done", done is VoiceState.Done)
        val note = fx.repo.get((done as VoiceState.Done).noteId)!!
        assertEquals("I am so angry about this that is hilarious really", note.body)
        assertEquals("Angry", note.tone)
        assertEquals(1, fx.repo.query(NoteFilter()).size)
        assertEquals(1, dict.search(null).size)
    }

    @Test fun a_voice_far_from_the_microphone_is_still_heard_sentence_by_sentence() = runBlocking {
        val c = VoiceController(fx.context, fx.repo, dict, fx.files, FakeSpeechEngine(script = script, pauseMs = 40), ModelStore(fx.context)).also {
            it.sourceFactory = { DemoSource(speechMs = 1200, pauseMs = 1000, amplitude = 250) }   // peak 0.0076: far under the old fixed threshold of 0.02
        }
        c.beginRecording()
        withTimeout(20_000) { while (c.live.value.segments.size < 2) delay(40) }
        c.stop()
        val done = c.untilDone()
        assertTrue("$done", done is VoiceState.Done)
        assertEquals("I am so angry about this that is hilarious really", fx.repo.get((done as VoiceState.Done).noteId)!!.body)
    }

    @Test fun a_dictation_from_the_bubble_goes_to_the_history_only_and_can_become_a_note_or_be_undone() = runBlocking {
        val c = controller(FakeSpeechEngine(script = script, pauseMs = 40))
        c.origin = app.talkto.voice.Origin.Bubble
        c.beginRecording()
        withTimeout(20_000) { while (c.live.value.segments.size < 2) delay(40) }
        c.stop()
        val done = c.untilDone() as VoiceState.Done
        assertEquals("no note is made outside the app", 0, fx.repo.query(NoteFilter()).size)
        assertEquals(0L, done.noteId)
        val saved = dict.get(done.dictationId)!!
        assertEquals("bubble", saved.origin)
        assertTrue(saved.enrichText!!.contains("[Angry]"))
        assertEquals("I am so angry about this that is hilarious really", c.lastText)
        val noteId = c.saveAsNote(done.dictationId)!!
        assertEquals("I am so angry about this that is hilarious really", fx.repo.get(noteId)!!.body)
        assertEquals(1, dict.search(null).size)   // saving as a note keeps the history entry
        c.undo(done)                              // the dictation is removed; the note made from it stays
        assertEquals(0, dict.search(null).size)
        assertEquals(1, fx.repo.query(NoteFilter()).size)
    }

    @Test fun discarding_keeps_nothing() = runBlocking {
        val c = controller(FakeSpeechEngine(script = script, pauseMs = 40))
        c.beginRecording(); delay(1800)
        c.discard()
        withTimeout(10_000) { c.state.first { it is VoiceState.Idle } }
        assertEquals(0, fx.repo.query(NoteFilter()).size); assertEquals(0, dict.search(null).size)
        assertTrue(c.live.value.isEmpty)
    }

    @Test fun pausing_is_reported_and_resuming_continues() = runBlocking {
        val c = controller(FakeSpeechEngine(script = script, pauseMs = 40))
        c.beginRecording(); delay(500)
        c.pause(); delay(300)
        assertTrue((c.state.value as VoiceState.Recording).paused)
        val frozen = (c.state.value as VoiceState.Recording).seconds
        delay(600)
        assertEquals(frozen, (c.state.value as VoiceState.Recording).seconds)
        c.resume(); delay(300)
        assertTrue(!(c.state.value as VoiceState.Recording).paused)
        c.discard()
        Unit
    }

    @Test fun a_failed_sentence_falls_back_to_transcribing_the_whole_clip() = runBlocking {
        val inner = FakeSpeechEngine(script = script, pauseMs = 20)
        var failedOnce = false
        val flaky = object : SpeechEngine {
            override suspend fun transcribe(pcm: FloatArray, modelId: String, language: String?, partial: Boolean): TranscriptionResult {
                if (!partial && !failedOnce) { failedOnce = true; throw EngineException("boom") }
                return inner.transcribe(pcm, modelId, language, partial)
            }
            override fun unload() = Unit
        }
        val c = controller(flaky)
        c.beginRecording()
        delay(3200)   // one sentence has been spoken and closed (and failed)
        c.stop()
        val done = c.untilDone()
        assertTrue("$done", done is VoiceState.Done)
        assertTrue(fx.repo.get((done as VoiceState.Done).noteId)!!.body.isNotBlank())
    }

    private suspend fun speakInto(noteId: Long): VoiceState.Done {
        val c = controller(FakeSpeechEngine(script = script, pauseMs = 30))
        c.appendTo = noteId
        c.beginRecording()
        withTimeout(20_000) { while (c.live.value.segments.isEmpty()) delay(40) }
        c.stop()
        return c.untilDone() as VoiceState.Done
    }

    @Test fun continuing_a_text_note_by_voice_adds_the_words_on_a_new_line() = runBlocking {
        val note = fx.note("Diary", "Monday was fine.")
        val done = speakInto(note.id)
        assertTrue(done.appended); assertEquals(note.id, done.noteId)
        val after = fx.repo.get(note.id)!!
        assertEquals("Monday was fine.\nI am so angry about this", after.body)
        assertEquals("Angry", after.tone)
        assertEquals(1, fx.repo.query(NoteFilter()).size)   // no second note
    }

    @Test fun continuing_a_list_by_voice_adds_an_item() = runBlocking {
        val list = fx.list("Shopping", "milk")
        speakInto(list.id)
        val after = fx.repo.get(list.id)!!
        assertEquals(listOf("milk", "I am so angry about this"), after.items.map { it.text })
    }

    // ---- AI cleanup ----

    private val settings = SettingsRepository(fx.context)
    @After fun cleanupOff() { settings.cleanupOn = false; settings.cleanupModel = "auto"; settings.cleanupSource = "device" }

    private fun cleaningController(reply: String?): VoiceController {
        CleanupHardware.totalMb = 12_000
        val store = ModelStore(fx.context)
        val m = CleanupModels.pick(12_000, "en")
        java.io.File(store.packDir(CleanupPacks.idOf(m))!!, m.file).apply { parentFile!!.mkdirs(); writeText("stand-in for a model") }
        val local = object : LocalCleanup {
            override val available = true
            override suspend fun run(model: CleanupModel, modelFile: java.io.File, prompt: String, text: String) = reply
        }
        settings.cleanupOn = true; settings.cleanupSource = "device"; settings.cleanupModel = "auto"; settings.cleanupStyle = "polish"
        return VoiceController(fx.context, fx.repo, dict, fx.files, FakeSpeechEngine(script = script, pauseMs = 40), store, settings, CleanupService(settings, store, local)).also {
            it.sourceFactory = { DemoSource(speechMs = 1200, pauseMs = 1000) }
        }
    }

    @Test fun cleanup_tidies_the_saved_note_and_the_history_keeps_what_was_heard() = runBlocking {
        val c = cleaningController("I am so angry about this. That is hilarious, really.")
        c.beginRecording()
        withTimeout(20_000) { while (c.live.value.segments.size < 2) delay(40) }
        c.stop()
        val done = c.untilDone() as VoiceState.Done
        assertEquals(null, done.cleanupNote)
        assertEquals("I am so angry about this. That is hilarious, really.", fx.repo.get(done.noteId)!!.body)
        assertEquals("I am so angry about this. That is hilarious, really.", c.lastText)
        val saved = dict.search(null).single()
        assertEquals("I am so angry about this that is hilarious really", saved.rawText)
        assertEquals("Angry", fx.repo.get(done.noteId)!!.tone)   // the tone still comes from what was heard
    }

    @Test fun a_cleanup_that_fails_keeps_the_spoken_words_and_says_so() = runBlocking {
        val c = cleaningController(null)
        c.beginRecording()
        withTimeout(20_000) { while (c.live.value.segments.size < 2) delay(40) }
        c.stop()
        val done = c.untilDone() as VoiceState.Done
        assertTrue(done.cleanupNote != null)
        assertEquals("I am so angry about this that is hilarious really", fx.repo.get(done.noteId)!!.body)
    }
}
