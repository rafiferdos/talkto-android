package app.talkto.rn

import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import app.talkto.MainActivity
import app.talkto.model.Note
import app.talkto.model.NoteFilter
import app.talkto.model.NoteItem
import app.talkto.model.NoteKind
import app.talkto.model.NoteView
import app.talkto.model.Task
import app.talkto.model.TaskBoard
import app.talkto.tasks.ReminderReceiver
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

/** The new Home, through the real window. Every case of the old Home tests is here (the table is in docs/rn/PROGRESS.md). It empties the app's notes and tasks: emulator only. */
@RunWith(AndroidJUnit4::class)
class HomeRnTest {
    @get:Rule val rn = RnRule()
    private val notes get() = rn.deps.notes()
    private val device get() = rn.device

    private val tones = app.talkto.model.ToneRules.current
    @Before fun empty() { app.talkto.model.ToneRules.current = app.talkto.model.ToneRules.Everything; wipe() }
    @After fun tearDown() { wipe(); app.talkto.model.ToneRules.current = tones }
    private fun wipe() = runBlocking {
        notes.all().forEach { notes.deletePermanently(it.id) }
        notes.labels().forEach { notes.deleteLabel(it) }
        rn.deps.tasks().let { t -> val b = t.board(); t.commit(b, TaskBoard()) }
        if (notes.query(NoteFilter()).isNotEmpty()) error("notes left")
    }

    private fun note(title: String, body: String = "", kind: NoteKind = NoteKind.Text, build: Note.() -> Note = { this }): Note = runBlocking { notes.upsert(Note.blank(kind).copy(title = title, body = body).build()) }
    private fun all(view: NoteView = NoteView.Notes) = runBlocking { notes.query(NoteFilter(view)) }
    private fun card(n: Note) = rn.see("note-${n.id}")
    private fun until(what: String, ok: () -> Boolean) { val end = System.currentTimeMillis() + 8_000; while (!ok()) { check(System.currentTimeMillis() < end) { what }; Thread.sleep(100) } }
    private fun drawer(id: String) { rn.see("notes-grid"); sleep(500); rn.tap("home-menu"); rn.see(id); sleep(500); rn.tap(id) }   // a row clicked while the drawer still slides is missed
    private fun select(n: Note) { card(n).longClick(); rn.see("selection-bar") }
    private fun yes() = rn.tap("android:id/button1")
    private fun undo() = rn.tap("snack-undo")
    private fun bounds(id: String): Rect = rn.see(id).visibleBounds
    private fun sleep(ms: Long = 700) = Thread.sleep(ms)
    private fun swipe(o: UiObject2, way: Direction, part: Float) { o.setGestureMargins(150, 0, 150, 0); o.swipe(way, part, 1_200) }

    // ---- HomeNotesTest ----

    @Test fun an_empty_home_says_where_notes_will_appear() {
        rn.open(); rn.text("Say your first note"); rn.text("Tap the orb below")
    }

    @Test fun notes_and_checklists_show_as_cards_and_a_tap_opens_one() {
        val n = note("Trip", "book the hotel by Friday")
        val l = note("Shopping", kind = NoteKind.List) { copy(items = listOf(NoteItem(0, "milk", true), NoteItem(0, "eggs", false))) }
        rn.open(); card(n); card(l); rn.text("book the hotel"); rn.text("eggs"); rn.text("1 completed item"); rn.text("2 notes")
        card(n).click(); rn.see("editor-body")
        device.pressBack(); rn.see("home"); card(n)
    }

    @Test fun pinned_notes_get_their_own_section_above_the_others() {
        val a = note("Old one"); val b = note("Kept on top") { copy(pinned = true) }
        rn.open()
        assertTrue(rn.text("Pinned").visibleBounds.top < card(b).visibleBounds.top)
        assertTrue(card(b).visibleBounds.top < rn.text("Today").visibleBounds.top)
        assertTrue(rn.text("Today").visibleBounds.top < card(a).visibleBounds.top)
    }

    @Test fun without_pinned_notes_there_is_no_pinned_section() {
        card(note("Only one").also { rn.open() })
        assertNull(device.findObject(By.text("Pinned"))); assertNull(device.findObject(By.text("Others")))
    }

    @Test fun the_view_switch_makes_the_cards_compact_and_back() {
        val n = note("Title", "first words\nsecond words\nthird words")
        rn.open()
        val tall = card(n).visibleBounds.height()
        drawer("home-view"); until("compact") { bounds("note-${n.id}").height() < tall }
        assertTrue("switch on", rn.see("home-view").isChecked)
        rn.tap("home-view"); until("full again") { !rn.see("home-view").isChecked }
        device.pressBack(); until("as before") { bounds("note-${n.id}").height() == tall }
    }

    @Test fun a_new_note_and_a_new_list_can_be_made() {
        rn.open(); rn.tap("new-text"); rn.see("editor-body"); rn.leave(); rn.see("home")
        drawer("new-list"); rn.tap("editor-title"); rn.type("groceries"); device.pressBack(); rn.see("home")
        until("a list was made") { all().any { it.title == "groceries" && it.kind == NoteKind.List } }
    }

    @Test fun the_dock_opens_tasks_and_the_notetaker() {
        rn.open(); rn.tap("open-tasks"); rn.see("tasks-screen"); device.pressBack(); rn.see("home")
        rn.tap("open-meetings"); rn.see("old-page"); device.pressBack(); rn.see("home")
    }

    @Test fun a_note_made_inside_a_label_view_carries_that_label() {
        note("Filed") { copy(labels = listOf("work")) }; note("Loose")
        rn.open(); drawer("drawer-label-work"); rn.text("1 note")
        rn.tap("new-text"); rn.tap("editor-body"); rn.type("made under the label"); device.pressBack(); rn.see("home")
        until("the label came along") { all().any { it.body == "made under the label" && it.labels == listOf("work") } }
    }

    @Test fun archive_and_trash_have_their_own_empty_messages() {
        rn.open(); drawer("drawer-archive"); rn.text("Your archived notes appear here"); rn.gone("new-voice")
        drawer("drawer-trash"); rn.text("No notes in the trash"); rn.text("Notes you delete stay here for 7 days.")
    }

    // ---- HomeSelectionTest ----

    @Test fun a_long_press_selects_a_card_and_more_taps_add_to_the_selection() {
        val a = note("A"); val b = note("B"); note("C")
        rn.open(); select(a); rn.text("1 selected")
        card(b).click(); rn.text("2 selected"); rn.gone("editor-body", 500)
        card(b).click(); rn.text("1 selected")
        rn.tap("sel-clear"); rn.gone("selection-bar")
    }

    @Test fun select_all_selects_every_visible_note() {
        val a = note("A"); note("B"); note("C")
        rn.open(); select(a); rn.tap("sel-more"); rn.tap("sel-all"); rn.text("3 selected")
    }

    @Test fun pinning_the_selection_moves_it_into_the_pinned_section() {
        val a = note("A"); note("B")
        rn.open(); select(a); rn.tap("sel-pin"); rn.gone("selection-bar"); rn.text("Pinned")
        until("pinned") { all().first { it.id == a.id }.pinned }
    }

    @Test fun archiving_shows_an_undo_and_undo_brings_the_note_back_pinned_as_before() {
        val a = note("A") { copy(pinned = true) }
        rn.open(); select(a); rn.tap("sel-archive"); rn.text("Note archived"); rn.gone("note-${a.id}")
        undo(); card(a)
        until("back, still pinned") { all().any { it.id == a.id && it.pinned && !it.archived } }
    }

    @Test fun trashing_two_notes_says_so_in_the_plural_and_undo_restores_both() {
        val a = note("A"); val b = note("B")
        rn.open(); select(a); card(b).click(); rn.tap("sel-trash"); rn.text("2 notes moved to the trash"); rn.gone("note-${a.id}")
        undo(); card(a); card(b); until("both back") { all().size == 2 }
    }

    @Test fun a_new_message_replaces_the_pending_undo() {
        val a = note("A"); val b = note("B")
        rn.open(); select(a); rn.tap("sel-archive"); rn.text("Note archived")
        select(b); rn.tap("sel-trash"); rn.text("Note moved to the trash"); sleep()
        assertEquals(1, device.findObjects(By.res("snack-undo")).size)
        undo(); card(b); rn.gone("note-${a.id}", 1_000)
    }

    @Test fun in_the_trash_the_bar_offers_only_restore_and_delete_forever() {
        val a = note("A"); runBlocking { notes.trash(a.id) }
        rn.open(); drawer("drawer-trash"); rn.see("trash-empty"); select(a)
        rn.see("sel-restore"); rn.see("sel-forever")
        for (id in listOf("sel-pin", "sel-colour", "sel-archive", "sel-trash", "sel-more")) assertNull(id, device.findObject(By.res(id)))
        rn.tap("sel-restore"); rn.gone("note-${a.id}"); until("restored") { all().any { it.id == a.id } }
    }

    @Test fun delete_forever_asks_first_in_the_singular_and_then_removes_the_note() {
        val a = note("A"); runBlocking { notes.trash(a.id) }
        rn.open(); drawer("drawer-trash"); select(a); rn.tap("sel-forever"); rn.text("Delete this note forever?")
        assertEquals(1, all(NoteView.Trash).size)
        yes(); until("gone for good") { all(NoteView.Trash).isEmpty() }
    }

    @Test fun empty_trash_asks_first_then_clears_everything() {
        listOf(note("A"), note("B")).forEach { runBlocking { notes.trash(it.id) } }
        rn.open(); drawer("drawer-trash"); rn.tap("trash-empty"); rn.text("Empty the trash?")
        yes(); until("cleared") { all(NoteView.Trash).isEmpty() }; rn.text("Trash emptied")
    }

    @Test fun colouring_the_selection_changes_the_note_colour() {
        val a = note("A")
        rn.open(); select(a); rn.tap("sel-colour"); rn.tap("colour-Blue")
        until("blue") { all().first().color == "Blue" }
    }

    @Test fun duplicate_makes_a_copy_and_copy_text_formats_a_checklist() {
        val l = note("Groceries", kind = NoteKind.List) { copy(audioPath = "audio/a.wav", items = listOf(NoteItem(0, "milk", true), NoteItem(0, "eggs", false))) }
        rn.open(); select(l); rn.tap("sel-more"); rn.tap("sel-copy")
        val clipboard = rn.app.getSystemService(ClipboardManager::class.java)
        until("copied") { var t: String? = null; androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().runOnMainSync { t = clipboard.primaryClip?.getItemAt(0)?.text?.toString() }; t == "Groceries\n☑ milk\n☐ eggs" }
        rn.gone("selection-bar")
        select(l); rn.tap("sel-more"); rn.tap("sel-duplicate")
        until("two now, and the copy has no recording") { all().size == 2 && all().any { it.title.contains("copy", ignoreCase = true) && it.audioPath == null } }
    }

    // ---- HomeToneTest ----

    @Test fun a_toned_voice_note_shows_its_mood_strip_and_a_plain_note_does_not() {
        note("Plain note", "nothing special")
        val f = note("Furious", "I am so angry") { copy(audioPath = "audio/a.wav", tone = "Angry", enrichText = "[Angry]I am so angry[/Angry]") }
        val c = note("Cheerful", "ha ha") { copy(audioPath = "audio/b.wav", tone = "Laughing", enrichText = "[Laughing]ha ha[/Laughing]") }
        rn.open(); card(f); card(c); rn.text("Angry"); assertEquals(2, device.findObjects(By.res("mood-strip")).size)
    }

    @Test fun picking_a_tone_in_the_search_keeps_only_notes_that_sounded_that_way_and_leaving_returns_home() {
        val plain = note("Plain note", "nothing special")
        note("Furious", "I am so angry") { copy(audioPath = "audio/a.wav", tone = "Angry", enrichText = "[Angry]I am so angry[/Angry]") }
        rn.open(); card(plain); rn.tap("home-search"); rn.tap("find-tone-Angry")
        rn.gone("note-${plain.id}"); rn.text("Furious")
        rn.tap("search-close"); rn.see("home"); card(plain)
    }

    // ---- HomeBarTest ----

    @Test fun back_closes_the_menu_then_the_section_and_then_the_search() {
        note("Milk tea")
        rn.open(); rn.see("notes-grid"); rn.tap("home-menu"); rn.see("drawer-trash"); device.pressBack(); rn.gone("drawer-trash"); rn.see("new-voice")
        drawer("drawer-archive"); rn.text("Your archived notes"); device.pressBack(); rn.text("Milk tea")
        rn.tap("home-search"); rn.see("search-start"); rn.leave(); rn.gone("search-start"); rn.see("home"); rn.text("Milk tea")
    }

    @Test fun selecting_does_not_move_the_notes() {
        val n = (0..3).map { note("note $it") }.first()
        rn.open(); val before = card(n).visibleBounds.top
        select(n); sleep(); assertEquals(before, card(n).visibleBounds.top)
    }

    @Test fun reading_on_folds_the_dock_into_the_orb_and_the_orb_does_not_move() {
        repeat(30) { note("note $it", "words ".repeat(it % 9 + 1)) }
        rn.open(); rn.see("notes-grid"); sleep(1_000); val orb = bounds("new-voice"); rn.see("open-tasks")   // a swipe before the rows are in scrolls nothing
        device.swipe(device.displayWidth / 2, device.displayHeight * 2 / 3, device.displayWidth / 2, device.displayHeight / 3, 20)
        rn.gone("open-tasks"); assertEquals(orb, bounds("new-voice"))
        device.swipe(device.displayWidth / 2, device.displayHeight / 3, device.displayWidth / 2, device.displayHeight * 2 / 3, 20)
        rn.see("open-tasks"); assertEquals(orb, bounds("new-voice"))
    }

    private fun dockStandsApart() {
        val all = listOf("open-meetings", "open-tasks", "new-voice", "new-text", "home-search").map { id -> device.findObjects(By.res(id)).map { it.visibleBounds }.maxBy { it.top } }
        val least = (47.5f * rn.app.resources.displayMetrics.density).toInt()
        all.forEach { assertTrue("big enough for a thumb: $it", it.width() >= least && it.height() >= least) }
        all.zipWithNext().forEach { (a, b) -> assertTrue("they stand apart: $a $b", a.right <= b.left) }
    }

    @Test fun the_dock_has_room_for_everything_on_a_small_and_a_wide_screen() {
        try {
            for (size in listOf("1080x2400", "840x1600", "2100x2400")) {   // 411, 320 and 800 dp wide
                device.executeShellCommand("wm size $size"); sleep(1_500); rn.open(); sleep(); dockStandsApart()
            }
        } finally { device.executeShellCommand("wm size reset"); sleep(1_500) }
    }

    @Test fun the_badge_counts_what_the_tasks_page_shows_for_today() {
        val now = System.currentTimeMillis(); val tasks = rn.deps.tasks()
        runBlocking { tasks.upsert(Task(title = "late", dueAt = now - 86_400_000, dueHasTime = true)); tasks.upsert(Task(title = "today", dueAt = now)); tasks.upsert(Task(title = "some day")); tasks.upsert(Task(title = "next week", dueAt = now + 7 * 86_400_000L)) }
        rn.open()
        until("two for today") { rn.see("open-tasks").contentDescription == "Tasks, 2 for today" }
        rn.text("2 tasks today")
    }

    // ---- new ----

    @Test fun ten_thousand_letters_and_none_at_all() {
        val long = note("Long", "word ".repeat(2_000)); val none = note("", "")
        rn.open(); card(none); card(long)
        assertTrue("three lines at most", card(long).visibleBounds.height() < device.displayHeight / 3)
    }

    @Test fun bangla_title_is_not_cut() {
        val title = "শ্রীমঙ্গলের বিজ্ঞান ও ক্ষমতা"
        card(note(title).also { rn.open() })
        val line = 29 * rn.app.resources.displayMetrics.scaledDensity
        assertTrue(rn.text(title).visibleBounds.height() >= line - 1)
    }

    @Test fun text_at_200_percent_keeps_the_orb_free() {
        val before = device.executeShellCommand("settings get system font_scale").trim()
        try {
            device.executeShellCommand("settings put system font_scale 2.0"); sleep(1_500)
            note("Big words", "still readable"); rn.open(); sleep(); dockStandsApart()
        } finally { device.executeShellCommand("settings put system font_scale ${before.toFloatOrNull() ?: 1.0f}"); sleep(1_500) }
    }

    @Test fun swipe_left_archives_and_undo_brings_it_back_pinned() {
        val a = note("Swipe me", "and back") { copy(pinned = true) }
        rn.open(); swipe(card(a), Direction.LEFT, 0.45f); rn.text("Note archived")
        until("archived") { all(NoteView.Archive).any { it.id == a.id } }
        undo(); card(a); until("back, pinned") { all().any { it.id == a.id && it.pinned } }
    }

    @Test fun swipe_far_left_trashes_and_swipe_right_pins() {
        val a = note("Throw me", "away"); val b = note("Pin me", "up")
        rn.open(); swipe(card(a), Direction.LEFT, 0.95f); rn.text("Note moved to the trash"); until("trashed") { all(NoteView.Trash).any { it.id == a.id } }
        swipe(card(b), Direction.RIGHT, 0.45f); until("pinned") { all().first { it.id == b.id }.pinned }; rn.text("Pinned")
    }

    // ---- the card that grows into a page ----

    @Test fun back_during_the_transition_returns_to_home_once() {
        val n = note("Grow", "and turn round")
        rn.open(); card(n).click(); sleep(100); device.pressBack(); sleep(1_200)   // mid-growth; before the router has added the page (some 30 ms) this is Back on Home
        rn.see("home"); card(n); assertEquals(rn.app.packageName, device.currentPackageName)
        card(n).click(); rn.see("editor-body"); sleep(); device.pressBack(); device.pressBack(); sleep(1_200)
        card(n); assertEquals("two quick Backs do not leave the app", rn.app.packageName, device.currentPackageName)
    }

    @Test fun back_on_a_page_above_a_note_leaves_the_note_open() {
        val n = note("Underneath", "stays"); val task = runBlocking { rn.deps.tasks().upsert(Task(title = "above the note")) }
        rn.open(); card(n).click(); rn.see("editor-body"); sleep()
        rn.app.startActivity(Intent(rn.app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(ReminderReceiver.EXTRA_ID, task.id))
        rn.text("Add a sub-task"); sleep(); device.pressBack(); sleep(1_200); rn.see("tasks-screen")   // the sheet
        device.pressBack(); sleep(1_200)   // the tasks page
        rn.see("editor-body"); rn.tap("editor-body"); rn.type(" usable"); device.pressBack(); rn.see("home"); card(n)
        val end = System.currentTimeMillis() + 8_000; while (!all().first { it.id == n.id }.body.contains("usable") && System.currentTimeMillis() < end) sleep(100)
        assertTrue("the note took the words: ${all().map { it.title to it.body }}", all().first { it.id == n.id }.body.contains("usable"))
        assertFalse(device.hasObject(By.res("editor-body")))
    }
}
