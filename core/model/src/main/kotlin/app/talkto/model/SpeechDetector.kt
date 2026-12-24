package app.talkto.model

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Is somebody speaking? Silero VAD v6 (MIT, https://github.com/snakers4/silero-vad), a very small network that answers 0..1 for every 32 ms of 16 kHz sound,
 * written out here the way the desktop app does it (same weight file, half precision, in the order they are read below). One instance follows one recording
 * from its start. Not thread-safe.
 */
class SpeechDetector {
    private val input = FloatArray(BEFORE + STEP + HOP)
    private var state = FloatArray(HIDDEN)
    private val cell = FloatArray(HIDDEN)

    /** How sure it is that the next [STEP] samples hold speech. */
    fun next(pcm: FloatArray, from: Int = 0): Float {
        input.copyInto(input, 0, STEP, STEP + BEFORE)   // the end of the piece before
        pcm.copyInto(input, BEFORE, from, from + STEP)
        for (i in 0 until HOP) input[BEFORE + STEP + i] = input[BEFORE + STEP - 2 - i]   // mirrored past the end

        var x = Array(FRAMES) { t ->
            FloatArray(BINS) { k ->
                val re = dot(Net.cos, k * WINDOW, input, t * HOP, WINDOW); val im = dot(Net.sin, k * WINDOW, input, t * HOP, WINDOW)
                sqrt(re * re + im * im)
            }
        }
        for (c in Net.layers) x = c.run(x)

        val gates = FloatArray(4 * HIDDEN) { i ->   // in, out, forget, new
            dot(Net.inWeights, i * HIDDEN, x[0], 0, HIDDEN) + dot(Net.stateWeights, i * HIDDEN, state, 0, HIDDEN) + Net.gateBias[i] + Net.gateBias[i + 4 * HIDDEN]
        }
        var sum = Net.lastBias
        val now = FloatArray(HIDDEN)
        for (i in 0 until HIDDEN) {
            cell[i] = sigmoid(gates[2 * HIDDEN + i]) * cell[i] + sigmoid(gates[i]) * tanh(gates[3 * HIDDEN + i])
            now[i] = sigmoid(gates[HIDDEN + i]) * tanh(cell[i])
            sum += max(0f, now[i]) * Net.last[i]
        }
        state = now
        return sigmoid(sum)
    }

    /** A convolution over time (three steps wide) and the "nothing below zero" after it. */
    private class Layer(private val from: Int, private val to: Int, private val stride: Int, private val weights: FloatArray, private val bias: FloatArray) {
        fun run(x: Array<FloatArray>) = Array((x.size - 1) / stride + 1) { t ->
            FloatArray(to) { o ->
                var s = bias[o]
                for (k in 0 until 3) { val at = t * stride + k - 1; if (at in x.indices) s += dot(weights, (o * 3 + k) * from, x[at], 0, from) }
                max(0f, s)
            }
        }
    }

    private object Net {
        val cos = FloatArray(BINS * WINDOW)
        val sin = FloatArray(BINS * WINDOW)
        val layers: List<Layer>
        val inWeights: FloatArray
        val stateWeights: FloatArray
        val gateBias: FloatArray
        val last: FloatArray
        val lastBias: Float

        init {
            for (k in 0 until BINS) for (n in 0 until WINDOW) {
                val hann = 0.5 - 0.5 * kotlin.math.cos(2 * Math.PI * n / WINDOW); val turn = 2 * Math.PI * k * n / WINDOW
                cos[k * WINDOW + n] = (hann * kotlin.math.cos(turn)).toFloat(); sin[k * WINDOW + n] = (hann * kotlin.math.sin(turn)).toFloat()
            }
            val file = VoiceGate.resource("silero-vad-v6.bin")
            fun read(count: Int) = FloatArray(count) { half(file.getShort().toInt()) }
            fun conv(from: Int, to: Int, stride: Int): Layer {
                val w = read(to * from * 3); val sorted = FloatArray(w.size)   // stored [to, from, 3]; next to each other they are read faster as [to, 3, from]
                for (o in 0 until to) for (i in 0 until from) for (k in 0 until 3) sorted[(o * 3 + k) * from + i] = w[(o * from + i) * 3 + k]
                return Layer(from, to, stride, sorted, read(to))
            }
            layers = listOf(conv(BINS, 128, 1), conv(128, 64, 2), conv(64, 64, 2), conv(64, HIDDEN, 1))
            inWeights = read(4 * HIDDEN * HIDDEN); stateWeights = read(4 * HIDDEN * HIDDEN); gateBias = read(8 * HIDDEN)
            last = read(HIDDEN); lastBias = read(1)[0]
        }

        private fun half(h: Int): Float {
            val e = h shr 10 and 31; val m = h and 1023
            val v = if (e == 0) m * 5.9604645e-8f else Float.fromBits((e + 112 shl 23) or (m shl 13))
            return if (h and 0x8000 != 0) -v else v
        }
    }

    companion object {
        /** Samples per answer (32 ms). */
        const val STEP = 512
        private const val BEFORE = 64
        private const val WINDOW = 256
        private const val HOP = 128
        private const val BINS = WINDOW / 2 + 1
        private const val FRAMES = 4
        private const val HIDDEN = 128

        private fun sigmoid(v: Float) = 1 / (1 + exp(-v))

        /** Four sums side by side: the phone's compiler does not do this by itself for floats. */
        private fun dot(a: FloatArray, ai: Int, b: FloatArray, bi: Int, n: Int): Float {
            var s0 = 0f; var s1 = 0f; var s2 = 0f; var s3 = 0f; var i = 0
            while (i + 3 < n) {
                s0 += a[ai + i] * b[bi + i]; s1 += a[ai + i + 1] * b[bi + i + 1]; s2 += a[ai + i + 2] * b[bi + i + 2]; s3 += a[ai + i + 3] * b[bi + i + 3]; i += 4
            }
            while (i < n) { s0 += a[ai + i] * b[bi + i]; i++ }
            return s0 + s1 + s2 + s3
        }
    }
}
