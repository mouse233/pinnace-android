package app.pinnace.android.media

import app.pinnace.core.ffi.VideoHeader
import app.pinnace.core.ffi.encodeVideoHeader
import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoPacketTest {

    @Test
    fun parsesAWellFormedPacketIntoAnnexB() {
        val unitA = byteArrayOf(0x67, 0x42, 0x00, 0x1F)
        val unitB = byteArrayOf(0x65, 0x88.toByte(), 0x84.toByte())
        val payload = packet(keyframe = true, sequence = 7u, sentAt = 123_456uL, units = listOf(unitA, unitB))

        val packet = VideoPacket.parse(payload)

        assertTrue(packet != null)
        packet!!
        assertTrue(packet.keyframe)
        assertEquals(7u, packet.sequence)
        assertEquals(123_456uL, packet.sentAt)
        assertEquals(2, packet.unitCount)
        val expected = byteArrayOf(0, 0, 0, 1) + unitA + byteArrayOf(0, 0, 0, 1) + unitB
        val buffer = ByteBuffer.allocate(packet.byteCount)
        packet.writeAnnexB(buffer)
        assertEquals(payload.size - VideoPacket.HEADER_LENGTH, buffer.position())
        assertArrayEquals(expected, buffer.array())
    }

    @Test
    fun rejectsAnImpossibleFlag() {
        val payload = packet(keyframe = false, sequence = 0u, sentAt = 0uL, units = listOf(byteArrayOf(1)))
        payload[0] = 2
        assertNull(VideoPacket.parse(payload))
    }

    @Test
    fun rejectsAnEmptyUnit() {
        val header = encodeVideoHeader(VideoHeader(false, 0u, 0uL))
        val payload = header + byteArrayOf(0, 0, 0, 0)
        assertNull(VideoPacket.parse(payload))
    }

    @Test
    fun rejectsATruncatedUnit() {
        val header = encodeVideoHeader(VideoHeader(false, 0u, 0uL))
        val payload = header + byteArrayOf(0, 0, 0, 5, 1, 2)
        assertNull(VideoPacket.parse(payload))
    }

    @Test
    fun rejectsAHeaderWithoutUnits() {
        assertNull(VideoPacket.parse(encodeVideoHeader(VideoHeader(false, 0u, 0uL))))
    }

    private fun packet(
        keyframe: Boolean,
        sequence: UInt,
        sentAt: ULong,
        units: List<ByteArray>,
    ): ByteArray {
        val header = encodeVideoHeader(VideoHeader(keyframe, sequence, sentAt))
        val size = header.size + units.sumOf { 4 + it.size }
        val bytes = ByteArray(size)
        header.copyInto(bytes)
        var offset = header.size
        for (unit in units) {
            bytes[offset] = (unit.size ushr 24).toByte()
            bytes[offset + 1] = (unit.size ushr 16).toByte()
            bytes[offset + 2] = (unit.size ushr 8).toByte()
            bytes[offset + 3] = unit.size.toByte()
            offset += 4
            unit.copyInto(bytes, offset)
            offset += unit.size
        }
        return bytes
    }
}
