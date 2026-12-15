package app.talkto.data

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.model.DictationRecord
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class DictationRepositoryTest {
    private lateinit var db: TalktoDatabase
    private lateinit var s: DictationRepository

    @Before fun open() { db = inMemoryDb(); s = DictationRepository(db) }
    @After fun close() { db.close() }

    private fun rec(text: String, at: Instant = Instant.now(), status: String = "ok") = DictationRecord(
        0, at, 3000, "$text [raw]", text, listOf("Calm", "emphasis:x"), "kitten-asr-small-enhanced", "audio/a/b.wav", 1300, status, null,
    )

    @Test fun insert_then_get_round_trips_every_field() = runTest {
        val at = Instant.parse("2026-12-12T10:00:00Z")
        val id = s.insert(rec("hello world", at))
        val r = s.get(id)!!
        assertEquals(id, r.id)
        assertEquals(at, r.createdAt)
        assertEquals("hello world", r.text)
        assertEquals("hello world [raw]", r.rawText)
        assertEquals(listOf("Calm", "emphasis:x"), r.tags)
        assertEquals(3000L, r.durationMs)
        assertEquals(1300L, r.latencyMs)
        assertEquals("audio/a/b.wav", r.audioPath)
        assertEquals("ok", r.status)
        assertNull(r.error)
    }

    @Test fun get_missing_returns_null() = runTest { assertNull(s.get(12345)) }

    @Test fun search_is_case_insensitive_and_newest_first() = runTest {
        s.insert(rec("Buy MILK today", Instant.parse("2026-01-01T00:00:00Z")))
        s.insert(rec("call the bank", Instant.parse("2026-01-02T00:00:00Z")))
        s.insert(rec("more milk please", Instant.parse("2026-01-03T00:00:00Z")))
        assertEquals(listOf("more milk please", "Buy MILK today"), s.search("milk").map { it.text })
        assertEquals(3, s.search(null).size)
        assertEquals(3, s.search("  ").size)
    }

    @Test fun search_treats_like_wildcards_literally() = runTest {
        s.insert(rec("100% sure")); s.insert(rec("snake_case name")); s.insert(rec("plain text"))
        assertEquals(1, s.search("%").size)
        assertEquals(1, s.search("_").size)
        assertEquals(1, s.search("100%").size)
    }

    @Test fun search_paginates() = runTest {
        for (i in 0 until 5) s.insert(rec("item $i", Instant.parse("2026-01-0${1 + i}T00:00:00Z")))
        assertEquals(listOf("item 4", "item 3"), s.search(null, limit = 2).map { it.text })
        assertEquals(listOf("item 2", "item 1"), s.search(null, limit = 2, offset = 2).map { it.text })
    }

    @Test fun delete_removes_the_row_once() = runTest {
        val id = s.insert(rec("gone"))
        assertTrue(s.delete(id))
        assertFalse(s.delete(id))
        assertNull(s.get(id))
    }

    @Test fun a_failed_dictation_keeps_error_and_audio() = runTest {
        val id = s.insert(rec("", status = "failed").copy(error = "engine down"))
        val r = s.get(id)!!
        assertEquals("failed", r.status)
        assertEquals("engine down", r.error)
        assertEquals("audio/a/b.wav", r.audioPath)
    }

    @Test fun data_survives_closing_and_reopening_the_file() = runTest {
        val name = "reopen-test.db"
        context.deleteDatabase(name)
        var d = Room.databaseBuilder<TalktoDatabase>(context, name).setDriver(BundledSQLiteDriver()).build()
        val id = DictationRepository(d).also { it.addWord("a", "b") }.insert(rec("persisted"))
        d.close()
        d = Room.databaseBuilder<TalktoDatabase>(context, name).setDriver(BundledSQLiteDriver()).build()
        try {
            assertEquals("persisted", DictationRepository(d).get(id)!!.text)
            assertEquals(1, DictationRepository(d).words().size)
        } finally { d.close(); context.deleteDatabase(name) }
    }

    @Test fun word_list_crud() = runTest {
        val a = s.addWord("kitten asr", "Kitten-ASR")
        val b = s.addWord("sara", "Sarah")
        assertEquals(2, s.words().size)
        s.updateWord(a, "kitten a s r", "Kitten-ASR")
        assertTrue(s.words().any { it.id == a && it.find == "kitten a s r" })
        s.deleteWord(b)
        val words = s.words()
        assertEquals(1, words.size)
        assertEquals("Kitten-ASR", words[0].replace)
    }

    @Test fun word_list_rejects_blank_find_and_duplicate_find() = runTest {
        assertThrowsSuspend<IllegalArgumentException> { s.addWord("  ", "x") }
        s.addWord("dup", "1")
        assertThrowsSuspend<IllegalArgumentException> { s.addWord("DUP", "2") }
        val other = s.addWord("other", "3")
        assertThrowsSuspend<IllegalArgumentException> { s.updateWord(other, "Dup", "3") }
        s.updateWord(other, "OTHER", "4")   // changing only the case of its own find is fine
        assertEquals("4", s.words().first { it.id == other }.replace)
    }
}
