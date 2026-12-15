package app.talkto.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.data.DictationRepository
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeSettings
import app.talkto.ui.history.WordListScreen
import app.talkto.ui.history.WordListViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WordListTest {
    @get:Rule val compose = createComposeRule()
    private val fx = HomeFixture()
    private val dict = DictationRepository(fx.db)

    @Test fun a_fix_can_be_added_and_a_duplicate_is_refused_with_a_reason() {
        compose.setContent { TalktoTheme(ThemeSettings(dynamicColor = false)) { WordListScreen(onBack = {}, vm = WordListViewModel(dict)) } }
        compose.onNodeWithTag("word-add").performClick()
        compose.onNodeWithTag("word-find").performTextInput("kitten asr")
        compose.onNodeWithTag("word-replace").performTextInput("Kitten-ASR")
        compose.onNodeWithTag("word-save").performClick()
        compose.waitForText("→ Kitten-ASR", 5_000)
        compose.onNodeWithTag("word-add").performClick()
        compose.onNodeWithTag("word-find").performTextInput("KITTEN ASR")
        compose.onNodeWithTag("word-save").performClick()
        compose.waitForText("'KITTEN ASR' is already in the word list.", 5_000)
        assertEquals(1, runBlocking { dict.words() }.size)
    }
}
