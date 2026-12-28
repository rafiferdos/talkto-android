package app.talkto.rn

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A page that is still Compose, inside the React Native window. */
@RunWith(AndroidJUnit4::class)
class OldPagesRnTest {
    @get:Rule val rn = RnRule()

    @Test fun typing_in_an_old_note_is_kept_after_back() {
        val words = "kept after back ${System.currentTimeMillis()}"
        rn.open(); rn.tap("new-text")
        rn.tap("editor-body"); rn.type(words)
        rn.device.pressBack(); rn.see("home")
        val found = runBlocking { rn.deps.notes().all() }.filter { it.body == words }
        found.forEach { runBlocking { rn.deps.notes().deletePermanently(it.id) } }
        assertEquals("notes with the typed words", 1, found.size)
    }

    /** A closed page that stayed composed took every later Back for itself. */
    @Test fun back_still_works_after_several_old_pages() {
        rn.open()
        for ((button, shows) in listOf("drawer-settings" to "settings-search", "open-meetings" to "old-page", "drawer-models" to "models-front", "drawer-history" to "history-search")) {
            if (button.startsWith("drawer-")) { rn.see("notes-grid"); rn.tap("home-menu") }; rn.tap(button); rn.see(shows); Thread.sleep(1_000)
            rn.device.pressBack(); rn.see("home")
        }
    }
}
