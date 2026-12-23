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
class Pack(val engineId: String, val folder: String, val sha256: Map<String, String>, val urls: Map<String, String> = emptyMap(), val archive: Archive? = null)

/** A pack that is only published as one .tar.bz2: it is downloaded, checked and unpacked, then deleted. The files are found in it by name. */
class Archive(val url: String, val sha256: String)

object KittenPacks {
    // KittenML/multimodal.cpp-ggufs at the revision the desktop engine is pinned to (tools/gguf-release.json).
    const val REVISION = "9025ae152bcb1b31e920fb7471da9e5d773012a8"
    private const val REPO = "https://huggingface.co/KittenML/multimodal.cpp-ggufs/resolve/$REVISION"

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

/** The cleanup models: one Q4_K_M GGUF each, from the ungated mirror and revision pinned in [app.talkto.model.CleanupModels]. Their ids are "cleanup:<tag>". */
object CleanupPacks {
    fun idOf(m: app.talkto.model.CleanupModel) = "cleanup:${m.id}"
    val all = app.talkto.model.CleanupModels.all.map { m -> Pack(idOf(m), "cleanup/" + m.id.replace(':', '_'), mapOf(m.file to m.sha256), mapOf(m.file to m.url)) }
}

/** Bytes done of bytes total across a pack's files (total may be 0 until the sizes are known). */
data class DownloadProgress(val done: Long, val total: Long, val file: String)

class DownloadException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** Models live in `filesDir/models/<pack folder>`. Downloads resume from `.part` files and are verified before they are renamed into place. */
class ModelStore(context: Context, private val root: File = File(context.filesDir, "models"), private val packs: List<Pack> = KittenPacks.all + SherpaPacks.all + CleanupPacks.all + SpeakerPacks.all, private val urlOf: (Pack, String) -> String = KittenPacks::url) {
    /** The model older versions used when nothing was chosen. */
    companion object {
        private const val OLD_DEFAULT = "kitten-asr-small-enhanced"
        const val GPU_OK = "ok"
        const val GPU_SLOWER = "slower"
        const val GPU_WORDS = "words"
        const val GPU_FAILED = "failed"
        const val GPU_CRASHED = "crashed"
    }

    private val prefs = context.getSharedPreferences("speech", Context.MODE_PRIVATE)

    /** The Hugging Face commit a pack is pinned to (shown in the model's details), or null when it has none. */
    fun revisionOf(engineId: String): String? {
        val p = packs.firstOrNull { it.engineId == engineId } ?: return null
        return p.urls.values.firstNotNullOfOrNull { Regex("/resolve/([0-9a-f]{40})/").find(it)?.groupValues?.get(1) }
            ?: KittenPacks.REVISION.takeIf { p.urls.isEmpty() && KittenPacks.of(engineId) != null }
    }

    fun packDir(engineId: String): File? = packs.firstOrNull { it.engineId == engineId }?.let { File(root, it.folder) }

    fun isInstalled(engineId: String): Boolean {
        val p = packs.firstOrNull { it.engineId == engineId } ?: return false
        val dir = File(root, p.folder)
        return p.sha256.keys.all { File(dir, it).isFile }   // files are only renamed into place after their checksum matched
    }

    /** Bumped whenever the pick, the Auto profile or a download changes, so a screen showing "the model in use" can follow it instead of reading it once. */
    val changes = kotlinx.coroutines.flow.MutableStateFlow(0)
    fun touch() { settle(); changes.value++ }

    init {
        // 0.8: there is no default model any more. An install that already worked on the old default (never written, Kitten Small downloaded) keeps it, once:
        // the marker stops a later download from being chosen behind the user's back.
        if (!prefs.contains("model_migrated")) {
            prefs.edit().putBoolean("model_migrated", true).apply()
            if (!prefs.contains("model") && isInstalled(OLD_DEFAULT)) prefs.edit().putString("model", OLD_DEFAULT).apply()
        }
        settle()
    }

    /** The model chosen for Bangla, or null while [selected] is asked for Bangla too. */
    val selectedBn: String? get() = prefs.getString("model_bn", null)?.takeIf { app.talkto.model.ModelCatalog.find(it) != null }

    /**
     * Chooses [id] for Bangla, or for English and every other language, and turns Auto off. A model that is still to be downloaded takes its place when it
     * has arrived ([settle]); until then the one before it goes on working.
     */
    fun choose(id: String, bangla: Boolean) {
        val key = if (bangla) "model_bn" else "model"
        prefs.edit().putString("auto_profile", "manual").putString("${key}_next", id).apply()
        touch()
    }

    /** What was chosen last, also when it is not on the phone yet. */
    fun chosen(bangla: Boolean): String? = prefs.getString(if (bangla) "model_bn_next" else "model_next", null) ?: if (bangla) selectedBn else selected

    private fun settle() {
        for (key in listOf("model", "model_bn")) prefs.getString("${key}_next", null)?.let { if (isInstalled(it)) prefs.edit().putString(key, it).remove("${key}_next").apply() }
    }

    /** What is left to fetch of a pack of about [mb] MB, in bytes: half a download counts, and a packed one needs room to be unpacked. */
    fun bytesLeft(engineId: String, mb: Int): Long {
        val p = packs.firstOrNull { it.engineId == engineId } ?: return 0
        if (isInstalled(engineId)) return 0
        val have = File(root, p.folder).walkBottomUp().filter { it.isFile }.sumOf { it.length() }
        return (mb * 1_048_576L * (if (p.archive != null) 3 else 1) - have).coerceAtLeast(0)
    }
    fun bytesFree(): Long = root.also { it.mkdirs() }.usableSpace

    /** The downloads that were asked for and are not done, so they go on after Android ended the app. */
    var queue: List<String>
        get() = prefs.getString("download_queue", "")!!.split('\n').filter { id -> packs.any { it.engineId == id } }
        set(v) { prefs.edit().putString("download_queue", v.joinToString("\n")).apply() }

    /** The speech model the user chose, or null when none was ever chosen (or its id is no longer in the catalogue). It is never guessed. */
    var selected: String?
        get() = prefs.getString("model", null)?.takeIf { app.talkto.model.ModelCatalog.find(it) != null }
        set(v) { prefs.edit().apply { if (v == null) remove("model") else putString("model", v); remove("model_next") }.apply(); touch() }

    /** "manual" (use [selected]), "quality" or "speed": Auto picks among the downloaded models each time you start recording. */
    var autoProfile: String
        get() = prefs.getString("auto_profile", "manual")!!
        set(v) { prefs.edit().putString("auto_profile", v).apply(); touch() }

    private val appContext = context.applicationContext

    /** What the phone has free right now. */
    fun hardware(): app.talkto.model.HardwareProfile {
        val info = android.app.ActivityManager.MemoryInfo()
        appContext.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(info)
        return app.talkto.model.HardwareProfile((info.totalMem / 1_048_576).toInt(), (info.availMem / 1_048_576).toInt())
    }

    /** Which speech model a recording uses and why; [id] is "" when there is none. */
    sealed interface Pick {
        val id: String get() = ""
        /** Auto ([profile]) is on and chose [id] among the downloaded models. */
        data class Auto(override val id: String, val profile: app.talkto.model.AutoProfile) : Pick
        /** The user's own choice. */
        data class Chosen(override val id: String) : Pick
        /** The user's choice cannot hear the language, so [id] (the best downloaded one that can) is used for this recording. */
        data class Fallback(override val id: String, val wanted: String) : Pick
        /** Nothing is chosen, the choice was deleted, or no downloaded model hears the language. */
        data class None(val reason: Reason, val wanted: String? = null) : Pick
        enum class Reason { NotChosen, Deleted, Language }
    }

    /**
     * The model for the next recording. Auto picks only when the user turned Auto on; otherwise it is the user's own choice, never a silent guess.
     * A choice that cannot hear [language] gives way to the best downloaded model that can ([Pick.Fallback], which the screens say out loud).
     */
    fun resolve(language: String = "en"): Pick {
        val profile = app.talkto.model.AutoProfile.of(autoProfile)
        // the usual case, without looking at the files of every model there is: this runs on the way from a tap to the microphone
        val own = if (language == "bn") selectedBn?.takeIf { isInstalled(it) } ?: selected ?: selectedBn else selected
        if (profile == app.talkto.model.AutoProfile.Manual) own?.let { if (isInstalled(it) && app.talkto.model.ModelCatalog.find(it)?.hears(language) == true) return Pick.Chosen(it) }
        val installed = app.talkto.model.ModelCatalog.all.map { it.id }.filter { isInstalled(it) }.toSet()
        val speaks = { id: String -> app.talkto.model.ModelCatalog.find(id)?.hears(language) != false }
        val auto = app.talkto.model.AutoProfiles.pick(profile, hardware(), language, installed, phone = measures())?.takeIf(speaks)   // null for Manual
        if (auto != null) return Pick.Auto(auto, profile)
        val pick = own
        if (pick == null) return Pick.None(Pick.Reason.NotChosen)
        if (pick !in installed) return Pick.None(Pick.Reason.Deleted, pick)
        if (speaks(pick)) return Pick.Chosen(pick)
        val other = app.talkto.model.AutoProfiles.pick(app.talkto.model.AutoProfile.Quality, hardware(), language, installed, phone = measures())?.takeIf(speaks)
        return if (other != null) Pick.Fallback(other, pick) else Pick.None(Pick.Reason.Language, pick)
    }

    /** [resolve]'s model id, or "" when there is none. */
    fun active(language: String = "en"): String = resolve(language).id

    /** Phone benchmark results are kept per device, so numbers never travel from one phone to another. */
    private val device = listOf(android.os.Build.MANUFACTURER, android.os.Build.MODEL, if (android.os.Build.VERSION.SDK_INT >= 31) android.os.Build.SOC_MODEL else "")
        .joinToString(" ").replace('|', ' ').replace(';', ' ').trim()
    val deviceName: String get() = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}"

    /**
     * This phone's benchmark results by model id, the latest of each. An entry is `id|rtfx|peakMb` (before 0.8, read as this device's) or
     * `id|rtfx|peakMb|wer|cer|backend|app version|date|device`, joined with `;`.
     */
    fun measures(): Map<String, app.talkto.model.ModelMeasure> = entries().filter { it.size == 3 || it[8] == device }.mapNotNull { p ->
        p[0] to app.talkto.model.ModelMeasure(
            p[1].toDoubleOrNull() ?: return@mapNotNull null, p[2].toIntOrNull() ?: return@mapNotNull null,
            p.getOrNull(3)?.toDoubleOrNull(), p.getOrNull(4)?.toDoubleOrNull(), p.getOrNull(5) ?: "cpu", p.getOrNull(6) ?: "", p.getOrNull(7) ?: "",
        )
    }.toMap()

    private fun entries(): List<List<String>> = (prefs.getString("measures", "") ?: "").split(';').map { it.split('|') }.filter { it.size == 3 || it.size == 9 }

    fun saveMeasure(id: String, m: app.talkto.model.ModelMeasure) {
        val others = entries().filterNot { it[0] == id && (it.size == 3 || it[8] == device) }
        val mine = listOf(id, m.rtfx.toString(), m.peakMb.toString(), m.wer?.toString() ?: "", m.cer?.toString() ?: "", m.backend, m.appVersion, m.date, device)
        prefs.edit().putString("measures", (others + listOf(mine)).joinToString(";") { it.joinToString("|") }).apply()
        touch()
    }

    /** The file names of a pack (what [SherpaFiles] wires up). */
    fun filesOf(engineId: String): Set<String> = packs.firstOrNull { it.engineId == engineId }?.sha256?.keys ?: emptySet()

    /** "auto" (the GPU when this phone's self-check passed), "gpu" (also when it was slower) or "cpu". */
    var speechBackend: String
        get() = prefs.getString("backend", "auto")!!
        set(v) { prefs.edit().putString("backend", v).apply(); touch() }

    /** What the GPU self-check of a model found on this phone: [GPU_OK], [GPU_SLOWER], [GPU_WORDS], [GPU_FAILED], [GPU_CRASHED], or null when never checked. */
    fun gpuCheck(id: String): String? = prefs.getString("gpu/$device/$id", null)

    /** Written with commit: it is also the crash marker, so it must be on disk before the GPU is started. */
    fun setGpuCheck(id: String, result: String?) {
        prefs.edit().apply { if (result == null) remove("gpu/$device/$id") else putString("gpu/$device/$id", result) }.commit()
    }

    /** Forgets the crashes, so the GPU is checked again (the user asked for the GPU). */
    fun retryGpu() { prefs.edit().apply { prefs.all.filter { it.key.startsWith("gpu/") && it.value == GPU_CRASHED }.keys.forEach { remove(it) } }.apply(); touch() }

    /** The ONNX Runtime provider a sherpa model loads with: the GPU path only after its check passed here. */
    fun providerFor(id: String): String = when {
        speechBackend == "cpu" -> "cpu"
        gpuCheck(id) == GPU_OK -> "nnapi"
        speechBackend == "gpu" && gpuCheck(id) == GPU_SLOWER -> "nnapi"
        else -> "cpu"
    }

    fun remove(engineId: String) { packDir(engineId)?.deleteRecursively(); touch() }

    /** Downloads every missing file; collecting the flow downloads, cancelling it pauses (the `.part` files stay for the next try). */
    fun download(engineId: String): Flow<DownloadProgress> = flow {
        val p = packs.firstOrNull { it.engineId == engineId } ?: throw DownloadException("Unknown model $engineId")
        val dir = File(root, p.folder).also { it.mkdirs() }
        if (p.archive != null) { unpacked(p, p.archive, dir) { emit(it) }; return@flow }
        val sizes = p.sha256.keys.associateWith { remoteSize(urlOf(p, it)) }
        val total = sizes.values.sum()
        val need = sizes.filter { !File(dir, it.key).isFile }.values.sum()
        if (dir.usableSpace < need + 64L * 1024 * 1024) throw DownloadException("Not enough free space: needs ${need / 1_000_000} MB")
        var base = sizes.filter { File(dir, it.key).isFile }.values.sum()
        emit(DownloadProgress(base, total, ""))
        for ((name, sha) in p.sha256) {
            val target = File(dir, name)
            if (target.isFile) continue
            target.parentFile?.mkdirs()   // a pack file may sit in a sub-folder ("tokenizer/vocab.json")
            val part = File(dir, "$name.part")
            fetch(urlOf(p, name), part) { got -> emit(DownloadProgress(base + got, total, name)) }
            if (hex(part) != sha) { part.delete(); throw DownloadException("$name failed its checksum; it was removed, try again") }
            if (!part.sealAs(target)) throw DownloadException("Could not store $name")
            base += target.length()
        }
        emit(DownloadProgress(total, total, ""))
    }.flowOn(Dispatchers.IO)

    private suspend fun unpacked(p: Pack, a: Archive, dir: File, emit: suspend (DownloadProgress) -> Unit) {
        if (isInstalled(p.engineId)) return
        val total = remoteSize(a.url)
        // the archive and what comes out of it are both on disk for a moment; a packed model is about half its size
        if (dir.usableSpace < total * 3 + 64L * 1024 * 1024) throw DownloadException("Not enough free space: needs ${total * 3 / 1_000_000} MB")
        val part = File(dir, "pack.tar.bz2.part")
        emit(DownloadProgress(part.length(), total, ""))
        fetch(a.url, part) { got -> emit(DownloadProgress(got, total, p.sha256.keys.first())) }
        if (hex(part) != a.sha256) { part.delete(); throw DownloadException("The download failed its checksum; it was removed, try again") }
        val tar = org.apache.commons.compress.archivers.tar.TarArchiveInputStream(
            org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream(part.inputStream().buffered(1 shl 16)))
        tar.use {
            while (true) {
                val entry = tar.nextEntry ?: break
                val name = entry.name.substringAfterLast('/')
                val sha = p.sha256[name]?.takeIf { entry.isFile } ?: continue   // only the names the pack lists, never a path from the archive
                val out = File(dir, "$name.part")
                out.outputStream().use { o ->
                    val buf = ByteArray(1 shl 16)
                    while (true) { currentCoroutineContext().ensureActive(); val n = tar.read(buf); if (n < 0) break; o.write(buf, 0, n) }
                }
                if (hex(out) != sha) { out.delete(); part.delete(); throw DownloadException("$name failed its checksum; it was removed, try again") }
                if (!out.sealAs(File(dir, name))) throw DownloadException("Could not store $name")
            }
        }
        part.delete()
        if (!isInstalled(p.engineId)) throw DownloadException("The download did not hold the expected files")
        emit(DownloadProgress(total, total, ""))
    }

    private fun remoteSize(url: String): Long {
        val c = open(url, "HEAD", 0)
        try { return c.getHeaderField("X-Linked-Size")?.toLongOrNull() ?: c.contentLengthLong.takeIf { it > 0 } ?: 0L } finally { c.disconnect() }
    }

    private suspend fun fetch(url: String, part: File, onBytes: suspend (Long) -> Unit) {
        val have = if (part.isFile) part.length() else 0L
        val c = open(url, "GET", have)
        try {
            if (have > 0 && c.responseCode == 416) { onBytes(have); return }   // the file was already whole when the app died; its checksum is looked at next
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
