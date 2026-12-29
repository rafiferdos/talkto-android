package app.talkto.rn

import android.content.Context
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import app.talkto.speech.FakeSpeechEngine
import app.talkto.model.CleanupHardware
import app.talkto.model.ModelCatalog
import app.talkto.model.ModelMeasure
import app.talkto.speech.KittenPacks
import app.talkto.speech.ModelMeasuring
import app.talkto.speech.ModelStore
import app.talkto.speech.SherpaPacks
import app.talkto.ui.models.ModelDownloads
import app.talkto.ui.models.ModelsViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File

/** The Models pages in React Native: every case of the old ModelsScreenTest. Model files are empty stand-ins in a cache folder, and nothing can be downloaded. */
class ModelsRnTest {
    @get:Rule val rn = RnRule()
    private val settings get() = rn.deps.settings()
    private lateinit var root: File
    private lateinit var store: ModelStore
    private lateinit var downloads: ModelDownloads
    private val prefs by lazy { rn.app.getSharedPreferences("speech", Context.MODE_PRIVATE) }
    private lateinit var prefsBefore: Map<String, Any?>
    private var language = ""; private var writer = ""; private var memory = 0

    @Before fun manual() {
        root = File(rn.app.cacheDir, "models-rn-${System.nanoTime()}")
        store = ModelStore(rn.app, root, urlOf = { _, _ -> "http://127.0.0.1:9/none" })
        downloads = ModelDownloads(store)
        prefsBefore = HashMap(prefs.all)
        language = settings.language; writer = settings.cleanupModel; memory = CleanupHardware.totalMb
        // nothing chosen, on a phone with 8 GB: the emulator has 3 and is offered only the Light set
        prefs.edit().apply { for (k in listOf("model", "model_next", "model_bn", "model_bn_next", "download_queue", "measures")) remove(k) }.commit()
        settings.cleanupModel = "auto"; store.autoProfile = "manual"; CleanupHardware.totalMb = 8_000
    }

    @After fun putBack() {
        downloads.cancelAll()
        ModelsModule.forTests = null
        settings.language = language; settings.cleanupModel = writer; CleanupHardware.totalMb = memory
        prefs.edit().apply {
            for (k in listOf("model", "model_next", "model_bn", "model_bn_next", "download_queue", "measures", "auto_profile")) (prefsBefore[k] as String?).let { if (it == null) remove(k) else putString(k, it) }
        }.commit()
        root.deleteRecursively()
    }

    private fun install(id: String) {
        val pack = (KittenPacks.all + SherpaPacks.all).first { it.engineId == id }
        for (name in pack.sha256.keys) File(store.packDir(id)!!, name).apply { parentFile!!.mkdirs(); writeText("stand-in") }
    }
    private fun installSpeakers() { for (name in app.talkto.speech.SpeakerPacks.all.single().sha256.keys) File(store.packDir("speakers")!!, name).apply { parentFile!!.mkdirs(); writeText("stand-in") } }

    private fun show(language: String = "en", all: Boolean = true) {
        settings.language = language
        val vm = ModelsViewModel(store, downloads, settings, ModelMeasuring(rn.app, store, FakeSpeechEngine()))
        ModelsModule.forTests = { vm }
        rn.open(); rn.see("notes-grid"); Thread.sleep(500); rn.tap("home-menu"); rn.see("drawer-models"); Thread.sleep(500); rn.tap("drawer-models"); rn.see("set-light", 15_000); Thread.sleep(500)
        if (all) { click("models-all"); rn.see("models-kind"); rn.see("models-inuse") }
    }

    private fun exists(id: String) = rn.device.hasObject(By.res(id))
    private fun swipe(up: Boolean) {
        val x = rn.device.displayWidth / 2; val h = rn.device.displayHeight
        rn.device.swipe(x, if (up) h * 3 / 4 else h * 2 / 5, x, if (up) h * 2 / 5 else h * 3 / 4, 24); Thread.sleep(350)
    }
    /** Down the list, then all the way back up: the list only has what is near the screen. Clear of the bottom edge, where a tap goes to Android. */
    private fun find(id: String): androidx.test.uiautomator.UiObject2 {
        fun here() = rn.device.findObject(By.res(id))?.takeIf { it.visibleBounds.centerY() < rn.device.displayHeight - 160 }
        for (up in listOf(true, false)) repeat(if (up) 45 else 60) { here()?.let { return it }; swipe(up) }
        return rn.see(id, 500)
    }
    /** A tap on a list that is still moving only stops it: wait, then look again for where the thing ended up. */
    private fun click(id: String) { find(id); Thread.sleep(900); find(id).click(); Thread.sleep(500) }
    private fun absent(id: String) { repeat(12) { assertFalse("$id is there", exists(id)); swipe(true) }; assertFalse("$id is there", exists(id)) }
    private fun top() { var n = 0; while (!exists("models-kind") && !exists("set-light") && n++ < 60) swipe(false); repeat(2) { swipe(false) }; Thread.sleep(600) }
    private fun chip(language: String) {
        top()
        val row = rn.see("models-languages")
        repeat(8) {
            if (exists("models-language-$language")) { Thread.sleep(900); rn.see("models-language-$language").click(); Thread.sleep(900); return }
            row.swipe(Direction.LEFT, 0.6f); Thread.sleep(700)
        }
        error("no chip for $language")
    }
    private fun until(what: String, ok: () -> Boolean) { val end = System.currentTimeMillis() + 8_000; while (!ok() && System.currentTimeMillis() < end) Thread.sleep(100); assertTrue(what, ok()) }
    private fun says(id: String, words: String) = until("$id should say $words, says ${rn.device.findObject(By.res(id))?.text}") { rn.device.findObject(By.res(id))?.text == words }

    @Test fun the_language_switch_shows_only_models_for_that_language() {
        show("en")
        find("model-card-kitten-asr-small-enhanced")
        top(); absent("model-card-bangla-vosk")
        chip("bn")
        find("model-card-indic-bn")
        top(); absent("model-card-kitten-asr-small-enhanced")
        chip("all")
        find("model-card-kitten-asr-small-enhanced"); find("model-card-bangla-vosk")
    }

    @Test fun the_switch_starts_on_the_language_in_settings() {
        show("bn")
        find("model-card-indic-bn")
        top(); absent("model-card-kitten-asr-small-enhanced")
    }

    @Test fun with_nothing_downloaded_the_hero_says_so() {
        show("en")
        find("models-inuse-none")
    }

    @Test fun sections_have_their_titles_and_bangla_has_no_tone_section() {
        show("en")
        find("models-section-best")
        chip("bn")
        find("models-section-best")
        top(); absent("models-section-tone")
    }

    @Test fun meters_show_measured_numbers_and_say_not_measured_otherwise() {
        show("all")
        find("meter-size-kitten-asr-small-enhanced"); says("meter-size-kitten-asr-small-enhanced", "583 MB"); says("meter-acc-kitten-asr-small-enhanced", "6.6 % WER (PC)")
        find("meter-size-whisper-tiny"); says("meter-acc-whisper-tiny", "not measured"); says("meter-spd-whisper-tiny", "not measured")
    }

    @Test fun a_bangla_card_shows_the_measured_character_error() {
        show("bn")
        find("meter-size-indic-bn")
        says("meter-acc-indic-bn", "%.1f %% CER (PC, Bangla)".format(ModelCatalog.find("indic-bn")!!.bnCer!!))
    }

    @Test fun the_phone_line_stays_for_every_model_not_tried_on_a_phone() {
        show("all")
        find("phone-status-parakeet-v3")
        top(); find("download-kitten-asr-small-enhanced")
        assertFalse("Kitten ran on the X200 already, so no line", exists("phone-status-kitten-asr-small-enhanced"))
    }

    @Test fun with_models_downloaded_but_none_chosen_the_page_says_to_choose_one() {
        store.selected = null
        install("parakeet-v2")
        show("en")
        find("models-inuse-none"); says("models-inuse-none", "Nothing chosen yet. Press Use on a model below.")
    }

    @Test fun a_download_shows_its_progress_inline_with_a_cancel_and_no_download_button() {
        show("en")
        find("download-parakeet-v3")
        downloads.progress.value = mapOf("parakeet-v3" to 0.4f)
        rn.see("download-progress-parakeet-v3")
        says("download-percent-parakeet-v3", "40 %")
        rn.see("download-cancel-parakeet-v3")
        rn.gone("download-parakeet-v3")
        downloads.progress.value = emptyMap()
        rn.see("download-parakeet-v3")
    }

    @Test fun the_details_sheet_has_licence_revision_size_and_languages_and_deletes_only_what_is_downloaded() {
        show("en")
        click("model-open-parakeet-v3")
        rn.see("model-details-parakeet-v3")
        says("details-licence", "CC-BY-4.0")
        says("details-revision", "47ae16ffe8296c615b38407145d645adf5f9e8c0")
        says("details-size", "640 MB")
        says("details-languages", "25 European languages.")
        assertFalse("not downloaded, nothing to delete", exists("model-delete-parakeet-v3"))
    }

    @Test fun a_downloaded_model_can_be_deleted_from_its_details() {
        install("parakeet-v3")
        show("en")
        click("model-open-parakeet-v3")
        rn.see("model-delete-parakeet-v3"); Thread.sleep(500); rn.tap("model-delete-parakeet-v3")
        rn.see("model-delete-confirm"); Thread.sleep(500); rn.tap("model-delete-confirm")
        until("deleted") { !store.isInstalled("parakeet-v3") }
        assertFalse(File(store.packDir("parakeet-v3")!!, "encoder.int8.onnx").exists())
    }

    @Test fun the_hero_shows_the_model_in_use_and_switch_changes_it() {
        install("kitten-asr-small-enhanced"); install("kitten-asr-tiny")
        store.selected = "kitten-asr-small-enhanced"
        show("en")
        find("models-inuse-switch")
        says("models-inuse-name", "Kitten Small")
        says("inuse-meter-acc-kitten-asr-small-enhanced", "6.6 % WER (PC)")
        click("models-inuse-switch")
        rn.tap("models-switch-kitten-asr-tiny")
        until("tiny chosen") { store.selected == "kitten-asr-tiny" }
        find("models-inuse-name"); says("models-inuse-name", "Kitten Tiny")
    }

    @Test fun with_the_Bangla_chip_the_hero_still_names_the_model_the_next_recording_uses() {
        install("kitten-asr-small-enhanced"); install("indic-bn")
        store.selected = "kitten-asr-small-enhanced"
        show("en")
        chip("bn")
        find("models-inuse-name"); says("models-inuse-name", "Kitten Small")
        says("inuse-meter-acc-kitten-asr-small-enhanced", "6.6 % WER (PC)")
        find("meter-size-indic-bn")
        assertFalse("the Bangla model is not marked in use while English is the language", exists("model-inuse-indic-bn"))
    }

    @Test fun a_downloaded_model_offers_Use_and_the_one_in_use_says_so() {
        install("kitten-asr-small-enhanced"); install("kitten-asr-tiny")
        store.selected = "kitten-asr-small-enhanced"
        show("en")
        find("model-inuse-kitten-asr-small-enhanced")
        top(); click("use-kitten-asr-tiny")
        until("tiny chosen") { store.selected == "kitten-asr-tiny" }
    }

    @Test fun Use_while_Auto_is_on_turns_Auto_off_so_the_next_recording_uses_the_pick_and_the_banner_says_Auto_is_choosing() {
        install("kitten-asr-small-enhanced"); install("kitten-asr-tiny")
        store.selected = "kitten-asr-small-enhanced"; store.autoProfile = "quality"
        show("en")
        find("models-auto-banner")
        val autoPick = (store.resolve("en") as ModelStore.Pick.Auto).id
        val other = if (autoPick == "kitten-asr-tiny") "kitten-asr-small-enhanced" else "kitten-asr-tiny"   // Auto may pick either here: Use the other one
        click("use-$other")
        until("chosen") { store.selected == other }
        assertEquals("manual", store.autoProfile)
        assertEquals(other, store.active("en"))
        top(); rn.gone("models-auto-banner")
    }

    @Test fun the_banner_action_gives_the_choice_back() {
        install("kitten-asr-small-enhanced")
        store.selected = null; store.autoProfile = "speed"
        show("en")
        click("models-auto-own")
        until("manual") { store.autoProfile == "manual" }
        assertEquals("kitten-asr-small-enhanced", store.selected)   // nothing of its own was chosen: the model Auto was using becomes the choice
    }

    @Test fun search_keeps_only_the_matching_models_and_tiny_ones_have_a_section() {
        show()
        chip("all")
        find("models-section-tiny")
        top(); click("models-search")
        rn.device.executeShellCommand("input text moonshine%s"); Thread.sleep(800)
        rn.device.executeShellCommand("input text japanese")   // lands at the cursor, so it only reads right if the cursor stayed at the end
        says("models-search", "moonshine japanese")
        rn.device.pressBack()   // the keyboard
        find("model-card-moonshine-base-ja")
        top(); absent("model-card-kitten-asr-small-enhanced")
    }

    @Test fun a_language_chip_past_the_screen_edge_still_filters() {
        show("en")
        chip("ja")
        find("model-card-parakeet-ja")
        top(); absent("model-card-parakeet-v3")
    }

    @Test fun a_benchmarked_model_shows_its_score_and_only_downloaded_ones_offer_it() {
        install("parakeet-v3")
        store.saveMeasure("parakeet-v3", ModelMeasure(rtfx = 20.0, peakMb = 10, wer = 0.0))
        show("en")
        find("benchmark-parakeet-v3")
        says("score-parakeet-v3", "Score 100 on ${store.deviceName}, CPU")
        top(); find("download-moonshine-base-en")
        assertFalse(exists("benchmark-moonshine-base-en"))
    }

    @Test fun the_cleanup_tab_still_lists_cleanup_models() {
        show("en")
        rn.tap("models-tab-1")
        find("cleanup-model-gemma4:e2b")
    }

    // the sets

    private val everyday = listOf("parakeet-v2", "indic-bn", "whisper-tiny")

    @Test fun one_tap_on_a_set_that_is_here_chooses_every_model() {
        CleanupHardware.totalMb = 3_500   // too little memory for the writing model, which would be a real download
        everyday.forEach(::install); installSpeakers(); store.selected = "kitten-asr-small-enhanced"
        show(all = false)
        click("set-open-everyday"); click("set-use-everyday")
        until("chosen") { store.active("en") == "parakeet-v2" && store.active("bn") == "indic-bn" }
        find("set-note-everyday"); says("set-note-everyday", "In use")
        assertEquals("nothing was downloaded", emptyMap<String, Float>(), downloads.progress.value)
    }

    @Test fun the_bar_is_on_screen_when_a_download_begins() {
        show(all = false); find("models-all"); assertFalse(exists("models-downloading"))
        downloads.retryMs = listOf(20_000L); downloads.start("canary-180m")
        rn.see("models-downloading")
        rn.tap("models-cancel-all"); rn.gone("models-downloading")
        until("stopped") { downloads.idle }
    }

    @Test fun leaving_the_page_does_not_stop_a_download() {
        show(all = false)
        downloads.retryMs = listOf(20_000L); downloads.start("canary-180m")
        rn.see("models-downloading")
        rn.tap("models-back"); rn.see("notes-grid"); Thread.sleep(1_000)
        assertFalse(downloads.idle)
        assertTrue("canary-180m" in downloads.progress.value)
        rn.tap("home-menu"); rn.see("drawer-models"); Thread.sleep(500); rn.tap("drawer-models")
        rn.see("models-downloading")
    }

    @Test fun a_chosen_set_is_in_use_only_when_it_is_here() {
        CleanupHardware.totalMb = 3_500; installSpeakers(); install("whisper-tiny"); install("fastconformer-bn"); store.choose("canary-180m", false); store.choose("fastconformer-bn", true)
        show(all = false)
        find("set-note-light"); says("set-note-light", "Chosen, works once it is downloaded")
        install("canary-180m"); store.touch(); says("set-note-light", "In use")
    }

    @Test fun only_sets_this_phone_can_run_are_offered() {
        CleanupHardware.totalMb = 16_000; show(all = false)
        find("set-note-everyday"); says("set-note-everyday", "Recommended for this phone")
        find("set-biggest")
        CleanupHardware.totalMb = 7_500; store.touch(); Thread.sleep(1_500); top(); find("job-english"); assertFalse(exists("set-biggest"))
        CleanupHardware.totalMb = 2_500; store.touch(); Thread.sleep(1_500); top(); absent("set-many"); top(); find("set-light")
    }

    @Test fun a_model_too_big_for_this_phone_is_not_offered() {
        CleanupHardware.totalMb = 2_500; store.choose("canary-180m", false)
        show(all = false)
        click("job-english"); rn.see("job-sheet")
        val tooBig = app.talkto.model.ModelSet.entries.map { it.english }.distinct().filter { it != "canary-180m" && app.talkto.model.AutoProfiles.memoryMb(ModelCatalog.find(it)!!) > 1_250 }
        assertTrue("this test needs a model that does not fit", tooBig.isNotEmpty())
        rn.see("job-pick-canary-180m")
        for (id in tooBig) assertFalse("$id is offered", exists("job-pick-$id"))
    }

    @Test fun one_model_is_changed_from_a_short_list_without_touching_the_others() {
        install("parakeet-v2"); install("kitten-asr-small-enhanced"); install("indic-bn"); store.choose("parakeet-v2", false); store.choose("indic-bn", true)
        show(all = false)
        click("job-english"); rn.see("job-sheet")
        assertFalse("the Notetaker's helper is never offered for dictation", exists("job-pick-whisper-tiny"))
        rn.tap("job-pick-kitten-asr-small-enhanced")
        until("chosen") { store.active("en") == "kitten-asr-small-enhanced" }; assertEquals("indic-bn", store.active("bn"))
        find("job-name-english"); says("job-name-english", "Kitten Small")
    }

    @Test fun with_Auto_detect_an_English_only_model_is_called_that() {
        install("parakeet-v2"); store.choose("parakeet-v2", false); show("auto", all = false)
        assertTrue(find("models-auto-note").text.contains("Parakeet v2 hears only English"))
    }

    @Test fun the_long_list_opens_from_the_front_and_goes_back_to_it() {
        show(all = false); click("models-all"); rn.see("models-kind")
        rn.tap("models-back"); rn.see("models-front")
    }
}
