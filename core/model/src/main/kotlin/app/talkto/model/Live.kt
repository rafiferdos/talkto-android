package app.talkto.model

/** A stretch of the recording, in bytes of 16 kHz mono PCM16 counted from the start (so it indexes straight into the audio). */
data class Span(val start: Int, val end: Int)

/**
 * Cuts a running recording into sentences while it is still being made, so each can be transcribed on its own.
 * A sentence opens on the first loud 30 ms frame (with two frames of lead-in), closes after 700 ms of quiet, and is cut
 * at its quietest moment if it runs past 12 seconds. Pure counting, no clock: it only knows how much audio it has seen,
 * so the answer never depends on how the audio was chopped into chunks.
 */
class Segmenter(private val threshold: Float = 0.02f) {
    private var carry = ByteArray(0)
    private val levels = ArrayList<Float>()
    private var openFrame = -1
    private var lastSpeech = -1
    private var closedEnd = 0

    /** Feeds raw PCM16 bytes; returns the sentences that closed because of them. */
    fun feed(pcm: ByteArray): List<Span> {
        val all = if (carry.isEmpty()) pcm else carry + pcm
        val whole = all.size / FRAME_BYTES * FRAME_BYTES
        carry = all.copyOfRange(whole, all.size)
        val out = ArrayList<Span>(1)
        var p = 0
        while (p < whole) { frame(AudioLevel.peak(all.copyOfRange(p, p + FRAME_BYTES)), out); p += FRAME_BYTES }
        return out
    }

    /** The sentence being spoken right now, up to the last whole frame; null in silence. */
    fun openSpan(): Span? = if (openFrame < 0) null else Span(openFrame * FRAME_BYTES, levels.size * FRAME_BYTES)

    /** Closes whatever is open (recording stopped or paused). */
    fun finish(): Span? {
        if (openFrame < 0) return null
        val out = ArrayList<Span>(1)
        close(minOf(lastSpeech + 1 + TAIL_FRAMES, levels.size), out)
        return out.single()
    }

    private fun frame(level: Float, out: MutableList<Span>) {
        val idx = levels.size
        levels += level
        val speech = level >= threshold
        if (openFrame < 0) {
            if (!speech) return
            openFrame = maxOf(closedEnd, idx - LEAD_IN_FRAMES); lastSpeech = idx
            return
        }
        if (speech) lastSpeech = idx
        if (idx - lastSpeech >= SILENCE_FRAMES) { close(minOf(lastSpeech + 1 + TAIL_FRAMES, idx + 1), out); return }
        if (idx + 1 - openFrame >= MAX_FRAMES) {
            var cut = idx + 1 - SEARCH_FRAMES
            for (i in cut..idx) if (levels[i] < levels[cut]) cut = i
            close(cut, out)
            openFrame = cut   // the speech goes on: the next sentence starts where this one was cut
        }
    }

    private fun close(endFrame: Int, out: MutableList<Span>) {
        out += Span(openFrame * FRAME_BYTES, endFrame * FRAME_BYTES)
        closedEnd = endFrame; openFrame = -1
    }

    companion object {
        const val FRAME_BYTES = Wav.SAMPLE_RATE * 30 / 1000 * 2
        private const val LEAD_IN_FRAMES = 2
        private const val TAIL_FRAMES = 3
        private const val SILENCE_FRAMES = 24      // 720 ms
        private const val MAX_FRAMES = 400         // 12 s
        private const val SEARCH_FRAMES = 66       // the last two seconds
    }
}

/** One finished sentence of a live recording: the words, Kitten's annotated text, and the tone it carries. */
data class LiveSegment(val text: String, val enrich: String, val tone: String?, val raw: String = text, val tags: List<String> = emptyList()) {
    companion object {
        fun of(text: String, enrich: String, raw: String = text, tags: List<String> = emptyList()) =
            LiveSegment(text, enrich, AnnotatedTranscript.parse(enrich).dominantTone, raw, tags)
    }
}

/** What the live page shows: the sentences already settled, plus the words of the one being spoken. */
data class LiveTranscript(val segments: List<LiveSegment> = emptyList(), val partial: String = "") {
    val isEmpty get() = segments.isEmpty()

    /** Adds a settled sentence; the partial text it replaces goes away. */
    operator fun plus(segment: LiveSegment) = LiveTranscript(segments + segment, "")

    fun noteText() = segments.joinToString(" ") { it.text }
    fun noteEnrich() = segments.joinToString(" ") { it.enrich }
    fun dominantTone(): String? = if (isEmpty) null else AnnotatedTranscript.parse(noteEnrich()).dominantTone
}

/** One stretch of a note's mood: the tone (null = plain) and how many words it covers. */
data class MoodSegment(val tone: String?, val words: Int)

/** The tones of a voice note in the order they were spoken, for the thin mood strip on a card. Neighbouring words of one tone are one stretch. */
object Mood {
    fun of(enrich: String?): List<MoodSegment> {
        val out = ArrayList<MoodSegment>()
        for (t in AnnotatedTranscript.parse(enrich).tokens) {
            if (t.kind != ToneKind.Text) continue
            val words = t.text.split(Regex("""\s+""")).count { it.isNotEmpty() }
            if (words == 0) continue
            val tone = (t.emotion ?: t.delivery)?.takeIf { it != "Calm" }
            if (out.isNotEmpty() && out.last().tone == tone) out[out.lastIndex] = MoodSegment(tone, out.last().words + words) else out += MoodSegment(tone, words)
        }
        return out
    }

    /** Worth drawing only when some stretch has a tone. */
    fun hasTone(m: List<MoodSegment>) = m.any { it.tone != null }
}

/** One stretch of a saved voice note spoken in one tone (null = plain): what the editor shows as a tone block. */
data class ToneRun(val text: String, val tone: String?)

object ToneRuns {
    /** The annotated transcript cut into runs of one tone, in spoken order. Calm counts as plain; pauses and sounds are not words. */
    fun of(enrich: String?): List<ToneRun> {
        val out = ArrayList<ToneRun>()
        val sb = StringBuilder()
        var cur: String? = null
        var open = false
        fun flush() { val t = sb.toString().replace(Regex("""\s+"""), " ").trim(); if (t.isNotEmpty()) out += ToneRun(t, cur); sb.clear() }
        for (t in AnnotatedTranscript.parse(enrich).tokens) {
            if (t.kind != ToneKind.Text || t.text.isBlank()) continue
            val tone = (t.emotion ?: t.delivery)?.takeIf { it != "Calm" }
            if (open && tone != cur) flush()
            cur = tone; open = true
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(t.text)
        }
        flush()
        return out
    }
}
