package app.talkto.model

/**
 * Sounds a voice makes that are no words: "um", "uh", "hmm", a laugh ("ha ha ha"), and noises made with the mouth ("tiki tiki tik tik", "la la la"). [VoiceGate]
 * keeps most of them from the speech model; what comes through right next to a word is written down faithfully, and nobody wants it in a text. The desktop
 * app has the same rules (Fillers.cs). Works on plain words and on Kitten's annotated ones (tags are left where they are).
 */
object Fillers {
    private val pieces = Regex("""\[[^\]]*\]|\s+|[^\s\[]+|\[""")
    private val hum = Regex("""^(?:u+h*m+|u+h+|h+m+|m{2,}|e+rm+|er)$""")
    /** "um" and "er" are words in German and Portuguese, so only longer ones count there. */
    private val humAnywhere = Regex("""^(?:u+h+m+|umm+|u+h+|h+m+|m{2,}|e+u+h+|ä+h+m*)$""")
    private val laugh = Regex("""^(?:[ab]*(?:ha){2,}h*|(?:he){2,}h*|(?:হা){2,}|(?:হে){2,}|(?:হি){2,})$""")
    /** One is a word in many languages ("ha" is "has" in Spanish), two in a row are a laugh. */
    private val laughs = setOf("ha", "hah", "haha", "হা", "হাঃ")
    /** These mean something inside a sentence or as an answer to someone; a recording with nothing else in it is a hum. */
    private val alone = setOf("mm-hmm", "mhm", "mm-mm", "hmm-mm", "uh-huh", "uh-uh", "huh", "hum", "ah", "aah", "eh", "ugh", "m", "heh", "hah", "হুম", "হুমম", "হম", "উম", "উমম", "উহ", "আহ")
    private val mouth = setOf("tik", "tic", "tick", "tiki", "ticky", "tikky", "tikki", "ticki", "tika", "tak", "tac", "tack", "tok", "tock", "toc", "tuk", "ta", "ti", "te", "tch", "ts", "tss", "tsk",
        "da", "di", "du", "dum", "la", "na", "pa", "pi", "ba", "bi", "sh", "shh", "shhh", "psst", "pst", "pff", "pfft", "prr", "brr", "grr", "click", "clack", "clop", "pop", "beep", "boop", "bip", "bop", "টিক", "টিকি", "টক", "টাক")
    private val label = Regex("""\[[^\]]{0,40}\]|[(*][^()*]{0,20}\b(?:laugh|chuckl|giggl|cough|sneez|snif|snor|sigh|gasp|groan|moan|grunt|breath|throat|cry|sob|scream|mumbl|yawn|whistl|burp|hiccup|fart|hum|sing|music|applau|clap|click|tap|bang|knock|beep|buzz|bark|gun|wind|static|nois|silence|inaudible|chatter|crowd|speaking)[^()*]{0,20}[)*]|♪""", RegexOption.IGNORE_CASE)
    private val space = Regex("""\s+""")

    private class Piece(val text: String) { val core = strip(text); var gone = false; var shown = text; val low get() = core.lowercase() }

    /** The text without them; empty when there was nothing else. [language]: "en", another code, or null when it is not known. */
    fun drop(text: String, language: String?): String {
        val all = pieces.findAll(text).map { Piece(it.value) }.toList()
        val words = all.filter { !it.text[0].isWhitespace() && it.text[0] != '[' && it.core.isNotEmpty() }
        if (words.isEmpty()) return text
        val hum = if (language == "en") hum else humAnywhere
        if (words.all { hum.matches(it.low) || laugh.matches(it.low) || it.low in alone } || isMouth(words, 2) || isLaugh(words)) return ""

        var i = 0
        while (i < words.size) {
            var end = i
            while (end < words.size && isMouth(words.subList(i, end + 1), 0)) end++
            var laughEnd = i
            while (laughEnd < words.size && words[laughEnd].low in laughs) laughEnd++
            if (end > i && isMouth(words.subList(i, end), 3) || laughEnd - i > 1) { end = maxOf(end, laughEnd); for (k in i until end) words[k].gone = true; i = end; continue }
            val w = words[i]
            if (laugh.matches(w.low) || (hum.matches(w.low) || language == "en" && isPauseHum(words, i)) && !(w.core.length == 2 && w.core.all { it.isUpperCase() }) && !(i > 0 && words[i - 1].core.last().isDigit())) w.gone = true   // the ER, 5 mm
            i++
        }
        if (words.all { it.gone }) return ""
        if (words.none { it.gone }) return text

        var before: Piece? = null; var first = true; var beforeIsFirst = false   // the last word kept, and whether a sentence begins here
        words.forEachIndexed { n, w ->
            val kept = before
            if (!w.gone) { if (first && n > 0 && words[n - 1].gone) w.shown = capital(w.shown); beforeIsFirst = first; before = w; first = endOf(w.shown) != null; return@forEachIndexed }
            if (first || kept == null) return@forEachIndexed   // it stood at the start of a sentence: its punctuation goes with it
            val stop = endOf(w.text)
            if (stop != null) { kept.shown = kept.shown.trimEnd(',', ';', ':', '-', '–', '—') + stop; first = true }
            else if (!beforeIsFirst && kept.shown.endsWith(',')) kept.shown = kept.shown.dropLast(1)   // "should, hmm, start": the commas were the pause; "Hello, uh, I hope" keeps its own
        }

        val sb = StringBuilder(text.length)
        var glued = false   // the word that went stood right behind a tag: so does the next one
        for (p in all) {
            if (p.gone) { glued = sb.isNotEmpty() && !sb.last().isWhitespace(); continue }
            if (p.text[0].isWhitespace() && (glued || sb.isEmpty() || sb.last().isWhitespace())) { glued = false; continue }
            glued = false
            sb.append(p.shown)
        }
        return sb.toString().trim()
    }

    /** Whisper describes what it hears besides words: "[laughs]", "(coughing)", "*sigh*", "♪". Only for its text: Kitten's own tags look the same. */
    fun unlabel(text: String): String = if (label.containsMatchIn(text)) label.replace(text, " ").replace(space, " ").trim() else text

    /** Both texts of a result without them; a result with no word left is empty. */
    fun drop(r: TranscriptionResult, language: String?): TranscriptionResult {
        val text = drop(r.text, language)
        return if (text == r.text) r else r.copy(text = text, enrichText = if (text.isEmpty()) "" else drop(r.enrichText, language))
    }

    private fun isLaugh(words: List<Piece>) = words.size > 1 && words.all { it.low in laughs || laugh.matches(it.low) }

    private fun isMouth(words: List<Piece>, least: Int): Boolean {
        val parts = words.flatMap { it.low.split('-') }.filter { it.isNotEmpty() }
        return parts.size >= least && parts.isNotEmpty() && parts.all { it in mouth && it[0] == parts[0][0] }
    }

    /** "we should, hum, start": Parakeet's spelling of a hum. Not "they whirr, hum, and click", nor "the hum of a fan". */
    private fun isPauseHum(words: List<Piece>, i: Int) =
        words[i].low == "hum" && words[i].text.last() in ",." && (i == 0 || words[i - 1].text.last() in ",.?!") && words.getOrNull(i + 1)?.core.let { it != "and" && it != "or" }

    private fun isLetter(c: Char) = c.isLetterOrDigit() || c.category == CharCategory.NON_SPACING_MARK || c.category == CharCategory.COMBINING_SPACING_MARK
    private fun strip(w: String) = w.trim { !isLetter(it) }
    private fun endOf(w: String): Char? = w.trimEnd(')', '"', '”', '\'').lastOrNull()?.takeIf { it in ".!?।" && !w.endsWith("...") }
    private fun capital(w: String): String { val i = w.indexOfFirst { it.isLetter() }; return if (i < 0) w else w.substring(0, i) + w[i].uppercaseChar() + w.substring(i + 1) }
}
