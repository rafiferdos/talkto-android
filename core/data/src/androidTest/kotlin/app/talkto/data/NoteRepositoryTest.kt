package app.talkto.data

import app.cash.turbine.test
import app.talkto.model.Note
import app.talkto.model.NoteFilter
import app.talkto.model.NoteItem
import app.talkto.model.NoteKind
import app.talkto.model.NoteView
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration

@RunWith(AndroidJUnit4::class)
class NoteRepositoryTest {
    private lateinit var db: TalktoDatabase
    private val clock = TestClock()
    private lateinit var s: NoteRepository

    @Before fun open() { db = inMemoryDb(); s = NoteRepository(db, clock) }
    @After fun close() { db.close() }

    private fun note(title: String, body: String = "", kind: NoteKind = NoteKind.Text) = n(title, body, kind, clock)
    private suspend fun titles(f: NoteFilter = NoteFilter()) = s.query(f).map { it.title }

    @Test fun observing_one_note_emits_again_when_it_changes_and_null_once_it_is_gone() = runTest {
        val saved = s.upsert(note("Diary", "Monday"))
        s.observe(saved.id).test {
            assertEquals("Monday", awaitItem()!!.body)
            clock.advance(Duration.ofMinutes(1))
            s.upsert(saved.copy(body = "Monday\nTuesday"))
            assertEquals("Monday\nTuesday", awaitItem()!!.body)
            s.deletePermanently(saved.id)
            assertNull(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun a_notes_model_and_language_are_stored_and_updated() = runTest {
        val saved = s.upsert(note("Voice").copy(model = "dolphin-small", language = "bn"))
        assertEquals("dolphin-small", s.get(saved.id)!!.model)
        s.upsert(saved.copy(model = "kitten-asr-small-enhanced", language = "en"))
        assertEquals("en", s.get(saved.id)!!.language)
    }

    @Test fun a_note_round_trips_with_items_labels_images_and_flags() = runTest {
        val saved = s.upsert(
            note("Groceries", kind = NoteKind.List).copy(
                color = "Teal", pinned = true, items = listOf(NoteItem(0, "milk", false), NoteItem(0, "eggs", true)),
                labels = listOf("home", "Home", " shop "), images = listOf("a.png", "b.png"),
                audioPath = "x.wav", enrichText = "[Calm]hi[/Calm]", tone = "Calm", sourceDictationId = 7,
            ),
        )
        assertNotEquals(0L, saved.id)
        val got = s.get(saved.id)!!
        assertEquals(NoteKind.List, got.kind)
        assertEquals("Teal", got.color)
        assertTrue(got.pinned)
        assertEquals(listOf("milk", "eggs"), got.items.map { it.text })
        assertEquals(listOf(false, true), got.items.map { it.checked })
        assertEquals(listOf("home", "shop"), got.labels)   // case-insensitive duplicate dropped, trimmed
        assertEquals(listOf("a.png", "b.png"), got.images)
        assertEquals("x.wav", got.audioPath)
        assertEquals("Calm", got.tone)
        assertEquals(7L, got.sourceDictationId)
    }

    @Test fun updating_replaces_items_and_keeps_the_creation_time() = runTest {
        val a = s.upsert(note("t", kind = NoteKind.List).copy(items = listOf(NoteItem(0, "one", false))))
        clock.advance(Duration.ofMinutes(1))
        val b = s.upsert(a.copy(items = listOf(NoteItem(0, "two", false), NoteItem(0, "three", false)), title = "t2"))
        assertEquals(a.id, b.id)
        assertEquals(listOf("two", "three"), b.items.map { it.text })
        assertEquals("t2", b.title)
        assertEquals(a.createdAt, b.createdAt)
        assertTrue(b.updatedAt.isAfter(a.updatedAt))
    }

    @Test fun an_unknown_colour_is_stored_as_default() = runTest {
        assertEquals("Default", s.upsert(note("x").copy(color = "Chartreuse")).color)
    }

    @Test fun pinned_notes_come_first_then_the_most_recently_edited() = runTest {
        val a = s.upsert(note("a")); clock.advance(Duration.ofMillis(5))
        s.upsert(note("b")); clock.advance(Duration.ofMillis(5))
        s.upsert(note("c")); s.setPinned(a.id, true)
        assertEquals(listOf("a", "c", "b"), titles())
    }

    @Test fun archive_unpins_and_moves_between_views_and_trash_hides_everywhere() = runTest {
        val a = s.upsert(note("a").copy(pinned = true))
        s.setArchived(a.id, true)
        assertTrue(titles().isEmpty())
        val arch = s.query(NoteFilter(NoteView.Archive)).single()
        assertFalse(arch.pinned)
        s.trash(a.id)
        assertTrue(s.query(NoteFilter(NoteView.Archive)).isEmpty())
        assertEquals(1, s.query(NoteFilter(NoteView.Trash)).size)
        s.restore(a.id)
        assertEquals(1, s.query(NoteFilter()).size)
    }

    @Test fun pinning_unarchives_and_trashing_clears_both_flags() = runTest {
        val a = s.upsert(note("a").copy(archived = true))
        s.setPinned(a.id, true)
        assertEquals(listOf(true, false), s.get(a.id)!!.let { listOf(it.pinned, it.archived) })
        s.trash(a.id)
        assertEquals(listOf(false, false), s.get(a.id)!!.let { listOf(it.pinned, it.archived) })
        assertNotEquals(null, s.get(a.id)!!.trashedAt)
    }

    @Test fun search_needs_every_word_and_looks_in_title_body_items_and_labels_and_escapes_wildcards() = runTest {
        s.upsert(note("Trip", "book the hotel"))
        s.upsert(note("Shopping", kind = NoteKind.List).copy(items = listOf(NoteItem(0, "oat milk", false)), labels = listOf("errands")))
        s.upsert(note("100% done", "x_y"))
        assertEquals(1, s.query(NoteFilter(search = "hotel trip")).size)
        assertEquals(1, s.query(NoteFilter(search = "OAT")).size)
        assertEquals(1, s.query(NoteFilter(search = "errands")).size)
        assertTrue(s.query(NoteFilter(search = "hotel milk")).isEmpty())
        assertEquals(1, s.query(NoteFilter(search = "100%")).size)
        assertEquals(1, s.query(NoteFilter(search = "x_y")).size)
        assertTrue(s.query(NoteFilter(search = "x_z")).isEmpty())
    }

    @Test fun filters_by_label_colour_kind_images_and_audio() = runTest {
        s.upsert(note("a").copy(labels = listOf("work"), color = "Red"))
        s.upsert(note("b", kind = NoteKind.List).copy(images = listOf("i.png")))
        s.upsert(note("c").copy(audioPath = "c.wav"))
        assertEquals(listOf("a"), titles(NoteFilter(label = "work")))
        assertEquals(listOf("a"), titles(NoteFilter(color = "Red")))
        assertEquals(listOf("b"), titles(NoteFilter(kind = NoteKind.List)))
        assertEquals(listOf("b"), titles(NoteFilter(hasImages = true)))
        assertEquals(listOf("c"), titles(NoteFilter(hasAudio = true)))
    }

    @Test fun deleting_for_good_returns_the_files_and_removes_the_children() = runTest {
        val a = s.upsert(note("a").copy(images = listOf("i1.png", "i2.png"), audioPath = "a.wav", labels = listOf("l"), items = listOf(NoteItem(0, "x", false))))
        val files = s.deletePermanently(a.id)
        assertEquals(listOf("a.wav", "i1.png", "i2.png"), files.sorted())
        assertNull(s.get(a.id))
        assertTrue(s.query(NoteFilter(label = "l")).isEmpty())
    }

    @Test fun a_file_two_notes_share_is_not_reported_for_deletion_until_the_last_one_goes() = runTest {
        val a = s.upsert(note("a").copy(audioPath = "shared.wav", images = listOf("p.png")))
        val b = s.upsert(note("b").copy(audioPath = "shared.wav", images = listOf("p.png")))
        assertTrue(s.deletePermanently(a.id).isEmpty())
        assertEquals(listOf("p.png", "shared.wav"), s.deletePermanently(b.id).sorted())
    }

    @Test fun saving_a_note_that_was_deleted_meanwhile_keeps_the_work_as_a_new_note() = runTest {
        val a = s.upsert(note("draft").copy(items = listOf(NoteItem(0, "x", false)), labels = listOf("l")))
        s.deletePermanently(a.id)
        val back = s.upsert(a.copy(title = "draft v2"))
        assertNotEquals(a.id, back.id)
        assertEquals("draft v2", back.title)
        assertEquals(listOf("x"), back.items.map { it.text })
    }

    @Test fun unreferenced_lists_only_files_no_note_uses() = runTest {
        s.upsert(note("a").copy(images = listOf("keep.png")))
        assertEquals(listOf("gone.png"), s.unreferenced(listOf("keep.png", "gone.png")))
    }

    @Test fun the_trash_purge_only_takes_notes_older_than_seven_days() = runTest {
        val old = s.upsert(note("old").copy(audioPath = "old.wav"))
        val fresh = s.upsert(note("fresh"))
        s.trash(old.id); s.trash(fresh.id)
        assertTrue(s.purgeTrash(clock.instant().plus(Duration.ofDays(6))).isEmpty())      // only 6 days in the trash
        assertEquals(2, s.query(NoteFilter(NoteView.Trash)).size)
        assertEquals(listOf("old.wav"), s.purgeTrash(clock.instant().plus(Duration.ofDays(8))))
        assertTrue(s.query(NoteFilter(NoteView.Trash)).isEmpty())
    }

    @Test fun empty_trash_removes_only_trashed_notes() = runTest {
        val a = s.upsert(note("a").copy(audioPath = "a.wav")); s.upsert(note("keep"))
        s.trash(a.id)
        assertEquals(listOf("a.wav"), s.emptyTrash())
        assertEquals(listOf("keep"), titles())
    }

    @Test fun labels_can_be_listed_renamed_and_deleted_and_a_duplicate_rename_is_refused() = runTest {
        s.upsert(note("a").copy(labels = listOf("work", "home")))
        assertEquals(listOf("home", "work"), s.labels())
        s.renameLabel("work", "office")
        assertEquals(listOf("office"), s.query(NoteFilter(label = "office")).single().labels.filter { it == "office" })
        assertThrowsSuspend<IllegalArgumentException> { s.renameLabel("home", "OFFICE") }
        assertThrowsSuspend<IllegalArgumentException> { s.renameLabel("home", "  ") }
        s.deleteLabel("home")
        assertEquals(listOf("office"), s.labels())
        assertFalse(s.query(NoteFilter()).single().labels.contains("home"))
    }

    @Test fun a_label_can_be_created_before_any_note_uses_it() = runTest {
        s.createLabel("  errands ")
        s.createLabel("ERRANDS")   // same name in another case: no second label
        assertEquals(listOf("errands"), s.labels())
        assertThrowsSuspend<IllegalArgumentException> { s.createLabel("   ") }
        val n = s.upsert(note("a").copy(labels = listOf("Errands")))
        assertEquals(listOf("errands"), n.labels)   // the existing spelling wins
    }

    @Test fun manual_order_wins_inside_a_group_and_a_new_note_goes_on_top() = runTest {
        val a = s.upsert(note("a")); clock.advance(Duration.ofSeconds(1))
        val b = s.upsert(note("b")); clock.advance(Duration.ofSeconds(1))
        val c = s.upsert(note("c")); clock.advance(Duration.ofSeconds(1))
        assertEquals(listOf("c", "b", "a"), titles())
        s.reorder(listOf(a.id, c.id, b.id))
        assertEquals(listOf("a", "c", "b"), titles())
        s.upsert(note("d"))
        assertEquals(listOf("d", "a", "c", "b"), titles())
        s.upsert(s.get(b.id)!!.copy(body = "edited"))   // editing does not shake the manual order
        assertEquals(listOf("d", "a", "c", "b"), titles())
    }

    @Test fun every_note_has_a_stable_uid_and_a_rising_revision() = runTest {
        val a = s.upsert(note("a")); val b = s.upsert(note("b"))
        assertNotEquals(a.uid, b.uid)
        val a2 = s.upsert(a.copy(body = "more"))
        assertEquals(a.uid, a2.uid)
        assertTrue(a2.rev > a.rev)
        s.setPinned(a.id, true)
        assertTrue(s.get(a.id)!!.rev > a2.rev)
    }

    @Test fun reordering_and_label_changes_bump_the_revision_so_a_sync_can_see_them() = runTest {
        val a = s.upsert(note("a").copy(labels = listOf("work"))); val b = s.upsert(note("b"))
        s.reorder(listOf(b.id, a.id))
        assertTrue(s.get(b.id)!!.rev > b.rev)
        val revBefore = s.get(a.id)!!.rev
        s.renameLabel("work", "office")
        val revAfterRename = s.get(a.id)!!.rev
        assertTrue(revAfterRename > revBefore)
        s.deleteLabel("office")
        assertTrue(s.get(a.id)!!.rev > revAfterRename)
        assertEquals(s.get(b.id)!!.rev, s.get(b.id)!!.rev)
    }

    @Test fun a_note_audio_file_that_a_dictation_still_uses_is_not_reported_for_deletion() = runTest {
        DictationRepository(db).insert(app.talkto.model.DictationRecord(0, clock.instant(), 1, "r", "t", emptyList(), "m", "audio/shared.wav", 1, "ok", null))
        val a = s.upsert(note("a").copy(audioPath = "audio/shared.wav"))
        assertTrue(s.deletePermanently(a.id).isEmpty())
    }

    @Test fun more_notes_than_one_sql_list_can_hold_load_and_delete() = runTest {
        repeat(1100) { i ->
            s.importNote(
                note("n$i").copy(uid = "u$i", items = listOf(NoteItem(0, "item $i", false)), labels = listOf("l${i % 7}"), images = listOf("images/$i.jpg"), audioPath = "audio/$i.wav"),
                null,
            )
        }
        val all = s.query(NoteFilter())
        assertEquals(1100, all.size)
        assertTrue(all.all { it.items.size == 1 && it.labels.size == 1 && it.images.size == 1 })
        assertEquals(1100, s.all().size)
        all.forEach { s.trash(it.id) }
        assertEquals(2200, s.emptyTrash().size)   // one audio and one image file per note
        assertTrue(s.all().isEmpty())
    }

    @Test fun observing_a_view_emits_again_when_a_note_changes() = runTest {
        s.observe(NoteFilter()).test {
            assertTrue(awaitItem().isEmpty())
            s.upsert(note("first"))
            var latest = awaitItem()
            while (latest.size < 1) latest = awaitItem()
            assertEquals(listOf("first"), latest.map { it.title })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun timestamps_are_stored_as_fixed_width_text_that_sorts_like_time() = runTest {
        val a = s.upsert(note("a"))
        assertEquals(clock.instant(), a.createdAt)
        assertEquals(28, Iso.format(a.createdAt).length)   // 2026-12-12T10:00:00.0000000Z
        assertTrue(Iso.format(clock.instant().plusMillis(1)) > Iso.format(clock.instant()))
    }
}
