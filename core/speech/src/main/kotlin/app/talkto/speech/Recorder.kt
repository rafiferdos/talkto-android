package app.talkto.speech

import app.talkto.model.AudioLevel
import app.talkto.model.Wav
import java.io.ByteArrayOutputStream

/**
 * Records 16 kHz mono PCM16 from the microphone on its own thread. Stops by itself at ten minutes.
 * [onChunk] gets every stored chunk (about 33 ms) on the recorder thread; while [paused] nothing is stored or reported.
 */
class Recorder(private val onLevel: (Float) -> Unit, private val onChunk: (ByteArray) -> Unit = {}, private val source: PcmSource = MicSource()) {
    private class Store : ByteArrayOutputStream() {
        fun slice(from: Int, to: Int): ByteArray = synchronized(this) { buf.copyOfRange(from.coerceIn(0, count), to.coerceIn(0, count)) }
    }

    private var thread: Thread? = null
    private val data = Store()
    @Volatile private var running = false
    @Volatile var paused = false
    @Volatile var limitReached = false; private set

    val seconds: Double get() = synchronized(data) { data.size() / Wav.BYTES_PER_SECOND.toDouble() }

    /** Bytes recorded so far; the audio between two offsets comes from [slice]. */
    val size: Int get() = synchronized(data) { data.size() }

    fun slice(from: Int, to: Int): ByteArray = data.slice(from, to)

    fun start() {
        Microphone.take(this)
        try { source.start() } catch (e: Exception) { Microphone.release(this); throw e }
        running = true
        thread = Thread({
            val buf = ByteArray(Wav.SAMPLE_RATE / 30 * 2)   // about 30 level updates per second
            while (running) {
                val n = source.read(buf)
                if (n <= 0) { if (n < 0) Thread.sleep(5); continue }   // an error code: do not spin
                if (paused) { onLevel(0f); continue }
                val chunk = buf.copyOf(n)
                synchronized(data) { data.write(chunk, 0, n) }
                onLevel(AudioLevel.peak(chunk))
                onChunk(chunk)
                if (synchronized(data) { data.size() } >= MAX_BYTES) { limitReached = true; running = false }
            }
        }, "talkto-recorder").also { it.start() }
    }

    /** Stops and returns what was recorded. */
    fun stop(): ByteArray {
        running = false
        thread?.join(1000)
        source.stop()
        Microphone.release(this)
        return synchronized(data) { data.toByteArray() }
    }

    companion object { const val MAX_BYTES = 10 * 60 * Wav.BYTES_PER_SECOND }
}

/** The microphone belongs to one recording at a time, whichever part of talkto makes it: two at once would each hear half, or silence. */
object Microphone {
    private val owner = java.util.concurrent.atomic.AtomicReference<Any?>(null)
    val busy: Boolean get() = owner.get() != null
    internal fun take(who: Any) = check(owner.compareAndSet(null, who)) { "another recording has the microphone" }
    internal fun release(who: Any) { owner.compareAndSet(who, null) }
}
