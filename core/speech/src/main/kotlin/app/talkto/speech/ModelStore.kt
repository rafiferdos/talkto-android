package app.talkto.speech

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** One downloadable Kitten pack: a folder of files on Hugging Face with the SHA-256 the engine's release manifest pins. */
class Pack(val engineId: String, val folder: String, val sha256: Map<String, String>)

object KittenPacks {
    // KittenML/multimodal.cpp-ggufs at the revision the desktop engine is pinned to (tools/gguf-release.json).
    private const val REPO = "https://huggingface.co/KittenML/multimodal.cpp-ggufs/resolve/9025ae152bcb1b31e920fb7471da9e5d773012a8"

    val all = listOf(
        Pack("kitten-asr-tiny", "KittenASR-Tiny-GGUF/int4", mapOf(
            "manifest.json" to "a3490c5d5e4961a6eea5220418b644ae9b0d19cd17045c65a42c1a6e2ce81fd0",
            "encoder.gguf" to "e75b5ad48680cc72180d68a3b13583d07455c75b5cb33aa7f9cebc6bd8855792",
            "decoder.gguf" to "528be0499b8483b8c4655687d9d5289d94b4b92e07e923c45503147581ae0664")),
        Pack("kitten-asr-small-enhanced", "KittenASR-Small-Enhanced-GGUF/int4", mapOf(
            "manifest.json" to "52145d911b6e81ea0a42ae7112aba0d930f309dcff109c7e5eb5f5f59d82d6cc",
            "encoder.gguf" to "7d8aa3114c814184d18173d4953e58aee52d7e795eda36567607b053ed4d7c0c",
            "decoder.gguf" to "0dc6dde03e8b8606f13b39d43b7edf113403d95b05af200c2b5468cb668d3102")),
        Pack("kitten-asr-medium-enhanced", "KittenASR-Medium-Enhanced-GGUF/int4", mapOf(
            "manifest.json" to "5fc5ced1ba895f24fdc73b7d5b7c82fdebbed165171429d46720292e1c5661eb",
            "encoder.gguf" to "44d3f1cba8e347b9eff3e7c804d0aae8baf6956c7fcc36adcc31761e1922dc75",
            "decoder.gguf" to "87658888462568ebc04548be4f96a1e57e3160aedcb1ce28640451dab8f4a3cc")),
    )

    fun of(engineId: String): Pack? = all.firstOrNull { it.engineId == engineId }
    fun url(p: Pack, file: String) = "$REPO/${p.folder}/$file"
}

/** Bytes done of bytes total across a pack's files (total may be 0 until the sizes are known). */
data class DownloadProgress(val done: Long, val total: Long, val file: String)

class DownloadException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** Models live in `filesDir/models/<pack folder>`. Downloads resume from `.part` files and are verified before they are renamed into place. */
class ModelStore(context: Context, private val root: File = File(context.filesDir, "models"), private val packs: List<Pack> = KittenPacks.all, private val urlOf: (Pack, String) -> String = KittenPacks::url) {
    private val prefs = context.getSharedPreferences("speech", Context.MODE_PRIVATE)

    fun packDir(engineId: String): File? = packs.firstOrNull { it.engineId == engineId }?.let { File(root, it.folder) }

    fun isInstalled(engineId: String): Boolean {
        val p = packs.firstOrNull { it.engineId == engineId } ?: return false
        val dir = File(root, p.folder)
        return p.sha256.keys.all { File(dir, it).isFile }   // files are only renamed into place after their checksum matched
    }

    var selected: String
        get() = prefs.getString("model", "kitten-asr-small-enhanced")!!
        set(v) { prefs.edit().putString("model", v).apply() }

    fun remove(engineId: String) { packDir(engineId)?.deleteRecursively() }

    /** Downloads every missing file; collecting the flow downloads, cancelling it pauses (the `.part` files stay for the next try). */
    fun download(engineId: String): Flow<DownloadProgress> = flow {
        val p = packs.firstOrNull { it.engineId == engineId } ?: throw DownloadException("Unknown model $engineId")
        val dir = File(root, p.folder).also { it.mkdirs() }
        val sizes = p.sha256.keys.associateWith { remoteSize(urlOf(p, it)) }
        val total = sizes.values.sum()
        val need = sizes.filter { !File(dir, it.key).isFile }.values.sum()
        if (dir.usableSpace < need + 64L * 1024 * 1024) throw DownloadException("Not enough free space: needs ${need / 1_000_000} MB")
        var base = sizes.filter { File(dir, it.key).isFile }.values.sum()
        emit(DownloadProgress(base, total, ""))
        for ((name, sha) in p.sha256) {
            val target = File(dir, name)
            if (target.isFile) continue
            val part = File(dir, "$name.part")
            fetch(urlOf(p, name), part) { got -> emit(DownloadProgress(base + got, total, name)) }
            if (hex(part) != sha) { part.delete(); throw DownloadException("$name failed its checksum; it was removed, try again") }
            if (!part.renameTo(target)) throw DownloadException("Could not store $name")
            base += target.length()
        }
        emit(DownloadProgress(total, total, ""))
    }.flowOn(Dispatchers.IO)

    private fun remoteSize(url: String): Long {
        val c = open(url, "HEAD", 0)
        try { return c.getHeaderField("X-Linked-Size")?.toLongOrNull() ?: c.contentLengthLong.takeIf { it > 0 } ?: 0L } finally { c.disconnect() }
    }

    private suspend fun fetch(url: String, part: File, onBytes: suspend (Long) -> Unit) {
        val have = if (part.isFile) part.length() else 0L
        val c = open(url, "GET", have)
        try {
            val resumed = c.responseCode == 206
            if (c.responseCode !in 200..299) throw DownloadException("Download failed: HTTP ${c.responseCode}")
            val append = resumed && have > 0
            java.io.FileOutputStream(part, append).use { out ->
                var got = if (append) have else 0L
                val buf = ByteArray(256 * 1024)
                var lastEmit = 0L
                c.inputStream.use { input ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf); if (n < 0) break
                        out.write(buf, 0, n); got += n
                        if (got - lastEmit >= 512 * 1024) { onBytes(got); lastEmit = got }
                    }
                }
                onBytes(got)
            }
        } finally { c.disconnect() }
    }

    private fun open(url: String, method: String, from: Long): HttpURLConnection {
        require(url.startsWith("https://") || url.startsWith("http://127.0.0.1") || url.startsWith("http://10.0.2.2")) { "downloads must use https" }
        return (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method; connectTimeout = 15_000; readTimeout = 30_000; instanceFollowRedirects = true
            if (from > 0) setRequestProperty("Range", "bytes=$from-")
            setRequestProperty("User-Agent", "talkto-android")
        }
    }

    private fun hex(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(1 shl 20); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
