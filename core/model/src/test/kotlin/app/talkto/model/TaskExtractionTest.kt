package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import java.time.ZonedDateTime
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

class TaskExtractionTest {
    private val now: ZonedDateTime = WhenParserTest.now
    private val zone = WhenParserTest.zone
    private fun local(ms: Long?) = ms?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime() }

    /** Runs a suspend block that never really suspends (the fake model answers at once). */
    private fun <T> run(block: suspend () -> T): T {
        var out: Result<T>? = null
        block.startCoroutine(Continuation(EmptyCoroutineContext) { out = it })
        return out!!.getOrThrow()
    }

    @Test fun `an ordinal and a full stop end a sentence but a time or title does not`() {
        assertEquals(listOf("Pay the rent on the 1st", "Call mom"), TaskExtraction.clauses("Pay the rent on the 1st. Call mom."))
        assertEquals(listOf("Pay on the 21st", "Call mom"), TaskExtraction.clauses("Pay on the 21st. Call mom."))
        assertEquals(listOf("Meet Dr. Rahman at 5 p.m. tomorrow"), TaskExtraction.clauses("Meet Dr. Rahman at 5 p.m. tomorrow."))
        assertEquals(listOf("Buy 2.5 kg of rice"), TaskExtraction.clauses("Buy 2.5 kg of rice."))
    }

    private val p8 = "buy milk tomorrow and remind me to call mom at 6 pm"
    private val good = """{"tasks":[{"title":"Buy milk","when_phrase":"tomorrow","remind_phrase":"","repeat":"","priority":0,"steps":[]},{"title":"Call mom","when_phrase":"at 6 pm","remind_phrase":"remind me","repeat":"","priority":0,"steps":[]}]}"""

    @Test fun `the plain reader gives two tasks and only the second has a reminder`() {
        val t = TaskExtraction.fallback(p8, now)
        assertEquals(listOf("Buy milk", "Call mom"), t.map { it.title })
        assertEquals(listOf(LocalDateTime.of(2026, 12, 17, 0, 0), LocalDateTime.of(2026, 12, 16, 18, 0)), t.map { local(it.dueAt) })
        assertEquals(listOf(false, true), t.map { it.dueHasTime })
        assertNull(t[0].remindAt)
        assertEquals(LocalDateTime.of(2026, 12, 16, 18, 0), local(t[1].remindAt))
    }

    @Test fun `a reminder said after the task still belongs to it`() {
        val t = TaskExtraction.fallback("call the bank tomorrow at 4 pm, remind me", now)
        assertEquals(1, t.size)
        assertEquals("Call the bank", t[0].title)
        assertEquals(LocalDateTime.of(2026, 12, 17, 16, 0), local(t[0].remindAt))
    }

    @Test fun `a due date alone never makes a reminder`() {
        for (s in listOf("buy milk tomorrow", "call mom at 6 pm", "submit the report by Friday", "কাল সকাল ১০টায় ডাক্তার", "pay rent on the 1st"))
            TaskExtraction.fallback(s, now).forEach { assertNull(it.remindAt, s) }
    }

    @Test fun `a reminder with no time has nothing to schedule`() {
        val t = TaskExtraction.fallback("remind me to call mom", now)
        assertEquals("Call mom", t.single().title)
        assertNull(t.single().remindAt); assertNull(t.single().dueAt)
    }

    @Test fun `good model JSON is used and checked against the words`() {
        val r = run { TaskExtraction.extract(p8, now) { _, _ -> good } }
        assertTrue(r.usedModel); assertNull(r.note)
        assertEquals(listOf("Buy milk", "Call mom"), r.tasks.map { it.title })
        assertNull(r.tasks[0].remindAt); assertNotNull(r.tasks[1].remindAt)
        assertEquals(LocalDateTime.of(2026, 12, 17, 0, 0), local(r.tasks[0].dueAt))
        assertEquals(LocalDateTime.of(2026, 12, 16, 18, 0), local(r.tasks[1].dueAt))
    }

    @Test fun `a fenced answer, an object and a bare array all read`() {
        val arr = good.substringAfter(":").dropLast(1)
        for (reply in listOf("```json\n$good\n```", "Here you go: $good", arr, "```\n$arr\n```"))
            assertEquals(2, TaskExtraction.fromReply(reply, p8, now)!!.size, reply)
    }

    @Test fun `broken JSON is asked again once, then the plain reader is used`() {
        var calls = 0
        val repaired = run { TaskExtraction.extract(p8, now) { _, _ -> if (++calls == 1) "sure! {tasks: [" else good } }
        assertEquals(2, calls); assertTrue(repaired.usedModel); assertEquals(2, repaired.tasks.size)
        calls = 0
        val still = run { TaskExtraction.extract(p8, now) { _, _ -> calls++; "I cannot help with that" } }
        assertEquals(2, calls); assertFalse(still.usedModel); assertNotNull(still.note)
        assertEquals(listOf("Buy milk", "Call mom"), still.tasks.map { it.title })
    }

    @Test fun `the second turn carries the bad answer and the note`() {
        var seen = ""
        run { TaskExtraction.extract(p8, now) { _, user -> seen = user; null } }
        assertTrue(seen.contains(p8))
    }

    @Test fun `a model that throws is the same as no model`() {
        val r = run { TaskExtraction.extract(p8, now) { _, _ -> error("boom") } }
        assertFalse(r.usedModel); assertEquals(2, r.tasks.size)
    }

    @Test fun `a title that is not in the transcript is dropped, and if nothing is left the plain reader runs`() {
        val bad = """{"tasks":[{"title":"Book flight to Paris","when_phrase":"","remind_phrase":"","repeat":"","priority":0,"steps":[]}]}"""
        assertEquals(0, TaskExtraction.fromReply(bad, p8, now)!!.size)
        val r = run { TaskExtraction.extract(p8, now) { _, _ -> bad } }
        assertFalse(r.usedModel); assertEquals(listOf("Buy milk", "Call mom"), r.tasks.map { it.title })
    }

    @Test fun `a hallucinated reminder without the words gives no reminder`() {
        val reply = """[{"title":"Buy milk","when_phrase":"tomorrow","remind_phrase":"remind me","repeat":"","priority":0,"steps":[]}]"""
        val t = TaskExtraction.fromReply(reply, "buy milk tomorrow", now)!!.single()
        assertNull(t.remindAt); assertNotNull(t.dueAt)
    }

    @Test fun `a reminder phrase that is in the transcript but belongs to another task is not used`() {
        val reply = """[{"title":"Buy milk","when_phrase":"tomorrow","remind_phrase":"remind me","repeat":"","priority":0,"steps":[]},{"title":"Call mom","when_phrase":"at 6 pm","remind_phrase":"remind me","repeat":"","priority":0,"steps":[]}]"""
        val t = TaskExtraction.fromReply(reply, p8, now)!!
        assertNull(t[0].remindAt); assertNotNull(t[1].remindAt)
    }

    @Test fun `a phrase with no ask in it is not a reminder even if the words are real`() {
        val reply = """[{"title":"Buy milk","when_phrase":"tomorrow","remind_phrase":"buy milk","repeat":"","priority":0,"steps":[]}]"""
        assertNull(TaskExtraction.fromReply(reply, "buy milk tomorrow", now)!!.single().remindAt)
    }

    @Test fun `a when phrase that is not in the transcript gives no date`() {
        val reply = """[{"title":"Buy milk","when_phrase":"next Tuesday at noon","remind_phrase":"","repeat":"weekly","priority":3,"steps":[]}]"""
        val t = TaskExtraction.fromReply(reply, "buy milk", now)!!.single()
        assertNull(t.dueAt); assertNull(t.repeat); assertEquals(0, t.priority)
    }

    @Test fun `a model's date arithmetic is ignored, the parser decides`() {
        val reply = """[{"title":"Call mom","when_phrase":"tomorrow at 6 pm","due":"2031-01-01","remind_phrase":"","repeat":"","priority":0,"steps":[]}]"""
        assertEquals(LocalDateTime.of(2026, 12, 17, 18, 0), local(TaskExtraction.fromReply(reply, "call mom tomorrow at 6 pm", now)!!.single().dueAt))
    }

    @Test fun `titles longer than 120 characters, empty titles and repeats are handled`() {
        val long = "x".repeat(121)
        val reply = """[{"title":"$long"},{"title":""},{"title":"Water the plants","when_phrase":"every day at 8 am","remind_phrase":"","repeat":"daily","priority":1,"steps":["fill can", " ", "pour"]}]"""
        val t = TaskExtraction.fromReply(reply, "water the plants every day at 8 am x", now)!!
        assertEquals(1, t.size)
        assertEquals("daily", t[0].repeat); assertEquals(0, t[0].priority); assertEquals(listOf("fill can", "pour"), t[0].steps)
    }

    @Test fun `no JSON at all is unreadable and an empty list is a valid answer`() {
        assertNull(TaskExtraction.fromReply("no tasks here", p8, now))
        assertNull(TaskExtraction.fromReply(null, p8, now))
        assertEquals(emptyList<TaskDraft>(), TaskExtraction.fromReply("""{"tasks":[]}""", p8, now))
    }

    @Test fun `Bangla title words may carry other endings`() {
        val reply = """{"tasks":[{"title":"ডাক্তার কাছে যেতে","when_phrase":"কাল সকাল ১০টায়","remind_phrase":"মনে করিয়ে দিও","repeat":"","priority":0,"steps":[]}]}"""
        val t = TaskExtraction.fromReply(reply, "কাল সকাল ১০টায় ডাক্তারের কাছে যেতে হবে, মনে করিয়ে দিও", now)!!.single()
        assertEquals(LocalDateTime.of(2026, 12, 17, 10, 0), local(t.remindAt))
    }

    @Test fun `blank transcript gives nothing and does not call the model`() {
        var called = false
        val r = run { TaskExtraction.extract("  ", now) { _, _ -> called = true; good } }
        assertFalse(called); assertTrue(r.tasks.isEmpty())
    }

    @Test fun `the prompt carries the date, the zone and eight examples`() {
        val p = TaskExtraction.prompt(now)
        assertTrue(p.contains("Wednesday, 2026-12-16 10:00")); assertTrue(p.contains("Asia/Dhaka"))
        assertEquals(8, Regex("^Note: ", RegexOption.MULTILINE).findAll(p).count())
    }

    @Test fun `the schema is valid JSON`() {
        kotlinx.serialization.json.Json.parseToJsonElement(TaskExtraction.SCHEMA)
    }

    @Test fun `a draft becomes a task with the dictation it came from`() {
        val t = TaskExtraction.fallback("call mom tomorrow", now).single().toTask(7)
        assertEquals(7L, t.sourceDictationId); assertEquals("Call mom", t.title)
    }

    @Test fun `a reminder that was asked for is kept when the model does not repeat the asking`() {   // Gemma on the K50i, 2026-12-23: the clinic never rang
        val at = java.time.ZonedDateTime.of(2026, 12, 23, 13, 53, 0, 0, java.time.ZoneId.of("Asia/Dhaka"))
        val said = "So click on mobile app. Remind me to call the clinic tomorrow at 5 p.m. and buy rice on Friday."
        val list = TaskExtraction.fromReply("""{"tasks":[{"title":"Call the clinic","when_phrase":"tomorrow at 5 p.m.","remind_phrase":""},{"title":"Buy rice","when_phrase":"on Friday","remind_phrase":"","priority":2}]}""", said, at)!!
        assertEquals(0, list[1].priority)   // nobody said it is urgent
        assertEquals(listOf("Call the clinic", "Buy rice"), list.map { it.title })
        assertEquals(list[0].dueAt, list[0].remindAt); assertEquals(null, list[1].remindAt)
        val no = TaskExtraction.fromReply("""{"tasks":[{"title":"Call the clinic","when_phrase":"tomorrow at 5 pm"}]}""", "Call the clinic tomorrow at 5 pm, no need to remind me", at)!!
        assertEquals(null, no.single().remindAt)
    }
}
