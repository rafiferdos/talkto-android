package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MeetingTests {
    private fun t(a: Long, b: Long, s: Int) = SpeakerTurn(a, b, s)
    private fun meeting(vararg said: Pair<Int, String>, names: Map<Int, String> = mapOf(0 to "Anna", 1 to "Ben")) =
        Meeting(id = 1, uid = "u", createdAt = 0, names = names, lines = said.mapIndexed { i, (s, w) -> MeetingLine(100L + i, i * 5000L, i * 5000L + 4000, s, w) })

    // ---- pieces

    @Test fun pieces_never_overlap_and_a_word_inside_another_turn_stays_there() {
        val p = MeetingTurns.pieces(listOf(t(0, 20_000, 0), t(5_000, 5_600, 1), t(8_000, 12_000, 1), t(19_000, 26_000, 1)), 30_000)
        assertEquals(listOf(0, 1, 0, 1), p.map { it.speaker })
        p.zipWithNext { a, b -> assertTrue(a.endMs <= b.startMs, "$a $b") }
        assertEquals(8_000, p[1].startMs); assertEquals(12_000, p[1].endMs)
    }

    @Test fun one_person_pausing_is_one_piece_and_a_long_turn_is_cut_at_its_quietest_place() {
        assertEquals(1, MeetingTurns.pieces(listOf(t(0, 3_000, 0), t(3_500, 6_000, 0)), 10_000).size)
        val p = MeetingTurns.pieces(listOf(t(0, 60_000, 0)), 60_000) { if (it in 14_900..15_100 || it in 30_000..30_200) 0f else 1f }
        assertTrue(p[0].endMs in 14_900..15_100, "cut in the pause: $p"); assertTrue(p.all { it.endMs - it.startMs <= MeetingTurns.MAX_MS }); assertEquals(60_000, p.last().endMs)
        p.zipWithNext { a, b -> assertEquals(a.endMs, b.startMs) }
        assertEquals(emptyList<SpeakerTurn>(), MeetingTurns.pieces(listOf(t(0, 100, 0), t(50_000, 60_000, 1)), 40_000), "scraps and turns past the end")
    }

    @Test fun many_overlapping_turns_keep_time_order_and_lose_no_long_turn() {
        val r = java.util.Random(7)
        repeat(200) {
            val turns = List(30) { val a = r.nextInt(100_000).toLong(); t(a, a + 200 + r.nextInt(9_000), r.nextInt(4)) }
            val p = MeetingTurns.pieces(turns, 100_000)
            p.zipWithNext { a, b -> assertTrue(a.endMs <= b.startMs, "$a then $b") }
            assertTrue(p.all { it.endMs > it.startMs && it.endMs <= 100_000 })
        }
    }

    // ---- reading the model's notes

    @Test fun statements_keep_real_lines_only() {
        val m = meeting(0 to "We go with the blue one.", 1 to "I will call Rafiq tomorrow.", 0 to "Who pays for it?")
        val n = MeetingNotes.Numbered(m)
        val items = MeetingNotes.readPart("""
            Here are the notes:
            DECISION: The blue one is chosen [1]
            - **ACTION**: Ben | call Rafiq | tomorrow [2, 99]
            ACTION: Anna | - | - [1]
            QUESTION: Who pays? [3]
            KEY: Something nobody said [44]
            KEY: No line at all
        """.trimIndent(), 0..2, n)
        assertEquals(listOf(LineKind.Decision, LineKind.Action, LineKind.Question), items.map { it.kind })
        assertEquals(SummaryItem(LineKind.Action, "call Rafiq", listOf(101L), "Ben", "tomorrow"), items[1])
        assertEquals("The blue one is chosen", items[0].text)
        assertEquals(emptyList<SummaryItem>(), MeetingNotes.readPart("KEY: from the other part [3]", 0..1, n), "a line the model was not shown")
        assertEquals(listOf(100L, 101L, 102L), MeetingNotes.readPart("KEY: all [1-3]", 0..2, n)[0].lines)
        assertEquals("Ben", MeetingNotes.readPart("ACTION: Ben will call Rafiq [2]", 0..2, n, listOf("Anna", "Ben"))[0].who)
    }

    @Test fun a_doubted_action_is_kept_as_possible() {
        fun a(t: String) = SummaryItem(LineKind.Action, t, listOf(1), "Ben")
        val items = listOf(a("sit down"), SummaryItem(LineKind.Key, "k", listOf(2)), a("send it"))
        assertEquals("1. Ben | sit down | -\n2. Ben | send it | -", MeetingNotes.asChecklist(items.filter { it.kind == LineKind.Action }))
        assertEquals(listOf(true, false, false), MeetingNotes.readCheck("2", items).map { it.maybe }); assertEquals(listOf(true, false, true), MeetingNotes.readCheck("NONE", items).map { it.maybe })
        assertEquals(items, MeetingNotes.readCheck("I am not sure", items))
        val s = MeetingSummary(items = MeetingNotes.readCheck("2", items)); assertEquals(listOf("send it"), s.of(LineKind.Action).map { it.text }); assertEquals(listOf("sit down"), s.possible.map { it.text })
    }

    @Test fun the_same_statement_from_two_parts_is_one_with_both_lines() {
        val a = SummaryItem(LineKind.Decision, "The selling price is twenty five Euros", listOf(1)); val b = a.copy(text = "Selling price is twenty five Euros.", lines = listOf(9))
        assertEquals(listOf(a.copy(lines = listOf(1, 9))), MeetingNotes.merge(listOf(listOf(a), listOf(b))))
        assertEquals(2, MeetingNotes.merge(listOf(listOf(a, b.copy(kind = LineKind.Key)))).size)
    }

    @Test fun the_overview_is_cut_into_sentences_with_their_lines() {
        val n = MeetingNotes.Numbered(meeting(0 to "a b c", 1 to "d e f", 0 to "g h i"))
        val (title, body) = MeetingNotes.readMerge("TITLE: \"The blue one\"\nOVERVIEW: The price is 12.50 Euro [1, 2]. Dr. Khan agreed. [3] দাম ঠিক হয়েছে [2]। Nobody objected.", n)
        assertEquals("The blue one", title)
        assertEquals(listOf("The price is 12.50 Euro.", "Dr. Khan agreed.", "দাম ঠিক হয়েছে।", "Nobody objected."), body.map { it.text })
        assertEquals(listOf(listOf(100L, 101L), listOf(102L), listOf(101L), emptyList()), body.map { it.lines })
        assertEquals("" to emptyList<SummarySentence>(), MeetingNotes.readMerge("I cannot do that", n))
        val items = listOf(SummaryItem(LineKind.Decision, "Launch the blue version in January", listOf(n.idOf(2)!!)), SummaryItem(LineKind.Key, "Lunch was late", listOf(n.idOf(1)!!)))
        val (_, found) = MeetingNotes.readMerge("TITLE: T\nOVERVIEW: The group will launch the blue version. The weather was nice.", n, items)
        assertEquals(listOf(listOf(n.idOf(2)!!), emptyList()), found.map { it.lines }, "the statement it repeats is its source; nothing is made up")
    }

    @Test fun a_long_meeting_is_read_in_parts_that_share_two_lines() {
        val m = meeting(*Array(300) { it % 2 to "word ".repeat(20).trim() })
        val n = MeetingNotes.Numbered(m)
        assertTrue(n.parts.size in 6..8, "${n.parts}")
        n.parts.zipWithNext { a, b -> assertEquals(a.last - 1, b.first) }
        assertEquals(299, n.parts.last().last); assertEquals(0, n.parts.first().first)
        assertTrue(n.parts.all { p -> MeetingNotes.weight(n.text(p)) <= MeetingNotes.PART + 300 })
        assertEquals(1, MeetingNotes.Numbered(meeting(0 to "x ".repeat(5000))).parts.size, "one huge line is still read")
        assertEquals(emptyList<IntRange>(), MeetingNotes.Numbered(meeting()).parts)
    }

    @Test fun the_end_of_a_long_meeting_is_in_its_summary_like_the_start() {
        val lines = (1..1200).map { MeetingLine(it.toLong(), it * 3000L, it * 3000L + 2500, it % 3, "word$it " + "talk ".repeat(8)) }
        val n = MeetingNotes.Numbered(Meeting(uid = "u", createdAt = 0, lines = lines))
        val kinds = listOf(LineKind.Key, LineKind.Question, LineKind.Action, LineKind.Decision)
        val said = n.parts.mapIndexed { p, r -> (0 until 20).map { i -> SummaryItem(kinds[i % 4], "${'a' + p}${'a' + i}one ${'a' + p}${'a' + i}two", listOf(n.idOf(r.first + i + 1)!!)) } }
        val all = MeetingNotes.merge(said)
        assertEquals(maxOf(40, n.parts.size * 6), all.size)
        for (p in n.parts.indices) {
            val here = all.filter { it in said[p] }
            assertTrue(here.size >= 5, "part $p has ${here.size}"); assertEquals(5, here.count { it.kind == LineKind.Decision }, "decisions go first")
        }
        assertEquals(all.sortedBy { it.lines.first() }, all, "in the order they were said")
        val notes = MeetingNotes.asNotes(all, n).lines()
        assertEquals(40, notes.size); assertTrue(notes.any { it.contains(": ${'a' + n.parts.lastIndex}") })
    }

    @Test fun a_question_about_a_long_meeting_gets_the_lines_that_fit_it() {
        val m = meeting(*Array(400) { it % 2 to if (it == 250) "The warehouse in Khulna opens in March" else "we talked about the usual things and numbers here today again" })
        val n = MeetingNotes.Numbered(m)
        val picked = MeetingNotes.linesFor("When does the Khulna warehouse open?", n)
        assertTrue(250 in picked && 249 in picked && 251 in picked); assertTrue(picked.size < 400)
        assertEquals(listOf(0, 1), MeetingNotes.linesFor("anything", MeetingNotes.Numbered(meeting(0 to "a", 1 to "b"))))
    }

    @Test fun a_line_has_the_most_important_colour_and_the_user_decides_last() {
        val s = MeetingSummary(items = listOf(SummaryItem(LineKind.Key, "x", listOf(1, 2, 3)), SummaryItem(LineKind.Decision, "y", listOf(2))))
        val lines = listOf(MeetingLine(1, 0, 1, 0, "a"), MeetingLine(2, 1, 2, 0, "b"), MeetingLine(3, 2, 3, 0, "c", mark = "none"), MeetingLine(4, 3, 4, 0, "d", mark = "Question"))
        assertEquals(mapOf(1L to LineKind.Key, 2L to LineKind.Decision, 4L to LineKind.Question), LineColours.of(lines, s))
    }

    @Test fun a_summary_survives_storage_and_damage() {
        val s = MeetingSummary(listOf(SummarySentence("a", listOf(1))), listOf(SummaryItem(LineKind.Action, "call", listOf(2), "Ben", "tomorrow")), "T", "m", "en")
        assertEquals(s, MeetingSummary.decode(s.encode())); assertNull(MeetingSummary.decode("{broken")); assertNull(MeetingSummary.decode(null))
    }

    @Test fun markdown_has_the_summary_first() {
        val m = meeting(0 to "We go.", 1 to "Fine.").copy(summary = MeetingSummary(listOf(SummarySentence("They go.")), listOf(SummaryItem(LineKind.Action, "call Rafiq", listOf(101), "Ben", "tomorrow"))), notes = "mine")
        val md = MeetingNotes.markdown(m, "Trip", "1 Jan", LineKind.entries.associateWith { it.name }, "Summary", "Transcript", "My notes")
        assertTrue(md.startsWith("# Trip\n\n1 Jan\n\n## Summary\n\nThey go.\n\n## Action\n\n- [ ] **Ben**: call Rafiq (tomorrow)\n\n## My notes\n\nmine\n\n## Transcript\n\n**Anna** 0:00"), md)
        assertEquals("1:02:03", MeetingNotes.clock(3_723_000)); assertEquals("0:05", MeetingNotes.clock(5_999))
    }

    // ---- when to work

    private val free = MeetingGate.Phone(freeMb = 4000, totalMb = 11_000, charging = false, batteryPct = 80, hot = false, recording = false, inCall = false)

    @Test fun heavy_work_waits_for_room_and_says_why() {
        fun wait(p: MeetingGate.Phone, need: Int = 2500, charge: Boolean = false, urgent: Boolean = false) = MeetingGate.waitFor(p, need, 1000, charge, urgent)
        assertNull(wait(free))
        assertEquals(MeetingWait.Memory, wait(free.copy(freeMb = 3400)))
        assertNull(wait(free.copy(freeMb = 3400), urgent = true)); assertEquals(MeetingWait.Memory, wait(free.copy(freeMb = 2600), urgent = true))
        assertEquals(MeetingWait.Call, wait(free.copy(inCall = true))); assertEquals(MeetingWait.Recording, wait(free.copy(recording = true), urgent = true))
        assertEquals(MeetingWait.Hot, wait(free.copy(hot = true))); assertEquals(MeetingWait.Battery, wait(free.copy(batteryPct = 12)))
        assertNull(wait(free.copy(batteryPct = 12, charging = true))); assertEquals(MeetingWait.Charger, wait(free, charge = true))
        assertEquals(MeetingWait.TooBig, wait(free, need = 5000), "it would wait for ever")
    }

    // ---- noticing a meeting

    @Test fun a_model_that_fits_can_run_on_a_phone_at_rest() {
        val (k50i, atRest) = 7_850 to 2_750   // measured: 2.7 to 3.1 GB available
        val keep = MeetingGate.defaultKeepMb(k50i)
        assertTrue(MeetingGate.fits(2_200, keep, k50i)); assertNull(MeetingGate.waitFor(free.copy(freeMb = atRest, totalMb = k50i), 2_200, keep), "the quick model starts on its own")
        assertEquals(MeetingWait.TooBig, MeetingGate.waitFor(free.copy(freeMb = atRest, totalMb = k50i), 2_200, 1024), "it says so instead of waiting for ever")
        assertTrue(!MeetingGate.fits(4_000, keep, k50i)); assertTrue(MeetingGate.fits(4_000, MeetingGate.defaultKeepMb(15_500), 15_500))
    }

    @Test fun a_call_is_noticed_once_and_its_end_too() {
        val d = MeetingDetector { false }; val app = MeetingDetector.Mode.AppCall; val normal = MeetingDetector.Mode.Normal
        assertNull(d.update(0, app, true)); assertNull(d.update(3_000, app, true)); assertEquals(MeetingDetector.Event.Found, d.update(4_000, app, true))
        assertNull(d.update(60_000, app, true)); assertNull(d.update(61_000, normal, false)); assertNull(d.update(62_000, app, true), "a change of speaker is not the end")
        assertNull(d.update(70_000, normal, false)); assertEquals(MeetingDetector.Event.Over, d.update(74_000, normal, false)); assertNull(d.update(80_000, normal, false))
        assertNull(d.update(90_000, app, true)); assertNull(d.update(91_000, normal, false)); assertNull(d.update(96_000, normal, false), "a missed call of a second says nothing")
    }

    @Test fun phone_calls_count_only_when_asked_for_and_ringing_never() {
        var on = false; val d = MeetingDetector { on }; val phone = MeetingDetector.Mode.PhoneCall
        for (s in 0..20_000L step 1000) assertNull(d.update(s, phone, false))
        for (s in 20_000..40_000L step 1000) assertNull(d.update(s, MeetingDetector.Mode.Ringing, false))
        on = true; assertNull(d.update(50_000, phone, false)); assertEquals(MeetingDetector.Event.Found, d.update(54_000, phone, false))
    }

    @Test fun a_calendar_entry_with_people_or_a_link_is_a_meeting_while_it_starts() {
        val e = CalendarMeeting(1, "Sync", 1_000_000, 4_600_000, false, 0, "")
        assertTrue(!e.isMeeting() && e.copy(others = 2).isMeeting() && e.copy(text = "Join https://meet.google.com/abc").isMeeting() && !e.copy(others = 2, allDay = true).isMeeting())
        assertTrue(e.isStarting(950_000) && e.isStarting(1_500_000) && !e.isStarting(900_000) && !e.isStarting(1_700_000))
    }

    @Test fun a_backup_can_only_name_a_meetings_own_recording() {
        fun back(uid: String, path: String?) = Interchange.decode(Interchange.encode(Interchange.Snapshot(emptyList(), emptyList(), emptyList(), meetings = listOf(Meeting(uid = uid, createdAt = 1, audioPath = path))), java.time.Instant.EPOCH, "t")).meetings.single().audioPath
        for (ok in listOf("meetings/a-1.wav", "meetings/a-1.m4a")) assertEquals(ok, back("a-1", ok))
        for (bad in listOf("audio/notes/x.wav", "meetings/b.wav", "meetings/a-1.txt", "images/a-1.wav", "../a-1.wav", null)) assertNull(back("a-1", bad), "$bad")
        assertNull(back("../audio/x", "meetings/../audio/x.wav")); assertNull(back("sub/x", "meetings/sub/x.wav"))
    }
}
