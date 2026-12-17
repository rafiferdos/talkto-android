package app.talkto.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.model.DictationRecord
import app.talkto.model.Interchange
import app.talkto.model.NoteFilter
import app.talkto.model.NoteItem
import app.talkto.model.NoteKind
import app.talkto.model.NoteView
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration

@RunWith(AndroidJUnit4::class)
class BackupRepositoryTest {
    private lateinit var a: TalktoDatabase
    private lateinit var b: TalktoDatabase
    private val clock = TestClock()

    @Before fun open() { a = inMemoryDb(); b = inMemoryDb() }
    @After fun close() { a.close(); b.close() }

    private fun backup(db: TalktoDatabase) = BackupRepository(db, NoteRepository(db, clock), DictationRepository(db), TaskRepository(db, clock))

    @Test fun tasks_and_a_notes_model_and_language_survive_an_export_and_import_once() = runTest {
        val dictA = DictationRepository(a)
        val dictId = dictA.insert(DictationRecord(0, clock.instant(), 1, "r", "t", emptyList(), "m", null, 1, "ok", null))
        NoteRepository(a, clock).upsert(n("Voice", "hi", clock = clock).copy(model = "kitten-asr-small-enhanced", language = "bn"))
        TaskRepository(a, clock).upsert(app.talkto.model.Task(title = "Call mom", detail = "evening", labels = listOf("family"), dueAt = 9_000, dueHasTime = true, remindAt = 9_000, repeat = "daily", priority = 2, sourceDictationId = dictId))
        TaskRepository(a, clock).let { r -> val parent = r.all().single(); r.upsert(app.talkto.model.Task(title = "number", parentId = parent.id)) }
        val json = backup(a).export("test")
        val first = backup(b).import(json)
        assertEquals(2, first.tasksAdded)
        val all = TaskRepository(b, clock).all()
        val t = all.single { it.parentId == null }
        assertEquals(t.id, all.single { it.title == "number" }.parentId); assertEquals(listOf("family"), t.labels); assertEquals(2, t.priority)
        assertEquals("Call mom", t.title); assertEquals("daily", t.repeat); assertEquals(9_000L, t.remindAt)
        assertEquals(DictationRepository(b).search(null).single().id, t.sourceDictationId)   // remapped like a note's
        val n = NoteRepository(b, clock).all().single()
        assertEquals("kitten-asr-small-enhanced", n.model); assertEquals("bn", n.language)
        assertEquals(0, backup(b).import(json).tasksAdded)   // importing again adds nothing
        assertEquals(2, TaskRepository(b, clock).all().size)
    }

    @Test fun an_export_imported_into_an_empty_database_gives_the_same_notes_words_and_dictations() = runTest {
        val notesA = NoteRepository(a, clock); val dictA = DictationRepository(a)
        // pad the dictation ids of A so that they differ from B's and the remapping is really exercised
        repeat(3) { dictA.insert(DictationRecord(0, clock.instant(), 1, "pad", "pad", emptyList(), "m", null, 1, "ok", null)).also { dictA.delete(it) } }
        val dictId = dictA.insert(DictationRecord(0, clock.instant(), 12_500, "raw hi", "hi there", listOf("Calm"), "kitten-asr-small-enhanced", "audio/a.wav", 900, "ok", null))
        dictA.addWord("kitten asr", "Kitten-ASR")
        val pinned = notesA.upsert(n("Groceries", kind = NoteKind.List, clock = clock).copy(
            color = "Teal", pinned = true, items = listOf(NoteItem(0, "milk", false), NoteItem(0, "eggs", true)), labels = listOf("home"),
            images = listOf("images/i.jpg"), audioPath = "audio/notes/x.wav", enrichText = "[Calm]hi[/Calm]", tone = "Calm", sourceDictationId = dictId,
        ))
        clock.advance(Duration.ofMinutes(5))
        val trashed = notesA.upsert(n("Old", "gone", clock = clock)); notesA.trash(trashed.id)
        clock.advance(Duration.ofMinutes(5))
        val archived = notesA.upsert(n("Kept", "for later", clock = clock)); notesA.setArchived(archived.id, true)
        notesA.reorder(listOf(archived.id))

        val json = backup(a).export("test")
        val result = backup(b).import(json)
        assertEquals(3, result.notesAdded); assertEquals(0, result.notesSkipped); assertEquals(1, result.dictationsAdded); assertEquals(1, result.wordsAdded)

        val notesB = NoteRepository(b, clock)
        fun key(x: app.talkto.model.Note) = x.copy(id = 0, items = x.items.map { it.copy(id = 0) }, sourceDictationId = null)
        assertEquals(notesA.all().map(::key), notesB.all().map(::key))
        val copy = notesB.query(NoteFilter(view = NoteView.Notes)).first { it.uid == pinned.uid }
        val dictB = DictationRepository(b).search(null).single()
        assertEquals(dictB.id, copy.sourceDictationId)                 // remapped to the id it has in B
        assertNotEquals(dictId, dictB.id)
        assertEquals("hi there", dictB.text)
        assertEquals(1, notesB.query(NoteFilter(view = NoteView.Trash)).size)
        assertEquals(1, notesB.query(NoteFilter(view = NoteView.Archive)).size)
        assertEquals(listOf("kitten asr"), DictationRepository(b).words().map { it.find })
    }

    @Test fun importing_the_same_file_twice_adds_nothing_and_changes_nothing() = runTest {
        NoteRepository(a, clock).upsert(n("one", "x", clock = clock))
        DictationRepository(a).insert(DictationRecord(0, clock.instant(), 1, "raw", "text", emptyList(), "m", null, 1, "ok", null))
        DictationRepository(a).addWord("w", "W")
        val json = backup(a).export("test")
        backup(b).import(json)
        val again = backup(b).import(json)
        assertEquals(0, again.notesAdded); assertEquals(1, again.notesSkipped); assertEquals(0, again.dictationsAdded); assertEquals(0, again.wordsAdded)
        assertEquals(1, NoteRepository(b, clock).all().size)
        assertEquals(1, DictationRepository(b).all().size)
    }

    @Test fun two_identical_dictations_in_a_file_are_counted_once_and_a_bad_file_changes_nothing() = runTest {
        val rec = DictationRecord(7, clock.instant(), 1, "raw", "text", emptyList(), "m", null, 1, "ok", null)
        val dup = Interchange.encode(Interchange.Snapshot(emptyList(), listOf(rec, rec.copy(id = 8)), emptyList()), clock.instant(), "t")
        assertEquals(1, backup(b).import(dup).dictationsAdded)
        assertEquals(1, DictationRepository(b).all().size)
        val before = DictationRepository(b).all().size
        assertThrowsSuspend<IllegalArgumentException> { backup(b).import("""{"format":"talkto-export-v1","exportedUtc":"x","app":"a","notes":[{"createdUtc":"nope","updatedUtc":"x"}]}""") }
        assertEquals(before, DictationRepository(b).all().size)
    }

    @Test fun importing_never_overwrites_a_note_that_is_already_here() = runTest {
        val here = NoteRepository(a, clock).upsert(n("mine", "local edit", clock = clock))
        val json = backup(a).export("test")
        NoteRepository(a, clock).upsert(here.copy(body = "edited after the export"))
        backup(a).import(json)
        assertEquals("edited after the export", NoteRepository(a, clock).get(here.id)!!.body)
        assertTrue(NoteRepository(a, clock).all().size == 1)
    }
}
