package app.pinnace.android.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewCacheTest {

    @Test
    fun `a preview is kept per host`() {
        val cache = PreviewCache()
        val jpeg = byteArrayOf(1, 2, 3)
        cache.put("mac-a", jpeg)
        assertArrayEquals(jpeg, cache.previews.value["mac-a"])
        assertNull(cache.previews.value["mac-b"])
    }

    @Test
    fun `a later preview replaces the earlier one`() {
        val cache = PreviewCache()
        cache.put("mac-a", byteArrayOf(1))
        cache.put("mac-a", byteArrayOf(2, 3))
        assertArrayEquals(byteArrayOf(2, 3), cache.previews.value["mac-a"])
    }

    @Test
    fun `an empty capture never replaces a picture`() {
        val cache = PreviewCache()
        cache.put("mac-a", byteArrayOf(1, 2))
        cache.put("mac-a", ByteArray(0))
        assertArrayEquals(byteArrayOf(1, 2), cache.previews.value["mac-a"])
    }

    @Test
    fun `an empty capture is never stored`() {
        val cache = PreviewCache()
        cache.put("mac-a", ByteArray(0))
        assertTrue(cache.previews.value.isEmpty())
    }

    @Test
    fun `removing a host forgets only its preview`() {
        val cache = PreviewCache()
        cache.put("mac-a", byteArrayOf(1))
        cache.put("mac-b", byteArrayOf(2))
        cache.remove("mac-a")
        assertNull(cache.previews.value["mac-a"])
        assertArrayEquals(byteArrayOf(2), cache.previews.value["mac-b"])
    }
}
