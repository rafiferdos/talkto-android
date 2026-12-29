package app.talkto.rn

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import app.talkto.cleanup.CleanupService
import app.talkto.cleanup.LocalCleanup
import app.talkto.cleanup.UnavailableLocalCleanup
import app.talkto.model.CleanupHardware
import app.talkto.model.CleanupModel
import app.talkto.model.CleanupModels
import app.talkto.model.Note
import app.talkto.model.NoteFilter
import app.talkto.model.NoteItem
import app.talkto.model.NoteKind
import app.talkto.model.NoteView
import app.talkto.model.RefineStyle
import app.talkto.model.RichHtml
import app.talkto.refine.Refiner
import app.talkto.speech.CleanupPacks
import app.talkto.speech.DemoSource
import app.talkto.speech.FakeSpeechEngine
import app.talkto.speech.KittenPacks
import app.talkto.speech.ModelStore
import app.talkto.model.Wav
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Refine sheet, "hear this again" and the labels page, through the real window, with a pretend AI and microphone.
 * It empties the app's notes, tasks and labels: emulator only.
 */
@RunWith(AndroidJUnit4::class)
class RefineRnTest {
    @get:Rule val rn = RnRule()
    private val notes get() = rn.deps.notes()
    private val settings get() = rn.deps.settings()

    /** What the pretend on-phone model was asked: the instruction, the text, the token limit. */
    private class Call(val prompt: String, val text: String, val budget: Int?)
    private val calls = java.util.Collections.synchronizedList(mutableListOf<Call>())
    @Volatile private var reply: (Call) -> String? = { it.text }

    private val root = File(rn.app.cacheDir, "refine-models-${System.nanoTime()}")
    private var totalBefore = 0
    private var sourceBefore = ""

    @Before fun begin() {
        totalBefore = CleanupHardware.totalMb; sourceBefore = settings.cleanupSource
        empty()
    }

    @After fun end() {
        RefineModule.forTests = null
        settings.refineStyles = emptyList(); settings.cleanupSource = sourceBefore
        CleanupHardware.totalMb = totalBefore; root.deleteRecursively()
        empty()
    }

    private fun empty() = runBlocking {
        rn.deps.voice().discard()
        notes.all().forEach { notes.deletePermanently(it.id) }; notes.query(NoteFilter(NoteView.Trash)).forEach { notes.deletePermanently(it.id) }
        notes.labels().forEach { notes.deleteLabel(it) }
        rn.deps.tasks().all().forEach { rn.deps.tasks().delete(it.id) }
    }

    /** A refiner whose cleanup model is a stand-in file in a scratch store, and whose speech model is the fake engine. */
    private fun pretend(ready: Boolean = true, said: String = "make it shorter please") {
        CleanupHardware.totalMb = 12_000
        val store = ModelStore(rn.app, root)
        val m = CleanupModels.pick(12_000, "en")
        if (ready) File(store.packDir(CleanupPacks.idOf(m))!!, m.file).apply { parentFile!!.mkdirs(); writeText("stand-in for a model") }
        for (id in listOf("kitten-asr-small-enhanced", "kitten-asr-tiny")) KittenPacks.all.first { it.engineId == id }.let { p -> File(root, p.folder).also { it.mkdirs() }.let { d -> p.sha256.keys.forEach { f -> File(d, f).writeText("x") } } }
        val local = if (!ready) UnavailableLocalCleanup else object : LocalCleanup {
            override val available = true
            override suspend fun run(model: CleanupModel, modelFile: File, prompt: String, text: String, outputBudget: Int?, jsonSchema: String?): String? {
                val c = Call(prompt, text, outputBudget); calls += c; return reply(c)
            }
        }
        settings.cleanupSource = "device"; settings.cleanupModel = "auto"
        RefineModule.forTests = Refiner(FakeSpeechEngine(script = listOf(said), pauseMs = 0), store, rn.deps.files(), rn.deps.dictations(), CleanupService(settings, store, local), settings, rn.app)
            .also { it.micSource = { DemoSource(speechMs = 1500, pauseMs = 200) } }
    }

    private fun note(body: String, build: Note.() -> Note = { this }): Note = runBlocking { notes.upsert(Note.blank(NoteKind.Text).copy(title = "Plan", body = body).build()) }
    private fun now(n: Note) = runBlocking { notes.get(n.id) }!!
    private fun labels() = runBlocking { notes.labels() }
    private fun until(what: String, ms: Long = 8_000, check: () -> Boolean) { val end = System.currentTimeMillis() + ms; while (!check()) { if (System.currentTimeMillis() > end) throw AssertionError("never: $what"); Thread.sleep(100) } }
    private fun open(n: Note) { rn.open(); rn.tap("note-${n.id}"); rn.see("note-page") }
    private fun refine(n: Note) { open(n); rn.tap("editor-refine"); rn.see("refine-sheet"); Thread.sleep(600) }
    /** A row of the sheet, brought up if it is below the fold. */
    private fun row(id: String) { rn.scrollTo(id); Thread.sleep(300); rn.tap(id) }
    private fun exists(id: String) = rn.device.hasObject(By.res(id))

    private val said = "um so i think we should go"

    @Test fun a_quick_action_shows_what_changed_apply_saves_it_and_undo_puts_it_back() {
        pretend(); reply = { "I think we should go" }
        val n = note(said) { copy(bodyHtml = "<p><b>um</b> so i think we should go</p>") }; val html = now(n).bodyHtml
        refine(n); row("refine-action-shorter")
        val diff = rn.see("refine-diff").text
        assertTrue(diff, diff.contains("um so i") && diff.contains("I think we should go"))
        assertTrue(calls.single().prompt.contains("filler")); assertEquals(said, now(n).body)
        row("refine-apply")
        until("applied, both columns") { now(n).let { it.body == "I think we should go" && it.bodyHtml == RichHtml.ofPlain("I think we should go") } }
        rn.tap("refine-undo")
        until("put back with its formatting") { now(n).let { it.body == said && it.bodyHtml == html } }
    }

    @Test fun discard_leaves_the_note_alone_and_try_again_asks_the_model_again() {
        var asked = 0
        pretend(); reply = { if (++asked == 1) "I think we should go." else "I think we should go now." }
        val n = note(said); refine(n)
        row("refine-action-polish"); rn.see("refine-diff")
        row("refine-retry"); until("asked again") { calls.size == 2 }
        rn.text("now.")
        row("refine-discard"); rn.scrollTo("refine-action-polish")
        Thread.sleep(500); assertEquals(said, now(n).body)
    }

    @Test fun a_style_can_be_created_used_edited_and_deleted() {
        pretend(); reply = { "I think we should meet." }
        refine(note(said))
        row("refine-style-add")
        assertFalse("a name and an instruction are needed", rn.scrollTo("refine-style-save").isEnabled)
        rn.scrollTo("refine-style-name").text = "Boss"
        rn.scrollTo("refine-style-prompt").text = "write it for a manager"
        row("refine-style-save")
        until("stored") { settings.refineStyles.singleOrNull()?.name == "Boss" }
        val id = settings.refineStyles.single().id
        assertEquals("write it for a manager", settings.refineStyles.single().prompt); assertEquals("✨", settings.refineStyles.single().emoji)
        row("refine-style-$id"); rn.see("refine-diff")
        assertTrue(calls.single().prompt.contains("write it for a manager")); assertEquals(said, calls.single().text)
        row("refine-discard")
        row("refine-style-menu-$id"); row("refine-style-edit-$id")
        rn.scrollTo("refine-style-prompt").text = "write it for a friend"
        row("refine-style-save")
        until("edited, the same style") { settings.refineStyles.single().let { it.id == id && it.prompt == "write it for a friend" } }
        row("refine-style-menu-$id"); row("refine-style-delete-$id")
        until("deleted") { settings.refineStyles.isEmpty() }
    }

    @Test fun a_style_is_dragged_to_another_place_by_its_handle() {
        settings.refineStyles = listOf("a", "b", "c").map { RefineStyle(it, "Style $it", "🙂", "do $it") }
        pretend(); refine(note(said))
        rn.scrollTo("refine-style-handle-c")
        val from = rn.see("refine-style-handle-a").visibleCenter; val to = rn.see("refine-style-handle-c").visibleCenter
        rn.device.drag(from.x, from.y, to.x, to.y + 10, 60)
        until("a went to the end: ${settings.refineStyles.map { it.id }}") { settings.refineStyles.map { it.id } == listOf("b", "c", "a") }
    }

    @Test fun without_an_ai_model_the_rows_are_dimmed_and_say_where_to_set_one_up() {
        settings.refineStyles = listOf(RefineStyle("s1", "Boss", "🙂", "x"))
        pretend(ready = false); refine(note(said))
        rn.see("refine-not-ready")
        assertFalse(rn.scrollTo("refine-action-polish").isEnabled)
        assertFalse(rn.scrollTo("refine-style-s1").isEnabled)
        assertTrue(calls.isEmpty())
    }

    @Test fun make_tasks_reads_the_words_and_opens_the_tasks_page() {
        pretend(); val n = note("buy milk tomorrow"); refine(n)
        row("refine-action-tasks")
        rn.see("tasks-screen", 20_000)
        until("a task was made") { runBlocking { rn.deps.tasks().all() }.any { it.title.contains("milk", true) } }
        assertEquals("buy milk tomorrow", now(n).body)
    }

    @Test fun a_translation_asks_for_room_to_write_bangla() {
        pretend(); reply = { "আমি যাব" }
        refine(note("I will go")); row("refine-action-translate"); rn.see("refine-diff")
        rn.text("আমি যাব")
        assertTrue(calls.single().prompt.contains("Bangla")); assertEquals(256, calls.single().budget)
    }

    @Test fun the_free_prompt_runs_what_you_say() {
        pretend(said = "make it formal"); reply = { "Um, so I think we should go." }
        refine(note(said))
        assertFalse("nothing to run yet", rn.see("refine-run").isEnabled)
        rn.tap("refine-mic"); Thread.sleep(1_500); rn.tap("refine-mic")
        until("the words are in the field") { rn.see("refine-prompt").text == "make it formal" }
        rn.tap("refine-run"); rn.see("refine-diff")
        assertTrue(calls.single().prompt.contains("make it formal")); assertEquals(said, calls.single().text)
    }

    @Test fun a_failed_run_says_so_and_keeps_the_note() {
        pretend(); reply = { null }
        val n = note(said); refine(n); row("refine-action-polish")
        rn.scrollTo("refine-error"); assertEquals(said, now(n).body)
    }

    @Test fun a_checklist_offers_only_the_title() {
        pretend()
        val n = runBlocking { notes.upsert(Note.blank(NoteKind.List).copy(title = "Shop", items = listOf(NoteItem(1, "milk", false)))) }
        refine(n); rn.scrollTo("refine-title")
        assertFalse(exists("refine-prompt")); assertFalse(exists("refine-action-polish"))
    }

    @Test fun hearing_again_with_another_model_replaces_the_text_and_undo_puts_it_back() {
        pretend(said = "[Sad]I miss the old days[/Sad]")
        val audio = rn.deps.files().dictationAudioPath().also { rn.deps.files().file(it).writeBytes(Wav.toWavBytes(ByteArray(Wav.BYTES_PER_SECOND * 2))) }
        val tagged = "[Angry]I am so angry about this thing now[/Angry]"
        val n = note("I am so angry about this thing now") { copy(audioPath = audio, enrichText = tagged, tone = "Angry", model = "kitten-asr-small-enhanced") }
        open(n); rn.see("editor-view-tones")
        rn.tap("editor-model-chip"); rn.see("model-sheet")
        assertFalse("this note's own model", rn.see("model-row-kitten-asr-small-enhanced").isEnabled)
        assertFalse("not downloaded", exists("model-row-whisper-small"))
        rn.tap("model-row-kitten-asr-tiny")
        rn.text("I miss the old days", 20_000); Thread.sleep(800)   // the sheet is still finding its new height
        rn.tap("model-apply")
        try { until("applied") { now(n).let { it.body == "I miss the old days" && it.model == "kitten-asr-tiny" && it.bodyHtml == "<p>I miss the old days</p>" } } } catch (e: AssertionError) { throw AssertionError("replaced? ${now(n)} sheet=${exists("model-sheet")}") }
        rn.tap("model-undo")
        until("put back") { now(n).let { it.body == "I am so angry about this thing now" && it.model == "kitten-asr-small-enhanced" && it.enrichText == tagged && it.tone == "Angry" } }
        rn.see("editor-view-tones")
        rn.leave(); rn.see("home")
        rn.deps.files().delete(listOf(audio))
    }

    @Test fun refine_keeps_the_tone_tags_and_the_lens_finds_them_on_the_new_words() {
        pretend(); reply = { "I am so angry about this." }
        val tagged = "[Angry]I am so angry about this thing now[/Angry]"
        val n = note("I am so angry about this thing now") { copy(enrichText = tagged, tone = "Angry", model = "kitten-asr-small-enhanced") }
        refine(n); row("refine-action-polish"); row("refine-apply")
        until("applied") { now(n).body == "I am so angry about this." }
        Thread.sleep(800)
        assertEquals(tagged, now(n).enrichText); assertEquals("Angry", now(n).tone); assertFalse(now(n).bodyHtml!!.contains("Angry"))
        rn.device.pressBack(); rn.gone("refine-sheet"); rn.see("editor-view-tones")
    }

    private fun labelsPage() {
        rn.open(); rn.see("notes-grid"); Thread.sleep(500); rn.tap("home-menu"); rn.see("drawer-edit-labels"); Thread.sleep(500); rn.tap("drawer-edit-labels"); rn.see("labels-page")
    }

    @Test fun a_label_can_be_created_and_a_duplicate_is_refused() {
        note("x"); labelsPage()
        rn.see("label-draft").text = "errands"; rn.tap("label-create")
        rn.see("label-errands")
        rn.see("label-draft").text = "ERRANDS"; rn.tap("label-create")
        rn.text("A label with this name already exists")
        assertEquals(listOf("errands"), labels())
    }

    @Test fun a_label_is_renamed_and_the_notes_follow_and_a_taken_name_is_refused() {
        val n = note("x") { copy(labels = listOf("work")) }
        runBlocking { notes.createLabel("home") }
        labelsPage()
        rn.tap("label-edit-work"); rn.see("label-rename").text = "HOME"; rn.tap("dialog-yes")
        rn.text("A label with this name already exists")
        rn.see("label-rename").text = "office"; rn.tap("dialog-yes")
        rn.see("label-office"); rn.gone("label-rename")
        until("the note follows") { now(n).labels == listOf("office") }
        assertEquals(listOf("home", "office"), labels().sorted())
    }

    @Test fun deleting_a_label_asks_first_and_takes_it_off_the_notes() {
        val n = note("x") { copy(labels = listOf("work")) }
        labelsPage()
        rn.tap("label-delete-work"); rn.tap("dialog-cancel"); Thread.sleep(500)
        assertEquals(listOf("work"), labels())
        rn.tap("label-delete-work"); rn.tap("dialog-yes")
        rn.gone("label-work")
        until("off the note") { now(n).labels.isEmpty() }
        assertNull(labels().firstOrNull())
    }
}
