package app.talkto.rn

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import app.talkto.R
import app.talkto.bubble.BubbleService
import app.talkto.bubble.KeyboardWatch
import app.talkto.cleanup.CleanupService
import app.talkto.cleanup.SecretBox
import app.talkto.data.DictationRepository
import app.talkto.data.MeetingRepository
import app.talkto.data.NoteRepository
import app.talkto.design.Accent
import app.talkto.design.AppTheme
import app.talkto.design.Ramp
import app.talkto.design.ThemeMode
import app.talkto.meeting.MeetingModels
import app.talkto.meeting.MeetingWork
import app.talkto.model.CleanupHardware
import app.talkto.model.CleanupModels
import app.talkto.model.CleanupStyle
import app.talkto.model.CleanupStyles
import app.talkto.model.ExportSink
import app.talkto.model.MarkdownExporter
import app.talkto.model.NoteMarkdown
import app.talkto.model.ModelCatalog
import app.talkto.model.OrbLook
import app.talkto.model.OrbStyles
import app.talkto.speech.CleanupPacks
import app.talkto.speech.MicDevices
import app.talkto.speech.ModelStore
import app.talkto.tasks.ReminderScheduler
import app.talkto.tasks.TaskCapture
import app.talkto.ui.meeting.MeetingNeeds
import app.talkto.ui.meeting.needs
import app.talkto.ui.meeting.sizeText
import app.talkto.ui.models.ModelDownloads
import app.talkto.ui.models.onMobileData
import app.talkto.ui.settings.NotetakerWaiting
import app.talkto.ui.settings.SafSink
import app.talkto.ui.settings.SettingsRepository
import app.talkto.ui.settings.clockText
import app.talkto.ui.settings.whenText
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import expo.modules.kotlin.functions.Coroutine
import expo.modules.kotlin.functions.Queues
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.reflect.KMutableProperty0

/** The Settings pages. They get one `settings` event with every value and every line that is worked out from them, and change things here. */
class SettingsModule : Module() {
    @EntryPoint @InstallIn(SingletonComponent::class)
    interface Deps {
        fun settings(): SettingsRepository; fun cleanup(): CleanupService; fun store(): ModelStore
        fun notes(): NoteRepository; fun dictations(): DictationRepository; fun taskCapture(): TaskCapture; fun reminderScheduler(): ReminderScheduler
        fun meetings(): MeetingRepository; fun meetingWork(): MeetingWork; fun meetingModels(): MeetingModels; fun modelDownloads(): ModelDownloads
    }

    companion object {
        /** A test says alarms are not exact: taking the permission away for real stops the app's process. */
        @Volatile var exactForTests: Boolean? = null

        /** Settings of the repository that have a function of their own here, and what is not a setting of these pages at all. */
        val named = setOf("bubbleOn", "cleanupKeySealed", "exportTree", "meetingWhen", "meetingBlocked", "toneTheme", "orbStyle")
        val elsewhere = setOf("bubbleX", "bubbleY", "onboarded", "reminderPermissionAsked", "taskPrefs", "refineStyles")

        /** Every plain value of the repository, by its name there, so none gets a second home. */
        fun simple(settings: SettingsRepository): Map<String, KMutableProperty0<*>> = with(settings) {
            listOf(
                ::toneSensitivity, ::toneShow, ::language, ::orbPalette, ::bubbleSizeDp, ::bubbleTap, ::bubbleMode, ::typeIntoField, ::cleanupOn, ::cleanupStyle, ::cleanupCustom, ::cleanupModel, ::cleanupGpu,
                ::cleanupSource, ::cleanupUrl, ::cleanupServerModel, ::taskCalendar, ::allDayMinute, ::snoozeShort, ::snoozeLong, ::meetingBetter, ::meetingKeepFreeMb, ::meetingLanguage, ::meetingSummaryLanguage,
                ::meetingDetect, ::meetingCalendar, ::meetingPhoneCalls, ::meetingKeepAudio, ::micDeviceId, ::autoTitle, ::micBoost, ::imeColour, ::liveTextSp,
            ).associateBy { it.name }
        }

        @Suppress("UNCHECKED_CAST")
        fun set(settings: SettingsRepository, name: String, v: Any) {
            val p = checkNotNull(simple(settings)[name]) { "no setting called $name" }
            when (p.get()) {
                is Int -> (p as KMutableProperty0<Int>).set((v as Number).toInt())
                is Float -> (p as KMutableProperty0<Float>).set((v as Number).toFloat())
                is Boolean -> (p as KMutableProperty0<Boolean>).set(v as Boolean)
                else -> (p as KMutableProperty0<String>).set(v as String)
            }
        }
    }

    /** For the test that reads what the page is told; on a running app React gives it. */
    internal var testContext: Context? = null
    private val context: Context get() = testContext ?: checkNotNull(appContext.reactContext).applicationContext
    private val deps by lazy { EntryPointAccessors.fromApplication(context, Deps::class.java) }
    private val settings get() = deps.settings()
    private val store get() = deps.store()
    private val feeds = Feeds()
    /** Bumped after every change and whenever the app is in front again: most of this page changes on a system page. */
    private val again = MutableStateFlow(0)
    private fun send() = again.update { it + 1 }

    override fun definition() = ModuleDefinition {
        Name("TalktoSettings")
        Events("settings")
        with(feeds) {
            feed("settings") {
                val missing = combine(needs(deps.meetingModels(), deps.modelDownloads()) { settings.meetingLanguage }, settings.meetingChanges) { n, _ -> n.copy(missing = deps.meetingModels().wanted().filter { !it.installed }) }
                val waiting = combine(deps.meetings().observeUnfinished(), deps.meetingWork().waiting, deps.meetingWork().now) { left, why, now -> NotetakerWaiting(left.size, left.firstNotNullOfOrNull { why[it.id] }, now != null) }
                val changed = merge(settings.theme, settings.toneRules, settings.toneTheme, settings.orb, settings.orbStyle, settings.palette, store.changes, again)
                combine(missing, waiting, changed) { m, w, _ -> state(m, w) }.distinctUntilChanged().flowOn(Dispatchers.Default).collect { sendEvent("settings", it) }
            }
        }
        OnDestroy { feeds.close() }
        OnActivityEntersForeground { send() }

        /** Everything that never changes while the app runs: the themes, colours and looks to pick from. */
        Function("choices") { choices() }
        Function("set") { name: String, v: Any -> change(name, v) }
        Function("theme") { t: Map<String, Any?> ->
            var now = settings.theme.value
            (t["mode"] as? String)?.let { m -> now = now.copy(mode = ThemeMode.valueOf(m)) }
            // a tile also writes its own accent; an accent chip then overrides it
            (t["theme"] as? String)?.let { id -> val picked = AppTheme.of(id); now = now.copy(theme = picked, accent = picked.accent) }
            (t["accent"] as? String)?.let { a -> now = now.copy(accent = Accent.of(a)) }
            (t["dynamicColor"] as? Boolean)?.let { now = now.copy(dynamicColor = it) }
            (t["amoled"] as? Boolean)?.let { now = now.copy(amoled = it) }
            settings.update(now)
        }
        Function("toneTheme") { id: String -> settings.setToneTheme(id) }
        Function("orbStyle") { id: String -> settings.setOrbStyle(id) }
        Function("orb") { speed: Double, glow: Double -> settings.setOrb(speed.toFloat(), glow.toFloat()) }
        Function("meetingWhen") { name: String -> settings.meetingWhen = app.talkto.model.MeetingWhen.valueOf(name); send() }
        Function("unblock") { pkg: String -> settings.meetingBlocked = settings.meetingBlocked - pkg; send() }
        Function("speechBackend") { v: String -> store.speechBackend = v; if (v == "gpu") store.retryGpu(); send() }
        Function("autoProfile") { v: String -> store.autoProfile = v; send() }
        Function("cleanupGpu") { on: Boolean -> settings.cleanupGpu = on; if (on) deps.cleanup().retryGpu(); send() }
        Function("serverKey") { text: String -> settings.cleanupKeySealed = SecretBox.seal(text); send() }
        AsyncFunction("testCleanup") Coroutine { -> withContext(Dispatchers.Default) { deps.cleanup().test().let { it.error ?: it.text } } }

        /** Turns the floating orb on or off. Without the permission to draw over apps it opens that page first and turns it on if it was given. */
        AsyncFunction("bubble") { on: Boolean ->
            when {
                !on -> { settings.bubbleOn = false; BubbleService.stop(context); send() }
                Settings.canDrawOverlays(context) -> { settings.bubbleOn = true; BubbleService.start(context); send() }
                else -> ask(ActivityResultContracts.StartActivityForResult(), Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))) {
                    if (Settings.canDrawOverlays(context)) { settings.bubbleOn = true; BubbleService.start(context) }
                    send()
                }
            }
        }.runOnQueue(Queues.MAIN)

        AsyncFunction("exportFolder") {
            ask(ActivityResultContracts.OpenDocumentTree(), null as Uri?) { uri: Uri? ->
                if (uri != null) {
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    settings.exportTree = uri.toString(); send()
                }
            }
        }.runOnQueue(Queues.MAIN)
        AsyncFunction("exportNotes") Coroutine { -> export { sink -> deps.notes().all().filter { !it.isEmpty && it.trashedAt == null }.onEach { NoteMarkdown.export(it, sink) }.size } }
        AsyncFunction("exportDictations") Coroutine { -> export { sink -> deps.dictations().all().onEach { MarkdownExporter.export(it, sink) }.size } }

        AsyncFunction("runMeetings") Coroutine { -> deps.meetings().unfinished().forEach { deps.meetingWork().runNow(it.id) } }
        /** MB to fetch over mobile data, so the page asks first; 0 on Wi-Fi. */
        Function("meteredMb") { if (onMobileData(context)) deps.meetingModels().wanted().filter { !it.installed }.sumOf { it.mb } else 0 }
        Function("downloadMeetingModels") { deps.modelDownloads().start(deps.meetingModels().wanted().filter { !it.installed }.map { it.packId }) }
        Function("cancelMeetingDownload") { deps.meetingModels().wanted().forEach { deps.modelDownloads().cancel(it.packId) } }
    }

    /** A plain setting from a page, and what has to follow it: reminders move to a new all-day time, a shown orb is started again. */
    internal fun change(name: String, v: Any) {
        set(settings, name, v)
        if (name == "allDayMinute") deps.taskCapture().retimeAllDay()
        if (name.startsWith("bubble") && settings.bubbleOn) { BubbleService.stop(context); BubbleService.start(context) }
        send()
    }

    private fun <I, O> ask(contract: ActivityResultContract<I, O>, input: I, then: (O) -> Unit) {
        val registry = (appContext.currentActivity as ComponentActivity).activityResultRegistry
        var launcher: ActivityResultLauncher<I>? = null
        launcher = registry.register("talkto-settings-${System.nanoTime()}", contract) { out -> launcher?.unregister(); then(out) }
        launcher.launch(input)
    }

    private suspend fun export(what: suspend (ExportSink) -> Int): String? {
        val tree = settings.exportTree.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { withContext(Dispatchers.IO) { what(SafSink(context.contentResolver, Uri.parse(tree))) } }
            .fold({ context.getString(R.string.export_done, it) }, { context.getString(R.string.export_failed, it.message ?: "") })
    }

    internal fun state(needs: MeetingNeeds, waiting: NotetakerWaiting): Map<String, Any?> {
        val c = context
        val s = settings
        val theme = s.theme.value
        val language = s.language
        val overlay = Settings.canDrawOverlays(c)
        val bubbleOn = s.bubbleOn && overlay
        val hears = KeyboardWatch.isEnabled(c)
        val keyboardOn = c.getSystemService(InputMethodManager::class.java).enabledInputMethodList.any { it.packageName == c.packageName }
        val exact = exactForTests ?: deps.reminderScheduler().exact
        val version = runCatching { c.packageManager.getPackageInfo(c.packageName, 0).versionName }.getOrNull().orEmpty()
        val values = simple(s).mapValues { (_, p) -> p.get().let { if (it is Float) it.toDouble() else it } }

        val pick = store.resolve(language)
        val none = pick as? ModelStore.Pick.None
        val cannotHear = none?.reason == ModelStore.Pick.Reason.Language || (none == null && ModelCatalog.find(pick.id)?.speaks(language) == false)
        val languageNote = if (none == null && !cannotHear) null else c.getString(if (none != null && !cannotHear) R.string.voice_no_model else if (language == "bn") R.string.language_bn_note else R.string.language_other_note)

        val model = ModelCatalog.find(store.active(language))
        val backend = store.speechBackend
        val gpuStatus = model?.let { m ->
            val text = if (backend == "cpu") R.string.backend_status_cpu else when (store.gpuCheck(m.id)) {
                ModelStore.GPU_OK -> R.string.backend_status_gpu
                ModelStore.GPU_SLOWER -> if (backend == "gpu") R.string.backend_status_gpu_slow else R.string.backend_status_slower
                ModelStore.GPU_WORDS -> R.string.backend_status_words
                ModelStore.GPU_FAILED -> R.string.backend_status_failed
                ModelStore.GPU_CRASHED -> R.string.backend_status_crashed
                else -> if (m.runner == "sherpa") R.string.backend_status_unchecked else R.string.backend_status_unchecked_kitten
            }
            c.getString(text, if (m.runner == "sherpa") "NNAPI" else "Vulkan")
        }

        val cleanupModel = deps.cleanup().model(CleanupHardware.totalMb)
        val cleanupLine = c.getString(R.string.cleanup_model_line, if (s.cleanupModel == "auto") c.getString(R.string.cleanup_model_auto, cleanupModel.name) else cleanupModel.name) +
            if (store.isInstalled(CleanupPacks.idOf(cleanupModel))) "" else " · " + c.getString(R.string.cleanup_model_missing)

        val wanted = if (s.meetingBetter == "auto") MeetingModels.BIG else s.meetingBetter
        val better = CleanupModels.find(wanted).takeIf { wanted != "off" }

        fun summary(on: Boolean, yes: Int, no: Int) = c.getString(if (on) yes else no)
        val summaries = mapOf(
            "appearance" to theme.theme.label + ", " + c.getString(when (theme.mode) { ThemeMode.System -> R.string.theme_system; ThemeMode.Light -> R.string.theme_light; ThemeMode.Dark -> R.string.theme_dark }),
            "voice" to c.getString(when (language) { "bn" -> R.string.language_bangla; "auto" -> R.string.language_auto; else -> R.string.language_english }) + (model?.let { ", ${it.name}" } ?: ""),
            "emotion" to summary(s.toneShow, R.string.summary_on, R.string.summary_off) + ", " + s.toneSensitivity,
            "cleanup" to summary(s.cleanupOn, R.string.summary_on, R.string.summary_off),
            "bubble" to summary(bubbleOn, R.string.summary_bubble_on, R.string.summary_bubble_off),
            "keyboard" to summary(keyboardOn, R.string.summary_keyboard_on, R.string.summary_keyboard_off),
            "notetaker" to c.getString(whenText(s.meetingWhen)),
            "tasks" to clockText(s.allDayMinute) + ", " + summary(exact, R.string.summary_exact_on, R.string.summary_exact_off),
            "privacy" to c.getString(R.string.summary_privacy),
            "about" to version,
        )
        val tree = s.exportTree
        return mapOf(
            "values" to values,
            "summaries" to summaries,
            "theme" to mapOf("mode" to theme.mode.name, "theme" to theme.theme.id, "accent" to theme.accent.id, "dynamicColor" to (theme.dynamicColor && Build.VERSION.SDK_INT >= 31), "amoled" to theme.amoled),
            "toneTheme" to s.toneTheme.value,
            "orbStyle" to s.orbStyle.value,
            "orb" to mapOf("speed" to s.orb.value.speed.toDouble(), "glow" to s.orb.value.glow.toDouble()),
            "dynamicAvailable" to (Build.VERSION.SDK_INT >= 31),
            "speechBackend" to backend, "autoProfile" to store.autoProfile, "gpuStatus" to gpuStatus, "languageNote" to languageNote,
            "microphones" to MicDevices.list(c).map { mapOf("id" to it.id, "label" to MicDevices.label(it)) },
            "bubbleOn" to bubbleOn, "overlayAllowed" to overlay, "keyboardOn" to keyboardOn, "accessibilityOn" to hears,
            "batteryExempt" to c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName),
            "exactAlarms" to exact, "version" to version,
            "cleanup" to mapOf("modelLine" to cleanupLine, "hasKey" to (SecretBox.open(s.cleanupKeySealed).isNotEmpty()), "gpuBlocked" to (deps.cleanup().gpuBlocked && !s.cleanupGpu)),
            "meeting" to mapOf(
                "when" to s.meetingWhen.name,
                "waiting" to if (waiting.count == 0) null else mapOf("working" to waiting.working, "why" to c.getString(if (waiting.working) R.string.meeting_working else waitLine(waiting.why))),
                "missing" to needs.missing.map { mapOf("name" to it.name, "job" to c.getString(it.job), "size" to sizeText(it.mb)) },
                "missingSize" to sizeText(needs.missing.sumOf { it.mb }),
                "progress" to needs.progress?.toDouble(),
                "error" to needs.error?.let { c.getString(R.string.meeting_download_failed, it) },
                "betterMissing" to better?.takeIf { !store.isInstalled(CleanupPacks.idOf(it)) }?.let { c.getString(R.string.meeting_set_not_there, it.name) },
                "betterTooBig" to better?.takeIf { !deps.meetingModels().fits(it) }?.let { c.getString(R.string.meeting_set_never_fits, it.name) },
                "keepFree" to listOf(512, 1024, 1536, 2048, 3072).filter { it <= CleanupHardware.totalMb / 2 }.map { mapOf("mb" to it, "label" to if (it % 1024 == 0) "${it / 1024} GB" else "%.1f GB".format(it / 1024f)) },
                "blocked" to s.meetingBlocked.sorted().map { mapOf("pkg" to it, "name" to appName(it)) },
                "calendar" to (s.meetingCalendar && c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED),
                "detectorOn" to (hears || bubbleOn),
                // Android gives silence during a call without the accessibility service
                "callsHeard" to hears,
            ),
            "exportFolder" to if (tree.isEmpty()) null else Uri.parse(tree).lastPathSegment?.substringAfterLast(':').orEmpty().ifEmpty { tree },
        )
    }

    private fun waitLine(why: app.talkto.model.MeetingWait?): Int = when (why) {
        null -> R.string.meeting_wait_soon
        app.talkto.model.MeetingWait.Recording -> R.string.meeting_wait_recording
        app.talkto.model.MeetingWait.Call -> R.string.meeting_wait_call
        app.talkto.model.MeetingWait.Memory -> R.string.meeting_wait_memory
        app.talkto.model.MeetingWait.Hot -> R.string.meeting_wait_hot
        app.talkto.model.MeetingWait.Battery -> R.string.meeting_wait_battery
        app.talkto.model.MeetingWait.Charger -> R.string.meeting_wait_charger
        app.talkto.model.MeetingWait.TooBig -> R.string.meeting_wait_too_big
        app.talkto.model.MeetingWait.Asked -> R.string.meeting_wait_asked
    }

    private fun appName(pkg: String): String = context.packageManager.let { pm -> runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg) }

    private fun choices(): Map<String, Any> {
        fun hex(c: Color) = "#%06X".format(c.toArgb() and 0xFFFFFF)
        fun tile(r: Ramp) = mapOf("ground" to hex(r.n1), "line" to hex(r.n6), "quiet" to hex(r.n8), "text" to hex(r.n9))
        return mapOf(
            "themes" to AppTheme.entries.map { mapOf("id" to it.id, "label" to it.label, "accent" to hex(it.accent.seed), "dark" to tile(it.ramp(true)), "light" to tile(it.ramp(false))) },
            "accents" to Accent.entries.map { mapOf("id" to it.id, "label" to it.label, "seed" to hex(it.seed)) },
            "palettes" to OrbLook.palettes.map { mapOf("id" to it.id, "name" to it.name, "color" to hex(Color(it.a.r, it.a.g, it.a.b))) },
            "orbStyles" to OrbStyles.all.map { mapOf("id" to it.id, "name" to it.name) },
            "cleanupStyles" to CleanupStyles.all.map { mapOf("id" to CleanupStyles.id(it.style), "name" to it.name, "short" to it.short, "custom" to (it.style == CleanupStyle.Custom)) },
            "betterModels" to MeetingModels.SUMMARY.mapNotNull { CleanupModels.find(it) }.map { mapOf("id" to it.id, "name" to it.name) },
            "snoozeShort" to SettingsRepository.SNOOZE_SHORT, "snoozeLong" to SettingsRepository.SNOOZE_LONG,
            "bubbleMin" to SettingsRepository.BUBBLE_MIN_DP, "bubbleMax" to SettingsRepository.BUBBLE_MAX_DP,
        )
    }
}
