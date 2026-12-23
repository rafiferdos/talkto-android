package app.talkto.ime

import android.view.inputmethod.EditorInfo
import app.talkto.data.DictationRepository
import app.talkto.model.AudioLevel
import app.talkto.model.DictationRecord
import app.talkto.model.FileStore
import app.talkto.model.Gain
import app.talkto.model.UnsupportedLanguageException
import app.talkto.model.Wav
import app.talkto.model.WordList
import app.talkto.speech.SpeechEngine
import app.talkto.voice.Failure
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant

/**
 * What the keyboard does with one recording: hear it with the model chosen when recording began, apply the word list, optionally tidy it,
 * and keep it in the history with its audio (never for password or no-history fields). The service only types the answer.
 * [tidy] returns the cleaned text, or null when cleanup is off or failed (the words are then typed as they were said).
 */
class KeyboardDictation(
    private val engine: SpeechEngine,
    private val dictations: DictationRepository,
    private val files: FileStore,
    private val tidy: suspend (spoken: String, target: String?, vocabulary: List<String>) -> String? = { _, _, _ -> null },
) {
    sealed interface Result {
        /** [enrich] carries the tone marks; [tidied] says the words were rewritten, so the marks no longer line up. */
        data class Typed(val text: String, val enrich: String, val tidied: Boolean) : Result
        data class Failed(val kind: Failure) : Result
    }

    suspend fun run(pcm: ByteArray, model: String, language: String, hidden: Boolean, target: String?): Result {
        val ms = Wav.durationMs(pcm.size)
        if (ms < 300) return Result.Failed(Failure.TooShort)
        if (AudioLevel.peak(pcm) < Gain.NOISE_PEAK) return Result.Failed(Failure.Silent)
        if (model.isEmpty() && !engine.isDemo(model)) return Result.Failed(Failure.Language)   // the emulator's pretend voice needs no model
        // The recording is kept before the engine hears it, so a failure loses nothing.
        val audio = if (hidden) null else runCatching { files.dictationAudioPath().also { files.file(it).writeBytes(Wav.toWavBytes(pcm)) } }.getOrNull()
        val t0 = System.currentTimeMillis()
        val res = try {
            engine.transcribe(Gain.apply(FloatArray(pcm.size / 2).also { a -> val b = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN); for (i in a.indices) a[i] = b.getShort(i * 2) / 32768f }), model, language)
        } catch (e: Exception) {
            if (!hidden) runCatching { dictations.insert(DictationRecord(0, Instant.now(), ms.toLong(), "", "", emptyList(), model, audio, 0, "failed", e.message ?: "The speech model failed.", null, "keyboard")) }
            return Result.Failed(if (e is UnsupportedLanguageException) Failure.Language else Failure.Engine)
        }
        val words = dictations.words()
        val spoken = WordList.apply(res.text, words).trim()
        if (spoken.isEmpty()) return Result.Failed(Failure.Empty)
        val cleaned = if (hidden) null else tidy(spoken, target, words.map { it.replace })
        val out = cleaned ?: spoken
        val enrich = WordList.apply(res.enrichText, words)
        if (!hidden) dictations.insert(DictationRecord(0, Instant.now(), ms.toLong(), res.text, out, res.tags, model, audio, System.currentTimeMillis() - t0, "ok", null, res.enrichText, "keyboard"))
        return Result.Typed(out, enrich, cleaned != null)
    }
}

/** What the enter key does in a field with these [imeOptions], or null for a new line. A chat's field has a Send action and the flag that says enter is not it. */
internal fun enterAction(imeOptions: Int): Int? = (imeOptions and EditorInfo.IME_MASK_ACTION).takeIf {
    imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0 && it != EditorInfo.IME_ACTION_NONE && it != EditorInfo.IME_ACTION_UNSPECIFIED
}
