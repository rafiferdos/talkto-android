package app.talkto.speech

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import app.talkto.model.Wav
import kotlin.math.PI
import kotlin.math.sin

/** Where the recorder gets its 16 kHz mono PCM16 from: the microphone, or a pretend voice for the emulator and tests. */
interface PcmSource {
    /** Throws if the source cannot be opened. */
    fun start()
    /** Blocks until some audio is there; returns the byte count, or 0 or less for "nothing yet". */
    fun read(buf: ByteArray): Int
    fun stop()
    /** True while Android gives this app silence because another app (a call) has the microphone. */
    val silenced: Boolean get() = false
}

/** The input devices worth offering: the phone's own microphones, wired, USB and Bluetooth headsets. */
object MicDevices {
    private val kinds = setOf(
        android.media.AudioDeviceInfo.TYPE_BUILTIN_MIC, android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET, android.media.AudioDeviceInfo.TYPE_USB_DEVICE,
        android.media.AudioDeviceInfo.TYPE_USB_HEADSET, android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO, android.media.AudioDeviceInfo.TYPE_BLE_HEADSET,
    )

    fun list(context: android.content.Context): List<android.media.AudioDeviceInfo> =
        context.getSystemService(android.media.AudioManager::class.java).getDevices(android.media.AudioManager.GET_DEVICES_INPUTS).filter { it.type in kinds }

    fun find(context: android.content.Context, id: Int): android.media.AudioDeviceInfo? = if (id == 0) null else list(context).firstOrNull { it.id == id }

    fun label(d: android.media.AudioDeviceInfo): String {
        val kind = when (d.type) {
            android.media.AudioDeviceInfo.TYPE_BUILTIN_MIC -> if (d.address == "back") "Phone microphone (back)" else "Phone microphone"   // many phones list a second one by the camera
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired headset"
            android.media.AudioDeviceInfo.TYPE_USB_DEVICE, android.media.AudioDeviceInfo.TYPE_USB_HEADSET -> "USB microphone"
            else -> "Bluetooth headset"
        }
        val name = d.productName?.toString().orEmpty()
        return if (name.isBlank() || d.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_MIC) kind else "$kind ($name)"
    }
}

/** [boost] switches on the phone's automatic gain control, where it has one: a voice a forearm away comes in several times louder. */
class MicSource(private val preferred: android.media.AudioDeviceInfo? = null, private val boost: Boolean = true) : PcmSource {
    private var record: AudioRecord? = null
    private var agc: android.media.audiofx.AutomaticGainControl? = null

    @SuppressLint("MissingPermission")   // the caller checks RECORD_AUDIO before starting
    override fun start() {
        val min = AudioRecord.getMinBufferSize(Wav.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val r = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, Wav.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 16384) * 2)
        check(r.state == AudioRecord.STATE_INITIALIZED) { "microphone unavailable" }
        preferred?.let { r.setPreferredDevice(it) }   // a device that went away is ignored by Android
        // Not every phone has the effect; none is fine, the software gain in the app still lifts a quiet voice.
        if (boost && android.media.audiofx.AutomaticGainControl.isAvailable()) agc = runCatching { android.media.audiofx.AutomaticGainControl.create(r.audioSessionId)?.also { it.enabled = true } }.getOrNull()
        record = r; r.startRecording()
    }

    override fun read(buf: ByteArray): Int = record?.read(buf, 0, buf.size) ?: 0

    override val silenced: Boolean get() = runCatching { record?.activeRecordingConfiguration?.isClientSilenced }.getOrNull() ?: false

    override fun stop() { runCatching { record?.stop() }; runCatching { agc?.release() }; agc = null; record?.release(); record = null }
}

/**
 * A pretend voice, in real time: [speechMs] of a syllable-modulated tone, then [pauseMs] of near silence, repeated.
 * Used where there is no microphone to speak into (the emulator, the demo engine) and in tests.
 */
class DemoSource(private val speechMs: Int = 2600, private val pauseMs: Int = 1200, private val amplitude: Int = 9000) : PcmSource {
    private var samples = 0L

    override fun start() { samples = 0 }

    override fun read(buf: ByteArray): Int {
        val n = buf.size / 2
        Thread.sleep(n * 1000L / Wav.SAMPLE_RATE)
        val cycle = (speechMs + pauseMs).toLong() * Wav.SAMPLE_RATE / 1000
        for (i in 0 until n) {
            val pos = (samples + i) % cycle
            val t = (samples + i) / Wav.SAMPLE_RATE.toDouble()
            val talking = pos < speechMs.toLong() * Wav.SAMPLE_RATE / 1000
            val envelope = if (talking) 0.35 + 0.65 * maxOf(0.0, sin(t * 9)) else 0.0
            val v = (envelope * amplitude * sin(2 * PI * 180 * t) + (if (talking) 0.0 else 10.0)).toInt()
            buf[i * 2] = (v and 0xFF).toByte(); buf[i * 2 + 1] = (v shr 8).toByte()
        }
        samples += n
        return buf.size
    }

    override fun stop() = Unit
}
