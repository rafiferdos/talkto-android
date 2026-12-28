package app.talkto.upgrade

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.talkto.data.BackupRepository
import app.talkto.data.DictationRepository
import app.talkto.data.MeetingRepository
import app.talkto.data.NoteRepository
import app.talkto.data.TalktoDatabase
import app.talkto.data.TaskRepository
import app.talkto.model.DictationRecord
import app.talkto.model.FileStore
import app.talkto.model.LineKind
import app.talkto.model.Meeting
import app.talkto.model.MeetingLine
import app.talkto.model.MeetingStatus
import app.talkto.model.MeetingStep
import app.talkto.model.MeetingSummary
import app.talkto.model.Note
import app.talkto.model.NoteItem
import app.talkto.model.NoteKind
import app.talkto.model.Reminder
import app.talkto.model.RichHtml
import app.talkto.model.SummaryItem
import app.talkto.model.SummarySentence
import app.talkto.model.Task
import app.talkto.model.Wav
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.time.Instant

/**
 * Proves that a new build keeps what an old one stored. The same file is compiled into both. Order: old app `seed` (emulator only, it writes) and `remember`,
 * install the new app over it, new app `compare`. `remember` and `compare` only read, so they may run on a phone with real test data.
 */
@RunWith(AndroidJUnit4::class)
class UpgradeTest {
    private val c: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db by lazy { TalktoDatabase.open(c) }
    private val files = FileStore(c.filesDir)
    private val out = File(c.getExternalFilesDir(null), "upgrade").apply { mkdirs() }
    private val notes by lazy { NoteRepository(db) }
    private val dictations by lazy { DictationRepository(db) }
    private val tasks by lazy { TaskRepository(db) }
    private val meetings by lazy { MeetingRepository(db) }

    /** Everything in the database as the app's own export writes it, with a fixed clock so two runs can be compared. */
    private fun rows() = runBlocking { BackupRepository(db, notes, dictations, tasks, meetings).export("upgrade", Instant.EPOCH) }

    private fun sha(f: File): String { val d = MessageDigest.getInstance("SHA-256"); f.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } }; return d.digest().joinToString("") { "%02x".format(it) } }

    /** Recordings, pictures, meetings and models by path, size and hash. Files the app makes again by itself are left out. */
    private fun tree(): List<String> = listOf("audio", "images", "meetings", "models").flatMap { top -> File(c.filesDir, top).walkTopDown().filter { it.isFile }.map { "${it.relativeTo(c.filesDir).invariantSeparatorsPath} ${it.length()} ${sha(it)}" } }.sorted()

    private fun settings(): List<String> = listOf("settings", "speech", "launch", "litert", "llama").flatMap { p -> c.getSharedPreferences(p, Context.MODE_PRIVATE).all.map { (k, v) -> "$p/$k=${if (v is Set<*>) v.map { it.toString() }.sorted() else v}" } }.sorted()

    @Test fun seed() = runBlocking {
        val sound = Wav.toWavBytes(ByteArray(Wav.BYTES_PER_SECOND * 2) { (it % 251).toByte() })
        repeat(30) { i ->
            val audio = files.voiceNoteAudioPath("take $i").also { files.file(it).writeBytes(sound) }
            val dictation = dictations.insert(DictationRecord(0, Instant.ofEpochSecond(1_790_000_000L + i), 2000, "raw $i", "আজ আমরা কথা বলি $i", listOf("Happy"), "kitten-asr-small-enhanced", files.dictationAudioPath().also { files.file(it).writeBytes(sound) }, 900, "ok", null, "[Happy]আজ আমরা[/Happy] কথা বলি $i", "bubble"))
            notes.upsert(Note.blank().copy(title = "Note $i", body = "First line $i\nক্ষমতা ও বিজ্ঞান", bodyHtml = "<p>First <b>line</b> <span style=\"color: rgba(199, 75, 71, 1.0);\">$i</span></p>" + RichHtml.ofPlain("ক্ষমতা ও বিজ্ঞান"), enrichText = "[Happy]First line $i[/Happy] ক্ষমতা ও বিজ্ঞান", tone = "Happy",
                pinned = i % 7 == 0, archived = i % 11 == 1, labels = listOf("work", "ব্যক্তিগত").take(i % 3), color = if (i % 4 == 0) "Red" else "Default", audioPath = audio, sourceDictationId = dictation, model = "kitten-asr-small-enhanced", language = "bn"))
        }
        notes.upsert(Note.blank(NoteKind.List).copy(title = "Shopping", items = listOf(NoteItem(0, "milk", false), NoteItem(0, "ডিম", true))))
        notes.trash(notes.upsert(Note.blank().copy(title = "Thrown away")).id)
        dictations.addWord("kitten asr", "Kitten-ASR")
        val parent = tasks.upsert(Task(title = "Call the clinic", dueAt = 1_900_000_000_000, dueHasTime = true, remindAt = 1_900_000_000_000, repeat = "every 2 weeks", priority = 3, labels = listOf("health"), reminders = listOf(Reminder(offsetMin = 30))))
        tasks.upsert(Task(title = "Find the number", parentId = parent.id))
        val sheet = files.file("meetings/upgrade-seed.wav").also { it.parentFile!!.mkdirs(); it.writeBytes(sound) }
        meetings.create(Meeting(uid = "upgrade-seed", title = "Weekly", createdAt = 1_790_000_000_000, durationMs = 2000, audioPath = "meetings/${sheet.name}", status = MeetingStatus.Ready, step = MeetingStep.Done,
            lines = listOf(MeetingLine(1, 0, 1000, 0, "We ship on Friday", "en"), MeetingLine(2, 1000, 2000, 1, "ঠিক আছে", "bn")), names = mapOf(0 to "Sam"), notes = "my notes",
            summary = MeetingSummary(listOf(SummarySentence("They ship on Friday.", listOf(1))), listOf(SummaryItem(LineKind.Decision, "Ship on Friday", listOf(1))), "Weekly", "gemma", "en")))
        c.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("onboarded", true).putString("app_theme", "plum").putString("accent", "rose").putInt("all_day_minute", 480).putString("orb_style", "halo").commit()
        assertTrue(rows().length > 10_000)
    }

    @Test fun remember() {
        File(out, "rows.json").writeText(rows()); File(out, "files.txt").writeText(tree().joinToString("\n")); File(out, "settings.txt").writeText(settings().joinToString("\n"))
        File(out, "version.txt").writeText(c.packageManager.getPackageInfo(c.packageName, 0).longVersionCode.toString())
    }

    @Test fun compare() {
        val now = c.packageManager.getPackageInfo(c.packageName, 0).longVersionCode
        assertTrue("the new build must be newer than ${File(out, "version.txt").readText()}", now > File(out, "version.txt").readText().toLong())
        assertEquals("rows", File(out, "rows.json").readText(), rows())
        assertEquals("files", emptyList<String>(), File(out, "files.txt").readLines().filter { it.isNotBlank() } - tree().toSet())
        assertEquals("settings", emptyList<String>(), File(out, "settings.txt").readLines().filter { it.isNotBlank() } - settings().toSet())
    }
}
