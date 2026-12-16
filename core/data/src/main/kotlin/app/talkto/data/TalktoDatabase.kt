package app.talkto.data

import android.content.Context
import androidx.room3.AutoMigration
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver

@Database(
    entities = [NoteRow::class, NoteItemRow::class, LabelRow::class, NoteLabelRow::class, NoteImageRow::class, DictationRow::class, WordRow::class],
    version = 3,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],   // 2: dictations gained enrich_text and origin; 3: notes gained body_html
)
abstract class TalktoDatabase : RoomDatabase() {
    abstract fun notes(): NoteDao
    abstract fun dictations(): DictationDao

    companion object {
        const val FILE_NAME = "talkto.db"

        /** The app's database: the bundled SQLite driver, so every phone runs the same SQLite as the tests do. */
        fun open(context: Context, name: String = FILE_NAME): TalktoDatabase =
            Room.databaseBuilder<TalktoDatabase>(context, name).setDriver(BundledSQLiteDriver()).build()
    }
}
