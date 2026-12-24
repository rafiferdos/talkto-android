package app.talkto.model

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * What stands between the microphone and every speech model. A model has to answer something, so a laugh becomes "Hello" and a cough "Thank you": sound in
 * which nobody speaks never reaches one, and a cough in the middle of a sentence is lowered to the level of the room.
 *
 * Every quarter of a second is judged once, while it is being recorded, from the second around it: by what kind of sound it is ([sounds]: the 527 answers of
 * the CED sound recogniser, the only one that knows a whisper from a breath) and by [SpeechDetector] (the only one that catches a short "no").
 * voice-weights.bin says how much each answer counts; it was fitted on laughs, coughs, sneezes, sniffs, room noise, and on read, quiet, whispered, slow and
 * one-word speech in English and Bangla. How, and how well it works on people it never heard: docs/results/noise-eval.md.
 *
 * From the score [sure] on somebody speaks. A little below it ([UNSURE]) are laughs and also some whispers: there the model is asked, and [hear] believes a
 * sentence but not a word or two, which is what models write for a noise.
 *
 * One gate follows one recording from its start; audio is asked for by byte offsets (16 kHz mono PCM16, like [Span]).
 */
class VoiceGate(private val sure: Float = DICTATION, private val sounds: (FloatArray) -> FloatArray?) {
    /** Sound for a speech model; not [sure]: only a whole sentence counts. */
    class Said(val pcm: ByteArray, val sure: Boolean)

    private val detector = SpeechDetector()
    private var speech = FloatArray(1024)
    private var steps = 0
    private var judged = 0
    private val known = HashMap<Int, Float>()

    /**
     * The recording from [from] to [to] with every other sound hushed, or null when nobody speaks in it. [end] is how much is recorded: the half second after
     * [to], when it is there, helps to judge the end. A [look] at what is still being said shows only what is sure, and asks more of the newest half second,
     * of which the end is not heard yet: words that appear for a cough and go again are as bad as words that stay.
     */
    @Synchronized fun clean(from: Int, to: Int, end: Int, look: Boolean = false, audio: (Int, Int) -> ByteArray): Said? {
        if (to <= from) return null
        listen(end, audio)
        val first = from / BLOCK_BYTES
        val scores = FloatArray((to - 1) / BLOCK_BYTES - first + 1) { score(first + it, end, audio) }
        // the block a sentence shares with the one before it still hears that one: alone it does not make this one speech
        val own = if (from == 0) 0 else (from + BLOCK_BYTES / 2 - 1) / BLOCK_BYTES + 1 - first
        val best = (own until scores.size).maxOfOrNull { scores[it] - if (look && first + it !in known) NEWEST else 0f } ?: return null
        if (best < sure - if (look) 0f else UNSURE) return null
        return Said(hush(audio(from, to), from, first, BooleanArray(scores.size) { scores[it] >= sure - KEPT }), best >= sure)
    }

    /** Judges what is new, so that little is left to do when the recording stops. */
    @Synchronized fun follow(end: Int, audio: (Int, Int) -> ByteArray) {
        listen(end, audio)
        while ((judged * BLOCK + AFTER) * STEP_BYTES <= end) score(judged++, end, audio)
    }

    /** The highest score in a whole clip. */
    @Synchronized fun best(pcm: ByteArray): Float {
        val audio = { a: Int, b: Int -> pcm.copyOfRange(a, b) }
        listen(pcm.size, audio)
        return (0..(pcm.size - 1) / BLOCK_BYTES).maxOf { score(it, pcm.size, audio) }
    }

    private fun listen(end: Int, audio: (Int, Int) -> ByteArray) {
        val until = end / STEP_BYTES
        if (until <= steps) return
        val pcm = Wav.floats(audio(steps * STEP_BYTES, until * STEP_BYTES))
        if (until > speech.size) speech = speech.copyOf(max(until, speech.size * 2))
        for (i in steps until until) speech[i] = detector.next(pcm, (i - steps) * SpeechDetector.STEP)
        steps = until
    }

    private fun score(block: Int, end: Int, audio: (Int, Int) -> ByteArray): Float {
        known[block]?.let { return it }
        val at = block * BLOCK; val until = (at + AFTER) * STEP_BYTES
        val p = sounds(Wav.floats(audio(max(0, at - BEFORE) * STEP_BYTES, min(end, until)))) ?: return Float.MAX_VALUE   // no recogniser on this phone: everything is heard, as before
        val w = weights
        var s = w[0] + w[1] * ln(SPEECH.sumOf { p[it].toDouble() }.toFloat() + TINY) + w[2] * sureness(at, 1) + w[3] * sureness(at, 5) + w[4] * sureness(at, 14)
        for (i in p.indices) s += w[5 + i] * ln(p[i] + TINY)
        if (end >= until) known[block] = s
        return s
    }

    /** The surest stretch of [width] steps around a block, as log odds. */
    private fun sureness(at: Int, width: Int): Float {
        var best = 0f
        for (i in at - 4 until at + 12) {
            var sum = 0f
            for (j in i - width / 2..i + (width - 1) / 2) if (j in 0 until steps) sum += speech[j]
            best = max(best, sum / width)
        }
        return ln((best + .01f) / (1.01f - best))
    }

    /** Lowers what is loud and further than a block away from a voice to the level of the room. Pauses are left as they are: a model hears the change. */
    private fun hush(pcm: ByteArray, from: Int, first: Int, voice: BooleanArray): ByteArray {
        val n = (pcm.size + STEP_BYTES - 1) / STEP_BYTES
        val level = FloatArray(n) { AudioLevel.rms(pcm, it * STEP_BYTES, min(pcm.size, (it + 1) * STEP_BYTES)) }
        val block = { i: Int -> (from + i * STEP_BYTES) / BLOCK_BYTES - first }
        val near = BooleanArray(n) { val b = block(it); (b - 1..b + 1).any { k -> k in voice.indices && voice[k] } }
        val said = level.filterIndexed { i, _ -> near[i] }.sorted()
        if (said.isEmpty()) return pcm
        val room = level.sorted()[n / 10] + ROOM_LEAST
        val loud = max(room * 2, said[said.size * 4 / 5] * .05f)
        val keep = FloatArray(n) { if (near[it] || level[it] <= loud) 1f else min(1f, room / level[it]) }
        if (keep.all { it == 1f }) return pcm
        val out = ByteBuffer.allocate(pcm.size).order(ByteOrder.LITTLE_ENDIAN); val src = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
        var gain = keep[0]
        for (i in 0 until pcm.size / 2) { gain += (keep[min(n - 1, i / SpeechDetector.STEP)] - gain) * .02f; out.putShort((src.getShort(i * 2) * gain).toInt().toShort()) }   // no click where it changes
        return out.array()
    }

    companion object {
        /** The phone is near. */
        const val DICTATION = -.5f
        /** A meeting: people sit far away, so more is believed. */
        const val MEETING = -2f
        /** So far below "sure" the model may still be asked. */
        private const val UNSURE = 2.5f
        private const val NEWEST = 1f
        /** So far below it a piece of a sentence is left as it is: a whispered end of a word is worth more than a hushed breath. */
        private const val KEPT = 1.5f

        private const val STEP_BYTES = SpeechDetector.STEP * 2
        private const val BLOCK = 8                        // steps: a quarter of a second
        private const val BLOCK_BYTES = BLOCK * STEP_BYTES
        private const val BEFORE = 12                      // what the recogniser hears of the time around a block
        private const val AFTER = BLOCK + 12
        private const val TINY = 3e-3f
        private const val ROOM_LEAST = 3e-5f
        private val SPEECH = intArrayOf(0, 1, 2, 3, 4, 5, 7)   // speech, man, woman, child, conversation, narration, synthesizer
        private val weights by lazy { resource("voice-weights.bin").let { b -> FloatArray(b.remaining() / 4) { b.getFloat() } } }

        internal fun resource(name: String): ByteBuffer = ByteBuffer.wrap(VoiceGate::class.java.getResourceAsStream("/voice/$name")!!.use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN)
    }
}

/**
 * What [model] writes for the recording from [from] to [to] (see [VoiceGate.clean]), a quiet voice brought up first ([Gain]). Null when nobody speaks: then the
 * model is not even asked, or it wrote a word or two for something that only might be a voice. Without a gate the model hears everything.
 */
suspend fun VoiceGate?.hear(from: Int, to: Int, end: Int, audio: (Int, Int) -> ByteArray, look: Boolean = false, model: suspend (FloatArray) -> TranscriptionResult): TranscriptionResult? {
    val said = if (this == null) VoiceGate.Said(audio(from, to), true) else clean(from, to, end, look, audio) ?: return null
    return model(Gain.apply(Wav.floats(said.pcm))).takeIf { said.sure || isSentence(it.text) }
}

/** The same for a whole clip. */
suspend fun VoiceGate?.hear(pcm: ByteArray, model: suspend (FloatArray) -> TranscriptionResult): TranscriptionResult? = hear(0, pcm.size, pcm.size, { a, b -> pcm.copyOfRange(a, b) }, model = model)

private val word = Regex("""[\p{L}\p{M}\p{N}']+""")
private val unspaced = Regex("""[\p{IsHan}\p{IsHiragana}\p{IsKatakana}\p{IsThai}]""")
/** Three different words; in a language written without spaces, six different characters. */
internal fun isSentence(text: String) = word.findAll(text.lowercase()).map { it.value }.distinct().count() >= 3 || unspaced.findAll(text).map { it.value }.distinct().count() >= 6
