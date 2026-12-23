package app.talkto.ui

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import android.text.InputType
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.talkto.R
import app.talkto.gallery.LiveTypeTargetActivity
import app.talkto.ime.TalktoImeService
import app.talkto.speech.DemoSource
import app.talkto.speech.Microphone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The voice keyboard itself, chosen as the keyboard and typing into a real field. Emulator only: on a phone the keyboard is its owner's. */
@RunWith(AndroidJUnit4::class)
class KeyboardServiceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val context: Context = inst.targetContext
    private val ui: UiAutomation get() = inst.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private val id = "${context.packageName}/app.talkto.ime.TalktoImeService"
    private var before = ""
    private val fx = HomeFixture()   // puts the settings back
    private val real = TalktoImeService.micSource
    private lateinit var scenario: ActivityScenario<LiveTypeTargetActivity>

    private fun shell(cmd: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(cmd)).use { String(it.readBytes()).trim() }
    private fun until(what: String, ms: Long = 10_000, ok: () -> Boolean) { val end = System.currentTimeMillis() + ms; while (!ok()) { assertTrue("waited for: $what", System.currentTimeMillis() < end); Thread.sleep(50) } }

    @Before fun choose() {
        assumeTrue(Build.HARDWARE in setOf("ranchu", "goldfish"))
        ui.grantRuntimePermission(context.packageName, android.Manifest.permission.RECORD_AUDIO)
        before = shell("settings get secure default_input_method")
        app.talkto.ui.settings.SettingsRepository(context).language = "en"   // the pretend engine speaks English
        TalktoImeService.micSource = { _, _ -> DemoSource(speechMs = 1200, pauseMs = 1000) }
        ui.serviceInfo = ui.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        shell("settings put secure show_ime_with_hard_keyboard 1")   // the emulator has a keyboard of keys, and Android hides the one on the screen then
        shell("ime enable $id"); shell("ime set $id"); scenario = ActivityScenario.launch(LiveTypeTargetActivity::class.java)
    }
    @After fun putBack() {
        TalktoImeService.micSource = real; fx.close()
        if (before.isNotEmpty()) { scenario.close(); shell("ime set $before"); shell("ime disable $id"); shell("settings put secure show_ime_with_hard_keyboard 0") }
    }

    private fun key(label: Int): AccessibilityNodeInfo? {
        val name = context.getString(label)
        fun find(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? { if (n == null) return null; n.refresh(); if (n.contentDescription?.toString() == name) return n; for (i in 0 until n.childCount) find(n.getChild(i))?.let { return it }; return null }
        return ui.windows.filter { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }.firstNotNullOfOrNull { find(it.root) }
    }
    /** Taps the key once the keyboard has stopped sliding in. */
    private fun tap(label: Int) {
        val r = android.graphics.Rect(); val last = android.graphics.Rect()
        until(context.getString(label)) { last.set(r); key(label)?.getBoundsInScreen(r); Thread.sleep(150); !r.isEmpty && r == last }
        shell("input tap ${r.centerX()} ${r.centerY()}")
    }
    private fun imm(a: LiveTypeTargetActivity) = a.getSystemService(InputMethodManager::class.java)
    private fun open() { scenario.onActivity { it.first.requestFocus() }; until("the keyboard", 30_000) { scenario.onActivity { a -> if (key(R.string.ime_mic) == null) imm(a).showSoftInput(a.first, 0) }; Thread.sleep(200); key(R.string.ime_mic) != null } }
    private fun text(): String { var t = ""; scenario.onActivity { t = it.first.text.toString() }; return t }
    private fun kept() = context.databaseList().first { it.endsWith(".db") }.let { SQLiteDatabase.openDatabase(context.getDatabasePath(it).path, null, SQLiteDatabase.OPEN_READONLY).use { db -> db.rawQuery("SELECT count(*) FROM dictations WHERE origin = 'keyboard'", null).use { c -> c.moveToFirst(); c.getInt(0) } } }
    private fun speak() { tap(R.string.ime_mic); until("listening") { Microphone.busy }; Thread.sleep(2_000) }

    @Test fun an_app_that_restarts_the_input_does_not_end_your_sentence() {
        open(); speak()
        scenario.onActivity { imm(it).restartInput(it.first) }; Thread.sleep(600)
        assertTrue("still listening", Microphone.busy); assertTrue("and it says so", key(R.string.voice_stop) != null)
        tap(R.string.voice_stop)
        until("the words in the field") { text().isNotBlank() }; assertTrue(!Microphone.busy)
    }

    @Test fun words_said_before_the_keyboard_went_away_are_kept_and_it_starts_again() {
        open(); speak(); val had = kept()
        scenario.onActivity { imm(it).hideSoftInputFromWindow(it.first.windowToken, 0) }
        until("the microphone is given back") { !Microphone.busy }; until("the words in History") { kept() == had + 1 }
        assertEquals("nothing typed into a field nobody is in", "", text())
        open(); speak(); tap(R.string.voice_stop); until("the next words in the field") { text().isNotBlank() }
    }

    @Test fun another_keyboard_is_chosen_in_the_middle_of_a_sentence() {
        open(); speak(); val had = kept()
        shell("ime set $before")   // Android ends this service with the keyboard still open
        until("the microphone is given back") { !Microphone.busy }; until("the words in History") { kept() == had + 1 }
    }

    @Test fun enter_and_delete_do_what_the_field_expects() {
        var sent = 0
        scenario.onActivity { a -> a.first.imeOptions = EditorInfo.IME_ACTION_SEND; a.first.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE; a.first.setOnEditorActionListener { _, _, _ -> sent++; true }; a.first.setText("ok \uD83D\uDE00"); a.first.setSelection(a.first.text.length) }
        open(); tap(R.string.ime_backspace); until("the whole emoji gone") { text() == "ok " }
        tap(R.string.ime_enter); until("a new line") { text() == "ok \n" }; assertEquals("nothing was sent", 0, sent)
    }
}
