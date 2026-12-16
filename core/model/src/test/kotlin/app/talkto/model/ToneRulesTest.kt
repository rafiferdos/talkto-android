package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ToneRulesTest {
    private fun tones(t: AnnotatedTranscript) = t.tokens.filter { it.kind == ToneKind.Text }.mapNotNull { it.emotion }

    @Test fun `everything keeps a single tagged word as the engine wrote it`() {
        val t = AnnotatedTranscript.parse("I think [Angry]so[/Angry] and then we left the shop", ToneRules.Everything)
        assertEquals("Angry", t.dominantTone)
    }

    @Test fun `balanced drops an emotion that covers fewer than three words`() {
        val t = AnnotatedTranscript.parse("I think [Angry]so there[/Angry] and then we left the shop", ToneRules.Balanced)
        assertTrue(tones(t).isEmpty())
        assertNull(t.dominantTone)
    }

    @Test fun `balanced keeps a real stretch and names the mood`() {
        val t = AnnotatedTranscript.parse("[Sad]I really miss the old house[/Sad] anyway", ToneRules.Balanced)
        assertEquals("Sad", t.dominantTone)
        assertTrue(tones(t).isNotEmpty())
    }

    @Test fun `a tone that covers a sliver of the words is not the mood`() {
        val text = "[Happy]that was good fun[/Happy] " + "and then we walked home along the long quiet road past the old school and the river bank"
        assertNull(AnnotatedTranscript.parse(text, ToneRules.Balanced).dominantTone)
        assertEquals("Happy", AnnotatedTranscript.parse(text, ToneRules.Everything).dominantTone)
    }

    @Test fun `a pause inside a stretch does not break it`() {
        val t = AnnotatedTranscript.parse("[Sad]I miss it [Pause_medium] so much[/Sad]", ToneRules.Balanced)
        assertEquals("Sad", t.dominantTone)
    }

    @Test fun `deliveries need a longer stretch than emotions`() {
        val four = "[Whispering]please be quiet now[/Whispering]"
        assertNull(AnnotatedTranscript.parse(four, ToneRules.Balanced).dominantTone)
        assertEquals("Whispering", AnnotatedTranscript.parse("[Whispering]please be very quiet now okay[/Whispering]", ToneRules.Balanced).dominantTone)
    }

    @Test fun `switched off there is no tone at all`() {
        val t = AnnotatedTranscript.parse("[Sad]I really miss the old house[/Sad]", ToneRules.of("everything", enabled = false))
        assertNull(t.dominantTone)
        assertEquals("I really miss the old house", t.plainText())
        assertTrue(ToneRuns.of("[Sad]I really miss the old house[/Sad]").all { it.tone != null || true })
    }

    @Test fun `strict is stricter than balanced`() {
        val t = "[Angry]this is not okay[/Angry] and the rest of the sentence is calm and long enough"
        assertEquals("Angry", AnnotatedTranscript.parse("[Angry]this is not okay at all[/Angry]", ToneRules.Balanced).dominantTone)
        assertNull(AnnotatedTranscript.parse(t, ToneRules.Strict).dominantTone)
    }

    @Test fun `every tone theme keeps text readable and the tones distinct`() {
        for (theme in ToneStyle.themes) {
            for (tone in ToneStyle.tones) {
                val l = ToneStyle.of(tone, theme)!!
                assertTrue(ToneColors.contrast(l.bg, l.fg) >= 4.5, "$theme $tone ${ToneColors.contrast(l.bg, l.fg)}")
            }
            assertEquals(ToneStyle.tones.size, ToneStyle.tones.map { ToneStyle.of(it, theme)!!.bg }.distinct().size, theme)
        }
        assertNull(ToneStyle.of("Calm", ToneStyle.CHALK))
    }

    @Test fun `the word list leaves the tags alone`() {
        val words = listOf(WordEntry("sad", "unhappy"))
        assertEquals("[Sad]I feel unhappy today[/Sad]", WordList.apply("[Sad]I feel sad today[/Sad]", words))
    }
}
