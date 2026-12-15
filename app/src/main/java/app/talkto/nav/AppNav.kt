package app.talkto.nav

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.talkto.ui.editor.EditorScreen
import app.talkto.ui.home.EditLabelsScreen
import app.talkto.ui.home.HomeRoute

object Routes {
    const val HOME = "home"
    const val LABELS = "labels/edit"
    const val NOTE = "note/{id}?kind={kind}&label={label}"
    fun note(id: Long) = "note/$id"
    fun newNote(kind: String, label: String?) = "note/0?kind=$kind&label=${Uri.encode(label.orEmpty())}"
}

@Composable
fun AppNav() {
    val nav = rememberNavController()
    NavHost(nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeRoute(
                onOpenNote = { nav.navigate(Routes.note(it)) },
                onNewNote = { kind, label -> nav.navigate(Routes.newNote(kind.name, label)) },
                onEditLabels = { nav.navigate(Routes.LABELS) },
            )
        }
        composable(Routes.LABELS) { EditLabelsScreen(onBack = { nav.popBackStack() }) }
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
}
