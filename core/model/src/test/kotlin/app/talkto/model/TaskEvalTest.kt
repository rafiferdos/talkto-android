package app.talkto.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZonedDateTime
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

/** One utterance with what it means, written by hand from the meaning (not from what the code gives). */
data class EvalCase(val id: String, val lang: String, val transcript: String, val tasks: List<Expected>, val reply: String? = null) {
    data class Expected(val title: String, val due: String?, val remind: Boolean, val repeat: String?)

    companion object {
        val ids = (1..25).map { "e%02d".format(it) } + (1..15).map { "b%02d".format(it) }
        /** Written the way engines punctuate (capitals, full stops, "5 p.m."); some carry a model reply to read instead of the plain reader. */
        val punctuated = (1..20).map { "p%02d".format(it) }
        fun load(id: String): EvalCase {
            val text = EvalCase::class.java.getResourceAsStream("/tasks/$id.json")!!.readBytes().toString(Charsets.UTF_8)
            val o = Json.parseToJsonElement(text).jsonObject
            return EvalCase(id, o["lang"]!!.jsonPrimitive.content, o["transcript"]!!.jsonPrimitive.content, (o["tasks"] as JsonArray).map {
                val t = it as JsonObject
                Expected(t["title"]!!.jsonPrimitive.content, t["due"]?.jsonPrimitive?.contentOrNull, t["remind"]!!.jsonPrimitive.boolean, t["repeat"]?.jsonPrimitive?.contentOrNull)
            }, o["reply"]?.jsonPrimitive?.contentOrNull)
        }
    }
}

/** What an extractor got right over the set. Titles and times are measured per task, reminders and counts per utterance. */
class EvalScore(val cases: Int, val countOk: Int, val reminderOk: Int, val tasks: Int, val titleOk: Int, val dueOk: Int, val repeatOk: Int, val wrongReminders: Int) {
    private fun pct(a: Int, b: Int) = if (b == 0) 100.0 else 100.0 * a / b
    val count get() = pct(countOk, cases); val reminder get() = pct(reminderOk, cases); val title get() = pct(titleOk, tasks); val due get() = pct(dueOk, tasks); val repeat get() = pct(repeatOk, tasks)
    override fun toString() = "utterances=$cases count=%.1f%% reminder=%.1f%% title=%.1f%% time=%.1f%% repeat=%.1f%% (tasks=$tasks, reminders on tasks that did not ask: $wrongReminders)".format(count, reminder, title, due, repeat)
}

object Eval {
    val now: ZonedDateTime = WhenParserTest.now

    fun render(ms: Long?, hasTime: Boolean): String? = ms?.let {
        val l = java.time.Instant.ofEpochMilli(it).atZone(now.zone).toLocalDateTime()
        if (hasTime) l.toString().substring(0, 16) else l.toLocalDate().toString()
    }

    fun score(cases: List<EvalCase>, got: (EvalCase) -> List<TaskDraft>, log: (String) -> Unit = {}): EvalScore {
        var countOk = 0; var reminderOk = 0; var tasks = 0; var titleOk = 0; var dueOk = 0; var repeatOk = 0; var wrong = 0
        for (c in cases) {
            val g = got(c)
            if (g.size == c.tasks.size) countOk++ else log("[${c.id}] count: wanted ${c.tasks.size}, got ${g.size}: ${g.map { it.title }}")
            if (g.count { it.remindAt != null } == c.tasks.count { it.remind }) reminderOk++ else log("[${c.id}] reminders: wanted ${c.tasks.count { it.remind }}, got ${g.count { it.remindAt != null }}")
            tasks += c.tasks.size
            for ((i, e) in c.tasks.withIndex()) {
                val a = g.getOrNull(i)
                if (a?.title?.trim()?.lowercase() == e.title.lowercase()) titleOk++ else log("[${c.id}] title: wanted \"${e.title}\", got \"${a?.title}\"")
                if (render(a?.dueAt, a?.dueHasTime ?: false) == e.due) dueOk++ else log("[${c.id}] time of \"${e.title}\": wanted ${e.due}, got ${render(a?.dueAt, a?.dueHasTime ?: false)}")
                if (a?.repeat == e.repeat) repeatOk++ else log("[${c.id}] repeat of \"${e.title}\": wanted ${e.repeat}, got ${a?.repeat}")
            }
            wrong += g.count { it.remindAt != null } - minOf(g.count { it.remindAt != null }, c.tasks.count { it.remind })
        }
        return EvalScore(cases.size, countOk, reminderOk, tasks, titleOk, dueOk, repeatOk, wrong)
    }
}

class TaskEvalTest {
    private val cases = EvalCase.ids.map(EvalCase::load)

    @Test fun `the set has 40 utterances, 25 English and 15 Bangla`() {
        assertEquals(40, cases.size)
        assertEquals(25, cases.count { it.lang == "en" }); assertEquals(15, cases.count { it.lang == "bn" })
        assertTrue(cases.any { it.transcript == "buy milk tomorrow and remind me to call mom at 6 pm" })
    }

    @Test fun `the plain reader over the set`() {
        val log = mutableListOf<String>()
        val s = Eval.score(cases, { TaskExtraction.fallback(it.transcript, Eval.now) }) { log += it }
        println("PLAIN READER: $s")
        log.forEach(::println)
        // reminders: never one that was not asked for, and every asked one found
        assertEquals(100.0, s.reminder, "reminder accuracy\n" + log.filter { "reminders" in it }.joinToString("\n"))
        assertEquals(0, s.wrongReminders)
        // measured: count 92.5, title 97.7, time 100, repeat 100; the misses are a non-task said aloud (e20, b11) and "আর" (and) used inside one task (b08)
        assertTrue(s.count >= 90.0 && s.title >= 95.0 && s.due >= 95.0 && s.repeat >= 95.0, s.toString())
    }
}

/** P1: the 20 fixtures a real engine produces (capitals, full stops, "5 p.m.", "17.00", "half past five"); every one must come out exactly as meant. */
class PunctuatedEvalTest {
    @Test fun `punctuated speech reads exactly`() {
        val cases = EvalCase.punctuated.map(EvalCase::load)
        val log = mutableListOf<String>()
        val s = Eval.score(cases, { c -> if (c.reply != null) TaskExtraction.fromReply(c.reply, c.transcript, Eval.now).orEmpty() else TaskExtraction.fallback(c.transcript, Eval.now) }) { log += it }
        println("PUNCTUATED: $s")
        assertEquals(20, cases.size)
        assertTrue(s.countOk == 20 && s.titleOk == s.tasks && s.dueOk == s.tasks && s.repeatOk == s.tasks && s.reminderOk == 20, s.toString() + "\n" + log.joinToString("\n"))
    }
}

/**
 * The same set through a real model on a server (Ollama). Does nothing unless TALKTO_EVAL_URL is set; scripts/eval-tasks.ps1 sets it and
 * writes docs/results/tasks-eval.md. The prompt, the checks and the fallback are the ones the app uses.
 */
class TaskEvalLlmTest {
    @Test fun `the model over the set`() {
        val url = System.getenv("TALKTO_EVAL_URL")?.takeIf { it.isNotBlank() } ?: return
        val models = System.getenv("TALKTO_EVAL_MODELS").orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val out = System.getenv("TALKTO_EVAL_OUT")
        val cases = EvalCase.ids.map(EvalCase::load)
        val sb = StringBuilder("# Task extraction eval\n\n40 utterances (25 English, 15 Bangla), clock fixed at Wednesday 2026-12-16 10:00 Asia/Dhaka. ")
        sb.append("Server: `$url`. Plain reader = no model (rules only); a model row = the app's prompt, checks and fallback with that model.\n\n")
        sb.append("| Reader | Utterances | Task count | Reminders | Titles | Times | Repeats | Model answer used | Reminders nobody asked for |\n|---|---|---|---|---|---|---|---|---|\n")
        fun row(name: String, s: EvalScore, used: String) = sb.append("| $name | ${s.cases} | %.1f%% | %.1f%% | %.1f%% | %.1f%% | %.1f%% | $used | ${s.wrongReminders} |\n".format(s.count, s.reminder, s.title, s.due, s.repeat))
        row("plain reader", Eval.score(cases, { TaskExtraction.fallback(it.transcript, Eval.now) }), "n/a")
        val details = StringBuilder()
        for (m in models) {
            var used = 0
            val log = mutableListOf<String>()
            val s = Eval.score(cases, { c ->
                val r = runBlockingNoSuspend { TaskExtraction.extract(c.transcript, Eval.now) { sys, user -> ask(url, m, sys, user) } }
                if (r.usedModel) used++
                r.tasks
            }) { log += it }
            row(m, s, "$used/${cases.size}")
            details.append("\n## $m\n\n```\n${log.joinToString("\n")}\n```\n")
            println("$m: $s, model answer used $used/${cases.size}")
        }
        if (models.isEmpty()) sb.append("\nNo models were named (TALKTO_EVAL_MODELS), so only the plain reader ran.\n")
        sb.append(details)
        if (out != null) java.io.File(out).apply { parentFile?.mkdirs() }.writeText(sb.toString(), Charsets.UTF_8)
    }

    private fun ask(url: String, model: String, system: String, user: String): String? {
        val r = RemoteCleanup.clean(CleanupOptions(url, model, "", system, 180_000), user, raw = true)
        return if (r.error == null) r.text else null
    }

    private fun <T> runBlockingNoSuspend(block: suspend () -> T): T {
        var out: Result<T>? = null
        block.startCoroutine(Continuation(EmptyCoroutineContext) { out = it })
        return out!!.getOrThrow()
    }
}
