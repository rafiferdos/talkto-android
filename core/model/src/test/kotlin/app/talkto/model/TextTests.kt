package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WordListTest {
    private fun e(f: String, r: String) = WordEntry(f, r)

    @Test
    fun `replaces whole words case-insensitively`() {
        assertEquals("Kitten-ASR is great, Kitten-ASR!", WordList.apply("Kitten asr is great, kitten ASR!", listOf(e("kitten asr", "Kitten-ASR"))))
    }

    @Test
    fun `does not replace inside longer words`() {
        assertEquals("catalog cat", WordList.apply("catalog cat", listOf(e("cat", "cat"))))
        assertEquals("catalog DOG", WordList.apply("catalog cat", listOf(e("cat", "DOG"))))
    }

    @Test
    fun `replacement is literal, not a regex template`() {
        assertEquals("price is \$1 and \$&", WordList.apply("price is dollar", listOf(e("dollar", "\$1 and \$&"))))
    }

    @Test
    fun `find text with regex characters is literal`() {
        assertEquals("use C# today", WordList.apply("use c sharp today", listOf(e("c sharp", "C#"))))
        assertEquals("a+b", WordList.apply("a plus b", listOf(e("a plus b", "a+b"))))
        assertEquals("x", WordList.apply("(", listOf(e("(", "x"))))
    }

    @Test
    fun `longer find wins over its prefix`() {
        assertEquals("OpenAI rocks", WordList.apply("open ai rocks", listOf(e("open", "OPEN"), e("open ai", "OpenAI"))))
    }

    @Test
    fun `blank find and empty list are ignored`() {
        assertEquals("hello", WordList.apply("hello", listOf(e("", "x"), e("  ", "y"))))
        assertEquals("hello", WordList.apply("hello", emptyList()))
    }

    @Test
    fun `empty replacement deletes the word`() {
        assertEquals("so I think", WordList.apply("so um I think", listOf(e("um ", ""))))
    }

    @Test
    fun `case-insensitive matching is Unicode-aware, not just ASCII`() {
        assertEquals("X y X", WordList.apply("ÑANDÚ y Ñandú", listOf(e("ñandú", "X"))))
    }

    @Test
    fun `matches next to punctuation and in non-latin scripts`() {
        assertEquals("Hi, Sarah.", WordList.apply("Hi, sara.", listOf(e("sara", "Sarah"))))
        assertEquals("সারাহ আছে", WordList.apply("সারা আছে", listOf(e("সারা", "সারাহ"))))
    }
}

class InsertPreviewTest {
    @Test
    fun `short text is quoted whole`() = assertEquals("“Hello there”", InsertPreview.of("Hello there"))

    @Test
    fun `whitespace and line breaks collapse to single spaces`() = assertEquals("“a b c”", InsertPreview.of("  a\r\n b\t c  "))

    @Test
    fun `long text is cut at a word with the ellipsis inside the quotes`() {
        assertEquals(
            "“Please remind me to send the quarterly report…”",
            InsertPreview.of("Please remind me to send the quarterly report to Sarah by Friday"),
        )
    }

    @Test
    fun `a cut never leaves trailing punctuation before the ellipsis`() {
        val r = InsertPreview.of("Hello everyone, and thank you all for joining this call today, it matters")
        assertFalse(r.contains(",…"))
        assertTrue(r.endsWith("…”"))
    }

    @Test
    fun `one very long word is cut at the limit`() {
        assertEquals(InsertPreview.MAX_LENGTH + 2 + 1, InsertPreview.of("x".repeat(200)).length)
    }

    @Test
    fun `an emoji is never split in half`() {
        val r = InsertPreview.of("x".repeat(InsertPreview.MAX_LENGTH - 1) + "😀" + "y".repeat(20))
        for (i in r.indices) if (r[i].isHighSurrogate()) assertTrue(i + 1 < r.length && r[i + 1].isLowSurrogate())
    }
}
