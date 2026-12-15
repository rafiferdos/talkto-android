package app.talkto.share

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import app.talkto.LaunchRequest
import app.talkto.MainActivity
import app.talkto.data.NoteRepository
import app.talkto.model.FileStore
import app.talkto.model.Note
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** The share-sheet target: text becomes a note, pictures are copied into app storage and attached to a new note. It has no screen of its own. */
@AndroidEntryPoint
class ShareReceiverActivity : ComponentActivity() {
    @Inject lateinit var notes: NoteRepository
    @Inject lateinit var files: FileStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val intent = intent
        lifecycleScope.launch {
            val id = runCatching { create(intent) }.getOrNull()
            if (id != null) startActivity(Intent(this@ShareReceiverActivity, MainActivity::class.java).putExtra(LaunchRequest.EXTRA_NOTE_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            finish()
        }
    }

    private suspend fun create(i: Intent): Long? {
        val text = i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        val title = i.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
        val uris: List<Uri> = when (i.action) {
            Intent.ACTION_SEND -> listOfNotNull(streamOf(i))
            Intent.ACTION_SEND_MULTIPLE -> if (Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty() else @Suppress("DEPRECATION") i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
            else -> emptyList()
        }
        val images = withContext(Dispatchers.IO) {
            uris.mapNotNull { u ->
                runCatching {
                    val type = contentResolver.getType(u).orEmpty()
                    if (!type.startsWith("image/")) return@runCatching null
                    val rel = files.imagePath(when { type.endsWith("png") -> "png"; type.endsWith("webp") -> "webp"; else -> "jpg" })
                    contentResolver.openInputStream(u)!!.use { inp -> files.file(rel).outputStream().use { out -> inp.copyTo(out) } }
                    rel
                }.getOrNull()
            }
        }
        if (text.isNullOrBlank() && images.isEmpty()) return null
        return notes.upsert(Note.blank().copy(title = title, body = text.orEmpty(), images = images)).id
    }

    @Suppress("DEPRECATION")
    private fun streamOf(i: Intent): Uri? = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM)
}
