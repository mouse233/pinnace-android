package app.pinnace.android.media

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class OpusConfigTest {

    @Test
    fun encodesTheOpusHead() {
        val expected = byteArrayOf(
            'O'.code.toByte(), 'p'.code.toByte(), 'u'.code.toByte(), 's'.code.toByte(),
            'H'.code.toByte(), 'e'.code.toByte(), 'a'.code.toByte(), 'd'.code.toByte(),
            1, // version
            2, // channels
            0x38, 1, // pre-skip 312, little endian
            0x80.toByte(), 0xBB.toByte(), 0, 0, // 48000, little endian
            0, 0, // output gain
            0, // mapping family
        )
        assertArrayEquals(expected, OpusConfig.stereo48k())
    }
}
