package app.talkto.speech

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import app.talkto.model.Wav
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer

/** Makes a meeting's WAV about eight times smaller (AAC in an .m4a) once it was read, and back into a WAV when it has to be heard again. */
object AudioPack {
    private const val MIME = MediaFormat.MIMETYPE_AUDIO_AAC
    private const val WAIT_US = 10_000L

    /** Packs [wav] into [out]; [out] exists only when all of it was written. [alive] is asked often; false stops. Returns false when stopped. */
    fun pack(wav: File, out: File, alive: () -> Boolean = { true }): Boolean {
        val part = File(out.path + ".part")
        val format = MediaFormat.createAudioFormat(MIME, Wav.SAMPLE_RATE, 1).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, 32_000); setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC); setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 1 shl 16)
        }
        val codec = MediaCodec.createEncoderByType(MIME)
        val mux = MediaMuxer(part.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var ok = false; var muxing = false
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); codec.start()
            var track = -1; var sent = 0L
            wav.inputStream().buffered(1 shl 18).use { i ->
                i.skip(Wav.HEADER_SIZE.toLong())
                ok = pump(codec, alive, feed = { b ->
                    val raw = ByteArray(b.remaining() / 2 * 2); var n = 0
                    while (n < raw.size) { val r = i.read(raw, n, raw.size - n); if (r < 0) break; n += r }
                    b.put(raw, 0, n); val us = sent * 1_000_000 / Wav.BYTES_PER_SECOND; sent += n
                    if (n == 0) null else n to us
                }, format = { track = mux.addTrack(it); mux.start(); muxing = true }, take = { b, info -> mux.writeSampleData(track, b, info) })
            }
            if (muxing) mux.stop()
        } finally {
            runCatching { codec.stop() }; codec.release(); runCatching { mux.release() }
            if (!ok) part.delete()
        }
        return ok && part.sealAs(out)
    }

    /** The other way: any audio file Android can read, as a 16 kHz mono WAV. */
    fun unpack(packed: File, wav: File, alive: () -> Boolean = { true }): Boolean {
        val ex = MediaExtractor()
        var ok = false
        try {
            ex.setDataSource(packed.path)
            val track = (0 until ex.trackCount).first { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }
            ex.selectTrack(track)
            val f = ex.getTrackFormat(track)
            check(f.getInteger(MediaFormat.KEY_SAMPLE_RATE) == Wav.SAMPLE_RATE && f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) == 1) { "not a talkto recording" }
            val codec = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!)
            try {
                codec.configure(f, null, null, 0); codec.start()
                FileOutputStream(wav).buffered(1 shl 18).use { out ->
                    out.write(Wav.header(0))
                    ok = pump(codec, alive, feed = { b -> val n = ex.readSampleData(b, 0); if (n < 0) null else (n to ex.sampleTime).also { ex.advance() } }, format = {},
                        take = { b, info -> val raw = ByteArray(info.size); b.position(info.offset); b.get(raw); out.write(raw) })
                }
            } finally { runCatching { codec.stop() }; codec.release() }
            if (ok) WavDisk.repair(wav)
        } finally { ex.release(); if (!ok) wav.delete() }
        return ok
    }

    /** Runs a codec to the end of its input. [feed] fills a buffer and returns its size and time, or null at the end. */
    private fun pump(codec: MediaCodec, alive: () -> Boolean, feed: (ByteBuffer) -> Pair<Int, Long>?, format: (MediaFormat) -> Unit, take: (ByteBuffer, MediaCodec.BufferInfo) -> Unit): Boolean {
        val info = MediaCodec.BufferInfo()
        var fed = false; var busy = false
        while (true) {
            if (!alive()) return false
            if (!fed) {
                // one input makes many outputs: waiting for room while finished ones lie there made this ten times slower
                val i = codec.dequeueInputBuffer(if (busy) 0 else WAIT_US)
                if (i >= 0) {
                    val got = feed(codec.getInputBuffer(i)!!.also { it.clear() })
                    if (got == null) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true } else codec.queueInputBuffer(i, 0, got.first, got.second, 0)
                }
            }
            val o = codec.dequeueOutputBuffer(info, if (fed) WAIT_US else 0)
            busy = o != MediaCodec.INFO_TRY_AGAIN_LATER
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) format(codec.outputFormat)
            else if (o >= 0) {
                // the encoder's setup bytes are in the format already
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) take(codec.getOutputBuffer(o)!!, info)
                codec.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return true
            }
        }
    }
}

/** Gives a finished file its real name only after its bytes are on the disk: a phone that loses power right after would otherwise keep a cut-short file that looks whole. */
internal fun File.sealAs(target: File): Boolean { java.io.RandomAccessFile(this, "rw").use { it.fd.sync() }; return renameTo(target) }
