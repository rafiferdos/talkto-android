package app.talkto.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeSettings
import app.talkto.model.NoteFilter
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
        EditorViewModel(fx.repo, fx.files, fx.context, SavedStateHandle(mapOf("id" to id, "kind" to kind, "label" to label)))

    private fun show(vm: EditorViewModel) = compose.setContent {
        TalktoTheme(ThemeSettings(dynamicColor = false)) { CompositionLocalProvider(LocalFileStore provides fx.files) { EditorScreen(onBack = {}, vm = vm) } }
    }

    private fun all() = runBlocking(Dispatchers.IO) { fx.repo.all() }

    @Test fun typing_a_title_and_text_is_saved_by_itself() {
        show(vm())
        compose.onNodeWithTag("editor-title").performTextInput("Plan")
        compose.onNodeWithTag("editor-body").performTextInput("buy milk")
        compose.waitUntil(15_000) { all().size == 1 }
        val n = all().single()
        assertEquals("Plan", n.title); assertEquals("buy milk", n.body)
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

    @Test fun a_note_started_in_a_label_view_carries_the_label() {
        val v = vm(label = "work"); show(v)
        compose.onNodeWithTag("editor-title").performTextInput("x")
        compose.waitUntil(15_000) { all().isNotEmpty() }
        assertTrue("work" in all().single().labels)
    }
}
