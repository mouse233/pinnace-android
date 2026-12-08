package app.pinnace.android.media

import app.pinnace.core.ffi.VideoHeader
import app.pinnace.core.ffi.decodeVideoHeader
import java.nio.ByteBuffer

/**
 * One encoded picture from the host, checked the way protocol v1 section 7 requires: the 13-byte
 * header decodes exactly, every NAL unit is non-empty, and the units fill the packet exactly.
 * The packet keeps the received bytes and writes Annex B directly into a codec input buffer.
 */
internal class VideoPacket private constructor(
    val header: VideoHeader,
    private val payload: ByteArray,
    val unitCount: Int,
) {
    val keyframe: Boolean get() = header.keyframe
    val sequence: UInt get() = header.sequence
    val sentAt: ULong get() = header.sentAt
    val byteCount: Int get() = payload.size - HEADER_LENGTH

    fun writeAnnexB(target: ByteBuffer) {
        require(target.remaining() >= byteCount) { "Video packet exceeds the codec input buffer." }
        forEachUnit { offset, length ->
            target.put(START_CODE)
            target.put(payload, offset, length)
        }
    }

    fun parameterSets(nalType: (Byte) -> Int, vararg types: Int): Map<Int, ByteArray> {
        val sets = mutableMapOf<Int, ByteArray>()
        forEachUnit { offset, length ->
            val type = nalType(payload[offset])
            if (type in types && type !in sets) {
                val bytes = ByteArray(START_CODE.size + length)
                START_CODE.copyInto(bytes)
                payload.copyInto(bytes, START_CODE.size, offset, offset + length)
                sets[type] = bytes
            }
        }
        return sets
    }

    private inline fun forEachUnit(visit: (offset: Int, length: Int) -> Unit) {
        var offset = HEADER_LENGTH
        while (offset < payload.size) {
            val length = readU32(payload, offset).toInt()
            offset += START_CODE.size
            visit(offset, length)
            offset += length
        }
    }

    companion object {
        const val HEADER_LENGTH = 13
        private val START_CODE = byteArrayOf(0, 0, 0, 1)

        /** Null when the payload is not a valid video packet. Takes ownership of the received bytes. */
        fun parse(payload: ByteArray): VideoPacket? {
            if (payload.size <= HEADER_LENGTH) return null
            val header = decodeVideoHeader(payload.copyOfRange(0, HEADER_LENGTH)) ?: return null

            var offset = HEADER_LENGTH
            var units = 0
            while (offset < payload.size) {
                if (payload.size - offset < START_CODE.size) return null
                val length = readU32(payload, offset)
                offset += START_CODE.size
                if (length <= 0 || length > payload.size - offset) return null
                offset += length.toInt()
                units += 1
            }
            return VideoPacket(header, payload, units)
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
