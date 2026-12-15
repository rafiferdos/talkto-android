package app.talkto.cleanup

import app.talkto.model.AppKind
import app.talkto.model.Cleanup
import app.talkto.model.CleanupHardware
import app.talkto.model.CleanupModel
import app.talkto.model.CleanupModels
import app.talkto.model.CleanupOptions
import app.talkto.model.CleanupResult
import app.talkto.model.CleanupStyles
import app.talkto.model.RemoteCleanup
import app.talkto.model.Titles
import app.talkto.speech.CleanupPacks
import app.talkto.speech.ModelStore
import app.talkto.ui.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/** Runs a cleanup model over text on the phone (llama.cpp). Returns the model's raw reply, or null when it cannot. */
interface LocalCleanup {
    val available: Boolean
    suspend fun run(model: CleanupModel, modelFile: java.io.File, prompt: String, text: String): String?
}

/** Used until the on-device engine is built into the app. */
object UnavailableLocalCleanup : LocalCleanup {
    override val available = false
    override suspend fun run(model: CleanupModel, modelFile: java.io.File, prompt: String, text: String): String? = null
}

/**
 * The optional "AI cleanup" step after transcription and the word list: off by default; on the phone with a downloaded model, or through the user's own server.
 * Any failure returns the original text and says why, so a dictation is never lost.
 */
@Singleton
class CleanupService @Inject constructor(private val settings: SettingsRepository, private val store: ModelStore, private val local: LocalCleanup) {
    val enabled get() = settings.cleanupOn

    /** The model "Auto" resolves to on this phone, or the one the user chose. */
    fun model(totalMb: Int): CleanupModel =
        CleanupModels.find(settings.cleanupModel) ?: CleanupModels.pick(totalMb, settings.language)

    suspend fun clean(text: String, app: AppKind = AppKind.Other, voiceNote: Boolean = false, totalMb: Int = CleanupHardware.totalMb): CleanupResult {
        if (!settings.cleanupOn || text.isBlank()) return CleanupResult(text, null)
        val style = CleanupStyles.resolve(CleanupStyles.parse(settings.cleanupStyle), app, voiceNote, text)
        return run(CleanupStyles.prompt(style, settings.cleanupCustom), text, totalMb)
    }

    private suspend fun run(prompt: String, text: String, totalMb: Int): CleanupResult =
        if (settings.cleanupSource == "server") server(prompt, text) else onPhone(prompt, text, totalMb)

    /** The Refine button: clean [text] in [style] with the chosen engine, even when automatic cleanup is switched off. */
    suspend fun refine(text: String, style: app.talkto.model.CleanupStyle, totalMb: Int = CleanupHardware.totalMb): CleanupResult {
        if (text.isBlank()) return CleanupResult(text, null)
        val resolved = if (style == app.talkto.model.CleanupStyle.Smart) app.talkto.model.CleanupStyle.Polish else style
        return run(CleanupStyles.prompt(resolved, settings.cleanupCustom), text, totalMb)
    }

    /** Whether a model is set up to write titles and clean text: a server address, or a downloaded model on a build that can run it. */
    val aiReady: Boolean get() = if (settings.cleanupSource == "server") settings.cleanupUrl.isNotBlank() else local.available

    /** A model-written title, or null when none is set up or the reply was not a title. Never throws. */
    suspend fun aiTitle(text: String, totalMb: Int = CleanupHardware.totalMb): String? {
        if (text.isBlank() || !aiReady) return null
        val r = runCatching { run(Titles.PROMPT, text.take(1_500), totalMb) }.getOrNull() ?: return null
        return if (r.error == null) Titles.accept(r.text) else null
    }

    /** A title for [text]: the model's if one is set up and answers, else the first words. */
    suspend fun title(text: String): String = aiTitle(text) ?: Titles.heuristic(text)

    private suspend fun server(prompt: String, text: String): CleanupResult = withContext(Dispatchers.IO) {
        RemoteCleanup.clean(CleanupOptions(settings.cleanupUrl, settings.cleanupServerModel, SecretBox.open(settings.cleanupKeySealed), prompt, 10_000), text)
    }

    private suspend fun onPhone(prompt: String, text: String, totalMb: Int): CleanupResult {
        if (!local.available) return CleanupResult(text, "AI cleanup on this phone is not available in this build yet.")
        val m = model(totalMb)
        val dir = store.packDir(CleanupPacks.idOf(m)) ?: return CleanupResult(text, "This cleanup model is not downloaded.")
        val file = java.io.File(dir, m.file)
        if (!store.isInstalled(CleanupPacks.idOf(m)) || !file.isFile) return CleanupResult(text, "This cleanup model is not downloaded.")
        val reply = withTimeoutOrNull(30_000) { withContext(Dispatchers.Default) { local.run(m, file, prompt, text) } }
            ?: return CleanupResult(text, "AI cleanup timed out.")
        return Cleanup.finish(reply, text, prompt)
    }

    /** The desktop's own check sentence, so a setup can be seen to work. */
    suspend fun test(totalMb: Int = CleanupHardware.totalMb): CleanupResult {
        val sample = "um so i think we should uh meet on tuesday at three and bring the the budget numbers"
        val was = settings.cleanupOn
        settings.cleanupOn = true
        return try { clean(sample, AppKind.Other, false, totalMb) } finally { settings.cleanupOn = was }
    }
}
