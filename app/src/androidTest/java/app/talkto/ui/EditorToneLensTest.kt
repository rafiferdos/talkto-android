package app.talkto.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.cleanup.CleanupService
import app.talkto.cleanup.UnavailableLocalCleanup
import app.talkto.data.DictationRepository
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeSettings
import app.talkto.model.Wav
import app.talkto.refine.Heard
import app.talkto.refine.RefineViewModel
import app.talkto.refine.Refiner
import app.talkto.speech.FakeSpeechEngine
import app.talkto.speech.KittenPacks
import app.talkto.speech.ModelStore
import app.talkto.ui.editor.EditorScreen
import app.talkto.ui.editor.EditorViewModel
import app.talkto.ui.editor.ModelSheet
import app.talkto.ui.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** 0.7 P3: one text with tone as a lens; the model chip and the "hear this again" sheet. */
@RunWith(AndroidJUnit4::class)
class EditorToneLensTest {
    @get:Rule val compose = createComposeRule()
    private val fx = HomeFixture()
    // Making a SettingsRepository sets the process-wide tone rules from the saved preference; leave them as they were for the tests that run after this one.
    private val rulesBefore = app.talkto.model.ToneRules.current
    @After fun tearDown() { fx.close(); app.talkto.model.ToneRules.current = rulesBefore }

    private val said = "I am so angry about this thing now"
    private val tagged = "[Angry]I am so angry about this thing now[/Angry]"

    private fun voiceNote(model: String?, enrich: String? = tagged) =
        fx.note("V", said) { copy(audioPath = "audio/x.wav", enrichText = enrich, tone = "Angry", model = model) }

    private fun vm(id: Long) = EditorViewModel(fx.repo, fx.files, fx.context, SavedStateHandle(mapOf("id" to id, "kind" to "Text", "label" to "")), fx.controller)

    private fun show(v: EditorViewModel) {
        compose.setContent { TalktoTheme(ThemeSettings(dynamicColor = false)) { CompositionLocalProvider(LocalFileStore provides fx.files) { EditorScreen(onBack = {}, vm = v) } } }
        compose.waitUntil(5_000) { v.state.value.loaded }
    }

    private fun exists(tag: String) = compose.onAllNodesWithTagCount(tag) > 0
    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTagCount(tag: String) = onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size

    @Test fun typing_with_the_lens_on_is_the_same_text_with_the_lens_off() {
        val n = voiceNote("kitten-asr-small-enhanced")
        val v = vm(n.id); show(v)
        compose.waitUntil(5_000) { exists("editor-view-tones") }        // the lens is on by default
        assertTrue(exists("editor-tone-layer"))
        compose.onNodeWithTag("editor-body").performTextInput(" and more")
        compose.waitUntil(5_000) { v.state.value.body.contains("and more") }
        compose.onNodeWithTag("editor-view-tones").performClick()       // lens off
        compose.waitUntil(5_000) { exists("editor-view-plain") }
        assertFalse(exists("editor-tone-layer"))
        compose.onNodeWithTag("editor-body").assertTextContains("and more", substring = true)
        compose.onNodeWithTag("editor-body").assertTextContains("I am so angry", substring = true)
        runBlocking { v.flush() }
        val saved = runBlocking(Dispatchers.IO) { fx.repo.get(n.id) }!!
        assertTrue(saved.body, saved.body.contains("and more"))
        assertEquals("Angry", saved.tone)                                // the words still carry the tone
        compose.onNodeWithTag("editor-view-plain").performClick()       // and back on: the same words, nothing doubled
        compose.waitUntil(5_000) { exists("editor-view-tones") }
        assertEquals(saved.body, v.state.value.body)
    }

    @Test fun a_colour_on_a_word_is_in_the_html_and_the_tone_is_not() {
        val n = voiceNote("kitten-asr-small-enhanced")
        val v = vm(n.id); show(v)
        compose.waitUntil(5_000) { exists("editor-tone-layer") }
        compose.onNodeWithTag("editor-format").performClick()
        compose.onNodeWithTag("editor-body").performTextInputSelection(TextRange(0, 1))
        compose.onNodeWithTag("format-colour").performScrollTo().performClick()
        compose.waitUntil(5_000) { exists("format-swatch-red") }
        compose.onNodeWithTag("format-swatch-red").performClick()
        compose.waitUntil(5_000) { v.state.value.bodyHtml?.contains("color") == true }
        val html = v.state.value.bodyHtml!!
        assertFalse(html, html.contains("background"))
        assertFalse(html, html.contains("😠") || html.contains("Angry"))
        runBlocking { v.flush() }
        val saved = runBlocking(Dispatchers.IO) { fx.repo.get(n.id) }!!
        assertTrue(saved.bodyHtml!!, saved.bodyHtml!!.contains("color") && !saved.bodyHtml!!.contains("background"))
        assertEquals(tagged, saved.enrichText)                           // the model's tags are untouched
    }

    @Test fun a_note_heard_by_a_model_without_tone_has_no_toggle() {
        val n = voiceNote("kitten-asr-tiny")                            // the Tiny model has no tone (ModelCatalog.tones = false)
        val v = vm(n.id); show(v)
        compose.waitForIdle(); Thread.sleep(800); compose.waitForIdle()
        assertFalse(exists("editor-view-tones")); assertFalse(exists("editor-view-plain")); assertFalse(exists("editor-tone-layer"))
        compose.onNodeWithTag("editor-body").assertTextContains("I am so angry", substring = true)
    }

    @Test fun a_plain_note_has_no_toggle() {
        val v = vm(fx.note("Plain", "nothing special").id); show(v)
        compose.waitForIdle(); Thread.sleep(500)
        assertFalse(exists("editor-view-tones")); assertFalse(exists("editor-view-plain"))
    }

    @Test fun a_voice_note_without_tags_has_no_toggle() {
        val v = vm(voiceNote("kitten-asr-small-enhanced", enrich = "just words here").id); show(v)
        compose.waitForIdle(); Thread.sleep(500)
        assertFalse(exists("editor-view-tones")); assertFalse(exists("editor-view-plain"))
    }

    @Test fun the_model_chip_is_only_on_a_note_with_a_recording() {
        val n = voiceNote("kitten-asr-small-enhanced")
        val v = vm(n.id); show(v)
        compose.waitUntil(5_000) { exists("editor-model-chip") }
        compose.onNodeWithTag("editor-model-chip").assertTextContains("Kitten Small")
    }

    @Test fun a_typed_note_has_no_model_chip() {
        val n = fx.note("Typed", "hello")
        val v = vm(n.id); show(v)
        compose.waitForIdle(); Thread.sleep(500)
        assertFalse(exists("editor-model-chip"))
    }

    @Test fun editing_the_words_moves_the_mood_with_them() {
        val n = fx.note("V", "$said. The weather is fine today.") { copy(audioPath = "audio/x.wav", enrichText = "[Angry]$said.[/Angry] The weather is fine today.", tone = "Angry", model = "kitten-asr-small-enhanced") }
        val v = vm(n.id); show(v)
        v.setRichBody("$said. The weather is fine today. And I typed this extra bit.", "<p>$said. The weather is fine today. And I typed this extra bit.</p>")
        runBlocking { v.flush() }
        assertEquals("Angry", runBlocking(Dispatchers.IO) { fx.repo.get(n.id) }!!.tone)
        v.setRichBody("Nothing of the first words is left here.", "<p>Nothing of the first words is left here.</p>")
        runBlocking { v.flush() }
        assertNull(runBlocking(Dispatchers.IO) { fx.repo.get(n.id) }!!.tone)
    }

    @Test fun hearing_again_with_another_model_replaces_the_text_and_undo_puts_it_back() {
        val n = voiceNote("kitten-asr-small-enhanced")
        val v = vm(n.id); show(v)
        v.applyModel("kitten-asr-tiny", Heard("plain words only", "plain words only", "plain words only"))
        compose.waitUntil(5_000) { !exists("editor-view-tones") && !exists("editor-view-plain") }   // Tiny hears no tone: no toggle
        runBlocking { v.flush() }
        val after = runBlocking(Dispatchers.IO) { fx.repo.get(n.id) }!!
        assertEquals("plain words only", after.body); assertEquals("kitten-asr-tiny", after.model)
        assertEquals("<p>plain words only</p>", after.bodyHtml); assertEquals("plain words only", after.enrichText)
        assertNull(after.tone)
        assertTrue(v.modelUndoable.value)
        v.undoModel()
        compose.waitUntil(5_000) { exists("editor-view-tones") }           // the model that senses tone is back, and so is the toggle
        runBlocking { v.flush() }
        val back = runBlocking(Dispatchers.IO) { fx.repo.get(n.id) }!!
        assertEquals(said, back.body); assertEquals("kitten-asr-small-enhanced", back.model); assertEquals(tagged, back.enrichText); assertEquals("Angry", back.tone)
    }

    @Test fun the_model_sheet_lists_the_installed_models_and_applies_what_the_chosen_one_heard() {
        val root = File(fx.context.cacheDir, "models-${System.nanoTime()}")
        val store = ModelStore(fx.context, root)
        for (id in listOf("kitten-asr-small-enhanced", "kitten-asr-tiny")) KittenPacks.all.first { it.engineId == id }.let { p -> File(root, p.folder).also { it.mkdirs() }.let { d -> p.sha256.keys.forEach { f -> File(d, f).writeText("x") } } }
        val settings = SettingsRepository(fx.context)
        val refiner = Refiner(FakeSpeechEngine(script = listOf("[Sad]I miss the old days[/Sad]"), pauseMs = 0), store, fx.files, DictationRepository(fx.db), CleanupService(settings, store, UnavailableLocalCleanup), settings, fx.context)
        val audio = fx.files.dictationAudioPath().also { fx.files.file(it).writeBytes(Wav.toWavBytes(ByteArray(Wav.BYTES_PER_SECOND * 2))) }
        var applied: Pair<String, Heard>? = null
        compose.setContent { TalktoTheme(ThemeSettings(dynamicColor = false)) { ModelSheet(audio, "en", "kitten-asr-small-enhanced", { id, h -> applied = id to h }, {}, vm = RefineViewModel(refiner)) } }
        compose.waitUntil(5_000) { exists("model-sheet") }
        assertTrue(exists("model-row-kitten-asr-small-enhanced")); assertTrue(exists("model-row-kitten-asr-tiny"))
        assertFalse(exists("model-row-whisper-small"))                   // not downloaded
        compose.onNodeWithTag("model-row-kitten-asr-tiny").performClick()
        compose.waitUntil(10_000) { exists("model-preview") }
        compose.onNode(androidx.compose.ui.test.hasText("I miss the old days", substring = true)).assertExists()
        compose.onNodeWithTag("model-apply").performClick()
        assertNotNull(applied)
        assertEquals("kitten-asr-tiny", applied!!.first); assertEquals("I miss the old days", applied!!.second.text)
        root.deleteRecursively()
    }
}
