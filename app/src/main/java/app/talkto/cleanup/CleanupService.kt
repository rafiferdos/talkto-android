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
    /**
     * [outputBudget] is the most output tokens to allow; null leaves it to the engine (about half the text's length plus a margin).
     * [jsonSchema], when given, asks an engine that can to constrain its answer to that JSON Schema (the top level must be an object); others ignore it.
     */
    suspend fun run(model: CleanupModel, modelFile: java.io.File, prompt: String, text: String, outputBudget: Int? = null, jsonSchema: String? = null): String?
}

/** Used until the on-device engine is built into the app. */
object UnavailableLocalCleanup : LocalCleanup {
    override val available = false
    override suspend fun run(model: CleanupModel, modelFile: java.io.File, prompt: String, text: String, outputBudget: Int?, jsonSchema: String?): String? = null
}

/**
 * The optional "AI cleanup" step after transcription and the word list: off by default; on the phone with a downloaded model, or through the user's own server.
 * Any failure returns the original text and says why, so a dictation is never lost.
 */
@Singleton
class CleanupService @Inject constructor(private val settings: SettingsRepository, private val store: ModelStore, private val local: LocalCleanup) {
    val enabled get() = settings.cleanupOn

    /** Lets the next start try the GPU again after one crashed. */
    fun retryGpu() { lite?.retryGpu() }
    val gpuBlocked: Boolean get() = lite?.gpuBlocked == true
    private val lite: LiteRtCleanup? get() = (local as? RoutingLocalCleanup)?.lite

    /** The model the user chose (while it is still being downloaded, one that is already here), or what "Auto" resolves to: the best downloaded model that fits this phone; the best fit overall when none is downloaded. */
    fun model(totalMb: Int): CleanupModel =
        CleanupModels.find(settings.cleanupModel).let { own -> own?.takeIf { store.isInstalled(CleanupPacks.idOf(it)) } ?: installedAuto(totalMb) ?: own ?: CleanupModels.pick(totalMb, settings.language) }

    private fun installedAuto(totalMb: Int): CleanupModel? =
        CleanupModels.pickInstalled(totalMb, settings.language, CleanupModels.all.map { it.id }.filter { store.isInstalled(CleanupPacks.idOf(CleanupModels.find(it)!!)) }.toSet())

    /**
     * Cleans [text]. [vocabulary] are the speaker's own names and terms (the word list's replacements) and [before] the sentence before this one;
     * the model is told both, so it can fix a word that was misheard from the meaning around it.
     */
    suspend fun clean(
        text: String, app: AppKind = AppKind.Other, voiceNote: Boolean = false, totalMb: Int = CleanupHardware.totalMb,
        vocabulary: List<String> = emptyList(), before: String? = null,
    ): CleanupResult {
        if (!settings.cleanupOn || text.isBlank()) return CleanupResult(text, null)
        val style = CleanupStyles.resolve(CleanupStyles.parse(settings.cleanupStyle), app, voiceNote, text)
        return run(CleanupStyles.prompt(style, settings.cleanupCustom, CleanupStyles.Context(vocabulary, settings.language, before)), text, totalMb)
    }

    private suspend fun run(prompt: String, text: String, totalMb: Int, outputBudget: Int? = null, raw: Boolean = false, jsonSchema: String? = null): CleanupResult =
        if (settings.cleanupSource == "server") server(prompt, text, raw) else onPhone(prompt, text, totalMb, outputBudget, raw, jsonSchema)

    /**
     * The model's reply exactly as written, for answers that are data (the task extractor's JSON): the dictation guard and tidy-up that [custom] applies would
     * damage it. Null when no model is set up or the call failed. Never throws.
     */
    suspend fun ask(prompt: String, text: String, outputBudget: Int, jsonSchema: String? = null, totalMb: Int = CleanupHardware.totalMb): String? {
        if (text.isBlank() || !aiReady) return null
        val r = runCatching { run(prompt, text, totalMb, outputBudget, raw = true, jsonSchema = jsonSchema) }.getOrNull() ?: return null
        return if (r.error == null) r.text else null
    }

    /**
     * Runs [prompt] over [text] with the chosen engine, even when automatic cleanup is switched off (the Refine sheet: quick actions, the free prompt, the user's presets).
     * A prompt without the dictation tag may rewrite freely. Never throws; on any failure the result is [text] with the reason.
     */
    suspend fun custom(prompt: String, text: String, totalMb: Int = CleanupHardware.totalMb, outputBudget: Int? = null): CleanupResult =
        if (text.isBlank() || prompt.isBlank()) CleanupResult(text, null) else run(prompt, text, totalMb, outputBudget)

    /** Whether a model is set up to write titles and clean text: a server address, or a downloaded model on a build that can run it. */
    val aiReady: Boolean get() = if (settings.cleanupSource == "server") settings.cleanupUrl.isNotBlank() else local.available && store.isInstalled(CleanupPacks.idOf(model(CleanupHardware.totalMb)))

    /** A model-written title, or null when none is set up or the reply was not a title. Never throws. */
    suspend fun aiTitle(text: String, totalMb: Int = CleanupHardware.totalMb): String? {
        if (text.isBlank() || !aiReady) return null
        val r = runCatching { run(Titles.PROMPT, text.take(1_500), totalMb) }.getOrNull() ?: return null
        return if (r.error == null) Titles.accept(r.text) else null
    }

    /** A title for [text]: the model's if one is set up and answers, else the first words. */
    suspend fun title(text: String): String = aiTitle(text) ?: Titles.heuristic(text)

    private suspend fun server(prompt: String, text: String, raw: Boolean): CleanupResult = withContext(Dispatchers.IO) {
        RemoteCleanup.clean(CleanupOptions(settings.cleanupUrl, settings.cleanupServerModel, SecretBox.open(settings.cleanupKeySealed), prompt, if (raw) 60_000 else 10_000), text, raw = raw)
    }

    private suspend fun onPhone(prompt: String, text: String, totalMb: Int, outputBudget: Int?, raw: Boolean, jsonSchema: String?): CleanupResult {
        if (!local.available) return CleanupResult(text, "AI cleanup on this phone is not available in this build yet.")
        val m = model(totalMb)
        val dir = store.packDir(CleanupPacks.idOf(m)) ?: return CleanupResult(text, "This cleanup model is not downloaded.")
        val file = java.io.File(dir, m.file)
        if (!store.isInstalled(CleanupPacks.idOf(m)) || !file.isFile) return CleanupResult(text, "This cleanup model is not downloaded.")
        // The first call also loads the model (a few seconds on the GPU, longer on the CPU), so it gets more time than a call on a warm model.
        val reply = withTimeoutOrNull(90_000) { withContext(Dispatchers.Default) { runCatching { local.run(m, file, prompt, text, outputBudget, jsonSchema) } } }
            ?: return CleanupResult(text, "AI cleanup timed out.")
        val ok = reply.getOrElse { return CleanupResult(text, "AI cleanup failed: ${it.message ?: it::class.simpleName}") } ?: return CleanupResult(text, "AI cleanup did not answer.")
        return if (raw) CleanupResult(ok, null) else Cleanup.finish(ok, text, prompt)
    }

    /** The desktop's own check sentence, so a setup can be seen to work. */
    suspend fun test(totalMb: Int = CleanupHardware.totalMb): CleanupResult {
        val sample = "um so i think we should uh meet on tuesday at three and bring the the budget numbers"
        val was = settings.cleanupOn
        settings.cleanupOn = true
        return try { clean(sample, AppKind.Other, false, totalMb) } finally { settings.cleanupOn = was }
    }
}
