package app.pinnace.android.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoFrameQueueTest {
    private var requests = 0
    private val queue = VideoFrameQueue<Unit>(75, 3) { requests++ }

    @Test
    fun overflowDiscardsTheRunUntilAKeyframe() {
        offer(0u, at = 0, keyframe = true)
        offer(1u, at = 10)
        offer(2u, at = 20)
        offer(3u, at = 30)
        assertNull(queue.poll(30))
        assertEquals(1, requests)

        offer(4u, at = 40)
        assertNull(queue.poll(40))
        offer(5u, at = 50, keyframe = true)
        offer(6u, at = 60)
        assertEquals(5u, queue.poll(65)?.sequence)
        assertEquals(6u, queue.poll(65)?.sequence)
    }

    @Test
    fun expiredPicturesAreSkippedUpToAFreshQueuedKeyframe() {
        offer(0u, at = 0, keyframe = true)
        offer(1u, at = 25, keyframe = true)
        offer(2u, at = 42)

        assertEquals(1u, queue.poll(75)?.sequence)
        assertEquals(2u, queue.poll(75)?.sequence)
        assertEquals(0, requests)
    }

    @Test
    fun expirationWaitsForRecoveryWhenThereIsNoFreshKeyframe() {
        offer(0u, at = 0, keyframe = true)
        offer(1u, at = 20)
        assertNull(queue.poll(80))
        assertEquals(1, requests)

        offer(2u, at = 81)
        assertNull(queue.poll(81))
        offer(3u, at = 85, keyframe = true)
        assertEquals(3u, queue.poll(90)?.sequence)
    }

    @Test
    fun sequenceChecksWrapAndRejectAGapAfterTheQueueDrains() {
        offer(UInt.MAX_VALUE, at = 0, keyframe = true)
        assertEquals(UInt.MAX_VALUE, queue.poll(5)?.sequence)
        offer(0u, at = 10)
        assertEquals(0u, queue.poll(15)?.sequence)
        offer(2u, at = 20)
        assertNull(queue.poll(20))
        assertEquals(1, requests)

        offer(4u, at = 30, keyframe = true)
        assertEquals(4u, queue.poll(30)?.sequence)
    }

    private fun offer(sequence: UInt, at: Long, keyframe: Boolean = false) {
        queue.offer(VideoFrameQueue.Entry(sequence, keyframe, at, Unit), at)
    }
}
