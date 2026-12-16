package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CleanupContextTest {
    @Test fun `the prompt tells the model the speaker's terms, the language and the sentence before`() {
        val p = CleanupStyles.prompt(CleanupStyle.Polish, "", CleanupStyles.Context(listOf("Kitten-ASR", "Sarah Ahmed", "Kitten-ASR", " "), "bn", "আমি ঢাকায় যাব।"))
        assertTrue(p.contains("Kitten-ASR, Sarah Ahmed"), p)
        assertEquals(1, Regex("Kitten-ASR").findAll(p).count(), "a repeated term is listed once")
        assertTrue(p.contains("Bangla") && p.contains("never translate"), p)
        assertTrue(p.contains("আমি ঢাকায় যাব।"), p)
        assertTrue(p.contains("<dictation>"), "the guard against answering the dictation stays")
    }

    @Test fun `without a context the prompt is what it was`() {
        assertEquals(CleanupStyles.prompt(CleanupStyle.Polish), CleanupStyles.prompt(CleanupStyle.Polish, "", null))
        assertFalse(CleanupStyles.prompt(CleanupStyle.Polish).contains("speech-recognition mistake, fix it from the meaning"))
    }

    @Test fun `English needs no language sentence and a long sentence before is cut`() {
        val p = CleanupStyles.contextBlock(CleanupStyles.Context(emptyList(), "en", "x".repeat(900)))
        assertFalse(p.contains("Bangla") || p.contains("never translate"))
        assertTrue(p.length < 700, p.length.toString())
    }

    @Test fun `the guard counts Bangla words with their vowel signs as whole words`() {
        val said = "আমি আগামীকাল সকালে ঢাকায় যাব এবং বিকেলে বৈঠকে অংশ নেব"
        assertTrue(CleanupGuard.accept(said, "আমি আগামীকাল সকালে ঢাকায় যাব এবং বিকেলে বৈঠকে অংশ নেব।"))
        assertTrue(CleanupGuard.accept(said, "আমি আগামীকাল সকালে ঢাকায় যাব, এবং বিকেলে একটি বৈঠকে অংশ নেব।"))
        assertFalse(CleanupGuard.accept(said, "I am sorry, I cannot help with that request at all today."))
    }

    @Test fun `a word list entry in Bangla matches a whole word only`() {
        val words = listOf(WordEntry("ঢাকা", "ঢাকা শহর"))
        assertEquals("আমি ঢাকা শহর যাব", WordList.apply("আমি ঢাকা যাব", words))
        assertEquals("ঢাকায় যাব", WordList.apply("ঢাকায় যাব", words), "ঢাকায় is a different word")
    }
}
