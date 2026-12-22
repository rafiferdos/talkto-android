package app.talkto.fakecall

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import android.widget.TextView
import kotlin.math.abs

/** adb shell am start -n app.talkto.fakecall/.CallActivity --ei seconds 60 --ez speak true (seconds 0 hangs up). */
class CallActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContentView(TextView(this).apply { text = "Pretend call"; textSize = 28f; setPadding(60, 200, 60, 60) }); handle(intent) }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }
    private fun handle(i: Intent) {
        val s = Intent(this, CallService::class.java).putExtras(i)
        if (i.getIntExtra("seconds", 60) == 0) stopService(s) else startForegroundService(s)
    }
}

/** What a call app does: communication mode, the privacy-sensitive microphone, and the other person's voice on the loudspeaker. */
class CallService : Service() {
    @Volatile private var on = false
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("call", "Pretend call", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "call").setContentTitle("Pretend call").setSmallIcon(android.R.drawable.sym_call_incoming).build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        if (on) return START_NOT_STICKY
        on = true
        val seconds = intent?.getIntExtra("seconds", 60) ?: 60
        val speak = intent?.getBooleanExtra("speak", true) ?: true
        val mic = intent?.getBooleanExtra("mic", true) ?: true
        Thread { call(seconds, speak, mic) }.start()
        return START_NOT_STICKY
    }

    private fun call(seconds: Int, speak: Boolean, mic: Boolean) {
        val am = getSystemService(AudioManager::class.java)
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.let { am.setCommunicationDevice(it) }
        val rec = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, 32000)
        if (mic) rec.startRecording()   // without it: the loudspeaker alone, to see how loud the other side is with no echo canceller
        val voice = if (speak) Thread { otherSide(seconds) }.also { it.start() } else null
        val buf = ShortArray(16000)
        val end = System.currentTimeMillis() + seconds * 1000L
        Log.i("FakeCall", "call started, mode ${am.mode}")
        while (on && System.currentTimeMillis() < end) { if (!mic) { Thread.sleep(200); continue }; val n = rec.read(buf, 0, buf.size); Log.i("FakeCall", "own peak ${(0 until n).maxOfOrNull { abs(buf[it].toInt()) }}") }
        on = false
        if (mic) rec.stop(); rec.release(); voice?.join(2000)
        am.clearCommunicationDevice(); am.mode = AudioManager.MODE_NORMAL
        Log.i("FakeCall", "call ended")
        stopSelf()
    }

    private fun otherSide(seconds: Int) {
        val pcm = assets.open("other-side.wav").use { it.readBytes() }.drop(44).toByteArray()
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(16000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(16000).build()
        track.play()
        val end = System.currentTimeMillis() + seconds * 1000L
        while (on && System.currentTimeMillis() < end) { var at = 0; while (on && at < pcm.size) at += track.write(pcm, at, minOf(3200, pcm.size - at)).coerceAtLeast(1) }
        track.stop(); track.release()
    }

    override fun onDestroy() { on = false; super.onDestroy() }
}
