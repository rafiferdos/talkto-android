package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** 0.7 P10: the Bangla models write no punctuation, so cleanup (Smart style included) is told to add । and ? and is shown a Bangla example. */
class BanglaCleanupTest {
    private val said = "আমি মনে করি আমাদের মঙ্গলবার বিকেল তিনটায় দেখা করা উচিত তুমি কি আসতে পারবে"
    private val punctuated = "আমি মনে করি আমাদের মঙ্গলবার বিকেল তিনটায় দেখা করা উচিত। তুমি কি আসতে পারবে?"
    private val bn = CleanupStyles.Context(language = "bn")

    @Test fun `every style prompt for Bangla carries a Bangla example and the punctuation rule`() {
        for (style in listOf(CleanupStyle.Polish, CleanupStyle.Concise, CleanupStyle.Organize, CleanupStyle.Message)) {
            val p = CleanupStyles.prompt(style, "", bn)
            assertTrue(p.contains("end every statement with the Bangla full stop ।") && p.contains("end every question with ?"), "$style rule")
            val example = p.substringAfter("Example input: <dictation>")
            assertTrue(example.any { it in 'ঀ'..'৿' }, "$style has a Bangla example")
            assertTrue(example.contains("।"), "$style example ends with the Bangla full stop")
            assertFalse(p.contains("Tell Sarah the report"), "$style no English example for Bangla")
        }
    }

    @Test fun `Smart resolves to a style whose Bangla prompt is the same`() {
        for ((app, voice) in listOf(AppKind.Other to false, AppKind.Chat to false, AppKind.Email to false, AppKind.Document to false, AppKind.Other to true)) {
            val style = CleanupStyles.resolve(CleanupStyle.Smart, app, voice, said)
            assertTrue(CleanupStyles.prompt(style, "", bn).contains("।"), "$app voice=$voice -> $style")
        }
    }

    @Test fun `English prompts keep their English examples`() {
        val p = CleanupStyles.prompt(CleanupStyle.Polish, "", CleanupStyles.Context(language = "en"))
        assertTrue(p.contains("I think we should meet on Tuesday at three."))
        assertFalse(p.contains("।"))
    }

    @Test fun `a reply that only adds the full stop and the question mark is accepted as it is`() {
        val prompt = CleanupStyles.prompt(CleanupStyle.Polish, "", bn)
        val r = Cleanup.finish(punctuated, said, prompt)
        assertNull(r.error)
        assertEquals(punctuated, r.text)
    }

    @Test fun `a reply wrapped in tags still comes out punctuated`() {
        val prompt = CleanupStyles.prompt(CleanupStyle.Polish, "", bn)
        assertEquals(punctuated, Cleanup.finish("<dictation>$punctuated</dictation>", said, prompt).text)
    }

    @Test fun `a reply that answers in English or translates is rejected and the Bangla words are kept`() {
        val prompt = CleanupStyles.prompt(CleanupStyle.Polish, "", bn)
        val r = Cleanup.finish("I think we should meet on Tuesday at three. Can you come?", said, prompt)
        assertEquals(said, r.text)
        assertTrue(r.error != null)
    }

    @Test fun `the punctuation marks do not count as words for the guard`() {
        assertTrue(CleanupGuard.accept(said, punctuated))
    }
}
