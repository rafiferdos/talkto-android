package app.talkto.ui

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.data.DictationRepository
import app.talkto.design.TalktoTheme
import app.talkto.design.ToneParagraph
import app.talkto.design.ToneSentences
import app.talkto.design.ToneSpan
import app.talkto.model.InkStroke
import app.talkto.model.VoiceInk
import app.talkto.model.Wav
import app.talkto.speech.ModelStore
import app.talkto.speech.PcmSource
import app.talkto.speech.SherpaSpeechEngine
import app.talkto.ui.settings.SettingsRepository
import app.talkto.voice.VoiceController
import app.talkto.voice.VoiceState
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Voice ink: your voice as pen strokes from the first sound, which turn into the words where they stand. */
@RunWith(AndroidJUnit4::class)
class VoiceInkTest {
    @get:Rule val compose = createComposeRule()
    private val fx = HomeFixture()
    @After fun close() = fx.close()

    private fun strokes(n: Int): List<InkStroke> = VoiceInk().also { v -> repeat(n) { k -> repeat(8) { i -> v.feed(0.15f + 0.1f * ((i * 3 + k) % 4)) }; repeat(5) { v.feed(0.001f) } } }.list()
    private fun lit(): Int = compose.onNodeWithTag("ink-box").captureToImage().asAndroidBitmap().let { b -> val p = IntArray(b.width * b.height); b.getPixels(p, 0, b.width, 0, 0, b.width, b.height); p.count { it and 0xFF > 90 } }

    @Test fun ink_is_drawn_and_the_words_take_its_place() {
        var words by mutableStateOf(emptyList<ToneSpan>()); var ink by mutableStateOf(emptyList<InkStroke>())
        compose.mainClock.autoAdvance = false
        compose.setContent { TalktoTheme { Box(Modifier.fillMaxWidth().height(160.dp).background(Color.Black).testTag("ink-box")) { ToneParagraph(words, 24.sp, Color.White, ink = ink) } } }
        compose.mainClock.advanceTimeBy(100); assertTrue(lit() == 0)
        ink = strokes(5); compose.mainClock.advanceTimeBy(100); val drawn = lit(); assertTrue("ink is on screen", drawn > 200)
        words = listOf(ToneSpan("Please remind me to send", null, open = true)); ink = emptyList()
        compose.mainClock.advanceTimeByFrame(); compose.mainClock.advanceTimeBy(64); assertTrue("the ink is still there while the words are written over it", lit() > 200)
        compose.mainClock.advanceTimeBy(600); assertTrue(lit() > 200)
    }

    /** The first new word lands on the next line: the wipe then starts at the space that ended the line before, which stands right of that line's end (this closed the app on the X200). */
    @Test fun words_that_start_on_a_new_line_replace_their_ink() {
        var words by mutableStateOf(emptyList<ToneSpan>()); var ink by mutableStateOf(emptyList<InkStroke>()); var wide by mutableStateOf(120)
        compose.mainClock.autoAdvance = false
        compose.setContent { TalktoTheme { Box(Modifier.width(wide.dp).height(400.dp).background(Color.Black).testTag("ink-box")) { ToneParagraph(words, 32.sp, Color.White, ink = ink) } } }
        val said = listOf("That's", "right.", "Come", "on.", "Yes.", "Very", "well", "today")
        for (w in 120..360 step 24) for (n in 1 until said.size) for (open in listOf(false, true)) {
            wide = w; ink = strokes(3); words = listOf(ToneSpan(said.take(n).joinToString(" "), null, open = open)); compose.mainClock.advanceTimeBy(32); lit()
            words = listOf(ToneSpan(said.take(n + 1).joinToString(" "), null, open = open)); ink = emptyList(); compose.mainClock.advanceTimeBy(64); lit()
        }
    }

    /** The real thing from a cold start: a recorded voice, the downloaded model, what is on the card every 250 ms. Pictures: files/ink-<ms>.png, times in the log. */
    @Test fun a_cold_start_shows_ink_at_once_and_then_the_words() {
        val store = ModelStore(fx.context); val settings = SettingsRepository(fx.context)
        val before = Triple(store.selected, store.autoProfile, settings.language)
        assumeTrue(store.isInstalled("parakeet-v2"))
        store.autoProfile = "manual"; store.selected = "parakeet-v2"; settings.language = "en"
        val pcm = fx.context.assets.open("fixtures/tts-10s.wav").use { it.readBytes() }.drop(Wav.HEADER_SIZE).toByteArray()
        val engine = SherpaSpeechEngine(fx.context, store)
        val c = VoiceController(fx.context, fx.repo, DictationRepository(fx.db), fx.files, engine, store, settings).also {
            it.sourceFactory = { object : PcmSource {
                var at = 0
                override fun start() { at = 0 }
                override fun read(buf: ByteArray): Int { Thread.sleep(buf.size * 1000L / Wav.BYTES_PER_SECOND); buf.fill(0); val n = minOf(buf.size, pcm.size - at).coerceAtLeast(0); pcm.copyInto(buf, 0, at, at + n); at += n; return buf.size }
                override fun stop() = Unit
            } }
        }
        try {
            compose.mainClock.autoAdvance = false
            compose.setContent { TalktoTheme { val live by c.live.collectAsState(); val ink by c.ink.collectAsState(); Box(Modifier.fillMaxWidth().height(260.dp).background(Color(0xFF10131B)).padding(14.dp).testTag("ink-box")) { ToneSentences(live, 24.sp, Color.White, Modifier.fillMaxWidth(), fadeTop = false, ink = ink.strokes) } } }
            for (early in listOf(false, true)) {
                engine.unload(); Thread.sleep(700)
                if (early) { c.warm(); Thread.sleep(110) }   // the finger is on the orb for about a tenth of a second
                val t = System.currentTimeMillis(); var inkAt = -1L; var wordsAt = -1L; var shot = 0
                c.beginRecording()
                while (System.currentTimeMillis() - t < 6_000) {
                    Thread.sleep(25); compose.mainClock.advanceTimeBy(25)
                    val now = System.currentTimeMillis() - t
                    if (inkAt < 0 && c.ink.value.strokes.isNotEmpty()) inkAt = now
                    if (wordsAt < 0 && (c.live.value.partial.isNotEmpty() || !c.live.value.isEmpty)) wordsAt = now
                    if (early && now / 250 > shot) { shot = (now / 250).toInt(); compose.onNodeWithTag("ink-box").captureToImage().asAndroidBitmap().let { b -> File(fx.context.getExternalFilesDir(null), "ink-%04d.png".format(shot * 250)).outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } } }
                }
                Log.i("RealModel", "cold start, loading ${if (early) "from the touch" else "from the start of the recording"}: ink after $inkAt ms, first words after $wordsAt ms")
                assertTrue("ink after $inkAt ms", inkAt in 0..1_000); assertTrue(wordsAt > 0)
                c.discard(); while (c.state.value !is VoiceState.Idle) Thread.sleep(20)
            }
        } finally { store.selected = before.first; store.autoProfile = before.second; settings.language = before.third; engine.unload() }
    }
}
