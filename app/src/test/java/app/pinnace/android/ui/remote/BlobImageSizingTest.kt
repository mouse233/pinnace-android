package app.pinnace.android.ui.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class BlobImageSizingTest {

    @Test
    fun `an icon is sampled down to the largest power of two that still covers its target`() {
        assertEquals(4, sampleSizeFor(width = 1024, height = 1024, targetPx = 144))
        assertEquals(2, sampleSizeFor(width = 512, height = 512, targetPx = 144))
        assertEquals(1, sampleSizeFor(width = 144, height = 144, targetPx = 144))
        assertEquals(1, sampleSizeFor(width = 128, height = 128, targetPx = 144))
    }

    @Test
    fun `a window picture samples on its short side because it is cropped to fill`() {
        // 1920x1080 drawn in a 16:10 card: the 1080 short side has to cover the card height.
        assertEquals(2, sampleSizeFor(width = 1920, height = 1080, targetPx = 400))
        assertEquals(1, sampleSizeFor(width = 1920, height = 1080, targetPx = 600))
    }

    @Test
    fun `an unknown or degenerate size decodes at full resolution`() {
        assertEquals(1, sampleSizeFor(width = 0, height = 0, targetPx = 144))
        assertEquals(1, sampleSizeFor(width = 1024, height = 1024, targetPx = 0))
        assertEquals(1, sampleSizeFor(width = 1024, height = 1024, targetPx = -1))
    }

    @Test
    fun `the cache key is the blob instance, not the bytes it holds`() {
        val blob = byteArrayOf(1, 2, 3)
        assertEquals(BlobImageKey(blob, 144), BlobImageKey(blob, 144))
        assertNotEquals(BlobImageKey(blob, 144), BlobImageKey(blob, 192))
        // A refetch produces a new array that happens to hold the same bytes; it deserves its own
        // decode because the picture may have changed.
        assertNotEquals(BlobImageKey(blob, 144), BlobImageKey(blob.copyOf(), 144))
    }
}
