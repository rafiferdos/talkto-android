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
    @Provides @Singleton fun localCleanup(@ApplicationContext c: Context, settings: app.talkto.ui.settings.SettingsRepository): LocalCleanup =
        app.talkto.cleanup.RoutingLocalCleanup(
            app.talkto.cleanup.LiteRtCleanup(c) { settings.cleanupGpu },
            app.talkto.cleanup.LlamaCleanup(c) { NativeSpeechEngine.performanceCores() },
        )

    @Provides @Singleton fun modelStore(@ApplicationContext c: Context) = ModelStore(c)

    @Provides @Singleton fun measuring(@ApplicationContext c: Context, store: ModelStore, engine: SpeechEngine) = app.talkto.speech.ModelMeasuring(c, store, engine)

    /**
     * Kitten runs natively on an ARM64 phone with dot-product and FP16 (the CPU its build needs) and is a demo transcript elsewhere (emulator);
     * every other model runs on sherpa-onnx, which runs on the emulator as well. [RoutingSpeechEngine] picks by the model.
     */
    @Provides @Singleton fun engine(@ApplicationContext c: Context, store: ModelStore): SpeechEngine = RoutingSpeechEngine(
        kitten = if (NativeSpeechEngine.supported()) NativeSpeechEngine(c, store) else FakeSpeechEngine(script = FakeSpeechEngine.DEMO_SCRIPT),
        sherpa = SherpaSpeechEngine(c, store),
    )
}
