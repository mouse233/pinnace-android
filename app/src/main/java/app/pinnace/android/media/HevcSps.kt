package app.pinnace.android.media

/**
 * Reads what the decoder needs from an HEVC sequence parameter set: how many bits a sample has.
 *
 * Since PinnaceHost v0.1.7 HDR video is 10-bit BT.2100 whose parameter set names BT.2020 primaries
 * but no transfer function, leaving it to the client to take as HLG. The bit depth is what tells
 * HDR from SDR before the first picture is decoded, so it is read from the stream rather than
 * assumed from what the session asked for.
 */
internal object HevcSps {
    /** Bits per luma sample the parameter set codes, or null for bytes that are not one it can read. */
    fun bitDepth(sps: ByteArray): Int? {
        val unit = withoutStartCode(sps)
        // nal_unit_header: forbidden_zero_bit, nal_unit_type, nuh_layer_id, nuh_temporal_id_plus1.
        if (unit.size < 2 || (unit[0].toInt() ushr 1) and 0x3F != SEQ_PARAMETER_SET) return null
        val bits = RbspBits(unit)
        return runCatching {
            bits.unsigned(4) // sps_video_parameter_set_id
            val subLayers = bits.unsigned(3) // sps_max_sub_layers_minus1
            bits.unsigned(1) // sps_temporal_id_nesting_flag

            // profile_tier_level(1, sps_max_sub_layers_minus1): the general profile and level, then
            // a profile and level for each sub-layer that has one.
            bits.skip(2 + 1 + 5 + 32 + 4 + 43 + 1 + 8)
            val profiles = BooleanArray(subLayers)
            val levels = BooleanArray(subLayers)
            for (i in 0 until subLayers) {
                profiles[i] = bits.unsigned(1) == 1
                levels[i] = bits.unsigned(1) == 1
            }
            if (subLayers > 0) for (i in subLayers until 8) bits.skip(2)
            for (i in 0 until subLayers) {
                if (profiles[i]) bits.skip(88)
                if (levels[i]) bits.skip(8)
            }

            bits.expGolomb() // sps_seq_parameter_set_id
            val chromaFormat = bits.expGolomb()
            if (chromaFormat == 3) bits.skip(1) // separate_colour_plane_flag
            bits.expGolomb() // pic_width_in_luma_samples
            bits.expGolomb() // pic_height_in_luma_samples
            if (bits.unsigned(1) == 1) repeat(4) { bits.expGolomb() } // conformance_window_offset
            8 + bits.expGolomb() // bit_depth_luma_minus8
        }.getOrNull()
    }

    private const val SEQ_PARAMETER_SET = 33

    /** The unit without its Annex B start code, which a packet's parameter sets keep. */
    private fun withoutStartCode(unit: ByteArray): ByteArray = when {
        unit.size >= 4 && unit[0] == 0.toByte() && unit[1] == 0.toByte() &&
            unit[2] == 0.toByte() && unit[3] == 1.toByte() -> unit.copyOfRange(4, unit.size)

        unit.size >= 3 && unit[0] == 0.toByte() && unit[1] == 0.toByte() &&
            unit[2] == 1.toByte() -> unit.copyOfRange(3, unit.size)

        else -> unit
    }

    /**
     * Reads the unit's bits one at a time, most significant first, past the two-byte header and
     * without the emulation prevention bytes that keep `00 00 03` from reading as a start code.
     * A read past the end throws, as bytes that stop early are not a parameter set to trust.
     */
    private class RbspBits(unit: ByteArray) {
        private val bytes = ByteArray(unit.size - 2)
        private var length = 0
        private var position = 0

        init {
            // Two zeros before a `03` mark it as inserted; once skipped, the next real byte starts
            // its own count so a `00 00 03 03` or `00 00 03 00 03` keeps its real `03`.
            var zeros = 0
            for (index in 2 until unit.size) {
                val value = unit[index].toInt() and 0xFF
                if (zeros == 2 && value == 3) {
                    zeros = 0
                    continue
                }
                bytes[length++] = unit[index]
                zeros = when {
                    value != 0 -> 0
                    zeros < 2 -> zeros + 1
                    else -> 2
                }
            }
        }

        fun unsigned(count: Int): Int {
            var value = 0
            repeat(count) {
                val bit = position++
                if (bit >= length * 8) throw IndexOutOfBoundsException("parameter set ended early")
                value = (value shl 1) or ((bytes[bit ushr 3].toInt() ushr (7 - (bit and 7))) and 1)
            }
            return value
        }

        fun skip(count: Int) {
            position += count
            if (position > length * 8) throw IndexOutOfBoundsException("parameter set ended early")
        }

        /** ue(v): the number of leading zeros say how many bits follow the one that ends them. */
        fun expGolomb(): Int {
            var zeros = 0
            while (unsigned(1) == 0) zeros++
            if (zeros >= 31) throw IllegalStateException("exp-Golomb value too large")
            return if (zeros == 0) 0 else (1 shl zeros) - 1 + unsigned(zeros)
        }
    }
}
