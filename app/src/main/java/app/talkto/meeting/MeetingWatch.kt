package app.talkto.meeting

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.CalendarContract
import android.provider.Settings
import androidx.core.app.NotificationCompat
import app.talkto.R
import app.talkto.bubble.KeyboardWatch
import app.talkto.model.CalendarMeeting
import app.talkto.model.MeetingDetector
import app.talkto.ui.settings.SettingsRepository
import app.talkto.voice.VoiceController
import app.talkto.voice.VoiceState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** A meeting talkto noticed. [pkg] and [app] are known only while the accessibility service is on; [title] is a calendar entry's. */
data class FoundMeeting(val origin: String, val pkg: String? = null, val app: String? = null, val title: String = "")

/**
 * Notices calls and calendar meetings while the floating orb or the accessibility service keeps talkto alive. It hears nothing: Android tells every app
 * when the phone goes into call mode and which kind of microphone use is going on. It only ever offers; recording needs a tap.
 */
@Singleton
class MeetingWatch @Inject constructor(@ApplicationContext private val context: Context, private val settings: SettingsRepository, private val controller: MeetingController, private val voice: VoiceController) {
    val found = MutableStateFlow<FoundMeeting?>(null)
    /** The call being recorded has ended: time to offer Stop. */
    val callOver = MutableStateFlow(false)
    /** True while the orb is on screen to show the offer; else a notification does. */
    @Volatile var orbShows = false
        set(v) { field = v; if (v) context.getSystemService(NotificationManager::class.java).cancel(FOUND) }   // the orb asks now, once is enough

    private val audio = context.getSystemService(AudioManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val detector = MeetingDetector { settings.meetingPhoneCalls }
    private val users = HashSet<Any>()
    private var callMic = false
    private var ticking: Job? = null
    private var calendar: Job? = null
    private var asked = HashSet<Long>()
    private val modes: Any? = if (Build.VERSION.SDK_INT >= 31) AudioManager.OnModeChangedListener { update() } else null
    private val mics = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) { callMic = configs.any { it.clientAudioSource == MediaRecorder.AudioSource.VOICE_COMMUNICATION }; update() }
    }

    /** [who] keeps the process alive from now on; watching goes on until every one of them called [stop]. */
    fun start(who: Any) {
        if (!users.add(who) || users.size > 1) return
        audio.registerAudioRecordingCallback(mics, Handler(Looper.getMainLooper()))
        if (Build.VERSION.SDK_INT >= 31) audio.addOnModeChangedListener(context.mainExecutor, modes as AudioManager.OnModeChangedListener)
        calendar = scope.launch { while (true) { if (settings.meetingDetect && settings.meetingCalendar) lookAtCalendar(); delay(30_000) } }   // shortcut: a sleeping phone looks when it wakes; use an alarm if prompts come late
        update()
    }
    fun stop(who: Any) {
        if (!users.remove(who) || users.isNotEmpty()) return
        audio.unregisterAudioRecordingCallback(mics)
        if (Build.VERSION.SDK_INT >= 31) audio.removeOnModeChangedListener(modes as AudioManager.OnModeChangedListener)
        ticking?.cancel(); calendar?.cancel(); later?.cancel(); clear()
    }

    private fun mode() = when (audio.mode) { AudioManager.MODE_IN_COMMUNICATION -> MeetingDetector.Mode.AppCall; AudioManager.MODE_IN_CALL -> MeetingDetector.Mode.PhoneCall; AudioManager.MODE_RINGTONE, AudioManager.MODE_CALL_SCREENING -> MeetingDetector.Mode.Ringing; else -> MeetingDetector.Mode.Normal }

    private fun update() {
        when (detector.update(SystemClock.elapsedRealtime(), mode(), callMic)) {
            MeetingDetector.Event.Found -> onCall()
            MeetingDetector.Event.Over -> {
                if (found.value?.origin == "call") clear()
                if ((controller.state.value as? MeetingRecording.On)?.origin == "call") callOver.value = true
            }
            null -> Unit
        }
        // a change is told once, but both "really a call" and "really over" need a few seconds to be sure
        if (detector.inCall && ticking?.isActive != true) ticking = scope.launch { while (detector.inCall) { delay(1_000); update() } }
    }

    private fun onCall() {
        val pkg = callApp()
        if (!settings.meetingDetect || pkg in settings.meetingBlocked) return
        offer(FoundMeeting("call", pkg, pkg?.let(::label)))
    }

    private var later: Job? = null
    internal fun offer(f: FoundMeeting) {
        if (controller.state.value is MeetingRecording.On) return
        later?.cancel()
        if (voice.state.value.let { it is VoiceState.Recording || it is VoiceState.Transcribing }) {   // a dictation is in the way: ask when it is over, if the call still goes on
            later = scope.launch { voice.state.first { it !is VoiceState.Recording && it !is VoiceState.Transcribing }; if (f.origin != "call" || detector.inCall) offer(f) }
            return
        }
        found.value = f
        if (!orbShows) notify(f)
    }

    fun clear() { found.value = null; context.getSystemService(NotificationManager::class.java).cancel(FOUND) }
    fun never(pkg: String) { settings.meetingBlocked = settings.meetingBlocked + pkg; clear() }

    /** The app in front when a call begins, if it is one that may use the microphone. */
    private fun callApp(): String? = KeyboardWatch.frontApp()?.takeIf { it != context.packageName && it != "com.android.systemui" && context.packageManager.checkPermission(Manifest.permission.RECORD_AUDIO, it) == PackageManager.PERMISSION_GRANTED }
    private fun label(pkg: String) = runCatching { context.packageManager.let { it.getApplicationLabel(it.getApplicationInfo(pkg, 0)).toString() } }.getOrNull()

    private fun lookAtCalendar() {
        if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return
        val now = System.currentTimeMillis()
        val e = meetings(now - 600_000, now + 120_000).firstOrNull { it.isMeeting() && it.isStarting(now) && it.id !in asked } ?: return
        asked += e.id
        if (found.value == null) offer(FoundMeeting("calendar", title = e.title))
    }

    /** Read only; a calendar that is missing or refuses has no meetings. */
    private fun meetings(from: Long, to: Long): List<CalendarMeeting> = runCatching {
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, from); ContentUris.appendId(it, to) }.build()
        val i = CalendarContract.Instances.EVENT_ID
        context.contentResolver.query(uri, arrayOf(i, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION, CalendarContract.Instances.DESCRIPTION), null, null, CalendarContract.Instances.BEGIN)?.use { c ->
            buildList { while (c.moveToNext() && size < 30) add(CalendarMeeting(c.getLong(0), c.getString(1).orEmpty(), c.getLong(2), c.getLong(3), c.getInt(4) == 1, guests(c.getLong(0)), c.getString(5).orEmpty() + " " + c.getString(6).orEmpty())) }
        }.orEmpty()
    }.getOrDefault(emptyList())
    private fun guests(event: Long): Int = context.contentResolver.query(CalendarContract.Attendees.CONTENT_URI, arrayOf(CalendarContract.Attendees._ID), "${CalendarContract.Attendees.EVENT_ID} = ?", arrayOf("$event"), null)?.use { (it.count - 1).coerceAtLeast(0) } ?: 0

    private fun notify(f: FoundMeeting) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("meeting-found", context.getString(R.string.meeting_found_channel), NotificationManager.IMPORTANCE_HIGH))
        val record = PendingIntent.getActivity(context, 420, MeetingStartActivity.intent(context, plan(f, settings.meetingLanguage)), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(FOUND, NotificationCompat.Builder(context, "meeting-found").setSmallIcon(R.drawable.ic_stat_trace).setContentTitle(context.getString(R.string.meeting_found)).setContentText(f.title.ifBlank { f.app ?: context.getString(R.string.meeting_found_text) })
            .setCategory(NotificationCompat.CATEGORY_CALL).setAutoCancel(true).setTimeoutAfter(120_000).setContentIntent(MeetingService.open(context, 0)).addAction(0, context.getString(R.string.meeting_ask_record), record).build())
    }

    fun plan(f: FoundMeeting?, language: String) = MeetingController.Plan(f?.origin ?: "room", f?.app, f?.title.orEmpty(), language)

    /** With earphones in, only the user's own voice reaches the microphone. */
    fun earphones(): Boolean = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in EARPHONES }
    /** Whether Android lets talkto hear anything while another app is in a call. */
    fun hearsCalls(): Boolean = KeyboardWatch.isEnabled(context)

    companion object {
        private const val FOUND = 6
        private val EARPHONES = setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET)
    }
}
