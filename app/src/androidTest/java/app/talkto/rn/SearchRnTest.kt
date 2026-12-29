package app.talkto.rn

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import app.talkto.model.Note
import app.talkto.model.NoteKind
import app.talkto.model.NoteFilter
import app.talkto.model.NoteItem
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Search on the new Home. It empties the app's notes: emulator only. */
@RunWith(AndroidJUnit4::class)
class SearchRnTest {
    @get:Rule val rn = RnRule()
    private val notes get() = rn.deps.notes()

    @Before @After fun empty() = runBlocking { notes.all().forEach { notes.deletePermanently(it.id) } }

    private fun note(title: String, body: String = "", build: Note.() -> Note = { this }): Note = runBlocking { notes.upsert(Note.blank(NoteKind.Text).copy(title = title, body = body).build()) }
    private val trip by lazy { note("Trip", "book the hotel") }
    private val shopping by lazy { runBlocking { notes.upsert(Note.blank(NoteKind.List).copy(title = "Shopping", items = listOf(NoteItem(0, "oat milk", false)))) } }
    private val coloured by lazy { note("Coloured") { copy(color = "Red") } }
    private val picture by lazy { note("With picture") { copy(images = listOf("images/a.jpg")) } }
    private val spoken by lazy { note("Spoken", "hello") { copy(audioPath = "audio/a.wav") } }

    private fun search() { listOf(trip, shopping, coloured, picture, spoken); rn.open(); card(trip); rn.tap("home-search"); rn.see("search-start") }
    private fun type(words: String) { rn.see("search").text = words }
    private fun card(n: Note) = rn.see("note-${n.id}")
    private fun gone(n: Note) = rn.gone("note-${n.id}")

    @Test fun typing_narrows_the_cards_to_notes_that_match_every_word() {
        search(); type("hotel trip")
        gone(shopping); card(trip); rn.text("1 note found")
    }

    @Test fun search_finds_text_inside_a_checklist_item() {
        search(); type("oat")
        gone(trip); card(shopping)
    }

    @Test fun no_match_says_so_and_clearing_brings_everything_back() {
        search(); type("zzzz")
        rn.text("No matching notes"); rn.text("Try other words, or turn off a filter.")
        rn.tap("search-clear"); rn.see("search-start"); rn.tap("search-close"); card(trip); rn.see("home-toolbar")
    }

    @Test fun the_lists_chip_keeps_only_checklists() {
        search(); rn.tap("find-lists"); gone(trip); card(shopping); rn.see("filter-row")
        rn.tap("chip-lists"); rn.see("search-start"); rn.tap("search-close"); card(trip)   // off again, and out of the search
    }

    @Test fun the_voice_and_images_chips_filter_by_what_a_note_holds() {
        search(); rn.tap("find-voice"); gone(trip); card(spoken)
        rn.tap("chip-images"); rn.text("No matching notes"); rn.tap("chip-voice"); gone(spoken); card(picture)
    }

    @Test fun the_colour_chip_filters_by_a_chosen_colour() {
        search(); rn.tap("find-colour-Red"); gone(trip); card(coloured)
    }

    @Test fun a_bangla_word_is_found_and_marked_whole() {
        val bangla = note("বাজার", "আজ বাংলাদেশে অনেক বৃষ্টি হচ্ছে")
        search(); type("বৃষ্টি")
        gone(trip); card(bangla)
        val from = bangla.body.indexOf("বৃষ্টি")
        assertEquals(listOf(listOf(from, from + "বৃষ্টি".length)), places(bangla.body, listOf("বৃষ্টি")))
        assertEquals("overlapping words make one mark", listOf(listOf(0, 4), listOf(5, 7)), places("abcd ab", listOf("abc", "bcd", "ab")))
    }

    @Test fun typing_fast_never_loses_a_letter() {
        search(); rn.type("the hotel"); rn.type(" book")
        assertEquals("the hotel book", rn.see("search").text.lowercase())   // the keyboard may capitalise the first letter
        card(trip); gone(shopping)
    }

    @Test fun there_is_no_hidden_filter_after_leaving() {
        search(); rn.tap("find-voice"); gone(trip); type("hello"); card(spoken)
        rn.leave(); rn.see("home-toolbar"); rn.gone("search"); card(trip); card(shopping)
        rn.tap("home-search"); rn.see("search-start")
        assertTrue(rn.device.findObject(By.res("filter-row")) == null)
        assertEquals("", rn.see("search").text.takeIf { it != "Search your notes" }.orEmpty())
    }
}
