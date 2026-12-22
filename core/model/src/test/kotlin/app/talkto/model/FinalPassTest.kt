package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FinalPassTest {
    @Test
    fun `heard again only when it is quick, short enough and more than one sentence`() {
        assertEquals(true, FinalPass.worthIt("en", tones = false, clipMs = 20_000, sentences = 3, audioMs = 18_000, spentMs = 1_300))    // 15x real time
        assertEquals(false, FinalPass.worthIt("en", false, 20_000, 3, 18_000, 9_000))                                            // 2x: ten seconds of waiting
        assertEquals(false, FinalPass.worthIt("en", false, 20_000, 1, 18_000, 1_300))
        assertEquals(false, FinalPass.worthIt("en", false, 40_000, 6, 38_000, 1_300))
        assertEquals(false, FinalPass.worthIt("en", false, 20_000, 3, 0, 0))
        for (other in listOf("bn", "auto")) assertEquals(false, FinalPass.worthIt(other, false, 20_000, 3, 18_000, 1_300))   // not measured, and Bangla lost a word
        assertEquals(false, FinalPass.worthIt("en", true, 20_000, 3, 18_000, 1_300))   // a model that senses tone keeps its marks
    }

    @Test
    fun `an answer that lost words is not believed`() {
        assertEquals(true, FinalPass.believe("one two three four five", "one two three for five"))
        assertEquals(true, FinalPass.believe("a b c d e", "a b c d"))
        assertEquals(false, FinalPass.believe("a b c d e", "a b c"))
        assertEquals(false, FinalPass.believe("a", ""))
    }
}
