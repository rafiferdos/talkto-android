package app.talkto.rn

import android.content.Context
import app.talkto.model.Meter
import app.talkto.model.ModelCatalog
import app.talkto.model.ModelLanguage
import app.talkto.speech.ModelMeasuring
import app.talkto.speech.ModelStore
import app.talkto.ui.models.CleanupRow
import app.talkto.ui.models.ModelDownloads
import app.talkto.ui.models.ModelJob
import app.talkto.ui.models.ModelPart
import app.talkto.ui.models.ModelRow
import app.talkto.ui.models.ModelsViewModel
import app.talkto.ui.models.onMobileData
import app.talkto.ui.settings.SettingsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn

/** The Models page: the old page's view model, told to React field by field. Numbers nobody measured cross as null. */
class ModelsModule : Module() {
    @EntryPoint @InstallIn(SingletonComponent::class)
    interface Deps { fun store(): ModelStore; fun downloads(): ModelDownloads; fun settings(): SettingsRepository; fun measuring(): ModelMeasuring }

    companion object {
        /** A test gives a model folder of its own, so that it never downloads or deletes a real model. */
        @Volatile var forTests: (() -> ModelsViewModel)? = null
    }

    private val context: Context get() = checkNotNull(appContext.reactContext).applicationContext
    private val deps by lazy { EntryPointAccessors.fromApplication(context, Deps::class.java) }
    private var made: Pair<Any?, ModelsViewModel>? = null
    private val vm: ModelsViewModel
        @Synchronized get() = made?.takeIf { it.first === forTests }?.second
            ?: (forTests?.invoke() ?: ModelsViewModel(deps.store(), deps.downloads(), deps.settings(), deps.measuring())).also { made = forTests to it }
    private val feeds = Feeds()

    override fun definition() = ModuleDefinition {
        Name("TalktoModels")
        Events("front", "page", "batch")
        with(feeds) {
            feed("front") {
                combine(vm.front.filterNotNull(), vm.errors) { f, errors -> front(f, errors) }.distinctUntilChanged().flowOn(Dispatchers.Default).collect { sendEvent("front", it) }
            }
            feed("page") {
                val looking = combine(vm.tab, vm.language, vm.query) { t, l, q -> Triple(t, l, q) }
                val busy = combine(vm.measuringId, vm.measuringProgress) { id, at -> id?.let { mapOf("id" to it, "name" to (ModelCatalog.find(it)?.name ?: ""), "done" to at.first, "total" to at.second) } }
                combine(vm.page, vm.cleanupRows, looking, busy) { page, cleanup, (tab, language, query), measuring ->
                    mapOf(
                        "inUse" to page.inUse?.let(::row), "switchTo" to page.switchTo.map { mapOf("id" to it.info.id, "name" to it.info.name) },
                        "sections" to page.sections.map { (s, rows) -> mapOf("key" to s.key, "rows" to rows.map(::row)) },
                        "auto" to page.auto?.let { mapOf("profile" to it.profile, "choosing" to it.choosing) },
                        "tab" to tab, "language" to language.key, "query" to query, "cleanup" to cleanup.map(::cleanupRow), "measuring" to measuring,
                        "hasInstalled" to vm.hasInstalled(), "recommendedId" to vm.recommendedId,
                    )
                }.distinctUntilChanged().flowOn(Dispatchers.Default).collect { sendEvent("page", it) }
            }
            feed("batch") {
                vm.batch.collect { b -> sendEvent("batch", mapOf("batch" to b?.let { mapOf("name" to it.name, "index" to it.index, "count" to it.count, "at" to it.at, "mb" to it.mb) })) }
            }
        }
        OnDestroy { feeds.close(); made = null }

        /** A page was opened: it starts on the language in Settings with nothing searched, and reads the disk again. */
        Function("open") {
            val settings = deps.settings()
            vm.tab.value = 0; vm.query.value = ""; vm.language.value = ModelLanguage.of(settings.language); deps.store().touch()
        }
        Function("languages") { ModelLanguage.entries.map { mapOf("key" to it.key, "label" to it.label) } }
        Function("metered") { onMobileData(context) }
        Function("tab") { t: Int -> vm.tab.value = t }
        Function("language") { key: String -> ModelLanguage.entries.firstOrNull { it.key == key }?.let { vm.language.value = it } }
        Function("query") { text: String -> vm.query.value = text }
        Function("useSet") { id: String -> vm.front.value?.sets?.firstOrNull { it.set.id == id }?.let(vm::use) }
        Function("usePart") { job: String, id: String -> vm.front.value?.jobs?.firstOrNull { it.job.name.lowercase() == job }?.options?.firstOrNull { it.id == id }?.let { p: ModelPart -> vm.use(p) } }
        Function("use") { id: String -> vm.use(id) }
        Function("download") { id: String -> vm.download(id) }
        Function("cancel") { id: String -> vm.cancel(id) }
        Function("cancelAll") { vm.cancelAll() }
        Function("remove") { id: String -> vm.remove(id) }
        Function("benchmark") { id: String -> vm.benchmark(id) }
        Function("measureAll") { vm.measureAll() }
        Function("useOwnChoice") { vm.useOwnChoice() }
        Function("downloadCleanup") { id: String -> cleanup(id)?.let(vm::downloadCleanup) }
        Function("useCleanup") { id: String -> cleanup(id)?.let(vm::useCleanup) }
        Function("cancelCleanup") { id: String -> cleanup(id)?.let(vm::cancelCleanup) }
        Function("removeCleanup") { id: String -> cleanup(id)?.let(vm::removeCleanup) }
    }

    private fun cleanup(id: String) = app.talkto.model.CleanupModels.find(id)

    private fun front(f: ModelsViewModel.Front, errors: Map<String, String>): Map<String, Any?> {
        fun part(p: ModelPart) = mapOf("job" to p.job.name.lowercase(), "id" to p.id, "name" to p.name, "mb" to p.mb, "installed" to p.installed)
        val english = f.jobs.first { it.job == ModelJob.English }.now
        return mapOf(
            "sets" to f.sets.map { r ->
                mapOf(
                    "id" to r.set.id, "inUse" to r.inUse, "recommended" to r.recommended, "noWriter" to r.noWriter, "mbLeft" to r.mbLeft, "parts" to r.parts.map(::part),
                    "error" to r.missing.firstNotNullOfOrNull { errors[it.id] }.takeIf { r.inUse },
                )
            },
            "jobs" to f.jobs.map { j -> mapOf("job" to j.job.name.lowercase(), "now" to j.now?.let(::part), "options" to j.options.map(::part)) },
            "helpers" to f.helpers.map(::part), "language" to f.language,
            "autoNote" to english?.takeIf { f.language == "auto" && ModelCatalog.find(it.id)?.speaks("auto") == false }?.name,
        )
    }

    private fun meter(m: Meter) = mapOf("fill" to m.fill, "text" to m.text)
    private fun row(r: ModelRow) = with(r.info) {
        mapOf(
            "id" to id, "name" to name, "blurb" to blurb, "license" to license, "languages" to languages, "tones" to tones, "english" to english, "bangla" to bangla, "languageCount" to languageCount,
            "wer" to wer, "pcRtfx" to pcRtfx, "bnCer" to bnCer, "bnWer" to bnWer, "phoneTested" to phoneTested, "downloadMb" to downloadMb,
            "installed" to r.installed, "progress" to r.progress, "inUse" to r.inUse, "error" to r.error, "supported" to r.supported, "partial" to r.partial,
            "accuracy" to meter(r.accuracy), "speed" to meter(r.speed), "size" to meter(r.size), "revision" to r.revision, "score" to r.score,
        )
    }

    private fun cleanupRow(r: CleanupRow) = with(r.model) {
        mapOf(
            "id" to id, "name" to name, "does" to does, "license" to license, "downloadMb" to downloadMb, "needGb" to "%.1f".format(needMb / 1024.0), "moe" to moe,
            "installed" to r.installed, "progress" to r.progress, "error" to r.error, "chosen" to r.chosen, "auto" to r.auto,
        )
    }
}
