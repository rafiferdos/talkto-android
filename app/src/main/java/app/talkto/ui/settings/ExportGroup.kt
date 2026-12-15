package app.talkto.ui.settings

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.talkto.R
import app.talkto.data.DictationRepository
import app.talkto.data.NoteRepository
import app.talkto.model.ExportSink
import app.talkto.model.MarkdownExporter
import app.talkto.model.NoteMarkdown
import app.talkto.model.NoteView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** An export folder picked with the system file chooser (an Obsidian vault, a Drive folder...). Never overwrites: a name in use is reported so the exporter tries the next. */
class SafSink(private val resolver: ContentResolver, private val tree: Uri) : ExportSink {
    private val parent: Uri = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    private fun exists(name: String): Boolean {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        resolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c -> while (c.moveToNext()) if (c.getString(0) == name) return true }
        return false
    }

    override fun create(name: String, bytes: ByteArray): Boolean {
        if (exists(name)) return false
        val uri = DocumentsContract.createDocument(resolver, parent, "text/markdown", name) ?: throw java.io.IOException("The folder does not accept new files.")
        resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: throw java.io.IOException("Could not write to the folder.")
        return true
    }
}

/** Settings > Export: pick a folder once, then write every note or the dictation history to it as Markdown. */
@Composable
fun ExportGroup(settings: SettingsRepository, notes: NoteRepository, dictations: DictationRepository) {
    val context = LocalContext.current
    var tree by remember { mutableStateOf(settings.exportTree) }
    var status by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            settings.exportTree = uri.toString(); tree = uri.toString()
        }
    }
    fun run(what: suspend (ExportSink) -> Int) {
        val t = tree.takeIf { it.isNotEmpty() } ?: return
        scope.launch {
            status = runCatching { withContext(Dispatchers.IO) { what(SafSink(context.contentResolver, Uri.parse(t))) } }
                .fold({ context.getString(R.string.export_done, it) }, { context.getString(R.string.export_failed, it.message ?: "") })
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.export_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            if (tree.isEmpty()) stringResource(R.string.export_no_folder) else Uri.parse(tree).lastPathSegment?.substringAfterLast(':').orEmpty().ifEmpty { tree },
            style = MaterialTheme.typography.bodyLarge,
        )
        OutlinedButton({ pick.launch(null) }, Modifier.testTag("export-folder")) { Text(stringResource(if (tree.isEmpty()) R.string.export_choose else R.string.export_change)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ run { sink -> notes.all().filter { !it.isEmpty && it.trashedAt == null }.onEach { NoteMarkdown.export(it, sink) }.size } }, enabled = tree.isNotEmpty(), modifier = Modifier.testTag("export-notes")) { Text(stringResource(R.string.export_notes)) }
            OutlinedButton({ run { sink -> dictations.all().onEach { MarkdownExporter.export(it, sink) }.size } }, enabled = tree.isNotEmpty(), modifier = Modifier.testTag("export-history")) { Text(stringResource(R.string.export_history)) }
        }
        status?.let { Text(it, Modifier.testTag("export-status"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
    }
}
