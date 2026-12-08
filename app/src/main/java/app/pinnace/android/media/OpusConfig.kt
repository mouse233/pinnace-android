package app.pinnace.android.media

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * The OpusHead identification header for 48 kHz stereo, which is what PinnaceHost sends when it
 * chooses Opus (protocol v1, section 7: 480-sample, 10 ms frames). Android's Opus decoder wants
 * it as `csd-0`.
 *
 * The pre-skip is the encoder's usual 6.5 ms lookahead (312 samples at 48 kHz), so the decoder
 * discards it before playback.
 */
internal object OpusConfig {

    fun stereo48k(): ByteArray = ByteBuffer.allocate(19)
        .order(ByteOrder.LITTLE_ENDIAN)
        .put("OpusHead".toByteArray(StandardCharsets.US_ASCII))
        .put(1) // version
        .put(2) // channel count: stereo
        .putShort(312) // pre-skip, in 48 kHz samples
        .putInt(48_000) // input sample rate
        .putShort(0) // output gain, Q7.8 dB
        .put(0) // channel mapping family 0
        .array()
}
