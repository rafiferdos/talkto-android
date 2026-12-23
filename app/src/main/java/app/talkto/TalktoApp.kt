package app.talkto

import android.app.Application
import kotlinx.coroutines.launch
import android.content.ComponentCallbacks2
import app.talkto.speech.SpeechEngine
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class TalktoApp : Application() {
    override fun onCreate() {
        super.onCreate(); Shortcuts.publish(this)
        downloads.keepAlive = { app.talkto.ui.models.DownloadKeeper.start(this) }
        // The model module cannot ask Android for the phone's memory; cleanup and the Auto picks read it from here.
        val mem = android.app.ActivityManager.MemoryInfo().also { (getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(it) }
        app.talkto.model.CleanupHardware.totalMb = (mem.totalMem / 1_048_576L).toInt()
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch { meetings.resume() }   // a meeting whose recording or reading was cut off goes on
    }

    @Inject lateinit var engine: SpeechEngine
    @Inject lateinit var downloads: app.talkto.ui.models.ModelDownloads
    @Inject lateinit var meetings: app.talkto.meeting.MeetingWork

    /** A loaded speech model is 1.6 GB or more: give it back as soon as the system asks for memory. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) engine.unload()
    }
}
