package app.talkto.speech

import app.talkto.model.AudioLevel
import app.talkto.model.Wav
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Records hours of 16 kHz mono sound straight into a WAV file, on its own thread. What was read is in the file at once, so an app that dies loses
 * the last instant only; [WavDisk.repair] then writes the length the header is missing. Stops by itself at [maxMs] or when the storage is full.
 */
class DiskRecorder(private val file: File, private val source: PcmSource, private val maxMs: Long = MAX_MS, private val onLevel: (Float) -> Unit = {}) {
    enum class Ended { Asked, Limit, Full }

    private var thread: Thread? = null
    @Volatile private var running = false
    @Volatile private var bytes = 0L
    @Volatile var paused = false
    /** Set when the recording stopped by itself. */
    @Volatile var ended: Ended? = null; private set
    val ms: Long get() = bytes * 1000 / Wav.BYTES_PER_SECOND
    val silenced: Boolean get() = running && !paused && source.silenced

    fun start() {
        Microphone.take(this)
        val out = try { file.parentFile?.mkdirs(); FileOutputStream(file) } catch (e: Exception) { Microphone.release(this); throw e }
        try { out.write(Wav.header(0)); source.start() } catch (e: Exception) { out.close(); file.delete(); Microphone.release(this); throw e }
        running = true
        thread = Thread({
            out.use {
                val buf = ByteArray(Wav.SAMPLE_RATE / 30 * 2)
                var checked = 0L
                while (running) {
                    val n = source.read(buf)
                    if (n <= 0) { if (n < 0) Thread.sleep(5); continue }
                    if (paused) { onLevel(0f); continue }
                    // the last megabytes stay free: a full phone cannot save the database either
                    if (bytes - checked > 1 shl 20) { checked = bytes; if (file.usableSpace < KEEP_FREE) { ended = Ended.Full; break } }
                    try { out.write(buf, 0, n) } catch (e: java.io.IOException) { ended = Ended.Full; break }
                    bytes += n
                    onLevel(AudioLevel.peak(buf.copyOf(n)))
                    if (ms >= maxMs) { ended = Ended.Limit; break }
                }
                running = false
            }
        }, "talkto-meeting").also { it.start() }
    }

    /** Ends the file and returns its length in milliseconds. */
    fun stop(): Long {
        if (ended == null) ended = Ended.Asked
        running = false
        thread?.join(2000)
        source.stop()
        Microphone.release(this)
        return WavDisk.repair(file)
    }

    companion object { const val MAX_MS = 4 * 60 * 60_000L; const val KEEP_FREE = 100L * 1024 * 1024 }
}

/** A 16 kHz mono WAV of any length, read a piece at a time. */
object WavDisk {
    /** Writes the true length into the header and returns it in milliseconds; 0 when the file holds no sound. */
    fun repair(file: File): Long {
        val data = file.length() - Wav.HEADER_SIZE
        if (data < 2) return 0
        val even = data - data % 2
        RandomAccessFile(file, "rw").use { it.setLength(Wav.HEADER_SIZE + even); it.seek(0); it.write(Wav.header(even.toInt())) }
        return even * 1000 / Wav.BYTES_PER_SECOND
    }

    private fun at(ms: Long) = Wav.HEADER_SIZE + ms * Wav.SAMPLE_RATE / 1000 * 2

    /** The samples from [fromMs] to [toMs], as far as the file goes. */
    fun read(file: File, fromMs: Long, toMs: Long): FloatArray = RandomAccessFile(file, "r").use { f ->
        val from = at(fromMs).coerceAtMost(f.length()); val n = ((minOf(at(toMs), f.length()) - from) / 2).toInt().coerceAtLeast(0)
        val raw = ByteArray(n * 2)
        f.seek(from); f.readFully(raw)
        val b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        FloatArray(n) { b.getShort(it * 2) / 32768f }
    }

    /** How loud each tenth of a second is. */
    fun loudness(file: File): FloatArray {
        val step = Wav.BYTES_PER_SECOND / 10
        val out = FloatArray(((file.length() - Wav.HEADER_SIZE) / step).toInt().coerceAtLeast(0))
        file.inputStream().buffered(1 shl 18).use { i ->
            i.skip(Wav.HEADER_SIZE.toLong())
            val buf = ByteArray(step)
            for (k in out.indices) { var n = 0; while (n < step) { val r = i.read(buf, n, step - n); if (r < 0) break; n += r }; out[k] = AudioLevel.rms(buf, 0, n) }
        }
        return out
    }
}
