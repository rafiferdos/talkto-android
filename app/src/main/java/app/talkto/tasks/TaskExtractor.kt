package app.talkto.tasks

import app.talkto.cleanup.CleanupService
import app.talkto.model.Extraction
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

    suspend fun extract(transcript: String, now: ZonedDateTime = ZonedDateTime.now()): Extraction =
        TaskExtraction.extract(transcript, now, if (cleanup.aiReady) { system, text -> cleanup.ask(system, text, budget, TaskExtraction.SCHEMA) } else null)
}
