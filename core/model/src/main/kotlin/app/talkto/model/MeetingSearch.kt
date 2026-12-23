package app.talkto.model

/** Why a meeting was found, and where in a text the words are. */
object MeetingSearch {
    /** Every place of [query] in [text], capitals ignored. */
    fun places(text: String, query: String): List<IntRange> {
        val q = query.trim(); if (q.isEmpty()) return emptyList()
        val out = ArrayList<IntRange>(); var i = text.indexOf(q, 0, true)
        while (i >= 0) { out += i until i + q.length; i = text.indexOf(q, i + q.length, true) }
        return out
    }

    private fun has(text: String?, q: String) = text != null && text.contains(q, true)

    /** True when the row of [m] shows the words by itself: its name or the first sentence of its summary. */
    fun shows(m: Meeting, query: String): Boolean = query.trim().let { q -> has(m.title.ifBlank { m.app }, q) || has(m.summary?.overview?.firstOrNull()?.text, q) }

    /** The words that made [m] match: from the summary, your notes, the marks, a name or a [line] of the transcript. Null when they are nowhere a reader could see them. */
    fun reason(m: Meeting, query: String, line: String?): String? {
        val q = query.trim()
        val texts = m.summary?.overview.orEmpty().map { it.text } + m.summary?.items.orEmpty().flatMap { listOf(it.text, it.who, it.whenSaid) } + m.notes + m.marks.map { it.note } + m.names.values + m.app + line
        return texts.firstOrNull { has(it, q) }?.let { cut(it, q) }
    }

    /** The part of a long text around the first place of [query], from the start of a word. */
    fun cut(text: String, query: String): String {
        val one = text.trim().replace(Regex("\\s+"), " "); val at = one.indexOf(query.trim(), 0, true)
        if (at <= LEAD) return one
        val from = one.indexOf(' ', at - LEAD).takeIf { it in 0 until at } ?: (at - 1)
        return "…" + one.substring(from + 1)
    }
    private const val LEAD = 32
}
