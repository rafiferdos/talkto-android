package app.talkto.model

/** How a finished phrase is joined to what is already in the field it is typed into (Live type). */
object LiveTypeSpacing {
    private val ENDS = setOf('.', '!', '?', '।', '…')

    private fun bangla(c: Char) = c in 'ঀ'..'৿'

    /**
     * The text to put at the cursor: [phrase] with a leading space unless the field is empty or [before] (the text left of the cursor)
     * already ends in white space. A Latin phrase starts with a capital at the start of the field and after a sentence end; Bangla has no case.
     */
    fun prepare(before: CharSequence, phrase: String): String {
        val p = phrase.trim()
        if (p.isEmpty()) return ""
        val first = p.first()
        val trimmed = before.trimEnd()
        val sentenceStart = trimmed.isEmpty() || trimmed.last() in ENDS
        val body = if (sentenceStart && !bangla(first)) p.replaceFirstChar { it.uppercaseChar() } else p
        val needsSpace = before.isNotEmpty() && !before.last().isWhitespace()
        return if (needsSpace) " $body" else body
    }
}
