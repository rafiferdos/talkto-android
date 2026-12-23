package app.talkto.core.speech

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.speech.DownloadException
import app.talkto.speech.DownloadProgress
import app.talkto.speech.ModelStore
import app.talkto.speech.KittenPacks
import app.talkto.speech.Pack
import app.talkto.speech.SherpaModels
import app.talkto.speech.SherpaPacks
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.ServerSocket
import java.security.MessageDigest
import kotlin.concurrent.thread

/** A tiny HTTP server (HEAD, GET, Range) that can cut the first file download in half, to prove resume. */
private class TestServer(val files: Map<String, ByteArray>, var cutFirstGetAt: Int? = null) {
    val socket = ServerSocket(0)
    val port get() = socket.localPort
    var ranges = mutableListOf<String?>()
    init { thread(isDaemon = true) { while (!socket.isClosed) { val c = runCatching { socket.accept() }.getOrNull() ?: break; thread { serve(c) } } } }
    private fun serve(c: java.net.Socket): Unit = c.use {
        val r = it.getInputStream().bufferedReader()
        val (method, path) = r.readLine().split(" ").let { p -> p[0] to p[1] }
        var range: String? = null
        while (true) { val l = r.readLine(); if (l.isNullOrEmpty()) break; if (l.startsWith("Range:")) range = l.substringAfter("bytes=").trim().removeSuffix("-") }
        val body = files[path] ?: run { it.getOutputStream().write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".toByteArray()); return@use }
        val out = it.getOutputStream()
        if (method == "HEAD") { out.write("HTTP/1.1 200 OK\r\nContent-Length: ${body.size}\r\n\r\n".toByteArray()); return@use }
        synchronized(ranges) { ranges += range }
        val from = range?.toInt() ?: 0
        if (from >= body.size && range != null) { out.write("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Length: 0\r\n\r\n".toByteArray()); return@use }
        val part = body.copyOfRange(from, body.size)
        out.write((if (range != null) "HTTP/1.1 206 Partial Content\r\nContent-Range: bytes $from-${body.size - 1}/${body.size}\r\n" else "HTTP/1.1 200 OK\r\n").plus("Content-Length: ${part.size}\r\n\r\n").toByteArray())
        val cut = cutFirstGetAt?.takeIf { range == null && part.size > it }
        if (cut != null) { cutFirstGetAt = null; out.write(part, 0, cut); out.flush(); return@use }   // connection dropped half way
        out.write(part)
    }
    fun close() = socket.close()
}

@RunWith(AndroidJUnit4::class)
class ModelStoreTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val root = File(context.cacheDir, "models-test-${System.nanoTime()}")
    private var server: TestServer? = null
    @After fun tearDown() { server?.close(); root.deleteRecursively() }

    @Test fun the_active_model_always_speaks_the_language_and_is_empty_when_none_does() {   // 0.7 P1 bug I
        val bangla = Pack("bangla-vosk", "bn", mapOf("m.bin" to "x"))
        val store = ModelStore(context, root, KittenPacks.all + bangla)
        install(store, "kitten-asr-small-enhanced")   // 0.8: a pick that is not downloaded is not used, so Kitten is really there
        store.selected = "kitten-asr-small-enhanced"; store.autoProfile = "manual"
        assertEquals("kitten-asr-small-enhanced", store.active("en"))
        assertEquals("", store.active("bn"))                         // Kitten cannot, and no Bangla model is downloaded
        File(root, "bn").mkdirs(); File(root, "bn/m.bin").writeText("x")
        assertEquals("bangla-vosk", store.active("bn"))              // the downloaded Bangla model takes over
        assertEquals("kitten-asr-small-enhanced", store.active("en"))
        store.selected = "bangla-vosk"
        assertEquals("kitten-asr-small-enhanced", store.active("en"))   // 0.8: a Bangla-only choice gives way to the downloaded model that hears English (the screens say so)
        assertEquals(ModelStore.Pick.Fallback("kitten-asr-small-enhanced", "bangla-vosk"), store.resolve("en"))
    }

    private fun install(store: ModelStore, id: String) {
        val pack = (KittenPacks.all + SherpaPacks.all).first { it.engineId == id }
        for (name in pack.sha256.keys) File(store.packDir(id)!!, name).apply { parentFile!!.mkdirs(); writeText("x") }
    }

    @Test fun there_is_no_default_model_a_deleted_pick_is_not_replaced_and_Auto_only_picks_when_it_is_on() {   // 0.8 P1
        context.getSharedPreferences("speech", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        val store = ModelStore(context, root)
        assertEquals(null, store.selected)
        assertEquals("", store.active("en"))
        assertEquals(ModelStore.Pick.None(ModelStore.Pick.Reason.NotChosen), store.resolve("en"))
        install(store, "kitten-asr-tiny"); install(store, "kitten-asr-small-enhanced")
        assertEquals("", store.active("en"))                            // downloaded, but never chosen: nothing is guessed
        store.selected = "kitten-asr-tiny"
        assertEquals("kitten-asr-tiny", store.active("en"))
        store.autoProfile = "quality"
        assertEquals(ModelStore.Pick.Auto::class, store.resolve("en")::class)   // Auto on: Auto decides, whatever was picked
        store.autoProfile = "manual"
        store.remove("kitten-asr-tiny")
        assertEquals(ModelStore.Pick.None(ModelStore.Pick.Reason.Deleted, "kitten-asr-tiny"), store.resolve("en"))   // the other downloaded model does not take over
        assertEquals("", store.active("en"))
    }

    @Test fun a_pick_that_cannot_hear_the_language_falls_back_and_says_so() {
        context.getSharedPreferences("speech", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        val store = ModelStore(context, root)
        install(store, "kitten-asr-small-enhanced"); install(store, "indic-bn")
        store.selected = "kitten-asr-small-enhanced"
        assertEquals(ModelStore.Pick.Fallback("indic-bn", "kitten-asr-small-enhanced"), store.resolve("bn"))
        assertEquals(ModelStore.Pick.Chosen("kitten-asr-small-enhanced"), store.resolve("en"))
    }

    @Test fun Bangla_has_its_own_model_and_a_choice_waits_for_its_download() {   // 1.1
        context.getSharedPreferences("speech", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        val store = ModelStore(context, root)
        install(store, "kitten-asr-small-enhanced"); install(store, "indic-bn")
        store.choose("kitten-asr-small-enhanced", bangla = false); store.choose("indic-bn", bangla = true)
        assertEquals(ModelStore.Pick.Chosen("kitten-asr-small-enhanced"), store.resolve("en")); assertEquals(ModelStore.Pick.Chosen("indic-bn"), store.resolve("bn"))
        store.choose("parakeet-v2", bangla = false)
        assertEquals("not on the phone yet: the old one goes on", "kitten-asr-small-enhanced", store.active("en")); assertEquals("parakeet-v2", store.chosen(false))
        install(store, "parakeet-v2")
        assertEquals("also when the app was closed in between", "parakeet-v2", ModelStore(context, root).active("en"))
        store.remove("indic-bn")
        assertEquals(ModelStore.Pick.None(ModelStore.Pick.Reason.Language, "parakeet-v2"), store.resolve("bn"))
        assertEquals(ModelStore.Pick.Chosen("parakeet-v2"), store.resolve("en"))
    }

    @Test fun an_install_that_worked_on_the_old_default_keeps_it_once() {
        val prefs = context.getSharedPreferences("speech", android.content.Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        install(ModelStore(context, root), "kitten-asr-small-enhanced")   // the first store (marker written, nothing installed yet when it started)
        prefs.edit().clear().commit()
        val migrated = ModelStore(context, root)
        assertEquals("kitten-asr-small-enhanced", migrated.selected)       // downloaded and never chosen: the old default stays
        prefs.edit().clear().commit(); prefs.edit().putBoolean("model_migrated", true).commit()
        assertEquals(null, ModelStore(context, root).selected)             // marker set: a later download is not chosen behind the user's back
    }

    @Test fun every_catalogue_model_has_a_pinned_pack_and_every_sherpa_pack_a_catalogue_entry_and_a_family() {   // 0.7 P10
        val catalogue = app.talkto.model.ModelCatalog.all
        for (m in catalogue) {
            val p = (KittenPacks.all + SherpaPacks.all).firstOrNull { it.engineId == m.id }
            assertTrue("${m.id} has no pack", p != null)
            assertTrue("${m.id}: a SHA-256 of 64 hex digits for every file", p!!.sha256.isNotEmpty() && p.sha256.values.all { it.matches(Regex("[0-9a-f]{64}")) })
            if (m.runner == "sherpa") {
                assertTrue("${m.id} has no engine family", SherpaModels.familyOf(m.id) != null)
                assertTrue("${m.id}: every URL is pinned to a 40-digit commit", p.urls.size == p.sha256.size && p.urls.values.all { Regex("/resolve/[0-9a-f]{40}/").containsMatchIn(it) })
            }
        }
        for (p in SherpaPacks.all) assertTrue("${p.engineId} is not in the catalogue", catalogue.any { it.id == p.engineId })
        assertEquals("one family per sherpa model", SherpaPacks.all.map { it.engineId }.toSet(), SherpaModels.ids)
    }

    @Test fun a_models_pinned_revision_is_what_the_details_sheet_shows() {
        val store = ModelStore(context, root)
        assertEquals("47ae16ffe8296c615b38407145d645adf5f9e8c0", store.revisionOf("parakeet-v3"))
        assertEquals("336395654289ad90945ea2273327802aa1c3e0e9", store.revisionOf("fastconformer-bn"))
        assertEquals(KittenPacks.REVISION, store.revisionOf("kitten-asr-small-enhanced"))
        assertEquals(null, store.revisionOf("no-such-model"))
    }

    @Test fun every_sherpa_pack_has_the_files_its_family_wires_up() {   // 0.8 P3: a wrong file name must not wait for a load to show
        for (p in SherpaPacks.all) {
            val roles = app.talkto.speech.SherpaFiles.of(SherpaModels.familyOf(p.engineId)!!, p.sha256.keys)
            assertTrue(p.engineId, roles.values.all { it in p.sha256.keys })
            assertEquals("${p.engineId}: one file per role", roles.size, roles.values.toSet().size)
        }
    }

    @Test fun benchmark_results_are_kept_per_device_and_old_entries_read_as_this_one() {
        val prefs = context.getSharedPreferences("speech", android.content.Context.MODE_PRIVATE)
        prefs.edit().clear().putString("measures", "parakeet-v3|3.5|900;whisper-tiny|9.0|200|4.0||cpu|0.8|2026-12-17|some other phone").commit()
        val store = ModelStore(context, root)
        assertEquals(app.talkto.model.ModelMeasure(3.5, 900), store.measures()["parakeet-v3"])
        assertEquals(null, store.measures()["whisper-tiny"])
        val m = app.talkto.model.ModelMeasure(2.0, 700, wer = 5.5, backend = "nnapi", appVersion = "0.8", date = "2026-12-17")
        store.saveMeasure("parakeet-v3", m)
        assertEquals(m, store.measures()["parakeet-v3"])
        assertTrue("the other phone's entry stays", prefs.getString("measures", "")!!.contains("some other phone"))
    }

    @Test fun the_gpu_is_used_only_after_its_check_passed_here() {
        context.getSharedPreferences("speech", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        val store = ModelStore(context, root)
        assertEquals("cpu", store.providerFor("parakeet-v3"))
        store.setGpuCheck("parakeet-v3", ModelStore.GPU_OK)
        assertEquals("nnapi", store.providerFor("parakeet-v3"))
        store.speechBackend = "cpu"
        assertEquals("cpu", store.providerFor("parakeet-v3"))
        store.speechBackend = "auto"; store.setGpuCheck("parakeet-v3", ModelStore.GPU_SLOWER)
        assertEquals("cpu", store.providerFor("parakeet-v3"))
        store.speechBackend = "gpu"
        assertEquals("nnapi", store.providerFor("parakeet-v3"))
        for (bad in listOf(ModelStore.GPU_WORDS, ModelStore.GPU_FAILED, ModelStore.GPU_CRASHED)) { store.setGpuCheck("parakeet-v3", bad); assertEquals(bad, "cpu", store.providerFor("parakeet-v3")) }
        store.retryGpu()
        assertEquals(null, store.gpuCheck("parakeet-v3"))
    }

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private val big = ByteArray(3_000_000) { (it * 31).toByte() }
    private val small = "{\"format\":\"x\"}".toByteArray()

    private fun store(files: Map<String, ByteArray>, sums: Map<String, String> = files.mapValues { sha(it.value) }, cut: Int? = null): ModelStore {
        server = TestServer(files.mapKeys { "/t/int4/${it.key}" }, cut)
        val pack = Pack("test", "t/int4", sums)
        return ModelStore(context, root, listOf(pack)) { p, f -> "http://127.0.0.1:${server!!.port}/${p.folder}/$f" }
    }

    @Test fun a_pack_downloads_verifies_and_installs() = runBlocking {
        val s = store(mapOf("manifest.json" to small, "encoder.gguf" to big))
        assertFalse(s.isInstalled("test"))
        val progress: List<DownloadProgress> = s.download("test").toList()
        assertTrue(s.isInstalled("test"))
        assertEquals(big.size + small.size.toLong(), progress.last().total)
        assertEquals(progress.last().total, progress.last().done)
        assertEquals(big.size.toLong(), File(root, "t/int4/encoder.gguf").length())
        assertTrue(File(root, "t/int4").listFiles()!!.none { it.name.endsWith(".part") })
    }

    @Test fun an_interrupted_download_resumes_from_the_part_file_instead_of_restarting() = runBlocking {
        val s = store(mapOf("manifest.json" to small, "encoder.gguf" to big), cut = 1_000_000)
        try { s.download("test").toList(); fail("the first attempt should fail when the connection drops") } catch (e: Exception) { /* dropped */ }
        assertFalse(s.isInstalled("test"))
        assertTrue(File(root, "t/int4/encoder.gguf.part").length() in 1..2_999_999)
        s.download("test").toList()
        assertTrue(s.isInstalled("test"))
        assertTrue("the second attempt asks for a Range, not the whole file", server!!.ranges.any { it != null && it.toInt() > 0 })
        assertEquals(sha(big), sha(File(root, "t/int4/encoder.gguf").readBytes()))
    }

    @Test fun a_file_that_was_whole_when_the_app_died_is_checked_and_used() = runBlocking {
        val s = store(mapOf("encoder.gguf" to big))
        File(root, "t/int4").mkdirs(); File(root, "t/int4/encoder.gguf.part").writeBytes(big)
        s.download("test").toList()
        assertTrue(s.isInstalled("test"))
    }

    @Test fun a_file_that_fails_its_checksum_is_removed_and_reported() = runBlocking {
        val s = store(mapOf("manifest.json" to small, "encoder.gguf" to big), sums = mapOf("manifest.json" to sha(small), "encoder.gguf" to "00".repeat(32)))
        try { s.download("test").toList(); fail("a bad checksum must not install") } catch (e: DownloadException) { assertTrue(e.message!!.contains("checksum")) }
        assertFalse(s.isInstalled("test"))
        assertFalse(File(root, "t/int4/encoder.gguf").exists()); assertFalse(File(root, "t/int4/encoder.gguf.part").exists())
    }

    @Test fun a_packed_model_is_unpacked_checked_and_its_archive_deleted() = runBlocking {   // 1.0: the speaker model
        fun packed(vararg files: Pair<String, ByteArray>) = java.io.ByteArrayOutputStream().also { bytes ->
            org.apache.commons.compress.archivers.tar.TarArchiveOutputStream(org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream(bytes)).use { tar ->
                for ((name, b) in files) { tar.putArchiveEntry(org.apache.commons.compress.archivers.tar.TarArchiveEntry(name).apply { size = b.size.toLong() }); tar.write(b); tar.closeArchiveEntry() }
            }
        }.toByteArray()
        fun store(tar: ByteArray, sum: String = sha(tar), file: String = sha(big)): ModelStore {
            server?.close(); server = TestServer(mapOf("/x.tar.bz2" to tar))
            return ModelStore(context, root, listOf(Pack("packed", "meeting/x", mapOf("m.onnx" to file), archive = app.talkto.speech.Archive("http://127.0.0.1:${server!!.port}/x.tar.bz2", sum))))
        }
        val good = packed("dir/README.md" to small, "../../evil.txt" to small, "dir/m.onnx" to big)
        for (make in listOf({ store(good, sum = "00".repeat(32)) }, { store(good, file = "00".repeat(32)) }, { store(packed("dir/other" to big)) })) {
            val bad = make()
            try { bad.download("packed").toList(); fail("must not install") } catch (e: DownloadException) { }
            assertFalse(bad.isInstalled("packed"))
        }
        val s = store(good)
        val seen = s.download("packed").toList()
        assertTrue(s.isInstalled("packed")); assertEquals(sha(big), sha(File(root, "meeting/x/m.onnx").readBytes()))
        assertEquals("only the listed file is left", listOf("m.onnx"), File(root, "meeting/x").list()!!.toList()); assertEquals(seen.last().total, seen.last().done)
    }

    @Test fun plain_http_to_a_remote_host_is_refused() = runBlocking {
        val s = ModelStore(context, root, listOf(Pack("t", "t/int4", mapOf("a" to "00")))) { _, _ -> "http://example.com/a" }
        try { s.download("t").toList(); fail("http must be refused") } catch (e: IllegalArgumentException) { assertTrue(e.message!!.contains("https")) }
    }

    @Test fun removing_a_model_deletes_it() = runBlocking {
        val s = store(mapOf("manifest.json" to small))
        s.download("test").toList(); assertTrue(s.isInstalled("test"))
        s.remove("test"); assertFalse(s.isInstalled("test"))
    }
}
