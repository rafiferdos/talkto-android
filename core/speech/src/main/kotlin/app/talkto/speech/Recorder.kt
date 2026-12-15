package app.talkto.speech

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import app.talkto.model.AudioLevel
import app.talkto.model.Wav
import java.io.ByteArrayOutputStream

/** Records 16 kHz mono PCM16 from the microphone on its own thread. Stops by itself at ten minutes. */
class Recorder(private val onLevel: (Float) -> Unit) {
    private var record: AudioRecord? = null
    private var thread: Thread? = null
    private val data = ByteArrayOutputStream()
    @Volatile private var running = false
    @Volatile var limitReached = false; private set

    val seconds: Double get() = synchronized(data) { data.size() / Wav.BYTES_PER_SECOND.toDouble() }

    @SuppressLint("MissingPermission")   // the caller checks RECORD_AUDIO before starting
    fun start() {
        val min = AudioRecord.getMinBufferSize(Wav.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val r = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, Wav.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 16384) * 2)
        check(r.state == AudioRecord.STATE_INITIALIZED) { "microphone unavailable" }
        record = r; running = true; r.startRecording()
        thread = Thread({
            val buf = ByteArray(Wav.SAMPLE_RATE / 30 * 2)   // about 30 level updates per second
            while (running) {
                val n = r.read(buf, 0, buf.size)
                if (n <= 0) continue
                synchronized(data) { data.write(buf, 0, n) }
                onLevel(AudioLevel.peak(buf.copyOf(n)))
                if (synchronized(data) { data.size() } >= MAX_BYTES) { limitReached = true; running = false }
            }
        }, "talkto-recorder").also { it.start() }
    }

    /** Stops and returns what was recorded. */
    fun stop(): ByteArray {
        running = false
        thread?.join(1000)
        runCatching { record?.stop() }; record?.release(); record = null
        return synchronized(data) { data.toByteArray() }
    }

    companion object { const val MAX_BYTES = 10 * 60 * Wav.BYTES_PER_SECOND }
}
