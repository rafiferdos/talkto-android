package app.talkto.speech

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import app.talkto.model.Wav
import kotlin.math.PI
import kotlin.math.sin

/** Where the recorder gets its 16 kHz mono PCM16 from: the microphone, or a pretend voice for the emulator and tests. */
interface PcmSource {
    /** Throws if the source cannot be opened. */
    fun start()
    /** Blocks until some audio is there; returns the byte count, or 0 or less for "nothing yet". */
    fun read(buf: ByteArray): Int
    fun stop()
}

class MicSource : PcmSource {
    private var record: AudioRecord? = null

    @SuppressLint("MissingPermission")   // the caller checks RECORD_AUDIO before starting
    override fun start() {
        val min = AudioRecord.getMinBufferSize(Wav.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val r = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, Wav.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 16384) * 2)
        check(r.state == AudioRecord.STATE_INITIALIZED) { "microphone unavailable" }
        record = r; r.startRecording()
    }

    override fun read(buf: ByteArray): Int = record?.read(buf, 0, buf.size) ?: 0

    override fun stop() { runCatching { record?.stop() }; record?.release(); record = null }
}

/**
 * A pretend voice, in real time: [speechMs] of a syllable-modulated tone, then [pauseMs] of near silence, repeated.
 * Used where there is no microphone to speak into (the emulator, the demo engine) and in tests.
 */
class DemoSource(private val speechMs: Int = 2600, private val pauseMs: Int = 1200) : PcmSource {
    private var samples = 0L

    override fun start() { samples = 0 }

    override fun read(buf: ByteArray): Int {
        val n = buf.size / 2
        Thread.sleep(n * 1000L / Wav.SAMPLE_RATE)
        val cycle = (speechMs + pauseMs).toLong() * Wav.SAMPLE_RATE / 1000
        for (i in 0 until n) {
            val pos = (samples + i) % cycle
            val t = (samples + i) / Wav.SAMPLE_RATE.toDouble()
            val talking = pos < speechMs.toLong() * Wav.SAMPLE_RATE / 1000
            val envelope = if (talking) 0.35 + 0.65 * maxOf(0.0, sin(t * 9)) else 0.0
            val v = (envelope * 9000 * sin(2 * PI * 180 * t) + (if (talking) 0.0 else 10.0)).toInt()
            buf[i * 2] = (v and 0xFF).toByte(); buf[i * 2 + 1] = (v shr 8).toByte()
        }
        samples += n
        return buf.size
    }

    override fun stop() = Unit
}
