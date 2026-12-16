package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** 0.7 P5: the edited head of a paused live transcript, and the tags written back for it. */
class LiveEditTest {
    private val angry = LiveSegment.of("I am so angry about this", "[Angry]I am so angry about this[/Angry]")
    private val laugh = LiveSegment.of("that is really truly hilarious to me", "[Laughing]that is really truly hilarious to me[/Laughing]")

    private fun spoken(vararg s: LiveSegment) = s.fold(LiveTranscript()) { t, x -> t + x }

    /** What the controller does when the user edits: tags are carried over to the new words and written as one string. */
    private fun edit(t: LiveTranscript, text: String, sampleEnd: Long = 1000) =
        t.copy(head = EditedHead(text, AnnotatedTranscript.serialize(ToneAnchor.anchor(t.noteEnrich(), text), text), t.segments.size, sampleEnd))

    @Test fun serialize_is_the_inverse_of_anchor() {
        val text = "I am so angry about this. Then I typed more."
        val spans = ToneAnchor.anchor("[Angry]I am so angry about this.[/Angry]", text)
        assertEquals(listOf(ToneSpan(0, 25, "Angry")), spans)
        val tags = AnnotatedTranscript.serialize(spans, text)
        assertEquals("[Angry]I am so angry about this.[/Angry] Then I typed more.", tags)
        assertEquals(spans, ToneAnchor.anchor(tags, text))
        assertEquals(text, AnnotatedTranscript.parse(tags, ToneRules.Everything).plainText())
    }

    @Test fun serialize_keeps_two_tones_and_plain_gaps_in_order() {
        val text = "I am so angry. Fine then. that is funny to me"
        val tags = "[Angry]I am so angry.[/Angry] Fine then. [Laughing]that is funny to me[/Laughing]"
        val spans = ToneAnchor.anchor(tags, text)
        assertEquals(tags, AnnotatedTranscript.serialize(spans, text))
        assertEquals(spans, ToneAnchor.anchor(AnnotatedTranscript.serialize(spans, text), text))
    }

    @Test fun serialize_never_lets_typed_brackets_become_tags_and_keeps_typed_parentheses() {
        val text = "call (mom) [Angry] now"
        val tags = AnnotatedTranscript.serialize(listOf(ToneSpan(0, text.length, "Sad")), text)
        assertEquals("[Sad]call (mom) Angry now[/Sad]", tags)
        val runs = ToneRuns.of(tags)
        assertEquals(1, runs.size)           // no second run: "[Angry]" did not turn into a tag
        assertEquals("Sad", runs.single().tone)
        assertEquals(listOf(ToneSpan(0, text.length, "Sad")), ToneAnchor.anchor(tags, text))   // the typed words still line up
    }

    @Test fun serialize_without_spans_is_the_text() {
        assertEquals("just words", AnnotatedTranscript.serialize(emptyList(), "just words"))
    }

    @Test fun a_sentence_spoken_after_the_edit_does_not_remove_it() {
        val edited = edit(spoken(angry), "I am very angry about this, really.")
        val t = edited + laugh
        assertEquals("I am very angry about this, really.", t.head!!.text)
        assertEquals("I am very angry about this, really. that is really truly hilarious to me", t.noteText())
        assertEquals(listOf(laugh), t.later)
    }

    @Test fun the_edit_is_the_text_exactly_and_covers_no_later_words_when_nothing_follows() {
        val t = edit(spoken(angry, laugh), "My own words.\nOn two lines.")
        assertEquals("My own words.\nOn two lines.", t.noteText())
        assertFalse(t.isEmpty)
        assertTrue(t.later.isEmpty())
    }

    @Test fun deleting_everything_is_still_an_edit_not_an_empty_recording() {
        val t = edit(spoken(angry), "")
        assertFalse(t.isEmpty)
        assertEquals("", t.noteText())
        assertEquals("that is really truly hilarious to me", (t + laugh).noteText())
    }

    @Test fun tags_follow_the_words_that_are_still_there() {
        val t = edit(spoken(angry, laugh), "I am so angry about this indeed that is really truly hilarious to me")
        assertEquals("Angry", ToneRuns.of(t.noteEnrich()).first().tone)
        assertEquals(listOf("Angry", "Laughing"), ToneAnchor.anchor(t.noteEnrich(), t.noteText()).map { it.tone })
        assertEquals("Angry", t.dominantTone())
    }

    @Test fun a_second_edit_starts_from_the_first_head_plus_what_was_said_since() {
        val first = edit(spoken(angry), "I am furious about this")
        val t = first + laugh
        assertEquals("I am furious about this that is really truly hilarious to me", t.noteText())
        val second = edit(t, "I am furious about this and that is really truly hilarious to me")
        assertEquals(2, second.head!!.coversSegments)
        assertEquals("I am furious about this and that is really truly hilarious to me", second.noteText())
        // the tones of the first head and of the sentence spoken after it both survive the second edit
        assertEquals(listOf("Angry", "Laughing"), second.tones().map { it.tone })
        assertTrue(second.later.isEmpty())
    }

    @Test fun pieces_show_the_head_with_its_tones_then_the_later_sentences() {
        val t = edit(spoken(angry), "I am so angry about this. Then I typed more.") + laugh
        assertEquals(
            listOf(ToneRun("I am so angry about this.", "Angry"), ToneRun("Then I typed more.", null), ToneRun("that is really truly hilarious to me", "Laughing")),
            t.pieces(),
        )
    }

    @Test fun tones_line_up_with_the_text_the_field_shows() {
        val t = edit(spoken(angry), "I am so angry about this. Then I typed more.") + laugh
        val text = t.noteText()
        val s = t.tones()
        assertEquals("I am so angry about this.", text.substring(s[0].start, s[0].end))
        assertEquals("that is really truly hilarious to me", text.substring(s[1].start, s[1].end))
    }

    @Test fun without_a_head_nothing_changed() {
        val t = spoken(angry, laugh)
        assertNull(t.head)
        assertEquals("I am so angry about this that is really truly hilarious to me", t.noteText())
        assertEquals(listOf(ToneRun(angry.text, "Angry"), ToneRun(laugh.text, "Laughing")), t.pieces())
    }

    @Test fun runs_cut_text_along_spans() {
        assertEquals(
            listOf(ToneRun("a b", null), ToneRun("c d", "Sad"), ToneRun("e", null)),
            ToneAnchor.runs("a b c d e", listOf(ToneSpan(4, 7, "Sad"))),
        )
        assertEquals(emptyList<ToneRun>(), ToneAnchor.runs("", emptyList()))
    }
}
