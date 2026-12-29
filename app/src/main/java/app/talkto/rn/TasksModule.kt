package app.talkto.rn

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import app.talkto.R
import app.talkto.data.TaskRepository
import app.talkto.model.Command
import app.talkto.model.EditOp
import app.talkto.model.FileStore
import app.talkto.model.TaskBoard
import app.talkto.model.TaskMatch
import app.talkto.model.TaskView
import app.talkto.model.WhenParser
import app.talkto.tasks.ReminderScheduler
import app.talkto.tasks.TaskCapture
import app.talkto.ui.settings.SettingsRepository
import app.talkto.ui.tasks.attachImage
import app.talkto.ui.tasks.calendarAllowed
import app.talkto.ui.tasks.calendarEvents
import app.talkto.voice.Origin
import app.talkto.voice.VoiceController
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import expo.modules.kotlin.functions.Coroutine
import expo.modules.kotlin.functions.Queues
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * The Tasks page. It gets one `tasks` event with everything the open page shows ([tasksPage]), so no rule about dates or order lives in JavaScript,
 * and asks for every change here; each goes through [TaskCapture], so the alarm follows.
 */
class TasksModule : Module() {
    @EntryPoint @InstallIn(SingletonComponent::class)
    interface Deps {
        fun taskCapture(): TaskCapture; fun taskRepo(): TaskRepository; fun reminderScheduler(): ReminderScheduler
        fun voiceController(): VoiceController; fun settings(): SettingsRepository; fun files(): FileStore
    }

    /** A test says the permissions are missing: taking the alarm permission away for real stops the app's process. */
    companion object { @Volatile var missingForTests: Boolean? = null }

    private val context get() = checkNotNull(appContext.reactContext).applicationContext
    private val deps by lazy { EntryPointAccessors.fromApplication(context, Deps::class.java) }
    private val capture get() = deps.taskCapture()
    private val repo get() = deps.taskRepo()
    private val settings get() = deps.settings()
    private val feeds = Feeds()
    /** Bumped when something the flows do not watch changes (calendar, permission seen). */
    private val again = MutableStateFlow(0)
    /** What a change number stands for. The last few are enough: an Undo strip is gone after seconds. */
    private val changes = LinkedHashMap<Int, TaskCapture.Change>()
    private val statuses = StatusText()
    private var serial = 0

    @Synchronized private fun keep(c: TaskCapture.Change): Int {
        changes[++serial] = c
        while (changes.size > 8) changes.remove(changes.keys.first())
        return serial
    }

    private suspend fun board() = repo.board().copy(prefs = settings.taskPrefs)
    private suspend fun task(id: Long) = repo.get(id)

    override fun definition() = ModuleDefinition {
        Name("TalktoTasks")
        Events("tasks")
        with(feeds) {
            feed("tasks") {
                val clock = flow { while (true) { emit(System.currentTimeMillis()); delay(30_000) } }
                combine(repo.observeBoard(), settings.taskPrefsFlow, capture.view, capture.status, combine(clock, again) { t, n -> t to n }) { b, prefs, view, status, _ ->
                    val now = ZonedDateTime.now()
                    val board = b.copy(prefs = prefs)
                    named = board
                    val events = if (view == TaskView.Upcoming && settings.taskCalendar && calendarAllowed(context)) calendarEvents(context, now.toLocalDate(), now.zone) else null
                    tasksPage(context, board, view, now, events) + mapOf(
                        "status" to statuses.of(context, status, ::keep),
                        "exactAlarms" to deps.reminderScheduler().exact, "permissionExplained" to settings.reminderPermissionAsked,
                        "permissionMissing" to (missingForTests ?: !(notificationsAllowed() && deps.reminderScheduler().exact)),
                    )
                }.distinctUntilChanged().flowOn(Dispatchers.Default).collect { sendEvent("tasks", it) }
            }
        }
        OnDestroy { feeds.close() }

        /** A recording or a status that waited while the page was closed shows when it opens. */
        Function("open") { again.update { it + 1 } }
        Function("go") { key: String -> capture.go(viewOf(key)) }

        Function("read") { text: String -> read(text, named) }
        Function("marks") { text: String -> marks(text, named) }
        AsyncFunction("add") Coroutine { text: String -> if (text.isNotBlank()) capture.add(text.trim(), plain = true); Unit }

        Function("speak") { capture.commentFor = null; deps.voiceController().requestStart(origin = Origin.Tasks) }
        Function("speakComment") { id: Double -> capture.commentFor = id.toLong(); deps.voiceController().requestStart(origin = Origin.Tasks) }

        AsyncFunction("tick") Coroutine { id: Double, done: Boolean -> task(id.toLong())?.let { keep(capture.setDone(it, done)) } ?: -1 }
        /** [to] is "today", "saturday", "next monday" (next week) or a picked "yyyy-mm-dd". */
        AsyncFunction("reschedule") Coroutine { id: Double, to: String ->
            val due = dueOf(to, ZonedDateTime.now())
            val t = task(id.toLong())
            if (t != null && due != null) keep(capture.reschedule(t, due)) else -1
        }
        AsyncFunction("remove") Coroutine { id: Double -> keep(capture.delete(id.toLong())) }
        AsyncFunction("revert") Coroutine { change: Int -> synchronized(this@TasksModule) { changes.remove(change) }?.let { capture.revert(it) }; Unit }
        AsyncFunction("dismiss") { capture.clear() }
        AsyncFunction("choose") Coroutine { id: Double ->
            val p = statuses.pending
            val t = p?.candidates?.firstOrNull { it.id == id.toLong() }
            if (p != null && t != null) { statuses.pending = null; capture.choose(p, t) }
            Unit
        }
        AsyncFunction("addAsNew") Coroutine { -> statuses.pending?.let { statuses.pending = null; capture.addAsNew(it) }; Unit }

        AsyncFunction("move") Coroutine { id: Double, by: Int -> capture.move(id.toLong(), by) }
        AsyncFunction("toSection") Coroutine { id: Double, section: Double? -> task(id.toLong())?.let { capture.save(it.copy(sectionId = section?.toLong())) }; Unit }

        AsyncFunction("detail") Coroutine { id: Double -> taskDetail(context, board(), id.toLong(), deps.files()) }
        /** A day as the sheet says it: "today", "tomorrow" and picked days are one string, "yyyy-mm-dd". */
        Function("dayLabel") { day: String -> dayLabel(day) }
        Function("repeatOf") { text: String -> WhenParser.parse(text, ZonedDateTime.now())?.let { d -> d.repeat?.let { mapOf("repeat" to it, "fromDone" to d.fromDone) } } }
        AsyncFunction("save") Coroutine { detail: Map<String, Any?> -> saveDetail(detail) }
        AsyncFunction("comment") Coroutine { id: Double, text: String -> capture.comment(id.toLong(), text) }
        AsyncFunction("attach") { id: Double, text: String ->
            val registry = (appContext.currentActivity as ComponentActivity).activityResultRegistry
            var launcher: ActivityResultLauncher<PickVisualMediaRequest>? = null
            launcher = registry.register("talkto-task-picture-${System.nanoTime()}", ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
                launcher?.unregister()
                if (uri != null) appContext.backgroundCoroutineScope.launch {
                    attachImage(context, deps.files(), uri)?.let { capture.comment(id.toLong(), text.ifBlank { context.getString(R.string.task_comment_image) }, filePath = it) }
                }
            }
            launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }.runOnQueue(Queues.MAIN)
        AsyncFunction("removeComment") Coroutine { id: Double -> capture.deleteComment(id.toLong()) }
        AsyncFunction("duplicate") Coroutine { id: Double -> task(id.toLong())?.let { capture.run(Command.Edit(EditOp.Duplicate, it.title, TaskMatch.Result.Match(it))) }; Unit }

        AsyncFunction("org") Coroutine { name: String, args: List<String?> -> capture.run(orgOf(name, args, ZonedDateTime.now())); Unit }
        AsyncFunction("sort") { key: String -> prefs { it.copy(sort = it.sort + (capture.view.value.key to key)) } }
        AsyncFunction("group") { key: String -> prefs { it.copy(group = it.group + (capture.view.value.key to key)) } }
        AsyncFunction("goal") { what: String, n: Int ->
            prefs { p ->
                val k = p.karma
                p.copy(karma = when (what) {
                    "daily" -> k.copy(dailyGoal = n.coerceAtLeast(1)); "weekly" -> k.copy(weeklyGoal = n.coerceAtLeast(1)); "vacation" -> k.copy(vacation = n != 0)
                    "dayOff" -> k.copy(daysOff = if (n in k.daysOff) k.daysOff - n else k.daysOff + n); else -> error(what)
                })
            }
        }
        Function("calendar") { on: Boolean -> settings.taskCalendar = on; again.update { it + 1 } }
        Function("askExactAlarms") {
            if (android.os.Build.VERSION.SDK_INT >= 31) context.startActivity(
                android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        Function("explained") { settings.reminderPermissionAsked = true; again.update { it + 1 } }
    }

    private fun prefs(change: (app.talkto.model.TaskPrefs) -> app.talkto.model.TaskPrefs) { settings.taskPrefs = change(settings.taskPrefs) }

    /** The names quick add knows. Typing asks for them on every letter, so they are read once for each board. */
    @Volatile private var named: TaskBoard = TaskBoard()

    private suspend fun saveDetail(d: Map<String, Any?>): Map<String, Any?> {
        val id = (d["id"] as Number).toLong()
        val old = task(id) ?: return mapOf("askReminders" to false)
        val saved = capture.save(edited(old, d, ZoneId.systemDefault()))
        val subs = subtasksOf(d)
        val kept = subs.map { it.id }.toSet()
        board().subtasks(saved.id).filter { it.id !in kept }.forEach { capture.delete(it.id) }
        subs.filter { it.title.isNotBlank() }.forEach { s ->
            capture.save((board().task(s.id) ?: s).copy(title = s.title.trim(), doneAt = s.doneAt, sort = s.sort, parentId = saved.id, projectId = saved.projectId, sectionId = saved.sectionId))
        }
        return mapOf("askReminders" to (saved.hasReminder && !old.hasReminder && !settings.reminderPermissionAsked && !(notificationsAllowed() && deps.reminderScheduler().exact)))
    }

    private fun notificationsAllowed() = android.os.Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
}
