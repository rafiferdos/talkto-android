package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class NoteTapeTest {
    private val day = LocalDate.of(2026, 12, 23)
    private fun notes(vararg perDay: Int) = perDay.flatMapIndexed { d, n -> List(n) { TapeNote(d * 1000L + it, day.minusDays(d.toLong()), 40, null, null) } }

    @Test fun no_note_and_one_note() {
        val none = NoteTape.of(emptyList(), 300f); assertEquals(-1, none.nearest(10f)); assertEquals(0, none.x.size)
        val one = NoteTape.of(notes(1), 300f); assertEquals(NoteTape.WIDE / 2, one.x[0], 0.01f); assertEquals(0, one.nearest(290f))
    }

    @Test fun a_few_notes_start_at_the_left_and_days_are_apart() {
        val t = NoteTape.of(notes(3, 2), 300f)
        assertEquals(NoteTape.WIDE, t.x[1] - t.x[0], 0.01f)
        assertTrue(t.x[3] - t.x[2] > NoteTape.WIDE * 2, "a new day is further away")
        assertTrue(t.end < 60f, "five notes do not fill the strip")
    }

    @Test fun many_notes_stay_inside_and_in_order() {
        for (n in listOf(60, 200, 2000)) {
            val t = NoteTape.of(notes(*IntArray(n / 10) { 10 }), 340f)
            assertTrue(t.x.first() >= 0f && t.x.last() <= 341.5f, "$n notes")
            assertTrue((1 until t.x.size).all { t.x[it] >= t.x[it - 1] }, "$n notes in order")
            val places = t.x.distinct().sorted()
            assertTrue(places.zipWithNext { a, b -> b - a }.min() >= NoteTape.NARROW - 0.01f, "$n strokes are at least ${NoteTape.NARROW} apart")
        }
    }

    @Test fun the_nearest_stroke_and_only_among_the_matches() {
        val t = NoteTape.of(notes(10), 300f)
        assertEquals(4, t.nearest(t.x[4] + 1f)); assertEquals(0, t.nearest(-20f)); assertEquals(9, t.nearest(900f))
        assertEquals(7, t.nearest(t.x[4], setOf(0, 7)::contains)); assertEquals(-1, t.nearest(5f) { false })
    }

    @Test fun pinned_notes_come_first_only_where_the_list_does_so() {
        fun note(id: Long, days: Long, pin: Boolean) = Note.blank(NoteKind.Text).copy(id = id, title = "abc", body = "de", pinned = pin, updatedAt = Instant.parse("2026-12-23T10:00:00Z").minusSeconds(days * 86_400))
        val list = listOf(note(1, 0, false), note(2, 1, true), note(3, 1, false))
        val utc = ZoneId.of("UTC")
        val home = NoteTape.notesOf(list, true, utc)
        assertEquals(listOf(2L, 1L, 3L), home.map { it.id }); assertEquals(null, home[0].day); assertEquals(day, home[1].day); assertEquals(5, home[0].length)
        assertEquals(listOf(1L, 2L, 3L), NoteTape.notesOf(list, false, utc).map { it.id })
    }

    @Test fun a_longer_note_is_taller_and_none_is_invisible() {
        assertEquals(0.2f, NoteTape.height(0), 0.001f); assertTrue(NoteTape.height(20) < NoteTape.height(300)); assertEquals(1f, NoteTape.height(9000), 0.001f)
    }
}
