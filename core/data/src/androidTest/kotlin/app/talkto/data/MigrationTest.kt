package app.talkto.data

import androidx.room3.testing.MigrationTestHelper
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule val helper = MigrationTestHelper(
        instrumentation = instrumentation,
        databaseClass = TalktoDatabase::class,
        file = instrumentation.targetContext.getDatabasePath("migration-test"),
        driver = BundledSQLiteDriver(),
        autoMigrationSpecs = listOf(Migration3To4(), Migration4To5()),
    )

    @org.junit.Before fun freshFile() { instrumentation.targetContext.deleteDatabase("migration-test") }

    @Test fun version_3_becomes_4_with_each_note_given_the_model_of_its_dictation_and_an_empty_tasks_table() = runTest {
        val v3 = helper.createDatabase(3)
        v3.prepare("INSERT INTO dictations (id, created_utc, duration_ms, raw_text, text, tags_json, model, latency_ms, status, origin) VALUES (7, '2026-12-01T00:00:00.0000000Z', 1, 'r', 't', '[]', 'kitten-asr-small-enhanced', 1, 'ok', 'app')").use { it.step() }
        v3.prepare("INSERT INTO notes (id, title, body, kind, color, pinned, archived, created_utc, updated_utc, source_dictation_id, uid, sort_order, rev) VALUES (1, 'voice', 'b', 'text', 'Default', 0, 0, '2026-12-01T00:00:00.0000000Z', '2026-12-01T00:00:00.0000000Z', 7, 'u1', 0, 0)").use { it.step() }
        v3.prepare("INSERT INTO notes (id, title, body, kind, color, pinned, archived, created_utc, updated_utc, uid, sort_order, rev) VALUES (2, 'typed', 'b', 'text', 'Default', 0, 0, '2026-12-01T00:00:00.0000000Z', '2026-12-01T00:00:00.0000000Z', 'u2', 0, 0)").use { it.step() }
        v3.close()

        val v4 = helper.runMigrationsAndValidate(4, emptyList())
        fun model(id: Int): String? = v4.prepare("SELECT model FROM notes WHERE id = $id").use { it.step(); if (it.isNull(0)) null else it.getText(0) }
        assertEquals("kitten-asr-small-enhanced", model(1))
        assertNull(model(2))
        assertEquals(0L, v4.prepare("SELECT COUNT(*) FROM tasks").use { it.step(); it.getLong(0) })
        v4.close()
    }

    @Test fun version_4_becomes_5_with_an_inbox_new_priority_weights_and_steps_as_sub_tasks() = runTest {
        val v4 = helper.createDatabase(4)
        fun task(id: Int, title: String, priority: Int, steps: String, done: String = "NULL") =
            v4.prepare("INSERT INTO tasks (id, title, detail, steps, due_has_time, remind_at, priority, done_at, created_at, updated_at, sort) VALUES ($id, '$title', '', '$steps', 0, 9000, $priority, $done, 1, 2, 0)").use { it.step() }
        task(1, "normal", 0, "[]"); task(2, "important", 1, "[]"); task(3, "urgent", 2, """["one","two"]"""); task(4, "finished", 0, """["x"]""", "7")
        v4.close()

        val v5 = helper.runMigrationsAndValidate(5, emptyList())
        fun longs(sql: String): List<Long> = v5.prepare(sql).use { st -> buildList { while (st.step()) add(if (st.isNull(0)) -1L else st.getLong(0)) } }
        fun texts(sql: String): List<String> = v5.prepare(sql).use { st -> buildList { while (st.step()) add(st.getText(0)) } }
        assertEquals(listOf("Inbox"), texts("SELECT name FROM projects WHERE id = 1"))
        assertEquals(listOf(0L, 2L, 3L), longs("SELECT priority FROM tasks WHERE id <= 3 ORDER BY id"))
        assertEquals(listOf("one", "two"), texts("SELECT title FROM tasks WHERE parent_id = 3 ORDER BY sort"))
        assertEquals(listOf(7L), longs("SELECT done_at FROM tasks WHERE parent_id = 4"))
        assertEquals(listOf(1L, 1L, 1L, 1L, 1L, 1L, 1L), longs("SELECT project_id FROM tasks ORDER BY id"))
        assertEquals(listOf("[]"), texts("SELECT DISTINCT steps FROM tasks"))
        assertEquals(listOf(9000L), longs("SELECT remind_at FROM tasks WHERE id = 3"))
        v5.close()
    }

    @Test fun version_5_becomes_6_with_empty_meeting_tables_and_every_older_row_as_it_was() = runTest {
        val v5 = helper.createDatabase(5)
        v5.prepare("INSERT INTO notes (id, title, body, kind, color, pinned, archived, created_utc, updated_utc, uid, sort_order, rev) VALUES (2, 'typed', 'b', 'text', 'Default', 0, 0, 'c', 'u', 'u2', 0, 0)").use { it.step() }
        v5.prepare("INSERT INTO tasks (id, title, created_at, updated_at) VALUES (3, 'buy milk', 1, 1)").use { it.step() }
        v5.close()
        val v6 = helper.runMigrationsAndValidate(6, emptyList())
        fun text(sql: String): String = v6.prepare(sql).use { it.step(); it.getText(0) }
        assertEquals("typed", text("SELECT title FROM notes WHERE id = 2")); assertEquals("buy milk", text("SELECT title FROM tasks WHERE id = 3"))
        for (t in listOf("meetings", "meeting_speakers", "meeting_segments", "meeting_marks")) assertEquals(t, 0L, v6.prepare("SELECT COUNT(*) FROM $t").use { it.step(); it.getLong(0) })
        v6.close()
    }
}
