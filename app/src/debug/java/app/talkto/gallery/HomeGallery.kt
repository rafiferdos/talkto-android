package app.talkto.gallery

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.talkto.data.NoteRepository
import app.talkto.data.TalktoDatabase
import app.talkto.data.TaskRepository
import app.talkto.model.FileStore
import app.talkto.model.Note
import app.talkto.model.NoteKind
import app.talkto.model.Task
import app.talkto.ui.LocalFileStore
import app.talkto.ui.home.HomeScreen
import app.talkto.ui.home.HomeViewModel
import kotlinx.coroutines.runBlocking
import java.io.File
import java.time.Instant

/** A note is stamped with the clock of the repository, so this one stands at the time the note should have. */
private class Then(var at: Instant = Instant.now()) : java.time.Clock() { override fun instant() = at; override fun getZone() = java.time.ZoneId.systemDefault(); override fun withZone(z: java.time.ZoneId) = this }

/** Home with [count] made-up notes in a database of its own, for looking at it and for measuring how it scrolls. */
@Composable
fun HomeGallery(count: Int) {
    val context = LocalContext.current
    val (vm, files) = remember { home(context, count) }
    CompositionLocalProvider(LocalFileStore provides files) { HomeScreen(vm, {}, { _, _ -> }, {}, onVoice = {}, onModels = {}, onSettings = {}, onHistory = {}, onWords = {}, onTasks = {}, onMeetings = {}) }
}

private fun home(context: Context, count: Int): Pair<HomeViewModel, FileStore> {
    val db = Room.inMemoryDatabaseBuilder<TalktoDatabase>(context).setDriver(BundledSQLiteDriver()).build()
    val clock = Then(); val notes = NoteRepository(db, clock); val tasks = TaskRepository(db); val files = FileStore(File(context.cacheDir, "home-gallery").also { it.mkdirs() })
    val say = listOf(
        "Paint for the hallway" to "Two coats of the warm white, and ask about the primer for the damp corner by the door.", "" to "Call the printer before noon.",
        "বাজারের তালিকা" to "চাল, ডাল, পেঁয়াজ আর সরিষার তেল। ফেরার পথে ওষুধের দোকান হয়ে আসতে হবে।", "Idea for the talk" to "Start with the broken lift. Everybody has waited for one, and nobody knows who to tell. Then show the sign we made, how many people used it in the first week, and what we changed after that. ".repeat(3),
        "Trip to the hills" to "Leave at six, breakfast on the road, back before dark.", "" to "The bus was late again and the driver would not say why.", "Garden" to "Tomatoes need a stake. The mint is taking over the whole bed.",
    )
    val tones = listOf(null, null, "Happy", null, "Excitement", "Annoyed", null, null, "Whispering", null, null)
    val now = System.currentTimeMillis()
    runBlocking {
        repeat(count) { i ->
            val (title, body) = say[i % say.size]; val tone = tones[i % tones.size]
            val at = Instant.ofEpochMilli(now - i * 5_400_000L - i / 6 * 43_200_000L)
            clock.at = at
            notes.upsert(Note.blank(NoteKind.Text).copy(title = title, body = body, pinned = i == 4 || i == 9, tone = tone, enrichText = tone?.let { "[$it] $body" }, audioPath = if (tone != null && count <= 40) "audio/$i.wav" else null, color = if (i % 13 == 6) "Blue" else "Default", labels = if (i % 5 == 0) listOf("home") else emptyList(), createdAt = at, updatedAt = at))
        }
        if (count > 0) { clock.at = Instant.ofEpochMilli(now - 60_000); notes.upsert(Note.blank(NoteKind.List).copy(title = "Before Friday", items = listOf("Send the invoice", "Fix the bike light", "Book the dentist").mapIndexed { i, t -> app.talkto.model.NoteItem(0, t, i == 0) }, createdAt = clock.at, updatedAt = clock.at)) }
        if (count > 0) repeat(3) { tasks.upsert(Task(0, "Task $it", dueAt = now + 60_000, dueHasTime = false)) }
    }
    return HomeViewModel(notes, files, tasks) to files
}
