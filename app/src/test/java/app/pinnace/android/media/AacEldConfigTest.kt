package app.pinnace.android.media

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class AacEldConfigTest {

    @Test
    fun encodesTheEldAudioSpecificConfig() {
        // 31 (escape), 7 (39 - 32 = ELD), 48 kHz, stereo, 480 samples, no extensions.
        val expected = byteArrayOf(0xF8.toByte(), 0xE6.toByte(), 0x40, 0x00)
        assertArrayEquals(expected, AacEldConfig.stereo48k())
    }
}
