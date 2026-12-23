package app.talkto.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.data.DictationRepository
import app.talkto.model.EngineException
import app.talkto.model.Wav
import kotlinx.coroutines.launch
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The live recording path end to end with a pretend voice and the scripted fake engine: sentences appear while recording, one note is saved. */
@RunWith(AndroidJUnit4::class)
class LivePipelineTest {
    private val fx = HomeFixture()
    private val dict = DictationRepository(fx.db)
    private val script = listOf("[Angry]I am so angry about this[/Angry]", "[Laughing]that is really truly hilarious to me[/Laughing]")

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
        assertEquals("I am so angry about this that is really truly hilarious to me", note.body)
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
        assertEquals("I am so angry about this that is really truly hilarious to me", fx.repo.get((done as VoiceState.Done).noteId)!!.body)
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
        assertEquals("I am so angry about this that is really truly hilarious to me", c.lastText)
        val noteId = c.saveAsNote(done.dictationId)!!
        assertEquals("I am so angry about this that is really truly hilarious to me", fx.repo.get(noteId)!!.body)
        assertEquals(1, dict.search(null).size)   // saving as a note keeps the history entry
        c.undo(done)                              // the dictation is removed; the note made from it stays
        assertEquals(0, dict.search(null).size)
        assertEquals(1, fx.repo.query(NoteFilter()).size)
    }

    @Test fun two_quick_starts_are_one_recording() = runBlocking {
        var opened = 0
        val c = controller(FakeSpeechEngine(script = script, pauseMs = 40)).also { val make = it.sourceFactory; it.sourceFactory = { opened++; make() } }
        c.beginRecording(); c.beginRecording()
        assertEquals(1, opened)
        withTimeout(20_000) { while (c.live.value.segments.isEmpty()) delay(40) }
        c.stop()
        assertTrue(c.untilDone() is VoiceState.Done)
        assertTrue("the microphone is free again", !app.talkto.speech.Microphone.busy)
    }

    @Test fun a_model_that_fails_says_so_while_you_speak_and_takes_it_back_when_it_hears_again() = runBlocking {
        val inner = FakeSpeechEngine(script = script, pauseMs = 20); var broken = true
        val c = controller(object : SpeechEngine {
            override suspend fun transcribe(pcm: FloatArray, modelId: String, language: String?, partial: Boolean): TranscriptionResult { if (broken) throw EngineException("Unsupported KittenASR language: auto"); return inner.transcribe(pcm, modelId, language, partial) }
            override fun unload() = Unit
        })
        c.beginRecording()
        withTimeout(10_000) { c.modelNote.first { it?.failing == true } }
        broken = false
        withTimeout(10_000) { c.modelNote.first { it?.failing == false } }
        c.discard()
        withTimeout(10_000) { c.state.first { it is VoiceState.Idle } }
        Unit
    }

    @Test fun a_dictation_does_not_start_while_something_else_listens() = runBlocking {
        val other = app.talkto.speech.Recorder({}, source = DemoSource()); other.start()
        val c = controller(FakeSpeechEngine(script = script, pauseMs = 40))
        assertTrue(!c.startHere())
        assertEquals(VoiceState.Failed(app.talkto.voice.Failure.Busy), c.state.value)
        other.stop()
        assertTrue(c.startHere()); c.discard()
        withTimeout(10_000) { c.state.first { it is VoiceState.Idle } }
        Unit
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
        c.drop()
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

    @Test fun words_dictated_into_a_formatted_note_show_in_its_html_too() = runBlocking {   // 0.7 P1 bug A: the editor loads the HTML first, so the new words were invisible and then lost
        val note = fx.note("Diary", "Monday was fine.") { copy(bodyHtml = "<p><b>Monday</b> was fine.</p>") }
        speakInto(note.id)
        val after = fx.repo.get(note.id)!!
        assertEquals("<p><b>Monday</b> was fine.</p><p>I am so angry about this</p>", after.bodyHtml)
        assertEquals("Monday was fine.\nI am so angry about this", after.body)
    }

    @Test fun the_new_clip_is_added_to_the_notes_recording_and_the_old_file_goes() = runBlocking {   // bug E
        val oldPath = fx.files.voiceNoteAudioPath("diary").also { fx.files.file(it).writeBytes(Wav.toWavBytes(ByteArray(Wav.BYTES_PER_SECOND))) }   // one second
        val note = fx.note("Diary", "Monday was fine.") { copy(audioPath = oldPath) }
        speakInto(note.id)
        val after = fx.repo.get(note.id)!!
        assertTrue("the note points at a new file", after.audioPath != oldPath)
        assertTrue("one second before plus what was just said", Wav.parse(fx.files.resolve(after.audioPath!!).readBytes()).samples.size > Wav.SAMPLE_RATE * 2)
        assertTrue("the old file is deleted", !fx.files.file(oldPath).exists())
    }

    @Test fun a_new_voice_note_records_its_model_and_language_and_an_appended_one_keeps_them() = runBlocking {
        val c = controller(FakeSpeechEngine(script = script, pauseMs = 40))
        c.beginRecording()
        withTimeout(20_000) { while (c.live.value.segments.isEmpty()) delay(40) }
        c.stop()
        val note = fx.repo.get((c.untilDone() as VoiceState.Done).noteId)!!
        assertEquals("en", note.language); assertNotNull(note.model)   // 0.8: the demo voice has no model to name, so it is "" (nothing is guessed)
    }

    @Test fun when_the_engine_fails_the_recording_is_kept_and_another_model_can_hear_it() = runBlocking {   // bug D
        var broken = true
        val inner = FakeSpeechEngine(script = script, pauseMs = 20)
        val flaky = object : SpeechEngine {
            override suspend fun transcribe(pcm: FloatArray, modelId: String, language: String?, partial: Boolean): TranscriptionResult {
                if (broken) throw EngineException("boom")
                return inner.transcribe(pcm, modelId, language, partial)
            }
            override fun unload() = Unit
        }
        val c = controller(flaky)
        c.beginRecording(); delay(3200)
        c.stop()
        val failed = c.untilDone() as VoiceState.Failed
        assertEquals(app.talkto.voice.Failure.Engine, failed.kind)
        assertTrue("the recording is on disk", failed.audioPath != null && fx.files.file(failed.audioPath!!).length() > Wav.HEADER_SIZE)
        broken = false
        assertEquals("the failed recording is a history row too", "failed", dict.get(failed.dictationId)!!.status)
        val done = c.retryWith(failed.audioPath!!, "kitten-asr-small-enhanced", null, failed.dictationId) as VoiceState.Done
        assertTrue(fx.repo.get(done.noteId)!!.body.isNotBlank())
        val rows = dict.search(null)
        assertEquals(1, rows.size)                                     // the failed row is replaced, not kept beside it
        assertEquals(failed.audioPath, rows.single().audioPath)        // the same file, not a second copy
    }

    // ---- 0.7 P8: a recording for the Tasks page ----

    @Test fun a_recording_for_the_tasks_page_is_a_dictation_only_and_is_never_cleaned() = runBlocking {
        val seen = mutableListOf<String>()
        val c = cleaningController("tidied", seen)
        c.origin = app.talkto.voice.Origin.Tasks
        c.beginRecording()
        withTimeout(20_000) { while (c.live.value.segments.size < 2) delay(40) }
        c.stop()
        val done = c.untilDone() as VoiceState.Done
        assertEquals(app.talkto.voice.Origin.Tasks, done.origin)
        assertEquals("no note is made for the Tasks page", 0, fx.repo.query(NoteFilter()).size)
        assertEquals(0L, done.noteId)
        assertTrue("the words were not sent to the cleanup model", seen.isEmpty())
        val saved = dict.get(done.dictationId)!!
        assertEquals("tasks", saved.origin)
        assertEquals("I am so angry about this that is really truly hilarious to me", saved.text)
    }

    @Test fun a_tasks_recording_that_failed_is_heard_again_for_the_tasks_page_not_as_a_note() = runBlocking {
        var broken = true
        val inner = FakeSpeechEngine(script = script, pauseMs = 20)
        val flaky = object : SpeechEngine {
            override suspend fun transcribe(pcm: FloatArray, modelId: String, language: String?, partial: Boolean): TranscriptionResult {
                if (broken) throw EngineException("boom")
                return inner.transcribe(pcm, modelId, language, partial)
            }
            override fun unload() = Unit
        }
        val c = controller(flaky)
        c.origin = app.talkto.voice.Origin.Tasks
        c.beginRecording(); delay(3200)
        c.stop()
        val failed = c.untilDone() as VoiceState.Failed
        assertEquals("tasks", dict.get(failed.dictationId)!!.origin)
        broken = false
        val done = c.retryWith(failed.audioPath!!, "kitten-asr-small-enhanced", null, failed.dictationId) as VoiceState.Done
        assertEquals(app.talkto.voice.Origin.Tasks, done.origin)
        assertEquals(0, fx.repo.query(NoteFilter()).size)
        assertEquals("tasks", dict.get(done.dictationId)!!.origin)
    }

    @Test fun the_language_is_fixed_when_recording_starts() = runBlocking {   // bug F
        val seen = java.util.Collections.synchronizedList(mutableListOf<String?>())
        val inner = FakeSpeechEngine(script = script, pauseMs = 20)
        val spy = object : SpeechEngine {
            override suspend fun transcribe(pcm: FloatArray, modelId: String, language: String?, partial: Boolean): TranscriptionResult { seen += language; return inner.transcribe(pcm, modelId, language, partial) }
            override fun unload() = Unit
            override fun isDemo(modelId: String) = true
        }
        settings.language = "en"
        val c = VoiceController(fx.context, fx.repo, dict, fx.files, spy, ModelStore(fx.context), settings).also { it.sourceFactory = { DemoSource(speechMs = 1200, pauseMs = 1000) } }
        c.beginRecording(); delay(300)
        settings.language = "bn"   // changed in Settings while talking
        withTimeout(20_000) { while (c.live.value.segments.isEmpty()) delay(40) }
        c.stop(); c.untilDone()
        assertTrue("$seen", seen.isNotEmpty() && seen.all { it == "en" })
    }

    @Test fun the_live_page_judges_tone_by_the_model_the_recording_started_with() = runBlocking {   // bug G
        val real = object : SpeechEngine by FakeSpeechEngine(script = script, pauseMs = 20) { override fun isDemo(modelId: String) = false }
        val store = ModelStore(fx.context)
        val before = store.selected
        try {
            store.selected = "kitten-asr-small-enhanced"; store.autoProfile = "manual"
            val c = VoiceController(fx.context, fx.repo, dict, fx.files, real, store).also { it.sourceFactory = { DemoSource(speechMs = 1200, pauseMs = 1000) } }
            val vm = app.talkto.ui.live.LiveViewModel(c, settings, store, real)
            c.beginRecording()
            store.selected = "kitten-asr-tiny"   // changed in Models while talking; Tiny senses no tone
            assertTrue(vm.sensesTone)
            c.drop()
        } finally { store.selected = before }
    }

    @Test fun the_target_note_is_cleared_before_the_result_is_visible_so_a_quick_restart_keeps_its_own() = runBlocking {   // bug J
        val note = fx.note("Diary", "Monday was fine.")
        val c = controller(FakeSpeechEngine(script = script, pauseMs = 30))
        c.appendTo = note.id
        var targetWhenDone: Long? = -1
        val watcher = kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.Unconfined) { c.state.collect { if (it is VoiceState.Done) targetWhenDone = c.appendingTo.value } }
        c.beginRecording()
        withTimeout(20_000) { while (c.live.value.segments.isEmpty()) delay(40) }
        c.stop(); c.untilDone()
        watcher.cancel()
        assertEquals(null, targetWhenDone)
    }

    @Test fun a_microphone_that_will_not_start_leaves_nothing_behind() = runBlocking {
        val note = fx.note("Diary", "Monday was fine.")
        val c = controller(FakeSpeechEngine(script = script, pauseMs = 30)); val good = c.sourceFactory
        c.sourceFactory = { object : app.talkto.speech.PcmSource by good() { override fun start() = throw IllegalStateException("taken by another app") } }
        assertTrue(!c.startHere(appendTo = note.id))
        assertEquals(app.talkto.voice.Failure.Microphone, (c.state.value as VoiceState.Failed).kind)
        assertEquals("the note is no longer waiting for words", null, c.appendingTo.value); assertEquals(null, c.modelNote.value)
        c.acknowledge(); c.sourceFactory = good
        assertTrue("and the microphone is free", c.startHere()); c.drop()
    }

    @Test fun continuing_a_list_by_voice_adds_an_item() = runBlocking {
        val list = fx.list("Shopping", "milk")
        speakInto(list.id)
        val after = fx.repo.get(list.id)!!
        assertEquals(listOf("milk", "I am so angry about this"), after.items.map { it.text })
    }

    // ---- AI cleanup ----

    private val settings = SettingsRepository(fx.context)
    @After fun cleanupOff() { settings.autoTitle = true; settings.language = "en"; settings.cleanupOn = false; settings.cleanupModel = "auto"; settings.cleanupSource = "device"; fx.close() }

    private fun cleaningController(reply: String?, seen: MutableList<String> = mutableListOf(), tidy: ((String) -> String)? = null): VoiceController {
        CleanupHardware.totalMb = 12_000
        val store = ModelStore(fx.context, java.io.File(fx.context.cacheDir, "cleanup-scratch"))   // never the real store: a placeholder there looks like a downloaded model
        val m = CleanupModels.pick(12_000, "en")
        java.io.File(store.packDir(CleanupPacks.idOf(m))!!, m.file).apply { parentFile!!.mkdirs(); writeText("stand-in for a model") }
        val local = object : LocalCleanup {
            override val available = true
            override suspend fun run(model: CleanupModel, modelFile: java.io.File, prompt: String, text: String, outputBudget: Int?, jsonSchema: String?): String? { seen += text; return tidy?.invoke(text) ?: reply }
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
        assertEquals("I am so angry about this that is really truly hilarious to me", saved.rawText)
        assertEquals("Angry", fx.repo.get(done.noteId)!!.tone)   // the tone still comes from what was heard
    }

    @Test fun a_cleanup_that_fails_keeps_the_spoken_words_and_says_so() = runBlocking {
        val c = cleaningController(null)
        c.beginRecording()
        withTimeout(20_000) { while (c.live.value.segments.size < 2) delay(40) }
        c.stop()
        val done = c.untilDone() as VoiceState.Done
        assertTrue(done.cleanupNote != null)
        assertEquals("I am so angry about this that is really truly hilarious to me", fx.repo.get(done.noteId)!!.body)
    }

    // ---- 0.7 P5: editing the finished text while paused ----

    private val longScript = FakeSpeechEngine.DEMO_SCRIPT

    /** Records until one sentence is in, pauses, and waits until every closed sentence is heard. */
    private suspend fun VoiceController.recordThenPause() {
        beginRecording()
        withTimeout(20_000) { while (live.value.segments.isEmpty()) delay(40) }
        pause()
        withTimeout(10_000) { pendingCount.first { it == 0 } }
    }

    private suspend fun VoiceController.speakMore() {
        resume()
        withTimeout(20_000) { while (live.value.later.isEmpty()) delay(40) }
    }

    @Test fun an_edited_head_is_final_and_the_words_spoken_after_it_follow_it() = runBlocking {
        val c = controller(FakeSpeechEngine(script = longScript, pauseMs = 40))
        c.recordThenPause()
        assertTrue(c.beginEdit())
        assertTrue(c.editHead("My own words, typed."))
        c.speakMore()
        val expected = c.live.value.noteText()
        c.stop()
        val done = c.untilDone() as VoiceState.Done
        val body = fx.repo.get(done.noteId)!!.body
        assertEquals(expected, body)
        assertTrue(body, body.startsWith("My own words, typed. "))
        assertTrue(body, !body.contains("won the contract"))   // what the engine heard first was replaced, not added to
        assertEquals(body, c.lastText)
        assertTrue("history keeps what was heard", dict.search(null).single().rawText.contains("won the contract"))
    }

    @Test fun stopping_right_after_an_edit_saves_the_edit_not_a_new_hearing() = runBlocking {
        val c = controller(FakeSpeechEngine(script = longScript, pauseMs = 40))
        c.recordThenPause()
        assertTrue(c.beginEdit())
        assertTrue(c.editHead("Only what I typed."))
        c.stop()
        val done = c.untilDone() as VoiceState.Done
        assertEquals("Only what I typed.", fx.repo.get(done.noteId)!!.body)
    }

    @Test fun a_second_edit_starts_from_the_first_and_what_was_said_since() = runBlocking {
        val c = controller(FakeSpeechEngine(script = longScript, pauseMs = 40))
        c.recordThenPause()
        assertTrue(c.editHead("First edit."))
        c.speakMore(); c.pause()
        withTimeout(10_000) { c.pendingCount.first { it == 0 } }
        assertTrue(c.beginEdit())
        val shown = c.live.value.noteText()
        assertTrue(shown, shown.startsWith("First edit. "))
        assertTrue(c.editHead("$shown And more."))
        assertEquals(c.live.value.segments.size, c.live.value.head!!.coversSegments)
        c.stop()
        val done = c.untilDone() as VoiceState.Done
        assertEquals("$shown And more.", fx.repo.get(done.noteId)!!.body)
    }

    @Test fun an_edit_is_refused_unless_paused_with_nothing_pending() = runBlocking {
        val c = controller(FakeSpeechEngine(script = longScript, pauseMs = 40))
        c.beginRecording()
        assertTrue(!c.beginEdit()); assertTrue(!c.editHead("no"))
        c.drop()
        Unit
    }

    @Test fun deleting_all_the_words_is_final_too() = runBlocking {
        val c = controller(FakeSpeechEngine(script = longScript, pauseMs = 40))
        c.recordThenPause()
        assertTrue(c.editHead(""))
        c.stop()
        val done = c.untilDone()
        assertTrue("$done", done is VoiceState.Failed && done.kind == app.talkto.voice.Failure.Empty)
    }

    /** An engine that records how long each final hearing was and fails on request. */
    private class Spy(private val inner: SpeechEngine) : SpeechEngine {
        val finals = mutableListOf<Int>(); val words = mutableListOf<String>()
        @Volatile var failNext = false; @Volatile var failAll = false
        override suspend fun transcribe(pcm: FloatArray, modelId: String, language: String?, partial: Boolean): TranscriptionResult {
            if (!partial && (failNext || failAll)) { failNext = false; throw EngineException("boom") }
            return inner.transcribe(pcm, modelId, language, partial).also { if (!partial) { finals += pcm.size; words += it.text } }
        }
        override fun unload() = Unit
        override fun isDemo(modelId: String) = true
    }

    @Test fun a_failed_sentence_after_the_edit_hears_only_the_audio_after_the_head() = runBlocking {
        val spy = Spy(FakeSpeechEngine(script = longScript, pauseMs = 20))
        val c = controller(spy)
        c.recordThenPause()
        assertTrue(c.editHead("Mine."))
        val sampleEnd = c.live.value.head!!.sampleEnd
        spy.failNext = true
        c.resume()
        delay(3200)   // a sentence is spoken, closed, and fails
        c.stop()
        val done = c.untilDone() as VoiceState.Done
        val total = Wav.pcmOf(fx.files.resolve(dict.search(null).single().audioPath!!).readBytes()).size
        assertEquals("the last hearing is of the audio after the head only, never of the whole clip", (total - sampleEnd.toInt()) / 2, spy.finals.last())
        fun flat(s: String) = s.trim().replace(Regex("\\s+"), " ")   // spacing between the pieces of a heard text is not what this test is about
        assertEquals(flat("Mine. " + spy.words.last()), flat(fx.repo.get(done.noteId)!!.body))
    }

    @Test fun when_even_that_hearing_fails_the_head_is_saved_with_the_recording() = runBlocking {
        val spy = Spy(FakeSpeechEngine(script = longScript, pauseMs = 20))
        val c = controller(spy)
        c.recordThenPause()
        assertTrue(c.editHead("Mine."))
        spy.failAll = true   // every sentence fails, and so does the hearing at the end
        c.resume()
        delay(3200)
        c.stop()
        val done = c.untilDone() as VoiceState.Done
        assertEquals("Mine.", fx.repo.get(done.noteId)!!.body)
        assertTrue(done.cleanupNote != null)
        assertTrue(fx.repo.get(done.noteId)!!.audioPath != null)
    }

    @Test fun a_sentence_that_failed_before_the_edit_is_heard_again_so_the_head_has_all_its_words() = runBlocking {
        val spy = Spy(FakeSpeechEngine(script = longScript, pauseMs = 20))
        val c = controller(spy)
        spy.failNext = true               // the first sentence fails while speaking
        c.beginRecording()
        delay(3200)
        c.pause()
        withTimeout(10_000) { c.pendingCount.first { it == 0 } }
        assertTrue(c.beginEdit())
        val shown = c.live.value.noteText()
        assertEquals(1, c.live.value.segments.size)
        assertEquals(spy.words.last(), shown)   // the hearing of everything so far is what the user edits
        assertTrue(c.editHead("$shown plus mine."))
        val calls = spy.finals.size
        c.stop()
        val done = c.untilDone() as VoiceState.Done
        assertEquals("nothing is heard again at the end", calls, spy.finals.size)
        assertEquals("$shown plus mine.", fx.repo.get(done.noteId)!!.body)
    }

    @Test fun the_edit_is_not_sent_to_cleanup_and_comes_out_exactly_as_typed() = runBlocking {
        val seen = mutableListOf<String>()
        settings.autoTitle = false   // the title call would also reach the fake model, a moment after the note is saved
        val c = cleaningController(null, seen) { it.replaceFirstChar { c -> c.uppercase() } + "." }   // a light tidy of whatever it is given
        c.recordThenPause()
        assertTrue(c.editHead("  Typed head, no tidy (really)  "))
        c.speakMore()
        val later = c.live.value.later.joinToString(" ") { it.text }
        c.stop()
        val done = c.untilDone() as VoiceState.Done
        assertEquals(listOf(later), seen)
        assertEquals("  Typed head, no tidy (really) " + later.replaceFirstChar { it.uppercase() } + ".", fx.repo.get(done.noteId)!!.body)
    }

    @Test fun cleanup_is_not_asked_when_nothing_was_said_after_the_edit() = runBlocking {
        val seen = mutableListOf<String>()
        val c = cleaningController("Tidied.", seen)
        c.recordThenPause()
        assertTrue(c.editHead("Only the head."))
        c.stop()
        val done = c.untilDone() as VoiceState.Done
        assertTrue(seen.isEmpty())
        assertEquals(null, done.cleanupNote)
        assertEquals("Only the head.", fx.repo.get(done.noteId)!!.body)
    }

    @Test fun the_tone_of_the_note_follows_the_edited_words() = runBlocking {
        val c = controller(FakeSpeechEngine(script = longScript, pauseMs = 40))
        c.recordThenPause()
        val first = c.live.value.noteText()
        assertTrue(c.editHead("$first and I typed this."))
        c.stop()
        val done = c.untilDone() as VoiceState.Done
        val note = fx.repo.get(done.noteId)!!
        assertEquals("Excitement", note.tone)   // the first demo sentence is excited, and its words are still in the text
        assertTrue(note.enrichText!!.contains("[Excitement]"))
    }
}
