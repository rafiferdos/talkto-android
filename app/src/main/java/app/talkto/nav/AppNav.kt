package app.talkto.nav

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.talkto.ui.editor.EditorScreen
import app.talkto.ui.history.HistoryScreen
import app.talkto.ui.history.WordListScreen
import app.talkto.ui.home.EditLabelsScreen
import app.talkto.ui.home.HomeRoute
import app.talkto.ui.live.LiveScreen
import app.talkto.ui.models.ModelsScreen
import app.talkto.ui.settings.SettingsScreen
import app.talkto.ui.voice.VoiceHost
import app.talkto.ui.voice.VoiceViewModel
import app.talkto.voice.VoiceState
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.currentBackStackEntryAsState
import app.talkto.ui.voice.rememberVoiceStarter
import kotlinx.coroutines.launch
import app.talkto.R

object Routes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val LABELS = "labels/edit"
    const val MODELS = "models"
    const val SETTINGS = "settings?page={page}"
    fun settings(page: String = "") = "settings?page=$page"
    const val HISTORY = "history"
    const val WORDS = "words"
    const val LIVE = "live"
    const val MEETINGS = "meetings"
    const val MEETING = "meeting/{id}"
    fun meeting(id: Long) = "meeting/$id"
    const val TASKS = "tasks?open={open}"
    fun tasks(open: Long = 0) = "tasks?open=$open"
    const val NOTE = "note/{id}?kind={kind}&label={label}"
    fun note(id: Long) = "note/$id"
    fun newNote(kind: String, label: String?) = "note/0?kind=$kind&label=${Uri.encode(label.orEmpty())}"
}

@Composable
fun AppNav(
    request: app.talkto.LaunchRequest? = null,
    onRequestHandled: () -> Unit = {},
    /** The first page, when the pages are one view inside the React Native window: Back from it calls [onExit]. */
    start: String? = null,
    onExit: () -> Unit = {},
    /** Takes a route whose page lives in React Native now. */
    elsewhere: (String) -> Boolean = { false },
) {
    val nav = rememberNavController()
    // two quick taps on a back button must not pop the start page too: that leaves an empty window
    // [elsewhere] takes the pages that live in React Native now; the rest open here
    fun go(route: String, options: androidx.navigation.NavOptionsBuilder.() -> Unit = {}) { if (!elsewhere(route)) nav.navigate(route, options) }
    val back = { if (nav.previousBackStackEntry != null) nav.popBackStack() else onExit(); Unit }
    val startVoice = rememberVoiceStarter()
    val voice: VoiceViewModel = hiltViewModel()
    val voiceState by voice.state.collectAsStateWithLifecycle()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    val onLive = route == Routes.LIVE
    val recording = voiceState is VoiceState.Recording
    // The Tasks page records for itself: its words go to a compact panel there, never to the live page.
    val forTasks by voice.origin.collectAsStateWithLifecycle()
    val tasksRecording = forTasks == app.talkto.voice.Origin.Tasks
    val makeTasks: app.talkto.tasks.MakeTasksViewModel = hiltViewModel()
    val appContext = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Recording starts the live page, whoever started it (button, tile, notification tap). Going back keeps recording; the card on the screen behind returns here.
    androidx.compose.runtime.LaunchedEffect(recording) { if (recording && !onLive && !tasksRecording) go(Routes.LIVE) { launchSingleTop = true } }
    androidx.compose.runtime.LaunchedEffect(request) {
        when (request) {
            // Already recording (the bubble, the notification): show the recording instead of starting another.
            is app.talkto.LaunchRequest.StartVoice -> { if (voice.state.value is VoiceState.Recording || voice.state.value is VoiceState.Transcribing) go(Routes.LIVE) { launchSingleTop = true } else startVoice(); onRequestHandled() }
            is app.talkto.LaunchRequest.ShowLive -> {
                if (voice.state.value is VoiceState.Recording || voice.state.value is VoiceState.Transcribing) go(if (voice.origin.value == app.talkto.voice.Origin.Tasks) Routes.tasks() else Routes.LIVE) { launchSingleTop = true }
                onRequestHandled()
            }
            is app.talkto.LaunchRequest.OpenTask -> { go(Routes.tasks(request.id)) { launchSingleTop = true }; onRequestHandled() }
            is app.talkto.LaunchRequest.OpenMeeting -> { go(if (request.id == 0L) Routes.MEETINGS else Routes.meeting(request.id)) { launchSingleTop = true }; onRequestHandled() }
            is app.talkto.LaunchRequest.OpenNote -> { go(Routes.note(request.id)); onRequestHandled() }
            null -> Unit
        }
    }
    Box(Modifier.fillMaxSize()) {
    val settings = hiltViewModel<app.talkto.ui.settings.SettingsViewModel>().settings
    // Notes and the live page grow out of the place that was tapped (the row, the orb) and shrink back into it; other screens glide a little and fade.
    // Everything is a scale, a shift or a fade, so the GPU does it. Reduced motion keeps only the fade.
    val reduced = app.talkto.design.LocalReducedMotion.current
    val ms = 260
    val touched = androidx.compose.runtime.remember { TouchedAt() }
    fun grows(route: String?) = !reduced && (route == Routes.LIVE || route == Routes.NOTE || route == Routes.MEETING || route == Routes.MEETINGS)
    NavHost(
        nav, startDestination = start ?: if (settings.onboarded) Routes.HOME else Routes.ONBOARDING,
        modifier = Modifier.pointerInput(Unit) {
            awaitPointerEventScope { while (true) { val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial); if (e.type == androidx.compose.ui.input.pointer.PointerEventType.Press) touched.at(e.changes.first().position, size) } }
        },
        enterTransition = {
            if (grows(targetState.destination.route)) scaleIn(spring(0.9f, 420f), 0.80f, touched.keep(targetState.destination.route)) + fadeIn(tween(160))
            else (if (reduced) EnterTransition.None else slideInHorizontally(tween(ms)) { it / 10 }) + fadeIn(tween(ms))
        },
        exitTransition = {
            if (grows(targetState.destination.route)) fadeOut(tween(ms))
            else (if (reduced) ExitTransition.None else slideOutHorizontally(tween(ms)) { -it / 14 }) + fadeOut(tween(ms * 3 / 4))
        },
        popEnterTransition = {
            if (grows(initialState.destination.route)) fadeIn(tween(ms))
            else (if (reduced) EnterTransition.None else slideInHorizontally(tween(ms)) { -it / 14 }) + fadeIn(tween(ms))
        },
        popExitTransition = {
            if (grows(initialState.destination.route)) scaleOut(tween(ms), 0.80f, touched.of(initialState.destination.route)) + fadeOut(tween(ms * 3 / 4))
            else (if (reduced) ExitTransition.None else slideOutHorizontally(tween(ms)) { it / 10 }) + fadeOut(tween(ms * 3 / 4))
        },
    ) {
        composable(Routes.ONBOARDING) { app.talkto.ui.onboarding.OnboardingScreen(onDone = { go(Routes.HOME) { popUpTo(Routes.ONBOARDING) { inclusive = true } } }) }
        composable("${Routes.HOME}?search={search}", listOf(androidx.navigation.navArgument("search") { defaultValue = "" })) { entry ->
            HomeRoute(
                searching = entry.arguments?.getString("search") == "1",
                onSearchClosed = { back() },
                onOpenNote = { go(Routes.note(it)) },
                onNewNote = { kind, label -> go(Routes.newNote(kind.name, label)) },
                onEditLabels = { go(Routes.LABELS) },
                onVoice = { startVoice() },
                onModels = { go(Routes.MODELS) },
                onSettings = { go(Routes.settings()) },
                onHistory = { go(Routes.HISTORY) },
                onWords = { go(Routes.WORDS) },
                onTasks = { go(Routes.tasks()) { launchSingleTop = true } },
                onMeetings = { go(Routes.MEETINGS) { launchSingleTop = true } },
            )
        }
        composable(Routes.LIVE) {
            LiveScreen(
                onClose = { back() },
                onOpenNote = { id, appended ->
                    // After continuing a note by voice, replace the (now stale) editor under the live page with a fresh one.
                    if (appended) nav.popBackStack(Routes.NOTE, inclusive = true)
                    go(Routes.note(id)) { popUpTo(Routes.LIVE) { inclusive = true } }
                },
                onModels = { go(Routes.MODELS) },
            )
        }
        composable(
            Routes.TASKS,
            arguments = listOf(navArgument("open") { type = NavType.LongType; defaultValue = 0L }),
        ) { entry ->
            app.talkto.ui.tasks.TasksRoute(onBack = { back() }, openTask = entry.arguments?.getLong("open") ?: 0L)
        }
        composable(Routes.MEETINGS) { app.talkto.ui.meeting.MeetingsScreen(onBack = { back() }, onOpen = { go(Routes.meeting(it)) { launchSingleTop = true } }, onSettings = { go(Routes.settings("notetaker")) }, onModels = { go(Routes.MODELS) }) }
        composable(Routes.MEETING, arguments = listOf(navArgument("id") { type = NavType.LongType })) { app.talkto.ui.meeting.MeetingScreen(onBack = { back() }, onModels = { go(Routes.MODELS) }) }
        composable(Routes.LABELS) { EditLabelsScreen(onBack = { back() }) }
        composable(Routes.HISTORY) { HistoryScreen(onBack = { back() }, onSettings = { go(Routes.settings()) }) }
        composable(Routes.WORDS) { WordListScreen(onBack = { back() }) }
        composable(Routes.SETTINGS, arguments = listOf(navArgument("page") { type = NavType.StringType; defaultValue = "" })) { e -> SettingsScreen(onBack = { back() }, onModels = { go(Routes.MODELS) }, open = e.arguments?.getString("page")?.ifEmpty { null }) }
        composable(Routes.MODELS) { ModelsScreen(onBack = { back() }) }
        composable(
            Routes.NOTE,
            arguments = listOf(
                navArgument("id") { type = NavType.LongType },
                navArgument("kind") { type = NavType.StringType; defaultValue = "Text" },
                navArgument("label") { type = NavType.StringType; defaultValue = "" },
            ),
        ) {
            EditorScreen(onBack = { back() }, onVoice = { id -> startVoice.append(id) }, onSettings = { go(Routes.settings()) }, onMakeTasks = { text ->
                scope.launch {
                    val made = makeTasks.make(text)
                    if (made is app.talkto.tasks.TaskCapture.Status.Added) go(Routes.tasks()) { launchSingleTop = true }
                    else android.widget.Toast.makeText(appContext, R.string.editor_make_tasks_none, android.widget.Toast.LENGTH_SHORT).show()
                }
            })
        }
    }
    VoiceHost(onOpenNote = { go(Routes.note(it)) }, onOpenModels = { go(Routes.MODELS) }, modifier = Modifier.align(Alignment.BottomCenter), onLivePage = onLive || (tasksRecording && route?.startsWith("tasks") == true), onOpenLive = { go(if (tasksRecording) Routes.tasks() else Routes.LIVE) { launchSingleTop = true } })
    }
}

/** Where the last tap was, as a share of the screen. [keep] fixes it for the page being opened, each page its own, so closing one goes back to where it was opened from whatever was tapped or opened since. */
private class TouchedAt {
    private var last = TransformOrigin.Center
    private val opened = HashMap<String?, TransformOrigin>()
    fun at(p: androidx.compose.ui.geometry.Offset, size: androidx.compose.ui.unit.IntSize) { if (size.width > 0 && size.height > 0) last = TransformOrigin(p.x / size.width, p.y / size.height) }
    fun keep(page: String?) = last.also { opened[page] = it }
    fun of(page: String?) = opened[page] ?: TransformOrigin.Center
}
