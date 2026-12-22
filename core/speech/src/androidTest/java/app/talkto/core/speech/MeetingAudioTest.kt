package app.talkto.core.speech

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.model.Wav
import app.talkto.speech.AudioPack
import app.talkto.speech.DiskRecorder
import app.talkto.speech.PcmSource
import app.talkto.speech.WavDisk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class MeetingAudioTest {
    private val dir = File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "meeting-audio-${System.nanoTime()}").also { it.mkdirs() }
    @After fun clean() { dir.deleteRecursively() }

    /** A tone that is loud in every second second, as fast as it is read. */
    private class Tone(private val gapMs: Long = 0) : PcmSource {
        var at = 0L
        override fun start() = Unit
        override fun stop() = Unit
        override fun read(buf: ByteArray): Int {
            if (gapMs > 0) Thread.sleep(gapMs)
            for (i in 0 until buf.size / 2) { val v = if (at / 16000 % 2 == 0L) (9000 * sin(2 * PI * 440 * at / 16000)).toInt() else 0; at++; buf[i * 2] = v.toByte(); buf[i * 2 + 1] = (v shr 8).toByte() }
            return buf.size
        }
    }

    private fun wait(what: String, until: () -> Boolean) { val end = System.currentTimeMillis() + 10_000; while (!until()) { assertTrue(what, System.currentTimeMillis() < end); Thread.sleep(5) } }

    @Test fun a_recording_goes_to_disk_and_stops_at_its_limit() {
        val f = File(dir, "a.wav"); val r = DiskRecorder(f, Tone(), maxMs = 20_000)
        r.start(); wait("limit") { r.ended != null }
        assertEquals(DiskRecorder.Ended.Limit, r.ended)
        val ms = r.stop(); assertTrue("$ms", ms in 20_000..20_040)
        assertEquals(ms, Wav.durationMs((f.length() - 44).toInt()).toLong()); assertEquals(16000, Wav.parse(f.readBytes()).sampleRate)
        val loud = WavDisk.loudness(f); assertTrue(loud[5] > 0.1f && loud[15] < 0.001f && loud[25] > 0.1f); assertEquals(200, loud.size)
        assertEquals(8000, WavDisk.read(f, 1500, 2000).size); assertTrue(WavDisk.read(f, 1500, 2000).all { it == 0f }); assertEquals(0, WavDisk.read(f, 90_000, 91_000).size)
    }

    @Test fun a_recording_whose_app_died_is_repaired_and_pausing_stores_nothing() {
        val f = File(dir, "b.wav"); val r = DiskRecorder(f, Tone(2))
        r.start(); wait("sound") { r.ms > 1000 }; r.paused = true; Thread.sleep(50); val at = r.ms; Thread.sleep(200); assertEquals(at, r.ms); r.paused = false; wait("goes on") { r.ms > at }
        val dead = File(dir, "dead.wav"); dead.writeBytes(f.readBytes() + 7)      // no stop(): the header still says nothing, and half a sample is left
        val ms = WavDisk.repair(dead); assertTrue(ms >= at); assertEquals(dead.length() - 44, Wav.parse(dead.readBytes()).samples.size * 2L)
        assertEquals(0, WavDisk.repair(File(dir, "e.wav").also { it.writeBytes(Wav.header(0)) }))
        r.stop()
    }

    @Test fun a_packed_recording_is_much_smaller_and_opens_again_in_time() {
        val f = File(dir, "c.wav"); val r = DiskRecorder(f, Tone(), maxMs = 60_000); r.start(); wait("limit") { r.ended != null }; val ms = r.stop()
        val m4a = File(dir, "c.m4a"); assertTrue(AudioPack.pack(f, m4a)); assertTrue("${m4a.length()} of ${f.length()}", m4a.length() * 5 < f.length())
        val back = File(dir, "back.wav"); assertTrue(AudioPack.unpack(m4a, back))
        val out = WavDisk.repair(back); assertTrue("$out for $ms", abs(out - ms) < 200)
        val loud = WavDisk.loudness(back); assertTrue("the beat stayed in place", loud[405] > 0.1f && loud[415] < 0.02f)
        val stopped = File(dir, "d.m4a"); assertFalse(AudioPack.pack(f, stopped) { false }); assertFalse(stopped.exists() || File(stopped.path + ".part").exists())
    }
}
