package app.talkto.ui

import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.data.DictationRepository
import app.talkto.design.LocalReducedMotion
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeSettings
import app.talkto.model.LiveSegment
import app.talkto.model.LiveTranscript
import app.talkto.model.OrbLook
import app.talkto.speech.DemoSource
import app.talkto.speech.FakeSpeechEngine
import app.talkto.speech.ModelStore
import app.talkto.ui.live.LiveContent
import app.talkto.ui.live.LiveScreen
import app.talkto.ui.live.LiveViewModel
import app.talkto.ui.settings.SettingsRepository
import app.talkto.voice.VoiceController
import app.talkto.voice.VoiceState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 0.7 P5: the pencil on the paused live page, the edit field, and a whole recording that is edited in the middle. */
@RunWith(AndroidJUnit4::class)
class LiveEditTest {
    @get:Rule val rule = createComposeRule()
    private val fx = HomeFixture()

    private val angry = LiveSegment.of("I am so angry about this", "[Angry]I am so angry about this[/Angry]")
    private val edits = mutableListOf<String>()
    private var resumed = 0
    private var allowEdit = true

    private fun show(state: VoiceState, pending: Int = 0, live: LiveTranscript = LiveTranscript(listOf(angry))) {
        rule.setContent {
            TalktoTheme(ThemeSettings(dynamicColor = false)) {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    LiveContent(
                        state, live, 44f, {}, OrbLook.paletteOf("siri"), false, false, {}, {}, { resumed++ }, {}, {}, {}, {},
                        pending = pending, onEditStart = { allowEdit }, onEdit = { edits += it },
                    )
                }
            }
        }
    }

    private fun present(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    @Test fun the_pencil_exists_only_while_paused() {
        show(VoiceState.Recording(3))
        assertTrue(!present("live-edit"))
    }

    @Test fun the_pencil_shows_in_a_pause_and_opens_the_field_with_the_text_so_far() {
        show(VoiceState.Recording(3, paused = true))
        rule.onNodeWithTag("live-edit").assertIsEnabled().performClick()
        rule.onNodeWithTag("live-edit-field").assertExists()
        rule.onNodeWithText("Editing").assertExists()
        rule.onNodeWithTag("live-edit-field").assertTextEquals("I am so angry about this")
        assertTrue("the pencil gives way to Done", !present("live-edit") && present("live-edit-done"))
    }

    @Test fun while_sentences_are_pending_the_pencil_waits_with_a_spinner() {
        show(VoiceState.Recording(3, paused = true), pending = 1)
        rule.onNodeWithTag("live-edit").assertIsNotEnabled()
        rule.onNodeWithTag("live-pending").assertExists()
    }

    @Test fun typing_is_reported_on_every_change_and_done_goes_back_to_the_paused_page() {
        show(VoiceState.Recording(3, paused = true))
        rule.onNodeWithTag("live-edit").performClick()
        rule.onNodeWithTag("live-edit-field").performTextReplacement("I am calm now")
        rule.waitForIdle()
        assertEquals("I am calm now", edits.last())
        rule.onNodeWithTag("live-edit-done").performClick()
        rule.onNodeWithTag("live-edit-field").assertDoesNotExist()
        rule.onNodeWithText("Paused").assertExists()
        assertEquals(0, resumed)
        assertTrue(present("live-edit"))
    }

    @Test fun resume_commits_the_edit_and_resumes() {
        show(VoiceState.Recording(3, paused = true))
        rule.onNodeWithTag("live-edit").performClick()
        rule.onNodeWithTag("live-edit-field").performTextReplacement("Resumed after this")
        rule.onNodeWithTag("live-resume").performClick()
        assertEquals("Resumed after this", edits.last())
        assertEquals(1, resumed)
    }

    @Test fun a_refused_edit_leaves_the_page_as_it_was() {
        allowEdit = false
        show(VoiceState.Recording(3, paused = true))
        rule.onNodeWithTag("live-edit").performClick()
        rule.onNodeWithTag("live-edit-field").assertDoesNotExist()
    }

    /** The whole path on the real controller: record, pause, edit, resume, finish; the note is the edit plus the new words. */
    @Test fun a_recording_edited_in_the_middle_ends_as_the_edit_plus_the_new_words() {
        val engine = FakeSpeechEngine(script = FakeSpeechEngine.DEMO_SCRIPT, pauseMs = 40)
        val c = VoiceController(fx.context, fx.repo, DictationRepository(fx.db), fx.files, engine, ModelStore(fx.context)).also {
            it.sourceFactory = { DemoSource(speechMs = 1200, pauseMs = 1000) }
        }
        val vm = LiveViewModel(c, SettingsRepository(fx.context), ModelStore(fx.context), engine)
        var opened: Long? = null
        rule.setContent {
            TalktoTheme(ThemeSettings(dynamicColor = false)) {
                CompositionLocalProvider(LocalReducedMotion provides true) { LiveScreen({}, { id, _ -> opened = id }, {}, vm) }
            }
        }
        c.beginRecording()
        rule.waitUntil(20_000) { c.live.value.segments.isNotEmpty() }
        rule.onNodeWithTag("live-pause").performClick()
        rule.waitUntil(10_000) { c.pendingCount.value == 0 && present("live-edit") && runCatching { rule.onNodeWithTag("live-edit").assertIsEnabled() }.isSuccess }
        rule.onNodeWithTag("live-edit").performClick()
        rule.waitUntil(5_000) { present("live-edit-field") }
        rule.onNodeWithTag("live-edit-field").performTextReplacement("What I really meant.")
        rule.onNodeWithTag("live-edit-done").performClick()
        assertEquals("What I really meant.", c.live.value.head!!.text)
        // resume by the button's click action: a touch here failed now and then, most likely because the closing keyboard was still moving the button
        rule.onNodeWithTag("live-pause").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(20_000) { c.live.value.later.isNotEmpty() }
        val expected = c.live.value.noteText()
        rule.onNodeWithTag("live-done").performClick()
        rule.waitUntil(20_000) { opened != null }
        val body = runBlocking { fx.repo.get(opened!!)!!.body }
        assertEquals(expected, body)
        assertTrue(body, body.startsWith("What I really meant. "))
        assertNotNull(c)
    }
}
