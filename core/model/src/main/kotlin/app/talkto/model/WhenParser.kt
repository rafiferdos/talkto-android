package app.talkto.model

import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Month
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

/**
 * A time phrase, resolved. [at] is epoch ms (the start of the day when [hasTime] is false). [spans] are the pieces of the text that were read,
 * as indexes into [WhenParser.fold] of that text; [phrase] covers them from the first to the last.
 */
data class Due(val at: Long, val hasTime: Boolean, val repeat: String?, val phrase: String, val spans: List<IntRange>, val fromDone: Boolean = false)

/**
 * Reads when something should happen from English, Bangla and romanised Bangla ("kal", "porshu", "bikel"). Pure: it needs only the current time and zone.
 * Rules (also in docs/deviations.md):
 * - no time of day means the date is all-day; a morning/afternoon/evening/night word without a clock time means 9:00/14:00/18:00/21:00 (বিকেল 16:00);
 * - "at 5" with no date is the nearest future 5 o'clock, AM or PM; with a date it follows the context: 1 to 6 is PM, 7 to 11 is AM, 12 is noon;
 * - a bare weekday ("on Monday") is the next one after today, "this Monday" may be today, "next Monday" is that day of next week (Monday to Sunday weeks);
 * - "kal" and "porshu" mean both "tomorrow" and "yesterday" (and the day after / before): with a past-tense verb in the same clause the result is null.
 */
object WhenParser {
    /** Composed (NFC) and Bangla digits as 0-9, case kept. NFC matters: য় (U+09DF) is written as য + nukta there, and typed text can be either. */
    fun fold(s: String): String = buildString { for (c in Normalizer.normalize(s, Normalizer.Form.NFC)) append(if (c in '০'..'৯') '0' + (c - '০') else c) }

    private fun low(s: String) = String(CharArray(s.length) { s[it].lowercaseChar() })

    private fun nfc(p: String) = Normalizer.normalize(p, Normalizer.Form.NFC)
    private fun r(p: String) = Regex(nfc(p))

    private const val BS = """(?<![\p{L}\p{M}\d])"""
    private const val BE = """(?![\p{L}\p{M}\d])"""
    private const val EN_DAYS = "monday|tuesday|wednesday|thursday|friday|saturday|sunday"
    private const val BN_DAYS = "সোমবার|মঙ্গলবার|বুধবার|বৃহস্পতিবার|শুক্রবার|শনিবার|রবিবার"
    private const val MONTHS = "january|february|march|april|may|june|july|august|september|october|november|december|jan|feb|mar|apr|jun|jul|aug|sept|sep|oct|nov|dec"
    private const val ROMAN_PERIODS = "shokal|sokal|dupure|dupur|bikele|bikel|bikale|bikal|shondhya|sondha|raate|raat|rat"
    private const val BN_PERIODS = "সকাল|দুপুর|বিকেল|সন্ধ্যা|রাত"
    private const val BN_SUFFIX = "(?:ের|ে|য়)?"

    private val enDays = mapOf("monday" to DayOfWeek.MONDAY, "tuesday" to DayOfWeek.TUESDAY, "wednesday" to DayOfWeek.WEDNESDAY, "thursday" to DayOfWeek.THURSDAY, "friday" to DayOfWeek.FRIDAY, "saturday" to DayOfWeek.SATURDAY, "sunday" to DayOfWeek.SUNDAY)
    private val bnDays = mapOf("সোমবার" to DayOfWeek.MONDAY, "মঙ্গলবার" to DayOfWeek.TUESDAY, "বুধবার" to DayOfWeek.WEDNESDAY, "বৃহস্পতিবার" to DayOfWeek.THURSDAY, "শুক্রবার" to DayOfWeek.FRIDAY, "শনিবার" to DayOfWeek.SATURDAY, "রবিবার" to DayOfWeek.SUNDAY).mapKeys { nfc(it.key) }
    private val months = Month.entries.associateBy { it.name.lowercase().take(3) }
    private val numberWords = mapOf("a" to 1, "an" to 1, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "ten" to 10, "fifteen" to 15, "twenty" to 20, "thirty" to 30)

    private const val NTH = "1st|2nd|3rd|4th|5th|first|second|third|fourth|fifth|last"
    private val rEveryN = r("""${BS}every(!)?\s+(\d{1,3}|other|two|three|four|five|six)\s+(day|week|month|year)s?$BE""")
    private val rEveryNth = r("""${BS}every(!)?\s+($NTH)\s+($EN_DAYS|day)(?:\s+of\s+(?:the|each)\s+month)?$BE""")
    private val rEveryDom = r("""${BS}every(!)?\s+(\d{1,2})(?:st|nd|rd|th)(?:\s+of\s+(?:the|each)\s+month)?$BE""")
    private val rEveryUnit = r("""${BS}every!\s*(day|week|month|year)$BE""")
    private val rEveryList = r("""${BS}every\s+((?:$EN_DAYS)(?:\s*(?:,|and)\s*(?:$EN_DAYS))+)$BE""")
    private val rYearly = r("""$BS(?:every\s+year|yearly|annually)$BE""")
    private val rUntil = r("""${BS}(?:until|ending(?:\s+on)?)\s+""")
    private val rStarting = r("""${BS}(?:starting(?:\s+on|\s+from)?|beginning)\s+""")
    private val nthWords = mapOf("first" to 1, "second" to 2, "third" to 3, "fourth" to 4, "fifth" to 5, "last" to -1)

    private enum class Period(val hour: Int) { Morning(9), Afternoon(14), Dupur(14), Bikel(16), Evening(18), Night(21) }

    private fun period(word: String): Period? = when (nfc(word).removeSuffix(nfc("ের")).removeSuffix("ে").removeSuffix(nfc("য়"))) {
        "morning", "shokal", "sokal", "সকাল" -> Period.Morning
        "afternoon" -> Period.Afternoon
        "dupur", "dupure", "দুপুর" -> Period.Dupur
        "bikel", "bikele", "bikal", "bikale", "বিকেল" -> Period.Bikel
        "evening", "shondhya", "sondha", "সন্ধ্যা" -> Period.Evening
        "night", "raat", "raate", "rat", "রাত" -> Period.Night
        else -> null
    }

    /** The hour on the 24-hour clock for [h] (1 to 12) said with [p], and a day shift (a night "12" is the next midnight). */
    private fun withPeriod(h: Int, p: Period): Pair<Int, Int> = when (p) {
        Period.Morning -> h to 0
        Period.Dupur -> (if (h == 12 || h in 10..11) h else h + 12) to 0
        Period.Afternoon, Period.Bikel, Period.Evening -> (if (h == 12) 12 else h + 12) to 0
        Period.Night -> if (h == 12) 0 to 1 else (if (h in 6..11) h + 12 else h) to 0
    }

    private val rDailyEn = r("""$BS(?:every\s*day|everyday|daily)$BE""")
    private val rWeekdays = r("""$BS(?:every\s+weekday|weekdays)$BE""")
    private val rEveryDayEn = r("""${BS}every\s+($EN_DAYS)$BE""")
    private val rWeeklyEn = r("""$BS(?:every\s+week|weekly)$BE""")
    private val rMonthlyEn = r("""$BS(?:every\s+month|monthly)$BE""")
    private val rDailyBn = r("""(?:প্রতিদিন|$BS(?:protidin|prottoh))$BE""")
    private val rWeeklyBn = r("""প্রতি\s*সপ্তাহে?$BE""")
    private val rMonthlyBn = r("""প্রতি\s*মাসে?$BE""")
    private val rEveryDayBn = r("""প্রতি\s*($BN_DAYS)$BE""")

    private val rDuration = r("""${BS}in\s+(\d+|a|an|half an?|one|two|three|four|five|six|ten|fifteen|twenty|thirty)\s*(minutes?|mins?|hours?|hrs?|days?|weeks?)$BE""")
    private val rDurationBn = r("""(\d+)\s*(মিনিট|ঘণ্টা|ঘন্টা|দিন|সপ্তাহ)\s*(?:পরে|পর)$BE""")

    private const val HOURS = "one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve"
    private val rNoon = r("""$BS(?:at\s+)?(noon|midday|midnight)$BE""")
    private val rAmPm = r("""$BS(?:(?:at|by|around)\s+)?(\d{1,2}|$HOURS)(?::(\d{2}))?\s*([ap])\.?\s?m\.?$BE""")
    private val rColon = r("""$BS(?:(?:at|by|around)\s+)?(\d{1,2}):(\d{2})$BE""")
    private val rDot = r("""$BS(?:(?:at|by|around)\s+)?(\d{1,2})\.(\d{2})$BE(?!\s*(?:%|kg|km|g|mg|ml|l|dollars?|usd|bdt|taka|tk|rupees?))""")   // "17.00": only with at/by/around or an hour past noon (a bare "5.30" is a number)
    private val clockWords = mapOf("one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12)
    private val rHalfPast = r("""$BS(?:(?:at|by|around)\s+)?(half|quarter)\s+(past|to)\s+(\d{1,2}|$HOURS)$BE""")
    private val rAt = r("""$BS(?:at|by|around)\s+(\d{1,2})(?:\s*o'?clock)?(?![\d:])(?!\s*(?:st|nd|rd|th)$BE)$BE""")
    /** "at five": an hour in words only where nothing else can be meant ("at one point" and "around ten people" are not times). */
    private val rAtWord = r("""$BS(?:(?:at|by|around)\s+($HOURS)(?=\s*(?:$|[,.;!?।]|(?:today|to ?morrow|tonight|on|in the|and|$EN_DAYS)$BE))|($HOURS)\s*o'?clock$BE)""")
    private val rClockBn = r("""$BS(?:($BN_PERIODS)$BN_SUFFIX\s*)?(?:(সাড়ে|সওয়া|পৌনে)\s*)?(\d{1,2})(?::(\d{2}))?\s*(?:টায়|টার|টা)(?:\s*সময়ে?)?$BE""")
    private val rClockRoman = r("""$BS(?:($ROMAN_PERIODS)\s+)?(\d{1,2})(?::(\d{2}))?\s*(?:tay|ta)$BE""")

    private val rDayAfter = r("""$BS(?:on\s+)?day after to ?morrow$BE""")
    private val rTomorrow = r("""$BS(?:by\s+)?to ?morrow$BE""")   // Canary writes "to morrow"
    private val rToday = r("""$BS(?:by\s+)?today$BE""")
    private val rTonight = r("""${BS}tonight$BE""")
    private val rTomorrowBn = r("""$BS(আগামীকাল|আগামী\s*কাল|কালকে|কাল)$BE""")
    private val rPorshuBn = r("""$BS(পরশুদিন|পরশু)$BE""")
    private val rTodayBn = r("""$BS(আজকে|আজ)$BE""")
    private val rKalRoman = r("""$BS(kalke|kal)$BE""")
    private val rPorshuRoman = r("""$BS(porshudin|porshu)$BE""")
    private val rTodayRoman = r("""$BS(ajke|aaj|aj)$BE""")
    private val rWeekdayEn = r("""$BS(?:(this|next|on)\s+)?($EN_DAYS)$BE""")
    private val rWeekdayBn = r("""$BS(?:(আগামী)\s+)?($BN_DAYS)(?:ের|ে)?$BE""")
    private val rDom = r("""$BS(?:on\s+)?(?:the\s+)?(\d{1,2})(?:st|nd|rd|th)(?:\s+of\s+(?:this|the)\s+month)?$BE""")
    private val rDomBn = r("""$BS(\d{1,2})\s*তারিখে?$BE""")
    private val rMonthDay = r("""$BS(?:on\s+)?($MONTHS)\.?\s+(\d{1,2})(?:st|nd|rd|th)?$BE""")
    private val rDayMonth = r("""$BS(?:on\s+)?(\d{1,2})(?:st|nd|rd|th)?\s+(?:of\s+)?($MONTHS)$BE""")

    private val rPeriodEn = r("""$BS(?:(?:in\s+the|this|at)\s+)?(morning|afternoon|evening|night)$BE""")
    private val rPeriodRoman = r("""$BS($ROMAN_PERIODS)$BE""")
    private val rPeriodBn = r("""$BS($BN_PERIODS)$BN_SUFFIX$BE""")

    private val rPast = r("""(?:লাম|েছিল\p{L}*|ছিল\p{L}*|গেল|গেলো|করল|করলো|এলো|এল|হলো|হল)$BE|$BS[a-z]*(?:lam|chilam|chilo|chilen|gelo|korlo|holo|elo)$BE""")

    private fun clash(a: IntRange, b: IntRange) = a.first <= b.last && b.first <= a.last

    /** What [text] says about when, relative to [now]; null when it says nothing about time (or "kal" is ambiguous, see above). */
    fun parse(text: String, now: ZonedDateTime): Due? {
        val s = low(fold(text))
        val claimed = mutableListOf<IntRange>()
        fun find(re: Regex): MatchResult? = re.findAll(s).firstOrNull { m -> claimed.none { clash(it, m.range) } }?.also { claimed += it.range }

        var repeat: String? = null
        var repeatDay: DayOfWeek? = null
        var fromDone = false
        /** The first day of a rule that names one ("every last friday", "every 3rd"). */
        var repeatStart: LocalDate? = null
        val today = now.toLocalDate()
        val long = find(rEveryList)?.let { m -> "every " + Regex(EN_DAYS).findAll(m.groupValues[1]).map { it.value }.joinToString(",") }
            ?: find(rEveryN)?.let { m ->
                fromDone = m.groupValues[1] == "!"
                val n = m.groupValues[2].toIntOrNull() ?: if (m.groupValues[2] == "other") 2 else numberWords[m.groupValues[2]]!!
                val unit = m.groupValues[3]
                if (n <= 1) mapOf("day" to "daily", "week" to "weekly", "month" to "monthly", "year" to "yearly")[unit] else "every $n ${unit}s"
            }
            ?: find(rEveryNth)?.let { m ->
                fromDone = m.groupValues[1] == "!"
                val n = nthWords[m.groupValues[2]] ?: m.groupValues[2].dropLast(2).toInt()
                val rule = "every ${if (n < 0) "last" else ordinal(n)} ${m.groupValues[3]}"
                repeatStart = Repeats.monthly(rule, today)
                rule
            }
            ?: find(rEveryDom)?.let { m ->
                val n = m.groupValues[2].toInt()
                if (n !in 1..31) null else { fromDone = m.groupValues[1] == "!"; val rule = "every ${ordinal(n)}"; repeatStart = Repeats.monthly(rule, today); rule }
            }
            ?: find(rEveryUnit)?.let { m -> fromDone = true; mapOf("day" to "daily", "week" to "weekly", "month" to "monthly", "year" to "yearly")[m.groupValues[1]] }
            ?: find(rYearly)?.let { "yearly" }
        val everyEn = if (long == null) find(rEveryDayEn) else null
        val everyBn = if (long == null && everyEn == null) find(rEveryDayBn) else null
        if (long != null) repeat = long
        else if (everyEn != null) { repeat = "weekly"; repeatDay = enDays[everyEn.groupValues[1]] }
        else if (everyBn != null) { repeat = "weekly"; repeatDay = bnDays[nfc(everyBn.groupValues[1])] }
        else if (find(rDailyEn) != null || find(rDailyBn) != null) repeat = "daily"
        else if (find(rWeekdays) != null) repeat = "weekdays"
        else if (find(rWeeklyEn) != null || find(rWeeklyBn) != null) repeat = "weekly"
        else if (find(rMonthlyEn) != null || find(rMonthlyBn) != null) repeat = "monthly"

        val zone = now.zone
        // "until June 30" ends the series, "starting Monday" begins it: the date after the word belongs to the repeat, not to the task
        var until: LocalDate? = null
        var start: LocalDate? = null
        fun tail(re: Regex): LocalDate? {
            val m = re.findAll(s).firstOrNull { x -> claimed.none { clash(it, x.range) } } ?: return null
            val rest = s.substring(m.range.last + 1)
            val words = Regex("""\S+""").findAll(rest).take(4).toList()
            for (k in words.size downTo 1) {
                val part = rest.substring(0, words[k - 1].range.last + 1)
                val due = parse(part, now) ?: continue
                if (due.spans.first().first != 0 || due.spans.last().last != part.length - 1) continue
                claimed += m.range.first..(m.range.last + part.length)
                return java.time.Instant.ofEpochMilli(due.at).atZone(zone).toLocalDate()
            }
            return null
        }
        if (repeat != null) { until = tail(rUntil); start = tail(rStarting) }
        var date: LocalDate? = start
        var forceToday = false
        var kal = false

        find(rDuration)?.let { m ->
            val n = if (m.groupValues[1].startsWith("half")) 0 else m.groupValues[1].toIntOrNull() ?: numberWords[m.groupValues[1]] ?: return null
            val unit = m.groupValues[2]
            val minutes = when {
                m.groupValues[1].startsWith("half") -> 30L
                unit.startsWith("min") -> n.toLong()
                unit.startsWith("h") -> n * 60L
                else -> 0L
            }
            if (minutes > 0) return finish(now.truncatedTo(java.time.temporal.ChronoUnit.MINUTES).plusMinutes(minutes).toInstant().toEpochMilli(), true, repeat, s, claimed)
            date = today.plusDays(if (unit.startsWith("w")) n * 7L else n.toLong())
        }
        find(rDurationBn)?.let { m ->
            val n = m.groupValues[1].toInt()
            when (m.groupValues[2]) {
                "মিনিট" -> return finish(now.truncatedTo(java.time.temporal.ChronoUnit.MINUTES).plusMinutes(n.toLong()).toInstant().toEpochMilli(), true, repeat, s, claimed)
                "ঘণ্টা", "ঘন্টা" -> return finish(now.truncatedTo(java.time.temporal.ChronoUnit.MINUTES).plusHours(n.toLong()).toInstant().toEpochMilli(), true, repeat, s, claimed)
                "দিন" -> date = today.plusDays(n.toLong())
                else -> date = today.plusDays(n * 7L)
            }
        }

        // The clock.
        var hour: Int? = null
        var minute = 0
        var known = false       // the hour is already on the 24-hour clock
        var shift = 0
        var per: Period? = null
        find(rNoon)?.let { m -> if (m.groupValues[1] == "midnight") { hour = 0; shift = 1 } else hour = 12; known = true }
        if (hour == null) find(rAmPm)?.let { m ->
            val h = m.groupValues[1].let { it.toIntOrNull() ?: clockWords[it]!! }
            if (h in 1..12) { hour = h % 12 + if (m.groupValues[3] == "p") 12 else 0; minute = m.groupValues[2].ifEmpty { "0" }.toInt(); known = true } else claimed.removeAt(claimed.lastIndex)
        }
        if (hour == null) find(rColon)?.let { m ->
            val h = m.groupValues[1].toInt(); val mi = m.groupValues[2].toInt()
            if (h < 24 && mi < 60) { hour = h; minute = mi; known = h == 0 || h >= 13 } else claimed.removeAt(claimed.lastIndex)
        }
        if (hour == null) find(rDot)?.let { m ->
            val h = m.groupValues[1].toInt(); val mi = m.groupValues[2].toInt()
            val said = m.value.startsWith("at") || m.value.startsWith("by") || m.value.startsWith("around")
            if (h < 24 && mi < 60 && (said || h >= 13)) { hour = h; minute = mi; known = h == 0 || h >= 13 } else claimed.removeAt(claimed.lastIndex)
        }
        if (hour == null) find(rHalfPast)?.let { m ->
            val n = m.groupValues[3].toIntOrNull() ?: clockWords[m.groupValues[3]]!!
            val quarter = m.groupValues[1] == "quarter"
            if (n !in 1..12 || (m.groupValues[2] == "to" && !quarter)) { claimed.removeAt(claimed.lastIndex) }
            else if (m.groupValues[2] == "to") { hour = if (n == 1) 12 else n - 1; minute = 45 }
            else { hour = n; minute = if (quarter) 15 else 30 }
        }
        if (hour == null) find(rAt)?.let { m ->
            val h = m.groupValues[1].toInt()
            if (h in 1..23) { hour = h; known = h >= 13 } else claimed.removeAt(claimed.lastIndex)
        }
        if (hour == null) find(rAtWord)?.let { m -> hour = clockWords[m.groupValues[1].ifEmpty { m.groupValues[2] }] }
        if (hour == null) find(rClockBn)?.let { m ->
            var h = m.groupValues[3].toInt()
            val special = m.groupValues[2]
            minute = m.groupValues[4].ifEmpty { "0" }.toInt()
            when (nfc(special)) { nfc("সাড়ে") -> minute = 30; nfc("সওয়া") -> minute = 15; nfc("পৌনে") -> { h -= 1; if (h == 0) h = 12; minute = 45 } }
            if (h in 0..23) { hour = h; per = m.groupValues[1].takeIf { it.isNotEmpty() }?.let(::period) } else claimed.removeAt(claimed.lastIndex)
        }
        if (hour == null) find(rClockRoman)?.let { m ->
            val h = m.groupValues[2].toInt()
            minute = m.groupValues[3].ifEmpty { "0" }.toInt()
            if (h in 0..23) { hour = h; per = m.groupValues[1].takeIf { it.isNotEmpty() }?.let(::period) } else claimed.removeAt(claimed.lastIndex)
        }

        // The day.
        if (date == null) {
            if (find(rDayAfter) != null) date = today.plusDays(2)
            else if (find(rTomorrow) != null) date = today.plusDays(1)
            else if (find(rTonight) != null) { date = today; per = Period.Night; forceToday = true }
            else if (find(rToday) != null || find(rTodayBn) != null || find(rTodayRoman) != null) date = today
            else if (find(rPorshuBn) != null || find(rPorshuRoman) != null) { date = today.plusDays(2); kal = true }
            else if (find(rTomorrowBn) != null || find(rKalRoman) != null) { date = today.plusDays(1); kal = true }
        }
        if (date == null) find(rWeekdayEn)?.let { m ->
            val d = enDays[m.groupValues[2]]!!
            date = when (m.groupValues[1]) {
                "this" -> today.with(TemporalAdjusters.nextOrSame(d))
                "next" -> today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).plusDays((d.value - 1).toLong())
                else -> today.with(TemporalAdjusters.next(d))
            }
        }
        if (date == null) find(rWeekdayBn)?.let { m -> date = today.with(TemporalAdjusters.next(bnDays[nfc(m.groupValues[2])]!!)) }
        if (date == null) find(rMonthDay)?.let { m -> date = monthDay(months[m.groupValues[1].take(3)]!!, m.groupValues[2].toInt(), today) ?: run { claimed.removeAt(claimed.lastIndex); null } }
        if (date == null) find(rDayMonth)?.let { m -> date = monthDay(months[m.groupValues[2].take(3)]!!, m.groupValues[1].toInt(), today) ?: run { claimed.removeAt(claimed.lastIndex); null } }
        if (date == null) find(rDom)?.let { m -> date = dayOfMonth(m.groupValues[1].toInt(), today) ?: run { claimed.removeAt(claimed.lastIndex); null } }
        if (date == null) find(rDomBn)?.let { m -> date = dayOfMonth(m.groupValues[1].toInt(), today) ?: run { claimed.removeAt(claimed.lastIndex); null } }

        // The part of the day.
        if (per == null) {
            find(rPeriodEn)?.let { m -> per = period(m.groupValues[1]); if (m.value.startsWith("this")) forceToday = true }
                ?: find(rPeriodBn)?.let { per = period(it.groupValues[1]) }
                ?: find(rPeriodRoman)?.let { per = period(it.groupValues[1]) }
        }

        if (claimed.isEmpty()) return null
        if (kal && rPast.containsMatchIn(s)) return null

        if (repeatDay != null && date == null) date = today.with(TemporalAdjusters.nextOrSame(repeatDay!!))
        if (repeat != null && repeatStart != null && date == null) date = repeatStart
        val listed = Repeats.days(repeat)
        if (listed.isNotEmpty() && date == null) date = generateSequence(today) { it.plusDays(1) }.first { it.dayOfWeek in listed }

        fun at(d: LocalDate, t: LocalTime) = d.atTime(t).atZone(zone).toInstant().toEpochMilli()
        fun future(d: LocalDate, t: LocalTime) = at(d, t) > now.toInstant().toEpochMilli()

        var d = date
        var time: LocalTime? = null
        val h0 = hour
        if (h0 != null) {
            val h24: Int
            val p = per
            if (known) h24 = h0
            else if (h0 >= 13 || h0 == 0) h24 = h0
            else if (p != null) { val (hh, sh) = withPeriod(h0, p); h24 = hh; shift = sh }
            else {
                val a = h0 % 12
                val cands = listOf(a, a + 12).map { LocalTime.of(it, minute) }
                val context = if (h0 in 1..6) a + 12 else if (h0 == 12) 12 else a
                if (d != null && d != today) h24 = context
                else {
                    val day = d ?: today
                    val fut = cands.firstOrNull { future(day, it) }
                    if (fut != null) h24 = fut.hour
                    else if (d == null) { h24 = cands.first().hour; d = today.plusDays(1) }
                    else h24 = context
                }
            }
            time = LocalTime.of(h24, minute)
            if (d == null) d = if (future(today.plusDays(shift.toLong()), time)) today else today.plusDays(1)
            d = d!!.plusDays(shift.toLong())
        } else if (per != null) {
            time = LocalTime.of(per!!.hour, 0)
            if (d == null) d = if (forceToday || future(today, time)) today else today.plusDays(1)
        } else if (d == null) {
            // only a repeat word: "every day" starts today
            d = today
        }

        var hasTime = time != null
        var ldt: LocalDateTime = d!!.atTime(time ?: LocalTime.MIDNIGHT)
        if (repeat == "weekdays") while (ldt.dayOfWeek >= DayOfWeek.SATURDAY) ldt = ldt.plusDays(1)
        if (repeatDay != null && hasTime && ldt.atZone(zone).toInstant().toEpochMilli() <= now.toInstant().toEpochMilli()) ldt = ldt.plusWeeks(1)
        val rule = if (until != null && repeat != null) "$repeat until $until" else repeat
        return finish(ldt.atZone(zone).toInstant().toEpochMilli(), hasTime, rule, s, claimed, fromDone)
    }

    private fun ordinal(n: Int) = "$n" + when { n % 100 in 11..13 -> "th"; n % 10 == 1 -> "st"; n % 10 == 2 -> "nd"; n % 10 == 3 -> "rd"; else -> "th" }

    private fun finish(at: Long, hasTime: Boolean, repeat: String?, s: String, claimed: List<IntRange>, fromDone: Boolean = false): Due {
        val spans = claimed.sortedBy { it.first }
        return Due(at, hasTime, repeat, s.substring(spans.first().first, spans.last().last + 1), spans, fromDone)
    }

    private fun monthDay(m: Month, day: Int, today: LocalDate): LocalDate? {
        if (day !in 1..31) return null
        for (y in today.year..today.year + 1) {
            val d = runCatching { LocalDate.of(y, m, day) }.getOrNull() ?: continue
            if (!d.isBefore(today)) return d
        }
        return null
    }

    private fun dayOfMonth(day: Int, today: LocalDate): LocalDate? {
        if (day !in 1..31) return null
        var ym = java.time.YearMonth.from(today)
        repeat(13) {
            if (day <= ym.lengthOfMonth()) { val d = ym.atDay(day); if (!d.isBefore(today)) return d }
            ym = ym.plusMonths(1)
        }
        return null
    }
}

/**
 * What a repeating task does next. A rule is `daily`, `weekdays`, `weekly`, `monthly`, `yearly`, `every 3 days|weeks|months|years`,
 * `every monday,friday`, `every last friday`, `every 2nd monday`, `every last day`, or `every 3rd` (of the month), each optionally ` until 2027-06-30`.
 */
object Repeats {
    val kinds = listOf("daily", "weekdays", "weekly", "monthly")

    private val everyN = Regex("""every (\d+) (day|week|month|year)s""")
    private val nth = Regex("""every (\d+(?:st|nd|rd|th)|last)(?: (monday|tuesday|wednesday|thursday|friday|saturday|sunday|day))?""")

    /** The weekdays of an `every monday,friday` rule; empty for any other rule. */
    fun days(rule: String?): Set<DayOfWeek> {
        val body = rule?.substringBefore(" until ")?.removePrefix("every ") ?: return emptySet()
        val names = body.split(",")
        if (names.size < 2) return emptySet()
        return names.mapNotNull { n -> DayOfWeek.entries.firstOrNull { it.name.equals(n, true) } }.toSet()
    }

    private fun inMonth(n: Int, what: String?, ym: java.time.YearMonth): LocalDate? {
        if (what == null || what == "day") return if (n < 0) ym.atEndOfMonth() else ym.atDay(minOf(n, ym.lengthOfMonth()))
        val day = DayOfWeek.valueOf(what.uppercase())
        val d = if (n < 0) ym.atEndOfMonth().with(TemporalAdjusters.previousOrSame(day)) else ym.atDay(1).with(TemporalAdjusters.nextOrSame(day)).plusWeeks(n - 1L)
        return d.takeIf { java.time.YearMonth.from(it) == ym }
    }

    /** The first day on or after [from] that a day-of-the-month [rule] names; null for any other rule. */
    fun monthly(rule: String, from: LocalDate): LocalDate? {
        val m = nth.matchEntire(rule) ?: return null
        val n = if (m.groupValues[1] == "last") -1 else m.groupValues[1].dropLast(2).toInt()
        var ym = java.time.YearMonth.from(from)
        repeat(60) {
            inMonth(n, m.groupValues[2].ifEmpty { null }, ym)?.let { if (!it.isBefore(from)) return it }
            ym = ym.plusMonths(1)
        }
        return null
    }

    /** The last day of [rule]'s series, or null when it does not end. */
    fun until(rule: String): LocalDate? = rule.substringAfter(" until ", "").takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    /** The first occurrence of [repeat] after [after] (all in epoch ms), keeping the local time of day; null for an unknown rule or a series that has ended. */
    fun next(at: Long, repeat: String, zone: ZoneId, after: Long): Long? {
        val base = java.time.Instant.ofEpochMilli(at).atZone(zone).toLocalDateTime()
        val rule = repeat.substringBefore(" until ")
        val end = until(repeat)
        fun ms(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()
        fun ok(t: LocalDateTime) = if (end != null && t.toLocalDate().isAfter(end)) null else ms(t)
        val listed = days(rule)
        val n = everyN.matchEntire(rule)
        if (rule == "weekdays" || listed.isNotEmpty()) {
            var cur = base
            repeat(4000) {
                cur = cur.plusDays(1)
                val fits = if (listed.isEmpty()) cur.dayOfWeek < DayOfWeek.SATURDAY else cur.dayOfWeek in listed
                if (fits && ms(cur) > after) return ok(cur)
            }
            return null
        }
        if (nth.matches(rule)) {
            var from = base.toLocalDate().plusDays(1)
            repeat(600) {
                val d = monthly(rule, from) ?: return null
                val t = d.atTime(base.toLocalTime())
                if (ms(t) > after) return ok(t)
                from = d.plusDays(1)
            }
            return null
        }
        val step: (Long) -> LocalDateTime = when {
            rule == "daily" -> { k -> base.plusDays(k) }
            rule == "weekly" -> { k -> base.plusWeeks(k) }
            rule == "monthly" -> { k -> base.plusMonths(k) }   // from the original day, so Jan 31 gives Feb 28 and then Mar 31
            rule == "yearly" -> { k -> base.plusYears(k) }
            n != null -> {
                val every = n.groupValues[1].toLong()
                when (n.groupValues[2]) {
                    "day" -> { k -> base.plusDays(k * every) }
                    "week" -> { k -> base.plusWeeks(k * every) }
                    "month" -> { k -> base.plusMonths(k * every) }
                    else -> { k -> base.plusYears(k * every) }
                }
            }
            else -> return null
        }
        for (k in 1L..4000L) { val t = step(k); if (ms(t) > after) return ok(t) }
        return null
    }

    /** Minutes after midnight when an all-day task alerts unless Settings says otherwise (9:00). */
    const val ALL_DAY_MINUTE = 9 * 60

    /** When to alert for a task due at [dueAt]: at the due time, or at [allDayMinute] (minutes after midnight, 9:00 by default) on the day for an all-day task. */
    fun alertAt(dueAt: Long, hasTime: Boolean, zone: ZoneId, allDayMinute: Int = ALL_DAY_MINUTE): Long =
        if (hasTime) dueAt else java.time.Instant.ofEpochMilli(dueAt).atZone(zone).toLocalDate().atTime(allDayMinute.coerceIn(0, 1439) / 60, allDayMinute.coerceIn(0, 1439) % 60).atZone(zone).toInstant().toEpochMilli()
}
