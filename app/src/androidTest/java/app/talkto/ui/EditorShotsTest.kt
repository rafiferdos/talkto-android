package app.talkto.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeSettings
import app.talkto.ui.editor.EditorScreen
import app.talkto.ui.editor.EditorViewModel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Not a check: saves screenshots of the editor with the tone lens on and off to the app's external files folder, for docs/screenshots (see docs/plans/0.7-progress.md). */
@RunWith(AndroidJUnit4::class)
class EditorShotsTest {
    @get:Rule val compose = createComposeRule()
    private val fx = HomeFixture()

    @Test fun editor_with_the_lens_on_and_off() {
        val n = fx.note("Monday, the dentist", "I am so angry about the bill. The weather is fine today and I took a walk. I miss the old days a lot, and I typed this last sentence myself.") {
            copy(audioPath = "audio/x.wav", model = "kitten-asr-small-enhanced", tone = "Angry",
                enrichText = "[Angry]I am so angry about the bill.[/Angry] The weather is fine today and I took a walk. [Sad]I miss the old days a lot,[/Sad] and")
        }
        val v = EditorViewModel(fx.repo, fx.files, fx.context, SavedStateHandle(mapOf("id" to n.id, "kind" to "Text", "label" to "")), fx.controller)
        compose.setContent { TalktoTheme(ThemeSettings(dynamicColor = false)) { CompositionLocalProvider(LocalFileStore provides fx.files) { EditorScreen(onBack = {}, vm = v) } } }
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("editor-tone-layer")).fetchSemanticsNodes().isNotEmpty() }
        Thread.sleep(600); compose.waitForIdle()
        save("lens-on")
        compose.onNodeWithTag("editor-view-tones").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("editor-view-plain")).fetchSemanticsNodes().isNotEmpty() }
        Thread.sleep(600); compose.waitForIdle()
        save("lens-off")
    }

    private fun save(name: String) {
        val dir = fx.context.getExternalFilesDir(null)!!.also { it.mkdirs() }
        File(dir, "p3-$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
