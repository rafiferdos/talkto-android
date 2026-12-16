package app.talkto.ui.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import app.talkto.model.Rgb
import app.talkto.model.ToneSpan
import app.talkto.model.ToneStyle

/**
 * What the editor's Copy puts on the clipboard. The same words as the view shows, in two forms in one clip: plain text (for fields that take only text)
 * and HTML (for fields that keep formatting). With the tone lens on the toned stretches carry their background colour and emoji; with it off the
 * note's own formatting (bold, colours, highlights) is kept. There is never a second copy command for the other form: the lens decides.
 */
internal object CopyText {
    private fun hex(c: Rgb) = "#%02X%02X%02X".format((c.r * 255).toInt(), (c.g * 255).toInt(), (c.b * 255).toInt())
    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** The note's text with each toned stretch followed by its emoji (the mood survives a paste that drops colour). */
    fun tonedPlain(text: String, spans: List<ToneSpan>): String = StringBuilder().also { sb ->
        var at = 0
        for (s in spans) { val look = ToneStyle.of(s.tone) ?: continue; sb.append(text, at, s.end).append(' ').append(look.emoji); at = s.end }
        sb.append(text, at, text.length)
    }.toString()

    /** The same text as HTML: a toned stretch carries its background colour and emoji, line breaks stay. */
    fun tonedHtml(text: String, spans: List<ToneSpan>, theme: String): String {
        fun body(s: String) = esc(s).replace("\n", "<br>")
        val sb = StringBuilder("<p>")
        var at = 0
        for (s in spans) {
            val look = ToneStyle.of(s.tone, theme) ?: continue
            sb.append(body(text.substring(at, s.start)))
            sb.append("<span style=\"background-color:${hex(look.bg)};color:${hex(look.fg)}\">").append(body(text.substring(s.start, s.end))).append("</span> ").append(look.emoji)
            at = s.end
        }
        return sb.append(body(text.substring(at))).append("</p>").toString()
    }

    fun put(context: Context, plain: String, html: String) {
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newHtmlText("talkto", plain, html))
    }
}
