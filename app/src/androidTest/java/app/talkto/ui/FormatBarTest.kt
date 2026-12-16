package app.talkto.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeSettings
import app.talkto.ui.editor.EditorScreen
import app.talkto.ui.editor.EditorViewModel
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 0.7 P4: every format of the bar survives a save and a reload. Each test seeds "hello world", selects "world", presses the bar's button, waits for the saved
 * HTML, then loads that HTML into a fresh editor state and checks the same format is still there and a second save gives the same HTML.
 */
@RunWith(AndroidJUnit4::class)
class FormatBarTest {
    @get:Rule val compose = createComposeRule()
    private val fx = HomeFixture()
    @After fun tearDown() = fx.close()

    private fun exists(tag: String) = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

    /** Opens a seeded note, selects "world" (so the bar shows by itself), runs [steps], and returns the HTML as it was saved. */
    private fun run(html: String? = null, steps: () -> Unit): Pair<EditorViewModel, String> {
        val n = fx.note("F", "hello world") { copy(bodyHtml = html) }
        val v = EditorViewModel(fx.repo, fx.files, fx.context, SavedStateHandle(mapOf("id" to n.id, "kind" to "Text", "label" to "")), fx.controller)
        compose.setContent { TalktoTheme(ThemeSettings(dynamicColor = false)) { CompositionLocalProvider(LocalFileStore provides fx.files) { EditorScreen(onBack = {}, vm = v) } } }
        compose.waitUntil(5_000) { v.state.value.loaded }
        compose.waitForIdle()
        compose.onNodeWithTag("editor-body").performTextInputSelection(TextRange(6, 11))
        compose.waitUntil(5_000) { exists("format-bar") }            // a selection brings the bar up
        steps()
        compose.waitForIdle()
        // the editor reports a change on a later frame: flush until the saved HTML differs from what the note started with (up to 6 s)
        var saved = n.bodyHtml.orEmpty()
        for (i in 0 until 12) { Thread.sleep(500); compose.waitForIdle(); runBlocking { v.flush() }; saved = runBlocking(Dispatchers.IO) { fx.repo.get(n.id) }!!.bodyHtml.orEmpty(); if (saved != n.bodyHtml.orEmpty()) break }
        return v to saved
    }

    private fun click(tag: String) { compose.waitUntil(5_000) { exists(tag) }; compose.onNodeWithTag(tag).performScrollTo().performClick(); compose.waitForIdle() }   // the bar scrolls sideways: a button can be off screen

    /** What `body_html` has to say after a reload: loading it and writing it again changes nothing, and [marks] are in it. */
    private fun assertRoundTrip(html: String, vararg marks: String) {
        marks.forEach { assertTrue("$it not in $html", html.contains(it)) }
        val again = RichTextState().also { it.setHtml(html) }.toHtml()
        marks.forEach { assertTrue("$it lost on reload: $again", again.contains(it)) }
        assertEquals(again, RichTextState().also { it.setHtml(again) }.toHtml())
    }

    @Test fun bold() = assertRoundTrip(run { click("format-bold") }.second, "<b>")
    @Test fun italic() = assertRoundTrip(run { click("format-italic") }.second, "<i>")
    @Test fun underline() = assertRoundTrip(run { click("format-underline") }.second, "<u>")
    @Test fun strike() = assertRoundTrip(run { click("format-strike") }.second, "<s>")
    @Test fun inline_code() = assertRoundTrip(run { click("format-code") }.second, "<code>")
    @Test fun heading_1() = assertRoundTrip(run { click("format-h1") }.second, "<h1")
    @Test fun heading_2() = assertRoundTrip(run { click("format-h2") }.second, "<h2")
    @Test fun heading_3() = assertRoundTrip(run { click("format-h3") }.second, "<h3")
    @Test fun bullets() = assertRoundTrip(run { click("format-bullets") }.second, "<ul>", "<li>")
    @Test fun numbers() = assertRoundTrip(run { click("format-numbers") }.second, "<ol>", "<li>")

    @Test fun text_colour_and_a_recent_colour() {
        val (_, html) = run { click("format-colour"); click("format-swatch-red") }
        assertRoundTrip(html, "color")
        assertFalse(html, html.contains("background"))
        val prefs = fx.context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
        assertTrue(prefs.getString("recentTextColours", "")!!.isNotEmpty())
        prefs.edit().remove("recentTextColours").apply()
    }

    @Test fun highlight() {
        val (_, html) = run { click("format-highlight"); click("format-swatch-sky") }
        assertRoundTrip(html, "background")
        fx.context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE).edit().remove("recentHighlights").apply()
    }

    private fun sized(tag: String, sp: String) = assertRoundTrip(run { click("format-size"); click(tag) }.second, "font-size", sp)
    @Test fun size_small() = sized("format-size-s", "13")
    @Test fun size_large() = sized("format-size-l", "20")
    @Test fun size_extra_large() = sized("format-size-xl", "26")

    @Test fun medium_size_clears_a_size() {
        val (_, html) = run { click("format-size"); click("format-size-xl"); click("format-size"); click("format-size-m") }
        assertFalse(html, html.contains("font-size"))
    }

    @Test fun link_from_the_selection_and_edited() {
        val (_, html) = run { click("format-link"); compose.onNodeWithTag("format-link-url").performClick(); compose.onNodeWithTag("format-link-url").performTextInput("example.com"); compose.onNodeWithTag("format-link-ok").performClick() }
        assertRoundTrip(html, "<a ", "https://example.com")
    }

    @Test fun clear_removes_what_was_set() {
        val (_, html) = run { click("format-bold"); click("format-colour"); click("format-swatch-teal"); click("format-clear") }
        assertFalse(html, html.contains("<b>") || html.contains("color"))
    }

    @Test fun undo() = assertFalse(run { click("format-bold"); click("format-undo") }.second.contains("<b>"))
    @Test fun redo() = assertTrue(run { click("format-bold"); click("format-undo"); click("format-redo") }.second.contains("<b>"))

    @Test fun the_bar_has_its_groups_and_the_active_state() {
        run { click("format-bold") }
        listOf("history", "inline", "size", "colour", "block", "lists", "link").forEach { assertTrue(it, exists("format-group-$it")) }
        compose.onNodeWithTag("format-bold").assertIsSelected()
    }
}

