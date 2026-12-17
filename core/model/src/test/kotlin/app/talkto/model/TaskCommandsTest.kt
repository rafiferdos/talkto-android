package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.stream.Stream
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

class TaskCommandsTest {
    companion object {
        private val now = WhenParserTest.now
        private val zone: ZoneId = WhenParserTest.zone
        private fun at(y: Int, mo: Int, d: Int, h: Int = 0, mi: Int = 0) = LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

        val tasks = listOf(
            Task(1, "Buy milk"), Task(2, "Call the dentist", dueAt = at(2026, 12, 17, 17), dueHasTime = true), Task(3, "Finish the report", dueAt = at(2026, 12, 18)),
            Task(4, "Pay the rent"), Task(5, "ডাক্তারের কাছে যেতে"), Task(6, "দুধ কিনতে"), Task(7, "Water the plants", dueAt = at(2026, 12, 17), repeat = "daily"),
            Task(8, "Send invoice", doneAt = 1L), Task(9, "Call mom"), Task(10, "Call the bank"),
        )

        /** What a command does, short enough for a table: "complete:1", "delete:none", "rename:1:Buy oat milk", "add:Buy eggs". */
        fun show(c: Command): String = when (c) {
            is Command.Add -> "add:" + c.draft.title
            is Command.Organise -> "org:" + c.org
            is Command.Edit -> {
                val who = when (val t = c.target) { is TaskMatch.Result.Match -> t.task.id.toString(); is TaskMatch.Result.Ambiguous -> "any" + t.tasks.map { it.id }.sorted(); TaskMatch.Result.None -> "none" }
                val op = when (val o = c.op) {
                    EditOp.Complete -> "complete"; EditOp.Reopen -> "reopen"; EditOp.Delete -> "delete"; EditOp.Unremind -> "unremind"
                    is EditOp.Rename -> "rename"; is EditOp.Priority -> "priority"; is EditOp.AddStep -> "step"
                    is EditOp.Reschedule -> "move"; is EditOp.Remind -> "remind"; is EditOp.Repeat -> "repeat"
                    else -> o.javaClass.simpleName
                }
                "$op:$who" + when (val o = c.op) {
                    is EditOp.Rename -> ":" + o.title; is EditOp.Priority -> ":" + o.level; is EditOp.AddStep -> ":" + o.step
                    is EditOp.Reschedule -> ":" + (o.due?.let { Eval.render(it.at, it.hasTime) } ?: o.shiftMinutes?.let { "+${it}m" } ?: "+1d")
                    is EditOp.Remind -> o.due?.let { ":" + Eval.render(it.at, it.hasTime) }.orEmpty()
                    is EditOp.Repeat -> ":" + o.rule
                    else -> ""
                }
            }
        }

        private fun c(text: String, want: String, last: Long? = null) = Arguments.of(text, want, last)

        @JvmStatic fun cases(): Stream<Arguments> = Stream.of(
            // done
            c("mark buy milk done", "complete:1"), c("Mark Buy Milk as done.", "complete:1"), c("I finished the report", "complete:3"), c("buy milk is done", "complete:1"),
            c("tick off pay the rent", "complete:4"), c("mark water the plants as complete", "complete:7"), c("check off the dentist", "complete:2"),
            c("complete the dentist", "complete:2"), c("complete the report", "complete:3"), c("finish the report", "add:Finish the report"), c("please mark pay the rent done", "complete:4"),
            // an edit verb that is also a thing to do is a new task when it names none
            c("finish the garden", "add:Finish the garden"), c("cancel my gym membership", "add:Cancel my gym membership"), c("complete the form", "add:Complete the form"),
            // delete
            c("delete buy milk", "delete:1"), c("remove the dentist task", "delete:2"), c("cancel the dentist", "delete:2"), c("delete the gym", "delete:none"),
            // reopen
            c("reopen send invoice", "reopen:8"), c("mark send invoice as not done", "reopen:8"),
            // rename
            c("rename buy milk to buy oat milk", "rename:1:Buy oat milk"), c("change the dentist to call Dr. Rahman", "rename:2:Call Dr. Rahman"),
            c("change the title of pay the rent to pay the landlord", "rename:4:Pay the landlord"),
            // move
            c("move the dentist to friday", "move:2:2026-12-18"), c("move the dentist to tomorrow at 6 pm", "move:2:2026-12-17T18:00"),
            c("change the report to monday", "move:3:2026-12-21"), c("reschedule buy milk for tomorrow", "move:1:2026-12-17"), c("make pay the rent due on the 20th", "move:4:2026-12-20"),
            c("push the dentist an hour", "move:2:+60m"), c("push it back 30 minutes", "move:2:+30m", 2), c("delay the report by 2 days", "move:3:+2880m"), c("postpone the report", "move:3:+1d"),
            c("postpone buy milk to monday", "move:1:2026-12-21"),
            // priority
            c("make the report urgent", "priority:3:3"), c("make pay the rent important", "priority:4:2"), c("set buy milk to priority 1", "priority:1:3"), c("the rent is urgent", "priority:4:3"),
            // reminders
            c("remind me about the dentist", "remind:2"), c("remind me about pay the rent at 9 am tomorrow", "remind:4:2026-12-17T09:00"), c("don't remind me about the dentist", "unremind:2"),
            c("remove the reminder for the dentist", "unremind:2"),
            // repeats and steps
            c("make water the plants weekly", "repeat:7:weekly"), c("repeat pay the rent every month", "repeat:4:monthly"), c("stop repeating water the plants", "repeat:7:null"),
            c("add a step bring the card to pay the rent", "step:4:Bring the card"), c("in the report, add a step collect the numbers", "step:3:Collect the numbers"),
            // ambiguity and pronouns
            c("mark call done", "complete:any[2, 9, 10]"), c("mark that done", "complete:1", 1), c("mark it done", "complete:none"),
            // several in one go
            c("mark buy milk done and move the dentist to friday", "complete:1|move:2:2026-12-18"), c("buy eggs and mark buy milk done", "add:Buy eggs|complete:1"),
            c("mark buy milk done, then call the bank tomorrow", "complete:1|add:Call the bank"),
            // Bangla
            c("দুধ কিনতে শেষ", "complete:6"), c("কাজটা শেষ", "complete:5", 5), c("দুধ কিনতে বাতিল", "delete:6"), c("ডাক্তারের কাছে যেতে কাল সরাও", "move:5:2026-12-17"),
            c("দুধ কিনতে জরুরি", "priority:6:3"), c("দুধ কিনতে এর নাম চিনি কেনা করো", "rename:6:চিনি কেনা"), c("দুধ কিনতে প্রতিদিন করো", "repeat:6:daily"),
            c("দুধ কিনতে মনে করিয়ে দিও", "remind:6"), c("কাল সকাল ১০টায় ডাক্তারের কাছে যেতে হবে", "add:ডাক্তারের কাছে যেতে"),
            // new tasks stay new tasks
            c("cancel the dentist", "delete:2"), c("check the mail", "add:Check the mail"),
            c("call the bank tomorrow", "add:Call the bank"), c("remind me to call mom at 6 pm", "add:Call mom"),
        )
    }

    @ParameterizedTest(name = "{0}") @MethodSource("cases")
    fun `the plain grammar reads it`(text: String, want: String, last: Long?) {
        assertEquals(want, TaskCommands.plain(text, now, tasks, last).joinToString("|", transform = ::show), text)
    }

    @Test fun `no edit is ever made when there are no open tasks, and the old fixtures read exactly as before`() {
        for (id in EvalCase.ids + EvalCase.punctuated) {
            val c = EvalCase.load(id)
            val got = TaskCommands.plain(c.transcript, now, emptyList()).map { show(it) }
            val old = TaskExtraction.fallback(c.transcript, now).map { "add:" + it.title }
            assertEquals(old, got, "[$id] ${c.transcript}")
        }
    }

    // ---------- matching ----------

    @Test fun `a phrase matches by its words, whatever the ending, and the closest title wins`() {
        val list = listOf(Task(1, "Buy milk"), Task(2, "Buy milk and eggs"), Task(3, "Pay rent"))
        assertEquals(TaskMatch.Result.Match(list[0]), TaskMatch.find("the buy milk task", list))
        assertEquals(TaskMatch.Result.Match(list[2]), TaskMatch.find("paying rent", list))
        assertEquals(TaskMatch.Result.None, TaskMatch.find("water the plants", list))
    }

    @Test fun `two equally good matches are ambiguous and 'it' is the last task touched`() {
        val list = listOf(Task(1, "Call mom"), Task(2, "Call dad"))
        assertEquals(TaskMatch.Result.Ambiguous(list), TaskMatch.find("call", list))
        assertEquals(TaskMatch.Result.Match(list[1]), TaskMatch.find("that", list, last = 2))
        assertEquals(TaskMatch.Result.None, TaskMatch.find("it", list, last = null))
        assertEquals(TaskMatch.Result.None, TaskMatch.find("it", list, last = 99))
    }

    @Test fun `Bangla endings and nukta spellings still match`() {
        val list = listOf(Task(1, "ডাক্তারের কাছে যেতে"), Task(2, "দুধ কিনতে"))
        assertEquals(TaskMatch.Result.Match(list[0]), TaskMatch.find("ডাক্তার", list))
        assertEquals(TaskMatch.Result.Match(list[1]), TaskMatch.find("দুধ", list))
    }

    // ---------- doing it ----------

    private fun change(op: EditOp, t: Task) = TaskCommands.change(op, t, now)

    @Test fun `moving sets the day, pushing shifts the time, postponing adds a day`() {
        val dentist = tasks[1]
        assertEquals(at(2026, 12, 17, 18), change(EditOp.Reschedule(due = WhenParser.parse("tomorrow at 6 pm", now)), dentist)!!.dueAt)
        assertEquals(dentist.dueAt!! + 3_600_000, change(EditOp.Reschedule(shiftMinutes = 60), dentist)!!.dueAt)
        assertEquals(at(2026, 12, 18, 17), change(EditOp.Reschedule(), dentist)!!.dueAt)
        val report = tasks[2]   // all-day
        assertEquals(false, change(EditOp.Reschedule(), report)!!.dueHasTime); assertEquals(at(2026, 12, 19), change(EditOp.Reschedule(), report)!!.dueAt)
        assertEquals(false, change(EditOp.Reschedule(shiftMinutes = 1440), report)!!.dueHasTime)
        val none = change(EditOp.Reschedule(shiftMinutes = 120), tasks[0])!!
        assertEquals(now.toInstant().toEpochMilli() + 7_200_000, none.dueAt); assertTrue(none.dueHasTime)   // no due yet: from now
    }

    @Test fun `a reminder follows the task when it moves, and one is only made with a time`() {
        val ringing = tasks[1].copy(remindAt = tasks[1].dueAt)
        val moved = change(EditOp.Reschedule(due = WhenParser.parse("friday at 3 pm", now)), ringing)!!
        assertEquals(moved.dueAt, moved.remindAt)
        assertNull(change(EditOp.Reschedule(due = WhenParser.parse("friday", now)), tasks[0])!!.remindAt)   // it had none and still has none
        assertNull(change(EditOp.Remind(), tasks[0]))                                                          // no time: nothing to ring at
        assertEquals(tasks[1].dueAt, change(EditOp.Remind(), tasks[1])!!.remindAt)
        val withTime = change(EditOp.Remind(WhenParser.parse("tomorrow at 9 am", now)), tasks[0])!!
        assertEquals(at(2026, 12, 17, 9), withTime.dueAt); assertEquals(withTime.dueAt, withTime.remindAt)
        assertNull(change(EditOp.Unremind, ringing)!!.remindAt)
    }

    @Test fun `rename, priority, steps and repeats change only their field`() {
        val t = tasks[0]
        assertEquals("Buy oat milk", change(EditOp.Rename("Buy oat milk"), t)!!.title)
        assertEquals(2, change(EditOp.Priority(2), t)!!.priority)
        assertEquals("weekly", change(EditOp.Repeat("weekly", WhenParser.parse("weekly", now)), tasks[6])!!.repeat)
        assertEquals(tasks[6].dueAt, change(EditOp.Repeat("weekly", WhenParser.parse("weekly", now)), tasks[6])!!.dueAt)   // it keeps its own day
        assertNotNull(change(EditOp.Repeat("daily", WhenParser.parse("daily", now)), t)!!.dueAt)                            // a repeat needs a day: today
        assertNull(change(EditOp.Repeat(null), tasks[6])!!.repeat)
    }

    // ---------- the model ----------

    private fun <T> run(block: suspend () -> T): T {
        var out: Result<T>? = null
        block.startCoroutine(Continuation(EmptyCoroutineContext) { out = it })
        return out!!.getOrThrow()
    }

    @Test fun `a model's commands are used when they check out`() {
        val reply = """{"ops":[{"op":"complete","id":1},{"op":"reschedule","id":2,"when_phrase":"friday"},{"op":"add","title":"Call the bank","when_phrase":"tomorrow","remind_phrase":"","repeat":"","priority":0}]}"""
        val plan = run { TaskCommands.extract("mark buy milk done, move the dentist to friday and call the bank tomorrow", now, tasks.filter { !it.done }, null) { _, _ -> reply } }
        assertTrue(plan.usedModel)
        assertEquals("complete:1|move:2:2026-12-18|add:Call the bank", plan.commands.joinToString("|", transform = ::show))
    }

    @Test fun `an id the model made up sends the whole note to the plain grammar`() {
        val reply = """{"ops":[{"op":"complete","id":99}]}"""
        val plan = run { TaskCommands.extract("mark buy milk done", now, tasks.filter { !it.done }, null) { _, _ -> reply } }
        assertEquals(false, plan.usedModel)
        assertEquals("complete:1", plan.commands.joinToString("|", transform = ::show))
    }

    @Test fun `words the speaker did not say are not accepted from a model`() {
        val rename = """{"ops":[{"op":"rename","id":1,"title":"Sell the house"}]}"""
        assertNull(TaskCommands.fromReply(rename, "rename buy milk to buy oat milk", now, tasks))
        val move = """{"ops":[{"op":"reschedule","id":1,"when_phrase":"next tuesday"}]}"""
        assertNull(TaskCommands.fromReply(move, "move buy milk to friday", now, tasks))
        assertNull(TaskCommands.fromReply("not json", "x", now, tasks))
        assertNull(TaskCommands.fromReply("""{"ops":[{"op":"explode","id":1}]}""", "x", now, tasks))
    }

    @Test fun `saying a task's own words again is a new task, not its deletion or completion`() {
        val list = listOf(Task(21, "Cancel my gym membership"), Task(22, "Check the mail"))
        assertEquals("add:Cancel my gym membership", TaskCommands.plain("cancel my gym membership", now, list).joinToString("|", transform = ::show))
        assertEquals("add:Check the mail", TaskCommands.plain("Check the mail.", now, list).joinToString("|", transform = ::show))
        assertEquals("delete:21", TaskCommands.plain("cancel the gym", now, list).joinToString("|", transform = ::show))   // a part of the title is still a change
    }

    @Test fun `a new task next to an edit does not borrow the date of the edit`() {
        val reply = """{"ops":[{"op":"reschedule","id":2,"when_phrase":"friday"},{"op":"add","title":"Call the bank","when_phrase":"","remind_phrase":"","repeat":"","priority":0}]}"""
        val cmds = TaskCommands.fromReply(reply, "move the dentist to friday and call the bank", now, tasks)!!
        assertEquals("move:2:2026-12-18|add:Call the bank", cmds.joinToString("|", transform = ::show))
        assertNull((cmds[1] as Command.Add).draft.dueAt)
    }

    @Test fun `the model's task list in the prompt is capped at 60`() {
        val many = (1L..90L).map { Task(it, "Task number $it") }
        val p = TaskCommands.prompt(now, many)
        assertTrue("60: Task number 60" in p && "61: Task number 61" !in p)
    }

    @Test fun `with no open tasks the model reads new tasks only`() {
        val reply = """{"tasks":[{"title":"Buy milk","when_phrase":"tomorrow","remind_phrase":"","repeat":"","priority":0,"steps":[]}]}"""
        val plan = run { TaskCommands.extract("buy milk tomorrow", now, emptyList(), null) { _, _ -> reply } }
        assertTrue(plan.usedModel); assertEquals("add:Buy milk", plan.commands.joinToString("|", transform = ::show))
    }
}
