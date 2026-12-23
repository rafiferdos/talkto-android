package app.talkto.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.model.NoteFilter
import app.talkto.model.NoteView
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeSelectionTest {
    @get:Rule val compose = createComposeRule()
    private val fx = HomeFixture()
    @After fun tearDown() = fx.close()

    private fun select(title: String) = compose.onNodeWithText(title).performTouchInput { longClick() }

    @Test fun a_long_press_selects_a_card_and_more_taps_add_to_the_selection() {
        fx.note("A"); fx.note("B"); fx.note("C")
        fx.show(compose)
        compose.waitForText("A")
        select("A")
        compose.waitForText("1 selected")
        compose.onNodeWithText("B").performClick()          // while selecting, a tap toggles instead of opening
        compose.waitForText("2 selected")
        assertEquals(null, fx.opened)
        compose.onNodeWithContentDescription("Clear selection").performClick()
        compose.waitUntilGone("2 selected")
    }

    @Test fun select_all_selects_every_visible_note() {
        fx.note("A"); fx.note("B"); fx.note("C")
        fx.show(compose)
        compose.waitForText("A")
        select("A")
        compose.onNodeWithContentDescription("More").performClick()
        compose.onNodeWithText("Select all").performClick()
        compose.waitForText("3 selected")
    }

    @Test fun pinning_the_selection_moves_it_into_the_pinned_section() {
        fx.note("A"); fx.note("B")
        fx.show(compose)
        compose.waitForText("A")
        select("A")
        compose.onNodeWithContentDescription("Pin").performClick()
        compose.waitForText("Pinned")
        assertTrue(runBlocking { fx.repo.query(NoteFilter()) }.first { it.title == "A" }.pinned)
    }

    @Test fun archiving_shows_an_undo_and_undo_brings_the_note_back_pinned_as_before() {
        val n = fx.note("Keep me") { copy(pinned = true) }
        fx.show(compose)
        compose.waitForText("Keep me")
        select("Keep me")
        compose.onNodeWithContentDescription("Archive").performClick()
        compose.waitForText("Note archived")
        compose.waitUntilGone("Keep me")
        compose.onNodeWithText("Undo").performClick()
        compose.waitForText("Keep me")
        val back = runBlocking { fx.repo.get(n.id)!! }
        assertTrue(back.pinned); assertFalse(back.archived)
    }

    @Test fun trashing_two_notes_says_so_in_the_plural_and_undo_restores_both() {
        fx.note("A"); fx.note("B")
        fx.show(compose)
        compose.waitForText("A")
        select("A"); compose.onNodeWithText("B").performClick()
        compose.onNodeWithContentDescription("Move to trash").performClick()
        compose.waitForText("2 notes moved to the trash")
        compose.onNodeWithText("Undo").performClick()
        compose.waitForText("A"); compose.waitForText("B")
        assertEquals(2, runBlocking { fx.repo.query(NoteFilter()) }.size)
    }

    @Test fun a_new_message_replaces_the_pending_undo() {
        fx.note("A"); fx.note("B")
        fx.show(compose)
        compose.waitForText("A")
        select("A"); compose.onNodeWithContentDescription("Move to trash").performClick()
        compose.waitForText("Note moved to the trash")
        select("B"); compose.onNodeWithContentDescription("Archive").performClick()
        compose.waitForText("Note archived")
        compose.waitUntilGone("Note moved to the trash")
        assertEquals(1, compose.onAllNodesWithText("Undo").fetchSemanticsNodes().size)
    }

    @Test fun in_the_trash_the_bar_offers_only_restore_and_delete_forever() {
        val n = fx.note("Gone")
        runBlocking { fx.repo.trash(n.id) }
        fx.show(compose)
        compose.onNodeWithContentDescription("Open navigation drawer").performClick()
        compose.onNodeWithText("Trash").performClick()
        compose.waitForText("Gone")
        compose.onNodeWithText("Empty trash").assertIsDisplayed()   // reachable, unlike on the desktop
        select("Gone")
        compose.onNodeWithContentDescription("Restore").assertIsDisplayed()
        compose.onNodeWithContentDescription("Delete forever").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithContentDescription("Pin").fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithContentDescription("Archive").fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithContentDescription("Colour").fetchSemanticsNodes().size)
    }

    @Test fun delete_forever_asks_first_in_the_singular_and_then_removes_the_note() {
        val n = fx.note("Doomed")
        runBlocking { fx.repo.trash(n.id) }
        fx.show(compose)
        compose.onNodeWithContentDescription("Open navigation drawer").performClick()
        compose.onNodeWithText("Trash").performClick()
        compose.waitForText("Doomed")
        select("Doomed")
        compose.onNodeWithContentDescription("Delete forever").performClick()
        compose.onNodeWithText("Delete this note forever?").assertIsDisplayed()
        compose.onNodeWithText("Delete forever").performClick()
        compose.waitForText("Note deleted")
        assertEquals(0, runBlocking { fx.repo.query(NoteFilter(NoteView.Trash)) }.size)
    }

    @Test fun empty_trash_asks_first_then_clears_everything() {
        val a = fx.note("A"); val b = fx.note("B")
        runBlocking { fx.repo.trash(a.id); fx.repo.trash(b.id) }
        fx.show(compose)
        compose.onNodeWithContentDescription("Open navigation drawer").performClick()
        compose.onNodeWithText("Trash").performClick()
        compose.waitForText("A")
        compose.onNodeWithText("Empty trash").performClick()
        compose.onNodeWithText("Empty the trash?").assertIsDisplayed()
        compose.onAllNodesWithText("Empty trash").onLast().performClick()
        compose.waitForText("Trash emptied")
        compose.waitForText("No notes in the trash")
    }

    @Test fun colouring_the_selection_changes_the_note_colour() {
        val n = fx.note("Paint me")
        fx.show(compose)
        compose.waitForText("Paint me")
        select("Paint me")
        compose.onNodeWithContentDescription("Colour").performClick()
        compose.onNodeWithTag("colour-Teal").performClick()
        compose.waitUntil(5_000) { runBlocking(kotlinx.coroutines.Dispatchers.IO) { fx.repo.get(n.id)!!.color } == "Teal" }
    }

    @Test fun duplicate_makes_a_copy_titled_with_copy_and_no_recording() {
        val n = fx.note("Original", "text") { copy(audioPath = "audio/x.wav", color = "Blue", bodyHtml = "<p><b>text</b></p>", enrichText = "[happy] text", tone = "happy") }
        fx.show(compose)
        compose.waitForText("Original")
        select("Original")
        compose.onNodeWithContentDescription("More").performClick()
        compose.onNodeWithText("Make a copy").performClick()
        compose.waitForText("Original (copy)")
        val copy = runBlocking { fx.repo.query(NoteFilter()) }.first { it.title == "Original (copy)" }
        assertEquals(listOf("<p><b>text</b></p>", "[happy] text", "happy"), listOf(copy.bodyHtml, copy.enrichText, copy.tone))
        assertEquals(null, copy.audioPath); assertEquals("Blue", copy.color); assertEquals("text", copy.body)
        assertTrue(copy.id != n.id)
    }

    @Test fun copy_text_formats_a_checklist_with_ticked_and_open_boxes() {
        val n = fx.list("Groceries", "milk", "eggs", done = 1)
        assertEquals("Groceries\n☑ milk\n☐ eggs", app.talkto.ui.home.HomeViewModel.plainText(n))
    }
}
