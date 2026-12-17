package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.time.Instant

/** 0.8 P2: docs/todoist-parity.md is checked, not trusted. */
class TodoistParityTest {
    private data class Row(val id: String, val status: String, val say: String, val effect: String, val test: String)

    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "docs/todoist-parity.md").exists() }

    private val rows = File(root, "docs/todoist-parity.md").readLines().filter { it.startsWith("| ") && !it.startsWith("| id ") }.map { line ->
        // a filter query may hold "&" but never "|"
        val c = line.split("|").map { it.trim() }
        Row(c[1], c[3], c[4], c[5], c[6])
    }

    @Test fun every_done_row_does_what_it_says() {
        val failed = mutableListOf<String>()
        for (row in rows.filter { it.status == "done" }) {
            val o = P2.run(row.say)
            for (effect in row.effect.split(";").map { it.trim() }) if (!holds(effect, o)) failed += "${row.id}: \"${row.say}\" -> $effect (changed=${o.changed} added=${o.added} view=${o.view?.key} answer=${o.answer} pending=${o.pending?.phrase})"
        }
        assertEquals("", failed.joinToString("\n"))
    }

    @Test fun every_row_names_a_test_that_exists() {
        val sources = root.walk().onEnter { it.name !in setOf("build", ".git", ".gradle") }.filter { (it.name.endsWith("Test.kt") || it.name.endsWith("Tests.kt")) }.flatMap { f -> val text = f.readText(); Regex("""class (\w+Test)\b""").findAll(text).map { it.groupValues[1] to text }.toList() }.toMap()
        for (row in rows.filter { it.status == "done" }) {
            val cls = row.test.substringBefore('.')
            val source = sources[cls]
            assertTrue(source != null, "${row.id}: no test class $cls")
            assertTrue('.' in row.test, "${row.id}: ${row.test} names no method")
            assertTrue(source!!.contains("fun ${row.test.substringAfter('.')}("), "${row.id}: no test ${row.test}")
        }
    }

    @Test fun the_out_of_scope_rows_are_exactly_the_agreed_ones() {
        val out = rows.filter { it.status != "done" }
        assertTrue(out.all { it.status.startsWith("out of scope: ") })
        assertEquals(setOf("sharing", "sync", "integrations", "email-to-task", "location-reminders", "workspaces"), out.map { it.id }.toSet())
    }

    private fun holds(effect: String, o: TaskOutcome): Boolean {
        val b = o.board
        fun task(title: String) = b.tasks.firstOrNull { it.title.equals(title, true) && it.parentId == null }
        fun day(ms: Long?) = ms?.let { Instant.ofEpochMilli(it).atZone(P2.zone).toLocalDate().toString() }
        if (effect.contains('~') && !effect.startsWith("answer~")) return task(effect.substringBefore('~'))?.labels?.any { it.equals(effect.substringAfter('~'), true) } == true
        if (effect.startsWith("answer~")) return o.answer?.contains(effect.substringAfter('~')) == true
        val key = effect.substringBefore('=')
        val value = effect.substringAfter('=')
        return when {
            key == "added" -> task(value) != null
            key == "gone" -> task(value) == null
            key == "done" -> task(value)?.done == true
            key == "open" -> task(value)?.done == false
            key == "project" -> b.projectNamed(value) != null
            key == "archived" -> b.projectNamed(value)?.archived == true
            key == "section" -> b.sections.any { it.name.equals(value, true) }
            key == "label" -> b.labels.any { it.name.equals(value, true) }
            key == "filter" -> b.prefs.filters.any { it.name.equals(value, true) }
            key == "template" -> b.prefs.templates.any { it.name.equals(value, true) }
            key == "view" -> when (value) { "project" -> o.view is TaskView.Project; "all" -> o.view == null || o.view == TaskView.All; else -> o.view?.key?.equals(value, true) == true }
            key == "undo" -> o.undo
            key == "count" -> b.tasks.count { it.title.equals(value.substringBefore(':'), true) } == value.substringAfter(':').toInt()
            key.startsWith("comments:") -> b.comments(task(key.substringAfter(':'))!!.id).size == value.toInt()
            key.startsWith("subtasks:") -> b.subtasks(task(key.substringAfter(':'))!!.id).size == value.toInt()
            key.startsWith("pref.color:") -> b.projectNamed(key.substringAfter(':'))?.color == value
            key.startsWith("pref.favorite:") -> b.projectNamed(key.substringAfter(':'))?.favorite == value.toBoolean()
            key.startsWith("pref.layout:") -> b.projectNamed(key.substringAfter(':'))?.view == value
            key == "pref.sort" -> b.prefs.sort[TaskEngine.CURRENT] == value
            key == "pref.dailyGoal" -> b.prefs.karma.dailyGoal == value.toInt()
            key == "pref.vacation" -> b.prefs.karma.vacation == value.toBoolean()
            '.' in key -> {
                val t = task(key.substringBeforeLast('.')) ?: return false
                when (key.substringAfterLast('.')) {
                    "due" -> day(t.dueAt) == value
                    "deadline" -> day(t.deadlineAt) == value
                    "time" -> t.dueAt != null && Instant.ofEpochMilli(t.dueAt).atZone(P2.zone).toLocalTime().toString() == value
                    "priority" -> t.priority == value.toInt()
                    "duration" -> t.durationMin == value.toInt()
                    "repeat" -> t.repeat == value
                    "reminders" -> t.reminders.size == value.toInt()
                    "detail" -> t.detail.equals(value, true)
                    "project" -> b.project(t.projectId)?.name.equals(value, true)
                    "section" -> b.sections.firstOrNull { it.id == t.sectionId }?.name.equals(value, true)
                    "sort" -> b.tasks.filter { it.projectId == t.projectId && !it.done }.minByOrNull { it.sort }?.id == t.id
                    else -> false
                }
            }
            else -> false
        }
    }
}
