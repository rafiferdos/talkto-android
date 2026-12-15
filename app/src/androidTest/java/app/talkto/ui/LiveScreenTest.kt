package app.talkto.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import app.talkto.design.LocalReducedMotion
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.design.ThemeSettings
import app.talkto.design.TalktoTheme
import app.talkto.model.LiveSegment
import app.talkto.model.LiveTranscript
import app.talkto.model.OrbLook
import app.talkto.ui.live.LiveContent
import app.talkto.voice.VoiceState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LiveScreenTest {
    @get:Rule val rule = createComposeRule()

    private val angry = LiveSegment.of("I am so angry", "[Angry]I am so angry[/Angry]")
    private val laugh = LiveSegment.of("that is funny", "[Laughing]that is funny[/Laughing]")
    private var done = 0; private var paused = 0; private var resumed = 0; private var discarded = 0; private var models = 0

    private fun show(state: VoiceState, live: LiveTranscript = LiveTranscript(), toneHint: Boolean = false) {
        rule.setContent {
            TalktoTheme(ThemeSettings(dynamicColor = false)) {
                // The shaders animate forever; with reduced motion they stop after two frames, so the test can go idle.
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    LiveContent(state, live, 44f, {}, OrbLook.paletteOf("siri"), toneHint, false, { done++ }, { paused++ }, { resumed++ }, { discarded++ }, {}, { models++ }, {})
                }
            }
        }
    }

    @Test fun an_empty_page_invites_you_to_speak() {
        show(VoiceState.Recording(0, 0f))
        rule.onNodeWithText("Start speaking…").assertExists()
    }

    @Test fun settled_sentences_and_the_one_being_spoken_flow_as_one_paragraph() {
        show(VoiceState.Recording(7, 0.2f), LiveTranscript(listOf(angry, laugh), partial = "and then"))
        // One text node holds every sentence and the open one: a new sentence never starts a new line by itself.
        rule.onAllNodesWithTag("tone-paragraph").assertCountEquals(1)
        rule.onNodeWithTag("tone-paragraph").assertTextContains("I am so angry", substring = true)
        rule.onNodeWithTag("tone-paragraph").assertTextContains("that is funny", substring = true)
        rule.onNodeWithTag("tone-paragraph").assertTextContains("and then", substring = true)
    }

    @Test fun a_toned_sentence_is_highlighted_in_place_and_a_plain_one_is_not() {
        val calm = LiveSegment.of("all is fine", "[Calm]all is fine[/Calm]")
        show(VoiceState.Recording(7, 0.2f), LiveTranscript(listOf(angry, laugh, calm)))
        rule.onNodeWithTag("tone-paragraph").assertTextContains("all is fine", substring = true)
        rule.onNode(androidx.compose.ui.test.SemanticsMatcher.expectValue(app.talkto.design.ToneSpansKey, listOf("Angry", "Laughing"))).assertExists()
    }

    @Test fun the_buttons_do_what_they_say() {
        show(VoiceState.Recording(3, 0.1f), LiveTranscript(listOf(angry)))
        rule.onNodeWithTag("live-pause").performClick(); assertEquals(1, paused)
        rule.onNodeWithTag("live-done").performClick(); assertEquals(1, done)
        rule.onNodeWithTag("live-discard").performClick()
        assertEquals("asks first", 0, discarded)
        rule.onNodeWithTag("live-discard-confirm").performClick(); assertEquals(1, discarded)
    }

    @Test fun a_paused_recording_offers_resume() {
        show(VoiceState.Recording(3, 0f, paused = true))
        rule.onNodeWithText("Paused").assertExists()
        rule.onNodeWithTag("live-pause").performClick(); assertEquals(1, resumed); assertEquals(0, paused)
    }

    @Test fun nothing_can_be_pressed_while_transcribing() {
        show(VoiceState.Transcribing, LiveTranscript(listOf(angry)))
        rule.onNodeWithText("Transcribing…").assertExists()
        rule.onNodeWithTag("live-done").assertIsNotEnabled()
        rule.onNodeWithTag("live-discard").assertIsNotEnabled()
    }

    @Test fun a_model_without_tone_gets_a_hint_that_leads_to_models() {
        show(VoiceState.Recording(1, 0f), toneHint = true)
        rule.onNodeWithText("Models").performClick(); assertEquals(1, models)
    }
}
