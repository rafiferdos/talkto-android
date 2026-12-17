package app.talkto.tasks

import app.talkto.cleanup.CleanupService
import app.talkto.model.CommandPlan
import app.talkto.model.Extraction
import app.talkto.model.Task
import app.talkto.model.TaskCommands
import app.talkto.model.TaskExtraction
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Speech or note text in, tasks out. With a model set up (on the phone or a server) it asks for strict JSON and checks the answer against the words;
 * otherwise, or if the answer is unusable, the plain reader in [TaskExtraction] does it. Never throws, and never makes a reminder nobody asked for.
 */
@Singleton
class TaskExtractor @Inject constructor(private val cleanup: CleanupService) {
    /** Output tokens for the model's JSON: eight tasks with steps fit, and a longer answer is cut rather than left to ramble. */
    private val budget = 768

    private fun ask(): (suspend (String, String) -> String?)? =
        if (cleanup.aiReady) { system, text -> cleanup.ask(system, text, budget, if ("\"ops\"" in system) TaskCommands.SCHEMA else TaskExtraction.SCHEMA) } else null

    suspend fun extract(transcript: String, now: ZonedDateTime = ZonedDateTime.now()): Extraction = TaskExtraction.extract(transcript, now, ask())

    /** What to do with [transcript] given the [open] tasks: add new ones and change existing ones ("mark X done"). [last] is the task touched last ("it"). */
    suspend fun plan(transcript: String, now: ZonedDateTime, open: List<Task>, last: Long?, names: app.talkto.model.Names = app.talkto.model.Names()): CommandPlan =
        TaskCommands.extract(transcript, now, open, last, names, ask())
}
