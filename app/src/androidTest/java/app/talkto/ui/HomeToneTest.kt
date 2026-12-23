package app.talkto.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeToneTest {
    @get:Rule val compose = createComposeRule()
    private val fx = HomeFixture()
    // The mood strip reads the process-wide tone rules; a test that made a SettingsRepository before this one may have left stricter ones.
    private val rulesBefore = app.talkto.model.ToneRules.current
    @org.junit.Before fun everything() { app.talkto.model.ToneRules.current = app.talkto.model.ToneRules.Everything }
    @After fun tearDown() { fx.close(); app.talkto.model.ToneRules.current = rulesBefore }

    private fun seed() {
        fx.note("Plain note", "nothing special")
        fx.note("Furious", "I am so angry") { copy(audioPath = "audio/a.wav", tone = "Angry", enrichText = "[Angry]I am so angry[/Angry]") }
        fx.note("Cheerful", "ha ha") { copy(audioPath = "audio/b.wav", tone = "Laughing", enrichText = "[Laughing]ha ha[/Laughing]") }
    }

    @Test fun picking_a_tone_keeps_only_voice_notes_that_sounded_that_way() {
        seed(); fx.show(compose)
        compose.waitForText("Furious")
        compose.onNodeWithTag("search").performClick(); compose.onNodeWithTag("find-tone-Angry").performClick()
        compose.waitUntilGone("Cheerful")
        compose.waitForText("Furious"); compose.onNodeWithText("Furious").assertIsDisplayed()
        compose.onNodeWithTag("chip-tone").performClick()
        compose.onNodeWithTag("tone-Angry").performClick()   // picking it again clears the filter
        compose.onNodeWithTag("search-close").performClick(); compose.waitForText("Cheerful")
    }

    @Test fun a_toned_voice_note_shows_its_mood_strip_and_a_plain_note_does_not() {
        seed(); fx.show(compose)
        compose.waitForText("Furious")
        compose.onAllNodesWithTag("mood-strip", useUnmergedTree = true).assertCountEquals(2)   // the two toned voice notes; the plain note has none
    }
}
