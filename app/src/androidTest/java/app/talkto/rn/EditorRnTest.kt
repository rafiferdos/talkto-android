package app.talkto.rn

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import app.talkto.model.Note
import app.talkto.model.NoteFilter
import app.talkto.model.NoteItem
import app.talkto.model.NoteKind
import app.talkto.model.NoteView
import java.util.regex.Pattern
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The new editor page, through the real window. It empties the app's notes: emulator only. */
@RunWith(AndroidJUnit4::class)
class EditorRnTest {
    @get:Rule val rn = RnRule()
    private val notes get() = rn.deps.notes()

    @Before @After fun empty() {
        rn.deps.voice().discard()
        runBlocking { notes.all().forEach { notes.deletePermanently(it.id) }; notes.query(NoteFilter(NoteView.Trash)).forEach { notes.deletePermanently(it.id) } }
    }

    private fun note(title: String, body: String = "", build: Note.() -> Note = { this }): Note = runBlocking { notes.upsert(Note.blank(NoteKind.Text).copy(title = title, body = body).build()) }
    private fun all() = runBlocking { notes.all() }
    private fun now(n: Note) = runBlocking { notes.get(n.id) }!!
    private fun until(what: String, ms: Long = 8_000, check: () -> Boolean) { val end = System.currentTimeMillis() + ms; while (!check()) { if (System.currentTimeMillis() > end) throw AssertionError("never: $what; notes now ${all()}"); Thread.sleep(100) } }
    private fun open(n: Note) { rn.open(); card(n); rn.see("note-page") }
    /** A card half under the dock would give its tap to the orb, which records: bring it up first. */
    private fun card(n: Note) {
        rn.scrollTo("note-${n.id}")
        repeat(6) { if (rn.see("note-${n.id}").visibleBounds.bottom < rn.device.displayHeight * 3 / 4) return@repeat; rn.device.swipe(rn.device.displayWidth / 2, rn.device.displayHeight / 2, rn.device.displayWidth / 2, rn.device.displayHeight * 3 / 10, 30); Thread.sleep(500) }
        Thread.sleep(300); val b = rn.see("note-${n.id}").visibleBounds; rn.device.click(b.centerX(), b.top + minOf(b.height() / 2, 60))
    }
    /** A tap on the empty paper under a short note. */
    private fun paper() { rn.device.click(rn.device.displayWidth / 2, rn.device.displayHeight * 7 / 10); Thread.sleep(800) }
    private fun writeNew() { rn.open(); rn.tap("new-text"); rn.see("note-page"); rn.see("editor-body") }
    private fun back() { rn.leave(); rn.gone("note-page"); rn.see("home") }
    private fun exists(id: String) = rn.device.hasObject(By.res(id))
    private fun ids(start: String) = rn.device.findObjects(By.res(Pattern.compile("$start-\\d+"))).sortedBy { it.visibleBounds.top }

    @Test fun typing_a_title_and_text_is_saved_by_itself() {
        writeNew()
        rn.see("editor-title").text = "Plan"
        rn.see("editor-body").text = "buy milk"
        until("saved without leaving") { all().singleOrNull()?.let { it.title == "Plan" && it.body == "buy milk" } == true }
    }

    @Test fun one_letter_then_back_is_saved() {
        writeNew(); rn.type("a"); back()
        until("the letter is stored") { all().singleOrNull()?.body == "a" }
    }

    /** The test lives in the app's process, so it cannot kill it: a note that is on disk while the page is still open survives a kill. */
    @Test fun one_letter_is_on_disk_within_a_second_without_leaving() {
        val n = note("Plan", "buy milk"); open(n)
        paper(); rn.type("a")
        until("on disk", 1_500) { now(n).body == "buy milka" }
    }

    @Test fun an_empty_new_note_leaves_nothing() {
        writeNew(); back()
        Thread.sleep(800); assertEquals(0, all().size)
    }

    @Test fun a_tap_on_the_empty_paper_under_a_short_note_puts_the_cursor_after_its_last_word() {
        val n = note("Plan", "buy milk"); open(n)
        paper(); rn.type(" and tea")
        until("added at the end") { now(n).body == "buy milk and tea" }
    }

    @Test fun a_new_note_has_the_keyboard_and_an_old_one_is_only_opened() {
        writeNew()
        until("the keyboard is up for a new note") { "mInputShown=true" in rn.device.executeShellCommand("dumpsys input_method") }
        back()
        open(note("Plan", "buy milk")); Thread.sleep(800)
        assertFalse("mInputShown=true" in rn.device.executeShellCommand("dumpsys input_method"))
    }

    @Test fun opening_and_closing_changes_nothing_for_ten_stored_notes() {
        val stored = listOf(
            "<p><b>bold</b> and <i>italic</i> <u>under</u> <s>struck</s></p>", "<p><span style=\"color: rgba(199, 75, 71, 1.0);\">red</span> words</p>",
            "<p><span style=\"background: rgba(38, 117, 209, 0.4);\">marked</span> words</p>", "<p><span style=\"font-size: 26.0px;\">large</span></p>",
            "<h1>One</h1><h2>Two</h2><h3>Three</h3>", "<ul><li>a</li><li>b</li></ul>", "<ol><li>first</li><li>second</li></ol>",
            "<p><a href=\"https://example.org\">a link</a> and <code>code()</code></p>", "<p>আজ বাংলাদেশে অনেক <b>বৃষ্টি</b> হচ্ছে।</p>", "",
        )
        val made = stored.mapIndexed { i, html -> note("Note $i", "words $i") { copy(bodyHtml = html.ifEmpty { null }) } }.map { now(it) }
        rn.open()
        for (n in made.asReversed()) { card(n); rn.see("editor-body"); Thread.sleep(600); back() }
        Thread.sleep(800)
        for (n in made) assertEquals(n.title, n, now(n))
    }

    @Test fun words_a_voice_recording_added_are_shown_and_not_written_over() {
        val n = note("Diary", "Monday"); open(n)
        runBlocking { notes.upsert(now(n).copy(body = "Monday\nTuesday", bodyHtml = "<p>Monday</p><p>Tuesday</p>")) }
        rn.text("Tuesday"); back(); Thread.sleep(500)
        assertEquals("Monday\nTuesday", now(n).body)
    }

    @Test fun it_is_locked_while_a_recording_adds_to_it_and_then_shows_the_words() {
        val n = note("Diary", "Monday"); open(n)
        rn.tap("editor-voice")
        rn.tap("live-minimize")
        rn.see("editor-recording")
        rn.tap("editor-title"); rn.type("changed")
        until("words were heard", 20_000) { rn.deps.voice().live.value.segments.isNotEmpty() }
        rn.deps.voice().stop()
        rn.gone("editor-recording", 20_000)
        rn.text("news")
        rn.leave()
        // Run after the other tests, the emulator can still hold a callback for a keyboard that is gone, and Android gives it the first Back. A person never gets there: seen by hand.
        if (rn.device.wait(Until.gone(By.res("note-page")), 4_000) != true) rn.device.pressBack()
        rn.see("home"); Thread.sleep(500)
        assertEquals("Diary", now(n).title)
        assertTrue(now(n).body, now(n).body.startsWith("Monday") && now(n).body.contains("news"))
    }

    @Test fun emptying_an_existing_note_sends_it_to_the_trash() {
        val n = note("Old", "text"); open(n)
        rn.see("editor-title").text = ""
        rn.see("editor-body").text = ""
        Thread.sleep(300); back()
        until("in the trash") { runBlocking { notes.query(NoteFilter(NoteView.Trash)) }.any { it.id == n.id } }
    }

    @Test fun ticking_moves_an_item_to_completed_and_enter_adds_a_row() {
        val n = runBlocking { notes.upsert(Note.blank(NoteKind.List).copy(title = "Shop", items = listOf(NoteItem(0, "milk", false)))) }
        open(n)
        ids("item-field").single().click(); rn.device.pressKeyCode(android.view.KeyEvent.KEYCODE_MOVE_END); rn.device.pressEnter()
        until("a second row") { ids("item-field").size == 2 }
        rn.type("eggs")   // the new row has the focus
        until("typed into the new row") { now(n).items.map { it.text } == listOf("milk", "eggs") }
        ids("check").first().click()
        rn.text("Completed items (1)")
        until("ticked and last") { now(n).items.map { it.text to it.checked } == listOf("eggs" to false, "milk" to true) }
        ids("remove").first().click()
        until("removed") { now(n).items.size == 1 }
    }

    @Test fun a_grip_drags_an_item_to_another_place() {
        val n = runBlocking { notes.upsert(Note.blank(NoteKind.List).copy(title = "Order", items = listOf("one", "two", "three").map { NoteItem(0, it, false) })) }
        open(n)
        val grips = ids("grip"); val last = ids("item").last().visibleBounds
        grips.first().drag(android.graphics.Point(grips.first().visibleCenter.x, last.bottom), 600)
        until("one is last") { now(n).items.map { it.text } == listOf("two", "three", "one") }
    }

    @Test fun text_becomes_a_checklist_line_by_line_and_back() {
        val n = note("T", "one\ntwo"); open(n)
        rn.tap("editor-menu"); rn.tap("editor-to-list")
        until("two rows") { now(n).kind == NoteKind.List && now(n).items.map { it.text } == listOf("one", "two") }
        rn.tap("editor-menu"); rn.tap("editor-to-list")
        until("text again") { now(n).kind == NoteKind.Text && now(n).body == "one\ntwo" }
    }

    @Test fun formatting_is_kept_as_html_while_the_plain_body_stays_plain() {
        writeNew(); rn.type("hello ")
        rn.tap("editor-format"); rn.tap("format-bold")
        rn.type("world")
        until("bold is stored") { all().singleOrNull()?.bodyHtml?.contains("<b>") == true }
        assertEquals("hello world", all().single().body)
    }

    @Test fun a_voice_note_with_tones_has_one_text_a_switch_and_a_model_chip() {
        val n = note("V", "I am so angry about this thing now") { copy(audioPath = "audio/x.wav", enrichText = "[Angry]I am so angry about this thing now[/Angry]", tone = "Angry", model = "kitten-asr-small-enhanced") }
        open(n)
        rn.see("editor-model-chip"); rn.text("Kitten Small")
        rn.tap("editor-view-tones"); rn.see("editor-view-plain")
        rn.see("editor-body"); rn.tap("editor-view-plain"); rn.see("editor-view-tones")
        assertFalse("a damaged recording shows no player", exists("play"))
    }

    @Test fun no_tone_switch_without_tones_and_no_chip_without_a_recording() {
        val tiny = note("Tiny", "I am so angry") { copy(audioPath = "audio/x.wav", enrichText = "[Angry]I am so angry[/Angry]", model = "kitten-asr-tiny") }
        val typed = note("Typed", "nothing special")
        open(tiny); rn.see("editor-model-chip"); Thread.sleep(800)
        assertFalse(exists("editor-view-tones") || exists("editor-view-plain")); back()
        card(typed); rn.see("editor-body"); Thread.sleep(800)
        assertFalse(exists("editor-view-tones") || exists("editor-view-plain") || exists("editor-model-chip"))
    }

    @Test fun typing_and_colouring_with_the_lens_on_leave_the_tone_out_of_the_formatting() {
        val tagged = "[Angry]I am so angry about this thing now[/Angry]"
        val n = note("V", "I am so angry about this thing now") { copy(audioPath = "audio/x.wav", enrichText = tagged, tone = "Angry", model = "kitten-asr-small-enhanced") }
        open(n); rn.see("editor-view-tones")
        paper(); rn.type(" and more")
        until("typed") { now(n).body.endsWith("and more") }
        val b = rn.see("editor-body").visibleBounds; val d = rn.app.resources.displayMetrics.density
        rn.device.swipe(b.left + (30 * d).toInt(), b.top + (12 * d).toInt(), b.left + (30 * d).toInt(), b.top + (12 * d).toInt(), 200)   // a long press selects the word
        rn.see("format-bar")
        repeat(4) { if (!exists("format-colour")) rn.see("format-bar").swipe(androidx.test.uiautomator.Direction.LEFT, 0.7f) }
        rn.tap("format-colour"); rn.tap("format-swatch-red")
        until("coloured") { now(n).bodyHtml?.contains("color") == true }
        val saved = now(n)
        assertFalse(saved.bodyHtml!!, saved.bodyHtml!!.contains("background") || saved.bodyHtml!!.contains("Angry"))
        assertEquals(tagged, saved.enrichText)
        assertEquals("Angry", saved.tone)
    }

    @Test fun a_note_started_in_a_label_view_carries_the_label() {
        note("a", "b") { copy(labels = listOf("work")) }
        rn.open(); rn.see("notes-grid"); Thread.sleep(500); rn.tap("home-menu"); rn.see("drawer-label-work"); Thread.sleep(500); rn.tap("drawer-label-work"); rn.gone("drawer")
        rn.tap("new-text"); rn.see("editor-title").text = "x"
        until("labelled") { all().any { it.title == "x" && "work" in it.labels } }
    }

    @Test fun pin_colour_labels_and_delete() {
        note("other", "b") { copy(labels = listOf("work")) }
        val n = note("Plan", "buy milk"); open(n)
        rn.tap("editor-pin"); until("pinned") { now(n).pinned }
        rn.tap("editor-colour"); rn.tap("colour-Teal"); until("teal") { now(n).color == "Teal" }
        rn.tap("editor-labels"); rn.tap("editor-label-work"); until("labelled") { "work" in now(n).labels }
        rn.device.pressBack(); rn.gone("editor-label-work"); rn.see("editor-label-chip-work")
        rn.tap("editor-menu"); rn.tap("editor-delete"); rn.see("home")
        until("in the trash") { runBlocking { notes.query(NoteFilter(NoteView.Trash)) }.any { it.id == n.id } }
    }

    @Test fun a_dragged_page_can_be_caught_and_put_back() {
        open(note("Plan", "buy milk"))
        val x = rn.device.displayWidth / 2; val top = rn.see("editor-back").visibleBounds.centerY(); val h = rn.device.displayHeight
        rn.device.swipe(x, top, x, top + h / 20, 60)   // a short, slow pull: it springs back
        rn.see("note-page"); Thread.sleep(600); rn.see("editor-back")
        rn.device.swipe(x, top, x, top + h / 2, 30)    // a long one puts it away
        check(rn.device.wait(Until.gone(By.res("note-page")), 8_000) == true); rn.see("home")
    }

    @Test fun a_new_note_grows_again_after_one_was_closed() {
        writeNew(); rn.type("first"); back()
        rn.tap("new-text"); rn.see("editor-body"); rn.type("second"); back()
        until("two notes") { all().map { it.body }.sorted() == listOf("first", "second") }
    }
}
