package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LiveTypeSpacingTest {
    @Test fun `empty field gets no space and a capital`() = assertEquals("Hello there", LiveTypeSpacing.prepare("", "hello there"))
    @Test fun `mid sentence gets a space and no capital`() = assertEquals(" and more", LiveTypeSpacing.prepare("Hello", "and more"))
    @Test fun `after white space or a newline there is no extra space`() {
        assertEquals("and more", LiveTypeSpacing.prepare("Hello ", "and more"))
        assertEquals("And more", LiveTypeSpacing.prepare("Hello.\n", "and more"))
    }
    @Test fun `after a sentence end the next phrase is capitalised`() {
        assertEquals(" Next one", LiveTypeSpacing.prepare("Done.", "next one"))
        assertEquals(" Really", LiveTypeSpacing.prepare("Done?", "really"))
        assertEquals("Really", LiveTypeSpacing.prepare("Done! ", "really"))
    }
    @Test fun `bangla gets a space and never a capital`() {
        assertEquals(" আমি ভালো আছি", LiveTypeSpacing.prepare("হ্যালো।", "আমি ভালো আছি"))
        assertEquals("আমি", LiveTypeSpacing.prepare("", "আমি"))
        assertEquals(" আমি", LiveTypeSpacing.prepare("hello", "আমি"))
    }
    @Test fun `a blank phrase types nothing`() = assertEquals("", LiveTypeSpacing.prepare("abc", "  "))
}

class SegmenterTuningTest {
    private val frame = Segmenter.FRAME_BYTES
    private fun pcm(frames: Int, amp: Int) = ByteArray(frames * frame).also { b -> for (i in 0 until frames * frame / 2) { b[i * 2] = (amp and 0xFF).toByte(); b[i * 2 + 1] = (amp shr 8).toByte() } }

    @Test fun `the defaults are the old values`() {
        assertEquals(24, Segmenter.SILENCE_FRAMES); assertEquals(400, Segmenter.MAX_FRAMES)
        val s = Segmenter()
        s.feed(pcm(20, 8000))
        assertTrue(s.feed(pcm(23, 20)).isEmpty(), "23 quiet frames do not close it")
        assertEquals(1, s.feed(pcm(1, 20)).size)   // the 24th does
    }

    @Test fun `a cut made in a late hush never gives a span that runs backwards`() {
        val s = Segmenter()
        val spans = ArrayList<Span>()
        spans += s.feed(pcm(380, 8000))      // speech up to just before the 400-frame cap
        spans += s.feed(pcm(22, 20))         // then a hush, still shorter than the 24 quiet frames that close a sentence
        s.finish()?.let { spans += it }
        assertTrue(spans.isNotEmpty())
        for (sp in spans) assertTrue(sp.end > sp.start, "span $sp runs backwards")
    }

    @Test fun `fast closes after 8 quiet frames and cuts at 100`() {
        val s = Segmenter.fast()
        s.feed(pcm(20, 8000))
        assertTrue(s.feed(pcm(7, 20)).isEmpty())
        assertEquals(1, s.feed(pcm(1, 20)).size)
        val long = Segmenter.fast()
        assertTrue(long.feed(pcm(130, 8000)).isNotEmpty(), "speech past 100 frames is cut")
        assertTrue(Segmenter().feed(pcm(130, 8000)).isEmpty(), "the default does not cut at 130")
    }
}
