package app.talkto.ui

import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeSettings
import app.talkto.model.NoteFilter
import kotlinx.coroutines.launch
import app.talkto.model.NoteKind
import app.talkto.model.NoteView
import app.talkto.ui.editor.EditorScreen
import app.talkto.ui.editor.EditorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditorTest {
    @get:Rule val compose = createComposeRule()
    private val fx = HomeFixture()

    private fun vm(id: Long = 0, kind: String = "Text", label: String = "") =
        EditorViewModel(fx.repo, fx.files, fx.context, SavedStateHandle(mapOf("id" to id, "kind" to kind, "label" to label)), fx.controller)

    private fun show(vm: EditorViewModel) = compose.setContent {
        TalktoTheme(ThemeSettings(dynamicColor = false)) { CompositionLocalProvider(LocalFileStore provides fx.files) { EditorScreen(onBack = {}, vm = vm) } }
    }

    private fun all() = runBlocking(Dispatchers.IO) { fx.repo.all() }

    @Test fun typing_a_title_and_text_is_saved_by_itself() {
        show(vm())
        compose.onNodeWithTag("editor-title").performTextInput("Plan")
        compose.onNodeWithTag("editor-body").performTextInput("buy milk")
        compose.waitUntil(15_000) { all().singleOrNull()?.body == "buy milk" }
        val n = all().single()
        assertEquals("Plan", n.title); assertEquals("buy milk", n.body)
    }

    @Test fun a_tap_on_the_empty_paper_under_a_short_note_puts_the_cursor_after_its_last_word() {
        val n = fx.note("Plan", "buy milk")
        val v = vm(n.id); show(v)
        compose.waitUntil(3_000) { v.state.value.loaded }
        compose.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(centerX, height * 0.7f)) }
        compose.onNodeWithTag("editor-body").assertIsFocused()
        compose.onNodeWithTag("editor-body").performTextInput(" and tea")
        compose.waitUntil(15_000) { all().single().body == "buy milk and tea" }
    }

    @Test fun words_a_voice_recording_added_are_shown_and_not_written_over() {   // 0.7 P1 bug B
        val n = fx.note("Diary", "Monday")
        val v = vm(n.id); show(v)
        compose.waitUntil(3_000) { v.state.value.loaded }
        runBlocking { fx.repo.upsert(fx.repo.get(n.id)!!.copy(body = "Monday\nTuesday", bodyHtml = "<p>Monday</p><p>Tuesday</p>")) }   // what the controller does after a recording
        compose.waitUntil(5_000) { v.state.value.body == "Monday\nTuesday" }
        runBlocking { v.flush() }
        assertEquals("Monday\nTuesday", all().single().body)
    }

    @Test fun the_editor_stays_locked_until_the_recorded_words_are_shown() {   // the gap between "saved" and "shown"
        val n = fx.note("Diary", "Monday")
        val v = vm(n.id); show(v)
        compose.waitUntil(3_000) { v.state.value.loaded }
        val seen = java.util.Collections.synchronizedList(mutableListOf<Pair<Boolean, String>>())   // every state the editor passes through
        val watcher = kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.Unconfined) { v.state.collect { seen += it.recording to it.body } }
        fx.controller.appendTo = n.id
        fx.controller.beginRecording()
        compose.waitUntil(5_000) { v.state.value.recording }
        runBlocking { kotlinx.coroutines.withTimeout(20_000) { while (fx.controller.live.value.segments.isEmpty()) kotlinx.coroutines.delay(40) } }
        fx.controller.stop()
        compose.waitUntil(20_000) { !v.state.value.recording }
        watcher.cancel()
        val firstLocked = seen.indexOfFirst { it.first }
        assertTrue("never unlocked before the new words were shown: $seen", seen.drop(firstLocked).none { !it.first && !it.second.contains("Please remind me") })
        assertTrue(v.state.value.body, v.state.value.body.contains("Please remind me"))   // unlocked only after the new words are here
        assertEquals(all().single().body, v.state.value.body)
    }

    @Test fun leaving_a_note_that_was_not_changed_writes_nothing() {
        val n = fx.note("Same", "text")
        val v = vm(n.id); show(v)
        compose.waitUntil(3_000) { v.state.value.loaded }
        val rev = all().single().rev
        runBlocking { v.flush() }
        assertEquals(rev, all().single().rev)
    }

    @Test fun while_a_recording_adds_to_the_note_it_is_read_only() {
        val n = fx.note("Diary", "Monday")
        val v = vm(n.id); show(v)
        compose.waitUntil(3_000) { v.state.value.loaded }
        fx.controller.appendTo = n.id
        fx.controller.beginRecording()
        try {
            compose.waitUntil(5_000) { v.state.value.recording }
            compose.onNodeWithTag("editor-recording").assertExists()
            compose.runOnUiThread { v.setTitle("changed") }
            assertEquals("Diary", v.state.value.title)
        } finally { fx.controller.drop() }
        compose.waitUntil(5_000) { !v.state.value.recording }
    }

    @Test fun a_new_note_has_the_cursor_and_an_old_one_is_only_opened() {
        var v by androidx.compose.runtime.mutableStateOf(vm())
        compose.setContent { TalktoTheme(ThemeSettings(dynamicColor = false)) { androidx.compose.runtime.key(v) { CompositionLocalProvider(LocalFileStore provides fx.files) { EditorScreen(onBack = {}, vm = v) } } } }
        compose.waitUntil(3_000) { v.state.value.loaded }; compose.onNodeWithTag("editor-body").assertIsFocused()
        v = vm(fx.note("Plan", "buy milk").id)
        compose.waitUntil(3_000) { v.state.value.loaded }; compose.onNodeWithTag("editor-body").assertIsNotFocused()
    }

    @Test fun a_new_note_left_empty_is_never_stored() {
        val v = vm(); show(v)
        compose.waitUntil(3_000) { v.state.value.loaded }
        runBlocking { v.flush() }
        assertEquals(0, all().size)
    }

    @Test fun emptying_an_existing_note_sends_it_to_the_trash() {
        val n = fx.note("Old", "text")
        val v = vm(n.id); show(v)
        compose.waitUntil(3_000) { v.state.value.loaded }
        compose.runOnUiThread { v.setTitle(""); v.setBody("") }
        runBlocking { v.flush() }
        assertEquals(1, runBlocking(Dispatchers.IO) { fx.repo.query(NoteFilter(NoteView.Trash)) }.size)
    }

    @Test fun ticking_moves_an_item_to_completed_and_enter_adds_a_row() {
        val v = vm(kind = "List"); show(v)
        compose.waitUntil(3_000) { v.state.value.items.isNotEmpty() }
        val first = v.state.value.items.single().key
        compose.onNodeWithTag("item-$first").performTextInput("milk")
        compose.runOnUiThread { v.addItemAfter(first) }
        compose.waitUntil(3_000) { v.state.value.items.size == 2 }
        compose.runOnUiThread { v.toggleItem(first) }
        val items = v.state.value.items
        assertEquals(listOf(false, true), items.map { it.checked })   // the ticked row sits last
        assertEquals("milk", items.last().text)
        compose.waitUntil(15_000) { all().isNotEmpty() }
        assertEquals(NoteKind.List, all().single().kind)
    }

    @Test fun text_becomes_a_checklist_line_by_line_and_back() {
        val n = fx.note("T", "one\ntwo")
        val v = vm(n.id); show(v)
        compose.waitUntil(3_000) { v.state.value.loaded }
        compose.runOnUiThread { v.toggleKind() }
        assertEquals(listOf("one", "two"), v.state.value.items.map { it.text })
        compose.runOnUiThread { v.toggleKind() }
        assertEquals("one\ntwo", v.state.value.body)
    }

    @Test fun formatting_is_kept_as_html_while_the_plain_body_stays_plain() {
        val v = vm(); show(v)
        compose.onNodeWithTag("editor-body").performTextInput("hello ")
        compose.onNodeWithTag("editor-format").performClick()
        compose.onNodeWithTag("format-bold").performClick()
        compose.onNodeWithTag("editor-body").performTextInput("world")
        compose.waitUntil(15_000) { all().isNotEmpty() && all().single().bodyHtml?.contains("world") == true }
        val n = all().single()
        assertEquals("hello world", n.body)
        assertTrue(n.bodyHtml!!, n.bodyHtml!!.contains("<b>") || n.bodyHtml!!.contains("font-weight"))
    }

    @Test fun a_note_opens_with_its_formatting_and_opening_it_does_not_change_it() {
        val n = fx.note("F", "plain words") { copy(bodyHtml = "<p>plain <b>words</b></p>") }
        val before = n.updatedAt
        val v = vm(n.id); show(v)
        compose.waitUntil(3_000) { v.state.value.loaded }
        compose.waitForIdle()
        Thread.sleep(1_500)
        assertEquals(before, runBlocking(Dispatchers.IO) { fx.repo.get(n.id) }!!.updatedAt)
        compose.onNodeWithTag("editor-body").assertExists()
    }

    @Test fun a_voice_note_with_tones_has_one_text_and_a_switch() {
        val n = fx.note("V", "I am so angry about this thing now") { copy(audioPath = "audio/x.wav", enrichText = "[Angry]I am so angry about this thing now[/Angry]", tone = "Angry") }
        val v = vm(n.id); show(v)
        compose.waitUntil(3_000) { v.state.value.loaded }
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag("editor-view-tones")).fetchSemanticsNodes().isNotEmpty() }   // the lens is on
        compose.onNodeWithTag("editor-view-tones").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag("editor-view-plain")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("editor-body").assertExists()
        compose.onNodeWithTag("editor-copy").assertExists()
    }

    @Test fun a_note_started_in_a_label_view_carries_the_label() {
        val v = vm(label = "work"); show(v)
        compose.onNodeWithTag("editor-title").performTextInput("x")
        compose.waitUntil(15_000) { all().isNotEmpty() }
        assertTrue("work" in all().single().labels)
    }
}
