package app.pinnace.android.media

import android.media.MediaCodec
import android.media.MediaFormat
import android.view.Surface
import app.pinnace.core.ffi.VideoCodec
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Decodes video packets onto a [Surface]. One thread owns the codec: it takes packets from a small queue
 * and drains output buffers. Packets are Annex B access units, one per picture, exactly as the host
 * sends them (see [VideoPacket]); the decoder is never fed a partial picture.
 *
 * A [surface] of null runs the decoder in ByteBuffer mode, which only tests use.
 */
class VideoDecoder(
    private val codec: VideoCodec,
    private val surface: Surface?,
    private val initialWidth: Int = 1920,
    private val initialHeight: Int = 1080,
    private val listener: Listener,
) {

    interface Listener {
        fun onOutputFormatChanged(width: Int, height: Int)
        fun onFrameRendered(presentationTimeUs: Long)
        fun onFramesDropped()
        fun onDecoderFailed(detail: String)
    }

    private class Entry(val packet: VideoPacket, val presentationTimeUs: Long)

    private val queueLock = Any()
    private val queue = ArrayDeque<Entry>()
    private val running = AtomicBoolean(false)
    private val endRequested = AtomicBoolean(false)
    private var thread: Thread? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return
        thread = Thread({ loop() }, "pinnace-video-decoder").apply {
            priority = Thread.NORM_PRIORITY + 1
            start()
        }
    }

    /**
     * Queues one picture. Returns false when the queue was full and a frame was dropped; an older
     * non-keyframe is evicted before the keyframe, since dropping a keyframe costs a full resync.
     */
    fun feed(packet: VideoPacket, presentationTimeUs: Long): Boolean {
        val entry = Entry(packet, presentationTimeUs)
        val dropped = synchronized(queueLock) {
            var evicted = false
            if (queue.size >= QUEUE_DEPTH) {
                val victim = queue.indexOfFirst { !it.packet.keyframe }.takeIf { it >= 0 } ?: 0
                queue.removeAt(victim)
                evicted = true
            }
            queue.addLast(entry)
            evicted
        }
        if (dropped) listener.onFramesDropped()
        return !dropped
    }

    /** Queues an end-of-stream marker so the decoder flushes; used when the stream ends cleanly. */
    fun signalEndOfStream() {
        endRequested.set(true)
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        thread?.join(1_000)
        thread = null
        synchronized(queueLock) { queue.clear() }
    }

    private fun loop() {
        val mime = CodecCapabilities.mimeFor(codec)
        var decoder: MediaCodec? = null
        val info = MediaCodec.BufferInfo()
        try {
            // The codec is configured from the first keyframe's parameter sets, which is the only
            // point where a stream that begins mid-GOP can be started reliably.
            while (running.get() && decoder == null) {
                val entry = synchronized(queueLock) { queue.removeFirstOrNull() }
                if (entry == null) {
                    Thread.sleep(2)
                    continue
                }
                if (!entry.packet.keyframe) {
                    listener.onFramesDropped()
                    continue
                }
                decoder = createDecoder(mime, entry.packet)
                decoder.start()
                if (!queueInput(decoder, entry)) continue
                drainOutput(decoder, info)
            }

            while (running.get()) {
                val active = decoder ?: break
                val entry = synchronized(queueLock) { queue.removeFirstOrNull() }
                if (entry != null) {
                    if (!queueInput(active, entry)) continue
                } else {
                    // End of stream only after every queued picture went in, or the decoder would
                    // see the marker ahead of the frames that follow the keyframe.
                    if (endRequested.compareAndSet(true, false)) {
                        queueEndOfStream(active)
                    } else {
                        Thread.sleep(2)
                    }
                }
                drainOutput(active, info)
            }
        } catch (error: Throwable) {
            if (running.get()) {
                listener.onDecoderFailed(error.message ?: error.javaClass.simpleName)
            }
        } finally {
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

    /** Configures the decoder with the first keyframe's SPS/PPS (and VPS for HEVC) as `csd-0`/`csd-1`. */
    private fun createDecoder(mime: String, firstPacket: VideoPacket): MediaCodec {
        val created = MediaCodec.createDecoderByType(mime)
        val format = MediaFormat.createVideoFormat(mime, initialWidth, initialHeight).apply {
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, MAX_INPUT_SIZE)
        }
        val units = annexBNalUnits(firstPacket.annexB)
        val sets = parameterSets(units, firstPacket.annexB)
        for ((key, value) in sets) {
            format.setByteBuffer(key, java.nio.ByteBuffer.wrap(value))
        }
        created.configure(format, surface, null, 0)
        return created
    }

    private fun queueInput(decoder: MediaCodec, entry: Entry): Boolean {
        while (running.get()) {
            val index = decoder.dequeueInputBuffer(INPUT_TIMEOUT_US)
            if (index < 0) {
                drainOutput(decoder, MediaCodec.BufferInfo())
                continue
            }
            val buffer = decoder.getInputBuffer(index) ?: return false
            buffer.clear()
            buffer.put(entry.packet.annexB)
            decoder.queueInputBuffer(index, 0, entry.packet.annexB.size, entry.presentationTimeUs, 0)
            return true
        }
        return false
    }

    private fun queueEndOfStream(decoder: MediaCodec) {
        while (running.get()) {
            val index = decoder.dequeueInputBuffer(INPUT_TIMEOUT_US)
            if (index < 0) {
                drainOutput(decoder, MediaCodec.BufferInfo())
                continue
            }
            decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            return
        }
    }

    private fun drainOutput(decoder: MediaCodec, info: MediaCodec.BufferInfo) {
        while (true) {
            when (val index = decoder.dequeueOutputBuffer(info, 0)) {
                MediaCodec.INFO_TRY_AGAIN_LATER -> return

                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val format = decoder.outputFormat
                    val width = format.getInteger(MediaFormat.KEY_WIDTH)
                    val height = format.getInteger(MediaFormat.KEY_HEIGHT)
                    listener.onOutputFormatChanged(width, height)
                }

                else -> {
                    if (index < 0) return
                    val hasPicture = info.size > 0
                    decoder.releaseOutputBuffer(index, hasPicture && surface != null)
                    if (hasPicture) listener.onFrameRendered(info.presentationTimeUs)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    private class NalUnit(val headerStart: Int, val end: Int, val type: Int)

    private fun annexBNalUnits(bytes: ByteArray): List<NalUnit> {
        val units = mutableListOf<NalUnit>()
        var cursor = 0
        var headerStart = -1
        var payloadStart = -1
        while (cursor < bytes.size) {
            val startCode = startCodeLength(bytes, cursor)
            if (startCode > 0) {
                if (payloadStart in 0 until bytes.size) {
                    units += NalUnit(headerStart, cursor, nalType(bytes, payloadStart))
                }
                headerStart = cursor
                payloadStart = cursor + startCode
                cursor = payloadStart
            } else {
                cursor += 1
            }
        }
        if (payloadStart in 0 until bytes.size) {
            units += NalUnit(headerStart, bytes.size, nalType(bytes, payloadStart))
        }
        return units
    }

    private fun startCodeLength(bytes: ByteArray, index: Int): Int {
        if (index + 4 <= bytes.size && bytes[index] == 0.toByte() && bytes[index + 1] == 0.toByte() &&
            bytes[index + 2] == 0.toByte() && bytes[index + 3] == 1.toByte()
        ) {
            return 4
        }
        if (index + 3 <= bytes.size && bytes[index] == 0.toByte() && bytes[index + 1] == 0.toByte() &&
            bytes[index + 2] == 1.toByte()
        ) {
            return 3
        }
        return 0
    }

    private fun nalType(bytes: ByteArray, at: Int): Int = when (codec) {
        VideoCodec.H264 -> bytes[at].toInt() and 0x1F
        VideoCodec.HEVC -> (bytes[at].toInt() shr 1) and 0x3F
    }

    private fun parameterSets(units: List<NalUnit>, bytes: ByteArray): List<Pair<String, ByteArray>> {
        fun slice(unit: NalUnit): ByteArray = bytes.copyOfRange(unit.headerStart, unit.end)
        return when (codec) {
            VideoCodec.H264 -> buildList {
                units.firstOrNull { it.type == 7 }?.let { add("csd-0" to slice(it)) }
                units.firstOrNull { it.type == 8 }?.let { add("csd-1" to slice(it)) }
            }

            VideoCodec.HEVC -> buildList {
                val vps = units.firstOrNull { it.type == 32 }?.let { slice(it) }
                val sps = units.firstOrNull { it.type == 33 }?.let { slice(it) }
                val combined = when {
                    vps != null && sps != null -> vps + sps
                    vps != null -> vps
                    else -> sps
                }
                combined?.let { add("csd-0" to it) }
                units.firstOrNull { it.type == 34 }?.let { add("csd-1" to slice(it)) }
            }
        }
    }

    private companion object {
        const val QUEUE_DEPTH = 16
        const val MAX_INPUT_SIZE = 8 * 1024 * 1024
        const val INPUT_TIMEOUT_US = 10_000L
    }
}
