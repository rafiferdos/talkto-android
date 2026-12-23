package app.talkto.model

/** One sound you made, about as long as a word: [points] is its loudness, one value every [VoiceInk.STEP_MS], of which [size] are written so far. */
class InkStroke(val id: Int, val startMs: Long) {
    val points = FloatArray(VoiceInk.LONGEST)
    @Volatile var size = 0; internal set
    /** False while the sound still goes on. */
    @Volatile var closed = false; internal set
    val endMs: Long get() = startMs + size * VoiceInk.STEP_MS
}

/**
 * "Voice ink": what the microphone hears as pen strokes, there at once, before any speech model has read a word of it. A stroke ends where the voice dips or
 * stops, so speech becomes strokes the size of words; [heard] takes away those whose words are on screen. Only real sound makes a stroke, never a guess.
 */
class VoiceInk {
    private val strokes = ArrayDeque<InkStroke>()
    private var next = 0
    private var ms = 0L
    private var floor = START_FLOOR
    private var loud = 0.02f
    private var top = 0f
    private var low = 0

    /** The next [STEP_MS] of sound at [level] (0..1). True when a stroke began or ended. */
    @Synchronized fun feed(level: Float): Boolean {
        val at = ms; ms += STEP_MS
        // the room's own noise: follows a quieter moment at once and a louder one slowly
        floor = if (level < floor) level else floor + (level - floor) * 0.004f
        loud = maxOf(level, loud * 0.997f, 0.01f)
        val voice = level > maxOf(QUIETEST, floor * 2.5f)
        val open = strokes.lastOrNull()?.takeIf { !it.closed }
        if (open == null) {
            if (!voice) return false
            strokes += InkStroke(next++, at).also { it.put(level) }
            if (strokes.size > MOST) strokes.removeFirst()
            top = level; low = 0
            return true
        }
        top = maxOf(top, level); low = if (voice) 0 else low + 1
        open.put(level)
        val dip = open.size >= WORDLIKE && level < top * 0.35f
        if (low < 3 && !dip && open.size < LONGEST) return false
        open.closed = true
        if (open.size - low < 2) strokes.remove(open)   // a click, not a word
        return true
    }

    private fun InkStroke.put(level: Float) { points[size] = (level / loud).coerceIn(0f, 1f); size++ }

    /** The words up to [ms] of the recording are on screen. True when that took strokes away. */
    @Synchronized fun heard(ms: Long): Boolean = strokes.removeAll { it.closed && (it.startMs + it.endMs) / 2 <= ms }

    @Synchronized fun list(): List<InkStroke> = strokes.toList()

    companion object {
        /** One microphone chunk of the recorder. */
        const val STEP_MS = 33L
        /** Longer sounds become several strokes. */
        const val LONGEST = 18
        private const val WORDLIKE = 6
        /** About what the card can show; older ones go first when a model hears nothing for long. */
        private const val MOST = 40
        private const val QUIETEST = 0.004f
        private const val START_FLOOR = 0.004f
    }
}
