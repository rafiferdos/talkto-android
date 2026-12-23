package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.stream.Stream

class WhenParserTest {
    companion object {
        val zone: ZoneId = ZoneId.of("Asia/Dhaka")
        /** Wednesday, 16 December 2026, 10:00 in Dhaka. */
        val now: ZonedDateTime = ZonedDateTime.of(2026, 12, 16, 10, 0, 0, 0, zone)

        private fun c(text: String, want: String, repeat: String? = null) = Arguments.of(text, want, repeat)

        /** [want] is a date (all-day) or a date and time; "-" for no answer. */
        @JvmStatic fun cases(): Stream<Arguments> = Stream.of(
            // English: days
            c("today", "2026-12-16"), c("tomorrow", "2026-12-17"), c("day after tomorrow", "2026-12-18"),
            c("tonight", "2026-12-16T21:00"), c("this evening", "2026-12-16T18:00"), c("this morning", "2026-12-16T09:00"),
            c("tomorrow morning", "2026-12-17T09:00"), c("tomorrow afternoon", "2026-12-17T14:00"), c("tomorrow night", "2026-12-17T21:00"),
            c("morning", "2026-12-17T09:00"), c("afternoon", "2026-12-16T14:00"),
            c("Tomorrow at 5 PM", "2026-12-17T17:00"),
            // English: clock
            c("tomorrow at 5", "2026-12-17T17:00"), c("tomorrow at 9", "2026-12-17T09:00"), c("tomorrow at 12", "2026-12-17T12:00"),
            c("tomorrow at 5:30 pm", "2026-12-17T17:30"), c("tomorrow at 6 pm", "2026-12-17T18:00"), c("today at 5 pm", "2026-12-16T17:00"),
            c("at 5", "2026-12-16T17:00"), c("at 11", "2026-12-16T11:00"), c("at 5 pm", "2026-12-16T17:00"), c("at 9 am", "2026-12-17T09:00"),
            c("at 5:30 pm", "2026-12-16T17:30"), c("at 17:30", "2026-12-16T17:30"), c("at noon", "2026-12-16T12:00"), c("at midnight", "2026-12-17T00:00"),
            c("at 5 in the morning", "2026-12-17T05:00"), c("tonight at 11", "2026-12-16T23:00"), c("tomorrow evening at 7", "2026-12-17T19:00"),
            // English: engines write the clock in other ways (P1)
            c("at 17.00", "2026-12-16T17:00"), c("17.30", "2026-12-16T17:30"), c("at 9.30", "2026-12-16T21:30"), c("5 p.m.", "2026-12-16T17:00"), c("by 9 a.m.", "2026-12-17T09:00"),
            c("half past five", "2026-12-16T17:30"), c("at half past five", "2026-12-16T17:30"), c("quarter past three", "2026-12-16T15:15"), c("quarter to six", "2026-12-16T17:45"),
            c("tomorrow at half past nine", "2026-12-17T09:30"), c("to morrow at five PM", "2026-12-17T17:00"), c("tomorrow at five p m", "2026-12-17T17:00"), c("at five tomorrow", "2026-12-17T17:00"), c("tomorrow at nine.", "2026-12-17T09:00"),
            c("tomorrow at ten o'clock", "2026-12-17T10:00"), c("at one point", "-"), c("around ten people", "-"), c("by two friends", "-"), c("day after to morrow", "2026-12-18"), c("2.5 kg", "-"), c("5.30", "-"),
            // English: in a while
            c("in 20 minutes", "2026-12-16T10:20"), c("in 2 hours", "2026-12-16T12:00"), c("in an hour", "2026-12-16T11:00"),
            c("in half an hour", "2026-12-16T10:30"), c("in 3 days", "2026-12-19"), c("in 2 weeks", "2026-12-30"),
            // English: weekdays and dates
            c("this Friday", "2026-12-18"), c("on Friday", "2026-12-18"), c("next Monday", "2026-12-21"), c("next Friday", "2026-12-25"),
            c("on Wednesday", "2026-12-23"), c("this Wednesday", "2026-12-16"), c("friday at 3 pm", "2026-12-18T15:00"),
            c("on the 21st", "2026-12-21"), c("on the 10th", "2027-01-10"), c("on the 31st", "2026-12-31"),
            c("Dec 24", "2026-12-24"), c("December 24th", "2026-12-24"), c("24 dec", "2026-12-24"), c("Jan 5", "2027-01-05"),
            // English: repeats
            c("every day", "2026-12-16", "daily"), c("daily", "2026-12-16", "daily"), c("every day at 8 am", "2026-12-17T08:00", "daily"),
            c("every weekday", "2026-12-16", "weekdays"), c("every Monday", "2026-12-21", "weekly"), c("every Monday at 9 am", "2026-12-21T09:00", "weekly"),
            c("every week", "2026-12-16", "weekly"), c("every month", "2026-12-16", "monthly"), c("every friday evening", "2026-12-18T18:00", "weekly"),
            // Bangla
            c("আজ", "2026-12-16"), c("আজকে", "2026-12-16"), c("কাল", "2026-12-17"), c("আগামীকাল", "2026-12-17"), c("পরশু", "2026-12-18"),
            c("কাল সকাল", "2026-12-17T09:00"), c("কাল সকাল ১০টায়", "2026-12-17T10:00"), c("আজ বিকেল ৫টায়", "2026-12-16T17:00"),
            c("আজ রাত ৯টায়", "2026-12-16T21:00"), c("কাল দুপুর ২টায়", "2026-12-17T14:00"), c("কাল সন্ধ্যা ৭টায়", "2026-12-17T19:00"),
            c("সোমবার", "2026-12-21"), c("আগামী শুক্রবার", "2026-12-18"), c("রবিবার সকাল ৮টায়", "2026-12-20T08:00"),
            c("প্রতিদিন", "2026-12-16", "daily"), c("প্রতি সপ্তাহে", "2026-12-16", "weekly"), c("প্রতি সোমবার", "2026-12-21", "weekly"),
            c("প্রতিদিন সকাল ৭টায়", "2026-12-17T07:00", "daily"), c("সাড়ে ৫টায়", "2026-12-16T17:30"), c("কাল দুপুর পৌনে ১টায়", "2026-12-17T12:45"), c("আজ পৌনে ৫টায়", "2026-12-16T16:45"), c("রাত ১২টায়", "2026-12-17T00:00"),
            c("২১ তারিখে", "2026-12-21"), c("৩০ মিনিট পরে", "2026-12-16T10:30"), c("২ ঘণ্টা পরে", "2026-12-16T12:00"),
            c("কাল বাজার করব", "2026-12-17"),
            // Romanised Bangla
            c("kal", "2026-12-17"), c("porshu", "2026-12-18"), c("kal shokal", "2026-12-17T09:00"), c("kal bikel 4 tay", "2026-12-17T16:00"),
            c("aj raat 9 tay", "2026-12-16T21:00"), c("bikel", "2026-12-16T16:00"), c("kal ami bazare jabo", "2026-12-17"),
            // Nothing about time, or too ambiguous to say
            c("buy milk", "-"), c("I have 5 apples", "-"), c("kal ami bazar korlam", "-"), c("কাল আমি বাজারে গেলাম", "-"), c("পরশু ছুটি ছিল", "-"),
        )
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    fun reads(text: String, want: String, repeat: String?) {
        val got = WhenParser.parse(text, now)
        if (want == "-") { assertNull(got, "no answer for \"$text\""); return }
        assertNotNull(got, "\"$text\" should give an answer")
        val expect = if ('T' in want) LocalDateTime.parse(want) else LocalDate.parse(want).atStartOfDay()
        assertEquals(expect, java.time.Instant.ofEpochMilli(got!!.at).atZone(zone).toLocalDateTime(), text)
        assertEquals('T' in want, got.hasTime, "hasTime of \"$text\"")
        assertEquals(repeat, got.repeat, "repeat of \"$text\"")
    }

    @Test fun `the table has at least 60 cases`() { assertTrue(cases().count() >= 60) }

    @Test fun `the phrase and spans point at the words that were read`() {
        val d = WhenParser.parse("call mom tomorrow at 6 pm please", now)!!
        assertEquals("tomorrow at 6 pm", d.phrase)
        assertEquals(listOf("at 6 pm", "tomorrow"), d.spans.map { "call mom tomorrow at 6 pm please".substring(it.first, it.last + 1) }.sorted())
    }

    @Test fun `য় typed as one letter or as য and a nukta reads the same`() {
        val one = "কাল সন্ধ্যা ৭টায়"
        val two = "কাল সন্ধ্যা ৭টায়"
        val a = WhenParser.parse(one, now); val b = WhenParser.parse(two, now)
        assertNotNull(a); assertEquals(a!!.at, b!!.at)
        assertEquals(LocalDateTime.of(2026, 12, 17, 19, 0), java.time.Instant.ofEpochMilli(a.at).atZone(zone).toLocalDateTime())
        // the same with the evening word carrying the য় suffix
        assertEquals(a.at, WhenParser.parse("কাল সন্ধ্যায় ৭টায়", now)!!.at)
    }

    @Test fun `Bangla digits and ASCII digits are the same`() {
        assertEquals(WhenParser.parse("at 5:30 pm", now)!!.at, WhenParser.parse("at ৫:৩০ pm", now)!!.at)
    }

    @Test fun `a date alone is all-day`() {
        val d = WhenParser.parse("on Friday", now)!!
        assertEquals(false, d.hasTime)
    }

    @Test fun `at 5 late in the evening rolls to tomorrow`() {
        val late = ZonedDateTime.of(2026, 12, 16, 20, 0, 0, 0, zone)
        assertEquals(LocalDateTime.of(2026, 12, 17, 5, 0), java.time.Instant.ofEpochMilli(WhenParser.parse("at 5", late)!!.at).atZone(zone).toLocalDateTime())
    }

    @Test fun `the 1st of next month and the end of a short month`() {
        val feb = ZonedDateTime.of(2027, 2, 10, 9, 0, 0, 0, zone)
        assertEquals(LocalDate.of(2027, 3, 31), java.time.Instant.ofEpochMilli(WhenParser.parse("on the 31st", feb)!!.at).atZone(zone).toLocalDate())
    }

    @Test fun `repeats step on from the original day`() {
        val jan31 = ZonedDateTime.of(2027, 1, 31, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
        val feb = Repeats.next(jan31, "monthly", zone, jan31)!!
        assertEquals(LocalDate.of(2027, 2, 28), java.time.Instant.ofEpochMilli(feb).atZone(zone).toLocalDate())
        val mar = Repeats.next(jan31, "monthly", zone, feb)!!
        assertEquals(LocalDate.of(2027, 3, 31), java.time.Instant.ofEpochMilli(mar).atZone(zone).toLocalDate())
        val fri = ZonedDateTime.of(2026, 12, 18, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(LocalDate.of(2026, 12, 21), java.time.Instant.ofEpochMilli(Repeats.next(fri, "weekdays", zone, fri)!!).atZone(zone).toLocalDate())
        assertEquals(LocalDate.of(2026, 12, 25), java.time.Instant.ofEpochMilli(Repeats.next(fri, "weekly", zone, fri)!!).atZone(zone).toLocalDate())
        assertEquals(LocalDate.of(2026, 12, 19), java.time.Instant.ofEpochMilli(Repeats.next(fri, "daily", zone, fri)!!).atZone(zone).toLocalDate())
        // a long-missed task jumps to the first one still ahead, not to the next day after its old date
        assertEquals(LocalDate.of(2026, 12, 20), java.time.Instant.ofEpochMilli(Repeats.next(fri, "daily", zone, fri + 36 * 3_600_000L)!!).atZone(zone).toLocalDate())
        assertNull(Repeats.next(fri, "fortnightly", zone, fri))
    }

    @Test fun `an all-day task alerts at nine`() {
        val day = LocalDate.of(2026, 12, 17).atStartOfDay(zone).toInstant().toEpochMilli()
        assertEquals(LocalDateTime.of(2026, 12, 17, 9, 0), java.time.Instant.ofEpochMilli(Repeats.alertAt(day, false, zone)).atZone(zone).toLocalDateTime())
        assertEquals(day, Repeats.alertAt(day, true, zone))
    }
}

class AllDayAlertTest {
    private val zone = java.time.ZoneId.of("Asia/Dhaka")
    private val day = java.time.LocalDate.of(2026, 12, 17).atStartOfDay(zone).toInstant().toEpochMilli()
    private fun at(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(zone).toLocalTime()

    @org.junit.jupiter.api.Test fun an_all_day_alert_uses_the_minute_it_is_given_and_nine_by_default() {
        org.junit.jupiter.api.Assertions.assertEquals(java.time.LocalTime.of(9, 0), at(Repeats.alertAt(day, false, zone)))
        org.junit.jupiter.api.Assertions.assertEquals(java.time.LocalTime.of(8, 30), at(Repeats.alertAt(day, false, zone, 8 * 60 + 30)))
        org.junit.jupiter.api.Assertions.assertEquals(java.time.LocalTime.of(23, 59), at(Repeats.alertAt(day, false, zone, 5000)))   // out of range is clamped
        org.junit.jupiter.api.Assertions.assertEquals(day + 3_600_000, Repeats.alertAt(day + 3_600_000, true, zone, 8 * 60 + 30))   // a task with a time ignores it
    }
}
