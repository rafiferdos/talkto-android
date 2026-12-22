package app.talkto.meeting

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import androidx.activity.ComponentActivity
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.talkto.LaunchRequest
import app.talkto.MainActivity
import app.talkto.R
import app.talkto.model.MeetingStep
import app.talkto.ui.settings.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

/** Keeps talkto alive while it records a meeting and while it reads one. The same service goes from one to the other, so the reading needs no second permission to start. */
@AndroidEntryPoint
class MeetingService : Service() {
    @Inject lateinit var controller: MeetingController
    @Inject lateinit var work: MeetingWork
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var recording: Job? = null
    private var working: Job? = null
    private var wake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> controller.stop()
            ACTION_PAUSE -> controller.togglePause()
            ACTION_MARK -> controller.mark()
            ACTION_RECORD -> record()
            else -> if (recording == null) read()
        }
        return START_NOT_STICKY
    }

    private fun record() {
        if (recording != null) return
        try { startForeground(NOTIFICATION, recordingNote(MeetingRecording.On(0, 0)), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) }
        catch (e: Exception) { controller.failed(); if (working == null) stopSelf(); return }
        hold(DiskLimit); work.safetyNet(true)
        recording = scope.launch {
            if (!controller.begin()) { recording = null; done(); return@launch }
            var shown: Triple<Boolean, Boolean, Boolean>? = null
            controller.state.collect { s ->
                if (s is MeetingRecording.On) {
                    val now = Triple(s.paused, s.silenced, true)
                    if (now != shown) { shown = now; manager().notify(NOTIFICATION, recordingNote(s)) }
                } else if (shown != null) { recording = null; read(); throw kotlinx.coroutines.CancellationException("over") }
            }
        }
    }

    /** Works the queue. After a recording the service changes its type instead of starting anew. */
    private fun read() {
        try { startForeground(NOTIFICATION, readingNote(null), if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) }
        catch (e: Exception) { work.later(0); if (working == null) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }; return }
        if (working?.isActive == true) return
        hold(WORK_LIMIT); work.safetyNet(true)
        working = scope.launch {
            val note = launch { work.now.collect { if (recording == null) manager().notify(NOTIFICATION, readingNote(it)) } }
            val done = try { kotlinx.coroutines.withContext(Dispatchers.Default) { work.drain() } } catch (e: Exception) { false }
            note.cancel(); working = null
            if (recording == null) work.safetyNet(false)
            if (!done) work.later()
            done()
        }
    }

    private fun done() { if (recording == null && working == null) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() } }

    /** Android allows about six hours of processing a day; then it goes on as a job. */
    override fun onTimeout(startId: Int, fgsType: Int) { working?.cancel(); working = null; work.later(60); done() }

    private fun hold(ms: Long) {
        wake?.takeIf { it.isHeld }?.release()
        wake = (getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "talkto:meeting").apply { acquire(ms) }
    }
    override fun onDestroy() { wake?.takeIf { it.isHeld }?.release(); scope.cancel(); super.onDestroy() }

    private fun manager() = getSystemService(NotificationManager::class.java)
    private fun action(a: String, code: Int) = PendingIntent.getService(this, code, Intent(this, MeetingService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)

    private fun base(id: Long?) = NotificationCompat.Builder(this, channel(this)).setSmallIcon(R.drawable.ic_stat_trace).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open(this, id ?: 0))

    private fun recordingNote(s: MeetingRecording.On): Notification = base(s.id).setRequestPromotedOngoing(true)
        .setContentTitle(getString(R.string.meeting_recording)).setContentText(getString(if (s.silenced) R.string.meeting_silenced else if (s.paused) R.string.live_paused else R.string.meeting_recording_text))
        .apply { if (s.paused) setShowWhen(false).setShortCriticalText(getString(R.string.live_paused)) else setWhen(System.currentTimeMillis() - s.seconds * 1000L).setUsesChronometer(true).setShowWhen(true) }
        .addAction(0, getString(R.string.meeting_mark), action(ACTION_MARK, 11)).addAction(0, getString(if (s.paused) R.string.live_resume else R.string.live_pause), action(ACTION_PAUSE, 12)).addAction(0, getString(R.string.voice_stop), action(ACTION_STOP, 13)).build()

    private fun readingNote(n: MeetingWork.Now?): Notification = base(n?.id).setContentTitle(getString(R.string.meeting_working)).setShowWhen(false)
        .setContentText(n?.let { getString(stepText(it.step)) }).setProgress(100, ((n?.progress ?: 0f) * 100).toInt(), n == null || n.progress <= 0f).build()

    companion object {
        const val ACTION_RECORD = "app.talkto.MEETING_RECORD"; const val ACTION_WORK = "app.talkto.MEETING_WORK"
        const val ACTION_STOP = "app.talkto.MEETING_STOP"; const val ACTION_PAUSE = "app.talkto.MEETING_PAUSE"; const val ACTION_MARK = "app.talkto.MEETING_MARK"
        private const val NOTIFICATION = 4
        private const val DiskLimit = 5 * 60 * 60_000L
        private const val WORK_LIMIT = 6 * 60 * 60_000L

        fun channel(c: Context): String = "meeting".also { c.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(it, c.getString(R.string.meeting_channel), NotificationManager.IMPORTANCE_LOW)) }
        /** Opens a meeting's page, or the list for 0. */
        fun open(c: Context, id: Long): PendingIntent = PendingIntent.getActivity(c, 400 + (id % 1000).toInt(), Intent(c, MainActivity::class.java).setAction(LaunchRequest.ACTION_MEETING).putExtra(LaunchRequest.EXTRA_MEETING_ID, id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun stepText(s: MeetingStep) = when (s) { MeetingStep.Speakers -> R.string.meeting_step_speakers; MeetingStep.Words -> R.string.meeting_step_words; MeetingStep.Better -> R.string.meeting_step_better; else -> R.string.meeting_step_summary }
    }
}

/** For an instant the visible window that lets the microphone service start (see VoiceTrampolineActivity). It draws nothing. */
@AndroidEntryPoint
class MeetingStartActivity : ComponentActivity() {
    @Inject lateinit var controller: MeetingController
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var watch: MeetingWatch

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        watch.clear()   // a button does not take its notification away
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
            controller.requestStart(MeetingController.Plan(intent.getStringExtra(ORIGIN) ?: "room", intent.getStringExtra(APP), intent.getStringExtra(TITLE).orEmpty(), intent.getStringExtra(LANGUAGE) ?: settings.meetingLanguage))
        else startActivity(Intent(this, MainActivity::class.java).setAction(LaunchRequest.ACTION_MEETING).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))   // the Notetaker page asks for the microphone
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }

    companion object {
        const val ORIGIN = "origin"; const val APP = "app"; const val TITLE = "title"; const val LANGUAGE = "language"
        fun intent(c: Context, p: MeetingController.Plan) = Intent(c, MeetingStartActivity::class.java).putExtra(ORIGIN, p.origin).putExtra(APP, p.app).putExtra(TITLE, p.title).putExtra(LANGUAGE, p.language).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_NO_USER_ACTION)   // else a video call would think its user left and shrink
    }
}
