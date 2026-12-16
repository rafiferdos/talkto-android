package app.talkto.model

/** The body's HTML for notes that are formatted or never were: plain words become paragraphs, always escaped. Tone never goes in here. */
object RichHtml {
    /** One paragraph per line of [text]. */
    fun ofPlain(text: String): String = text.split('\n').joinToString("") { "<p>" + escape(it) + "</p>" }

    /** [html] with [text] added as new paragraphs after it (the words dictated into a formatted note); a blank [html] is just the new words. */
    fun appendPlain(html: String?, text: String): String = (html?.trimEnd().orEmpty()) + ofPlain(text)

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
