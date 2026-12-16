package app.talkto.nav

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
    const val SETTINGS = "settings"
    const val HISTORY = "history"
    const val WORDS = "words"
    const val LIVE = "live"
    const val TASKS = "tasks?open={open}"
    fun tasks(open: Long = 0) = "tasks?open=$open"
    const val NOTE = "note/{id}?kind={kind}&label={label}"
    fun note(id: Long) = "note/$id"
    fun newNote(kind: String, label: String?) = "note/0?kind=$kind&label=${Uri.encode(label.orEmpty())}"
}

@Composable
fun AppNav(request: app.talkto.LaunchRequest? = null, onRequestHandled: () -> Unit = {}) {
    val nav = rememberNavController()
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
    androidx.compose.runtime.LaunchedEffect(recording) { if (recording && !onLive && !tasksRecording) nav.navigate(Routes.LIVE) { launchSingleTop = true } }
    androidx.compose.runtime.LaunchedEffect(request) {
        when (request) {
            // Already recording (the bubble, the notification): show the recording instead of starting another.
            is app.talkto.LaunchRequest.StartVoice -> { if (voice.state.value is VoiceState.Recording || voice.state.value is VoiceState.Transcribing) nav.navigate(Routes.LIVE) { launchSingleTop = true } else startVoice(); onRequestHandled() }
            is app.talkto.LaunchRequest.ShowLive -> {
                if (voice.state.value is VoiceState.Recording || voice.state.value is VoiceState.Transcribing) nav.navigate(if (voice.origin.value == app.talkto.voice.Origin.Tasks) Routes.tasks() else Routes.LIVE) { launchSingleTop = true }
                onRequestHandled()
            }
            is app.talkto.LaunchRequest.OpenTask -> { nav.navigate(Routes.tasks(request.id)) { launchSingleTop = true }; onRequestHandled() }
            is app.talkto.LaunchRequest.OpenNote -> { nav.navigate(Routes.note(request.id)); onRequestHandled() }
            null -> Unit
        }
    }
    Box(Modifier.fillMaxSize()) {
    val settings = hiltViewModel<app.talkto.ui.settings.SettingsViewModel>().settings
    // Screens glide a tenth of their width and fade (shared axis), the live page rises from below; reduced motion keeps only the fade.
    val reduced = app.talkto.design.LocalReducedMotion.current
    val ms = 260
    NavHost(
        nav, startDestination = if (settings.onboarded) Routes.HOME else Routes.ONBOARDING,
        enterTransition = {
            if (targetState.destination.route == Routes.LIVE && !reduced) androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(ms)) { it / 6 } + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(ms))
            else (if (reduced) androidx.compose.animation.EnterTransition.None else androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(ms)) { it / 10 }) + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(ms))
        },
        exitTransition = { (if (reduced) androidx.compose.animation.ExitTransition.None else androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(ms)) { -it / 14 }) + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(ms * 3 / 4)) },
        popEnterTransition = { (if (reduced) androidx.compose.animation.EnterTransition.None else androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(ms)) { -it / 14 }) + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(ms)) },
        popExitTransition = {
            if (initialState.destination.route == Routes.LIVE && !reduced) androidx.compose.animation.slideOutVertically(androidx.compose.animation.core.tween(ms)) { it / 6 } + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(ms))
            else (if (reduced) androidx.compose.animation.ExitTransition.None else androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(ms)) { it / 10 }) + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(ms * 3 / 4))
        },
    ) {
        composable(Routes.ONBOARDING) { app.talkto.ui.onboarding.OnboardingScreen(onDone = { nav.navigate(Routes.HOME) { popUpTo(Routes.ONBOARDING) { inclusive = true } } }) }
        composable(Routes.HOME) {
            HomeRoute(
                onOpenNote = { nav.navigate(Routes.note(it)) },
                onNewNote = { kind, label -> nav.navigate(Routes.newNote(kind.name, label)) },
                onEditLabels = { nav.navigate(Routes.LABELS) },
                onVoice = { startVoice() },
                onModels = { nav.navigate(Routes.MODELS) },
                onSettings = { nav.navigate(Routes.SETTINGS) },
                onHistory = { nav.navigate(Routes.HISTORY) },
                onWords = { nav.navigate(Routes.WORDS) },
                onTasks = { nav.navigate(Routes.tasks()) { launchSingleTop = true } },
            )
        }
        composable(Routes.LIVE) {
            LiveScreen(
                onClose = { nav.popBackStack() },
                onOpenNote = { id, appended ->
                    // After continuing a note by voice, replace the (now stale) editor under the live page with a fresh one.
                    if (appended) nav.popBackStack(Routes.NOTE, inclusive = true)
                    nav.navigate(Routes.note(id)) { popUpTo(Routes.LIVE) { inclusive = true } }
                },
                onModels = { nav.navigate(Routes.MODELS) },
            )
        }
        composable(
            Routes.TASKS,
            arguments = listOf(navArgument("open") { type = NavType.LongType; defaultValue = 0L }),
        ) { entry ->
            app.talkto.ui.tasks.TasksRoute(onBack = { nav.popBackStack() }, openTask = entry.arguments?.getLong("open") ?: 0L)
        }
        composable(Routes.LABELS) { EditLabelsScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.HISTORY) { HistoryScreen(onBack = { nav.popBackStack() }, onSettings = { nav.navigate(Routes.SETTINGS) }) }
        composable(Routes.WORDS) { WordListScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.SETTINGS) { SettingsScreen(onBack = { nav.popBackStack() }, onModels = { nav.navigate(Routes.MODELS) }) }
        composable(Routes.MODELS) { ModelsScreen(onBack = { nav.popBackStack() }) }
        composable(
            Routes.NOTE,
            arguments = listOf(
                navArgument("id") { type = NavType.LongType },
                navArgument("kind") { type = NavType.StringType; defaultValue = "Text" },
                navArgument("label") { type = NavType.StringType; defaultValue = "" },
            ),
        ) {
            EditorScreen(onBack = { nav.popBackStack() }, onVoice = { id -> startVoice.append(id) }, onSettings = { nav.navigate(Routes.SETTINGS) }, onMakeTasks = { text ->
                scope.launch {
                    val made = makeTasks.make(text)
                    if (made is app.talkto.tasks.TaskCapture.Status.Added) nav.navigate(Routes.tasks()) { launchSingleTop = true }
                    else android.widget.Toast.makeText(appContext, R.string.editor_make_tasks_none, android.widget.Toast.LENGTH_SHORT).show()
                }
            })
        }
    }
    VoiceHost(onOpenNote = { nav.navigate(Routes.note(it)) }, onOpenModels = { nav.navigate(Routes.MODELS) }, modifier = Modifier.align(Alignment.BottomCenter), onLivePage = onLive || (tasksRecording && route?.startsWith("tasks") == true), onOpenLive = { nav.navigate(if (tasksRecording) Routes.tasks() else Routes.LIVE) { launchSingleTop = true } })
    }
}
