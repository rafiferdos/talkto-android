package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MeetingSearchTest {
    private val m = Meeting(uid = "a", title = "Launch planning", createdAt = 0, app = "Phone", notes = "ask about the lease", names = mapOf(0 to "Mina"),
        summary = MeetingSummary(listOf(SummarySentence("One price for everybody."), SummarySentence("The review comes first.")), listOf(SummaryItem(LineKind.Action, "Send the draft", who = "Omar"))))

    @Test fun every_place_whatever_the_capitals() {
        assertEquals(listOf(0..4, 10..14), MeetingSearch.places("Price and price", " price ")); assertEquals(emptyList<IntRange>(), MeetingSearch.places("Price", " "))
        assertEquals(listOf(0..2), MeetingSearch.places("দাম কত", "দাম"))
    }

    @Test fun the_row_shows_its_name_and_first_sentence_only() {
        assertTrue(MeetingSearch.shows(m, "LAUNCH")); assertTrue(MeetingSearch.shows(m, "one price")); assertFalse(MeetingSearch.shows(m, "review"))
        assertFalse(MeetingSearch.shows(m, "phone"), "the call's name is not on a row that has a title"); assertTrue(MeetingSearch.shows(m.copy(title = ""), "phone"))
    }

    @Test fun anything_else_gives_its_words() {
        assertEquals("The review comes first.", MeetingSearch.reason(m, "review", null)); assertEquals("ask about the lease", MeetingSearch.reason(m, "lease", null))
        assertEquals("Omar", MeetingSearch.reason(m, "omar", null)); assertEquals("we keep the old rate", MeetingSearch.reason(m, "rate", "we keep the old rate"))
        assertNull(MeetingSearch.reason(m, "overview", null), "a word of the file format is no reason")
    }

    @Test fun a_long_line_starts_near_the_words() {
        val long = "First we talked for quite a while about the weather and then about the budget for spring"
        val cut = MeetingSearch.cut(long, "budget"); assertTrue(cut.startsWith("…") && cut.endsWith("the budget for spring") && cut.length < 60, cut)
        assertEquals("the budget", MeetingSearch.cut("the budget", "budget"))
    }
}
