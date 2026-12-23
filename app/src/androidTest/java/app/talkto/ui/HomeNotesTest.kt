package app.talkto.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.model.NoteKind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeNotesTest {
    @get:Rule val compose = createComposeRule()
    private val fx = HomeFixture()
    @After fun tearDown() = fx.close()

    @Test fun an_empty_home_says_where_notes_will_appear() {
        fx.show(compose)
        compose.waitForText("Say your first note")
    }

    @Test fun notes_and_checklists_show_as_cards_with_their_text_and_open_work() {
        fx.note("Trip", "book the hotel")
        val groceries = fx.list("Groceries", "milk", "eggs", "bread", done = 1)
        fx.show(compose)
        compose.waitForText("Trip")
        compose.onNodeWithText("book the hotel", substring = true).assertIsDisplayed()
        compose.onNodeWithText("eggs").assertIsDisplayed()          // an open item is on the card
        compose.onNodeWithText("1 completed item").assertIsDisplayed()   // the ticked one is counted, not listed
        compose.onNodeWithText("Groceries").performClick()
        compose.waitUntil(3_000) { fx.opened != null }
        assertEquals(groceries.id, fx.opened)
    }

    @Test fun pinned_notes_get_their_own_section_above_the_others() {
        fx.note("Plain")
        fx.note("Important") { copy(pinned = true) }
        fx.show(compose)
        compose.waitForText("Important")
        compose.onNodeWithText("Pinned").assertIsDisplayed()
        compose.onNodeWithText("Today").assertIsDisplayed()
    }

    @Test fun without_pinned_notes_there_are_no_section_headers() {
        fx.note("Only")
        fx.show(compose)
        compose.waitForText("Only")
        assertEquals(0, compose.onAllNodesWithTextCount("Others"))
    }

    @Test fun the_view_toggle_switches_between_grid_and_list() {
        fx.note("One"); fx.note("Two")
        fx.show(compose)
        compose.waitForText("One")
        compose.onNodeWithTag("search-filters").performClick()
        compose.onNodeWithTag("filter-row").performScrollToNode(hasTestTag("chip-compact")); compose.onNodeWithTag("chip-compact").assertIsNotSelected().performClick().assertIsSelected()
        compose.onNodeWithTag("chip-compact").performClick().assertIsNotSelected()
    }

    @Test fun the_new_note_button_offers_a_note_or_a_list() {
        fx.show(compose)
        compose.onNodeWithContentDescription("Open navigation drawer").performClick()
        compose.onNodeWithTag("new-list").performClick()
        compose.waitUntil(3_000) { fx.created != null }
        assertEquals(NoteKind.List to null, fx.created)
    }

    @Test fun the_dock_s_right_button_opens_the_tasks_page() {   // 0.7 P8
        fx.show(compose)
        compose.onNodeWithTag("open-tasks").performClick()
        compose.waitUntil(3_000) { fx.tasksOpened }
    }

    @Test fun a_note_made_inside_a_label_view_carries_that_label() {
        fx.note("x") { copy(labels = listOf("work")) }
        fx.show(compose)
        compose.waitForText("x")
        compose.onNodeWithContentDescription("Open navigation drawer").performClick()
        compose.onNodeWithTag("drawer-label-work").performClick()
        compose.onNodeWithTag("new-text").performClick()
        compose.waitUntil(3_000) { fx.created != null }
        assertEquals(NoteKind.Text to "work", fx.created)
    }

    @Test fun archive_and_trash_views_have_their_own_empty_messages() {
        fx.show(compose)
        compose.onNodeWithContentDescription("Open navigation drawer").performClick()
        compose.onNodeWithText("Archive").performClick()
        compose.waitForText("Your archived notes appear here")
        compose.onNodeWithContentDescription("Open navigation drawer").performClick()
        compose.onNodeWithText("Trash").performClick()
        compose.waitForText("No notes in the trash")
        compose.onNodeWithText("Notes you delete stay here for 7 days.").assertIsDisplayed()
    }
}

private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(text: String) =
    onAllNodesWithText(text).fetchSemanticsNodes().size
