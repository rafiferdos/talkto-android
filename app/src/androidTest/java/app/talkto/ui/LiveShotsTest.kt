package app.talkto.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.design.LocalReducedMotion
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeSettings
import app.talkto.model.LiveSegment
import app.talkto.model.LiveTranscript
import app.talkto.model.OrbLook
import app.talkto.ui.live.LiveContent
import app.talkto.voice.VoiceState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Not a check: saves screenshots of the paused live page (pencil, pending, editing) to the app's external files folder, for docs/screenshots/0.7/p5. */
@RunWith(AndroidJUnit4::class)
class LiveShotsTest {
    @get:Rule val compose = createComposeRule()
    private val fx = HomeFixture()
    private val live = LiveTranscript(listOf(
        LiveSegment.of("I am so angry about the bill", "[Angry]I am so angry about the bill[/Angry]"),
        LiveSegment.of("the weather is fine today", "the weather is fine today"),
        LiveSegment.of("I miss the old days a lot", "[Sad]I miss the old days a lot[/Sad]"),
    ))

    private fun show(pending: Int) = compose.setContent {
        TalktoTheme(ThemeSettings(dynamicColor = false)) {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                LiveContent(VoiceState.Recording(41, 0f, paused = true), live, 44f, {}, OrbLook.paletteOf("siri"), false, false, {}, {}, {}, {}, {}, {}, {}, pending = pending)
            }
        }
    }

    private fun save(name: String) {
        compose.waitForIdle(); Thread.sleep(400)
        val dir = fx.context.getExternalFilesDir(null)!!.also { it.mkdirs() }
        File(dir, "p5-$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun paused_with_the_pencil() { show(0); save("paused") }
    @Test fun paused_while_sentences_are_pending() { show(1); save("pending") }
    @Test fun editing() { show(0); compose.onNodeWithTag("live-edit").performClick(); save("editing") }
}
