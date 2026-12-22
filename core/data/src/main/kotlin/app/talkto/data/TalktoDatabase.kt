package app.talkto.data

import android.content.Context
import androidx.room3.AutoMigration
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.migration.AutoMigrationSpec
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver

@Database(
    entities = [NoteRow::class, NoteItemRow::class, LabelRow::class, NoteLabelRow::class, NoteImageRow::class, DictationRow::class, WordRow::class, TaskRow::class,
        ProjectRow::class, SectionRow::class, TaskLabelRow::class, TaskLabelLink::class, CommentRow::class, ReminderRow::class, ActivityRow::class,
        MeetingRow::class, MeetingSpeakerRow::class, MeetingSegmentRow::class, MeetingMarkRow::class],
    version = 6,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4, spec = Migration3To4::class), AutoMigration(from = 4, to = 5, spec = Migration4To5::class), AutoMigration(from = 5, to = 6)],   // 2: dictations gained enrich_text and origin; 3: notes gained body_html; 4: notes gained model and language, new tasks table; 5: projects, sections, labels, sub-tasks, comments, reminders, activity
)
abstract class TalktoDatabase : RoomDatabase() {
    abstract fun notes(): NoteDao
    abstract fun dictations(): DictationDao
    abstract fun tasks(): TaskDao
    abstract fun meetings(): MeetingDao

    companion object {
        const val FILE_NAME = "talkto.db"

        /** The app's database: the bundled SQLite driver, so every phone runs the same SQLite as the tests do. */
        fun open(context: Context, name: String = FILE_NAME): TalktoDatabase =
            Room.databaseBuilder<TalktoDatabase>(context, name).setDriver(BundledSQLiteDriver()).build()
    }
}

/** 3 to 4: a note's speech model is the one its dictation was made with. */
internal class Migration3To4 : AutoMigrationSpec {
    override suspend fun onPostMigrate(connection: SQLiteConnection) {
        connection.prepare("UPDATE notes SET model = (SELECT d.model FROM dictations d WHERE d.id = notes.source_dictation_id) WHERE source_dictation_id IS NOT NULL").use { it.step() }
    }
}

/**
 * 4 to 5: the Inbox row, priorities as weights (0.7 had 0 normal, 1 important, 2 urgent; p1 is now 3), and each step of a task made a sub-task.
 * The old `steps` column stays, emptied.
 */
internal class Migration4To5 : AutoMigrationSpec {
    override suspend fun onPostMigrate(connection: SQLiteConnection) {
        fun run(sql: String) = connection.prepare(sql).use { it.step() }
        run("INSERT OR IGNORE INTO projects (id, name, color, favorite, archived, parent_id, view, sort) VALUES (1, 'Inbox', 'grey', 0, 0, NULL, 'list', 0)")
        run("UPDATE tasks SET priority = CASE priority WHEN 2 THEN 3 WHEN 1 THEN 2 ELSE 0 END")
        val steps = mutableListOf<Triple<Long, String, Pair<Long, Long?>>>()   // parent id, the JSON, (created, done)
        connection.prepare("SELECT id, steps, created_at, done_at FROM tasks WHERE steps != '[]'").use {
            while (it.step()) steps += Triple(it.getLong(0), it.getText(1), it.getLong(2) to (if (it.isNull(3)) null else it.getLong(3)))
        }
        for ((parent, json, times) in steps) {
            val list = runCatching { kotlinx.serialization.json.Json.decodeFromString<List<String>>(json) }.getOrDefault(emptyList())
            list.forEachIndexed { i, title ->
                connection.prepare("INSERT INTO tasks (title, parent_id, created_at, updated_at, done_at, sort) VALUES (?, ?, ?, ?, ?, ?)").use { st ->
                    st.bindText(1, title); st.bindLong(2, parent); st.bindLong(3, times.first); st.bindLong(4, times.first)
                    val done = times.second
                    if (done == null) st.bindNull(5) else st.bindLong(5, done)
                    st.bindLong(6, i + 1L)
                    st.step()
                }
            }
        }
        run("UPDATE tasks SET steps = '[]'")
    }
}
