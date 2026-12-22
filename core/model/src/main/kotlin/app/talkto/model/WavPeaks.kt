package app.talkto.model

import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.math.sqrt

/** The outline of a recording for a list row: a few short looks into the file, never the whole of it. */
object WavPeaks {
    class Clip(val seconds: Int, val bars: List<Float>)

    private const val LOOK_BYTES = 1024
    private const val LOOKS = 3

    /** [count] bar heights from 0 to 1, the loudest being 1. Null for a file with no sound data. */
    fun read(file: File, count: Int): Clip? = RandomAccessFile(file, "r").use { f ->
        val data = f.length() - Wav.HEADER_SIZE
        if (data < LOOK_BYTES * count) return null
        val buf = ByteArray(LOOK_BYTES)
        val peaks = List(count) { i ->
            (0 until LOOKS).maxOf { k ->
                val at = (data * (i * LOOKS + k) / (count * LOOKS)).coerceAtMost(data - LOOK_BYTES)
                f.seek(Wav.HEADER_SIZE + at / 2 * 2)
                f.readFully(buf)
                (0 until LOOK_BYTES step 2).maxOf { b -> abs((buf[b + 1].toInt() shl 8) or (buf[b].toInt() and 0xff)) }
            }
        }
        val top = peaks.max().coerceAtLeast(1)
        Clip((data / Wav.BYTES_PER_SECOND).toInt(), peaks.map { sqrt(it / top.toFloat()) })   // square root: quiet words stay visible beside a loud one
    }
}
