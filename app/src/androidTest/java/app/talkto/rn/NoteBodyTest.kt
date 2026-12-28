package app.talkto.rn

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.talkto.design.TalktoTheme
import app.talkto.model.RichHtml
import app.talkto.model.ToneAnchor
import app.talkto.ui.editor.FormatBar
import app.talkto.ui.editor.RichBody
import app.talkto.ui.editor.applyFormat
import app.talkto.ui.editor.rememberBodyState
import com.mohamedrejeb.richeditor.model.RichTextState
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The words of the new editor are the old editor's: what each format stores, and that looking writes nothing. */
@RunWith(AndroidJUnit4::class)
class NoteBodyTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private val stored = listOf(
        "<p><b>bold</b> and <i>italic</i> <u>under</u> <s>struck</s></p>",
        "<p><span style=\"color: rgba(199, 75, 71, 1.0);\">red</span> words</p>",
        "<p><span style=\"background: rgba(38, 117, 209, 0.4);\">marked</span> words</p>",
        "<p><span style=\"font-size: 26.0px;\">large</span> and <span style=\"font-size: 13.0px;\">small</span></p>",
        "<h1>One</h1><h2>Two</h2><h3>Three</h3>",
        "<ul><li>a</li><li>b</li></ul>",
        "<ol><li>first</li><li>second</li></ol>",
        "<p><a href=\"https://example.org\">a link</a> and <code>code()</code></p>",
        "<p>আজ বাংলাদেশে অনেক <b>বৃষ্টি</b> হচ্ছে।</p>",
        "",
    )

    @Test fun opening_changes_nothing_for_ten_stored_bodies() {
        var shown by mutableStateOf(0)
        val wrote = ArrayList<String>()
        compose.setContent {
            TalktoTheme {
                val state = rememberBodyState(true, stored[shown], "", shown) { _, html -> wrote += "$shown: $html" }
                RichBody(state, "Note", Color.White, Color.Gray)
            }
        }
        for (i in stored.indices) { compose.runOnIdle { shown = i }; compose.waitForIdle() }
        assertEquals(emptyList<String>(), wrote)
    }

    /** Each format through the old bar and through [applyFormat], on "world" of "hello world": the same HTML, and the one of the fixture. */
    @Test fun every_format_gives_the_html_of_1_1_4() {
        var shown by mutableStateOf(0)
        lateinit var barState: RichTextState
        compose.setContent {
            TalktoTheme {
                val state = rememberBodyState(true, null, "hello world", shown) { _, _ -> }
                barState = state
                Column { RichBody(state, "Note", Color.White, Color.Gray); FormatBar(state) }
            }
        }
        fun tap(tag: String) = compose.onNodeWithTag(tag).performScrollTo().performClick()
        fun menu(open: String, item: String) { tap(open); compose.onNodeWithTag(item).performClick() }
        val cases: List<Triple<String, () -> Unit, (RichTextState) -> Unit>> = listOf(
            Triple("bold", { tap("format-bold") }, { s -> applyFormat(s, "bold", null) }),
            Triple("italic", { tap("format-italic") }, { s -> applyFormat(s, "italic", null) }),
            Triple("underline", { tap("format-underline") }, { s -> applyFormat(s, "underline", null) }),
            Triple("strike", { tap("format-strike") }, { s -> applyFormat(s, "strike", null) }),
            Triple("code", { tap("format-code") }, { s -> applyFormat(s, "code", null) }),
            Triple("h1", { tap("format-h1") }, { s -> applyFormat(s, "heading", 1) }),
            Triple("h2", { tap("format-h2") }, { s -> applyFormat(s, "heading", 2) }),
            Triple("h3", { tap("format-h3") }, { s -> applyFormat(s, "heading", 3) }),
            Triple("bullets", { tap("format-bullets") }, { s -> applyFormat(s, "bullets", null) }),
            Triple("numbers", { tap("format-numbers") }, { s -> applyFormat(s, "numbers", null) }),
            Triple("size-s", { menu("format-size", "format-size-s") }, { s -> applyFormat(s, "size", 13) }),
            Triple("size-xl", { menu("format-size", "format-size-xl") }, { s -> applyFormat(s, "size", 26) }),
            Triple("colour-red", { menu("format-colour", "format-swatch-red") }, { s -> applyFormat(s, "colour", "#C74B47") }),
            Triple("highlight-blue", { menu("format-highlight", "format-swatch-blue") }, { s -> applyFormat(s, "highlight", "#2675D1") }),
            Triple("link", {
                tap("format-link"); compose.onNodeWithTag("format-link-url").performTextInput("example.org")
                compose.onNodeWithTag("format-link-ok").performClick()
            }, { s -> applyFormat(s, "link", "example.org") }),
        )
        val fixture = runCatching { JSONObject(instrumentation.context.assets.open("rn/formats.json").reader().readText()) }.getOrNull()
        val seen = JSONObject()
        cases.forEachIndexed { i, (name, bar, mine) ->
            compose.runOnIdle { shown = i + 1 }; compose.waitForIdle()
            compose.onNodeWithTag("editor-body").performTextInputSelection(TextRange(6, 11))
            bar(); compose.waitForIdle()
            val old = compose.runOnIdle { barState.toHtml() }
            val new = compose.runOnIdle { RichTextState().run { setHtml(RichHtml.ofPlain("hello world")); selection = TextRange(6, 11); mine(this); toHtml() } }
            assertEquals(name, old, new)
            fixture?.let { assertEquals(name, it.getString(name), new) }
            seen.put(name, new)
        }
        if (fixture == null) { File(instrumentation.targetContext.getExternalFilesDir(null), "formats.json").writeText(seen.toString(1)); throw AssertionError("no fixture yet: it was written to the app's files") }
    }

    @Test fun the_lens_never_enters_the_html() {
        lateinit var state: RichTextState
        var wrote = 0
        compose.setContent {
            TalktoTheme {
                state = rememberBodyState(true, "<p>I am so happy today</p>", "", 0) { _, _ -> wrote++ }
                RichBody(state, "Note", Color.White, Color.Gray, spans = ToneAnchor.anchor("[happy] I am so happy today", state.annotatedString.text), lens = true)
            }
        }
        compose.onNodeWithTag("editor-tone-layer").assertExists()
        compose.runOnIdle { assertEquals(0, wrote); assertEquals("<p>I am so happy today</p>", state.toHtml()) }
    }

    @Test fun bangla_letters_stay_joined() {
        val text = "আজ বৃষ্টি হচ্ছে"
        val s = RichTextState().apply { setHtml(RichHtml.ofPlain(text)); selection = TextRange(3, 9); applyFormat(this, "bold", null) }
        assertEquals(text, s.annotatedString.text)
        assertTrue(s.toHtml(), s.toHtml().contains("<b>বৃষ্টি</b>"))
    }
}
