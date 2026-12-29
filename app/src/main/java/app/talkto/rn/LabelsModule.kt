package app.talkto.rn

import app.talkto.data.NoteRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import expo.modules.kotlin.functions.Coroutine
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition

/** The page where labels are made, renamed and deleted. create and rename answer false when the name is taken. */
class LabelsModule : Module() {
    @EntryPoint @InstallIn(SingletonComponent::class)
    interface Deps { fun notes(): NoteRepository }

    private val notes by lazy { EntryPointAccessors.fromApplication(checkNotNull(appContext.reactContext).applicationContext, Deps::class.java).notes() }
    private val feeds = Feeds()

    override fun definition() = ModuleDefinition {
        Name("TalktoLabels")
        Events("labels")
        with(feeds) { feed("labels") { notes.observeLabels().collect { sendEvent("labels", mapOf("labels" to it)) } } }
        OnDestroy { feeds.close() }

        AsyncFunction("create") Coroutine { name: String ->
            val clean = name.trim()
            if (clean.isNotEmpty() && notes.labels().any { it.equals(clean, ignoreCase = true) }) false else { if (clean.isNotEmpty()) notes.createLabel(clean); true }
        }
        AsyncFunction("rename") Coroutine { old: String, new: String -> runCatching { notes.renameLabel(old, new) }.isSuccess }
        AsyncFunction("delete") Coroutine { name: String -> notes.deleteLabel(name) }
    }
}
