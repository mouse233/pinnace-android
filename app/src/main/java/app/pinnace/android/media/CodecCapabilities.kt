package app.pinnace.android.media

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import app.pinnace.core.ffi.VideoCodec

/**
 * What this device can decode in hardware or software. PinnaceHost v0.1.5 only encodes HEVC, so a
 * device without any HEVC decoder cannot start a session with it even though the protocol also names
 * H.264.
 */
object CodecCapabilities {

    fun videoCodecs(): List<VideoCodec> {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        fun has(mime: String): Boolean = list.codecInfos.any { info ->
            !info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
        }
        return buildList {
            if (has(MediaFormat.MIMETYPE_VIDEO_HEVC)) add(VideoCodec.HEVC)
            if (has(MediaFormat.MIMETYPE_VIDEO_AVC)) add(VideoCodec.H264)
        }
    }

    /** Whether [codec] can decode 10-bit 4:4:4; the MVP keeps both off regardless. */
    fun supportsHighProfile(codec: VideoCodec): Boolean {
        val mime = mimeFor(codec)
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        return list.codecInfos.any { info ->
            !info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) } &&
                info.getCapabilitiesForType(mime).colorFormats.any {
                    it == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV444Flexible
                }
        }
    }

    fun mimeFor(codec: VideoCodec): String = when (codec) {
        VideoCodec.HEVC -> MediaFormat.MIMETYPE_VIDEO_HEVC
        VideoCodec.H264 -> MediaFormat.MIMETYPE_VIDEO_AVC
    }
}
