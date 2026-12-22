package app.talkto.speech

import com.k2fsa.sherpa.onnx.SpokenLanguageIdentification
import com.k2fsa.sherpa.onnx.SpokenLanguageIdentificationConfig
import com.k2fsa.sherpa.onnx.SpokenLanguageIdentificationWhisperConfig
import java.io.Closeable

/** Tells Bangla from English with Whisper Tiny, for meetings that mix both. Anything it does not call English counts as Bangla (measured: docs/results/meeting-eval.md). */
class LanguageEar(store: ModelStore) : Closeable {
    private val dir = store.packDir(MODEL)!!
    private val lid = SpokenLanguageIdentification(null, SpokenLanguageIdentificationConfig(
        SpokenLanguageIdentificationWhisperConfig("$dir/tiny-encoder.int8.onnx", "$dir/tiny-decoder.int8.onnx"), numThreads = NativeSpeechEngine.performanceCores()))

    fun hear(pcm: FloatArray): String {
        val s = lid.createStream()
        try { s.acceptWaveform(pcm, 16000); return if (lid.compute(s) == "en") "en" else "bn" } finally { s.release() }
    }
    override fun close() = lid.release()

    companion object {
        const val MODEL = "whisper-tiny"
        /** Shorter pieces are guessed too often; they take the language of what was said before them. */
        const val MIN_MS = 2_500L
    }
}
