package app.talkto.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertTextEquals
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.design.LocalReducedMotion
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeSettings
import app.talkto.model.ModelCatalog
import app.talkto.speech.FakeSpeechEngine
import app.talkto.speech.KittenPacks
import app.talkto.speech.ModelMeasuring
import app.talkto.speech.ModelStore
import app.talkto.speech.SherpaPacks
import app.talkto.ui.models.ModelDownloads
import app.talkto.ui.models.ModelsScreen
import app.talkto.ui.models.ModelsViewModel
import app.talkto.ui.settings.SettingsRepository
import androidx.compose.runtime.CompositionLocalProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** 0.7 P10: the Models page v2 on the emulator: language switch, hero, sections, meters, inline download, details sheet, switch. Model files are empty stand-ins in a cache folder. */
@RunWith(AndroidJUnit4::class)
class ModelsScreenTest {
    @get:Rule val compose = createComposeRule()
    private val fx = HomeFixture()
    private val settings = SettingsRepository(fx.context)
    private val root = File(fx.context.cacheDir, "models-screen-${System.nanoTime()}")
    /** No address behind it: a test never downloads a real model. */
    private val store = ModelStore(fx.context, root, urlOf = { _, _ -> "http://127.0.0.1:9/none" })
    private val downloads = ModelDownloads(store)
    private val selectedBefore = store.selected
    private val profileBefore = store.autoProfile
    private val languageBefore = settings.language

    private val prefs = fx.context.getSharedPreferences("speech", android.content.Context.MODE_PRIVATE)
    private val prefsBefore = HashMap(prefs.all)
    private val writerBefore = settings.cleanupModel
    private val memoryBefore = app.talkto.model.CleanupHardware.totalMb
    /** Starts with nothing chosen, whatever the phone uses, on a phone with 8 GB: the emulator has 3 and is offered only the Light set. fx puts its choices back. */
    @Before fun manual() { prefs.edit().apply { for (k in listOf("model", "model_next", "model_bn", "model_bn_next", "download_queue")) remove(k) }.commit(); settings.cleanupModel = "auto"; store.autoProfile = "manual"; app.talkto.model.CleanupHardware.totalMb = 8_000 }

    @After fun tearDown() {
        store.selected = selectedBefore; store.autoProfile = profileBefore; settings.language = languageBefore; settings.cleanupModel = writerBefore; app.talkto.model.CleanupHardware.totalMb = memoryBefore
        prefs.edit().apply { for (k in listOf("model_bn", "model_bn_next", "model_next", "download_queue")) (prefsBefore[k] as String?).let { if (it == null) remove(k) else putString(k, it) } }.commit(); fx.close(); root.deleteRecursively() }

    private fun install(id: String) {
        val pack = (KittenPacks.all + SherpaPacks.all).first { it.engineId == id }
        for (name in pack.sha256.keys) File(store.packDir(id)!!, name).apply { parentFile!!.mkdirs(); writeText("stand-in") }
    }

    private fun show(language: String = "en", all: Boolean = true) {
        settings.language = language
        val vm = ModelsViewModel(store, downloads, settings, ModelMeasuring(fx.context, store, FakeSpeechEngine())).also { it.all.value = all }
        compose.setContent { TalktoTheme(ThemeSettings(dynamicColor = false)) { CompositionLocalProvider(LocalReducedMotion provides true) { ModelsScreen(onBack = {}, vm = vm) } } }
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag(if (all) "models-kind" else "set-everyday")).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun scrollTo(tag: String) { compose.onNodeWithTag("models-list").performScrollToNode(hasTestTag(tag)) }
    private fun click(tag: String) { scrollTo(tag); compose.onNodeWithTag(tag).performClick() }
    private fun exists(tag: String) = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

    @Test fun the_language_switch_shows_only_models_for_that_language() {
        show("en")
        scrollTo("model-card-kitten-asr-small-enhanced")
        assertTrue(!exists("model-card-bangla-vosk"))
        click("models-language-bn")
        compose.waitUntil(3_000) { exists("models-section-best") }
        scrollTo("model-card-indic-bn")
        assertTrue(!exists("model-card-kitten-asr-small-enhanced"))
        click("models-language-all")
        scrollTo("model-card-kitten-asr-small-enhanced")
        scrollTo("model-card-bangla-vosk")
        assertTrue(exists("model-card-bangla-vosk"))
    }

    @Test fun the_switch_starts_on_the_language_in_settings() {
        show("bn")
        scrollTo("model-card-indic-bn")
        assertTrue(!exists("model-card-kitten-asr-small-enhanced"))
    }

    @Test fun with_nothing_downloaded_the_hero_says_so() {
        show("en")
        scrollTo("models-inuse-none"); compose.onNodeWithTag("models-inuse-none").assertIsDisplayed()
    }

    @Test fun sections_have_their_titles_and_bangla_has_no_tone_section() {
        show("en")
        scrollTo("models-section-best"); compose.onNodeWithTag("models-section-best").assertIsDisplayed()
        click("models-language-bn")
        compose.waitUntil(3_000) { exists("models-section-best") }
        assertTrue(!exists("models-section-tone"))
    }

    @Test fun meters_show_measured_numbers_and_say_not_measured_otherwise() {
        // This phone's own benchmark results would show as a measured speed; clear them for this test only.
        val prefs = fx.context.getSharedPreferences("speech", android.content.Context.MODE_PRIVATE)
        val before = prefs.getString("measures", null)
        prefs.edit().remove("measures").commit()
        try {
            show("all")
            scrollTo("model-card-kitten-asr-small-enhanced")
            compose.onNodeWithTag("meter-acc-kitten-asr-small-enhanced", useUnmergedTree = true).assertTextEquals("6.6 % WER (PC)")
            compose.onNodeWithTag("meter-size-kitten-asr-small-enhanced", useUnmergedTree = true).assertTextEquals("583 MB")
            scrollTo("model-card-whisper-tiny")
            compose.onNodeWithTag("meter-acc-whisper-tiny", useUnmergedTree = true).assertTextEquals("not measured")
            compose.onNodeWithTag("meter-spd-whisper-tiny", useUnmergedTree = true).assertTextEquals("not measured")
        } finally { prefs.edit().putString("measures", before).commit() }
    }

    @Test fun a_bangla_card_shows_the_measured_character_error() {
        show("bn")
        val m = ModelCatalog.find("indic-bn")!!
        scrollTo("model-card-indic-bn")
        compose.onNodeWithTag("meter-acc-indic-bn", useUnmergedTree = true).assertTextEquals("%.1f %% CER (PC, Bangla)".format(m.bnCer!!))
    }

    @Test fun the_phone_line_stays_for_every_model_not_tried_on_a_phone() {
        show("all")
        scrollTo("model-card-parakeet-v3")
        assertTrue(exists("phone-status-parakeet-v3"))
        scrollTo("model-card-kitten-asr-small-enhanced")
        assertTrue("Kitten ran on the X200 already, so no line", !exists("phone-status-kitten-asr-small-enhanced"))
    }

    @Test fun with_models_downloaded_but_none_chosen_the_page_says_to_choose_one() {
        store.selected = null
        install("parakeet-v2")
        show("en")
        compose.onNodeWithTag("models-inuse-none").assertTextEquals("Nothing chosen yet. Press Use on a model below.")
    }

    @Test fun a_download_shows_its_progress_inline_with_a_cancel_and_no_download_button() {
        show("en")
        scrollTo("model-card-parakeet-v3")
        compose.onNodeWithTag("download-parakeet-v3").assertIsDisplayed()
        downloads.progress.value = mapOf("parakeet-v3" to 0.4f)
        compose.waitUntil(3_000) { exists("download-progress-parakeet-v3") }
        compose.onNodeWithTag("download-percent-parakeet-v3").assertTextEquals("40 %")
        compose.onNodeWithTag("download-cancel-parakeet-v3").assertIsDisplayed()
        assertTrue(!exists("download-parakeet-v3"))
        downloads.progress.value = emptyMap()
        compose.waitUntil(3_000) { exists("download-parakeet-v3") }
    }

    @Test fun the_details_sheet_has_licence_revision_size_and_languages_and_deletes_only_what_is_downloaded() {
        show("en")
        scrollTo("model-card-parakeet-v3")
        compose.onNodeWithTag("model-open-parakeet-v3").performClick()
        compose.waitUntil(3_000) { exists("model-details-parakeet-v3") }
        compose.onNodeWithTag("details-licence").assertTextEquals("CC-BY-4.0")
        compose.onNodeWithTag("details-revision").assertTextEquals("47ae16ffe8296c615b38407145d645adf5f9e8c0")
        compose.onNodeWithTag("details-size").assertTextEquals("640 MB")
        compose.onNodeWithTag("details-languages").assertTextEquals("25 European languages.")
        assertTrue("not downloaded, nothing to delete", !exists("model-delete-parakeet-v3"))
    }

    @Test fun a_downloaded_model_can_be_deleted_from_its_details() {
        install("parakeet-v3")
        show("en")
        scrollTo("model-card-parakeet-v3")
        compose.onNodeWithTag("model-open-parakeet-v3").performClick()
        compose.waitUntil(3_000) { exists("model-delete-parakeet-v3") }
        compose.onNodeWithTag("model-delete-parakeet-v3").performClick()
        compose.onNodeWithTag("model-delete-confirm").performClick()
        compose.waitUntil(3_000) { !store.isInstalled("parakeet-v3") }
        assertTrue(!File(store.packDir("parakeet-v3")!!, "encoder.int8.onnx").exists())
    }

    @Test fun the_hero_shows_the_model_in_use_and_switch_changes_it() {
        install("kitten-asr-small-enhanced"); install("kitten-asr-tiny")
        store.selected = "kitten-asr-small-enhanced"
        show("en")
        compose.waitUntil(3_000) { exists("models-inuse-name") }
        compose.onNodeWithTag("models-inuse-name").assertTextEquals("Kitten Small")
        compose.onNodeWithTag("inuse-meter-acc-kitten-asr-small-enhanced", useUnmergedTree = true).assertTextEquals("6.6 % WER (PC)")
        click("models-inuse-switch")
        compose.onNodeWithTag("models-switch-kitten-asr-tiny").performClick()
        compose.waitUntil(3_000) { store.selected == "kitten-asr-tiny" }
        compose.waitUntil(3_000) { runCatching { compose.onNodeWithTag("models-inuse-name").assertTextEquals("Kitten Tiny") }.isSuccess }
    }

    @Test fun with_the_Bangla_chip_the_hero_still_names_the_model_the_next_recording_uses() {
        install("kitten-asr-small-enhanced"); install("indic-bn")
        store.selected = "kitten-asr-small-enhanced"
        show("en")
        click("models-language-bn")
        scrollTo("model-card-indic-bn")
        scrollTo("models-inuse-name")
        compose.onNodeWithTag("models-inuse-name").assertTextEquals("Kitten Small")
        compose.onNodeWithTag("inuse-meter-acc-kitten-asr-small-enhanced", useUnmergedTree = true).assertTextEquals("6.6 % WER (PC)")
        scrollTo("model-card-indic-bn")
        assertTrue("the Bangla model is not marked in use while English is the language", !exists("model-inuse-indic-bn"))
    }

    @Test fun a_downloaded_model_offers_Use_and_the_one_in_use_says_so() {
        install("kitten-asr-small-enhanced"); install("kitten-asr-tiny")
        store.selected = "kitten-asr-small-enhanced"
        show("en")
        scrollTo("model-card-kitten-asr-small-enhanced")
        assertTrue(exists("model-inuse-kitten-asr-small-enhanced"))
        scrollTo("model-card-kitten-asr-tiny")
        compose.onNodeWithTag("use-kitten-asr-tiny").performClick()
        compose.waitUntil(3_000) { store.selected == "kitten-asr-tiny" }
        assertEquals("kitten-asr-tiny", store.selected)
    }

    @Test fun Use_while_Auto_is_on_turns_Auto_off_so_the_next_recording_uses_the_pick_and_the_banner_says_Auto_is_choosing() {   // 0.8 P1
        install("kitten-asr-small-enhanced"); install("kitten-asr-tiny")
        store.selected = "kitten-asr-small-enhanced"; store.autoProfile = "quality"
        show("en")
        compose.waitUntil(3_000) { exists("models-auto-banner") }
        compose.onNodeWithTag("models-auto-banner").assertExists()
        val autoPick = (store.resolve("en") as ModelStore.Pick.Auto).id
        val other = if (autoPick == "kitten-asr-tiny") "kitten-asr-small-enhanced" else "kitten-asr-tiny"   // Auto may pick either on this phone: Use the other one
        scrollTo("model-card-$other")
        compose.onNodeWithTag("use-$other").performClick()
        compose.waitUntil(3_000) { store.selected == other }
        assertEquals("manual", store.autoProfile)
        assertEquals(other, store.active("en"))
        compose.waitUntil(3_000) { !exists("models-auto-banner") }
    }

    @Test fun the_banner_action_gives_the_choice_back() {
        install("kitten-asr-small-enhanced")
        store.selected = null; store.autoProfile = "speed"
        show("en")
        compose.waitUntil(3_000) { exists("models-auto-own") }
        compose.onNodeWithTag("models-auto-own").performClick()
        compose.waitUntil(3_000) { store.autoProfile == "manual" }
        assertEquals("kitten-asr-small-enhanced", store.selected)   // nothing of its own was chosen: the model Auto was using becomes the choice
    }

    @Test fun search_keeps_only_the_matching_models_and_tiny_ones_have_a_section() {   // 0.8 P3
        show()
        click("models-language-all")
        scrollTo("models-section-tiny")
        scrollTo("models-search")
        compose.onNodeWithTag("models-search").performTextInput("moonshine ")
        compose.waitForIdle()
        compose.onNodeWithTag("models-search").performTextInput("japanese")   // lands at the cursor, so it only reads right if the cursor moved
        compose.onNodeWithTag("models-search").assertTextContains("moonshine japanese")
        compose.waitUntil(3_000) { !exists("model-card-kitten-asr-small-enhanced") }
        scrollTo("model-card-moonshine-base-ja")
        assertTrue(exists("model-card-moonshine-base-ja"))
    }

    @Test fun a_language_chip_past_the_screen_edge_still_filters() {
        show("en")
        scrollTo("models-language-ja")
        compose.onNodeWithTag("models-language-ja").performScrollTo().performClick()
        scrollTo("model-card-parakeet-ja")
        assertTrue(!exists("model-card-parakeet-v3"))
    }

    @Test fun a_benchmarked_model_shows_its_score_and_only_downloaded_ones_offer_it() {
        val prefs = fx.context.getSharedPreferences("speech", android.content.Context.MODE_PRIVATE)
        val before = prefs.getString("measures", null)
        try {
            install("parakeet-v3")
            store.saveMeasure("parakeet-v3", app.talkto.model.ModelMeasure(rtfx = 20.0, peakMb = 10, wer = 0.0))
            show("en")
            scrollTo("model-card-parakeet-v3")
            assertTrue(exists("benchmark-parakeet-v3"))
            compose.onNodeWithTag("score-parakeet-v3").assertTextEquals("Score 100 on ${store.deviceName}, CPU")
            assertTrue(!exists("benchmark-moonshine-base-en"))
        } finally { prefs.edit().putString("measures", before).commit() }
    }

    @Test fun the_cleanup_tab_still_lists_cleanup_models() {
        show("en")
        compose.onNodeWithTag("models-tab-1").performClick()
        compose.waitUntil(3_000) { compose.onAllNodes(hasTestTag("cleanup-model-gemma4:e2b")).fetchSemanticsNodes().isNotEmpty() || exists("models-list") }
        compose.onNodeWithTag("models-list").performScrollToNode(hasTestTag("cleanup-model-gemma4:e2b"))
        assertTrue(exists("cleanup-model-gemma4:e2b"))
    }

    // ---- 1.1: the sets

    private fun tap(tag: String) { compose.onNodeWithTag("models-front").performScrollToNode(hasTestTag(tag)); compose.onNodeWithTag(tag).performClick() }
    private val everyday = listOf("parakeet-v2", "indic-bn", "whisper-tiny")

    @Test fun one_tap_on_a_set_that_is_here_chooses_every_model() {
        app.talkto.model.CleanupHardware.totalMb = 3_500   // too little memory for the writing model, which would be a real download
        everyday.forEach(::install); installSpeakers(); store.selected = "kitten-asr-small-enhanced"
        show(all = false)
        tap("set-open-everyday"); compose.waitUntil(3_000) { exists("set-use-everyday") }; tap("set-use-everyday")
        compose.waitUntil(3_000) { store.active("en") == "parakeet-v2" && store.active("bn") == "indic-bn" }
        compose.waitUntil(3_000) { runCatching { compose.onNodeWithTag("set-note-everyday", useUnmergedTree = true).assertTextEquals("In use") }.isSuccess }
        assertEquals("nothing was downloaded", emptyMap<String, Float>(), downloads.progress.value)
    }

    @Test fun the_bar_is_on_screen_when_a_download_begins() {
        show(all = false); compose.onNodeWithTag("models-front").performScrollToNode(hasTestTag("models-all")); assertTrue(!exists("models-downloading"))
        downloads.retryMs = listOf(3_000L); downloads.start("canary-180m")
        compose.waitUntil(2_500) { exists("models-downloading") }; compose.onNodeWithTag("models-downloading").assertIsDisplayed()
        compose.onNodeWithTag("models-cancel-all").performClick(); compose.waitUntil(3_000) { !exists("models-downloading") && downloads.idle }
    }

    @Test fun a_chosen_set_is_in_use_only_when_it_is_here() {
        app.talkto.model.CleanupHardware.totalMb = 3_500; installSpeakers(); install("whisper-tiny"); install("fastconformer-bn"); store.choose("canary-180m", false); store.choose("fastconformer-bn", true)
        show(all = false); fun note() = compose.onNodeWithTag("set-note-light", useUnmergedTree = true)
        note().assertTextEquals("Chosen, works once it is downloaded")
        install("canary-180m"); store.touch(); compose.waitUntil(3_000) { runCatching { note().assertTextEquals("In use") }.isSuccess }
    }

    @Test fun only_sets_this_phone_can_run_are_offered() {
        app.talkto.model.CleanupHardware.totalMb = 16_000; show(all = false)
        assertTrue(exists("set-biggest")); compose.onNodeWithTag("set-note-everyday", useUnmergedTree = true).assertTextEquals("Recommended for this phone")
        app.talkto.model.CleanupHardware.totalMb = 7_500; store.touch(); compose.waitUntil(3_000) { !exists("set-biggest") }
        app.talkto.model.CleanupHardware.totalMb = 2_500; store.touch(); compose.waitUntil(3_000) { !exists("set-many") }
        assertTrue(exists("set-light"))
    }

    @Test fun one_model_is_changed_from_a_short_list_without_touching_the_others() {
        install("parakeet-v2"); install("kitten-asr-small-enhanced"); install("indic-bn"); store.choose("parakeet-v2", false); store.choose("indic-bn", true)
        show(all = false)
        tap("job-english"); compose.waitUntil(3_000) { exists("job-sheet") }
        assertTrue("the Notetaker's helper is never offered for dictation", !exists("job-pick-whisper-tiny"))
        compose.onNodeWithTag("job-pick-kitten-asr-small-enhanced").performClick()
        compose.waitUntil(3_000) { store.active("en") == "kitten-asr-small-enhanced" }; assertEquals("indic-bn", store.active("bn"))
        compose.waitUntil(3_000) { runCatching { compose.onNodeWithTag("job-name-english", useUnmergedTree = true).assertTextEquals("Kitten Small") }.isSuccess }
    }

    @Test fun with_Auto_detect_an_English_only_model_is_called_that() {
        install("parakeet-v2"); store.choose("parakeet-v2", false); show("auto", all = false)
        compose.onNodeWithTag("models-front").performScrollToNode(hasTestTag("models-auto-note")); compose.onNodeWithTag("models-auto-note").assertTextContains("Parakeet v2 hears only English", substring = true)
    }

    @Test fun the_long_list_opens_from_the_front_and_goes_back_to_it() {
        show(all = false); tap("models-all"); compose.waitUntil(3_000) { exists("models-kind") }
        compose.onNodeWithContentDescription("Navigate back").performClick(); compose.waitUntil(3_000) { exists("models-front") }
    }

    private fun installSpeakers() { for (name in app.talkto.speech.SpeakerPacks.all.single().sha256.keys) File(store.packDir("speakers")!!, name).apply { parentFile!!.mkdirs(); writeText("stand-in") } }
}
