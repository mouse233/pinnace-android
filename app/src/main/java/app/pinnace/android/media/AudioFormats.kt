package app.pinnace.android.media

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import app.pinnace.core.ffi.AudioCodec
import java.nio.ByteBuffer

/**
 * The MediaCodec configuration for each protocol audio codec. Both are 48 kHz stereo with 10 ms
 * frames; they differ in the MIME type and the `csd-0` configuration PinnaceHost's packets assume.
 */
internal object AudioFormats {

    fun mime(codec: AudioCodec): String = when (codec) {
        AudioCodec.AAC_ELD -> MediaFormat.MIMETYPE_AUDIO_AAC
        AudioCodec.OPUS -> MediaFormat.MIMETYPE_AUDIO_OPUS
    }

    fun format(codec: AudioCodec): MediaFormat {
        val mime = mime(codec)
        val format = MediaFormat.createAudioFormat(mime, SAMPLE_RATE, CHANNELS)
        when (codec) {
            AudioCodec.AAC_ELD -> {
                format.setInteger(
                    MediaFormat.KEY_AAC_PROFILE,
                    MediaCodecInfo.CodecProfileLevel.AACObjectELD,
                )
                format.setByteBuffer("csd-0", ByteBuffer.wrap(AacEldConfig.stereo48k()))
            }

            AudioCodec.OPUS -> {
                format.setByteBuffer("csd-0", ByteBuffer.wrap(OpusConfig.stereo48k()))
            }
        }
        return format
    }

    /** Whether this device can create a decoder that accepts [codec] and starts. */
    fun canConfigure(codec: AudioCodec): Boolean {
        var decoder: MediaCodec? = null
        return try {
            decoder = MediaCodec.createDecoderByType(mime(codec))
            decoder.configure(format(codec), null, null, 0)
            decoder.start()
            true
        } catch (_: Throwable) {
            false
        } finally {
            try {
                decoder?.stop()
            } catch (_: Exception) {
            }
            try {
                decoder?.release()
            } catch (_: Exception) {
            }
        }
    }

    private const val SAMPLE_RATE = 48_000
    private const val CHANNELS = 2
}

/** The protocol's audio codecs this device can actually decode, most preferred first. */
object AudioCodecs {

    // canConfigure creates, configures and starts a real decoder per codec; device decoders do
    // not change within a process, so the answer is probed once and shared across reconnects.
    // An empty answer is not kept: it more likely means a decoder was briefly unavailable than
    // that the device cannot decode any audio, and a later reconnect should be able to retry.
    @Volatile
    private var cached: List<AudioCodec>? = null

    fun available(): List<AudioCodec> = cached ?: synchronized(this) {
        cached ?: AudioCodec.entries.filter(AudioFormats::canConfigure).also {
            if (it.isNotEmpty()) cached = it
        }
    }
}
