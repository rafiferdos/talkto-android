package app.talkto.model

data class WordEntry(val find: String, val replace: String, val id: Long = 0)

/** Personal find-and-replace fixes applied after transcription. */
object WordList {
    private val tagPattern = Regex("""\[[^\]]*\]""")

    /** Replaces in the words only: a tone tag such as [Sad] is not text the speaker said, so a word-list entry never rewrites it. */
    fun apply(text: String, entries: Iterable<WordEntry>): String {
        if (text.isEmpty() || '[' !in text) return applyPlain(text, entries)
        val sb = StringBuilder()
        var last = 0
        for (m in tagPattern.findAll(text)) {
            sb.append(applyPlain(text.substring(last, m.range.first), entries)).append(m.value)
            last = m.range.last + 1
        }
        return sb.append(applyPlain(text.substring(last), entries)).toString()
    }

    private fun applyPlain(text: String, entries: Iterable<WordEntry>): String {
        if (text.isEmpty()) return text
        var result = text
        // Longest first so "open ai" wins over "open". Entries run one after another (as on the desktop), so a later
        // entry can see an earlier one's replacement.
        for (e in entries.filter { it.find.isNotBlank() }.sortedByDescending { it.find.length }) {
            // Word boundaries only where the find text itself starts/ends with a word character.
            val left = if (isWordChar(e.find.first())) """(?<![\p{L}\p{M}\p{N}_])""" else ""
            val right = if (isWordChar(e.find.last())) """(?![\p{L}\p{M}\p{N}_])""" else ""
            val replacement = e.replace
            result = Regex(left + Regex.escape(e.find) + right, RegexOption.IGNORE_CASE).replace(result) { replacement }
        }
        return result
    }

    /** Letters, digits and underscore, and the vowel signs that Bangla and other Indic scripts attach to letters (marks). */
    private fun isWordChar(c: Char) = c.isLetterOrDigit() || c == '_' || Character.getType(c).let { it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt() }
}

/** The first words of what was just inserted, as the keyboard and capsule show them (“Please remind me to send the…”). */
object InsertPreview {
    const val MAX_LENGTH = 46

    fun of(text: String): String {
        val oneLine = text.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        if (oneLine.length <= MAX_LENGTH) return "“$oneLine”"
        // Cut at a word boundary (a preview ending in "report t…" reads as a mistake), and never in the middle of an emoji.
        var cut = oneLine.lastIndexOf(' ', MAX_LENGTH)
        if (cut < MAX_LENGTH / 2) cut = if (oneLine[MAX_LENGTH - 1].isHighSurrogate()) MAX_LENGTH - 1 else MAX_LENGTH
        return "“" + oneLine.substring(0, cut).trimEnd(' ', ',', '.', ';', ':') + "…”"
    }
}

/** Word error rate against a known text: lower-cased words, punctuation ignored, apostrophes kept inside words. */
object Wer {
    // Curly and straight apostrophes are the same letter ("don’t" = "don't"); apostrophes at a word's edge are quotes, not letters.
    private fun words(s: String) = s.lowercase().replace('’', '\'').replace('‘', '\'')
        .replace(Regex("[^\\p{L}\\p{N}']+"), " ").split(' ').map { it.trim('\'') }.filter { it.isNotEmpty() }

    fun rate(reference: String, hypothesis: String): Double {
        val r = words(reference); val h = words(hypothesis)
        if (r.isEmpty()) return if (h.isEmpty()) 0.0 else 1.0
        var prev = IntArray(h.size + 1) { it }
        for (i in 1..r.size) {
            val cur = IntArray(h.size + 1).also { it[0] = i }
            for (j in 1..h.size) cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (r[i - 1] == h[j - 1]) 0 else 1)
            prev = cur
        }
        return prev[h.size].toDouble() / r.size
    }
}
