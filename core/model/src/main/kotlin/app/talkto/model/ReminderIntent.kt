package app.talkto.model

import java.text.Normalizer

/**
 * Whether a clause asks for an alert. A due date alone never does: no match here means no reminder, whatever a model says.
 * It is checked per clause ("buy milk tomorrow and remind me to call mom at 6 pm" has one reminder, on the second task).
 */
object ReminderIntent {
    private const val BS = """(?<![\p{L}\p{M}\d])"""
    private const val BE = """(?![\p{L}\p{M}\d])"""
    private const val TAIL = """(?:\s+(?:to|about|that|for|of))?"""
    private fun r(p: String) = Regex(Normalizer.normalize(p, Normalizer.Form.NFC), RegexOption.IGNORE_CASE)

    private val phrases = listOf(
        r("""$BS(?:remind\s+me|remind\s+us|reminder\s+to|set\s+(?:an?\s+)?(?:reminder|alarm)|alert\s+me|notify\s+me|ping\s+me|(?:don'?t|do\s+not)\s+let\s+me\s+forget|please\s+remind)$BE$TAIL"""),
        r("""$BS(?:(?:add|make|create|put)\s+(?:an?\s+)?(?:reminder|alarm)|reminder\s+(?:to|for|about))$BE$TAIL"""),
        r("""মনে\s*করিয়ে\s*(?:দিও|দিবে|দাও|দেবে|দিন)$TAIL"""),
        r("""(?:রিমাইন্ডার|রিমাইন্ড|অ্যালার্ম|এলার্ম|অ্যালার্ট)$TAIL"""),
        r("""${BS}mone\s+koriye\s+(?:dio|dibe|dao|din)$BE"""),
    )
    private val negated = r("""$BS(?:(?:don'?t|do\s+not|no\s+need\s+to|never)\s+(?:remind|alert|notify|ping)|no\s+reminders?)""")

    /** Where the request for an alert is in [clause], including a following "to"/"about"; null when there is none. */
    fun find(clause: String): IntRange? {
        val s = WhenParser.fold(clause)
        if (negated.containsMatchIn(s)) return null
        return phrases.firstNotNullOfOrNull { it.find(s)?.range }
    }

    fun has(clause: String): Boolean = find(clause) != null
}
