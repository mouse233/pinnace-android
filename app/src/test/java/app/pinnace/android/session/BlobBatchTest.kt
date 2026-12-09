package app.pinnace.android.session

import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BlobBatchTest {

    @Test
    fun `a burst of icons is delivered as one map`() = runTest {
        val batches = mutableListOf<Map<String, ByteArray>>()
        val batch = BlobBatch(
            scope = this,
            batchMillis = 32,
            onIcons = { batches += it },
            onThumbnails = {},
        )

        batch.icon("a", byteArrayOf(1))
        batch.icon("b", byteArrayOf(2))
        assertEquals(setOf("a", "b"), batch.pendingIconPaths())

        advanceUntilIdle()
        assertEquals(1, batches.size)
        assertEquals(setOf("a", "b"), batches.single().keys)
        assertTrue(batch.pendingIconPaths().isEmpty())
    }

    @Test
    fun `an icon that arrives during delivery is not stranded behind the active job`() = runTest {
        var delivered = 0
        var batch: BlobBatch? = null
        batch = BlobBatch(
            scope = this,
            batchMillis = 32,
            onIcons = {
                delivered++
                // The host can keep sending while the first map is handed to the UI.
                if (delivered == 1) batch?.icon("late", byteArrayOf(9))
            },
            onThumbnails = {},
        )

        batch.icon("first", byteArrayOf(1))
        advanceUntilIdle()

        assertEquals(2, delivered)
        assertTrue(batch.pendingIconPaths().isEmpty())
    }

    @Test
    fun `an icon after an idle gap starts a new delivery`() = runTest {
        var delivered = 0
        val batch = BlobBatch(scope = this, batchMillis = 32, onIcons = { delivered++ }, onThumbnails = {})
        batch.icon("a", byteArrayOf(1))
        advanceUntilIdle()
        batch.icon("b", byteArrayOf(2))
        advanceUntilIdle()
        assertEquals(2, delivered)
    }

    @Test
    fun `thumbnails are batched with icons`() = runTest {
        var icons = 0
        var thumbnails = 0
        val batch = BlobBatch(
            scope = this,
            batchMillis = 32,
            onIcons = { icons++ },
            onThumbnails = { thumbnails++ },
        )

        batch.thumbnail(1L, byteArrayOf(1))
        batch.thumbnail(2L, byteArrayOf(2))
        batch.icon("a", byteArrayOf(3))
        advanceUntilIdle()

        assertEquals(1, icons)
        assertEquals(1, thumbnails)
    }
}
