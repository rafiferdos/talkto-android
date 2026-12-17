package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.ZonedDateTime

private fun TaskBoard.titled(t: String) = tasks.first { it.title == t }

class QuickAddTest {
    private val names = Names(projects = listOf("Inbox", "Work", "Home"), sections = listOf("Doing", "Kitchen"), labels = listOf("travel"))

    @Test fun typed_marks_are_read_and_taken_out_of_the_title() {
        val m = TaskSyntax.read("book flights #Work /Doing @travel p1 {friday} for 45 min", P2.now, names)
        assertEquals("Work", m.project); assertEquals("Doing", m.section); assertEquals(listOf("travel"), m.labels)
        assertEquals(3, m.priority); assertEquals(P2.ms(12, 18, 9), m.deadlineAt?.let { P2.ms(12, 18, 9) }); assertEquals(45, m.durationMin)
        assertEquals("book flights", m.strip("book flights #Work /Doing @travel p1 {friday} for 45 min"))
    }

    @Test fun a_known_section_needs_no_preposition_after_a_project() {
        val m = TaskSyntax.read("add fix the tap to project Home section Kitchen", P2.now, names)
        assertEquals("Home", m.project); assertEquals("Kitchen", m.section)
        assertEquals("add fix the tap", m.strip("add fix the tap to project Home section Kitchen"))
    }

    @Test fun nothing_typed_reads_nothing() {
        val m = TaskSyntax.read("", P2.now, names)
        assertTrue(!m.any && m.remindBefore.isEmpty() && m.durationMin == null)
    }
}

class RecurrenceTest {
    private fun next(say: String, from: Long): String? {
        val rule = WhenParser.parse(say, P2.now)!!.repeat!!
        return Repeats.next(from, rule, P2.zone, from)?.let { Instant.ofEpochMilli(it).atZone(P2.zone).toLocalDate().toString() }
    }

    @Test fun rules_move_to_the_next_day() {
        val wed = P2.ms(12, 16, 9)
        assertEquals("2026-12-19", next("every 3 days", wed))
        assertEquals("2026-12-30", next("every 2 weeks", wed))
        assertEquals("2027-02-16", next("every 2 months", wed))
        assertEquals("2026-12-17", next("every weekday", wed))
        assertEquals("2026-12-18", next("every monday and friday", wed))
        assertEquals("2026-12-25", next("every last friday", wed))
        assertEquals("2027-01-03", next("every 3rd of the month", wed))
    }

    @Test fun a_series_ends_at_its_until_day_and_every_bang_counts_from_completion() {
        val due = WhenParser.parse("every day until 17 december", P2.now)!!
        assertNull(Repeats.next(P2.ms(12, 17, 9), due.repeat!!, P2.zone, P2.ms(12, 17, 9)))
        assertTrue(WhenParser.parse("every! 3 days", P2.now)!!.fromDone)
    }

    @Test fun deadlines_and_durations() {
        val o = P2.run("call mom takes 30 minutes", P2.run("set the deadline of call mom to friday").board)
        assertEquals(30, o.board.titled("Call mom").durationMin)
        assertNotNull(o.board.titled("Call mom").deadlineAt)
    }

    @Test fun reminders_before_the_due_time() {
        val t = P2.run("remind me 30 minutes before call mom").board.titled("Call mom")
        assertEquals(listOf(Reminder(offsetMin = 30)), t.reminders)
        assertTrue(P2.ms(12, 16, 17, 30) in t.alerts(P2.zone, Repeats.ALL_DAY_MINUTE))
    }
}

class FilterTest {
    private fun titles(q: String) = P2.board.tasks.filter { !it.done && TaskFilter.matches(q, it, P2.board, P2.now) }.map { it.title }

    @Test fun queries() {
        assertEquals(listOf("Call mom", "Water the plants"), titles("today"))
        assertEquals(listOf("Send report"), titles("overdue"))
        assertEquals(listOf("Send report"), titles("#Work & /Todo"))
        assertEquals(listOf("Call mom", "Water the plants", "Send report"), titles("today | overdue"))
        assertEquals(listOf("Send report"), titles("!today"))
        assertEquals(listOf("Send report"), titles("(today | overdue) & #Work"))
        assertEquals(listOf("Send report"), titles("search: report"))
        assertEquals(emptyList<String>(), titles("p1"))
    }
}

class KarmaTest {
    private fun done(day: Int, n: Int) = List(n) { Activity(0, "completed", 1, "t", P2.ms(12, day, 8), 0, 1) }

    @Test fun points_goals_and_streaks() {
        // 12 and 13 December 2026 are a weekend: days off do not break the streak
        val log = done(10, 2) + done(11, 2) + done(14, 2) + done(15, 2)
        val r = Karma.report(log, KarmaSettings(dailyGoal = 2, weeklyGoal = 4), P2.now)
        assertEquals(40, r.points); assertEquals(4, r.dailyStreak); assertEquals(0, r.today); assertEquals(4, r.week); assertEquals(2, r.weeklyStreak)
        val broken = Karma.report(done(10, 2), KarmaSettings(dailyGoal = 2), P2.now)
        assertEquals(0, broken.dailyStreak)
        assertEquals(1, Karma.report(done(10, 2), KarmaSettings(dailyGoal = 2, vacation = true), P2.now).dailyStreak)
    }
}

class TaskEngineTest {
    @Test fun priorities_and_labels() {
        val o = P2.run("label call mom as family", P2.run("make call mom priority 1").board)
        val t = o.board.titled("Call mom")
        assertEquals(3, t.priority); assertEquals(listOf("family"), t.labels); assertEquals("family", o.board.labels.single().name)
    }

    @Test fun moving_and_sections() {
        assertEquals(2L, P2.run("move send report to section Doing").board.titled("Send report").sectionId)
        assertEquals(2L, P2.run("move call mom to project Work").board.titled("Call mom").projectId)
        // a drag past a heading moves into that section
        val dragged = TaskEngine.move(P2.board, 3, 1)
        assertEquals(2L, dragged.titled("Send report").sectionId)
        assertEquals(1L, TaskEngine.move(dragged, 3, -1).titled("Send report").sectionId)
    }

    @Test fun duplicate_and_undo() {
        val o = P2.run("duplicate call mom")
        assertEquals(2, o.board.tasks.count { it.title == "Call mom" })
        assertTrue(P2.run("undo").undo)
    }

    @Test fun completing_counts() {
        val o = P2.run("mark call mom as done")
        assertTrue(o.board.titled("Call mom").done)
        assertEquals("completed", o.board.activity.single().kind)
        // a repeating task moves on and stays open
        val daily = P2.run("make water the plants repeat every day").board
        val moved = P2.run("mark water the plants as done", daily).board.titled("Water the plants")
        assertTrue(!moved.done && moved.dueAt!! > P2.ms(12, 16))
    }

    @Test fun templates() {
        val saved = P2.run("save Work project as a template").board
        val used = P2.run("create a project called Sprint from the Work template", saved).board
        val sprint = used.projectNamed("Sprint")!!
        assertEquals(listOf("Todo", "Doing"), used.sections.filter { it.projectId == sprint.id }.sortedBy { it.sort }.map { it.name })
        assertEquals(listOf("Send report"), used.tasks.filter { it.projectId == sprint.id }.map { it.title })
    }
}

class VoiceGrammarTest {
    @Test fun the_new_frames_read_as_edits() {
        assertEquals("Ask about the visit", P2.run("add a note to call mom: ask about the visit").board.titled("Call mom").detail)
    }

    @Test fun projects_sections_and_labels() {
        val garden = P2.run("create a project called Garden under Work").board
        assertEquals(2L, garden.projectNamed("Garden")!!.parentId)
        assertTrue(P2.run("archive project Work").board.projectNamed("Work")!!.archived)
        assertEquals("blue", P2.run("colour project Work blue").board.projectNamed("Work")!!.color)
        assertTrue(P2.run("favourite project Work").board.projectNamed("Work")!!.favorite)
        assertEquals("errands", P2.run("create a label called errands").board.labels.single().name)
        val saved = P2.run("create a filter called urgent for p1 & today").board
        assertEquals("p1 & today", saved.prefs.filters.single().query)
        assertEquals("filter:p1 & today", P2.run("show filter urgent", saved).view?.key)
        assertTrue(P2.run("delete filter urgent", saved).board.prefs.filters.isEmpty())
    }

    @Test fun navigation() {
        assertEquals("upcoming", P2.run("show upcoming").view?.key)
        assertEquals("project:1", P2.run("show inbox").view?.key)
        assertTrue(P2.run("what's due today").answer!!.startsWith("2 due today"))
        assertEquals("priority", P2.run("sort by priority").board.prefs.sort[TaskEngine.CURRENT])
        // "show the flat to the buyer" is a thing to do, not a page
        assertEquals(1, P2.run("show the flat to the buyer").added.size)
    }

    @Test fun bangla() {
        assertEquals("today", P2.run("আজকের কাজ দেখাও").view?.key)
        assertTrue(P2.run("আনডু করো").undo)
        assertTrue(P2.run("আজ কী কাজ আছে").answer!!.contains("due today"))
        assertNotNull(P2.run("নতুন প্রজেক্ট বাগান বানাও").board.projects.firstOrNull { it.name == "বাগান" })
    }
}
