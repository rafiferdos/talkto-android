package app.talkto.meeting

import android.app.ActivityManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.BatteryManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import app.talkto.data.MeetingRepository
import app.talkto.model.FileStore
import app.talkto.model.Meeting
import app.talkto.model.MeetingGate
import app.talkto.model.MeetingStatus
import app.talkto.model.MeetingStep
import app.talkto.model.MeetingWait
import app.talkto.model.MeetingWhen
import app.talkto.ui.settings.SettingsRepository
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Decides when meetings are worked on, one at a time. Right after a recording the service that recorded goes on with it in the foreground; what may wait
 * (the better summary, or everything when the user wants that) is done by a job when the phone has room, and asks again before every piece.
 */
@Singleton
class MeetingWork @Inject constructor(
    @ApplicationContext private val context: Context, private val repo: MeetingRepository, private val files: FileStore, private val settings: SettingsRepository,
    private val processor: MeetingProcessor, private val controller: Lazy<MeetingController>, private val voice: Lazy<app.talkto.voice.VoiceController>,
) {
    /** [id] is being worked on now. */
    data class Now(val id: Long, val step: MeetingStep, val progress: Float)

    private val _now = MutableStateFlow<Now?>(null)
    val now: StateFlow<Now?> = _now
    private val _waiting = MutableStateFlow<Map<Long, MeetingWait>>(emptyMap())
    /** Why each unfinished meeting is not being worked on. */
    val waiting: StateFlow<Map<Long, MeetingWait>> = _waiting
    /** Meetings the user pressed "Run now" on. */
    private val asked = ConcurrentHashMap.newKeySet<Long>()
    private val one = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var running: Job? = null
    internal var phone: () -> MeetingGate.Phone = ::readPhone

    private fun readPhone(): MeetingGate.Phone {
        val mem = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        val battery = context.getSystemService(BatteryManager::class.java)
        val heat = runCatching { context.getSystemService(PowerManager::class.java).currentThermalStatus }.getOrDefault(0)
        val mode = context.getSystemService(AudioManager::class.java).mode
        return MeetingGate.Phone(
            (mem.availMem / 1_048_576).toInt(), (mem.totalMem / 1_048_576).toInt(), battery.isCharging, battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 1..100 } ?: 100,
            heat >= PowerManager.THERMAL_STATUS_SEVERE, MeetingMic.busy, mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION,
        )
    }

    /** Whether [m]'s next step should start by itself as soon as it can, or null with nothing in its way; [needMb] 0 asks again without counting the memory of a model that is loaded. */
    internal fun blocked(m: Meeting, needMb: Int): MeetingWait? {
        val urgent = m.id in asked || (settings.meetingWhen == MeetingWhen.QuickThenBetter && m.step != MeetingStep.Better)
        if (settings.meetingWhen == MeetingWhen.Manual && m.id !in asked) return MeetingWait.Asked
        val p = phone()
        // the loaded model already took its memory: only a phone that is really running out stops it
        return if (needMb == 0) MeetingGate.waitFor(p, 0, if (urgent) 0 else settings.meetingKeepFreeMb / 2, settings.meetingWhen == MeetingWhen.Charging, urgent)
        else MeetingGate.waitFor(p, needMb, settings.meetingKeepFreeMb, settings.meetingWhen == MeetingWhen.Charging, urgent)
    }

    /** Works through everything that may run now. False when something is left that a later try could do. One caller works at a time; the next one (or a recording that ended during a question) waits its turn. */
    suspend fun drain(): Boolean {
        one.lock()
        // a dictation does not wait for a long answer to end: it is stopped and asked again afterwards
        val dictation = scope.launch { voice.get().state.collect { if (it is app.talkto.voice.VoiceState.Recording) processor.stopAsking() } }
        try {
            running = kotlin.coroutines.coroutineContext[Job]
            expireAudio()
            var left = false
            val tried = HashSet<Long>()
            while (true) {
                val m = repo.unfinished().filter { it.id !in tried }.minByOrNull { if (it.id in asked) 0 else if (it.step == MeetingStep.Better) 2 else 1 } ?: break
                tried += m.id
                try {
                    var step = m.step
                    processor.run(m.id, gate = { now, need -> stepAside(); blocked(now, need)?.let { throw MeetingWaits(it) } }) { s, p ->
                        if (s != step) { step = s; tried -= m.id }
                        _now.value = Now(m.id, s, p); _waiting.value = _waiting.value - m.id
                    }
                    asked -= m.id
                } catch (e: MeetingWaits) {
                    if (e.why != MeetingWait.Asked && e.why != MeetingWait.TooBig) left = true   // these two wait for the user, not for a better moment
                    _waiting.value = _waiting.value + (m.id to e.why)
                } catch (e: CancellationException) { throw e
                } catch (e: Exception) { asked -= m.id   // its page says what failed
                } finally { withContext(NonCancellable) { if (repo.get(m.id) == null) controller.get().wipe(m) } }   // deleted while it was read
                _now.value = null
            }
            _waiting.value = _waiting.value.filterKeys { id -> repo.unfinished().any { it.id == id } }
            return !left
        } finally {
            dictation.cancel(); _now.value = null; running = null; one.unlock()
            processor.freeModels()
        }
    }

    /** A dictation comes first: the summary model gives its memory back and the meeting goes on when the dictation is over. */
    private suspend fun stepAside() {
        fun dictating() = voice.get().state.value.let { it is app.talkto.voice.VoiceState.Recording || it is app.talkto.voice.VoiceState.Transcribing }
        if (!dictating()) return
        processor.freeSummary()
        while (dictating()) kotlinx.coroutines.delay(500)
    }

    /** Uses the meeting models outside the queue (a question to a meeting); waits while a meeting is being read. */
    suspend fun <T> alone(work: suspend () -> T): T = one.withLock { work() }
    /** Gives the memory back after questions. */
    fun freeSoon() { scope.launch { if (one.tryLock()) try { processor.freeModels() } finally { one.unlock() } } }

    /** Meetings kept for 30 days lose their recording after that, never their words. */
    private suspend fun expireAudio() {
        if (settings.meetingKeepAudio != "30") return
        for (m in repo.withAudioBefore(System.currentTimeMillis() - 30L * 24 * 60 * 60_000)) { val p = m.audioPath ?: continue; repo.setAudio(m.id, null, m.durationMs); files.delete(listOf(p)) }
    }

    /** "Run now", from a visible screen. */
    fun runNow(id: Long) {
        asked += id
        scope.launch {
            repo.get(id)?.let { if (it.status == MeetingStatus.Failed) repo.setProgress(id, MeetingStatus.Waiting, it.step) }
            start()
        }
    }

    /** Hears or summarises a finished meeting again from [step] on. */
    fun again(id: Long, step: MeetingStep) { scope.launch { repo.setProgress(id, MeetingStatus.Waiting, step); repo.setParts(id, null); asked += id; start() } }

    /** Starts the foreground service that works the queue, or leaves it to the job where Android does not allow one. */
    fun start() { try { ContextCompat.startForegroundService(context, Intent(context, MeetingService::class.java).setAction(MeetingService.ACTION_WORK)) } catch (e: Exception) { later(0) } }

    /** A recording is starting: work stops at once and goes on after it. */
    internal suspend fun pauseForRecording() { running?.cancel(CancellationException("recording")); processor.stopAsking(); processor.freeModels() }
    internal fun recordingOver(id: Long?) { if (id == null) scope.launch { if (repo.unfinished().isNotEmpty()) later() } }

    /** Asks Android to come back when it may be a better moment. */
    fun later(minMinutes: Long = 5) = ask(JOB, minMinutes)

    /** While something is recorded or read: if Android (or a crash) ends talkto, this starts it again and nothing waits for the user to open the app. */
    fun safetyNet(on: Boolean) { if (on) ask(NET, 10) else runCatching { context.getSystemService(JobScheduler::class.java).cancel(NET) } }

    private fun ask(job: Int, minMinutes: Long) {
        val b = JobInfo.Builder(job, ComponentName(context, MeetingJob::class.java)).setMinimumLatency(minMinutes * 60_000).setPersisted(true)
        if (job == JOB) { if (settings.meetingWhen == MeetingWhen.Charging) b.setRequiresCharging(true) else b.setRequiresBatteryNotLow(true) }   // a cut-off recording is saved whatever the battery says
        runCatching { context.getSystemService(JobScheduler::class.java).schedule(b.build()) }
    }

    /** At the start of the app. */
    suspend fun resume() {
        controller.get().recover()
        askIfNeeded()
        // another choice in Settings can free what waits, and changes what the job waits for
        scope.launch { settings.meetingChanges.drop(1).collect { askIfNeeded() } }
    }

    private suspend fun askIfNeeded() { if (repo.unfinished().any { settings.meetingWhen != MeetingWhen.Manual || it.id in asked }) later(0) }

    /** Something is recorded or read right now, in this process. */
    val busy: Boolean get() = MeetingMic.busy || running != null

    companion object { private const val JOB = 1001; private const val NET = 1002 }
}

/** Works the queue when Android finds a good moment. A job may be stopped at any time; every finished piece is saved. */
@AndroidEntryPoint
class MeetingJob : JobService() {
    @Inject lateinit var work: MeetingWork
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        if (work.busy) { work.safetyNet(true); return false }   // all is well: only stay ready for a crash later on
        // With the orb on screen Android lets talkto start its own service, which may work for hours instead of a job's ten minutes.
        val service = runCatching { startForegroundService(Intent(this, MeetingService::class.java).setAction(MeetingService.ACTION_WORK)) }.isSuccess
        if (service) return false
        job = scope.launch { val done = work.drain(); jobFinished(params, false); if (!done) work.later() }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean { job?.cancel(); work.later(); return false }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
