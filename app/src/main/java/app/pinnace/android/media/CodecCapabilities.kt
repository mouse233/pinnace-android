package app.pinnace.android.media

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import app.pinnace.core.ffi.VideoCodec

/** What the session may advertise beyond an SDR 4:2:0 picture. */
internal data class VideoSupport(
    val fullChroma: Boolean,
    val hdr: Boolean,
) {
    companion object {
        val None = VideoSupport(fullChroma = false, hdr = false)
    }
}

/**
 * What this device can decode in hardware or software. PinnaceHost v0.1.7 only encodes HEVC, so a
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

    /**
     * Asks the device's HEVC decoders whether they can decode 4:4:4 chroma and HDR (10-bit HLG).
     * The protocol applies both only to HEVC, so an offer without HEVC keeps them off. A decoder
     * that reports the capability is trusted to decode the stream the host then sends; the host is
     * told through `SessionOptions.fullChroma` and `hdr`.
     */
    internal fun videoSupport(codecs: List<VideoCodec>): VideoSupport {
        if (VideoCodec.HEVC !in codecs) return VideoSupport.None
        val mime = MediaFormat.MIMETYPE_VIDEO_HEVC
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        var fullChroma = false
        var hdr = false
        for (info in list.codecInfos) {
            if (info.isEncoder) continue
            if (info.supportedTypes.none { it.equals(mime, ignoreCase = true) }) continue
            val capabilities = runCatching { info.getCapabilitiesForType(mime) }.getOrNull()
                ?: continue
            if (capabilities.colorFormats.any {
                    it == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV444Flexible
                } ||
                capabilities.profileLevels.any {
                    it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain444
                }
            ) {
                fullChroma = true
            }
            if (capabilities.profileLevels.any {
                    it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 ||
                        it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus
                }
            ) {
                hdr = true
            }
            if (fullChroma && hdr) break
        }
        return sessionVideoSupport(codecs, hevcFullChroma = fullChroma, hevcHdr = hdr)
    }

    fun mimeFor(codec: VideoCodec): String = when (codec) {
        VideoCodec.HEVC -> MediaFormat.MIMETYPE_VIDEO_HEVC
        VideoCodec.H264 -> MediaFormat.MIMETYPE_VIDEO_AVC
    }
}

/**
 * The capability decision, separate from [MediaCodecList] so it is testable on the JVM. Only HEVC
 * carries 4:4:4 and HDR in this protocol, so an H.264-only offer keeps both off.
 */
internal fun sessionVideoSupport(
    offered: List<VideoCodec>,
    hevcFullChroma: Boolean,
    hevcHdr: Boolean,
): VideoSupport = if (VideoCodec.HEVC in offered) {
    VideoSupport(fullChroma = hevcFullChroma, hdr = hevcHdr)
} else {
    VideoSupport.None
}
