package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SegmenterTest {
    private val frame = Segmenter.FRAME_BYTES

    /** [frames] 30 ms frames of a constant sample, so the frame level is exactly [amp]/32768. */
    private fun pcm(frames: Int, amp: Int): ByteArray {
        val b = ByteArray(frames * frame)
        for (i in 0 until frames * frame / 2) { b[i * 2] = (amp and 0xFF).toByte(); b[i * 2 + 1] = (amp shr 8).toByte() }
        return b
    }
    private fun loud(frames: Int) = pcm(frames, 8000)
    private fun quiet(frames: Int) = pcm(frames, 20)
    private fun ms(frames: Int) = frames * 30

    @Test
    fun `silence alone never opens a segment`() {
        val s = Segmenter()
        assertTrue(s.feed(quiet(200)).isEmpty())
        assertNull(s.openSpan()); assertNull(s.finish())
    }

    @Test
    fun `a sentence closes only after 700 ms of silence`() {
        val s = Segmenter()
        assertTrue(s.feed(loud(33)).isEmpty())              // one second of speech
        assertNotNull(s.openSpan())
        assertTrue(s.feed(quiet(20)).isEmpty())             // 600 ms: still the same sentence
        val closed = s.feed(quiet(5))                       // 750 ms: closed
        assertEquals(1, closed.size)
        val span = closed.single()
        assertEquals(0, span.start)                         // starts at the first frame (the pre-roll cannot go below zero)
        assertTrue(span.end in 33 * frame..(33 + 3) * frame, "end ${span.end}")   // speech end plus a short tail, not the whole silence
        assertNull(s.openSpan())
    }

    @Test
    fun `a short pause inside speech does not split it`() {
        val s = Segmenter()
        val spans = s.feed(loud(20) + quiet(13) + loud(20) + quiet(30))   // 390 ms pause
        assertEquals(1, spans.size)
        assertTrue(spans.single().end - spans.single().start >= 53 * frame)
    }

    @Test
    fun `two sentences come out in order and do not overlap`() {
        val s = Segmenter()
        val spans = s.feed(loud(30) + quiet(40) + loud(30) + quiet(40))
        assertEquals(2, spans.size)
        assertTrue(spans[0].end <= spans[1].start, "$spans")
        assertTrue(spans[1].start >= 70 * frame - 2 * frame, "pre-roll is only two frames: $spans")
    }

    @Test
    fun `the result does not depend on how the audio is cut into chunks`() {
        val audio = loud(30) + quiet(40) + loud(25) + quiet(40)
        val whole = Segmenter().feed(audio)
        val s = Segmenter()
        val pieces = mutableListOf<Span>()
        var p = 0; var step = 1
        while (p < audio.size) { val e = minOf(audio.size, p + step); pieces += s.feed(audio.copyOfRange(p, e)); p = e; step = step % 1777 + 313 }
        assertEquals(whole, pieces)
    }

    @Test
    fun `a sentence that runs past 12 seconds is cut at the quietest moment in the last two seconds`() {
        val s = Segmenter()
        // 11 s loud, a dip of one frame at 11.5 s, then loud again until 13 s.
        val first = s.feed(loud(383) + pcm(1, 400) + loud(50))
        assertEquals(1, first.size)
        val cut = first.single().end
        assertEquals(383 * frame, cut)                      // the dip frame is where the next segment begins
        val open = s.openSpan()
        assertNotNull(open); assertEquals(cut, open!!.start)
    }

    @Test
    fun `finish closes what is still open and ignores nothing else`() {
        val s = Segmenter()
        s.feed(loud(20))
        val last = s.finish()
        assertNotNull(last); assertEquals(0, last!!.start)
        assertNull(s.finish())
    }

    @Test
    fun `an odd byte at the end of a chunk is kept for the next one`() {
        val s = Segmenter()
        val audio = loud(30) + quiet(40)
        val a = s.feed(audio.copyOfRange(0, 1001))
        val b = s.feed(audio.copyOfRange(1001, audio.size))
        assertEquals(1, (a + b).size)
    }
}

class LiveTranscriptTest {
    @Test
    fun `segments join with one space and the partial is not part of the note`() {
        val t = LiveTranscript().plus(LiveSegment("Hello there.", "Hello there.", null)).plus(LiveSegment("How are you?", "How are you?", null)).copy(partial = "fine tha")
        assertEquals("Hello there. How are you?", t.noteText())
        assertEquals("Hello there. How are you?", t.noteEnrich())
    }

    @Test
    fun `committing a segment clears the partial`() {
        val t = LiveTranscript(partial = "hel").plus(LiveSegment("Hello.", "Hello.", null))
        assertEquals("", t.partial)
    }

    @Test
    fun `a segment reads its own tone from the annotated text`() {
        val seg = LiveSegment.of("I am furious", "[Angry]I am furious[/Angry]")
        assertEquals("Angry", seg.tone)
        assertEquals("I am furious", seg.text)
    }

    @Test
    fun `the clip tone is the strongest tone over all segments`() {
        val t = LiveTranscript()
            .plus(LiveSegment.of("fine", "[Calm]all is fine today[/Calm]"))
            .plus(LiveSegment.of("angry", "[Angry]I am so angry now[/Angry]"))
        assertEquals("Angry", t.dominantTone())
    }

    @Test
    fun `no segments means no text and no tone`() {
        assertEquals("", LiveTranscript().noteText())
        assertNull(LiveTranscript().dominantTone())
        assertTrue(LiveTranscript().isEmpty)
    }
}

class MoodTest {
    @Test
    fun `tones come out in spoken order with their word counts, calm and plain words are untoned`() {
        val m = Mood.of("hello there [Angry]I am so angry[/Angry] [Calm]all fine now[/Calm] [Laughing]ha ha[/Laughing]")
        assertEquals(listOf(MoodSegment(null, 2), MoodSegment("Angry", 4), MoodSegment(null, 3), MoodSegment("Laughing", 2)), m)
    }

    @Test
    fun `neighbouring words of the same tone join into one stretch`() {
        val m = Mood.of("[Sad]so sad[/Sad] [Sad]and lonely[/Sad]")
        assertEquals(listOf(MoodSegment("Sad", 4)), m)
    }

    @Test
    fun `pauses and sounds are not words, and a note with no tone has nothing to show`() {
        val m = Mood.of("one [Pause_long] two [Sigh] three")
        assertEquals(listOf(MoodSegment(null, 3)), m)
        assertFalse(Mood.hasTone(m))
        assertTrue(Mood.of(null).isEmpty())
    }
}

class ToneRunsTest {
    @Test
    fun `a transcript is cut where the tone changes, and calm joins the plain words`() {
        val r = ToneRuns.of("hello there [Angry]I am so angry[/Angry] [Calm]all fine now[/Calm] [Laughing]ha ha[/Laughing]")
        assertEquals(listOf(ToneRun("hello there", null), ToneRun("I am so angry", "Angry"), ToneRun("all fine now", null), ToneRun("ha ha", "Laughing")), r)
    }

    @Test
    fun `neighbouring phrases of one tone join and pauses are not words`() {
        assertEquals(listOf(ToneRun("so sad and lonely", "Sad")), ToneRuns.of("[Sad]so sad[/Sad] [Pause_long] [Sad]and lonely[/Sad]"))
        assertTrue(ToneRuns.of(null).isEmpty())
    }
}
