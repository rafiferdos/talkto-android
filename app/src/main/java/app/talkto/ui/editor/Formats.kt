package app.talkto.ui.editor

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichTextState

// What every format button does, one RichTextState call each. The old format bar and the React Native one both use these.

/** The last colours the person picked, newest first, kept in the `settings` preferences under [key]. */
internal class Recents(context: Context, private val key: String) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    val list = mutableStateListOf<Color>().also { l -> prefs.getString(key, "")?.split(',')?.mapNotNull { it.toIntOrNull() }?.forEach { l += Color(it) } }
    fun push(c: Color) {
        list.remove(c); list.add(0, c); while (list.size > MAX) list.removeAt(list.size - 1)
        prefs.edit().putString(key, list.joinToString(",") { it.toArgb().toString() }).apply()
    }
    private companion object { const val MAX = 6 }
}

internal fun setSize(state: RichTextState, sp: Int?) {
    val now = state.currentSpanStyle.fontSize
    if (now != androidx.compose.ui.unit.TextUnit.Unspecified) state.removeSpanStyle(SpanStyle(fontSize = now))
    if (sp != null) state.addSpanStyle(SpanStyle(fontSize = sp.sp))
}

internal fun toggleHeading(state: RichTextState, h: HeadingStyle) = state.setHeadingStyle(if (state.currentHeadingStyle == h) HeadingStyle.Normal else h)

internal fun clearColour(state: RichTextState) { val c = state.currentSpanStyle.color; if (c != Color.Unspecified) state.removeSpanStyle(SpanStyle(color = c)) }
internal fun clearHighlight(state: RichTextState) { val b = state.currentSpanStyle.background; if (b != Color.Unspecified) state.removeSpanStyle(SpanStyle(background = b)) }

internal fun clearAll(state: RichTextState) {
    clearColour(state); clearHighlight(state); setSize(state, null)
    val s = state.currentSpanStyle
    if (s.fontWeight == FontWeight.Bold) state.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold))
    if (s.fontStyle == FontStyle.Italic) state.toggleSpanStyle(SpanStyle(fontStyle = FontStyle.Italic))
    if (s.textDecoration?.contains(TextDecoration.Underline) == true) state.toggleSpanStyle(SpanStyle(textDecoration = TextDecoration.Underline))
    if (s.textDecoration?.contains(TextDecoration.LineThrough) == true) state.toggleSpanStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
    if (state.isCodeSpan) state.removeCodeSpan()
    if (state.isLink) state.removeLink()
    state.setHeadingStyle(HeadingStyle.Normal)
}

internal fun colourOf(hex: String) = Color(0xFF000000 or hex.removePrefix("#").toLong(16))

/** A format by its name, for the React Native bar: the same call each button of [FormatBar] makes. A colour is "#RRGGBB", no value takes it away. */
internal fun applyFormat(s: RichTextState, what: String, value: Any?) {
    when (what) {
        "undo" -> s.history.undo()
        "redo" -> s.history.redo()
        "bold" -> s.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold))
        "italic" -> s.toggleSpanStyle(SpanStyle(fontStyle = FontStyle.Italic))
        "underline" -> s.toggleSpanStyle(SpanStyle(textDecoration = TextDecoration.Underline))
        "strike" -> s.toggleSpanStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
        "size" -> setSize(s, (value as? Number)?.toInt())
        "colour" -> if (value is String) s.addSpanStyle(SpanStyle(color = colourOf(value))) else clearColour(s)
        "highlight" -> if (value is String) s.addSpanStyle(SpanStyle(background = colourOf(value).copy(alpha = HIGHLIGHT_ALPHA))) else clearHighlight(s)
        "heading" -> toggleHeading(s, when ((value as Number).toInt()) { 1 -> HeadingStyle.H1; 2 -> HeadingStyle.H2; else -> HeadingStyle.H3 })
        "code" -> s.toggleCodeSpan()
        "bullets" -> s.toggleUnorderedList()
        "numbers" -> s.toggleOrderedList()
        "link" -> if (value is String) applyLink(s, value) else s.removeLink()
        "clear" -> clearAll(s)
        else -> error(what)
    }
}

/** With text selected the selection becomes the link; with none, the address itself is inserted. A bare address gets https://. */
internal fun applyLink(state: RichTextState, url: String) {
    val u = url.trim().let { if (it.isNotEmpty() && !it.contains("://") && !it.startsWith("mailto:")) "https://$it" else it }
    if (u.isNotEmpty()) when {
        state.isLink -> state.updateLink(u)
        !state.selection.collapsed -> state.addLinkToSelection(u)
        else -> state.addLink(u, u)
    }
}
