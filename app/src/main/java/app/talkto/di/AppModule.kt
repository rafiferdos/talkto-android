package app.talkto.di

import android.content.Context
import app.talkto.data.BackupRepository
import app.talkto.data.DictationRepository
import app.talkto.data.NoteRepository
import app.talkto.data.TalktoDatabase
import app.talkto.data.TaskRepository
import app.talkto.model.FileStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton fun database(@ApplicationContext c: Context): TalktoDatabase = TalktoDatabase.open(c)
    @Provides @Singleton fun notes(db: TalktoDatabase): NoteRepository = NoteRepository(db)
    @Provides @Singleton fun dictations(db: TalktoDatabase): DictationRepository = DictationRepository(db)
    @Provides @Singleton fun tasks(db: TalktoDatabase): TaskRepository = TaskRepository(db)
    @Provides @Singleton fun meetings(db: TalktoDatabase): app.talkto.data.MeetingRepository = app.talkto.data.MeetingRepository(db)
    @Provides @Singleton fun backup(db: TalktoDatabase, n: NoteRepository, d: DictationRepository, t: TaskRepository, m: app.talkto.data.MeetingRepository): BackupRepository = BackupRepository(db, n, d, t, m)

    /** Pictures and recordings live under the app's private files folder, always referred to by relative path. */
    @Provides @Singleton fun files(@ApplicationContext c: Context): FileStore = FileStore(c.filesDir)
}
