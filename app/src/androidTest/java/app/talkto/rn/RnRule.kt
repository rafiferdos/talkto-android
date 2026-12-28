package app.talkto.rn

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import app.talkto.MainActivity
import app.talkto.gallery.TestDeps
import dagger.hilt.android.EntryPointAccessors
import org.junit.Assume.assumeTrue
import org.junit.rules.ExternalResource

/**
 * Drives the real window. The test runs in the app's process, so it reads and writes through the app's own repositories. A testID is the view's resource id.
 * It changes the app's real database, so it runs on the emulator only.
 */
class RnRule : ExternalResource() {
    val app: Context = ApplicationProvider.getApplicationContext()
    val deps: TestDeps by lazy { EntryPointAccessors.fromApplication(app, TestDeps::class.java) }
    val device: UiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    override fun before() {
        assumeTrue("emulator only", Build.SUPPORTED_ABIS.first() == "x86_64")
        Configurator.getInstance().waitForIdleTimeout = 0   // a moving orb is never idle, and every look would wait ten seconds for it
        device.executeShellCommand("settings put global hide_error_dialogs 1")   // the emulator's own services crash now and then, and their dialog would cover the app
        for (p in listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)) device.executeShellCommand("pm grant ${app.packageName} $p")
        deps.settings().onboarded = true   // on a fresh install the first-run page would stand in front of everything
    }

    fun open(intent: Intent = Intent(app, MainActivity::class.java)) { app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); see("home", 30_000) }
    fun see(id: String, ms: Long = 8_000): UiObject2 = checkNotNull(device.wait(Until.findObject(By.res(id)), ms)) { device.takeScreenshot(java.io.File(app.getExternalFilesDir(null), "missing-$id.png")); "no view with the id $id" }
    fun gone(id: String, ms: Long = 8_000) = check(device.wait(Until.gone(By.res(id)), ms) == true) { "$id is still there" }
    fun text(words: String, ms: Long = 8_000): UiObject2 = checkNotNull(device.wait(Until.findObject(By.textContains(words)), ms)) { "nobody says $words" }
    fun tap(id: String) = see(id).click()
    /** For a row further down: pinned notes come first, and only what is on the screen can be found. */
    fun scrollTo(id: String): UiObject2 { repeat(12) { device.findObject(By.res(id))?.let { return it }; device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight * 2 / 5, 24); device.waitForWindowUpdate(null, 400) }; return see(id, 500) }
    /** Types with the hardware keyboard, then puts the screen keyboard away. */
    fun type(words: String) { device.executeShellCommand("input text ${words.replace(" ", "%s")}"); // the keyboard may still be on its way up
        val end = System.currentTimeMillis() + 2_000; while (!keyboardOpen() && System.currentTimeMillis() < end) Thread.sleep(100)
        if (keyboardOpen()) device.pressBack() }
    /** Back out of a page: the first Back only puts the keyboard away when it is up. */
    fun leave() { if (keyboardOpen()) device.pressBack(); device.pressBack() }
    private fun keyboardOpen() = "mInputShown=true" in device.executeShellCommand("dumpsys input_method")
}
