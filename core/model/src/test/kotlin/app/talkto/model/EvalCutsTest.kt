package app.talkto.model

import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Not a check: writes, for the eval script, what the app would hand the engine for each clip of a folder (TALKTO_CUTS_DIR): the whole clip and
 * the pieces at [Segmenter]'s cut points, each with the [Gain] the app applies. `--chunks cuts.json` of scripts/eval-bangla.py reads them.
 */
class EvalCutsTest {
    @Test fun `write the cut points of the eval clips`() {
        val dir = File(System.getenv("TALKTO_CUTS_DIR") ?: "")
        assumeTrue(dir.isDirectory)
        val whole = ArrayList<String>(); val cut = ArrayList<String>()
        for (f in dir.listFiles { f -> f.extension == "wav" }!!.sorted()) {
            val pcm = pcm16(f.readBytes())
            val segmenter = Segmenter()
            val spans = buildList {
                for (p in pcm.indices step 3200) addAll(segmenter.feed(pcm.copyOfRange(p, minOf(p + 3200, pcm.size))))
                segmenter.finish()?.let(::add)
            }
            // the app skips a sentence shorter than 250 ms or with nothing but noise in it
            val kept = spans.filter { it.end - it.start >= 8000 && AudioLevel.peak(pcm.copyOfRange(it.start, it.end)) >= Gain.NOISE_PEAK }
            whole += "\"${f.name}\": [${piece(pcm, Span(0, pcm.size))}]"
            cut += "\"${f.name}\": [${kept.joinToString { piece(pcm, it) }}]"
        }
        File(dir.parentFile, "${dir.name}-whole.json").writeText(whole.joinToString(",\n", "{", "}"))
        File(dir.parentFile, "${dir.name}-cut.json").writeText(cut.joinToString(",\n", "{", "}"))
    }

    private fun piece(pcm: ByteArray, s: Span): String {
        val b = ByteBuffer.wrap(pcm, s.start, s.end - s.start).slice().order(ByteOrder.LITTLE_ENDIAN)
        val samples = FloatArray((s.end - s.start) / 2) { b.getShort(it * 2) / 32768f }
        return "[${s.start / 2}, ${s.end / 2}, ${Gain.of(samples)}]"
    }

    /** FLEURS clips are 32-bit float WAV; the app's recorder makes 16-bit. */
    private fun pcm16(wav: ByteArray): ByteArray {
        val b = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        var p = 12; var float = false
        while (true) {
            val id = String(wav, p, 4); val size = b.getInt(p + 4)
            if (id == "fmt ") float = b.getShort(p + 8).toInt() == 3
            if (id == "data") {
                if (!float) return wav.copyOfRange(p + 8, p + 8 + size)
                val out = ByteBuffer.allocate(size / 2).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until size / 4) out.putShort((b.getFloat(p + 8 + i * 4).coerceIn(-1f, 1f) * 32767).toInt().toShort())
                return out.array()
            }
            p += 8 + size + (size and 1)
        }
    }
}
