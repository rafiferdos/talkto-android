package app.talkto.model

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** The voice line of the record button: a sine carrier whose height follows the recent microphone level. */
object Waveform {
    const val POINT_COUNT = 48
    private const val WAVES = 5f            // carrier cycles across the line
    private const val RESTING_LEVEL = 0.06f // a faint ripple stays visible in silence, so the line never looks dead while recording

    /**
     * Fills [y] with offsets in -1..1 (0 is the centre line, to be scaled by half the line height).
     * [levels] is the level history (0..1), oldest first, one value per point; the newest is last.
     * [amplitude] (0..1) fades the whole line to flat. Both ends are always 0, so the line seems to come out of nothing.
     */
    fun fill(levels: FloatArray, phase: Double, amplitude: Float, y: FloatArray) {
        val n = y.size
        require(levels.size == n) { "levels and y must have the same length" }
        for (i in 0 until n) {
            val t = if (n > 1) i / (n - 1).toFloat() else 0.5f
            val taper = sin(PI.toFloat() * t)
            val level = levels[i].coerceIn(0f, 1f)
            val height = RESTING_LEVEL + (1f - RESTING_LEVEL) * level
            y[i] = taper * height * amplitude.coerceIn(0f, 1f) * sin(phase.toFloat() + 2f * PI.toFloat() * WAVES * t)
        }
    }
}

class ParsedWav(val sampleRate: Int, val samples: FloatArray)

/** 16-bit mono PCM WAV files (what the speech engine takes). */
object Wav {
    const val SAMPLE_RATE = 16000
    const val HEADER_SIZE = 44
    /** 16-bit mono: two bytes per sample. */
    const val BYTES_PER_SECOND = SAMPLE_RATE * 2

    fun header(dataBytes: Int, sampleRate: Int = SAMPLE_RATE): ByteArray {
        val b = ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray(Charsets.US_ASCII)).putInt(36 + dataBytes)
        b.put("WAVEfmt ".toByteArray(Charsets.US_ASCII)).putInt(16)
        b.putShort(1).putShort(1)                   // PCM, mono
        b.putInt(sampleRate).putInt(sampleRate * 2) // sample rate, byte rate
        b.putShort(2).putShort(16)                  // block align, bits
        b.put("data".toByteArray(Charsets.US_ASCII)).putInt(dataBytes)
        return b.array()
    }

    fun toWavBytes(pcm16: ByteArray, sampleRate: Int = SAMPLE_RATE): ByteArray = header(pcm16.size, sampleRate) + pcm16

    fun durationMs(pcmBytes: Int, sampleRate: Int = SAMPLE_RATE): Int = (pcmBytes * 1000L / (sampleRate * 2)).toInt()

    /** Reads a 16-bit mono PCM WAV into floats in -1..1. Anything else is refused: the engine takes nothing else. */
    fun parse(bytes: ByteArray): ParsedWav {
        require(bytes.size >= 12 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" && String(bytes, 8, 4, Charsets.US_ASCII) == "WAVE") { "not a WAV file" }
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var rate = 0
        var p = 12
        while (p + 8 <= bytes.size) {
            val id = String(bytes, p, 4, Charsets.US_ASCII)
            // Chunk sizes are unsigned, and a streamed WAV writes 0xFFFFFFFF for "until the end": clamp to what is there.
            // len is never negative, so p advances by at least 8 and the loop always ends.
            val len = minOf(b.getInt(p + 4).toLong() and 0xFFFFFFFFL, (bytes.size - p - 8).toLong()).toInt()
            if (id == "fmt ") {
                require(len >= 16) { "WAV fmt chunk is too short" }
                require(b.getShort(p + 8).toInt() == 1) { "WAV is not PCM" }
                require(b.getShort(p + 10).toInt() == 1) { "WAV is not mono" }
                require(b.getShort(p + 22).toInt() == 16) { "WAV is not 16-bit" }
                rate = b.getInt(p + 12)
            }
            if (id == "data") {
                require(rate > 0) { "WAV has no fmt chunk before its data" }
                val start = p + 8
                return ParsedWav(rate, FloatArray(len / 2) { b.getShort(start + it * 2) / 32768f })
            }
            p += 8 + len + (len and 1)
        }
        throw IllegalArgumentException("WAV has no data chunk")
    }
}

object AudioLevel {
    /** Loudest sample in a 16-bit little-endian PCM buffer, 0..1. */
    fun peak(pcm16: ByteArray): Float {
        var max = 0
        var i = 0
        while (i + 1 < pcm16.size) {
            val s = (pcm16[i].toInt() and 0xFF) or (pcm16[i + 1].toInt() shl 8)   // sign-extends through the high byte
            max = maxOf(max, abs(s))
            i += 2
        }
        return minOf(1f, max / 32768f)
    }
}
