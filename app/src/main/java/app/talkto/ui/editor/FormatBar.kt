package app.talkto.ui.editor

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.talkto.R
import com.composables.icons.lucide.ALargeSmall
import com.composables.icons.lucide.Baseline
import com.composables.icons.lucide.Bold
import com.composables.icons.lucide.Code
import com.composables.icons.lucide.Heading1
import com.composables.icons.lucide.Heading2
import com.composables.icons.lucide.Heading3
import com.composables.icons.lucide.Highlighter
import com.composables.icons.lucide.Italic
import com.composables.icons.lucide.Link
import com.composables.icons.lucide.List
import com.composables.icons.lucide.ListOrdered
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Redo2
import com.composables.icons.lucide.RemoveFormatting
import com.composables.icons.lucide.Strikethrough
import com.composables.icons.lucide.Underline
import com.composables.icons.lucide.Undo2
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichTextState

/**
 * Content colours (design 0.7 section 4). Each holds at least 4.18:1 on both the dark and the light ground, because a colour stored in `body_html`
 * has to read in either theme; text colour is the user's own content, so the ink ramp does not apply to it.
 */
internal val ContentColours = listOf(
    "red" to 0xFFC74B47, "orange" to 0xFFB65D02, "amber" to 0xFF956F05, "lime" to 0xFF618006, "green" to 0xFF00873C, "teal" to 0xFF088379,
    "sky" to 0xFF037FA1, "blue" to 0xFF2675D1, "indigo" to 0xFF6969D4, "violet" to 0xFF915DC5, "pink" to 0xFFB74F99, "rose" to 0xFFC54A6F,
).map { (n, c) -> n to Color(c) }

/** A highlight is the same hue as a colour, painted at 40 % so the text in `onSurface` stays readable. */
internal const val HIGHLIGHT_ALPHA = 0.40f

internal val SIZES = listOf("s" to 13, "m" to 16, "l" to 20, "xl" to 26)   // M is the default: choosing it clears the size

/** The last colours the person picked, newest first, kept in the `settings` preferences under [key]. */
private class Recents(context: Context, private val key: String) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    val list = mutableStateListOf<Color>().also { l -> prefs.getString(key, "")?.split(',')?.mapNotNull { it.toIntOrNull() }?.forEach { l += Color(it) } }
    fun push(c: Color) {
        list.remove(c); list.add(0, c); while (list.size > MAX) list.removeAt(list.size - 1)
        prefs.edit().putString(key, list.joinToString(",") { it.toArgb().toString() }).apply()
    }
    private companion object { const val MAX = 6 }
}

/**
 * The format bar: a flat floating pill (not glass) of grouped, scrollable buttons. Every action is one `RichTextState` call, so a format made with the tone
 * lens on or off is the same format. Quote is not here: compose-rich-editor 1.3.0 has no quote block (docs/deviations.md).
 */
@Composable
internal fun FormatBar(state: RichTextState, modifier: Modifier = Modifier) {
    val cur = state.currentSpanStyle
    val bold = cur.fontWeight == FontWeight.Bold
    val italic = cur.fontStyle == FontStyle.Italic
    val under = cur.textDecoration?.contains(TextDecoration.Underline) == true
    val strike = cur.textDecoration?.contains(TextDecoration.LineThrough) == true
    val heading = state.currentHeadingStyle
    val context = LocalContext.current
    val textRecents = remember { Recents(context, "recentTextColours") }
    val markRecents = remember { Recents(context, "recentHighlights") }
    var sizes by remember { mutableStateOf(false) }
    var colours by remember { mutableStateOf(false) }
    var marks by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(26.dp)
    Row(
        modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth().height(52.dp).clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        Group("history") {
            FormatButton(Lucide.Undo2, R.string.fmt_undo, false, "format-undo", enabled = state.history.canUndo) { state.history.undo() }
            FormatButton(Lucide.Redo2, R.string.fmt_redo, false, "format-redo", enabled = state.history.canRedo) { state.history.redo() }
        }
        Divider()
        Group("inline") {
            FormatButton(Lucide.Bold, R.string.fmt_bold, bold, "format-bold") { state.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold)) }
            FormatButton(Lucide.Italic, R.string.fmt_italic, italic, "format-italic") { state.toggleSpanStyle(SpanStyle(fontStyle = FontStyle.Italic)) }
            FormatButton(Lucide.Underline, R.string.fmt_underline, under, "format-underline") { state.toggleSpanStyle(SpanStyle(textDecoration = TextDecoration.Underline)) }
            FormatButton(Lucide.Strikethrough, R.string.fmt_strike, strike, "format-strike") { state.toggleSpanStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) }
        }
        Divider()
        Group("size") {
            Box {
                FormatButton(Lucide.ALargeSmall, R.string.fmt_size, cur.fontSize.isSpecified, "format-size") { sizes = true }
                DropdownMenu(sizes, { sizes = false }) {
                    SIZES.forEach { (name, sp) ->
                        val on = if (name == "m") !cur.fontSize.isSpecified else cur.fontSize == sp.sp
                        DropdownMenuItem(
                            text = { Text("${name.uppercase()}  $sp", color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) },
                            onClick = { sizes = false; setSize(state, if (name == "m") null else sp) },
                            modifier = Modifier.testTag("format-size-$name").semantics { selected = on },
                        )
                    }
                }
            }
        }
        Divider()
        Group("colour") {
            Box {
                FormatButton(Lucide.Baseline, R.string.fmt_colour, cur.color.isSpecified, "format-colour") { colours = true }
                DropdownMenu(colours, { colours = false }) {
                    Swatches(textRecents.list, onDefault = { colours = false; clearColour(state) }) { c -> colours = false; textRecents.push(c); state.addSpanStyle(SpanStyle(color = c)) }
                }
            }
            Box {
                FormatButton(Lucide.Highlighter, R.string.fmt_highlight, cur.background.isSpecified, "format-highlight") { marks = true }
                DropdownMenu(marks, { marks = false }) {
                    Swatches(markRecents.list, alpha = HIGHLIGHT_ALPHA, onDefault = { marks = false; clearHighlight(state) }) { c -> marks = false; markRecents.push(c); state.addSpanStyle(SpanStyle(background = c.copy(alpha = HIGHLIGHT_ALPHA))) }
                }
            }
        }
        Divider()
        Group("block") {
            FormatButton(Lucide.Heading1, R.string.fmt_h1, heading == HeadingStyle.H1, "format-h1") { toggleHeading(state, HeadingStyle.H1) }
            FormatButton(Lucide.Heading2, R.string.fmt_h2, heading == HeadingStyle.H2, "format-h2") { toggleHeading(state, HeadingStyle.H2) }
            FormatButton(Lucide.Heading3, R.string.fmt_h3, heading == HeadingStyle.H3, "format-h3") { toggleHeading(state, HeadingStyle.H3) }
            FormatButton(Lucide.Code, R.string.fmt_code, state.isCodeSpan, "format-code") { state.toggleCodeSpan() }
        }
        Divider()
        Group("lists") {
            FormatButton(Lucide.List, R.string.fmt_bullets, state.isUnorderedList, "format-bullets") { state.toggleUnorderedList() }
            FormatButton(Lucide.ListOrdered, R.string.fmt_numbers, state.isOrderedList, "format-numbers") { state.toggleOrderedList() }
        }
        Divider()
        Group("link") {
            FormatButton(Lucide.Link, R.string.fmt_link, state.isLink, "format-link") { link = true }
            FormatButton(Lucide.RemoveFormatting, R.string.fmt_clear, false, "format-clear") { clearAll(state) }
        }
    }
    if (link) LinkDialog(state) { link = false }
}

private val androidx.compose.ui.unit.TextUnit.isSpecified get() = this != androidx.compose.ui.unit.TextUnit.Unspecified
private val Color.isSpecified get() = this != Color.Unspecified

@Composable
private fun Group(name: String, content: @Composable () -> Unit) {
    Row(Modifier.testTag("format-group-$name"), verticalAlignment = Alignment.CenterVertically) { content() }
}

@Composable
private fun Divider() {
    Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(24.dp).background(MaterialTheme.colorScheme.outlineVariant))
}

private fun setSize(state: RichTextState, sp: Int?) {
    val now = state.currentSpanStyle.fontSize
    if (now != androidx.compose.ui.unit.TextUnit.Unspecified) state.removeSpanStyle(SpanStyle(fontSize = now))
    if (sp != null) state.addSpanStyle(SpanStyle(fontSize = sp.sp))
}

private fun toggleHeading(state: RichTextState, h: HeadingStyle) = state.setHeadingStyle(if (state.currentHeadingStyle == h) HeadingStyle.Normal else h)

private fun clearColour(state: RichTextState) { val c = state.currentSpanStyle.color; if (c != Color.Unspecified) state.removeSpanStyle(SpanStyle(color = c)) }
private fun clearHighlight(state: RichTextState) { val b = state.currentSpanStyle.background; if (b != Color.Unspecified) state.removeSpanStyle(SpanStyle(background = b)) }

private fun clearAll(state: RichTextState) {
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

@Composable
private fun FormatButton(icon: ImageVector, label: Int, active: Boolean, tag: String, enabled: Boolean = true, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.size(48.dp), Alignment.Center) {
        IconButton(
            onClick,
            Modifier.size(44.dp).testTag(tag).semantics { selected = active }.then(if (active) Modifier.background(scheme.primary.copy(alpha = 0.16f), CircleShape) else Modifier),
            enabled = enabled,
        ) {
            Icon(icon, stringResource(label), Modifier.size(20.dp), tint = if (active) scheme.primary else scheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.38f))
        }
    }
}

/** The colour popover: 12 hues in two rows of six, "Default" to clear, and the person's recent picks. */
@Composable
private fun Swatches(recent: List<Color>, alpha: Float = 1f, onDefault: () -> Unit, onPick: (Color) -> Unit) {
    androidx.compose.foundation.layout.Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ContentColours.chunked(6).forEach { row ->
            Row { row.forEach { (name, c) -> Swatch(c, alpha, "format-swatch-$name") { onPick(c) } } }
        }
        if (recent.isNotEmpty()) Row {
            recent.forEachIndexed { i, c -> Swatch(c, 1f, "format-recent-$i") { onPick(c) } }
        }
        Text(stringResource(R.string.fmt_default), Modifier.clickable(onClick = onDefault).padding(vertical = 8.dp).testTag("format-swatch-default"), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun Swatch(c: Color, alpha: Float, tag: String, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clickable(onClick = onClick).testTag(tag), Alignment.Center) {
        Box(Modifier.size(32.dp).background(c.copy(alpha = alpha), CircleShape).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
    }
}

/** Add or edit a link. With text selected the selection becomes the link; with none, the address itself is inserted. A bare address gets https://. */
@Composable
private fun LinkDialog(state: RichTextState, onClose: () -> Unit) {
    var url by remember { mutableStateOf(state.selectedLinkUrl.orEmpty()) }
    val editing = state.isLink
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(if (editing) R.string.fmt_link_edit else R.string.fmt_link_add)) },
        text = { OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth().testTag("format-link-url"), singleLine = true, label = { Text(stringResource(R.string.fmt_link_url)) }) },
        confirmButton = {
            TextButton({
                val u = url.trim().let { if (it.isNotEmpty() && !it.contains("://") && !it.startsWith("mailto:")) "https://$it" else it }
                if (u.isNotEmpty()) when {
                    editing -> state.updateLink(u)
                    !state.selection.collapsed -> state.addLinkToSelection(u)
                    else -> state.addLink(u, u)
                }
                onClose()
            }, Modifier.testTag("format-link-ok")) { Text(stringResource(R.string.fmt_link_set)) }
        },
        dismissButton = {
            if (editing) TextButton({ state.removeLink(); onClose() }, Modifier.testTag("format-link-remove")) { Text(stringResource(R.string.fmt_link_remove)) }
            else TextButton(onClose) { Text(stringResource(R.string.dialog_cancel)) }
        },
    )
}
