package app.talkto.gallery

import app.talkto.data.DictationRepository
import app.talkto.model.FileStore
import app.talkto.data.NoteRepository
import app.talkto.data.TaskRepository
import app.talkto.ui.settings.SettingsRepository
import app.talkto.voice.VoiceController
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** What the React Native tests take from the running app. It is here and not in androidTest, because Hilt only knows the entry points the app itself was built with. */
@EntryPoint @InstallIn(SingletonComponent::class)
interface TestDeps { fun notes(): NoteRepository; fun voice(): VoiceController; fun tasks(): TaskRepository; fun settings(): SettingsRepository; fun dictations(): DictationRepository; fun files(): FileStore; fun taskCapture(): app.talkto.tasks.TaskCapture; fun reminderScheduler(): app.talkto.tasks.ReminderScheduler }
