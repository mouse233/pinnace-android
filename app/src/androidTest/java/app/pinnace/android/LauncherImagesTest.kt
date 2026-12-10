package app.pinnace.android

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import app.pinnace.android.ui.remote.BlobImageCache
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class LauncherImagesTest {

    private fun png(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val bytes = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes)
        bitmap.recycle()
        return bytes.toByteArray()
    }

    @Test
    fun `getCached returns null before decode and the cached bitmap synchronously afterwards`() = runBlocking {
        val cache = BlobImageCache(maxBytes = 8 * 1024 * 1024)
        val blob = png(96, 96)

        assertNull(cache.getCached(null, targetPx = 48))
        assertNull(cache.getCached(blob, targetPx = 48))

        val loaded = cache.load(blob, targetPx = 48)
        assertSame(loaded, cache.getCached(blob, targetPx = 48))
    }

    @Test
    fun `the same blob and drawn size share one decode`() = runBlocking {
        val cache = BlobImageCache(maxBytes = 8 * 1024 * 1024)
        val blob = png(96, 96)

        val first = cache.load(blob, targetPx = 48)
        val second = cache.load(blob, targetPx = 48)

        assertSame("a cache hit returns the decoded bitmap itself", first, second)
        assertEquals(48, first!!.asAndroidBitmap().width)
    }

    @Test
    fun `a different drawn size decodes separately and downsamples`() = runBlocking {
        val cache = BlobImageCache(maxBytes = 8 * 1024 * 1024)
        val blob = png(96, 96)

        val half = cache.load(blob, targetPx = 48)!!.asAndroidBitmap()
        val full = cache.load(blob, targetPx = 0)!!.asAndroidBitmap()

        assertEquals(48, half.width)
        assertEquals(96, full.width)
    }
}
