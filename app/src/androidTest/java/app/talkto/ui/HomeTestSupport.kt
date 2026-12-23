package app.talkto.ui

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import app.talkto.data.NoteRepository
import app.talkto.data.TalktoDatabase
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeSettings
import app.talkto.model.FileStore
import app.talkto.model.Note
import app.talkto.model.NoteItem
import app.talkto.model.NoteKind
import app.talkto.ui.home.HomeScreen
import app.talkto.ui.home.HomeViewModel
import kotlinx.coroutines.runBlocking
import java.io.File

/** An in-memory notes database, a scratch file store and a real HomeViewModel over them: the same code path as the app, minus Hilt. */
class HomeFixture {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db: TalktoDatabase = Room.inMemoryDatabaseBuilder<TalktoDatabase>(context).setDriver(BundledSQLiteDriver()).build()
    val repo = NoteRepository(db)
    val files = FileStore(File(context.cacheDir, "home-test-${System.nanoTime()}").also { it.mkdirs() })
    val vm = HomeViewModel(repo, files, app.talkto.data.TaskRepository(db))
    /** A voice controller over the same database and files, with the scripted fake engine: what the editor watches for a recording that adds to its note. */
    val controller by lazy { app.talkto.voice.VoiceController(context, repo, app.talkto.data.DictationRepository(db), files, app.talkto.speech.FakeSpeechEngine(), app.talkto.speech.ModelStore(context)) }
    var opened: Long? = null
    var tasksOpened = false
    var created: Pair<NoteKind, String?>? = null

    fun note(title: String, body: String = "", kind: NoteKind = NoteKind.Text, build: Note.() -> Note = { this }): Note =
        runBlocking { repo.upsert(Note.blank(kind).copy(title = title, body = body).build()) }

    fun list(title: String, vararg items: String, done: Int = 0): Note =
        note(title, kind = NoteKind.List) { copy(items = items.mapIndexed { i, t -> NoteItem(0, t, i < done) }) }

    fun show(rule: ComposeContentTestRule) {
        rule.setContent {
            TalktoTheme(ThemeSettings(dynamicColor = false)) {
                CompositionLocalProvider(LocalFileStore provides files) {
                    HomeScreen(vm, onOpenNote = { opened = it }, onNewNote = { k, l -> created = k to l }, onEditLabels = {}, onTasks = { tasksOpened = true })
                }
            }
        }
    }

    /** Also writes the settings a test has just put back: the test process ends before the usual delayed write, and the app would keep the test's values. */
    /** The phone's own choices, as they were before the test: whatever it set, chose or queued is put back, also when it failed half-way. */
    private val kept = listOf("settings", "speech").associateWith { HashMap(context.getSharedPreferences(it, Context.MODE_PRIVATE).all) }
    @Suppress("UNCHECKED_CAST")
    fun close() {
        for ((p, all) in kept) context.getSharedPreferences(p, Context.MODE_PRIVATE).edit().clear().apply {
            for ((k, v) in all) when (v) { is String -> putString(k, v); is Int -> putInt(k, v); is Boolean -> putBoolean(k, v); is Long -> putLong(k, v); is Float -> putFloat(k, v); is Set<*> -> putStringSet(k, v as Set<String>) }
        }.commit()
        files.resolve("x").parentFile?.deleteRecursively() }
}

/** Throws a recording away and waits until the microphone is free again: it is given back in the background, and the next test would be refused. */
fun app.talkto.voice.VoiceController.drop() {
    discard(); val end = System.currentTimeMillis() + 5_000
    while (state.value is app.talkto.voice.VoiceState.Recording && System.currentTimeMillis() < end) Thread.sleep(10)
}

fun ComposeContentTestRule.waitForText(text: String, timeoutMs: Long = 5_000) =
    waitUntil(timeoutMs) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

fun ComposeContentTestRule.waitUntilGone(text: String, timeoutMs: Long = 5_000) =
    waitUntil(timeoutMs) { onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }
