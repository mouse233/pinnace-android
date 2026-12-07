package app.pinnace.android.media

/**
 * The AudioSpecificConfig for AAC-ELD, 48 kHz, stereo, 480-sample frames, which is what
 * PinnaceHost sends (protocol v1, section 7). MediaCodec's AAC decoder wants it as `csd-0`.
 *
 * The object type is 39, past the five-bit field, so it is written as the escape value 31 followed
 * by `39 - 32 = 7` in six bits.
 */
internal object AacEldConfig {

    fun stereo48k(): ByteArray {
        val bits = BitWriter()
        bits.write(31, 5) // escape
        bits.write(7, 6) // 32 + 7 = 39, AAC-ELD
        bits.write(3, 4) // sampling frequency index 3: 48000 Hz
        bits.write(2, 4) // channel configuration 2: stereo
        bits.write(0, 1) // frameLengthFlag: 480 samples
        bits.write(0, 1) // dependsOnCoreCoder
        bits.write(0, 1) // extensionFlag
        bits.write(0, 1) // aacSectionDataResilienceFlag
        bits.write(0, 1) // aacScalefactorDataResilienceFlag
        bits.write(0, 1) // aacSpectralDataResilienceFlag
        bits.write(0, 1) // ldSbrPresentFlag
        bits.write(0, 4) // eldExtType: end of extensions
        return bits.toByteArray()
    }

    private class BitWriter {
        private val bytes = ArrayList<Byte>()
        private var current = 0
        private var used = 0

        fun write(value: Int, count: Int) {
            for (bit in count - 1 downTo 0) {
                current = (current shl 1) or ((value shr bit) and 1)
                used += 1
                if (used == 8) {
                    bytes += current.toByte()
                    current = 0
                    used = 0
                }
            }
        }

        fun toByteArray(): ByteArray {
            if (used > 0) {
                current = current shl (8 - used)
                bytes += current.toByte()
                current = 0
                used = 0
            }
            return bytes.toByteArray()
        }
    }
}
