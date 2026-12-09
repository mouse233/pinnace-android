package app.pinnace.android.media

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.os.Trace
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


    fun start() {
        if (!running.compareAndSet(false, true)) return
        Thread({ loop() }, "pinnace-audio").start()
    }

    /** One codec frame, or an empty array to reset after the host's silence. */
    fun feed(packet: ByteArray) {
        synchronized(queueLock) {
            if (!running.get()) return
            if (queue.size >= MAX_QUEUED) queue.removeFirst()
            queue.addLast(packet)
        }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        synchronized(queueLock) { queue.clear() }
    }

    private fun loop() {
        var decoder: MediaCodec? = null
        var track: AudioTrack? = null
        var presentationTimeUs = 0L
        val info = MediaCodec.BufferInfo()
        try {
            decoder = MediaCodec.createDecoderByType(AudioFormats.mime(codec))
            decoder.configure(AudioFormats.format(codec), null, null, 0)
            decoder.start()
            track = createTrack().also { it.play() }

            while (running.get()) {
                val packet = synchronized(queueLock) { queue.removeFirstOrNull() }
                if (packet != null) {
                    if (packet.isEmpty()) {
                        decoder.flush()
                        continue
                    }
                    if (!queueInput(decoder, packet, presentationTimeUs, info, track)) continue
                    presentationTimeUs += FRAME_US
                } else {
                    Thread.sleep(2)
                }
                drain(decoder, info, track)
            }
        } catch (error: Throwable) {
            if (running.getAndSet(false)) {
                synchronized(queueLock) { queue.clear() }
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

    private fun createTrack(): AudioTrack {
        val minimum = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        check(minimum > 0) { "AudioTrack cannot play 48 kHz stereo PCM." }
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
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
    }

    private fun queueInput(
        decoder: MediaCodec,
        packet: ByteArray,
        presentationTimeUs: Long,
        info: MediaCodec.BufferInfo,
        track: AudioTrack,
    ): Boolean {
        while (running.get()) {
            val index = decoder.dequeueInputBuffer(10_000)
            if (index < 0) {
                drain(decoder, info, track)
                continue
            }
            val buffer = checkNotNull(decoder.getInputBuffer(index))
            buffer.clear()
            buffer.put(packet)
            decoder.queueInputBuffer(index, 0, packet.size, presentationTimeUs, 0)
            return true
        }
        return false
    }

    private fun drain(decoder: MediaCodec, info: MediaCodec.BufferInfo, track: AudioTrack) {
        while (running.get()) {
            when (val index = decoder.dequeueOutputBuffer(info, 0)) {
                MediaCodec.INFO_TRY_AGAIN_LATER -> return
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Unit
                else -> {
                    if (index < 0) return
                    try {
                        if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            val buffer = checkNotNull(decoder.getOutputBuffer(index))
                            buffer.limit(info.offset + info.size)
                            buffer.position(info.offset)
                            while (running.get() && buffer.hasRemaining()) {
                                val written = track.write(buffer, buffer.remaining(), AudioTrack.WRITE_BLOCKING)
                                check(written > 0) { "AudioTrack.write returned $written." }
                            }
                            if (Trace.isEnabled()) Trace.setCounter("Pinnace audio underruns", track.underrunCount.toLong())
                        }
                    } finally {
                        decoder.releaseOutputBuffer(index, false)
                    }
                }
            }
        }
    }

    private companion object {
        const val SAMPLE_RATE = 48_000
        const val FRAME_US = 10_000L
        const val MAX_QUEUED = 32
    }
}
