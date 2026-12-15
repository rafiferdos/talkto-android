package app.talkto.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import app.talkto.model.NoteColors

/** A note card's three colours. They are data, not theme: the same 12 pastels as the desktop, fixed per light/dark variant. */
@Immutable
data class NoteColor(val fill: Color, val text: Color, val secondary: Color)

object NoteColorTokens {
    // 12 names x 2 variants, built once: no lock, no allocation per card, and a stored name that is not one of the 12 cannot grow anything.
    private val table: Map<Pair<String, Boolean>, NoteColor> = buildMap {
        for (name in NoteColors.names) for (dark in listOf(false, true)) {
            put(name to dark, NoteColor(hex(NoteColors.hex(name, dark)), hex(NoteColors.text(dark)), hex(NoteColors.secondary(dark))))
        }
    }

    /** The colours for a stored colour name (unknown names give Default) in the light or dark variant. */
    fun of(name: String?, dark: Boolean): NoteColor = table.getValue((name?.takeIf(NoteColors::isKnown) ?: NoteColors.DEFAULT) to dark)

    private fun hex(h: String) = Color(0xFF000000L or h.removePrefix("#").toLong(16))
}
