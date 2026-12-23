package app.talkto.ui.meeting

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.meeting.MeetingProcessor
import app.talkto.meeting.MeetingRecording
import app.talkto.meeting.MeetingWaits
import app.talkto.model.LineKind
import app.talkto.model.Meeting
import app.talkto.model.MeetingStatus
import app.talkto.model.MeetingStep
import app.talkto.model.MeetingSummary
import app.talkto.model.MeetingWait
import app.talkto.model.MeetingWhen
import app.talkto.model.SummarySentence
import app.talkto.speech.SpeakerPacks
import app.talkto.voice.VoiceState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/** The work on a meeting with pretend models: what is saved, what goes on after a stop, and when it waits. */
@RunWith(AndroidJUnit4::class)
class MeetingProcessorTest {
    private val f = MeetingFixture()
    @After fun tearDown() = f.close()

    private suspend fun meeting(language: String = "en", build: Meeting.() -> Meeting = { this }) =
        f.repo.create(Meeting(uid = "u${System.nanoTime()}", createdAt = 1_700_000_000_000, durationMs = 12_000, language = language, audioPath = f.wav(12), status = MeetingStatus.Waiting).build())
    private suspend fun run(id: Long) = f.processor.run(id, { _, _ -> })

    /** On a phone with little memory talkto rightly takes a lighter speech model than these tests name. */
    private fun needsRoomForParakeet() = org.junit.Assume.assumeTrue(f.store.hardware().totalMb > 6_000)

    @Test fun a_recording_becomes_speakers_words_and_a_summary() = runBlocking {
        needsRoomForParakeet()
        f.installAll(); val id = meeting(); run(id)
        val m = f.repo.get(id)!!
        assertEquals(MeetingStatus.Ready to MeetingStep.Done, m.status to m.step)
        assertEquals(listOf(0, 1, 0), m.lines.map { it.speaker }); assertEquals(listOf("Line 1.", "Line 2.", "Line 3."), m.lines.map { it.text })
        assertEquals("The plan", m.title)
        assertEquals(listOf(LineKind.Decision, LineKind.Action, LineKind.Question), m.summary!!.items.map { it.kind })
        assertEquals(listOf(m.lines[1].id), m.summary!!.items[1].lines)
        assertTrue("the recording is made smaller", m.audioPath!!.endsWith(".m4a") && f.fx.files.resolve(m.audioPath!!).length() > 1000)
        assertFalse(f.fx.files.resolve("meetings/m.wav").exists())
        assertTrue(f.heard.all { it == "parakeet-v2" to "en" })
    }

    @Test fun each_line_of_a_mixed_meeting_goes_to_the_model_of_its_language() = runBlocking {
        needsRoomForParakeet()
        f.installAll(); f.languages += listOf("en", "bn", "en"); val id = meeting("mix"); run(id)
        assertEquals(listOf("en", "bn", "en"), f.repo.get(id)!!.lines.map { it.language })
        assertEquals("one language after the other, so a model loads once", listOf("indic-bn" to "bn", "parakeet-v2" to "en", "parakeet-v2" to "en"), f.heard)
    }

    @Test fun stopped_work_goes_on_with_the_line_it_was_at() = runBlocking {
        f.installAll(); val id = meeting()
        f.onHear = { if (it == 1) throw CancellationException("stopped") else "first ${it + 1}" }
        try { run(id); fail() } catch (e: CancellationException) {}
        var m = f.repo.get(id)!!
        assertEquals(MeetingStatus.Waiting to MeetingStep.Words, m.status to m.step); assertEquals(0, m.tries)
        assertEquals(listOf("first 1", null, null), m.lines.map { it.text })
        f.onHear = { "second" }; f.heard.clear(); run(id); m = f.repo.get(id)!!
        assertEquals(listOf("first 1", "second", "second"), m.lines.map { it.text }); assertEquals(2, f.heard.size)
    }

    @Test fun a_step_that_kept_killing_the_app_is_done_without_its_model() = runBlocking {
        f.installAll()
        f.processor.findSpeakers = { _, _, _ -> error("must not be asked again") }
        val id = meeting(); f.repo.setProgress(id, MeetingStatus.Working, MeetingStep.Speakers, MeetingProcessor.GIVE_UP); run(id)
        assertEquals(setOf(0), f.repo.get(id)!!.lines.map { it.speaker }.toSet())
        // and a summary model that kills it leaves a transcript
        val two = meeting(); f.repo.setPieces(two, listOf(app.talkto.model.SpeakerTurn(0, 3000, 0))); f.repo.setText(f.repo.get(two)!!.lines[0].id, "hello", "en")
        f.asked.clear(); f.repo.setProgress(two, MeetingStatus.Working, MeetingStep.Summary, MeetingProcessor.GIVE_UP * 2); run(two)
        assertNull(f.repo.get(two)!!.summary); assertEquals(MeetingStatus.Ready, f.repo.get(two)!!.status); assertTrue(f.asked.isEmpty())
    }

    @Test fun waiting_costs_no_try_and_a_failure_says_why() = runBlocking {
        f.install(SpeakerPacks.ID); val id = meeting("bn")
        try { f.processor.run(id, { _, _ -> throw MeetingWaits(MeetingWait.Memory) }); fail() } catch (e: MeetingWaits) {}
        assertEquals(MeetingStatus.Waiting to 0, f.repo.get(id)!!.let { it.status to it.tries })
        try { run(id); fail() } catch (e: app.talkto.model.EngineException) {}
        assertEquals(MeetingStatus.Failed to MeetingProcessor.NO_BANGLA, f.repo.get(id)!!.let { it.status to it.error })
        f.installAll(); f.repo.setProgress(id, MeetingStatus.Waiting, MeetingStep.Words); run(id)
        assertEquals(MeetingStatus.Ready, f.repo.get(id)!!.status)
    }

    @Test fun the_better_model_works_later_and_never_over_an_edited_summary() = runBlocking {
        f.installAll(); f.install("cleanup:gemma4:e4b"); val id = meeting()
        try { f.processor.run(id, { m, _ -> if (m.step == MeetingStep.Better) throw MeetingWaits(MeetingWait.Memory) }); fail() } catch (e: MeetingWaits) {}
        var m = f.repo.get(id)!!
        assertEquals("the quick one can be read meanwhile", MeetingStatus.Ready to MeetingStep.Better, m.status to m.step); assertEquals("gemma4:e2b", m.summary!!.model)
        val mine = MeetingSummary(listOf(SummarySentence("My own words"))); f.repo.editSummary(id, mine)
        run(id); m = f.repo.get(id)!!
        assertEquals(mine, m.summary); assertEquals("gemma4:e4b", m.offer!!.model); assertEquals(MeetingStep.Done, m.step)
    }

    @Test fun the_recording_goes_when_the_user_wants_only_the_words() = runBlocking {
        f.installAll(); f.settings.meetingKeepAudio = "delete"; val id = meeting(); run(id)
        assertNull(f.repo.get(id)!!.audioPath); assertFalse(f.fx.files.resolve("meetings/m.wav").exists())
        // nothing was understood: then the recording is all there is
        f.onHear = { "" }; val two = meeting(); run(two)
        assertTrue(f.repo.get(two)!!.audioPath != null)
    }

    @Test fun the_users_choice_decides_when_work_starts() = runBlocking {
        val m = f.repo.get(meeting())!!; val better = m.copy(step = MeetingStep.Better)
        f.phone = f.phone.copy(freeMb = 2900, totalMb = 7850, charging = false, batteryPct = 50)
        assertNull("quick starts by itself", f.work.blocked(m, 2100)); assertEquals("better keeps memory free", MeetingWait.Memory, f.work.blocked(better, 2100))
        assertNull("a loaded model is not counted twice", f.work.blocked(better, 0))
        f.settings.meetingWhen = MeetingWhen.WhenFree; assertEquals(MeetingWait.Memory, f.work.blocked(m, 2100))
        f.phone = f.phone.copy(freeMb = 6000); assertNull(f.work.blocked(m, 2100))
        f.settings.meetingWhen = MeetingWhen.Charging; assertEquals(MeetingWait.Charger, f.work.blocked(m, 2100))
        f.settings.meetingWhen = MeetingWhen.Manual; assertEquals(MeetingWait.Asked, f.work.blocked(m, 500))
        f.settings.meetingWhen = MeetingWhen.QuickThenBetter; f.phone = f.phone.copy(recording = true); assertEquals(MeetingWait.Recording, f.work.blocked(m, 500))
    }

    @Test fun what_waits_for_the_user_does_not_wake_the_phone_again_and_again() = runBlocking {
        f.installAll(); val id = meeting(); f.settings.meetingWhen = MeetingWhen.Manual
        assertTrue("nothing for a later try", f.work.drain()); assertEquals(MeetingWait.Asked, f.work.waiting.value[id]); assertEquals(MeetingStatus.Waiting, f.repo.get(id)!!.status)
        f.settings.meetingWhen = MeetingWhen.WhenFree; f.phone = f.phone.copy(freeMb = 500)
        assertFalse("memory can come back", f.work.drain())
    }

    @Test fun the_queue_does_what_it_can_and_says_what_waits() = runBlocking {
        f.installAll(); f.install("cleanup:gemma4:e4b"); val a = meeting(); val b = meeting { copy(audioPath = f.wav(12, "b")) }
        f.phone = f.phone.copy(freeMb = 3000)
        f.settings.meetingKeepFreeMb = 2048
        assertFalse(f.work.drain())
        for (id in listOf(a, b)) { assertEquals("gemma4:e2b", f.repo.get(id)!!.summary!!.model); assertEquals(MeetingWait.Memory, f.work.waiting.value[id]) }
        f.phone = f.phone.copy(freeMb = 7000); assertTrue(f.work.drain())
        assertTrue(listOf(a, b).all { f.repo.get(it)!!.summary!!.model == "gemma4:e4b" }); assertTrue(f.work.waiting.value.isEmpty()); assertNull(f.work.now.value)
    }

    @Test fun a_model_that_never_fits_is_not_waited_for() = runBlocking {
        app.talkto.model.CleanupHardware.totalMb = 7850; f.installAll(); f.install("cleanup:gemma4:e4b"); val id = meeting()
        assertNull(f.models.better()); assertFalse(f.models.fits(app.talkto.model.CleanupModels.find("gemma4:e4b")!!))
        assertTrue(f.work.drain()); assertEquals(MeetingStep.Done, f.repo.get(id)!!.step)
    }

    @Test fun without_a_writing_model_the_words_stay_and_nobody_is_told_that_no_one_spoke() = runBlocking {   // 1.1
        f.install(app.talkto.speech.SpeakerPacks.ID, "parakeet-v2"); f.settings.meetingLanguage = "en"; val id = meeting()
        assertTrue(f.work.drain()); val m = f.repo.get(id)!!
        assertEquals(MeetingStep.Done, m.step); assertNull(m.summary); assertTrue(m.lines.any { !it.text.isNullOrBlank() })
        assertFalse(app.talkto.ui.meeting.unheard(m)); assertFalse("the list has no transcript to look at", app.talkto.ui.meeting.unheard(f.repo.list().single { it.id == id }))
    }

    @Test fun the_models_chosen_for_dictation_are_the_ones_a_meeting_asks_for() {   // 1.1
        f.settings.cleanupModel = "auto"
        assertEquals(listOf("speakers", "parakeet-v2", "indic-bn", "whisper-tiny", "cleanup:gemma4:e2b"), f.models.wanted("mix").map { it.packId })
        f.store.choose("whisper-turbo", false); f.store.choose("fastconformer-bn", true); f.settings.cleanupModel = "gemma4:e4b"
        assertEquals(listOf("speakers", "whisper-turbo", "fastconformer-bn", "whisper-tiny", "cleanup:gemma4:e4b"), f.models.wanted("mix").map { it.packId })
        app.talkto.model.CleanupHardware.totalMb = 4096
        assertEquals("a phone that can never run it is not asked to download it", listOf("speakers", "whisper-turbo"), f.models.wanted("en").map { it.packId })
        f.settings.cleanupModel = "auto"
    }

    @Test fun a_meeting_that_ends_during_a_question_is_read_after_it() = runBlocking {
        f.installAll(); f.settings.meetingBetter = "off"; val id = meeting()
        val answered = kotlinx.coroutines.CompletableDeferred<Unit>()
        val question = launch(kotlinx.coroutines.Dispatchers.Default) { f.work.alone { answered.await() } }
        kotlinx.coroutines.delay(200)
        val work = async(kotlinx.coroutines.Dispatchers.Default) { f.work.drain() }
        kotlinx.coroutines.delay(200); assertEquals(MeetingStatus.Waiting, f.repo.get(id)!!.status)
        answered.complete(Unit); question.join(); assertTrue(work.await()); assertEquals(MeetingStatus.Ready, f.repo.get(id)!!.status)
    }

    @Test fun cleaning_up_after_a_crash_leaves_the_new_recording_alone() = runBlocking {
        val old = meeting { copy(status = MeetingStatus.Recording) }
        f.controller.sourceFactory = { app.talkto.speech.DemoSource(speechMs = 1200, pauseMs = 400) }; setPlan()
        val start = async(kotlinx.coroutines.Dispatchers.Default) { f.controller.begin() }
        while (!start.isCompleted) f.controller.recover()
        assertTrue(start.await())
        f.controller.recover()
        val now = (f.controller.state.value as MeetingRecording.On).id
        assertEquals(MeetingStatus.Recording, f.repo.get(now)!!.status); assertEquals(MeetingStatus.Waiting, f.repo.get(old)!!.status)
        f.controller.discard(); kotlinx.coroutines.withTimeout(5_000) { while (f.controller.state.value is MeetingRecording.On) kotlinx.coroutines.delay(20) }
    }

    @Test fun an_answer_that_was_stopped_is_asked_again_and_nothing_is_missing() = runBlocking {
        f.installAll(); f.settings.meetingBetter = "off"; val id = meeting(); val real = f.processor.ask; var stopped = 0
        f.processor.ask = { m, p, t, l -> if (stopped < 2) { stopped++; throw app.talkto.meeting.AskStopped() }; real(m, p, t, l) }
        assertTrue(f.work.drain()); val m = f.repo.get(id)!!
        assertEquals(2, stopped); assertEquals(MeetingStatus.Ready, m.status); assertTrue(m.summary!!.items.isNotEmpty())
    }

    @Test fun a_meeting_found_during_a_dictation_is_offered_when_the_dictation_ends() = runBlocking {
        f.voice.sourceFactory = { app.talkto.speech.DemoSource(speechMs = 600, pauseMs = 300) }; f.install("parakeet-v2")
        val watch = app.talkto.meeting.MeetingWatch(f.fx.context, f.settings, f.controller, f.voice).also { it.orbShows = true }
        f.voice.beginRecording(); assertTrue(f.voice.state.value is VoiceState.Recording)
        val found = app.talkto.meeting.FoundMeeting("calendar", title = "Weekly")
        watch.offer(found); assertEquals(null, watch.found.value)
        f.voice.discard(); until { watch.found.value == found }
    }

    @Test fun recording_marks_stop_and_the_rest_follows() = runBlocking {
        f.installAll()
        f.controller.sourceFactory = { app.talkto.speech.DemoSource(speechMs = 1200, pauseMs = 400) }
        assertFalse(app.talkto.meeting.MeetingMic.busy)
        // the service is what calls begin(); here the test does, so no real service or microphone is needed
        setPlan(); assertTrue(f.controller.begin()); assertTrue(app.talkto.meeting.MeetingMic.busy)
        val id = (f.controller.state.value as app.talkto.meeting.MeetingRecording.On).id
        assertFalse(f.voice.requestStart()); assertEquals("one owner of the microphone", VoiceState.Failed(app.talkto.voice.Failure.Meeting), f.voice.state.value)
        until(20_000) { (f.controller.state.value as? app.talkto.meeting.MeetingRecording.On)?.let { it.seconds >= 4 } == true }; f.controller.mark("the price"); Thread.sleep(300)
        f.controller.stop(); until { f.controller.state.value == app.talkto.meeting.MeetingRecording.Idle }
        val m = f.repo.get(id)!!
        assertEquals(MeetingStatus.Waiting, m.status); assertTrue("${m.durationMs}", m.durationMs in 4000..9000); assertEquals("the price", m.marks.single().note)
        assertFalse(app.talkto.meeting.MeetingMic.busy); assertTrue(f.work.drain()); assertEquals(MeetingStatus.Ready, f.repo.get(id)!!.status)
    }

    @Test fun nothing_is_left_of_a_meeting_deleted_while_its_sound_is_made_smaller() = runBlocking {
        f.installAll(); val dir = f.fx.files.resolve("meetings"); val id = meeting { copy(uid = "gone", audioPath = f.wav(900, "gone")) }; val other = meeting { copy(uid = "gone2", audioPath = f.wav(12, "gone2")) }
        val work = launch(kotlinx.coroutines.Dispatchers.Default) { f.work.drain() }
        until(60_000) { dir.list()!!.any { it == "gone.m4a.part" } }
        f.controller.delete(id); work.join()
        assertEquals("nothing of it", emptyList<String>(), dir.list()!!.filter { it.startsWith("gone.") }); assertEquals(MeetingStatus.Ready, f.repo.get(other)!!.status)
        // talkto was stopped before the last file went away
        f.fx.files.resolve("meetings/lost.m4a").writeText("x"); f.controller.recover()
        assertEquals(listOf("gone2.m4a"), dir.list()!!.toList())
    }

    @Test fun a_recording_cut_off_by_a_crash_is_found_again() = runBlocking {
        val path = f.wav(6, "cut")
        // the header still says the recording is empty, as it does until the end
        java.io.RandomAccessFile(f.fx.files.resolve(path), "rw").use { it.write(app.talkto.model.Wav.header(0)) }
        val id = f.repo.create(Meeting(uid = "cut", createdAt = 1, audioPath = path, status = MeetingStatus.Recording))
        val empty = f.repo.create(Meeting(uid = "none", createdAt = 1, audioPath = "meetings/none.wav", status = MeetingStatus.Recording))
        f.controller.recover()
        assertEquals(MeetingStatus.Waiting to 6000L, f.repo.get(id)!!.let { it.status to it.durationMs }); assertNull(f.repo.get(empty))
    }

    private fun setPlan() { val p = f.controller.javaClass.getDeclaredField("plan"); p.isAccessible = true; p.set(f.controller, app.talkto.meeting.MeetingController.Plan(language = "en")) }
    private fun until(ms: Long = 5000, ok: () -> Boolean) { val end = System.currentTimeMillis() + ms; while (!ok()) { if (System.currentTimeMillis() > end) fail("not in time"); Thread.sleep(50) } }
}
