package app.talkto.bubble

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import app.talkto.LaunchRequest
import app.talkto.MainActivity
import app.talkto.voice.VoiceController
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * The bubble's fallback when its service has no microphone type (Android restarted it in the background): for an instant this
 * transparent activity is the visible window, which is what lets the microphone service start. It draws nothing and finishes at once.
 * Without the microphone permission it hands over to the real app, which asks for it.
 */
@AndroidEntryPoint
class VoiceTrampolineActivity : ComponentActivity() {
    @Inject lateinit var controller: VoiceController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            controller.requestStart(origin = if (intent.getBooleanExtra(EXTRA_LIVE, false)) app.talkto.voice.Origin.LiveType else if (intent.getBooleanExtra(EXTRA_NOTE, false)) app.talkto.voice.Origin.BubbleNote else app.talkto.voice.Origin.Bubble)
            BubbleService.start(this)   // promotes the bubble service again, so the next tap needs no detour
        } else {
            startActivity(Intent(this, MainActivity::class.java).setAction(LaunchRequest.ACTION_START_VOICE).putExtra(LaunchRequest.EXTRA_TOKEN, LaunchRequest.token(this)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }

    companion object { const val EXTRA_NOTE = "as_note"
        const val EXTRA_LIVE = "live_type" }
}
