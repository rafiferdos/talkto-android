package app.talkto.rn

import app.talkto.model.FileStore
import app.talkto.ui.meeting.MeetingPlayer
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import expo.modules.kotlin.functions.Coroutine
import expo.modules.kotlin.functions.Queues
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One recording being played, for the page in front. The file is opened here by its path; JavaScript never gets sound. */
class PlayerModule : Module() {
    @EntryPoint @InstallIn(SingletonComponent::class)
    interface Deps { fun files(): FileStore }

    private var player: MeetingPlayer? = null
    private var ticking: Job? = null

    private fun close() { ticking?.cancel(); player?.close(); player = null }
    private fun say() { player?.let { sendEvent("at", mapOf("ms" to it.positionMs, "playing" to it.playing)) } }
    private fun follow() {
        ticking?.cancel()
        ticking = appContext.mainQueue.launch {
            while (player?.playing == true) { player?.tick(); say(); delay(100) }
            say()
        }
    }

    override fun definition() = ModuleDefinition {
        Name("TalktoPlayer")
        Events("at")
        /** Its length in ms, or null for a missing or damaged recording: then there is no player. */
        AsyncFunction("open") Coroutine { path: String ->
            withContext(Dispatchers.Main) {
                close()
                val files = EntryPointAccessors.fromApplication(checkNotNull(appContext.reactContext).applicationContext, Deps::class.java).files()
                val file = runCatching { files.resolve(path) }.getOrNull()?.takeIf { it.isFile } ?: return@withContext null
                val p = MeetingPlayer(file) { emptyList() }.also { player = it; it.open() }
                var waited = 0
                while (!p.ready && waited < 3000) { delay(20); waited += 20 }
                p.lengthMs.takeIf { p.ready }
            }
        }
        AsyncFunction("toggle") { player?.toggle(); follow() }.runOnQueue(Queues.MAIN)
        AsyncFunction("seek") { ms: Double -> player?.seek(ms.toLong()); say() }.runOnQueue(Queues.MAIN)
        AsyncFunction("speed") { player?.run { nextSpeed(); speed } ?: 1f }.runOnQueue(Queues.MAIN)
        AsyncFunction("close") { close() }.runOnQueue(Queues.MAIN)
        OnActivityEntersBackground { appContext.mainQueue.launch { player?.takeIf { it.playing }?.let { it.toggle(); say() } } }
        OnActivityDestroys { close() }
    }
}
