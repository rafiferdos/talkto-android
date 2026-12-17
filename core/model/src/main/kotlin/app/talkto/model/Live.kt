package app.talkto.model

/** A stretch of the recording, in bytes of 16 kHz mono PCM16 counted from the start (so it indexes straight into the audio). */
data class Span(val start: Int, val end: Int)

/**
 * Cuts a running recording into sentences while it is still being made, so each can be transcribed on its own.
 *
 * Loudness is the RMS of each 30 ms frame, judged against the room: the threshold is three times the noise floor (the quiet fifth of
 * the recent quiet frames), kept between [MIN_THRESHOLD] and [MAX_THRESHOLD], so a voice a metre away still counts and a noisy room does not.
 * A sentence closes after 700 ms of quiet, or is cut at its quietest moment past 12 seconds (both are constructor parameters; these are the defaults).
 *
 * Sentences are contiguous: each one starts where the previous ended, so no audio falls between two sentences and goes unheard.
 * Only a silence longer than three seconds is skipped (it keeps a 300 ms lead-in), unless voice-like sound hides in it.
 * Pure counting, no clock: the answer never depends on how the audio was chopped into chunks.
 */
class Segmenter(private val silenceFrames: Int = SILENCE_FRAMES, private val maxFrames: Int = MAX_FRAMES) {
    private var carry = ByteArray(0)
    private val levels = ArrayList<Float>()
    private val quiet = ArrayDeque<Float>()
    private val recent = ArrayDeque<Float>()
    private var openFrame = -1
    private var lastSpeech = -1
    private var closedEnd = 0

    /** The level a frame must reach to count as speech right now. */
    var threshold = INITIAL_FLOOR * FLOOR_FACTOR; private set   // until the room has been heard

    /** Feeds raw PCM16 bytes; returns the sentences that closed because of them. */
    fun feed(pcm: ByteArray): List<Span> {
        val all = if (carry.isEmpty()) pcm else carry + pcm
        val whole = all.size / FRAME_BYTES * FRAME_BYTES
        carry = all.copyOfRange(whole, all.size)
        val out = ArrayList<Span>(1)
        var p = 0
        while (p < whole) { frame(AudioLevel.rms(all, p, p + FRAME_BYTES), out); p += FRAME_BYTES }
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
        learn(level, speech)
        if (openFrame < 0) {
            if (!speech) return
            openFrame = startFor(idx); lastSpeech = idx
            return
        }
        if (speech) lastSpeech = idx
        if (idx - lastSpeech >= silenceFrames) { close(minOf(lastSpeech + 1 + TAIL_FRAMES, idx + 1), out); return }
        if (idx + 1 - openFrame >= maxFrames) {
            val cut = quietest(idx + 1 - SEARCH_FRAMES, idx)
            close(cut, out)
            openFrame = cut   // the speech goes on: the next sentence starts where this one was cut
        }
    }

    /**
     * Updates the noise floor with this frame and recomputes the threshold for the next. The floor comes from frames judged quiet (so a
     * long quiet-voiced sentence cannot raise it into itself), and from the quietest tenth of the last nine seconds, so a room that gets
     * louder is learned too.
     */
    private fun learn(level: Float, speech: Boolean) {
        if (!speech) { quiet.addLast(level); if (quiet.size > FLOOR_FRAMES) quiet.removeFirst() }
        recent.addLast(level)
        if (recent.size > SLOW_FRAMES) recent.removeFirst()
        val fast = if (quiet.size < FLOOR_MIN_FRAMES) INITIAL_FLOOR else quiet.sorted()[quiet.size / 5]
        val slow = if (recent.size < SLOW_FRAMES / 2) 0f else recent.sorted()[recent.size / 10]
        threshold = (maxOf(fast, slow) * FLOOR_FACTOR).coerceIn(MIN_THRESHOLD, MAX_THRESHOLD)
    }

    /** Where a sentence that begins at frame [idx] starts: straight after the last one, unless a long silence lies between. */
    private fun startFor(idx: Int): Int {
        val lead = maxOf(closedEnd, idx - LEAD_IN_FRAMES)
        if (lead - closedEnd <= MAX_GAP_FRAMES) return closedEnd
        // A long gap: it is silence unless it holds a run of voice-like frames (speech that stayed under the threshold).
        var run = 0
        for (f in closedEnd until lead) {
            run = if (levels[f] >= threshold * WEAK) run + 1 else 0
            if (run >= WEAK_RUN) return maxOf(closedEnd, f - run + 1 - LEAD_IN_FRAMES)
        }
        return lead
    }

    /** The calmest frame in [from, to]: lowest three-frame average, so one dip is found as well as a long hush. */
    private fun quietest(from: Int, to: Int): Int {
        var best = from.coerceAtLeast(openFrame + 1)
        var bestScore = Float.MAX_VALUE
        for (i in best..to) {
            val prev = levels[maxOf(i - 1, 0)]; val next = levels[minOf(i + 1, levels.size - 1)]
            val score = (prev + levels[i] + next) / 3f + levels[i] * 0.01f
            if (score < bestScore) { bestScore = score; best = i }
        }
        return best
    }

    private fun close(endFrame: Int, out: MutableList<Span>) {
        val end = endFrame.coerceAtLeast(openFrame + 1)   // a cut made in a late hush can lie after the end the silence rule gives: never a span that runs backwards
        out += Span(openFrame * FRAME_BYTES, end * FRAME_BYTES)
        closedEnd = end; openFrame = -1
    }

    companion object {
        const val FRAME_BYTES = Wav.SAMPLE_RATE * 30 / 1000 * 2
        /** Quietest and loudest the speech threshold may be (RMS, 0..1). The quiet end was measured (docs/results/english-eval.md): 0.002 threw away a third of the words of very quiet clips the models could read. To be tuned on the phone. */
        const val MIN_THRESHOLD = 0.0005f
        const val MAX_THRESHOLD = 0.012f
        private const val INITIAL_FLOOR = 0.0006f
        private const val FLOOR_FACTOR = 3f
        private const val FLOOR_FRAMES = 100       // the last three seconds of quiet frames
        private const val SLOW_FRAMES = 300        // nine seconds of everything
        private const val FLOOR_MIN_FRAMES = 10
        private const val LEAD_IN_FRAMES = 10      // 300 ms
        private const val TAIL_FRAMES = 10         // 300 ms
        const val SILENCE_FRAMES = 24      // 720 ms
        const val MAX_FRAMES = 400         // 12 s
        /** Live type: a phrase closes after ~400 ms of quiet, or at 5 s. */
        fun fast() = Segmenter(silenceFrames = 8, maxFrames = 100)
        private const val SEARCH_FRAMES = 66       // the last two seconds
        private const val MAX_GAP_FRAMES = 100     // three seconds
        private const val WEAK = 0.6f
        private const val WEAK_RUN = 5
    }
}

/** One finished sentence of a live recording: the words, Kitten's annotated text, and the tone it carries. */
data class LiveSegment(val text: String, val enrich: String, val tone: String?, val raw: String = text, val tags: List<String> = emptyList()) {
    companion object {
        fun of(text: String, enrich: String, raw: String = text, tags: List<String> = emptyList()) =
            LiveSegment(text, enrich, AnnotatedTranscript.parse(enrich).dominantTone, raw, tags)
    }
}

/**
 * The finished text of a recording after the user edited it while paused. It is final: the words in [text] are what the note holds, whatever
 * the engine heard. [coversSegments] sentences of [LiveTranscript.segments] are inside it, [sampleEnd] is the recording's length in bytes
 * (16-bit PCM, the same offsets as [Span]) when it was made: audio before that point is never heard again. [enrich] is [text] with the tone
 * tags carried over from the sentences it replaced ([ToneAnchor]), so `enrich_text` stays one string.
 */
data class EditedHead(val text: String, val enrich: String, val coversSegments: Int, val sampleEnd: Long) {
    /** The tones of [text], read back from [enrich]. */
    val tones: List<ToneSpan> by lazy { ToneAnchor.anchor(enrich, text) }

    /** [text] followed by words spoken after it. The head is kept as typed; only its trailing space gives way. */
    fun then(tail: String): String = when {
        tail.isBlank() -> text
        text.isBlank() -> tail
        else -> text.trimEnd() + " " + tail
    }
}

/** What the live page shows: the sentences already settled (or the edited [head] and those spoken after it), plus the words of the one being spoken. */
data class LiveTranscript(val segments: List<LiveSegment> = emptyList(), val partial: String = "", val head: EditedHead? = null) {
    val isEmpty get() = head == null && segments.isEmpty()

    /** The sentences the head does not cover. */
    val later: List<LiveSegment> get() = segments.drop(head?.coversSegments ?: 0)

    /** Adds a settled sentence; the partial text it replaces goes away. The head stays. */
    operator fun plus(segment: LiveSegment) = copy(segments = segments + segment, partial = "")

    fun noteText(): String = later.joinToString(" ") { it.text }.let { head?.then(it) ?: it }
    fun noteEnrich(): String = listOfNotNull(head?.enrich?.takeIf { it.isNotBlank() }, later.joinToString(" ") { it.enrich }.takeIf { it.isNotBlank() }).joinToString(" ")
    fun dominantTone(): String? = if (isEmpty) null else AnnotatedTranscript.parse(noteEnrich()).dominantTone

    /** The text in order as tone runs: the head with its own tones, then each later sentence in its tone. */
    fun pieces(): List<ToneRun> = (head?.let { ToneAnchor.runs(it.text, it.tones) } ?: emptyList()) + later.map { ToneRun(it.text, it.tone) }

    /** The tones of [noteText] by character, for painting over an editable field. */
    fun tones(): List<ToneSpan> = head?.takeIf { it.coversSegments >= segments.size }?.tones ?: ToneAnchor.anchor(noteEnrich(), noteText())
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
