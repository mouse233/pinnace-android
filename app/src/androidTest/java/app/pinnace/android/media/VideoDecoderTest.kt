package app.pinnace.android.media

import android.graphics.ImageFormat
import android.media.Image
import android.media.ImageReader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import app.pinnace.android.session.LaunchReveal
import app.pinnace.core.ffi.VideoCodec
import app.pinnace.core.ffi.VideoHeader
import app.pinnace.core.ffi.encodeVideoHeader
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Exercises real MediaCodec access units wrapped in the host's video packet layout. */
class VideoDecoderTest {

    @Test
    fun decodesH264Packets() {
        val packets = encodePackets(MediaFormat.MIMETYPE_VIDEO_AVC)
        withVideoHandler { handler ->
            decodePackets(VideoCodec.H264, packets, handler)
        }
    }

    @Test
    fun rendersHevcPacketsOntoASurface() {
        val mime = MediaFormat.MIMETYPE_VIDEO_HEVC
        val infos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filter { mime in it.supportedTypes }
        assumeTrue("the device needs an HEVC encoder and decoder for this test",
            infos.any { it.isEncoder } && infos.any { !it.isEncoder })
        val packets = encodePackets(mime)
        withVideoHandler { handler ->
            val imageArrived = CountDownLatch(1)
            ImageReader.newInstance(WIDTH, HEIGHT, ImageFormat.PRIVATE, 3).use { reader ->
                reader.setOnImageAvailableListener({
                    it.acquireLatestImage()?.use { imageArrived.countDown() }
                }, handler)
                val gate = LaunchReveal().apply { hold(1) }
                val firstPresented = AtomicLong(Long.MIN_VALUE)
                val firstNewPtsUs = System.nanoTime() / 1_000 + 2 * PTS_STEP_US
                gate.confirm(1, firstNewPtsUs - 1)
                gate.onKeyframe(firstNewPtsUs)
                decodePackets(
                    VideoCodec.HEVC,
                    packets,
                    handler,
                    reader.surface,
                    startUs = firstNewPtsUs - 2 * PTS_STEP_US,
                    canRender = gate::canSubmit,
                    onRendered = { pts ->
                        firstPresented.compareAndSet(Long.MIN_VALUE, pts)
                        gate.onPresented(pts)?.let { gate.finish(it) }
                    },
                )
                assertTrue("no frame reached the HEVC output surface", imageArrived.await(5, TimeUnit.SECONDS))
                assertTrue("a pre-launch frame reached the surface",
                    firstPresented.get() >= firstNewPtsUs)
                assertTrue("the target frame completed the reveal", !gate.isHolding)
            }
        }
    }

    private fun encodePackets(mime: String): List<VideoPacket> {
        val encoderInfo = checkNotNull(MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull {
            it.isEncoder && mime in it.supportedTypes
        }) { "this device has no $mime encoder" }
        val capabilities = encoderInfo.getCapabilitiesForType(mime)
        val colorFormat = capabilities.colorFormats.firstOrNull {
            it == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
        } ?: capabilities.colorFormats.firstOrNull {
            it == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar
        } ?: capabilities.colorFormats.firstOrNull {
            it == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
        }
        assertTrue("no YUV420 input colour format", colorFormat != null)

        val format = MediaFormat.createVideoFormat(mime, WIDTH, HEIGHT).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFormat!!)
            setInteger(MediaFormat.KEY_BIT_RATE, 800_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
        }
        val encoder = MediaCodec.createByCodecName(encoderInfo.name)
        val packets = mutableListOf<ByteArray>()
        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            val info = MediaCodec.BufferInfo()
            val parameterSets = mutableListOf<ByteArray>()
            var nextFrame = 0
            var inputDone = false
            var outputDone = false
            var sequence = 0u
            val deadline = System.nanoTime() + 10_000_000_000L

            while (!outputDone && System.nanoTime() < deadline) {
                if (!inputDone) {
                    val index = encoder.dequeueInputBuffer(10_000)
                    if (index >= 0) {
                        if (nextFrame < FRAME_COUNT) {
                            fillFrame(encoder, index, WIDTH, HEIGHT, nextFrame)
                            encoder.queueInputBuffer(index, 0, WIDTH * HEIGHT * 3 / 2, nextFrame * PTS_STEP_US, 0)
                            nextFrame += 1
                        } else {
                            encoder.queueInputBuffer(
                                index, 0, 0, FRAME_COUNT * PTS_STEP_US,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputDone = true
                        }
                    }
                }

                while (true) {
                    val output = encoder.dequeueOutputBuffer(info, 0)
                    if (output == MediaCodec.INFO_TRY_AGAIN_LATER || output < 0) break
                    if (info.size > 0) {
                        val buffer = encoder.getOutputBuffer(output)!!
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        val bytes = ByteArray(info.size)
                        buffer.get(bytes)
                        val nals = splitAnnexB(bytes)
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                            parameterSets += nals
                        } else {
                            val keyframe = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                            val units = if (keyframe) withParameterSets(nals, parameterSets) else nals
                            packets += protocolPacket(keyframe, sequence, units)
                            sequence += 1u
                        }
                    }
                    encoder.releaseOutputBuffer(output, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                }
            }
        } finally {
            try {
                encoder.stop()
            } catch (_: Exception) {
            }
            encoder.release()
        }

        assertTrue("the encoder produced ${packets.size} packets", packets.size == FRAME_COUNT)
        return packets.map { checkNotNull(VideoPacket.parse(it)) { "invalid video packet" } }
    }

    private fun decodePackets(
        codec: VideoCodec,
        packets: List<VideoPacket>,
        handler: Handler,
        surface: Surface? = null,
        startUs: Long = System.nanoTime() / 1_000,
        canRender: (Long) -> Boolean = { true },
        onRendered: (Long) -> Unit = {},
    ) {
        val decoded = CountDownLatch(FRAME_COUNT)
        val rendered = CountDownLatch(if (surface == null) 0 else 1)
        val failure = AtomicReference<String?>(null)
        val decoder = VideoDecoder(
            codec = codec,
            surface = surface,
            handler = handler,
            initialWidth = WIDTH,
            initialHeight = HEIGHT,
            maxFrameAgeUs = TimeUnit.SECONDS.toMicros(10),
            listener = object : VideoDecoder.Listener {
                override fun onOutputFormatChanged(width: Int, height: Int) = Unit
                override fun shouldRenderFrame(presentationTimeUs: Long) = canRender(presentationTimeUs)
                override fun onFrameRendered(presentationTimeUs: Long) {
                    onRendered(presentationTimeUs)
                    rendered.countDown()
                }
                override fun onFrameDecoded(presentationTimeUs: Long) = decoded.countDown()
                override fun onKeyframeNeeded() = Unit
                override fun onDecoderFailed(detail: String) {
                    failure.set(detail)
                    while (decoded.count > 0) decoded.countDown()
                    rendered.countDown()
                }
            },
        )
        try {
            packets.forEachIndexed { index, packet ->
                decoder.feed(packet, startUs + index * PTS_STEP_US)
            }
            decoder.signalEndOfStream()
            val complete = decoded.await(10, TimeUnit.SECONDS)
            assertTrue("decoder failed: ${failure.get()}", failure.get() == null)
            assertTrue("decoder did not produce all ${packets.size} frames", complete)
            assertTrue("codec did not report presenting a frame", rendered.await(5, TimeUnit.SECONDS))
        } finally {
            decoder.stop()
        }
    }

    private fun withVideoHandler(test: (Handler) -> Unit) {
        val thread = HandlerThread("video-decoder-test").apply { start() }
        try {
            test(Handler(thread.looper))
        } finally {
            thread.quitSafely()
            thread.join(5_000)
        }
    }

    private fun fillFrame(encoder: MediaCodec, index: Int, width: Int, height: Int, frame: Int) {
        val image = encoder.getInputImage(index)
        if (image != null) {
            fillImage(image, width, height, frame)
        } else {
            val buffer = encoder.getInputBuffer(index)!!
            buffer.clear()
            fillPlanar(buffer, width, height, frame)
        }
    }

    private fun fillImage(image: Image, width: Int, height: Int, frame: Int) {
        val luma = image.planes[0]
        for (row in 0 until height) {
            for (column in 0 until width) {
                val at = row * luma.rowStride + column * luma.pixelStride
                if (at < luma.buffer.capacity()) luma.buffer.put(at, valueAt(column, frame).toByte())
            }
        }
        for (planeIndex in 1..2) {
            val plane = image.planes[planeIndex]
            for (row in 0 until height / 2) {
                for (column in 0 until width / 2) {
                    val at = row * plane.rowStride + column * plane.pixelStride
                    if (at < plane.buffer.capacity()) plane.buffer.put(at, 128.toByte())
                }
            }
        }
    }

    private fun fillPlanar(buffer: ByteBuffer, width: Int, height: Int, frame: Int) {
        for (row in 0 until height) {
            for (column in 0 until width) {
                buffer.put(valueAt(column, frame).toByte())
            }
        }
        repeat(width * height / 4) { buffer.put(128.toByte()) }
        repeat(width * height / 4) { buffer.put(128.toByte()) }
    }

    private fun valueAt(column: Int, frame: Int): Int =
        ((column + frame * 12) * 255 / WIDTH).coerceIn(0, 255)

    private fun splitAnnexB(bytes: ByteArray): List<ByteArray> {
        val units = mutableListOf<ByteArray>()
        var cursor = 0
        var unitStart = -1
        while (cursor < bytes.size) {
            val startCode = startCodeLength(bytes, cursor)
            if (startCode > 0) {
                if (unitStart >= 0) units += bytes.copyOfRange(unitStart, cursor)
                cursor += startCode
                unitStart = cursor
            } else {
                cursor += 1
            }
        }
        if (unitStart in 0 until bytes.size) units += bytes.copyOfRange(unitStart, bytes.size)
        return units.filter { it.isNotEmpty() }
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

    private fun withParameterSets(nals: List<ByteArray>, parameterSets: List<ByteArray>): List<ByteArray> {
        fun isSpsOrPps(nal: ByteArray) = nal.isNotEmpty() && ((nal[0].toInt() and 0x1F) == 7 || (nal[0].toInt() and 0x1F) == 8)
        if (nals.any(::isSpsOrPps)) return nals
        return parameterSets + nals
    }

    private fun protocolPacket(keyframe: Boolean, sequence: UInt, units: List<ByteArray>): ByteArray {
        val sentAt = (sequence.toLong() * PTS_STEP_US).toULong()
        val header = encodeVideoHeader(VideoHeader(keyframe, sequence, sentAt))
        val bytes = ByteArray(header.size + units.sumOf { 4 + it.size })
        header.copyInto(bytes)
        var offset = header.size
        for (unit in units) {
            bytes[offset] = (unit.size ushr 24).toByte()
            bytes[offset + 1] = (unit.size ushr 16).toByte()
            bytes[offset + 2] = (unit.size ushr 8).toByte()
            bytes[offset + 3] = unit.size.toByte()
            offset += 4
            unit.copyInto(bytes, offset)
            offset += unit.size
        }
        return bytes
    }

    private companion object {
        const val WIDTH = 320
        const val HEIGHT = 240
        const val FRAME_COUNT = 6
        const val PTS_STEP_US = 33_333L
    }
}
