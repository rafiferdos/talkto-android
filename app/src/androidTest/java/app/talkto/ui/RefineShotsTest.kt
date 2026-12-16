package app.talkto.ui

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.talkto.cleanup.CleanupService
import app.talkto.cleanup.LocalCleanup
import app.talkto.cleanup.UnavailableLocalCleanup
import app.talkto.data.DictationRepository
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeSettings
import app.talkto.model.CleanupHardware
import app.talkto.model.CleanupModel
import app.talkto.model.CleanupModels
import app.talkto.model.RefineStyle
import app.talkto.refine.RefineSheet
import app.talkto.refine.RefineViewModel
import app.talkto.refine.Refiner
import app.talkto.speech.CleanupPacks
import app.talkto.speech.FakeSpeechEngine
import app.talkto.speech.ModelStore
import app.talkto.ui.settings.SettingsRepository
import org.junit.After
import org.junit.Test
import org.junit.Rule
import org.junit.runner.RunWith
import java.io.File

/** Not a check: saves screenshots of the Refine sheet (list, preview with the word diff, no AI set up) to the app's external files folder, for docs/screenshots. */
@RunWith(AndroidJUnit4::class)
class RefineShotsTest {
    @get:Rule val compose = createComposeRule()
    private val fx = HomeFixture()
    private val settings = SettingsRepository(fx.context)
    private val rulesBefore = app.talkto.model.ToneRules.current
    private val totalBefore = CleanupHardware.totalMb
    private val root = File(fx.context.cacheDir, "refine-shots-${System.nanoTime()}")

    @After fun tearDown() { settings.refineStyles = emptyList(); CleanupHardware.totalMb = totalBefore; app.talkto.model.ToneRules.current = rulesBefore; fx.close(); root.deleteRecursively() }

    private fun refiner(ready: Boolean): Refiner {
        CleanupHardware.totalMb = 12_000
        val store = ModelStore(fx.context, root)
        val m = CleanupModels.pick(12_000, "en")
        if (ready) File(store.packDir(CleanupPacks.idOf(m))!!, m.file).apply { parentFile!!.mkdirs(); writeText("stand-in") }
        val local = if (!ready) UnavailableLocalCleanup else object : LocalCleanup {
            override val available = true
            override suspend fun run(model: CleanupModel, modelFile: File, prompt: String, text: String, outputBudget: Int?, jsonSchema: String?) = "I think we should meet on Tuesday at three and bring the budget numbers."
        }
        settings.cleanupSource = "device"; settings.cleanupModel = "auto"
        return Refiner(FakeSpeechEngine(), store, fx.files, DictationRepository(fx.db), CleanupService(settings, store, local), settings, fx.context)
    }

    private fun show(r: Refiner) {
        settings.refineStyles = listOf(RefineStyle("a", "Boss", "💼", "Write it so a manager can read it in ten seconds."), RefineStyle("b", "Kid", "🧒", "Explain it to a ten year old."))
        compose.setContent { TalktoTheme(ThemeSettings(dynamicColor = false)) { RefineSheet("um so i think we should uh meet on tuesday at three and bring the the budget numbers", "audio/x.wav", "Title", true, true, {}, {}, onHearAgain = {}, vm = RefineViewModel(r)) } }
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("refine-sheet")).fetchSemanticsNodes().isNotEmpty() }
        Thread.sleep(700)
    }

    private fun shot(name: String) {
        val dir = fx.context.getExternalFilesDir(null)!!.also { it.mkdirs() }
        File(dir, "p6-$name.png").outputStream().use { InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun list_and_preview() {
        show(refiner(true)); shot("list")
        compose.onNodeWithTag("refine-action-polish").performClick()
        compose.waitUntil(8_000) { compose.onAllNodes(hasTestTag("refine-diff")).fetchSemanticsNodes().isNotEmpty() }
        Thread.sleep(500); shot("preview")
    }

    @Test fun no_ai_set_up() { show(refiner(false)); shot("not-ready") }
}
