package app.talkto.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeSearchTest {
    @get:Rule val compose = createComposeRule()
    private val fx = HomeFixture()
    @After fun tearDown() = fx.close()

    private fun seed() {
        fx.note("Trip", "book the hotel")
        fx.list("Shopping", "oat milk") 
        fx.note("Coloured") { copy(color = "Red") }
        fx.note("With picture") { copy(images = listOf("images/a.jpg")) }
        fx.note("Spoken", "hello") { copy(audioPath = "audio/a.wav") }
    }

    @Test fun typing_narrows_the_cards_to_notes_that_match_every_word() {
        seed(); fx.show(compose)
        compose.waitForText("Trip")
        compose.onNodeWithTag("search").performTextInput("hotel trip")
        compose.waitUntilGone("Shopping")
        compose.waitForText("Trip"); compose.onNodeWithText("Trip").assertIsDisplayed()
    }

    @Test fun search_finds_text_inside_a_checklist_item() {
        seed(); fx.show(compose)
        compose.waitForText("Trip")
        compose.onNodeWithTag("search").performTextInput("oat")
        compose.waitUntilGone("Trip")
        compose.waitForText("Shopping"); compose.onNodeWithText("Shopping").assertIsDisplayed()
    }

    @Test fun no_match_says_so_and_clearing_brings_everything_back() {
        seed(); fx.show(compose)
        compose.waitForText("Trip")
        compose.onNodeWithTag("search").performTextInput("zzzz")
        compose.waitForText("No matching notes")
        compose.onNodeWithText("Try other words, or turn off a filter.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Clear search").performClick(); compose.onNodeWithTag("search-close").performClick()
        compose.waitForText("Trip")
    }

    @Test fun the_lists_chip_keeps_only_checklists() {
        seed(); fx.show(compose)
        compose.waitForText("Trip")
        compose.onNodeWithTag("search").performClick(); compose.onNodeWithTag("find-lists").performClick()
        compose.waitUntilGone("Trip")
        compose.waitForText("Shopping"); compose.onNodeWithText("Shopping").assertIsDisplayed()
        compose.onNodeWithTag("chip-lists").performClick(); compose.onNodeWithTag("search-close").performClick()   // off again, and out of the search
        compose.waitForText("Trip")
    }

    @Test fun the_voice_and_images_chips_filter_by_what_a_note_holds() {
        seed(); fx.show(compose)
        compose.waitForText("Trip")
        compose.onNodeWithTag("search").performClick(); compose.onNodeWithTag("find-voice").performClick()
        compose.waitUntilGone("Trip")
        compose.waitForText("Spoken"); compose.onNodeWithText("Spoken").assertIsDisplayed()
        compose.onNodeWithTag("chip-images").performClick()
        compose.onNodeWithTag("chip-voice").performClick()
        compose.waitUntilGone("Spoken")
        compose.waitForText("With picture"); compose.onNodeWithText("With picture").assertIsDisplayed()
    }

    @Test fun the_colour_chip_filters_by_a_chosen_colour() {
        seed(); fx.show(compose)
        compose.waitForText("Trip")
        compose.onNodeWithTag("search").performClick(); compose.onNodeWithTag("find-colour-Red").performClick()
        compose.waitUntilGone("Trip")
        compose.waitForText("Coloured"); compose.onNodeWithText("Coloured").assertIsDisplayed()
    }
}
