package app.talkto.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.talkto.design.LocalReducedMotion
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeSettings
import app.talkto.speech.FakeSpeechEngine
import app.talkto.speech.KittenPacks
import app.talkto.speech.ModelMeasuring
import app.talkto.speech.ModelStore
import app.talkto.speech.SherpaPacks
import app.talkto.ui.models.ModelDownloads
import app.talkto.ui.models.ModelsScreen
import app.talkto.ui.models.ModelsViewModel
import app.talkto.ui.settings.SettingsRepository
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Not a check: saves screenshots of the Models page (English, Bangla, a download in progress, the details sheet) to the app's external files folder, for docs/screenshots. */
@RunWith(AndroidJUnit4::class)
class ModelsShotsTest {
    @get:Rule val compose = createComposeRule()
    private val fx = HomeFixture()
    private val settings = SettingsRepository(fx.context)
    private val root = File(fx.context.cacheDir, "models-shots-${System.nanoTime()}")
    private val store = ModelStore(fx.context, root)
    private val downloads = ModelDownloads(store)
    private val selectedBefore = store.selected
    private val languageBefore = settings.language

    @After fun tearDown() { store.selected = selectedBefore; settings.language = languageBefore; fx.close(); root.deleteRecursively() }

    private fun install(id: String) {
        val pack = (KittenPacks.all + SherpaPacks.all).first { it.engineId == id }
        for (name in pack.sha256.keys) File(store.packDir(id)!!, name).apply { parentFile!!.mkdirs(); writeText("stand-in") }
    }

    private fun show(language: String) {
        settings.language = language
        val vm = ModelsViewModel(store, downloads, settings, ModelMeasuring(fx.context, store, FakeSpeechEngine())).also { it.all.value = true }
        compose.setContent { TalktoTheme(ThemeSettings(dynamicColor = false)) { CompositionLocalProvider(LocalReducedMotion provides true) { ModelsScreen(onBack = {}, vm = vm) } } }
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("models-inuse")).fetchSemanticsNodes().isNotEmpty() }
        Thread.sleep(600)
    }

    private fun shot(name: String) {
        compose.waitForIdle(); Thread.sleep(300)
        val dir = fx.context.getExternalFilesDir(null)!!.also { it.mkdirs() }
        File(dir, "${if (name in P3) "p3" else "p10"}-$name.png").outputStream().use { InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val P3 = setOf("scores", "tiny", "search")

    private fun scrollTo(tag: String) { compose.onNodeWithTag("models-list").performScrollToNode(hasTestTag(tag)); Thread.sleep(300) }

    @Test fun front_page() {   // 1.1
        val total = app.talkto.model.CleanupHardware.totalMb; app.talkto.model.CleanupHardware.totalMb = 15_500
        val before = fx.context.getSharedPreferences("speech", android.content.Context.MODE_PRIVATE).getString("model_bn", null)
        try {
            settings.language = "auto"; install("kitten-asr-small-enhanced"); store.selected = "kitten-asr-small-enhanced"
            val vm = ModelsViewModel(store, downloads, settings, ModelMeasuring(fx.context, store, FakeSpeechEngine()))
            compose.setContent { TalktoTheme(ThemeSettings(dynamicColor = false)) { CompositionLocalProvider(LocalReducedMotion provides true) { ModelsScreen(onBack = {}, vm = vm) } } }
            compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("set-everyday")).fetchSemanticsNodes().isNotEmpty() }
            shot("front"); compose.onNodeWithTag("models-front").performScrollToNode(hasTestTag("models-all")); shot("front-jobs")
            compose.onNodeWithTag("job-english").performClick(); compose.waitUntil(3_000) { compose.onAllNodes(hasTestTag("job-sheet")).fetchSemanticsNodes().isNotEmpty() }; Thread.sleep(600); shot("front-sheet")
        } finally { app.talkto.model.CleanupHardware.totalMb = total; fx.context.getSharedPreferences("speech", android.content.Context.MODE_PRIVATE).edit().apply { if (before == null) remove("model_bn") else putString("model_bn", before) }.commit() }
    }

    @Test fun english_page() {
        install("kitten-asr-small-enhanced"); install("kitten-asr-tiny"); store.selected = "kitten-asr-small-enhanced"
        downloads.progress.value = mapOf("parakeet-v3" to 0.42f)
        show("en"); shot("english-top")
        scrollTo("model-card-parakeet-v3"); shot("english-download")
        scrollTo("models-section-small"); shot("english-small")
    }

    @Test fun bangla_page() {
        install("indic-bn"); store.selected = "indic-bn"
        show("bn"); shot("bangla-top")
        scrollTo("model-card-fastconformer-bn"); shot("bangla-fastconformer")
    }

    @Test fun phone_scores_tiny_and_search() {   // 0.8 P3
        val prefs = fx.context.getSharedPreferences("speech", android.content.Context.MODE_PRIVATE)
        val before = prefs.getString("measures", null)
        try {
            install("parakeet-v3"); store.selected = "parakeet-v3"
            store.saveMeasure("parakeet-v3", app.talkto.model.ModelMeasure(rtfx = 9.0, peakMb = 700, wer = 8.0, backend = "cpu"))
            show("en"); shot("scores")
            scrollTo("models-section-tiny"); shot("tiny")
            scrollTo("models-language-en"); scrollTo("models-search")
            compose.onNodeWithTag("models-search").performTextInput("moonshine"); Thread.sleep(800); shot("search")
        } finally { prefs.edit().putString("measures", before).commit() }
    }

    @Test fun details_sheet() {
        install("indic-bn")
        show("bn")
        scrollTo("model-open-indic-bn")
        compose.onNodeWithTag("model-open-indic-bn").performClick()
        compose.waitUntil(3_000) { compose.onAllNodes(hasTestTag("model-details-indic-bn")).fetchSemanticsNodes().isNotEmpty() }
        Thread.sleep(700); shot("details")
    }
}
