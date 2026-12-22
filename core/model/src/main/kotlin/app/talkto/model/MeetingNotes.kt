package app.talkto.model

/** Asks a language model for the notes of a meeting and reads its answer. The model names the lines behind each statement by number; a statement without a real line is dropped. */
object MeetingNotes {
    /** Words of transcript per question: with the prompt and the answer this fits a 4096-token window, also in Bangla (see [weight]). */
    const val PART = 1100
    private const val OVERLAP = 2
    /** What the overview is written from (it has to fit one question), and what a short meeting lists at most; a longer one lists [PER_PART] for every part. */
    const val MAX_ITEMS = 40
    private const val PER_PART = 6

    /** The statements of the parts read so far, with the model that read them: another model starts over. */
    @kotlinx.serialization.Serializable class Parts(val model: String, val done: List<List<SummaryItem>>) {
        fun encode() = kotlinx.serialization.json.Json.encodeToString(serializer(), this)
        companion object { fun decode(s: String?): Parts? = s?.let { runCatching { kotlinx.serialization.json.Json.decodeFromString(serializer(), it) }.getOrNull() } }
    }

    private fun file(name: String) = MeetingNotes::class.java.getResource("/meeting/$name")!!.readText().trim()
    fun partPrompt(language: String) = file("part.txt").replace("{LANGUAGE}", language)
    fun mergePrompt(language: String) = file("merge.txt").replace("{LANGUAGE}", language)
    fun checkPrompt() = file("check.txt")
    fun askPrompt(language: String) = file("ask.txt").replace("{LANGUAGE}", language)

    /** Lines worth reading, numbered from 1 in the order they were said. */
    class Numbered(m: Meeting) {
        val lines: List<MeetingLine> = m.lines.filter { !it.text.isNullOrBlank() }.sortedBy { it.startMs }
        private val shown = lines.mapIndexed { i, l -> "${i + 1} ${m.nameOf(l.speaker)}: ${l.text!!.replace('\n', ' ').trim()}" }

        /** The transcript in parts a small model can read at once; neighbours share two lines so nothing is cut out of its sentence. */
        val parts: List<IntRange> = buildList {
            var from = 0; var sum = 0
            for (i in lines.indices) {
                val w = weight(shown[i])
                if (sum + w > PART && i > from) { add(from until i); from = maxOf(from + 1, i - OVERLAP); sum = (from until i).sumOf { weight(shown[it]) } }
                sum += w
            }
            if (lines.isNotEmpty()) add(from..lines.lastIndex)
        }
        fun text(part: IntRange): String = part.joinToString("\n") { shown[it] }
        fun idOf(number: Int): Long? = lines.getOrNull(number - 1)?.id
        fun numberOf(id: Long): Int? = lines.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.plus(1)
        fun shown(id: Long): String? = numberOf(id)?.let { shown[it - 1] }
    }

    /** Size in English words; other scripts take about three times as many tokens a word. */
    fun weight(s: String): Int { val words = s.split(' ').size; return if (s.count { it.code > 0x24F } > s.length / 3) words * 3 else words }

    private val head = Regex("""^[\s*#\-•\d.)]*(DECISION|ACTION|QUESTION|KEY)\**\s*[:\-]\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val cite = Regex("""\[([^\]]*)]""")
    private val number = Regex("""\d+""")

    /** The line numbers in a statement, ranges written out ("12-14"), and the statement without them. */
    private fun cited(s: String, range: IntRange, n: Numbered): Pair<String, List<Long>> {
        val found = cite.findAll(s).flatMap { m ->
            m.groupValues[1].split(',', ';').flatMap { p ->
                val x = number.findAll(p).map { it.value.toIntOrNull() ?: 0 }.toList()
                if (x.size == 2 && x[1] in x[0]..x[0] + 6) (x[0]..x[1]).toList() else x
            }
        }.filter { it - 1 in range }.mapNotNull { n.idOf(it) }.distinct().toList()
        return s.replace(cite, "").replace(Regex("""\s+([.,।!?])"""), "$1").trim().trimEnd('|', ' ').trim() to found
    }

    /** The statements in a model's answer to one part. */
    fun readPart(reply: String, part: IntRange, n: Numbered, names: Collection<String> = emptyList()): List<SummaryItem> = reply.lines().mapNotNull { raw ->
        val m = head.find(raw.trim()) ?: return@mapNotNull null
        val kind = LineKind.entries.first { it.name.equals(m.groupValues[1], true) }
        val (text, lines) = cited(m.groupValues[2], part, n)
        if (lines.isEmpty() || text.isBlank()) return@mapNotNull null
        if (kind != LineKind.Action) return@mapNotNull SummaryItem(kind, text.replace(" | ", ", "), lines)
        fun said(s: String?) = s?.trim()?.takeIf { it.isNotEmpty() && it !in setOf("-", "–", "—") && !it.equals("not said", true) && !it.equals("none", true) && !it.equals("unknown", true) }
        val f = text.split('|')
        if (f.size == 1) SummaryItem(kind, text, lines, who = names.firstOrNull { text.startsWith("$it ", true) })
        else said(f[1])?.let { SummaryItem(kind, it, lines, who = said(f[0]), whenSaid = said(f.getOrNull(2))) }
    }

    private fun bag(s: String) = Regex("""[\p{L}\p{M}\p{N}]{3,}""").findAll(s.lowercase()).map { it.value.take(6) }.toSet()

    /** The parts' statements as one list: the same thing said twice (parts overlap, meetings repeat) is one statement with both places. */
    fun merge(parts: List<List<SummaryItem>>): List<SummaryItem> {
        val out = ArrayList<SummaryItem>(); val from = ArrayList<Int>()
        for ((part, items) in parts.withIndex()) for (item in items) {
            val b = bag(item.text)
            val i = out.indexOfFirst { o -> val c = bag(o.text); o.kind == item.kind && b.isNotEmpty() && c.isNotEmpty() && (b intersect c).size * 10 >= minOf(b.size, c.size) * 8 }
            if (i < 0) { out += item; from += part }
            else { val o = out[i]; out[i] = o.copy(lines = (o.lines + item.lines).distinct(), who = o.who ?: item.who, whenSaid = o.whenSaid ?: item.whenSaid) }
        }
        return fair(out, from, maxOf(MAX_ITEMS, parts.size * PER_PART))
    }

    /** At most [max] statements, taken in turns from every part of the meeting ([from]), so its end is there like its start; decisions and actions go before questions and key points. */
    private fun fair(items: List<SummaryItem>, from: List<Int>, max: Int): List<SummaryItem> {
        if (items.size <= max) return items
        val turn = items.indices.groupBy { from[it] }.values.flatMap { part -> part.sortedBy { items[it].kind.ordinal }.mapIndexed { t, i -> i to t } }.toMap()
        return items.indices.sortedWith(compareBy({ turn.getValue(it) }, { from[it] })).take(max).sorted().map { items[it] }
    }

    /** The actions as a numbered list for the question which of them are left to do, and the answer read back: the others become "possible". An answer that names nothing usable changes nothing. */
    fun asChecklist(actions: List<SummaryItem>) = actions.mapIndexed { i, a -> "${i + 1}. ${a.who ?: "-"} | ${a.text} | ${a.whenSaid ?: "-"}" }.joinToString("\n")
    fun readCheck(reply: String, items: List<SummaryItem>): List<SummaryItem> {
        val keep = number.findAll(reply).mapNotNull { it.value.toIntOrNull() }.toSet()
        if (keep.isEmpty() && !reply.contains("NONE", true)) return items
        var i = 0
        return items.map { if (it.kind != LineKind.Action) it else it.copy(maybe = ++i !in keep) }
    }

    /** The statements as the model reads them when it writes the overview. */
    fun asNotes(items: List<SummaryItem>, n: Numbered): String = items.filter { !it.maybe }.let { sure ->
        fair(sure, sure.map { i -> val at = (i.lines.firstNotNullOfOrNull { n.numberOf(it) } ?: 1) - 1; n.parts.indexOfFirst { at in it } }, MAX_ITEMS)
    }.joinToString("\n") { i ->
        val who = listOfNotNull(i.who, i.text, i.whenSaid).joinToString(" | ")
        "${i.kind.name.uppercase()}: $who [${i.lines.mapNotNull { n.numberOf(it) }.joinToString(", ")}]"
    }

    /** The title and overview. A sentence that names no real line gets those of the statements it repeats ([items]); one that repeats none links nowhere. */
    fun readMerge(reply: String, n: Numbered, items: List<SummaryItem> = emptyList()): Pair<String, List<SummarySentence>> {
        val title = Regex("""TITLE\**\s*:\s*(.+)""", RegexOption.IGNORE_CASE).find(reply)?.groupValues?.get(1)?.trim('*', '"', ' ', '.').orEmpty()
        val body = Regex("""OVERVIEW\**\s*:\s*(.+)""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(reply)?.groupValues?.get(1)?.trim().orEmpty()
        return title.take(80) to sentences(body, n).map { if (it.lines.isEmpty()) it.copy(lines = sourcesOf(it.text, items)) else it }
    }

    private fun sourcesOf(sentence: String, items: List<SummaryItem>): List<Long> {
        val said = bag(sentence)
        return items.map { it to (bag(it.text) intersect said).size }.filter { it.second >= 2 }.sortedByDescending { it.second }.take(2).flatMap { it.first.lines.take(2) }.distinct()
    }

    /** An answer or overview cut into sentences, each with the lines named in it (before or after its full stop). */
    fun sentences(body: String, n: Numbered): List<SummarySentence> {
        val s = body.replace('\n', ' ').trim()
        val out = ArrayList<SummarySentence>()
        var from = 0; var i = 0
        fun close(end: Int) {
            val (text, lines) = cited(s.substring(from, end), n.lines.indices, n)
            if (text.any(Char::isLetter)) out += SummarySentence(text.trim('*', ' '), lines)
            from = end
        }
        while (i < s.length) {
            val c = s[i]
            if (c == '[') { i = s.indexOf(']', i).let { if (it < 0) s.length else it + 1 }; continue }
            i++
            val ends = c == '।' || (c in ".!?" && (i == s.length || s[i].isWhitespace() || s[i] == '[') && !(c == '.' && SHORT.containsMatchIn(s.substring(from, i))))
            if (!ends) continue
            // the lines may stand after the full stop
            while (true) { val open = s.indexOf('[', i); if (open < 0 || s.substring(i, open).isNotBlank()) break; i = s.indexOf(']', open).let { if (it < 0) s.length else it + 1 } }
            close(i)
        }
        if (from < s.length) close(s.length)
        return out
    }

    /** A dot after a title does not end a sentence. */
    private val SHORT = Regex("""\b(Mr|Mrs|Ms|Dr|vs|e\.g|i\.e)\.$""")

    /** The lines that fit a question best, in the order they were said, with their neighbours: what "Ask this meeting" gives the model when the whole transcript is too long. */
    fun linesFor(question: String, n: Numbered): List<Int> {
        val all = n.lines.indices
        if (all.sumOf { weight(n.shown(n.lines[it].id)!!) } <= PART) return all.toList()
        val ask = bag(question)
        val df = HashMap<String, Int>()
        val bags = n.lines.map { bag(it.text!!).also { b -> b.forEach { w -> df.merge(w, 1, Int::plus) } } }
        val picked = sortedSetOf<Int>()
        var sum = 0
        for (i in all.sortedByDescending { i -> (bags[i] intersect ask).sumOf { 1.0 / df.getValue(it) } }) {
            if ((bags[i] intersect ask).isEmpty() && picked.isNotEmpty()) break
            for (j in i - 1..i + 1) if (j in all && j !in picked) { val w = weight(n.shown(n.lines[j].id)!!); if (sum + w <= PART) { picked += j; sum += w } }
            if (sum > PART * 9 / 10) break
        }
        return picked.toList()
    }

    /** The whole meeting as Markdown: summary first, then the transcript. */
    fun markdown(m: Meeting, title: String, date: String, words: Map<LineKind, String>, overview: String, transcript: String, myNotes: String): String = buildString {
        val n = Numbered(m)
        append("# ").append(title).append("\n\n").append(date).append("\n")
        m.summary?.let { s ->
            if (s.overview.isNotEmpty()) append("\n## ").append(overview).append("\n\n").append(s.overview.joinToString(" ") { it.text }).append("\n")
            for (k in LineKind.entries) s.of(k).takeIf { it.isNotEmpty() }?.let { list ->
                append("\n## ").append(words.getValue(k)).append("\n\n")
                for (i in list) append(if (k == LineKind.Action) "- [ ] " else "- ").append(listOfNotNull(i.who?.let { "**$it**:" }, i.text, i.whenSaid?.let { "($it)" }).joinToString(" ")).append("\n")
            }
        }
        if (m.notes.isNotBlank()) append("\n## ").append(myNotes).append("\n\n").append(m.notes.trim()).append("\n")
        if (n.lines.isNotEmpty()) {
            append("\n## ").append(transcript).append("\n\n")
            for (l in n.lines) append("**").append(m.nameOf(l.speaker)).append("** ").append(clock(l.startMs)).append("  \n").append(l.text!!.trim()).append("\n\n")
        }
    }.trimEnd() + "\n"

    fun clock(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(java.util.Locale.ROOT, s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(java.util.Locale.ROOT, s / 60, s % 60) }
}
