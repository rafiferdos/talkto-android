package app.talkto.speech

import app.talkto.model.EngineException
import app.talkto.model.SpeakerTurn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File

/** The model that tells speakers apart (NVIDIA Nemotron 3 Diarization, licence OpenMDW 1.1), from sherpa-onnx's own release archive. */
object SpeakerPacks {
    const val ID = "speakers"
    const val FILE = "nemotron-3-diarization.int8.onnx"
    private const val NAME = "sherpa-onnx-nemotron-3-diarization-int8-2026-12-21"
    val all = listOf(Pack(ID, "meeting/speakers", mapOf(FILE to "f8080df07a3d4f9410cca87d2af09f07d0d71eb293665a7913ae13a262af3040"),
        archive = Archive("https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-segmentation-models/$NAME.tar.bz2",
            "cbc655c4bead88b20d4b229b84db6084631a1699170d3c8c5ea38bfa3e5ccf53")))
}

/** Who speaks when in a recording. The native side reads the file itself, so an hour of sound never sits in the app's memory, and frees the model when it is done. */
object SpeakerTurns {
    private const val MIN_ON = 0.2f
    private const val MIN_OFF = 0.3f

    /** Turns in time order; people talking at once give turns that overlap. [onProgress] gets the seconds heard so far. */
    suspend fun find(model: File, wav: File, onProgress: (Double) -> Unit = {}): List<SpeakerTurn> = withContext(Dispatchers.Default) {
        val here = currentCoroutineContext()
        val flat = try {
            System.loadLibrary("onnxruntime")
            System.loadLibrary("talkto_diarize")
            run(model.absolutePath, wav.absolutePath, app.talkto.model.Wav.HEADER_SIZE.toLong(), NativeSpeechEngine.performanceCores(), MIN_ON, MIN_OFF,
                Step { samples -> onProgress(samples / 16000.0); here.isActive })
        } catch (e: UnsatisfiedLinkError) {
            throw EngineException("The speaker model could not be loaded on this phone.", e)
        } catch (e: IllegalStateException) {
            ensureActive()   // a cancelled job is not a broken model
            throw EngineException("Telling the speakers apart failed: ${e.message}", e)
        }
        ensureActive()
        val f = flat ?: throw EngineException("Telling the speakers apart was stopped.")
        List(f.size / 3) { SpeakerTurn((f[it * 3] * 1000).toLong(), (f[it * 3 + 1] * 1000).toLong(), f[it * 3 + 2].toInt()) }.sortedBy { it.startMs }
    }

    /** Called from native code after every ten seconds of sound; false stops the work. */
    fun interface Step { fun step(samples: Long): Boolean }

    private external fun run(model: String, wav: String, offset: Long, threads: Int, minOn: Float, minOff: Float, progress: Step): FloatArray?
}
