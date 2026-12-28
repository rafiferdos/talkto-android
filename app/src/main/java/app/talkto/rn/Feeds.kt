package app.talkto.rn

import expo.modules.kotlin.modules.ModuleDefinitionBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** One job per event, alive while someone listens to that event. Expo says start and stop once for each name, so one job for all of them died with the first page that left. */
class Feeds {
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val jobs = java.util.concurrent.ConcurrentHashMap<String, Job>()

    fun ModuleDefinitionBuilder.feed(event: String, work: suspend CoroutineScope.() -> Unit) {
        OnStartObserving(event) { jobs.put(event, scope.launch(block = work))?.cancel() }
        OnStopObserving(event) { jobs.remove(event)?.cancel() }
    }

    fun close() = scope.cancel()
}
