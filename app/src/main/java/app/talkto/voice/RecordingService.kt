package app.talkto.voice

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import app.talkto.MainActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Keeps the process in the foreground while recording and transcribing, so a voice note survives the screen turning off. */
@AndroidEntryPoint
class RecordingService : Service() {
    @Inject lateinit var controller: VoiceController
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watch: Job? = null
    private var wake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { controller.stop(); return START_NOT_STICKY }
        // Android refuses a microphone service that starts while the app is in the background: say so instead of crashing.
        try { startForeground(NOTIFICATION_ID, notification(LiveRecording.Phase.Running, 0), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) }
        catch (e: Exception) { controller.failMicrophone(); stopSelf(); return START_NOT_STICKY }
        wake = (getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "talkto:recording").apply { acquire(11 * 60_000L) }
        controller.beginRecording()
        watch?.cancel()
        watch = scope.launch {
            var shown: LiveRecording.Phase? = LiveRecording.Phase.Running
            controller.state.collect { s ->
                val phase = LiveRecording.phase(s)
                if (s is VoiceState.Done || s is VoiceState.Failed || s is VoiceState.Idle) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
                else if (phase != null && phase != shown) {
                    shown = phase
                    getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(phase, (s as? VoiceState.Recording)?.seconds ?: 0))
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun notification(phase: LiveRecording.Phase, seconds: Int): Notification {
        val stop = PendingIntent.getService(this, 1, Intent(this, RecordingService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java).setAction(app.talkto.LaunchRequest.ACTION_SHOW_LIVE), PendingIntent.FLAG_IMMUTABLE)
        return LiveRecording.build(this, phase, seconds, stop, open)
    }

    override fun onDestroy() { wake?.takeIf { it.isHeld }?.release(); scope.cancel(); super.onDestroy() }

    companion object {
        const val ACTION_STOP = "app.talkto.STOP_RECORDING"
        private const val NOTIFICATION_ID = 1
    }
}
