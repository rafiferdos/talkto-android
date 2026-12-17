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
        assertEquals(0, span.start)                         // the first sentence starts at the start of the recording
        assertTrue(span.end in 33 * frame..(33 + 10) * frame, "end ${span.end}")   // speech end plus a 300 ms tail, not the whole silence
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
        assertEquals(spans[0].end, spans[1].start, "no audio falls between two sentences: $spans")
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
    fun `a long silence between sentences is skipped but keeps a 300 ms lead-in`() {
        val s = Segmenter()
        val spans = s.feed(loud(30) + quiet(300) + loud(30) + quiet(40))
        assertEquals(2, spans.size)
        assertEquals(330 - 10, spans[1].start / frame)       // the second sentence opens at frame 330, minus the lead-in
    }

    @Test
    fun `a voice a metre away still opens a sentence`() {
        val s = Segmenter()
        val soft = pcm(1, 150)                              // rms 0.0046, well under the old fixed peak threshold of 0.02
        val spans = s.feed(quiet(20) + soft + soft + soft + soft + soft + quiet(40))
        assertEquals(1, spans.size)
    }

    @Test
    fun `a murmur far below the old floor still opens a sentence in a silent room`() {   // 0.8 P3: FLEURS near-silent clips
        val s = Segmenter()
        val hush = pcm(40, 4); val murmur = pcm(40, 35)   // rms 0.0001 and 0.0011
        assertEquals(1, s.feed(hush + murmur + murmur + hush + hush).size)
    }

    @Test
    fun `a noisy room raises the threshold so hiss is not speech`() {
        val s = Segmenter()
        s.feed(pcm(200, 300))                               // constant hiss at rms 0.009
        assertTrue(s.threshold > 0.0085f, "threshold ${s.threshold}")
        assertNull(s.openSpan())
    }

    @Test
    fun `a quiet voice does not raise the floor into itself`() {
        val s = Segmenter()
        val voice = pcm(1, 200)                             // rms 0.006
        s.feed(quiet(30))
        s.feed(voice + voice + voice + voice + voice)
        val before = s.threshold
        for (i in 0 until 90) s.feed(voice)                 // 2.7 s of quiet voice, never closing
        assertNotNull(s.openSpan())
        assertTrue(s.threshold <= before * 1.5f + 0.0005f, "threshold climbed from $before to ${s.threshold}")
    }

    @Test
    fun `the first sentence of a real clip scaled down to a murmur is still covered end to end`() {
        val file = java.io.File("../../app/src/debug/assets/fixtures/tts-10s.wav")
        org.junit.jupiter.api.Assumptions.assumeTrue(file.exists(), "fixture missing")
        val wav = Wav.parse(file.readBytes())
        for (scale in listOf(1.0f, 0.1f, 0.05f)) {
            val pcm = ByteArray(wav.samples.size * 2)
            for (i in wav.samples.indices) { val v = (wav.samples[i] * scale * 32768).toInt(); pcm[i * 2] = (v and 0xFF).toByte(); pcm[i * 2 + 1] = (v shr 8).toByte() }
            val s = Segmenter()
            val spans = ArrayList<Span>()
            var p = 0
            while (p < pcm.size) { val e = minOf(pcm.size, p + 1066); spans += s.feed(pcm.copyOfRange(p, e)); p = e }
            s.finish()?.let { spans += it }
            assertTrue(spans.isNotEmpty(), "scale $scale found no speech")
            for (i in 1 until spans.size) assertEquals(spans[i - 1].end, spans[i].start, "gap between sentences at scale $scale")
            // Every frame that was clearly voiced in the unscaled clip sits inside a sentence.
            val orig = ByteArray(wav.samples.size * 2).also { for (i in wav.samples.indices) { val v = (wav.samples[i] * 32768).toInt(); it[i * 2] = (v and 0xFF).toByte(); it[i * 2 + 1] = (v shr 8).toByte() } }
            var f = 0
            while ((f + 1) * frame <= orig.size) {
                if (AudioLevel.rms(orig, f * frame, (f + 1) * frame) >= 0.02f) assertTrue(spans.any { f * frame >= it.start && (f + 1) * frame <= it.end }, "voiced frame $f is outside every sentence at scale $scale")
                f++
            }
        }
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
