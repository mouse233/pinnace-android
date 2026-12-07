package app.pinnace.android.media

import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import app.pinnace.core.ffi.VideoCodec
import app.pinnace.core.ffi.VideoHeader
import app.pinnace.core.ffi.encodeVideoHeader
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Encodes real H.264 access units on the device, wraps them in the protocol's video packet layout,
 * parses them with [VideoPacket], and decodes them with [VideoDecoder]. This proves the NAL walk and
 * the decoder wiring; it is not a remote session and makes no claim about PinnaceHost.
 */
class VideoDecoderTest {

    @Test
    fun decodesPacketsBuiltLikeTheHosts() {
        val encoderInfo = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull { info ->
            info.isEncoder && info.supportedTypes.any {
                it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true)
            }
        }
        assertTrue("this device has no H.264 encoder", encoderInfo != null)
        val mime = MediaFormat.MIMETYPE_VIDEO_AVC
        val capabilities = encoderInfo!!.getCapabilitiesForType(mime)
        val colorFormat = capabilities.colorFormats.firstOrNull {
            it == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
        } ?: capabilities.colorFormats.firstOrNull {
            it == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar
        } ?: capabilities.colorFormats.firstOrNull {
            it == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
        }
        assertTrue("no YUV420 input colour format", colorFormat != null)

        val width = 320
        val height = 240
        val frameCount = 6
        val format = MediaFormat.createVideoFormat(mime, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFormat!!)
            setInteger(MediaFormat.KEY_BIT_RATE, 800_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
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
                        if (nextFrame < frameCount) {
                            fillFrame(encoder, index, width, height, nextFrame)
                            encoder.queueInputBuffer(index, 0, width * height * 3 / 2, nextFrame * PTS_STEP_US, 0)
                            nextFrame += 1
                        } else {
                            encoder.queueInputBuffer(
                                index, 0, 0, frameCount * PTS_STEP_US,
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

        assertTrue("the encoder produced no packets", packets.isNotEmpty())
        val parsed = packets.mapNotNull(VideoPacket::parse)
        assertTrue("some packet did not parse", parsed.size == packets.size)

        val rendered = CountDownLatch(frameCount)
        val failure = AtomicReference<String?>(null)
        val decoder = VideoDecoder(
            codec = VideoCodec.H264,
            surface = null,
            initialWidth = width,
            initialHeight = height,
            listener = object : VideoDecoder.Listener {
                override fun onOutputFormatChanged(width: Int, height: Int) = Unit
                override fun onFrameRendered(presentationTimeUs: Long) {
                    if (rendered.count > 0) rendered.countDown()
                }

                override fun onFramesDropped() = Unit
                override fun onDecoderFailed(detail: String) {
                    failure.set(detail)
                    while (rendered.count > 0) rendered.countDown()
                }
            },
        )
        try {
            decoder.start()
            parsed.forEachIndexed { index, packet ->
                decoder.feed(packet, index * PTS_STEP_US)
            }
            decoder.signalEndOfStream()
            val ok = rendered.await(10, TimeUnit.SECONDS)
            assertTrue("decoder failed: ${failure.get()}", failure.get() == null)
            assertTrue("decoder produced no frames", ok)
        } finally {
            decoder.stop()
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
        ((column + frame * 12) * 255 / 320).coerceIn(0, 255)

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
        const val PTS_STEP_US = 33_333L
    }
}
