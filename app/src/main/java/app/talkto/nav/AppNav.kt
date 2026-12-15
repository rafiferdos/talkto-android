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
import app.talkto.ui.home.EditLabelsScreen
import app.talkto.ui.home.HomeRoute
import app.talkto.ui.models.ModelsScreen
import app.talkto.ui.voice.VoiceHost
import app.talkto.ui.voice.rememberVoiceStarter

object Routes {
    const val HOME = "home"
    const val LABELS = "labels/edit"
    const val MODELS = "models"
    const val NOTE = "note/{id}?kind={kind}&label={label}"
    fun note(id: Long) = "note/$id"
    fun newNote(kind: String, label: String?) = "note/0?kind=$kind&label=${Uri.encode(label.orEmpty())}"
}

@Composable
fun AppNav() {
    val nav = rememberNavController()
    val startVoice = rememberVoiceStarter()
    Box(Modifier.fillMaxSize()) {
    NavHost(nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeRoute(
                onOpenNote = { nav.navigate(Routes.note(it)) },
                onNewNote = { kind, label -> nav.navigate(Routes.newNote(kind.name, label)) },
                onEditLabels = { nav.navigate(Routes.LABELS) },
                onVoice = startVoice,
                onModels = { nav.navigate(Routes.MODELS) },
            )
        }
        composable(Routes.LABELS) { EditLabelsScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.MODELS) { ModelsScreen(onBack = { nav.popBackStack() }) }
        composable(
            Routes.NOTE,
            arguments = listOf(
                navArgument("id") { type = NavType.LongType },
                navArgument("kind") { type = NavType.StringType; defaultValue = "Text" },
                navArgument("label") { type = NavType.StringType; defaultValue = "" },
            ),
        ) {
            EditorScreen(onBack = { nav.popBackStack() })
        }
    }
    VoiceHost(onOpenNote = { nav.navigate(Routes.note(it)) }, onOpenModels = { nav.navigate(Routes.MODELS) }, modifier = Modifier.align(Alignment.BottomCenter))
    }
}
