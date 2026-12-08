package app.pinnace.android.media

import app.pinnace.core.ffi.VideoCodec
import org.junit.Assert.assertEquals
import org.junit.Test

class CodecCapabilitiesTest {

    @Test
    fun `an h264 only offer keeps chroma and hdr off`() {
        val support = sessionVideoSupport(
            offered = listOf(VideoCodec.H264),
            hevcFullChroma = true,
            hevcHdr = true,
        )
        assertEquals(VideoSupport(fullChroma = false, hdr = false), support)
    }

    @Test
    fun `hevc advertises the capabilities the decoder reports`() {
        val support = sessionVideoSupport(
            offered = listOf(VideoCodec.HEVC, VideoCodec.H264),
            hevcFullChroma = true,
            hevcHdr = true,
        )
        assertEquals(VideoSupport(fullChroma = true, hdr = true), support)
    }

    @Test
    fun `hevc without 4_4_4 keeps full chroma off`() {
        val support = sessionVideoSupport(
            offered = listOf(VideoCodec.HEVC),
            hevcFullChroma = false,
            hevcHdr = true,
        )
        assertEquals(VideoSupport(fullChroma = false, hdr = true), support)
    }

    @Test
    fun `hevc without hdr keeps hdr off`() {
        val support = sessionVideoSupport(
            offered = listOf(VideoCodec.HEVC),
            hevcFullChroma = true,
            hevcHdr = false,
        )
        assertEquals(VideoSupport(fullChroma = true, hdr = false), support)
    }
}
