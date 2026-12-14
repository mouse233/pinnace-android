package app.pinnace.android.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HevcSpsTest {
    // Sequence parameter sets of two frames of a test pattern, as libx265 and VideoToolbox wrote
    // them; ffprobe reports the bit depth each one is filed under.
    private val x265Sdr = "42010101600000030090000003000003005da00280802d165959a4932bc05a020000030002000003003c1000"
    private val x265Hdr = "42010102200000030090000003000003005da00280802d1365959a4932bc05a810104820000003002000000303c100"
    private val x265FullChromaHdr = "4201010408000003009c0800000300005d9000501005a26cb2b349265780b502020904000003000400000300782000"
    private val videoToolboxSdr = "420101016000000300b0000003000003005da00280802d16205ee45914bff2e7f13fac05a81010100400"
    private val videoToolboxHdr = "420101022000000300b0000003000003005da00280802d136205ee45914bff2e7f13fac05a810104804000"

    @Test
    fun readsTheBitDepthOfRealParameterSets() {
        assertEquals(8, HevcSps.bitDepth(bytes(x265Sdr)))
        assertEquals(10, HevcSps.bitDepth(bytes(x265Hdr)))
        assertEquals(10, HevcSps.bitDepth(bytes(x265FullChromaHdr)))
        assertEquals(8, HevcSps.bitDepth(bytes(videoToolboxSdr)))
        assertEquals(10, HevcSps.bitDepth(bytes(videoToolboxHdr)))
    }

    @Test
    fun readsAParameterSetBehindAStartCode() {
        // A packet's parameter sets keep the Annex B start code of the unit they came in.
        val withStartCode = byteArrayOf(0, 0, 0, 1) + bytes(videoToolboxHdr)
        assertEquals(10, HevcSps.bitDepth(withStartCode))
        assertEquals(10, HevcSps.bitDepth(byteArrayOf(0, 0, 1) + bytes(videoToolboxHdr)))
    }

    @Test
    fun refusesWhatIsNotASequenceParameterSet() {
        // The same bytes under the type of a video parameter set (32) are not read as an SPS.
        assertNull(HevcSps.bitDepth(bytes("40" + x265Sdr.substring(2))))
        // The two-byte header of a prefix SEI (type 35).
        assertNull(HevcSps.bitDepth(bytes("4601")))
        assertNull(HevcSps.bitDepth(bytes("42")))
        assertNull(HevcSps.bitDepth(ByteArray(0)))
        assertNull(HevcSps.bitDepth(ByteArray(4)))
    }

    @Test
    fun refusesAParameterSetThatEndsEarly() {
        // Half of a real one stops before bit_depth_luma_minus8.
        val cut = bytes(videoToolboxHdr).copyOf(16)
        assertNull(HevcSps.bitDepth(cut))
    }

    @Test
    fun keepsRealThreeBytesAfterEmulationPrevention() {
        // Real `00 00 03 01` and `00 00 00 03` in profile_compatibility_flag encode as `00 00 03 03 01`
        // and `00 00 03 00 03`; only the inserted `03` may be dropped.
        val tail = videoToolboxHdr.substring(18)
        val doubleThree = "42010102" + "0000030301" + tail
        val zeroThree = "42010102" + "0000030003" + tail
        assertEquals(10, HevcSps.bitDepth(bytes(doubleThree)))
        assertEquals(10, HevcSps.bitDepth(bytes(zeroThree)))
    }

    private fun bytes(hex: String): ByteArray = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
