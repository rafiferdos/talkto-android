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
class Pack(val engineId: String, val folder: String, val sha256: Map<String, String>, val urls: Map<String, String> = emptyMap())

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
    fun url(p: Pack, file: String) = p.urls[file] ?: "$REPO/${p.folder}/$file"
}

/**
 * The other desktop models: the gguf-asr and whisper models of the engine's own Hugging Face repo (one gguf file each) and the whisper.cpp
 * `.bin` files. Each URL is pinned to a revision and each file to a SHA-256 (from the engine's release list and the desktop's direct-models list).
 * These only run once their native runner is built into the app (see ModelCatalog.supportedRunners); until then they are listed but cannot be downloaded.
 */
object ExtraPacks {
    private const val ENGINE = "https://huggingface.co/KittenML/multimodal.cpp-ggufs/resolve/9025ae152bcb1b31e920fb7471da9e5d773012a8"
    private const val WHISPER = "https://huggingface.co/ggerganov/whisper.cpp/resolve/5359861c739e955e79d9a303bcbc70fb988958b1"

    private fun engine(id: String, path: String, sha: String): Pack { val f = path.substringAfterLast('/'); return Pack(id, id, mapOf(f to sha), mapOf(f to "$ENGINE/$path")) }
    private fun whisper(id: String, file: String, sha: String, url: String = "$WHISPER/$file") = Pack(id, id, mapOf(file to sha), mapOf(file to url))

    val all = listOf(
        engine("parakeet", "Parakeet-TDT-0.6B-v3-GGUF/parakeet-tdt-0.6b-v3-q4_k.gguf", "b70220bc8d8762d75e46461149c0f8a1267db6e53ffae0a393d05f52cf85b3e7"),
        engine("parakeet-q8", "Parakeet-TDT-0.6B-v3-GGUF/parakeet-tdt-0.6b-v3-q8_0.gguf", "7e61f3f5bb8db536ae649a541eb23349833d3d62565aff1da5bcd7c4f163639a"),
        engine("qwen3-asr", "Qwen3-ASR-0.6B-GGUF/qwen3-asr-0.6b-q4_k.gguf", "981c7842de271f53684ff83362c4c9a2d84394d4d7acadabddaa1d3a7b51c0fa"),
        engine("qwen3-asr-q8", "Qwen3-ASR-0.6B-GGUF/qwen3-asr-0.6b-q8_0.gguf", "416e10c15b4a3d9002bd337d18fc450233fdf68502b6e10d1379d2789838afd0"),
        engine("whisper-turbo", "Whisper-Large-v3-Turbo-GGUF/whisper-large-v3-turbo-q4_k.gguf", "fa19f90d045063873640544e0ffb3f69a47e5a80ce1183327d6389970c971edc"),
        engine("whisper-turbo-q8", "Whisper-Large-v3-Turbo-GGUF/whisper-large-v3-turbo-q8_0.gguf", "e09925fddab7995f49addb9f4546de313aa76f079dbec8b7601830d4f0fdf497"),
        whisper("whisper-tiny-en", "ggml-tiny.en-q5_1.bin", "c77c5766f1cef09b6b7d47f21b546cbddd4157886b3b5d6d4f709e91e66c7c2b"),
        whisper("whisper-base-en", "ggml-base.en-q5_1.bin", "4baf70dd0d7c4247ba2b81fafd9c01005ac77c2f9ef064e00dcf195d0e2fdd2f"),
        whisper("whisper-small-en", "ggml-small.en-q5_1.bin", "bfdff4894dcb76bbf647d56263ea2a96645423f1669176f4844a1bf8e478ad30"),
        whisper("whisper-small", "ggml-small-q5_1.bin", "ae85e4a935d7a567bd102fe55afc16bb595bdb618e11b2fc7591bc08120411bb"),
        whisper("whisper-medium", "ggml-medium-q5_0.bin", "19fea4b380c3a618ec4723c3eef2eb785ffba0d0538cf43f8f235e7b3b34220f"),
        whisper("whisper-large-v3", "ggml-large-v3-q5_0.bin", "d75795ecff3f83b5faa89d1900604ad8c780abd5739fae406de19f23ecd98ad1"),
        whisper("distil-whisper-large-v35", "ggml-model.bin", "ec2498919b498c5f6b00041adb45650124b3cd9f26f545fffa8f5d11c28dcf26",
            "https://huggingface.co/distil-whisper/distil-large-v3.5-ggml/resolve/960ecb5c2ecfba3ebb9ebe485c1032ec266cf436/ggml-model.bin"),
    )
}

/** The cleanup models: one Q4_K_M GGUF each, from the ungated mirror and revision pinned in [app.talkto.model.CleanupModels]. Their ids are "cleanup:<tag>". */
object CleanupPacks {
    fun idOf(m: app.talkto.model.CleanupModel) = "cleanup:${m.id}"
    val all = app.talkto.model.CleanupModels.all.map { m -> Pack(idOf(m), "cleanup/" + m.id.replace(':', '_'), mapOf(m.file to m.sha256), mapOf(m.file to m.url)) }
}

/** Bytes done of bytes total across a pack's files (total may be 0 until the sizes are known). */
data class DownloadProgress(val done: Long, val total: Long, val file: String)

class DownloadException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** Models live in `filesDir/models/<pack folder>`. Downloads resume from `.part` files and are verified before they are renamed into place. */
class ModelStore(context: Context, private val root: File = File(context.filesDir, "models"), private val packs: List<Pack> = KittenPacks.all + ExtraPacks.all + CleanupPacks.all, private val urlOf: (Pack, String) -> String = KittenPacks::url) {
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

    /** "manual" (use [selected]), "quality" or "speed": Auto picks among the downloaded models each time you start recording. */
    var autoProfile: String
        get() = prefs.getString("auto_profile", "manual")!!
        set(v) { prefs.edit().putString("auto_profile", v).apply() }

    private val appContext = context.applicationContext

    /** What the phone has free right now. */
    fun hardware(): app.talkto.model.HardwareProfile {
        val info = android.app.ActivityManager.MemoryInfo()
        appContext.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(info)
        return app.talkto.model.HardwareProfile((info.totalMem / 1_048_576).toInt(), (info.availMem / 1_048_576).toInt())
    }

    /** The model to use for the next recording: the Auto pick for the chosen profile, else the user's choice. */
    fun active(language: String = "en"): String {
        val profile = app.talkto.model.AutoProfile.of(autoProfile)
        if (profile == app.talkto.model.AutoProfile.Manual) return selected
        val installed = app.talkto.model.ModelCatalog.all.map { it.id }.filter { isInstalled(it) }.toSet()
        return app.talkto.model.AutoProfiles.pick(profile, hardware(), language, installed) ?: selected
    }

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
