package app.talkto.model

enum class DiffKind { Same, Insert, Delete }

/** A run of words that is the same, new or gone. [text] keeps single spaces between words and real line breaks. */
data class DiffPart(val text: String, val kind: DiffKind)

/** Word-level difference between two texts, for the Refine preview. Deleted words come before the words that replace them. */
object WordDiff {
    private val TOKEN = Regex("""\n|[^\s]+""")
    private const val MAX_CELLS = 4_000_000

    fun diff(before: String, after: String): List<DiffPart> {
        val a = TOKEN.findAll(before).map { it.value }.toList()
        val b = TOKEN.findAll(after).map { it.value }.toList()
        var head = 0
        while (head < a.size && head < b.size && a[head] == b[head]) head++
        var tail = 0
        while (tail < a.size - head && tail < b.size - head && a[a.size - 1 - tail] == b[b.size - 1 - tail]) tail++
        val am = a.subList(head, a.size - tail)
        val bm = b.subList(head, b.size - tail)

        val ops = ArrayList<Pair<String, DiffKind>>(a.size + b.size)
        for (i in 0 until head) ops += a[i] to DiffKind.Same
        // shortcut: a very long middle is shown as one deletion and one insertion instead of an exact diff; upgrade with Myers if notes this long need a finer preview.
        if (am.size.toLong() * bm.size > MAX_CELLS) {
            am.forEach { ops += it to DiffKind.Delete }; bm.forEach { ops += it to DiffKind.Insert }
        } else {
            val w = bm.size + 1
            val lcs = IntArray((am.size + 1) * w)
            for (i in am.size - 1 downTo 0) for (j in bm.size - 1 downTo 0)
                lcs[i * w + j] = if (am[i] == bm[j]) lcs[(i + 1) * w + j + 1] + 1 else maxOf(lcs[(i + 1) * w + j], lcs[i * w + j + 1])
            var i = 0; var j = 0
            while (i < am.size && j < bm.size) when {
                am[i] == bm[j] -> { ops += am[i] to DiffKind.Same; i++; j++ }
                lcs[(i + 1) * w + j] >= lcs[i * w + j + 1] -> { ops += am[i] to DiffKind.Delete; i++ }
                else -> { ops += bm[j] to DiffKind.Insert; j++ }
            }
            while (i < am.size) ops += am[i++] to DiffKind.Delete
            while (j < bm.size) ops += bm[j++] to DiffKind.Insert
        }
        for (i in a.size - tail until a.size) ops += a[i] to DiffKind.Same

        // A replacement reads deletion first: inside every run of changes the deletions go before the insertions.
        var r = 0
        while (r < ops.size) {
            if (ops[r].second == DiffKind.Same) { r++; continue }
            var e = r
            while (e < ops.size && ops[e].second != DiffKind.Same) e++
            val run = ops.subList(r, e)
            val sorted = run.filter { it.second == DiffKind.Delete } + run.filter { it.second == DiffKind.Insert }
            for (n in sorted.indices) ops[r + n] = sorted[n]
            r = e
        }
        val out = ArrayList<DiffPart>()
        var k = 0
        while (k < ops.size) {
            val kind = ops[k].second
            val sb = StringBuilder()
            while (k < ops.size && ops[k].second == kind) {
                val t = ops[k].first
                if (t == "\n") { while (sb.isNotEmpty() && sb.last() == ' ') sb.setLength(sb.length - 1); sb.append('\n') } else sb.append(t).append(' ')
                k++
            }
            out += DiffPart(sb.toString(), kind)
        }
        return out
    }

    /** The text after the change: the same and inserted parts, as one string. */
    fun after(parts: List<DiffPart>): String = parts.filter { it.kind != DiffKind.Delete }.joinToString("") { it.text }.replace(Regex(""" +\n"""), "\n").trim()
}
