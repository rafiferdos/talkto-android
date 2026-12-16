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
        autoMigrationSpecs = listOf(Migration3To4()),
    )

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
}
