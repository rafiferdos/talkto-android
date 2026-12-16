package app.talkto.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextDecoration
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
import app.talkto.refine.Refinement
import app.talkto.refine.Refiner
import app.talkto.speech.CleanupPacks
import app.talkto.speech.DemoSource
import app.talkto.speech.FakeSpeechEngine
import app.talkto.speech.KittenPacks
import app.talkto.speech.ModelStore
import app.talkto.ui.settings.SettingsRepository
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** 0.7 P6: the Refine sheet: quick actions, your own styles (create, use, reorder, delete), the spoken instruction, and the preview diff. */
@RunWith(AndroidJUnit4::class)
class RefineSheetTest {
    @get:Rule val compose = createComposeRule()
    @Before fun allowMicrophone() { InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(fx.context.packageName, android.Manifest.permission.RECORD_AUDIO) }
    private val fx = HomeFixture()
    private val settings = SettingsRepository(fx.context)
    private val rulesBefore = app.talkto.model.ToneRules.current
    private val totalBefore = CleanupHardware.totalMb

    /** What the fake on-phone model was asked: the instruction, the text, the token limit. */
    private class Call(val prompt: String, val text: String, val budget: Int?)
    private val calls = mutableListOf<Call>()
    private var reply: (Call) -> String? = { it.text }

    private val root = File(fx.context.cacheDir, "refine-models-${System.nanoTime()}")

    @After fun tearDown() {
        settings.refineStyles = emptyList(); settings.cleanupSource = "device"; settings.language = "en"
        CleanupHardware.totalMb = totalBefore; app.talkto.model.ToneRules.current = rulesBefore
        fx.close(); root.deleteRecursively()
    }

    /** A refiner whose cleanup model is a stand-in file in a scratch store, and whose speech model is the fake engine. */
    private fun refiner(ready: Boolean = true, said: String = "make it shorter please"): Refiner {
        CleanupHardware.totalMb = 12_000
        val store = ModelStore(fx.context, root)
        val m = CleanupModels.pick(12_000, "en")
        if (ready) File(store.packDir(CleanupPacks.idOf(m))!!, m.file).apply { parentFile!!.mkdirs(); writeText("stand-in for a model") }
        KittenPacks.all.first { it.engineId == "kitten-asr-small-enhanced" }.let { p -> File(root, p.folder).also { it.mkdirs() }.let { d -> p.sha256.keys.forEach { f -> File(d, f).writeText("x") } } }
        val local = if (!ready) UnavailableLocalCleanup else object : LocalCleanup {
            override val available = true
            override suspend fun run(model: CleanupModel, modelFile: File, prompt: String, text: String, outputBudget: Int?, jsonSchema: String?): String? {
                val c = Call(prompt, text, outputBudget); calls += c; return reply(c)
            }
        }
        settings.cleanupSource = "device"; settings.cleanupModel = "auto"
        return Refiner(FakeSpeechEngine(script = listOf(said), pauseMs = 0), store, fx.files, DictationRepository(fx.db), CleanupService(settings, store, local), settings, fx.context)
            .also { it.micSource = { DemoSource(speechMs = 1500, pauseMs = 200) } }
    }

    private val applied = mutableListOf<Refinement>()
    private var hearAgain = 0

    private val madeTasks = mutableListOf<String>()

    private fun show(r: Refiner, text: String = "um so i think we should go", audio: String? = null, canRewrite: Boolean = true, withTasks: Boolean = false) {
        compose.setContent {
            TalktoTheme(ThemeSettings(dynamicColor = false)) {
                RefineSheet(text, audio, "Title", true, canRewrite, { applied += it }, {}, onHearAgain = { hearAgain++ }, vm = RefineViewModel(r), onMakeTasks = if (withTasks) ({ madeTasks += it }) else null)
            }
        }
        compose.waitUntil(5_000) { exists("refine-sheet") }
    }

    private fun exists(tag: String) = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
    /** The sheet scrolls, so a row below the fold is brought into view first. */
    private fun tap(tag: String) = compose.onNodeWithTag(tag).performScrollTo().performClick()
    /** Items of the popup menu are not in the scrolling column. */
    private fun tapMenu(tag: String) = compose.onNodeWithTag(tag).performClick()
    private fun waitFor(tag: String, ms: Long = 8_000) = compose.waitUntil(ms) { exists(tag) }
    private fun id(): String = settings.refineStyles.single().id

    @Test fun a_quick_action_shows_what_changed_and_apply_hands_over_the_new_text() {
        reply = { "I think we should go" }
        show(refiner())
        tap("refine-action-shorter"); waitFor("refine-diff")
        assertTrue(calls.single().prompt.contains("filler"))
        // the diff: the removed words are struck through, the new word is underlined on a fill, nothing else is styled
        val text = compose.onNodeWithTag("refine-diff").fetchSemanticsNode().config[SemanticsProperties.Text].single()
        assertEquals("um so i I think we should go", text.text.replace(Regex(" +"), " ").trim())
        val struck = text.spanStyles.filter { it.item.textDecoration == TextDecoration.LineThrough }.map { text.text.substring(it.start, it.end).trim() }
        val added = text.spanStyles.filter { it.item.textDecoration == TextDecoration.Underline }.map { text.text.substring(it.start, it.end).trim() }
        assertEquals(listOf("um so i"), struck); assertEquals(listOf("I"), added)
        assertTrue(text.spanStyles.all { it.item.textDecoration != null })
        compose.onNodeWithTag("refine-preview").assertExists()
        tap("refine-apply"); compose.waitUntil(5_000) { applied.isNotEmpty() }
        assertEquals("I think we should go", applied.single().text); assertFalse(applied.single().undo)
        waitFor("refine-undo"); tapMenu("refine-undo")
        compose.waitUntil(5_000) { applied.size == 2 }
        assertTrue(applied[1].undo); assertEquals("um so i think we should go", applied[1].text)
    }

    @Test fun discard_leaves_the_note_alone_and_try_again_asks_the_model_again() {
        var n = 0
        reply = { if (++n == 1) "I think we should go." else "I think we should go now." }
        show(refiner())
        tap("refine-action-polish"); waitFor("refine-diff")
        tap("refine-retry"); compose.waitUntil(8_000) { calls.size == 2 }
        waitFor("refine-diff")
        tap("refine-discard")
        assertTrue(applied.isEmpty()); waitFor("refine-action-polish")
    }

    @Test fun a_style_can_be_created_used_and_deleted() {
        reply = { "I think we should meet." }
        show(refiner())
        assertFalse(exists("refine-style-save"))
        tap("refine-style-add")
        compose.onNodeWithTag("refine-style-save").assertIsNotEnabled()    // a name and an instruction are needed
        compose.onNodeWithTag("refine-style-name").performTextInput("Boss")
        compose.onNodeWithTag("refine-style-prompt").performTextInput("write it so a manager reads it fast")
        tap("refine-style-save")
        val s = settings.refineStyles.single()
        assertEquals("Boss", s.name); assertEquals("write it so a manager reads it fast", s.prompt); assertEquals(app.talkto.model.RefineStyles.DEFAULT_EMOJI, s.emoji)
        waitFor("refine-style-${s.id}")
        tap("refine-style-${s.id}"); waitFor("refine-diff")
        assertTrue(calls.single().prompt.contains("write it so a manager reads it fast")); assertEquals("um so i think we should go", calls.single().text)
        tap("refine-discard")
        waitFor("refine-style-menu-${s.id}"); tap("refine-style-menu-${s.id}"); compose.waitUntil(5_000) { exists("refine-style-delete-${s.id}") }
        tapMenu("refine-style-delete-${s.id}")
        compose.waitUntil(5_000) { !exists("refine-style-${s.id}") }
        assertTrue(settings.refineStyles.isEmpty())
    }

    @Test fun a_style_can_be_edited_and_the_edit_is_kept() {
        settings.refineStyles = listOf(RefineStyle("s1", "Boss", "🙂", "old words"))
        show(refiner())
        tap("refine-style-menu-s1"); compose.waitUntil(5_000) { exists("refine-style-edit-s1") }; tapMenu("refine-style-edit-s1")
        compose.waitUntil(5_000) { exists("refine-style-prompt") }
        compose.onNodeWithTag("refine-style-prompt").performTextInput(" and more")
        compose.waitUntil(5_000) { compose.onNodeWithTag("refine-style-prompt").fetchSemanticsNode().config[SemanticsProperties.EditableText].text.contains("and more") }
        compose.waitForIdle()
        // the first click can land while the field still holds focus and only moves it; click again until the style is saved
        repeat(3) { if (!settings.refineStyles.single().prompt.contains("and more")) { tap("refine-style-save"); runCatching { compose.waitUntil(1_500) { settings.refineStyles.single().prompt.contains("and more") } } } }
        try { compose.waitUntil(5_000) { settings.refineStyles.single().prompt.contains("and more") } } catch (e: Throwable) { throw AssertionError("styles now: ${settings.refineStyles}; editor open: ${exists("refine-style-prompt")}; save: ${compose.onAllNodes(hasTestTag("refine-style-save")).fetchSemanticsNodes().map { it.config }}; prompt: ${compose.onAllNodes(hasTestTag("refine-style-prompt")).fetchSemanticsNodes().map { it.config }}", e) }
        assertEquals("🙂", settings.refineStyles.single().emoji); assertEquals("s1", id())
    }

    @Test fun styles_can_be_moved_by_the_accessibility_actions_and_by_dragging() {
        settings.refineStyles = listOf("a", "b", "c").map { RefineStyle(it, "Style $it", "🙂", "do $it") }
        show(refiner())
        fun order() = settings.refineStyles.map { it.id }
        val actions = compose.onNodeWithTag("refine-style-a").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        compose.runOnUiThread { actions.first { it.label == "Move down" }.action() }
        compose.waitUntil(5_000) { order() == listOf("b", "a", "c") }
        // a long press on the handle, then a drag down by two rows
        compose.onNode(hasTestTag("refine-style-handle-b"), useUnmergedTree = true).performTouchInput {
            down(center); advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            moveBy(androidx.compose.ui.geometry.Offset(0f, 60.dp.toPx() * 2 + 10f)); up()
        }
        try { compose.waitUntil(5_000) { order() == listOf("a", "c", "b") } } catch (e: Throwable) { throw AssertionError("order now: ${order()}", e) }
    }

    @Test fun without_an_ai_model_the_rows_are_dimmed_and_say_where_to_set_one_up() {
        settings.refineStyles = listOf(RefineStyle("s1", "Boss", "🙂", "x"))
        show(refiner(ready = false))
        assertTrue(exists("refine-not-ready"))
        compose.onNodeWithTag("refine-action-polish").assertIsNotEnabled()
        compose.onNodeWithTag("refine-style-s1").assertIsNotEnabled()
        compose.onNodeWithTag("refine-run").assertIsNotEnabled()
        assertFalse(exists("refine-action-tasks"))        // no Tasks page wired in: the row is not offered
        assertTrue(calls.isEmpty())
    }

    @Test fun make_tasks_hands_the_text_to_the_tasks_page_and_closes_the_sheet() {   // 0.7 P8
        show(refiner(), text = "buy milk tomorrow", withTasks = true)
        tap("refine-action-tasks")
        compose.waitUntil(3_000) { madeTasks.isNotEmpty() }
        assertEquals(listOf("buy milk tomorrow"), madeTasks)
        assertTrue("no rewrite was asked of the model", calls.isEmpty())
    }

    @Test fun a_translation_asks_for_room_to_write_bangla_and_goes_to_the_right_language() {
        reply = { "আমি যাব" }
        show(refiner(), text = "I will go")
        tap("refine-action-translate"); waitFor("refine-diff")
        assertTrue(calls.single().prompt.contains("Bangla")); assertEquals(256, calls.single().budget)
    }

    @Test fun the_free_prompt_runs_what_you_type_and_the_mic_fills_it_from_your_voice() {
        reply = { "Um, so I think we should go." }
        show(refiner(said = "make it formal"))
        compose.onNodeWithTag("refine-run").assertIsNotEnabled()           // nothing to run yet
        tap("refine-mic")
        Thread.sleep(1_500)
        tap("refine-mic")
        compose.waitUntil(8_000) { compose.onNodeWithTag("refine-prompt").fetchSemanticsNode().config[SemanticsProperties.EditableText].text == "make it formal" }
        tap("refine-run"); waitFor("refine-diff")
        assertTrue(calls.single().prompt.contains("make it formal")); assertEquals("um so i think we should go", calls.single().text)
    }

    @Test fun a_failed_run_says_so_and_keeps_the_note() {
        reply = { null }
        show(refiner())
        tap("refine-action-polish"); waitFor("refine-error")
        assertTrue(applied.isEmpty())
    }

    @Test fun hear_again_is_a_link_to_the_model_sheet() {
        show(refiner(), audio = "audio/x.wav")
        assertTrue(exists("refine-hear")); tap("refine-hear"); assertEquals(1, hearAgain)
    }

    @Test fun a_checklist_offers_only_the_title() {
        show(refiner(), canRewrite = false)
        assertFalse(exists("refine-prompt")); assertFalse(exists("refine-action-polish")); assertTrue(exists("refine-title"))
    }
}
