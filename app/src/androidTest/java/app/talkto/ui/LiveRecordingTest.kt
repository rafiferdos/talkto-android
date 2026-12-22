package app.talkto.ui

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.talkto.voice.LiveRecording
import app.talkto.voice.VoiceState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 0.9: the recording notification asks to be a Live Update and keeps the shape Android requires for one. */
@RunWith(AndroidJUnit4::class)
class LiveRecordingTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val tap = PendingIntent.getActivity(context, 0, Intent(Intent.ACTION_MAIN).setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE)
    private fun build(p: LiveRecording.Phase, seconds: Int = 0) = LiveRecording.build(context, p, seconds, tap, tap)

    @Test fun a_running_recording_counts_from_its_start_and_has_stop() {
        val n = build(LiveRecording.Phase.Running, seconds = 65)
        assertTrue(n.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertTrue(n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        val ago = System.currentTimeMillis() - n.`when`
        assertTrue("when is $ago ms ago", ago in 65_000..70_000)
        assertEquals(1, n.actions.size)
    }

    @Test fun paused_stops_the_clock_and_transcribing_has_no_stop() {
        val paused = build(LiveRecording.Phase.Paused)
        assertFalse(paused.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertEquals(1, paused.actions.size)
        assertEquals(0, build(LiveRecording.Phase.Transcribing).actions?.size ?: 0)
    }

    @Test fun every_phase_may_be_promoted() {
        // Android 16.0 has no promotion permission and wanted a colorized notification; the docs since then forbid it, so only later versions are asserted
        assumeTrue(Build.VERSION.SDK_INT >= 36 && Build.VERSION.SDK_INT_FULL > Build.VERSION_CODES_FULL.BAKLAVA)
        for (p in LiveRecording.Phase.entries) assertTrue("$p", build(p).hasPromotableCharacteristics())
    }

    @Test fun only_recording_and_transcribing_have_a_phase() {
        assertEquals(LiveRecording.Phase.Running, LiveRecording.phase(VoiceState.Recording(1)))
        assertEquals(LiveRecording.Phase.Paused, LiveRecording.phase(VoiceState.Recording(1, paused = true)))
        assertEquals(LiveRecording.Phase.Transcribing, LiveRecording.phase(VoiceState.Transcribing))
        assertEquals(null, LiveRecording.phase(VoiceState.Idle))
    }
}
