package app.talkto.rn

import app.talkto.refine.Refiner
import app.talkto.voice.Origin
import app.talkto.voice.VoiceController
import app.talkto.voice.VoiceState
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import expo.modules.kotlin.functions.Coroutine
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** The one [VoiceController] for React Native: what it is doing, the words so far, and how loud it is. No sound ever crosses. */
class VoiceModule : Module() {
    @EntryPoint @InstallIn(SingletonComponent::class)
    interface Deps { fun voice(): VoiceController; fun refiner(): Refiner }

    private val deps by lazy { EntryPointAccessors.fromApplication(checkNotNull(appContext.reactContext).applicationContext, Deps::class.java) }
    private val voice get() = deps.voice()
    private var scope: CoroutineScope? = null

    override fun definition() = ModuleDefinition {
        Name("TalktoVoice")
        Events("state", "live", "level")
        OnStartObserving {
            scope?.cancel()
            val s = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scope = it }
            s.launch { voice.state.collect { sendEvent("state", map(it)) } }
            s.launch { voice.live.collect { l -> sendEvent("live", mapOf("text" to l.noteText(), "partial" to l.partial, "sentences" to l.segments.size, "tone" to l.segments.lastOrNull()?.tone)) } }
            // the loudness, 30 times a second and only while it listens
            s.launch { voice.state.collectLatest { v -> if (v is VoiceState.Recording && !v.paused) while (true) { sendEvent("level", mapOf("v" to voice.micLevel())); delay(33) } else sendEvent("level", mapOf("v" to 0f)) } }
        }
        OnStopObserving { scope?.cancel(); scope = null }
        OnDestroy { scope?.cancel() }

        /** What the last "state" event said: a page that starts listening late asks once. */
        Function("current") { map(voice.state.value) }
        Function("start") { appendTo: Long? -> voice.requestStart(appendTo) }
        Function("stop") { voice.stop() }
        Function("pause") { voice.pause() }
        Function("resume") { voice.resume() }
        Function("discard") { voice.discard() }
        Function("acknowledge") { voice.acknowledge() }
        Function("warm") { voice.warm() }
        Function("models") { deps.refiner().modelsForLanguage().map { mapOf("id" to it.id, "name" to it.name) } }
        AsyncFunction("retry") Coroutine { audio: String, model: String, noteId: Long?, dictationId: Long -> voice.retryWith(audio, model, noteId, dictationId); Unit }
        Function("orbShader") { id: String -> app.talkto.design.orbSource(id) }
    }

    private fun map(s: VoiceState): Map<String, Any?> = when (s) {
        is VoiceState.Recording -> mapOf("kind" to "recording", "seconds" to s.seconds, "paused" to s.paused, "forTasks" to (voice.originFlow.value == Origin.Tasks))
        VoiceState.Transcribing -> mapOf("kind" to "transcribing", "forTasks" to (voice.originFlow.value == Origin.Tasks))
        is VoiceState.Done -> mapOf("kind" to "done", "noteId" to s.noteId, "dictationId" to s.dictationId, "tone" to s.tone, "appended" to s.appended, "forTasks" to (s.origin == Origin.Tasks))
        is VoiceState.Failed -> mapOf("kind" to "failed", "why" to s.kind.name, "audio" to s.audioPath, "noteId" to s.noteId, "dictationId" to s.dictationId)
        VoiceState.NoModel -> mapOf("kind" to "noModel")
        VoiceState.Idle -> mapOf("kind" to "idle")
    }
}
