package app.talkto

import android.app.Application
import android.content.ComponentCallbacks2
import app.talkto.speech.SpeechEngine
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class TalktoApp : Application() {
    override fun onCreate() { super.onCreate(); Shortcuts.publish(this) }

    @Inject lateinit var engine: SpeechEngine

    /** A loaded speech model is 1.6 GB or more: give it back as soon as the system asks for memory. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) engine.unload()
    }
}
