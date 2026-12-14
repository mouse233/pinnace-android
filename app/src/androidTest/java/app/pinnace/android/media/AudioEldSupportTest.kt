package app.pinnace.android.media

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import java.nio.ByteBuffer
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Asks the device's AAC decoder to take PinnaceHost's AAC-ELD configuration. This is exactly the
 * configuration [AudioPlayer] uses; a device that fails here cannot play a v0.1.7 host's sound.
 */
class AudioEldSupportTest {

    @Test
    fun theAacDecoderAcceptsTheEldConfig() {
        val mime = MediaFormat.MIMETYPE_AUDIO_AAC
        val decoder = MediaCodec.createDecoderByType(mime)
        try {
            val format = MediaFormat.createAudioFormat(mime, 48_000, 2).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectELD)
                setByteBuffer("csd-0", ByteBuffer.wrap(AacEldConfig.stereo48k()))
            }
            decoder.configure(format, null, null, 0)
            decoder.start()
        } finally {
            try {
                decoder.stop()
            } catch (_: Exception) {
            }
            decoder.release()
        }
        assertTrue(true)
    }
}
