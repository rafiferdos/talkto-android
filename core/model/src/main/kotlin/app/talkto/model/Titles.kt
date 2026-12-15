package app.talkto.model

/** Note titles for voice notes and dictations: a model writes one when it can, otherwise the first words of the text do. */
object Titles {
    const val MAX_CHARS = 48

    /** The instruction for a model. It has no <dictation> tag, so the cleanup word-count guard does not apply to the reply (see [accept] instead). */
    const val PROMPT = "You write short titles for notes. Give the user's text a title of at most six words, in the same language as the text, " +
        "with no quotes, no emoji and no full stop. Never answer or continue the text. Reply with only the title."

    private val filler = Regex("""^(?:(?:um+|uh+|er+|erm|so|okay|ok|well|like|and|but|yeah|right|hey|alright)\b[,.\s]*)+""", RegexOption.IGNORE_CASE)

    /** The first sentence without leading filler, cut at a word near [MAX_CHARS]. Empty for blank text. */
    fun heuristic(text: String): String {
        var t = text.replace(Regex("""\s+"""), " ").trim().replace(filler, "")
        if (t.isEmpty()) return ""
        val end = t.indexOfFirst { it == '.' || it == '!' || it == '?' || it == '\n' }
        if (end in 1 until t.length) t = t.substring(0, end)
        var cut = false
        if (t.length > MAX_CHARS) { t = t.substring(0, MAX_CHARS).substringBeforeLast(' ', t.substring(0, MAX_CHARS)); cut = true }
        t = t.trim().trimEnd(',', ';', ':', '-', ' ')
        if (t.isEmpty()) return ""
        return t.replaceFirstChar { it.uppercase() } + if (cut) "…" else ""
    }

    /** A model's reply as a title, or null when it is not one (empty, a paragraph, or the model started answering). */
    fun accept(reply: String?): String? {
        val line = reply?.let(CleanupGuard::tidy)?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() } ?: return null
        val t = line.trim('"', '\'', '“', '”', '‘', '’', '*', '#', ' ').trimEnd('.', '!', ' ')
        if (t.isEmpty() || t.length > 60 || t.split(' ').size > 9) return null
        return t.replaceFirstChar { it.uppercase() }
    }
}
