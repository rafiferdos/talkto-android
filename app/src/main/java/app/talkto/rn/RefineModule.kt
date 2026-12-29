package app.talkto.rn

import app.talkto.model.CleanupResult
import app.talkto.model.ModelInfo
import app.talkto.model.RefineAction
import app.talkto.model.RefineStyle
import app.talkto.model.RefineStyles
import app.talkto.model.WordDiff
import app.talkto.refine.Refiner
import app.talkto.tasks.TaskCapture
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import expo.modules.kotlin.functions.Coroutine
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The Refine sheet and "hear this again" for React Native. Nothing is saved here: the page applies what the person accepts, through the editor. */
class RefineModule : Module() {
    @EntryPoint @InstallIn(SingletonComponent::class)
    interface Deps { fun refiner(): Refiner; fun taskCapture(): TaskCapture }

    /** Tests set their own refiner (a pretend model and microphone). */
    companion object { @Volatile var forTests: Refiner? = null }

    private val deps get() = EntryPointAccessors.fromApplication(checkNotNull(appContext.reactContext).applicationContext, Deps::class.java)
    private val refiner get() = forTests ?: deps.refiner()

    private fun result(before: String, r: CleanupResult) = mapOf("text" to r.text, "error" to r.error, "parts" to WordDiff.diff(before, r.text).map { mapOf("text" to it.text, "kind" to it.kind.name) })
    private fun styles(list: List<RefineStyle> = refiner.styles) = list.map { mapOf("id" to it.id, "name" to it.name, "emoji" to it.emoji, "prompt" to it.prompt) }
    private fun model(m: ModelInfo, language: String) = mapOf("id" to m.id, "name" to m.name, "tones" to m.tones, "mb" to m.downloadMb.toInt(), "hears" to m.hears(language))

    override fun definition() = ModuleDefinition {
        Name("TalktoRefine")
        Function("ready") { refiner.cleanup.aiReady }
        AsyncFunction("run") Coroutine { action: String, text: String -> withContext(Dispatchers.Default) { result(text, refiner.run(RefineAction.valueOf(action), text)) } }
        AsyncFunction("custom") Coroutine { instruction: String, text: String -> withContext(Dispatchers.Default) { result(text, refiner.custom(instruction, text)) } }
        AsyncFunction("title") Coroutine { text: String -> withContext(Dispatchers.Default) { refiner.title(text) } }
        /** False when it is already listening or the microphone cannot open. */
        AsyncFunction("listen") { refiner.startDictation() }
        AsyncFunction("heard") Coroutine { -> withContext(Dispatchers.Default) { refiner.finishDictation().fold({ mapOf("text" to it, "error" to null) }, { mapOf("text" to "", "error" to it.message.orEmpty()) }) } }
        AsyncFunction("cancelListening") { refiner.cancelDictation() }
        Function("styles") { styles() }
        /** Adds the style, or replaces the one with its id. Without a name or an instruction nothing changes. */
        Function("saveStyle") { id: String?, name: String, emoji: String, prompt: String ->
            RefineStyles.make(id ?: RefineStyles.newId(), name, emoji, prompt)?.let { refiner.styles = RefineStyles.upsert(refiner.styles, it) }
            styles()
        }
        Function("deleteStyle") { id: String -> refiner.styles = RefineStyles.delete(refiner.styles, id); styles() }
        Function("moveStyle") { id: String, by: Int -> val i = refiner.styles.indexOfFirst { it.id == id }; if (i >= 0) refiner.styles = RefineStyles.move(refiner.styles, i, i + by); styles() }
        AsyncFunction("models") { language: String? -> val l = language ?: refiner.language; mapOf("language" to l, "models" to refiner.models().map { model(it, l) }) }
        AsyncFunction("hearAgain") Coroutine { audio: String, model: String, language: String? ->
            withContext(Dispatchers.Default) {
                refiner.hearAgain(audio, model, language).fold({ mapOf("text" to it.text, "enrich" to it.enrich, "error" to null) }, { mapOf("text" to "", "enrich" to "", "error" to it.message.orEmpty()) })
            }
        }
        /** True when tasks came out of the words and were saved. */
        AsyncFunction("makeTasks") Coroutine { text: String -> withContext(Dispatchers.Default) { deps.taskCapture().add(text, plain = false, edits = false) is TaskCapture.Status.Added } }
        OnActivityEntersBackground { if (forTests == null) refiner.cancelDictation() }
    }
}
