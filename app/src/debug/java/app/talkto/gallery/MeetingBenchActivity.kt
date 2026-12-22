package app.talkto.gallery

import android.app.ActivityManager
import android.os.Bundle
import android.os.Debug
import android.util.Log
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import app.talkto.data.MeetingRepository
import app.talkto.meeting.MeetingModels
import app.talkto.meeting.MeetingProcessor
import app.talkto.model.FileStore
import app.talkto.model.Meeting
import app.talkto.model.MeetingNotes
import app.talkto.model.MeetingStatus
import app.talkto.model.MeetingStep
import app.talkto.speech.ModelStore
import app.talkto.speech.WavDisk
import app.talkto.ui.settings.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/**
 * Debug only: runs the real meeting pipeline over a WAV pushed to the app's external files folder, and reports time and memory per step (logcat tag Meeting).
 *   am start -n app.talkto.debug/app.talkto.gallery.MeetingBenchActivity --es wav ES2004a.wav --es lang en [--es get speakers,cleanup:gemma4:e2b] [--ez keep true]
 */
@AndroidEntryPoint
class MeetingBenchActivity : ComponentActivity() {
    @Inject lateinit var repo: MeetingRepository
    @Inject lateinit var files: FileStore
    @Inject lateinit var processor: MeetingProcessor
    @Inject lateinit var store: ModelStore
    @Inject lateinit var models: MeetingModels
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var controller: app.talkto.meeting.MeetingController
    @Inject lateinit var work: app.talkto.meeting.MeetingWork

    private fun say(s: String) { Log.i("Meeting", s) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val text = TextView(this).apply { setPadding(40, 160, 40, 40) }; setContentView(text)
        if (state != null) return
        lifecycleScope.launch(Dispatchers.Default) {
            try {
                say("installed: " + (app.talkto.speech.SpeakerPacks.all + app.talkto.speech.SherpaPacks.all + app.talkto.speech.KittenPacks.all + app.talkto.speech.CleanupPacks.all).map { it.engineId }.filter { store.isInstalled(it) })
                for (p in intent.getStringExtra("get")?.split(',').orEmpty()) {
                    // a test's placeholder is not a model
                    val size = store.packDir(p)?.walk()?.filter { it.isFile }?.sumOf { it.length() } ?: 0
                    say("$p on disk $size bytes"); if (size in 1..999) { store.remove(p); say("removed the placeholder of $p") }
                }
                for (p in intent.getStringExtra("get")?.split(',').orEmpty()) {
                    val t = System.currentTimeMillis(); var last = 0L
                    store.download(p).collect { if (it.done - last > 200_000_000) { last = it.done; say("$p ${it.done / 1_000_000} of ${it.total / 1_000_000} MB") } }
                    say("have $p ${store.isInstalled(p)} in ${(System.currentTimeMillis() - t) / 1000} s")
                }
                // through a locked screen too: what is there, a real queue entry, and throwing test meetings away
                if (intent.getBooleanExtra("list", false)) for (m in repo.allFull()) say("#${m.id} ${m.title.ifBlank { "-" }} ${m.durationMs / 1000.0} s, ${m.status} ${m.step} tries ${m.tries}, ${m.lines.count { it.text != null }} of ${m.lines.size} lines, ${m.summary?.items?.size ?: 0} statements, overview links ${m.summary?.overview?.map { it.lines.size }}, ${m.error ?: "no error"}")
                intent.getStringExtra("drop")?.split(',')?.forEach { controller.delete(it.toLong()); say("deleted #$it") }
                intent.getStringExtra("mode")?.let { settings.meetingWhen = app.talkto.model.MeetingWhen.valueOf(it); say("mode ${settings.meetingWhen}, keep free ${settings.meetingKeepFreeMb} MB") }
                intent.getStringExtra("queue")?.let { q ->
                    val uid = "bench-" + System.currentTimeMillis(); val path = "meetings/$uid.wav"
                    File(getExternalFilesDir(null), q).copyTo(files.file(path)); val ms = WavDisk.repair(files.resolve(path))
                    say("queued #" + repo.create(Meeting(uid = uid, title = q, createdAt = System.currentTimeMillis(), language = intent.getStringExtra("lang") ?: "en", audioPath = path, durationMs = ms, status = MeetingStatus.Waiting)))
                    if (intent.getStringExtra("mode") == null) work.start() else work.later(0)
                }
                if (intent.getBooleanExtra("log", false)) { val real = processor.ask; processor.ask = { m, p, t, l -> real(m, p, t, l).also { r -> say("REPLY to ${t.take(40).lines().first()}: ${r.lines().joinToString(" / ").take(900)}") } } }
                // the summary model's own words for each part of a meeting, and how many statements were read from them; nothing is saved
                intent.getStringExtra("parts")?.let { id ->
                    val m = repo.get(id.toLong())!!; val n = app.talkto.model.MeetingNotes.Numbered(m); val model = models.quick()!!
                    for ((i, part) in n.parts.withIndex()) {
                        val reply = processor.ask(model, app.talkto.model.MeetingNotes.partPrompt("English"), n.text(part), 700)
                        val lines = n.lines.slice(part)
                        say("part $i ${lines.first().startMs / 60_000}-${lines.last().endMs / 60_000} min, ${app.talkto.model.MeetingNotes.readPart(reply, part, n).size} read of ${reply.lines().count { it.isNotBlank() }} lines: ${reply.lines().joinToString(" / ").take(700)}")
                    }
                }
                intent.getStringExtra("wav")?.let { bench(it, intent.getStringExtra("lang") ?: "en", text) }
                say("END")
            } catch (e: Throwable) { say("FAILED $e"); Log.e("Meeting", "failed", e); say("END") }
        }
    }

    private suspend fun bench(name: String, lang: String, text: TextView) {
        val am = getSystemService(ActivityManager::class.java)
        fun free() = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.availMem / 1_048_576
        fun mine() = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.let { "pss ${it.totalPss / 1024} MB, own ${it.totalPrivateDirty / 1024} MB" }
        val uid = "bench-" + System.currentTimeMillis()
        val path = "meetings/$uid.wav"
        File(getExternalFilesDir(null), name).copyTo(files.file(path))
        val ms = WavDisk.repair(files.resolve(path))
        val id = repo.create(Meeting(uid = uid, title = name, createdAt = System.currentTimeMillis(), language = lang, audioPath = path, durationMs = ms, status = MeetingStatus.Waiting))
        say("start $name ${ms / 1000} s, free ${free()} MB, ${mine()}; speech ${models.speech(lang)}, quick ${models.quick()?.id}, better ${models.better()?.id}, speakers ${models.speakersReady()}")
        var step: MeetingStep? = null; var since = System.currentTimeMillis(); var low = free(); var top = 0
        val watch = lifecycleScope.launch(Dispatchers.Default) { while (isActive) { low = minOf(low, free()); top = maxOf(top, Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPrivateDirty / 1024); delay(700) } }
        fun over() { step?.let { say("$it took ${(System.currentTimeMillis() - since) / 1000.0} s, least free $low MB, most own memory $top MB") }; since = System.currentTimeMillis(); low = free(); top = 0 }
        processor.run(id, gate = { _, _ -> }) { s, p -> if (s != step) { over(); step = s }; runOnUiThread { text.text = "$name\n$s ${(p * 100).toInt()} %" } }
        over(); watch.cancel()
        val m = repo.get(id)!!
        say("done: ${m.status}, ${m.lines.size} lines, ${m.lines.map { it.speaker }.distinct().size} speakers, audio ${m.audioPath} ${m.audioPath?.let { files.resolve(it).length() / 1024 }} KB, backend ${m.summary?.model}")
        val n = MeetingNotes.Numbered(m)
        File(getExternalFilesDir(null), "$name.txt").writeText(buildString {
            append("TITLE ${m.summary?.title}\n"); m.summary?.overview?.forEach { append("${it.text} ${it.lines.map { l -> n.numberOf(l) }}\n") }
            m.summary?.items?.forEach { append("${if (it.maybe) "possible " else ""}${it.kind} ${it.who ?: ""} | ${it.text} | ${it.whenSaid ?: ""} ${it.lines.map { l -> n.numberOf(l) }}\n") }
            append("\n"); m.lines.forEach { append("${it.startMs}\t${it.endMs}\t${it.speaker}\t${it.language}\t${it.text}\n") }
        })
        if (!intent.getBooleanExtra("keep", false)) { repo.delete(id); m.audioPath?.let { files.delete(listOf(it)) } }
    }
}
