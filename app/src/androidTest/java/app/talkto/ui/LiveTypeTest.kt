package app.talkto.ui

import android.app.UiAutomation
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.talkto.bubble.FieldRef
import app.talkto.bubble.InsertResult
import app.talkto.bubble.KeyboardWatch
import app.talkto.bubble.LiveTyper
import app.talkto.data.DictationRepository
import app.talkto.gallery.LiveTypeTargetActivity
import app.talkto.model.NoteFilter
import app.talkto.speech.DemoSource
import app.talkto.speech.FakeSpeechEngine
import app.talkto.speech.ModelStore
import app.talkto.voice.Origin
import app.talkto.voice.VoiceController
import app.talkto.voice.VoiceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Live type end to end on the emulator: the real accessibility service types into a real EditText, the fake engine speaks through a pretend
 * voice. The service is switched on through the shell, the way a user would in Settings. Nothing here presses Send; there is no Send.
 */
@RunWith(AndroidJUnit4::class)
class LiveTypeTest {
    private val fx = HomeFixture()
    private val dict = DictationRepository(fx.db)
    private val script = listOf("hello there my friend", "this is live typing")
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val service = "${fx.context.packageName}/app.talkto.bubble.KeyboardWatchService"

    private fun shell(cmd: String) {
        // the default UiAutomation silences accessibility services while it is connected
        val fd = inst.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(cmd)
        android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes() }
    }

    /** What the phone had on before (the user's own services): added to, never replaced, and put back. */
    private val before = android.provider.Settings.Secure.getString(fx.context.contentResolver, "enabled_accessibility_services").orEmpty()

    @Before fun enable() {
        shell("settings put secure enabled_accessibility_services ${listOf(before, service).filter { it.isNotEmpty() }.joinToString(":")}")
        shell("settings put secure accessibility_enabled 1")
        runBlocking { withTimeout(10_000) { while (KeyboardWatch.service == null) delay(100) } }
    }

    @After fun disable() { shell(if (before.isEmpty()) "settings delete secure enabled_accessibility_services" else "settings put secure enabled_accessibility_services $before"); fx.close() }

    private fun controller() = VoiceController(fx.context, fx.repo, dict, fx.files, FakeSpeechEngine(script = script, pauseMs = 40), ModelStore(fx.context)).also {
        it.sourceFactory = { DemoSource(speechMs = 1200, pauseMs = 1000) }
        it.origin = Origin.LiveType
    }

    private suspend fun VoiceController.untilDone() = withTimeout(30_000) { state.first { it is VoiceState.Done || it is VoiceState.Failed } }
    private suspend fun fieldFocused(): FieldRef = withTimeout(10_000) { var r: FieldRef?; while (KeyboardWatch.focusedField().also { r = it } == null) delay(100); r!! }

    @Test fun phrases_are_typed_one_by_one_and_done_does_not_type_them_again() {
        ActivityScenario.launch(LiveTypeTargetActivity::class.java).use { sc ->
            sc.onActivity { it.first.requestFocus() }
            var text = { var t = ""; sc.onActivity { t = it.first.text.toString() }; t }
            runBlocking {
                val field = fieldFocused()
                val c = controller()
                val typer = LiveTyper(field) { _, _ -> error("focus did not move") }
                val job = launch(Dispatchers.Default) { c.live.collect { typer.onLive(it) } }
                c.beginRecording()
                val seen = LinkedHashSet<String>()
                withTimeout(30_000) { while (text() != "Hello there my friend this is live typing") { seen += text(); delay(30) } }
                assertTrue("the first phrase was alone in the field for a while: $seen", "Hello there my friend" in seen)
                c.stop()
                val done = c.untilDone()
                assertTrue("$done", done is VoiceState.Done)
                assertEquals(Origin.LiveType, (done as VoiceState.Done).origin)
                assertNull("Done has nothing left to copy or type", typer.finish(c.live.value, c.lastText))
                assertEquals("Hello there my friend this is live typing", text())
                assertEquals("no note, only the history row", 0, fx.repo.query(NoteFilter()).size)
                assertEquals("livetype", dict.search(null).single().origin)
                job.cancel()
            }
        }
    }

    @Test fun when_focus_moves_typing_stops_and_the_rest_is_handed_over() {
        ActivityScenario.launch(LiveTypeTargetActivity::class.java).use { sc ->
            sc.onActivity { it.first.requestFocus() }
            runBlocking {
                val field = fieldFocused()
                val c = controller()
                var rest = ""; var moves = 0
                val typer = LiveTyper(field) { r, first -> rest = r; if (first) moves++ }
                val job = launch(Dispatchers.Default) { c.live.collect { typer.onLive(it) } }
                c.beginRecording()
                withTimeout(30_000) { while (c.live.value.segments.isEmpty()) delay(30) }
                delay(500)   // the first phrase is typed
                sc.onActivity { it.second.requestFocus() }
                withTimeout(30_000) { while (rest.isEmpty()) delay(30) }
                c.stop(); c.untilDone()
                typer.finish(c.live.value, c.lastText)
                var a = ""; var b = ""
                sc.onActivity { a = it.first.text.toString(); b = it.second.text.toString() }
                assertEquals("Hello there my friend", a)
                assertEquals("", b)
                assertEquals("this is live typing", rest)
                assertEquals(1, moves)
                job.cancel()
            }
        }
    }

    @Test fun a_password_field_is_never_typed_into() {
        ActivityScenario.launch(LiveTypeTargetActivity::class.java).use { sc ->
            sc.onActivity { it.secret.requestFocus() }
            runBlocking {
                withTimeout(10_000) { while (KeyboardWatch.insert("") != InsertResult.Password) delay(100) }
                assertNull(KeyboardWatch.focusedField())
                assertEquals(InsertResult.Password, KeyboardWatch.insert("secret"))
                var t = "x"; sc.onActivity { t = it.secret.text.toString() }
                assertEquals("", t)
            }
        }
    }
}
