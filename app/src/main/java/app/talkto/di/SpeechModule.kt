package app.talkto.di

import android.content.Context
import app.talkto.cleanup.LocalCleanup
import app.talkto.speech.FakeSpeechEngine
import app.talkto.speech.ModelStore
import app.talkto.speech.NativeSpeechEngine
import app.talkto.speech.RoutingSpeechEngine
import app.talkto.speech.SherpaSpeechEngine
import app.talkto.speech.SpeechEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SpeechModule {
    /** What the emulator's pretend engine says. A test puts its own sentence here; a phone never reads it. */
    val demoScript = FakeSpeechEngine.DEMO_SCRIPT.toMutableList()

    @Provides @Singleton fun localCleanup(@ApplicationContext c: Context, settings: app.talkto.ui.settings.SettingsRepository): LocalCleanup =
        app.talkto.cleanup.RoutingLocalCleanup(
            app.talkto.cleanup.LiteRtCleanup(c) { settings.cleanupGpu },
            app.talkto.cleanup.LlamaCleanup(c) { NativeSpeechEngine.performanceCores() },
        )

    @Provides @Singleton fun modelStore(@ApplicationContext c: Context) = ModelStore(c)

    @Provides @Singleton fun sounds(@ApplicationContext c: Context) = app.talkto.speech.SoundTagger(c)

    @Provides @Singleton fun measuring(@ApplicationContext c: Context, store: ModelStore, engine: SpeechEngine) = app.talkto.speech.ModelMeasuring(c, store, engine)

    /**
     * Kitten runs natively on an ARM64 phone with dot-product and FP16 (the CPU its build needs), says so on an older phone, and is a demo transcript on the emulator;
     * every other model runs on sherpa-onnx, which runs on the emulator as well. [RoutingSpeechEngine] picks by the model.
     */
    @Provides @Singleton fun engine(@ApplicationContext c: Context, store: ModelStore): SpeechEngine = RoutingSpeechEngine(
        kitten = when {
            NativeSpeechEngine.supported() -> NativeSpeechEngine(c, store)
            "arm64-v8a" == android.os.Build.SUPPORTED_ABIS.firstOrNull() -> UnsupportedKitten   // a real phone must never show pretend words
            else -> FakeSpeechEngine(script = demoScript)
        },
        sherpa = SherpaSpeechEngine(c, store),
    )
}

/** An older ARM phone: Kitten's build needs dot-product and FP16. The other models run there. */
private object UnsupportedKitten : SpeechEngine {
    override suspend fun transcribe(pcm: FloatArray, modelId: String, language: String?, partial: Boolean): app.talkto.model.TranscriptionResult =
        throw app.talkto.model.EngineException("This phone's processor can't run Kitten models. Choose another model on the Models page.")
    override fun unload() = Unit
}
