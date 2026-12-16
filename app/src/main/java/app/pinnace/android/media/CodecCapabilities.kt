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

    private data class Probe(val codecs: List<VideoCodec>, val support: VideoSupport)

    // Codec enumeration and capability queries are binder-backed and slow enough to feel on every
    // reconnect. A device's decoders do not change within a process, so probe once and share; an
    // empty answer is not kept in case the codec list was briefly incomplete.
    @Volatile
    private var cached: Probe? = null

    private fun probe(): Probe = cached ?: synchronized(this) {
        cached ?: probeUncached().also { if (it.codecs.isNotEmpty()) cached = it }
    }

    private fun probeUncached(): Probe {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        var hasHevc = false
        var hasAvc = false
        var fullChroma = false
        var hdr = false
        val hevcMime = MediaFormat.MIMETYPE_VIDEO_HEVC
        for (info in list.codecInfos) {
            if (info.isEncoder) continue
            val types = info.supportedTypes
            val isHevc = types.any { it.equals(hevcMime, ignoreCase = true) }
            val isAvc = types.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) }
            if (!isHevc && !isAvc) continue
            if (isHevc) hasHevc = true
            if (isAvc) hasAvc = true
            // 4:4:4 and HDR are HEVC-only in this protocol, so other decoders need no deep probe.
            if (!isHevc || (fullChroma && hdr)) continue
            val capabilities = runCatching { info.getCapabilitiesForType(hevcMime) }.getOrNull()
                ?: continue
            if (!fullChroma && (capabilities.colorFormats.any {
                    it == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV444Flexible
                } ||
                capabilities.profileLevels.any {
                    it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain444
                })
            ) {
                fullChroma = true
            }
            if (!hdr && capabilities.profileLevels.any {
                    it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 ||
                        it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus
                }
            ) {
                hdr = true
            }
        }
        val codecs = buildList {
            if (hasHevc) add(VideoCodec.HEVC)
            if (hasAvc) add(VideoCodec.H264)
        }
        return Probe(codecs, sessionVideoSupport(codecs, fullChroma, hdr))
    }

    fun videoCodecs(): List<VideoCodec> = probe().codecs

    /**
     * What the device's HEVC decoders offer beyond SDR 4:2:0: 4:4:4 chroma and HDR (10-bit HLG).
     * The protocol applies both only to HEVC, so an offer without HEVC keeps them off. A decoder
     * that reports the capability is trusted to decode the stream the host then sends; the host is
     * told through `SessionOptions.fullChroma` and `hdr`. The result is probed once per process.
     */
    internal fun videoSupport(codecs: List<VideoCodec>): VideoSupport =
        if (VideoCodec.HEVC in codecs) probe().support else VideoSupport.None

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
