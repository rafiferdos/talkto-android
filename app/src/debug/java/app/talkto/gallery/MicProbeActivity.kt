package app.talkto.gallery

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import app.talkto.model.Wav
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs

/** Debug only: does this phone give talkto sound while another app is in a call? `am start -n app.talkto.debug/app.talkto.gallery.MicProbeActivity --ei seconds 40`, logcat tag MicProbe. */
class MicProbeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); startForegroundService(Intent(this, MicProbeService::class.java).putExtras(intent)) }
}

class MicProbeService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("probe", "Mic probe", NotificationManager.IMPORTANCE_LOW))
        startForeground(77, Notification.Builder(this, "probe").setContentTitle("Mic probe").setSmallIcon(android.R.drawable.ic_btn_speak_now).build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        val seconds = intent?.getIntExtra("seconds", 40) ?: 40
        Thread { probe(seconds, intent?.getIntExtra("rate", 16000) ?: 16000, intent?.getIntExtra("channels", 1) ?: 1, intent?.getStringExtra("mic") ?: "", intent?.getIntExtra("source", MediaRecorder.AudioSource.VOICE_RECOGNITION) ?: 6, intent?.getStringExtra("tag") ?: "probe") }.start()
        return START_NOT_STICKY
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun probe(seconds: Int, rate: Int, channels: Int, mic: String, source: Int, tag: String) {
        val am = getSystemService(AudioManager::class.java)
        val listener = if (android.os.Build.VERSION.SDK_INT >= 31) AudioManager.OnModeChangedListener { Log.i("MicProbe", "MODE CHANGED to $it") }.also { am.addOnModeChangedListener(mainExecutor, it) } else null
        val seen = object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: MutableList<android.media.AudioRecordingConfiguration>) { Log.i("MicProbe", "recorders now: ${configs.map { "source ${it.clientAudioSource} session ${it.clientAudioSessionId} silenced ${it.isClientSilenced}" }}") }
        }
        am.registerAudioRecordingCallback(seen, android.os.Handler(mainLooper))
        val rec = AudioRecord(source, rate, if (channels == 2) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, 256000)
        am.getDevices(AudioManager.GET_DEVICES_INPUTS).forEach { d -> if (mic.isNotEmpty() && d.address == mic) Log.i("MicProbe", "asked for ${d.address}: ${rec.setPreferredDevice(d)}") }
        rec.startRecording()
        val all = ByteArrayOutputStream(); val buf = ByteArray(rate * channels * 2)
        repeat(seconds) { i ->
            var at = 0
            while (at < buf.size) { val n = rec.read(buf, at, buf.size - at); if (n <= 0) break; at += n }
            all.write(buf)
            var peak = 0; for (k in 0 until buf.size / 2) peak = maxOf(peak, abs((buf[2 * k].toInt() and 255) or (buf[2 * k + 1].toInt() shl 8)))
            Log.i("MicProbe", "$tag t=$i peak=$peak mode=${am.mode} silenced=${rec.activeRecordingConfiguration?.isClientSilenced} from ${rec.routedDevice?.address} ${rec.activeRecordingConfiguration?.let { c -> "hw source ${c.audioSource} ${c.format.sampleRate} Hz x${c.format.channelCount} fx ${c.effects.map { it.name }}" }}")
        }
        rec.stop(); rec.release()
        am.unregisterAudioRecordingCallback(seen); if (listener != null && android.os.Build.VERSION.SDK_INT >= 31) am.removeOnModeChangedListener(listener)
        File(getExternalFilesDir(null), "$tag.pcm").writeBytes(all.toByteArray())
        Log.i("MicProbe", "done"); stopSelf()
    }
}
