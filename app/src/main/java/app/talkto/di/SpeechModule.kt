package app.talkto.di

import android.content.Context
import app.talkto.cleanup.LocalCleanup
import app.talkto.cleanup.UnavailableLocalCleanup
import app.talkto.speech.FakeSpeechEngine
import app.talkto.speech.ModelStore
import app.talkto.speech.NativeSpeechEngine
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
    @Provides @Singleton fun localCleanup(): LocalCleanup = UnavailableLocalCleanup

    @Provides @Singleton fun modelStore(@ApplicationContext c: Context) = ModelStore(c)

    /** The real engine on an ARM64 phone with dot-product and FP16 (the CPU the native build needs), a demo transcript elsewhere (emulator). */
    @Provides @Singleton fun engine(@ApplicationContext c: Context, store: ModelStore): SpeechEngine =
        if (NativeSpeechEngine.supported()) NativeSpeechEngine(c, store) else FakeSpeechEngine(script = FakeSpeechEngine.DEMO_SCRIPT)
}
