package app.pinnace.android.media

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Handler
import android.os.Trace
import android.view.Surface
import app.pinnace.core.ffi.VideoCodec
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/** Receives complete access units, and owns a codec on the session's video handler. */
internal class VideoDecoder(
    private val codec: VideoCodec,
    private val surface: Surface?,
    private val handler: Handler,
    private val initialWidth: Int = 1920,
    private val initialHeight: Int = 1080,
    private val listener: Listener,
    maxFrameAgeUs: Long = MAX_FRAME_AGE_US,
) {
    interface Listener {
        fun onOutputFormatChanged(width: Int, height: Int)
        fun shouldRenderFrame(presentationTimeUs: Long): Boolean = true
        fun onFrameSubmitted(presentationTimeUs: Long) {}
        fun onFrameRendered(presentationTimeUs: Long)
        fun onFrameDecoded(presentationTimeUs: Long) {}
        fun onKeyframeNeeded()
        fun onDecoderFailed(detail: String)
    }

    private data class Picture(val packet: VideoPacket, val presentationTimeUs: Long)

    private val queueLock = Any()
    private val queue = VideoFrameQueue<Picture>(
        maxFrameAgeUs, MAX_QUEUED_FRAMES, listener::onKeyframeNeeded,
    )
    private val running = AtomicBoolean(true)
    private val endRequested = AtomicBoolean(false)
    private val pumpPosted = AtomicBoolean(false)
    private val pump = Runnable {
        pumpPosted.set(false)
        whileActive { submitPictures() }
    }

    // The codec and its buffer indices are only used on the handler.
    private var decoder: MediaCodec? = null
    private val availableInputs = ArrayDeque<Int>()
    private var firstPicture: VideoFrameQueue.Entry<Picture>? = null
    private var inputEnded = false

    fun feed(packet: VideoPacket, presentationTimeUs: Long, arrivalUs: Long = nowUs()) {
        val entry = VideoFrameQueue.Entry(
            packet.sequence, packet.keyframe, arrivalUs, Picture(packet, presentationTimeUs),
        )
        synchronized(queueLock) {
            if (!running.get()) return
            queue.offer(entry, nowUs())
        }
        schedulePump()
    }

    fun needsKeyframe(): Boolean = synchronized(queueLock) { queue.needsKeyframe }

    /** Submits the end marker after queued pictures, so buffered output can be drained. */
    fun signalEndOfStream() {
        endRequested.set(true)
        schedulePump()
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        handler.removeCallbacks(pump)
        synchronized(queueLock) { queue.clear() }
        handler.post { releaseCodec() }
    }

    private fun schedulePump() {
        if (running.get() && pumpPosted.compareAndSet(false, true)) handler.post(pump)
    }

    private fun submitPictures() {
        if (inputEnded) return
        val active = decoder ?: run {
            val first = pollPicture() ?: return
            // Configuration takes time on some devices. Keep the startup keyframe for the first
            // codec input; the age limit still applies to the packets accumulated behind it.
            firstPicture = first
            createDecoder(first.value.packet).also {
                decoder = it
                it.start()
            }
        }

        while (running.get() && availableInputs.isNotEmpty()) {
            val entry = firstPicture ?: pollPicture()
            if (entry == null) {
                if (endRequested.get()) {
                    inputEnded = true
                    active.queueInputBuffer(
                        availableInputs.removeFirst(), 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                    )
                }
                return
            }
            firstPicture = null
            val index = availableInputs.removeFirst()
            val (packet, presentationTimeUs) = entry.value
            val buffer = checkNotNull(active.getInputBuffer(index))
            buffer.clear()
            if (Trace.isEnabled()) {
                Trace.setCounter("Pinnace receive to video input (us)", nowUs() - entry.arrivalUs)
            }
            packet.writeAnnexB(buffer)
            active.queueInputBuffer(index, 0, packet.byteCount, presentationTimeUs, 0)
        }
    }

    private fun pollPicture(): VideoFrameQueue.Entry<Picture>? =
        synchronized(queueLock) { queue.poll(nowUs()) }

    private val callback = object : MediaCodec.Callback() {
        override fun onInputBufferAvailable(codec: MediaCodec, index: Int) {
            if (codec !== decoder || inputEnded) return
            whileActive {
                availableInputs.addLast(index)
                submitPictures()
            }
        }

        override fun onOutputBufferAvailable(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
            if (codec !== decoder) return
            whileActive {
                val hasPicture = info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0
                val render = hasPicture && surface?.isValid == true && running.get() &&
                    listener.shouldRenderFrame(info.presentationTimeUs)
                if (render && Trace.isEnabled()) {
                    Trace.setCounter("Pinnace receive to video output (us)", nowUs() - info.presentationTimeUs)
                }
                codec.releaseOutputBuffer(index, render)
                if (render) listener.onFrameSubmitted(info.presentationTimeUs)
                if (hasPicture) listener.onFrameDecoded(info.presentationTimeUs)
            }
        }

        override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) {
            if (codec !== decoder) return
            whileActive {
                listener.onOutputFormatChanged(
                    format.getInteger(MediaFormat.KEY_WIDTH),
                    format.getInteger(MediaFormat.KEY_HEIGHT),
                )
            }
        }

        override fun onError(codec: MediaCodec, error: MediaCodec.CodecException) {
            if (codec === decoder) fail(error)
        }
    }

    private fun createDecoder(firstPacket: VideoPacket): MediaCodec {
        val mime = CodecCapabilities.mimeFor(codec)
        val format = MediaFormat.createVideoFormat(mime, initialWidth, initialHeight).apply {
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, MAX_INPUT_SIZE)
            when (codec) {
                VideoCodec.H264 -> {
                    val sets = firstPacket.parameterSets({ it.toInt() and 0x1F }, 7, 8)
                    sets[7]?.let { setByteBuffer("csd-0", ByteBuffer.wrap(it)) }
                    sets[8]?.let { setByteBuffer("csd-1", ByteBuffer.wrap(it)) }
                }

                VideoCodec.HEVC -> {
                    val sets = firstPacket.parameterSets({ (it.toInt() ushr 1) and 0x3F }, 32, 33, 34)
                    if (sets.isNotEmpty()) {
                        val csd = ByteBuffer.allocate(sets.values.sumOf { it.size })
                        for (type in 32..34) sets[type]?.let { csd.put(it) }
                        csd.flip()
                        setByteBuffer("csd-0", csd)
                    }
                    // HDR is 10-bit BT.2100 HLG, which since PinnaceHost v0.1.7 names its primaries
                    // but no transfer function. Say what it is here, or the Surface is handed HLG
                    // samples tagged as an ordinary SDR picture. An 8-bit stream keeps what its
                    // parameter set declares.
                    if ((sets[33]?.let(HevcSps::bitDepth) ?: 8) > 8) {
                        setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT2020)
                        setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_HLG)
                    }
                }
            }
        }

        val preferred = MediaCodec.createDecoderByType(mime)
        val lowLatency = runCatching {
            preferred.codecInfo.getCapabilitiesForType(mime)
                .isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_LowLatency)
        }.getOrDefault(false)
        if (lowLatency) format.setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
        try {
            return configure(preferred, format)
        } catch (error: Exception) {
            if (!lowLatency) throw error
            // Some codec implementations reject the flag at configuration time despite advertising it.
            format.setInteger(MediaFormat.KEY_LOW_LATENCY, 0)
            return configure(MediaCodec.createDecoderByType(mime), format)
        }
    }

    private fun configure(created: MediaCodec, format: MediaFormat): MediaCodec {
        try {
            created.setCallback(callback, handler)
            if (surface != null) {
                created.setOnFrameRenderedListener({ codec, presentationTimeUs, renderedNs ->
                    if (codec === decoder && running.get()) {
                        val elapsedUs = renderedNs / 1_000 - presentationTimeUs
                        if (elapsedUs >= 0 && Trace.isEnabled()) {
                            Trace.setCounter("Pinnace receive to video Surface (us)", elapsedUs)
                        }
                        listener.onFrameRendered(presentationTimeUs)
                    }
                }, handler)
            }
            created.configure(format, surface, null, 0)
            return created
        } catch (error: Exception) {
            try {
                created.release()
            } catch (releaseError: Exception) {
                error.addSuppressed(releaseError)
            }
            throw error
        }
    }

    private inline fun whileActive(action: () -> Unit) {
        if (!running.get()) return
        try {
            action()
        } catch (error: Exception) {
            fail(error)
        }
    }

    private fun fail(error: Exception) {
        if (!running.compareAndSet(true, false)) return
        synchronized(queueLock) { queue.clear() }
        releaseCodec()
        listener.onDecoderFailed(error.message ?: error.javaClass.simpleName)
    }

    private fun releaseCodec() {
        val active = decoder
        decoder = null
        firstPicture = null
        availableInputs.clear()
        if (active != null) {
            try {
                active.release()
            } catch (_: Exception) {
                // The codec may already have failed. Detach its callbacks either way.
            }
        }
    }

    private fun nowUs(): Long = System.nanoTime() / 1_000

    private companion object {
        const val MAX_FRAME_AGE_US = 75_000L
        const val MAX_QUEUED_FRAMES = 8
        const val MAX_INPUT_SIZE = 8 * 1024 * 1024
    }
}
