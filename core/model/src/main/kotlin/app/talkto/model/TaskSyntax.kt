package app.talkto.model

import java.time.ZonedDateTime
import java.util.Locale

/** The names that exist, so "add milk to Shopping" can know Shopping is a project. */
data class Names(val projects: List<String> = emptyList(), val sections: List<String> = emptyList(), val labels: List<String> = emptyList()) {
    companion object {
        fun of(b: TaskBoard) = Names(b.projects.filter { !it.archived }.map { it.name }, b.sections.map { it.name }, b.labels.map { it.name })
    }
}

/** What a clause (spoken) or a quick-add line (typed) says about a task besides its words and its time. [spans] are what was read, in the folded text. */
data class Mods(
    val project: String? = null,
    val section: String? = null,
    val labels: List<String> = emptyList(),
    val priority: Int? = null,
    val deadlineAt: Long? = null,
    val durationMin: Int? = null,
    val remindBefore: List<Int> = emptyList(),
    val spans: List<IntRange> = emptyList(),
) {
    val any get() = spans.isNotEmpty()

    /** [text] with everything read taken out. */
    fun strip(text: String): String {
        val sb = StringBuilder(text)
        for (r in spans.sortedByDescending { it.first }) sb.replace(r.first, minOf(r.last + 1, sb.length), " ")
        return sb.toString().replace(Regex("""\s+"""), " ").trim().trim(',', ' ')
    }
}

/**
 * Reads Todoist's quick-add marks (`#Project`, `/Section`, `@label`, `p1`-`p4`, `{deadline}`, `for 45 min`) and the same things said aloud
 * ("to the Shopping project", "label errands", "priority one", "deadline Friday", "remind me 30 minutes before"), English and Bangla.
 */
object TaskSyntax {
    private const val BS = """(?<![\p{L}\p{M}\p{N}])"""
    private const val BE = """(?![\p{L}\p{M}\p{N}])"""
    private const val WORD = """[\p{L}\p{M}\p{N}_-]+"""
    private fun r(p: String) = Regex(java.text.Normalizer.normalize(p, java.text.Normalizer.Form.NFC), RegexOption.IGNORE_CASE)

    private val hash = r("""(?<!\S)#($WORD)""")
    private val slash = r("""(?<!\S)/(\p{L}[\p{L}\p{M}\p{N}_-]*)""")
    private val at = r("""(?<!\S)@(\p{L}[\p{L}\p{M}\p{N}_-]*)""")
    private val pMark = r("""(?<!\S)p([1-4])$BE""")
    private val pSaid = r("""$BS(?:(?:with|at|as)\s+)?priority\s+(?:level\s+)?([1-4]|one|two|three|four)$BE""")
    private val pBn = r("""অগ্রাধিকার\s*([1-4])""")
    private val brace = r("""\{([^}]+)\}""")
    private val deadlineSaid = r("""$BS(?:(?:with|and)\s+)?(?:an?\s+|the\s+)?deadline\s+(?:of\s+|on\s+|is\s+|by\s+)?|ডেডলাইন\s+""")
    private const val N = """(\d{1,3}|an?|half\s+an?|one|two|three|four|five|ten|fifteen|twenty|thirty|forty\s+five)"""
    private const val U = """(minutes?|mins?|hours?|hrs?|days?)"""
    private val duration = r("""${BS}for\s+$N\s*(minutes?|mins?|hours?|hrs?)$BE""")
    private val before = r("""$BS(?:(?:and\s+)?(?:remind|alert|notify)\s+me\s+)?$N\s*$U\s+(?:before(?:hand)?|early|earlier|ahead|in\s+advance)$BE""")

    private val numbers = mapOf("a" to 1, "an" to 1, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "ten" to 10, "fifteen" to 15, "twenty" to 20, "thirty" to 30, "forty five" to 45)

    fun minutes(n: String, unit: String): Int {
        val word = n.lowercase(Locale.ROOT).replace(Regex("""\s+"""), " ")
        val u = unit.lowercase(Locale.ROOT)
        val each = if (u.startsWith("h")) 60 else if (u.startsWith("d")) 1440 else 1
        return if (word.startsWith("half")) each / 2 else (word.toIntOrNull() ?: numbers[word] ?: 1) * each
    }

    /** p1 is the heaviest weight. */
    fun weight(p: Int) = 4 - p.coerceIn(1, 4)

    private fun number(s: String) = s.toIntOrNull() ?: numbers[s.lowercase(Locale.ROOT)]!!

    fun read(text: String, now: ZonedDateTime, names: Names = Names()): Mods {
        val s = WhenParser.fold(text)
        val spans = mutableListOf<IntRange>()
        fun free(range: IntRange) = spans.none { it.first <= range.last && range.first <= it.last }
        fun take(re: Regex): MatchResult? = re.findAll(s).firstOrNull { free(it.range) }?.also { spans += it.range }

        var project: String? = null
        var section: String? = null
        val labels = mutableListOf<String>()
        var priority: Int? = null
        var deadline: Long? = null
        var durationMin: Int? = null
        val remind = mutableListOf<Int>()

        fun known(list: List<String>, said: String) = list.firstOrNull { it.equals(said, true) } ?: said

        take(hash)?.let { project = known(names.projects, it.groupValues[1].replace('_', ' ')) }
        take(slash)?.let { section = known(names.sections, it.groupValues[1].replace('_', ' ')) }
        while (true) { val m = take(at) ?: break; labels += known(names.labels, m.groupValues[1]) }
        (take(pMark) ?: take(pSaid) ?: take(pBn))?.let { priority = weight(number(it.groupValues[1])) }

        /** The longest run of words after [from] that is a time and nothing else. */
        fun timeAfter(from: Int): Pair<Due, Int>? {
            val words = Regex("""\S+""").findAll(s, from).take(5).toList()
            for (k in words.size downTo 1) {
                val end = words[k - 1].range.last + 1
                val part = s.substring(from, end).trimEnd(',', '.', ';', '।')
                val due = WhenParser.parse(part, now) ?: continue
                if (TaskExtraction.titleOf(part, due.spans).isEmpty()) return due to from + part.length
            }
            return null
        }
        take(brace)?.let { m -> deadline = WhenParser.parse(m.groupValues[1], now)?.at }
        deadlineSaid.findAll(s).firstOrNull { free(it.range) }?.let { m ->
            timeAfter(m.range.last + 1)?.let { (due, end) -> deadline = due.at; spans += m.range.first until end }
        }
        take(before)?.let { remind += minutes(it.groupValues[1], it.groupValues[2]) }
        take(duration)?.let { durationMin = minutes(it.groupValues[1], it.groupValues[2]) }

        /** "to the X project", "in project X", "X প্রজেক্টে"; a known name may be several words. */
        fun named(noun: String, bn: String, list: List<String>): String? {
            val names1 = list.sortedByDescending { it.length }.joinToString("") { Regex.escape(it) + "|" }
            val pre = """$BS(?:(?:to|in|into|under|on)\s+)(?:(?:the|my)\s+)?"""
            take(r("""$pre$noun\s+(?:called\s+|named\s+)?($names1$WORD)$BE"""))?.let { return known(list, it.groupValues[1]) }
            take(r("""$pre($names1$WORD)\s+$noun$BE"""))?.let { return known(list, it.groupValues[1]) }
            take(r("""($names1$WORD)\s+$bn"""))?.let { return known(list, it.groupValues[1]) }
            return null
        }
        if (section == null) section = named("section", "সেকশনে", names.sections)
        if (project == null) project = named("project", "প্রজেক্টে", names.projects)
        // "... to project Home section Kitchen": a section that exists needs no "in"
        if (section == null && names.sections.isNotEmpty()) {
            val list = names.sections.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
            take(r("""$BS(?:and\s+)?section\s+($list)$BE"""))?.let { section = known(names.sections, it.groupValues[1]) }
        }
        // "add milk to Shopping" (or "... to the Shopping list"): only an existing project, only at the end of what is left
        if (project == null && names.projects.isNotEmpty()) {
            val list = (names.projects + "Inbox").sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
            val left = Mods(spans = spans).strip(s).trimEnd('.', '!', '?', '।')
            val m = r("""$BS(?:to|in|into|on)\s+(?:(?:the|my)\s+)?($list)(?:\s+list)?$""").find(left)
            if (m != null) r(Regex.escape(m.value)).find(s)?.let { project = known(names.projects + "Inbox", m.groupValues[1]); spans += it.range }
        }
        for (m in r("""$BS(?:with\s+|and\s+)?(?:the\s+)?(?:labels?|labelled|labeled|tagged|tag)\s+(?:it\s+|as\s+)?($WORD)$BE""").findAll(s)) {
            if (free(m.range)) { labels += known(names.labels, m.groupValues[1]); spans += m.range }
        }
        return Mods(project, section, labels.distinct(), priority, deadline, durationMin, remind, spans)
    }
}
