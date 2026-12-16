package app.talkto.model

/** A stretch of the note's text (character offsets, [end] exclusive) the model heard in [tone]. */
data class ToneSpan(val start: Int, val end: Int, val tone: String)

/**
 * Puts the model's tone on the words the note holds now. The note's text can differ from what the model wrote (words typed later, AI cleanup that
 * merges or splits sentences), so the tone is carried over by matching: sentences first, then the words inside each matched pair.
 * Words nobody heard (typed later) get no tone, unless both neighbours in the same sentence share one.
 */
object ToneAnchor {
    private const val ACCEPT = 0.6
    private const val BAND = 200   // shortcut: matched sentences must sit within 200 of each other in the two lists; widen if a note ever gains more typed sentences than that

    private class Word(val text: String, val norm: String, val start: Int, val end: Int, val tone: String?)

    /** [enrichText] is the annotated transcript the model wrote; [body] the note's plain text now. Spans are in text order and do not overlap. */
    fun anchor(enrichText: String?, body: String): List<ToneSpan> {
        if (enrichText.isNullOrBlank() || body.isBlank()) return emptyList()
        val raw = ToneRuns.of(enrichText).flatMap { run -> run.text.split(WS).filter { it.isNotEmpty() }.map { Word(it, norm(it), -1, -1, run.tone) } }
        if (raw.none { it.tone != null }) return emptyList()
        val mine = Regex("""\S+""").findAll(body).map { Word(it.value, norm(it.value), it.range.first, it.range.last + 1, null) }.toList()
        if (mine.isEmpty()) return emptyList()
        val tones = arrayOfNulls<String>(mine.size)
        if (mine.size == raw.size && mine.indices.all { mine[it].norm == raw[it].norm }) {   // unedited: the common case, no matching needed
            for (i in mine.indices) tones[i] = raw[i].tone
            return merge(mine, tones)
        }
        val rawSentences = sentences(raw) { i -> endsSentence(raw[i].text) }
        val mineSentences = sentences(mine) { i -> endsSentence(mine[i].text) || (i + 1 < mine.size && body.substring(mine[i].end, mine[i + 1].start).contains('\n')) }
        for ((b, r) in alignSentences(mine, mineSentences, raw, rawSentences)) alignWords(mine, raw, b, r, tones)
        return merge(mine, tones)
    }

    /** The tone that covers the most characters, or null when no span has one. As in [AnnotatedTranscript], an emotion outranks a delivery of the same length (it counts three times). */
    fun dominant(spans: List<ToneSpan>): String? =
        spans.groupBy { it.tone }.maxByOrNull { (tone, v) -> v.sumOf { it.end - it.start } * if (tone in AnnotatedTranscript.EMOTIONS) 3 else 1 }?.key

    /** [text] cut into runs along [spans] (plain gaps have a null tone, blank gaps are left out). */
    fun runs(text: String, spans: List<ToneSpan>): List<ToneRun> {
        val out = ArrayList<ToneRun>()
        var at = 0
        fun plain(to: Int) { if (to > at && text.substring(at, to).isNotBlank()) out += ToneRun(text.substring(at, to).trim(), null) }
        for (s in spans) {
            val start = s.start.coerceIn(at, text.length); val end = s.end.coerceIn(start, text.length)
            if (end == start) continue
            plain(start); out += ToneRun(text.substring(start, end), s.tone); at = end
        }
        plain(text.length)
        return out
    }

    private val WS = Regex("""\s+""")
    private val DROP = Regex("""[^\p{L}\p{N}\p{M}]""")
    private fun norm(s: String) = s.lowercase().replace(DROP, "")

    private fun endsSentence(t: String): Boolean {
        val c = t.trimEnd('"', '\'', ')', ']', '”', '’').lastOrNull() ?: return false
        return c == '.' || c == '!' || c == '?' || c == '।'
    }

    /** Word indexes grouped into sentences; [endsAfter] says word i closes one. */
    private fun sentences(words: List<Word>, endsAfter: (Int) -> Boolean): List<IntRange> {
        val out = ArrayList<IntRange>()
        var from = 0
        for (i in words.indices) if (endsAfter(i) || i == words.lastIndex) { out += from..i; from = i + 1 }
        return out
    }

    private data class Match(val body: List<Int>, val raw: List<Int>)

    /** The words of each sentence as sorted ids, so two sentences are compared by walking two short arrays. */
    private fun bags(words: List<Word>, ss: List<IntRange>, ids: HashMap<String, Int>): List<IntArray> =
        ss.map { r -> words.subList(r.first, r.last + 1).filter { it.norm.isNotEmpty() }.map { ids.getOrPut(it.norm) { ids.size } }.sorted().toIntArray() }

    private fun common(a: IntArray, b: IntArray): Int {
        var x = 0; var y = 0; var c = 0
        while (x < a.size && y < b.size) { if (a[x] == b[y]) { c++; x++; y++ } else if (a[x] < b[y]) x++ else y++ }
        return c
    }

    /**
     * Monotone alignment of the note's sentences with the model's: one to one, or two to one and one to two (a cleanup merged or split them).
     * The score of a match is its Dice similarity times its size, so long matching sentences count for more; only matches of at least [ACCEPT] are taken.
     * A merged pair's overlap is the sum of its parts' overlaps (capped by the other side's size): a cheap estimate, the word alignment after it is exact.
     */
    private fun alignSentences(mine: List<Word>, ms: List<IntRange>, raw: List<Word>, rs: List<IntRange>): List<Match> {
        val n = ms.size; val m = rs.size
        val ids = HashMap<String, Int>()
        val ba = bags(mine, ms, ids); val rb = bags(raw, rs, ids)
        val size = { r: IntRange -> r.last - r.first + 1 }
        val over = Array(n) { i -> IntArray(m) { j -> if (kotlin.math.abs(i - j) <= BAND) common(ba[i], rb[j]) else 0 } }
        val best = Array(n + 1) { DoubleArray(m + 1) }
        val how = Array(n + 1) { IntArray(m + 1) }   // 0 skip a note sentence, 1 skip a model sentence, else 10 + bi*3 + ri
        for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) {
            var top = best[i + 1][j]; var pick = 0
            if (best[i][j + 1] > top) { top = best[i][j + 1]; pick = 1 }
            if (over[i][j] > 0 || (i + 1 < n && over[i + 1][j] > 0) || (j + 1 < m && over[i][j + 1] > 0)) for ((bi, ri) in SHAPES) {
                if (i + bi > n || j + ri > m) continue
                var c = 0; for (p in 0 until bi) for (q in 0 until ri) c += over[i + p][j + q]
                var na = 0; for (p in 0 until bi) na += size(ms[i + p])
                var nb = 0; for (q in 0 until ri) nb += size(rs[j + q])
                val sim = 2.0 * minOf(c, if (bi > 1) nb else na) / (na + nb)
                if (sim < ACCEPT) continue
                val score = best[i + bi][j + ri] + sim * (na + nb)
                if (score > top) { top = score; pick = 10 + bi * 3 + ri }
            }
            best[i][j] = top; how[i][j] = pick
        }
        val out = ArrayList<Match>()
        var i = 0; var j = 0
        while (i < n && j < m) {
            val h = how[i][j]
            when {
                h == 0 -> i++
                h == 1 -> j++
                else -> {
                    val bi = (h - 10) / 3; val ri = (h - 10) % 3
                    out += Match((i until i + bi).flatMap { ms[it].toList() }, (j until j + ri).flatMap { rs[it].toList() })
                    i += bi; j += ri
                }
            }
        }
        return out
    }

    private val SHAPES = listOf(1 to 1, 2 to 1, 1 to 2)

    /** Longest common subsequence of the words of a matched pair; matched words take the model's tone, the rest only a tone both neighbours share. */
    private fun alignWords(mine: List<Word>, raw: List<Word>, bi: List<Int>, ri: List<Int>, tones: Array<String?>) {
        val a = bi.size; val b = ri.size
        val lcs = Array(a + 1) { IntArray(b + 1) }
        for (x in a - 1 downTo 0) for (y in b - 1 downTo 0)
            lcs[x][y] = if (mine[bi[x]].norm.isNotEmpty() && mine[bi[x]].norm == raw[ri[y]].norm) lcs[x + 1][y + 1] + 1 else maxOf(lcs[x + 1][y], lcs[x][y + 1])
        val matched = BooleanArray(a)
        var x = 0; var y = 0
        while (x < a && y < b) {
            if (mine[bi[x]].norm.isNotEmpty() && mine[bi[x]].norm == raw[ri[y]].norm) { tones[bi[x]] = raw[ri[y]].tone; matched[x] = true; x++; y++ }
            else if (lcs[x + 1][y] >= lcs[x][y + 1]) x++ else y++
        }
        // An unmatched word takes the tone of the nearest matched word on each side, but only when both agree.
        val before = arrayOfNulls<String>(a); val after = arrayOfNulls<String>(a)
        var last: String? = null
        for (k in 0 until a) { if (matched[k]) last = tones[bi[k]]; before[k] = last }
        last = null
        for (k in a - 1 downTo 0) { if (matched[k]) last = tones[bi[k]]; after[k] = last }
        for (k in 0 until a) if (!matched[k] && before[k] != null && before[k] == after[k]) tones[bi[k]] = before[k]
    }

    /** Neighbouring words with the same tone become one span (it runs over the space between them). */
    private fun merge(mine: List<Word>, tones: Array<String?>): List<ToneSpan> {
        val out = ArrayList<ToneSpan>()
        var i = 0
        while (i < mine.size) {
            val t = tones[i]
            if (t == null) { i++; continue }
            var j = i
            while (j + 1 < mine.size && tones[j + 1] == t) j++
            out += ToneSpan(mine[i].start, mine[j].end, t)
            i = j + 1
        }
        return out
    }
}
