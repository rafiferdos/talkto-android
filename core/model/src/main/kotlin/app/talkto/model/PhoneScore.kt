package app.talkto.model

import java.text.Normalizer
import kotlin.math.ln
import kotlin.math.roundToInt

/** Errors of a transcript against its reference, as the eval script counts them (NFC, lower case, no punctuation or symbols, ASCII digits). */
object ErrorRate {
    fun normalize(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFC).lowercase()
        .map { c -> if (c in '০'..'৯') '0' + (c - '০') else c }
        .filter { c -> c.isLetterOrDigit() || c.isWhitespace() || Character.getType(c).let { it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt() } }
        .joinToString("").split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

    /** Word error rate in percent (can pass 100 when the transcript is longer than the reference). */
    fun wer(reference: String, hypothesis: String): Double = rate(normalize(reference).split(' '), normalize(hypothesis).split(' ').filter { it.isNotEmpty() })

    /** Character error rate in percent. */
    fun cer(reference: String, hypothesis: String): Double = rate(normalize(reference).toList(), normalize(hypothesis).toList())

    private fun <T> rate(r: List<T>, h: List<T>): Double {
        var prev = IntArray(h.size + 1) { it }
        var cur = IntArray(h.size + 1)
        for (i in 1..r.size) {
            cur[0] = i
            for (j in 1..h.size) cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (r[i - 1] == h[j - 1]) 0 else 1)
            prev = cur.also { cur = prev }
        }
        return 100.0 * prev[h.size] / maxOf(1, r.size)
    }
}

/**
 * One number for "how good is this model on this phone", 0..100: 60 % accuracy, 30 % speed, 10 % memory. Accuracy comes from the bundled clips (a word error
 * of 40 % or a Bangla character error of 25 % is worth nothing); speed is logarithmic and full at 20x real time; memory is what is left of half the phone's RAM.
 */
object PhoneScore {
    data class Score(val value: Int, /** False when the model hears neither English nor Bangla, so only speed and memory count. */ val accuracyMeasured: Boolean)

    fun of(m: ModelMeasure, totalMb: Int): Score {
        val speed = (ln(1 + m.rtfx) / ln(21.0)).coerceIn(0.0, 1.0)
        val memory = (1 - m.peakMb / (totalMb / 2.0)).coerceIn(0.0, 1.0)
        val parts = listOfNotNull(m.wer?.let { 1 - it / 40 }, m.cer?.let { 1 - it / 25 }).map { it.coerceIn(0.0, 1.0) }
        val value = if (parts.isEmpty()) 0.75 * speed + 0.25 * memory else 0.6 * parts.average() + 0.3 * speed + 0.1 * memory
        return Score((value * 100).roundToInt(), parts.isNotEmpty())
    }
}
