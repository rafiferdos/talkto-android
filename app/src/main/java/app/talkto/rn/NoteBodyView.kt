package app.talkto.rn

import android.content.Context
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import app.talkto.model.ToneAnchor
import app.talkto.model.ToneSpan
import app.talkto.ui.editor.ContentColours
import app.talkto.ui.editor.Recents
import app.talkto.ui.editor.RichBody
import app.talkto.ui.editor.applyFormat
import app.talkto.ui.editor.colourOf
import app.talkto.ui.editor.rememberBodyState
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichTextState
import expo.modules.kotlin.AppContext
import expo.modules.kotlin.viewevent.EventDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

internal fun Color.hex() = if (this == Color.Unspecified) null else "#%06X".format(toArgb() and 0xFFFFFF)

/** The note's words: the rich editor the app always had (its HTML is what is stored), as one view inside a React Native page. */
@OptIn(ExperimentalComposeUiApi::class)
class NoteBodyView(context: Context, appContext: AppContext) : ComposePart(context, appContext) {
    var html by mutableStateOf<String?>(null); var body by mutableStateOf(""); var rev by mutableStateOf(0); var enrich by mutableStateOf<String?>(null)
    var lens by mutableStateOf(false); var readOnly by mutableStateOf(false); var hint by mutableStateOf(""); var clear by mutableStateOf(0f)
    /** Set once the page has given the words: before that the editor must not take an empty text for the note's. */
    var loaded by mutableStateOf(false)
    val onWords by EventDispatcher()
    val onFormat by EventDispatcher<Map<String, Any?>>()
    val onScroll by EventDispatcher()
    val onHasLens by EventDispatcher()
    private var editor: RichTextState? = null
    private val focus = FocusRequester()

    init {
        show {
            Dressed {
                val state = rememberBodyState(loaded, html, body, rev) { plain, rich -> onWords(mapOf("body" to plain, "html" to rich)) }
                editor = state
                val scheme = MaterialTheme.colorScheme
                val words = state.annotatedString.text
                val spans by produceState(emptyList<ToneSpan>(), enrich, words) { value = withContext(Dispatchers.Default) { ToneAnchor.anchor(enrich, words) } }
                LaunchedEffect(spans.isNotEmpty()) { onHasLens(mapOf("on" to spans.isNotEmpty())) }
                LaunchedEffect(state) { snapshotFlow { formatOf(state) }.distinctUntilChanged().collect { onFormat(it) } }
                val scroll = rememberScrollState()
                val density = LocalDensity.current
                LaunchedEffect(scroll) { snapshotFlow { scroll.value }.collect { onScroll(mapOf("y" to with(density) { it.toDp().value })) } }
                // a tap under the last word puts the cursor at the end
                Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }.pointerInput(Unit) { detectTapGestures { focusEnd() } }.verticalScroll(scroll)) {
                    RichBody(state, hint, scheme.onSurface, scheme.onSurfaceVariant, Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = clear.dp).heightIn(min = 160.dp), readOnly = readOnly, spans = spans, lens = lens, focus = focus)
                }
            }
        }
    }

    fun focusEnd() {
        val s = editor ?: return
        if (readOnly) return
        s.selection = TextRange(s.annotatedString.text.length)
        runCatching { focus.requestFocus() }
    }

    /** One format button. The same calls as the old format bar (Formats.kt). */
    fun format(what: String, text: String?) {
        val value: Any? = if (what == "size" || what == "heading") text?.toIntOrNull() else text
        val s = editor ?: return
        if (readOnly) return
        applyFormat(s, what, value)
        if (value is String && what == "colour") Recents(context, "recentTextColours").push(colourOf(value))
        if (value is String && what == "highlight") Recents(context, "recentHighlights").push(colourOf(value))
    }

    private fun formatOf(s: RichTextState): Map<String, Any?> {
        val c = s.currentSpanStyle
        return mapOf(
            "selected" to !s.selection.collapsed, "undo" to s.history.canUndo, "redo" to s.history.canRedo,
            "bold" to (c.fontWeight == FontWeight.Bold), "italic" to (c.fontStyle == FontStyle.Italic),
            "underline" to (c.textDecoration?.contains(TextDecoration.Underline) == true), "strike" to (c.textDecoration?.contains(TextDecoration.LineThrough) == true),
            "heading" to when (s.currentHeadingStyle) { HeadingStyle.H1 -> 1; HeadingStyle.H2 -> 2; HeadingStyle.H3 -> 3; else -> 0 },
            "code" to s.isCodeSpan, "bullets" to s.isUnorderedList, "numbers" to s.isOrderedList,
            "link" to if (s.isLink) s.selectedLinkUrl.orEmpty() else null,
            "size" to if (c.fontSize == TextUnit.Unspecified) null else c.fontSize.value.toInt(),
            "color" to c.color.hex(), "highlight" to c.background.hex(),
        )
    }
}

internal fun palette(context: Context) = mapOf(
    "colours" to ContentColours.map { (n, c) -> listOf(n, c.hex()) },
    "text" to Recents(context, "recentTextColours").list.map { it.hex() },
    "highlight" to Recents(context, "recentHighlights").list.map { it.hex() },
)
