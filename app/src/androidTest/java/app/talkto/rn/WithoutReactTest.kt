package app.talkto.rn

import android.content.Intent
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.talkto.TalktoApp
import app.talkto.bubble.BubbleService
import app.talkto.gallery.LiveTypeTargetActivity
import app.talkto.tasks.RescheduleReceiver
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The keyboard, the floating orb and the receivers live in the same process and must not load React Native. Run this class alone: another test may have opened the window. */
@RunWith(AndroidJUnit4::class)
class WithoutReactTest {
    private val app = ApplicationProvider.getApplicationContext<TalktoApp>()

    private fun shell(cmd: String) = ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd)).use { String(it.readBytes()).trim() }
    private fun until(what: String, ok: () -> Boolean) { val end = System.currentTimeMillis() + 15_000; while (!ok()) { check(System.currentTimeMillis() < end) { "waited for: $what" }; Thread.sleep(100) } }
    private fun noReact() {
        assertFalse(ReactRuntime.loaded)
        assertFalse(File("/proc/self/maps").readLines().any { "libreactnative" in it || "librnskia" in it || "libhermes" in it })
    }

    @Test fun a_process_without_a_window_has_no_react_native() {
        app.sendBroadcast(Intent(app, RescheduleReceiver::class.java)); Thread.sleep(2_000)   // by name and without an action: Android refuses system broadcasts from an app
        noReact()
    }

    @Test fun the_voice_keyboard_has_no_react_native() {
        assumeTrue("emulator only: it changes the keyboard", Build.HARDWARE in setOf("ranchu", "goldfish"))
        val id = "${app.packageName}/app.talkto.ime.TalktoImeService"
        val before = shell("settings get secure default_input_method")
        shell("settings put secure show_ime_with_hard_keyboard 1"); shell("ime enable $id"); shell("ime set $id")
        try {
            ActivityScenario.launch(LiveTypeTargetActivity::class.java).use { s ->
                s.onActivity { a -> a.first.requestFocus(); a.window.insetsController?.show(android.view.WindowInsets.Type.ime()) }
                until("the keyboard") { "mInputShown=true" in shell("dumpsys input_method") }
                Thread.sleep(1_000); noReact()
            }
        } finally { shell("ime set $before"); shell("ime disable $id"); shell("settings put secure show_ime_with_hard_keyboard 0") }
    }

    @Test fun the_floating_orb_has_no_react_native() {
        assumeTrue("emulator only: it grants the overlay permission", Build.HARDWARE in setOf("ranchu", "goldfish"))
        shell("appops set ${app.packageName} SYSTEM_ALERT_WINDOW allow")
        try {
            BubbleService.start(app)
            until("the orb's window") { Regex("Window\\{[^}]*${app.packageName}[^}]*\\}[^\\n]*(\\n[^\\n]*){0,6}?APPLICATION_OVERLAY").containsMatchIn(shell("dumpsys window windows")) }
            Thread.sleep(1_000); noReact()
        } finally { BubbleService.stop(app); shell("appops set ${app.packageName} SYSTEM_ALERT_WINDOW default") }
    }
}
