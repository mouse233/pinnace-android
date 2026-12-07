package app.pinnace.android.media

import app.pinnace.core.ffi.VideoHeader
import app.pinnace.core.ffi.decodeVideoHeader

/**
 * One encoded picture from the host, checked the way protocol v1 section 7 requires: the 13-byte header
 * decodes exactly, every NAL unit is non-empty, and the units fill the packet exactly.
 *
 * [annexB] is the units with four-byte Annex B start codes, which is what MediaCodec takes. It is the
 * same size as the packet after the header, because each length prefix grows from four to four bytes.
 */
class VideoPacket private constructor(
    val header: VideoHeader,
    val annexB: ByteArray,
    val unitCount: Int,
) {
    val keyframe: Boolean get() = header.keyframe
    val sequence: UInt get() = header.sequence
    val sentAt: ULong get() = header.sentAt
    val byteCount: Int get() = annexB.size

    companion object {
        const val HEADER_LENGTH = 13
        private val START_CODE = byteArrayOf(0, 0, 0, 1)

        /** Null when the payload is not a valid video packet. */
        fun parse(payload: ByteArray): VideoPacket? {
            if (payload.size <= HEADER_LENGTH) return null
            val header = decodeVideoHeader(payload.copyOfRange(0, HEADER_LENGTH)) ?: return null

            var offset = HEADER_LENGTH
            var units = 0
            while (offset < payload.size) {
                if (offset + 4 > payload.size) return null
                val length = readU32(payload, offset)
                offset += 4
                if (length <= 0 || length > payload.size - offset) return null
                offset += length.toInt()
                units += 1
            }
            if (units == 0) return null

            val annexB = ByteArray(payload.size - HEADER_LENGTH)
            var source = HEADER_LENGTH
            var target = 0
            while (source < payload.size) {
                val length = readU32(payload, source).toInt()
                source += 4
                System.arraycopy(START_CODE, 0, annexB, target, START_CODE.size)
                target += START_CODE.size
                System.arraycopy(payload, source, annexB, target, length)
                source += length
                target += length
            }
            return VideoPacket(header, annexB, units)
        }

        private fun readU32(bytes: ByteArray, offset: Int): Long {
            var value = 0L
            for (index in offset until offset + 4) {
                value = (value shl 8) or (bytes[index].toLong() and 0xFF)
            }
            return value
        }
    }
}
