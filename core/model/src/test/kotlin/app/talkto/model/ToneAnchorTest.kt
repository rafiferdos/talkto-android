package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** 0.7 P3: tone follows the words of the note when the text is edited, cleaned up, or not in English. */
class ToneAnchorTest {
    private val enrich = "[Angry]I am so angry about this thing.[/Angry] The weather is fine today. [Sad]I miss the old days a lot.[/Sad]"

    private fun words(body: String, spans: List<ToneSpan>) = spans.map { it.tone to body.substring(it.start, it.end) }

    @Test fun identical_text_gives_one_span_per_toned_stretch() {
        val body = "I am so angry about this thing. The weather is fine today. I miss the old days a lot."
        assertEquals(listOf("Angry" to "I am so angry about this thing.", "Sad" to "I miss the old days a lot."), words(body, ToneAnchor.anchor(enrich, body)))
    }

    @Test fun a_word_typed_in_the_middle_keeps_the_tone_of_both_sides() {
        val body = "I am so very angry about this thing. The weather is fine today. I miss the old days a lot."
        val w = words(body, ToneAnchor.anchor(enrich, body))
        assertEquals("Angry" to "I am so very angry about this thing.", w[0])
    }

    @Test fun two_words_typed_in_the_middle_keep_the_tone_too() {
        val body = "I am so really very angry about this thing. The weather is fine today. I miss the old days a lot."
        assertEquals("Angry" to "I am so really very angry about this thing.", words(body, ToneAnchor.anchor(enrich, body))[0])
    }

    @Test fun a_sentence_typed_at_the_end_has_no_tone() {
        val body = "I am so angry about this thing. The weather is fine today. I miss the old days a lot. And now I typed this."
        val spans = ToneAnchor.anchor(enrich, body)
        assertEquals(2, spans.size)
        assertTrue(spans.all { it.end <= body.indexOf("And now")  })
    }

    @Test fun a_sentence_typed_at_the_start_shifts_nothing() {
        val body = "Typed first. I am so angry about this thing. The weather is fine today. I miss the old days a lot."
        assertEquals(listOf("Angry" to "I am so angry about this thing.", "Sad" to "I miss the old days a lot."), words(body, ToneAnchor.anchor(enrich, body)))
    }

    @Test fun a_cleanup_that_merges_two_sentences_keeps_the_tone() {
        val e = "[Angry]I am furious about it.[/Angry] [Angry]It was never fair to me.[/Angry] Anyway, the day went on."
        val body = "I am furious about it, it was never fair to me. Anyway, the day went on."
        assertEquals(listOf("Angry" to "I am furious about it, it was never fair to me."), words(body, ToneAnchor.anchor(e, body)))
    }

    @Test fun a_cleanup_that_splits_a_sentence_keeps_the_tone_on_both_halves() {
        val e = "[Sad]I miss the old days and I wish they would come back.[/Sad] Fine."
        val body = "I miss the old days. And I wish they would come back. Fine."
        val spans = ToneAnchor.anchor(e, body)
        assertEquals(1, spans.size)   // the halves sit next to each other, so they are one span
        assertEquals("I miss the old days. And I wish they would come back.", body.substring(spans[0].start, spans[0].end))
        assertEquals("Sad", spans[0].tone)
    }

    @Test fun cleanup_that_rewords_and_fixes_case_still_matches() {
        val e = "[Happy]i love this so much[/Happy] and then we left"
        val body = "I love this so much, and then we left."
        assertEquals(listOf("Happy" to "I love this so much,"), words(body, ToneAnchor.anchor(e, body)))
    }

    @Test fun bangla_text_is_anchored_by_its_own_sentences() {
        val e = "[Happy]আমি আজ খুব খুশি।[/Happy] আবহাওয়া ভালো। [Sad]কিন্তু কাল কষ্ট পেয়েছি।[/Sad]"
        val body = "আমি আজ খুব খুশি। আবহাওয়া ভালো। কিন্তু কাল কষ্ট পেয়েছি।"
        assertEquals(listOf("Happy" to "আমি আজ খুব খুশি।", "Sad" to "কিন্তু কাল কষ্ট পেয়েছি।"), words(body, ToneAnchor.anchor(e, body)))
    }

    @Test fun empty_or_untagged_text_gives_no_spans() {
        assertEquals(emptyList<ToneSpan>(), ToneAnchor.anchor(null, "x"))
        assertEquals(emptyList<ToneSpan>(), ToneAnchor.anchor("", "x"))
        assertEquals(emptyList<ToneSpan>(), ToneAnchor.anchor("just words here", "just words here"))
        assertEquals(emptyList<ToneSpan>(), ToneAnchor.anchor(enrich, ""))
    }

    @Test fun deleting_all_the_toned_words_leaves_no_tone() {
        assertEquals(emptyList<ToneSpan>(), ToneAnchor.anchor(enrich, "The weather is fine today."))
    }

    @Test fun the_dominant_tone_counts_characters() {
        assertEquals("Sad", ToneAnchor.dominant(listOf(ToneSpan(0, 5, "Angry"), ToneSpan(10, 40, "Sad"), ToneSpan(50, 52, "Angry"))))
        assertNull(ToneAnchor.dominant(emptyList()))
    }

    @Test fun an_emotion_outranks_a_delivery_of_the_same_length() {
        assertEquals("Angry", ToneAnchor.dominant(listOf(ToneSpan(0, 20, "Angry"), ToneSpan(30, 50, "Laughing"))))
        assertEquals("Laughing", ToneAnchor.dominant(listOf(ToneSpan(0, 20, "Angry"), ToneSpan(30, 100, "Laughing"))))
    }

    @Test fun cleanup_text_gives_the_note_its_dominant_tone() {
        val e = "[Angry]I am furious about it.[/Angry] [Angry]It was never fair to me.[/Angry] Anyway, the day went on."
        assertEquals("Angry", ToneAnchor.dominant(ToneAnchor.anchor(e, "I am furious about it, it was never fair to me. Anyway, the day went on.")))
    }

    @Test fun a_note_of_five_thousand_words_is_anchored_in_under_fifty_ms() {
        val sentences = (0 until 500).map { i -> "word$i alpha beta gamma delta${i % 7} epsilon zeta eta theta iota." }
        val enrichBig = sentences.mapIndexed { i, s -> if (i % 3 == 0) "[Angry]$s[/Angry]" else s }.joinToString(" ")
        // a note with typed words in some sentences and a few sentences deleted: the matching has to work, not only the unedited shortcut
        val body = sentences.filterIndexed { i, _ -> i % 50 != 7 }.mapIndexed { i, s -> if (i % 11 == 0) s.replace("beta", "beta typed") else s }.joinToString(" ")
        repeat(3) { ToneAnchor.anchor(enrichBig, body) }   // warm up the JIT: the app calls it many times
        var spans = emptyList<ToneSpan>()
        val ms = (1..7).minOf { val t0 = System.nanoTime(); spans = ToneAnchor.anchor(enrichBig, body); (System.nanoTime() - t0) / 1e6 }   // the best of 7: a busy machine (emulator, Gradle) must not fail a speed check
        println("anchor 5000 words: $ms ms, ${spans.size} spans")
        assertTrue(spans.size > 100)
        assertTrue(ms < 50.0, "took $ms ms")
    }
}

/** The editor's tone underlay keeps 4.5:1 for the user's text in every theme and mode (ground n1 and text n9 from docs/design/0.7.md, section 12). */
class ToneUnderlayContrastTest {
    private fun hex(v: Int) = Rgb((v shr 16 and 0xFF) / 255f, (v shr 8 and 0xFF) / 255f, (v and 0xFF) / 255f)

    // theme to (ground, text) for dark then light
    private val pairs = mapOf(
        "Session dark" to (0x0C0D12 to 0xE8EBF2), "Harbour dark" to (0x090E11 to 0xE5ECF1), "Moss dark" to (0x0A0F0B to 0xE7EDE8),
        "Plum dark" to (0x0E0C11 to 0xECE9F1), "Ember dark" to (0x110C09 to 0xF1E9E5), "Rosewood dark" to (0x120B0C to 0xF2E8E9),
        "Session light" to (0xF3F5F9 to 0x14171E), "Harbour light" to (0xF1F6F8 to 0x11181D), "Moss light" to (0xF2F6F3 to 0x121914),
        "Plum light" to (0xF6F4F8 to 0x19151D), "Ember light" to (0xF8F4F1 to 0x1D1511), "Rosewood light" to (0xF9F3F4 to 0x1D1415),
    )

    @Test fun every_tone_keeps_4_5_to_1_under_the_user_text_in_every_theme() {
        var worst = 99.0
        for ((name, p) in pairs) for (tone in ToneStyle.tones) {
            val c = ToneColors.contrast(hex(p.second), ToneStyle.underlay(tone, hex(p.first))!!)
            worst = minOf(worst, c)
            assertTrue(c >= 4.5, "$tone on $name: $c")
        }
        println("worst underlay contrast: $worst")
    }

    @Test fun no_tone_has_no_underlay() { assertNull(ToneStyle.underlay(null, hex(0x0C0D12))); assertNull(ToneStyle.underlay("Calm", hex(0x0C0D12))) }
}
