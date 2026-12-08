package app.pinnace.android.media

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import app.pinnace.core.ffi.AudioCodec
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Plays the host's audio (protocol v1, section 7): 48 kHz stereo, 10 ms frames, AAC-ELD or Opus.
 * A new decoder and track are made per session; an empty packet flushes the decoder, because the
 * host starts afresh after digital silence.
 *
 * [AudioCodecs.available] decides which codecs are offered; a device without a usable decoder
 * simply does not offer that codec, and the session says why when the host picks something else.
 */
class AudioPlayer(
    private val codec: AudioCodec,
    private val listener: Listener,
) {

    interface Listener {
        fun onAudioFailed(detail: String)
    }

    private val queueLock = Any()
    private val queue = ArrayDeque<ByteArray>()
    private val running = AtomicBoolean(false)
    private var thread: Thread? = null

    private val mime: String = AudioFormats.mime(codec)

    /** Whether this device has a decoder that accepts the codec's configuration. */
    fun canStart(): Boolean = AudioFormats.canConfigure(codec)

    fun start() {
        if (!running.compareAndSet(false, true)) return
        thread = Thread({ loop() }, "pinnace-audio").apply { start() }
    }

    /** One codec frame, or an empty array to reset after the host's silence. */
    fun feed(packet: ByteArray) {
        if (!running.get()) return
        synchronized(queueLock) {
            if (queue.size >= MAX_QUEUED) queue.removeFirst()
            queue.addLast(packet)
        }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        thread?.join(1_000)
        thread = null
        synchronized(queueLock) { queue.clear() }
    }

    private fun loop() {
        var decoder: MediaCodec? = null
        var track: AudioTrack? = null
        var presentationTimeUs = 0L
        val info = MediaCodec.BufferInfo()
        try {
            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(AudioFormats.format(codec), null, null, 0)
            decoder.start()
            track = createTrack()?.also { it.play() }

            while (running.get()) {
                val packet = synchronized(queueLock) { queue.removeFirstOrNull() }
                if (packet != null) {
                    if (packet.isEmpty()) {
                        decoder.flush()
                        continue
                    }
                    if (!queueInput(decoder, packet, presentationTimeUs)) continue
                    presentationTimeUs += FRAME_US
                } else {
                    Thread.sleep(2)
                }
                drain(decoder, info, track)
            }
        } catch (error: Throwable) {
            if (running.get()) {
                listener.onAudioFailed(error.message ?: error.javaClass.simpleName)
            }
        } finally {
            try {
                track?.stop()
            } catch (_: Exception) {
            }
            try {
                track?.release()
            } catch (_: Exception) {
            }
            try {
                decoder?.stop()
            } catch (_: Exception) {
            }
            try {
                decoder?.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun createTrack(): AudioTrack? {
        val minimum = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minimum <= 0) return null
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build(),
            )
            .setBufferSizeInBytes(minimum * 4)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    private fun queueInput(decoder: MediaCodec, packet: ByteArray, presentationTimeUs: Long): Boolean {
        while (running.get()) {
            val index = decoder.dequeueInputBuffer(10_000)
            if (index < 0) {
                drain(decoder, MediaCodec.BufferInfo(), null)
                continue
            }
            val buffer = decoder.getInputBuffer(index) ?: return false
            buffer.clear()
            buffer.put(packet)
            decoder.queueInputBuffer(index, 0, packet.size, presentationTimeUs, 0)
            return true
        }
        return false
    }

    private fun drain(decoder: MediaCodec, info: MediaCodec.BufferInfo, track: AudioTrack?) {
        while (true) {
            when (val index = decoder.dequeueOutputBuffer(info, 0)) {
                MediaCodec.INFO_TRY_AGAIN_LATER -> return
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Unit
                else -> {
                    if (index < 0) return
                    if (info.size > 0 && track != null) {
                        val buffer = decoder.getOutputBuffer(index)
                        if (buffer != null) {
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            val pcm = ByteArray(info.size)
                            buffer.get(pcm)
                            track.write(pcm, 0, pcm.size)
                        }
                    }
                    decoder.releaseOutputBuffer(index, false)
                }
            }
        }
    }

    private companion object {
        const val SAMPLE_RATE = 48_000
        const val CHANNELS = 2
        const val FRAME_US = 10_000L
        const val MAX_QUEUED = 32
    }
}
