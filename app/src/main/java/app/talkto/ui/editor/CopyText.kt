package app.talkto.ui.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import app.talkto.model.Rgb
import app.talkto.model.ToneRun
import app.talkto.model.ToneStyle

/**
 * What the editor's Copy puts on the clipboard. The same words as the view shows, in two forms in one clip: plain text (for fields that take only text)
 * and HTML (for fields that keep formatting). With the Tones view the toned sentences carry their background colour and emoji; with the Plain view the
 * note's own formatting (bold, colours, highlights) is kept. There is never a second copy command for the other form: the switch decides.
 */
internal object CopyText {
    private fun hex(c: Rgb) = "#%02X%02X%02X".format((c.r * 255).toInt(), (c.g * 255).toInt(), (c.b * 255).toInt())
    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** The sentences as plain text: a toned sentence is followed by its emoji, so the mood survives a paste that drops colour. */
    fun tonesPlain(runs: List<ToneRun>, theme: String): String = runs.joinToString(" ") { r -> ToneStyle.of(r.tone, theme)?.let { r.text + " " + it.emoji } ?: r.text }

    fun tonesHtml(runs: List<ToneRun>, theme: String): String = "<p>" + runs.joinToString(" ") { r ->
        val look = ToneStyle.of(r.tone, theme)
        if (look == null) esc(r.text) else "<span style=\"background-color:${hex(look.bg)};color:${hex(look.fg)}\">&nbsp;${esc(r.text)}&nbsp;</span> ${look.emoji}"
    } + "</p>"

    fun put(context: Context, plain: String, html: String) {
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newHtmlText("talkto", plain, html))
    }
}
