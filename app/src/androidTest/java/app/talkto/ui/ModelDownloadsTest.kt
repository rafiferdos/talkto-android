package app.talkto.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.talkto.speech.ModelStore
import app.talkto.speech.Pack
import app.talkto.ui.models.ModelDownloads
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import kotlin.concurrent.thread

/** 1.1: several models download one after another with one bar, a broken connection is tried again, and nothing is written after a removal. The files come from a small server in the test. */
@RunWith(AndroidJUnit4::class)
class ModelDownloadsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = File(context.cacheDir, "downloads-${System.nanoTime()}")
    private val ids = listOf("canary-180m", "fastconformer-bn", "whisper-tiny")
    private val data = ids.associateWith { id -> ByteArray(2_000_000) { (it * 7 + id.length).toByte() } }
    private val asked = ArrayList<String>()
    /** Bytes after which the next answer breaks off, and how slow the server is. */
    @Volatile private var cutAt = -1
    @Volatile private var pauseMs = 0L
    private val server = ServerSocket(0)
    private val store = ModelStore(context, root, ids.map { Pack(it, it, mapOf("model.bin" to sha(data.getValue(it)))) }) { p, f -> "http://127.0.0.1:${server.localPort}/${p.folder}/$f" }
    private val downloads = ModelDownloads(store).also { it.retryMs = listOf(100L, 100L) }
    private val queueBefore = store.queue

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private fun until(what: String, ok: () -> Boolean) { val end = System.currentTimeMillis() + 20_000; while (!ok()) { check(System.currentTimeMillis() < end) { "timed out: $what, ${downloads.errors.value}" }; Thread.sleep(10) } }

    @Before fun serve() { thread(isDaemon = true) { runCatching { while (true) { val s = server.accept(); thread(isDaemon = true) { runCatching { answer(s) } } } } } }
    private fun answer(s: Socket) = s.use {
        val head = it.getInputStream().bufferedReader().let { r -> generateSequence { r.readLine()?.takeIf(String::isNotEmpty) }.toList() }
        val (method, path) = head.first().split(' '); val id = path.trim('/').substringBefore('/'); val all = data.getValue(id)
        val from = head.firstOrNull { l -> l.startsWith("Range", true) }?.substringAfter("bytes=")?.substringBefore('-')?.toInt() ?: 0
        val out = it.getOutputStream()
        out.write("HTTP/1.1 ${if (from > 0) "206 Partial Content" else "200 OK"}\r\nContent-Length: ${all.size - from}\r\nConnection: close\r\n\r\n".toByteArray())
        if (method == "GET") {
            synchronized(asked) { asked += "$id@$from" }
            val end = if (cutAt in from until all.size) cutAt.also { cutAt = -1 } else all.size
            var at = from; while (at < end) { val n = minOf(100_000, end - at); out.write(all, at, n); out.flush(); at += n; if (pauseMs > 0) Thread.sleep(pauseMs) }
        }
    }
    @After fun end() { downloads.cancelAll(); until("stopped") { downloads.idle }; server.close(); store.queue = queueBefore; root.deleteRecursively() }

    @Test fun one_after_another_and_the_bar_only_goes_forward() {
        pauseMs = 5; val seen = ArrayList<Float>()
        downloads.start(ids)
        assertEquals("kept, in case Android ends the app", ids, store.queue)
        while (!downloads.idle) { downloads.batch.value?.let { seen += it.at }; Thread.sleep(5) }
        until("bar gone") { downloads.batch.value == null }
        assertTrue(ids.all(store::isInstalled)); assertEquals(ids, asked.map { it.substringBefore('@') })
        assertTrue("$seen", seen.zipWithNext().all { (a, b) -> b >= a - 0.001f } && seen.max() > 0.6f)
        assertEquals(emptyList<String>(), store.queue)
    }

    @Test fun a_broken_connection_goes_on_where_it_stopped() {
        cutAt = 1_200_000
        downloads.start(ids[0]); until("installed") { store.isInstalled(ids[0]) }
        assertEquals(2, asked.size); assertEquals("${ids[0]}@1200000", asked[1]); assertEquals(emptyMap<String, String>(), downloads.errors.value)
    }

    @Test fun cancelling_one_leaves_the_others_and_a_removed_one_leaves_nothing_behind() {
        pauseMs = 40
        downloads.start(ids); until("first bytes") { File(root, "${ids[0]}/model.bin.part").length() > 0 }
        downloads.cancel(ids[1]); downloads.remove(ids[0]); pauseMs = 0
        until("the last one") { store.isInstalled(ids[2]) }; until("idle") { downloads.idle }
        assertFalse(File(root, ids[0]).exists()); assertFalse(store.isInstalled(ids[1])); assertEquals(emptyMap<String, Float>(), downloads.progress.value)
    }

    @Test fun a_pause_keeps_the_list_and_resuming_finishes_it() {
        pauseMs = 40
        downloads.start(ids.take(2)); until("first bytes") { File(root, "${ids[0]}/model.bin.part").length() > 300_000 }
        downloads.pause(); assertTrue(downloads.idle); assertEquals(ids.take(2), store.queue)
        Thread.sleep(300); pauseMs = 0; assertEquals("still kept", ids.take(2), store.queue)
        downloads.resume(); until("both") { ids.take(2).all(store::isInstalled) }
        assertTrue("it went on from the part that was there: $asked", asked.count { it == "${ids[0]}@0" } == 1)
    }

    @Test fun too_little_space_is_said_before_anything_is_fetched() {
        val big = ModelStore(context, root, listOf(Pack("whisper-turbo", "t", mapOf("model.bin" to "0"))), { _, _ -> error("asked the network") })
        val d = ModelDownloads(big); val free = big.bytesFree()
        assertTrue(big.bytesLeft("whisper-turbo", 989) == 989L * 1_048_576)
        assertTrue("a pack larger than the phone", big.bytesLeft("whisper-turbo", (free / 1_048_576).toInt() + 1) > free); assertTrue(d.idle)
    }
}
