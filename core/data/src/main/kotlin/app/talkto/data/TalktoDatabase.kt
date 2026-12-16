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
    entities = [NoteRow::class, NoteItemRow::class, LabelRow::class, NoteLabelRow::class, NoteImageRow::class, DictationRow::class, WordRow::class, TaskRow::class],
    version = 4,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4, spec = Migration3To4::class)],   // 2: dictations gained enrich_text and origin; 3: notes gained body_html; 4: notes gained model and language, new tasks table
)
abstract class TalktoDatabase : RoomDatabase() {
    abstract fun notes(): NoteDao
    abstract fun dictations(): DictationDao
    abstract fun tasks(): TaskDao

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
