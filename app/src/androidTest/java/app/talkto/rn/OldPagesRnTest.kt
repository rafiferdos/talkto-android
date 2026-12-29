package app.talkto.rn

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A page that is still Compose, inside the React Native window. */
@RunWith(AndroidJUnit4::class)
class OldPagesRnTest {
    @get:Rule val rn = RnRule()

    /** A closed page that stayed composed took every later Back for itself. */
    @Test fun back_still_works_after_several_old_pages() {
        rn.open()
        for ((button, shows) in listOf("drawer-settings" to "settings-search", "open-meetings" to "old-page", "drawer-models" to "models-front", "drawer-history" to "history-search")) {
            if (button.startsWith("drawer-")) { rn.see("notes-grid"); rn.tap("home-menu") }; rn.tap(button); rn.see(shows); Thread.sleep(1_000)
            rn.device.pressBack(); rn.see("home")
        }
    }
}
