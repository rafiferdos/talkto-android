package app.talkto.data

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import app.talkto.model.Note
import app.talkto.model.NoteKind
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** A clock the test moves by hand, so ordering never depends on how fast the emulator is. */
class TestClock(private var now: Instant = Instant.parse("2026-12-12T10:00:00Z")) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId?): Clock = this
    override fun instant(): Instant = now
    fun advance(d: Duration) { now = now.plus(d) }
}

val context: Context get() = ApplicationProvider.getApplicationContext()

fun inMemoryDb(): TalktoDatabase =
    Room.inMemoryDatabaseBuilder<TalktoDatabase>(context).setDriver(BundledSQLiteDriver()).build()

/** A new note with a title and body (the desktop tests' `N(...)`). */
fun n(title: String, body: String = "", kind: NoteKind = NoteKind.Text, clock: TestClock? = null): Note =
    Note.blank(kind, clock?.instant() ?: Instant.now()).copy(title = title, body = body)

/** assertThrows for suspend code: `runTest` cannot be nested inside the plain assertThrows lambda. */
suspend inline fun <reified T : Throwable> assertThrowsSuspend(crossinline block: suspend () -> Unit) {
    try {
        block()
    } catch (e: Throwable) {
        if (e is T) return
        throw e
    }
    org.junit.Assert.fail("expected ${T::class.java.simpleName}")
}
