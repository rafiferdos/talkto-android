package app.talkto.speech

import android.content.Context
import android.util.Log
import app.talkto.model.VoiceGate
import com.k2fsa.sherpa.onnx.AudioTagging
import com.k2fsa.sherpa.onnx.AudioTaggingConfig
import com.k2fsa.sherpa.onnx.AudioTaggingModelConfig

/**
 * The sound recogniser [VoiceGate] asks: CED-tiny (Apache-2.0), which knows 527 kinds of sound. The one model that comes with the app (6 MB): coughs and
 * laughs have to stay out of the very first recording, whichever speech model was downloaded. Loaded once and kept.
 */
class SoundTagger(private val context: Context) {
    private var tagger: AudioTagging? = null
    private var broken = false

    /** For one recording. */
    fun gate(least: Float = VoiceGate.DICTATION) = VoiceGate(least, ::tell)

    @Synchronized private fun tell(pcm: FloatArray): FloatArray? {
        if (broken) return null
        return try {
            val t = tagger ?: AudioTagging(context.assets, AudioTaggingConfig(AudioTaggingModelConfig(ced = "voice/ced-tiny.int8.onnx"), "voice/ced-labels.csv", KINDS)).also { tagger = it }
            val stream = t.createStream()
            try { stream.acceptWaveform(pcm, 16000); FloatArray(KINDS).also { p -> for (e in t.compute(stream)) p[e.index] = e.prob } } finally { stream.release() }
        } catch (e: Throwable) {   // no library for this processor: everything is heard, as if there were no gate
            Log.w("SoundTagger", "no sound recogniser", e); broken = true; null
        }
    }

    private companion object { const val KINDS = 527 }
}
