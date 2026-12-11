package app.pinnace.android.ui.remote

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Trace
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/**
 * The largest size an app icon is drawn at anywhere in the launcher: an app-grid tile. Every other
 * use (a Dock icon, the small icon beside a window name) shares this one decode instead of asking
 * for its own.
 */
internal const val ICON_TARGET_DP = 56f

/**
 * How much a source blob has to be downsampled for a target drawn size. Only powers of two are
 * used, because that is what [BitmapFactory.Options.inSampleSize] accepts. The short side is the
 * one that matters: icons and window previews are drawn with `ContentScale.Fit`/`Crop`, which
 * fill the smaller dimension first.
 */
internal fun sampleSizeFor(width: Int, height: Int, targetPx: Int): Int {
    if (targetPx <= 0 || width <= 0 || height <= 0) return 1
    val shortSide = minOf(width, height)
    var sample = 1
    while (shortSide / (sample * 2) >= targetPx) sample *= 2
    return sample
}

/**
 * One decoded picture for one blob at one target size. [blob] is compared by identity: the session
 * keeps the same ByteArray instance for as long as its launcher snapshot lives, and a new fetch
 * produces new bytes that deserve their own decode.
 */
@Immutable
internal data class BlobImageKey(val blob: ByteArray, val bucketPx: Int)

/**
 * Decoded icon and window-picture cache shared by the whole UI.
 *
 * Before this existed, every composition decoded its blob again: scrolling an item out of the
 * LazyGrid and back decoded it once more, and the compact and expanded window strips each decoded
 * the same thumbnail. The host sends each blob once and the picture never changes while the
 * snapshot is alive, so one decode per blob and target size is enough.
 *
 * The cache owns a small decode scope and bounds the number of decodes in flight, so a fast fling
 * cannot start dozens of full-size `BitmapFactory` jobs at once. Entries are evicted by decoded
 * byte count, not entry count, so a few large window pictures cannot crowd out every icon.
 */
internal class BlobImageCache(
    maxBytes: Int,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val cache = object : LruCache<BlobImageKey, ImageBitmap>(maxBytes) {
        override fun sizeOf(key: BlobImageKey, value: ImageBitmap): Int =
            value.asAndroidBitmap().byteCount
    }

    private val lock = Mutex()
    private val inFlight = mutableMapOf<BlobImageKey, Deferred<ImageBitmap?>>()

    // Four decodes at a time keeps the IO pool from being flooded by a fling, while still letting
    // a new row of icons fill in together.
    private val decoders = Semaphore(permits = 4)

    /**
     * Returns an already-decoded bitmap synchronously, or null if it is not cached yet. A hit draws
     * in the same frame instead of showing the placeholder for a frame and recomposing later.
     */
    fun getCached(blob: ByteArray?, targetPx: Int): ImageBitmap? =
        if (blob == null) null else cache.get(BlobImageKey(blob, targetPx))

    suspend fun load(blob: ByteArray?, targetPx: Int): ImageBitmap? {
        if (blob == null) return null
        val key = BlobImageKey(blob, targetPx)
        cache.get(key)?.let { return it }
        val job = lock.withLock {
            // Another caller may have finished between the first check and taking the lock.
            cache.get(key)?.let { return it }
            inFlight.getOrPut(key) {
                scope.async {
                    try {
                        val decoded = decoders.withPermit { decode(blob, targetPx) }
                        if (decoded != null) lock.withLock { cache.put(key, decoded) }
                        decoded
                    } finally {
                        // A failed decode must not leave a poisoned entry: the next scroll asks
                        // again and either succeeds or fails on its own.
                        lock.withLock { inFlight.remove(key) }
                    }
                }
            }
        }
        return job.await()
    }

    private fun decode(blob: ByteArray, targetPx: Int): ImageBitmap? {
        // Visible to Perfetto as a slice when a frame looks expensive; the decode itself runs on
        // the cache's IO scope, never on the UI thread.
        Trace.beginSection("Pinnace blob decode")
        try {
            if (targetPx <= 0) {
                return BitmapFactory.decodeByteArray(blob, 0, blob.size)?.asImageBitmap()
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(blob, 0, blob.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, targetPx)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            return BitmapFactory.decodeByteArray(blob, 0, blob.size, options)?.asImageBitmap()
        } finally {
            Trace.endSection()
        }
    }
}

/**
 * The process-wide cache. The launcher preloads its whole icon set and every window preview
 * before its first frame, which is around 32 MB at typical densities; the cache must hold that
 * intact, or the preload would evict the pictures the first composition then asks for.
 */
internal object BlobImages {
    val cache: BlobImageCache by lazy { BlobImageCache(maxBytes = 48 * 1024 * 1024) }
}

/**
 * The decode cache every `rememberBlobImage` call uses. A CompositionLocal keeps the image path
 * testable and lets a preview or test substitute its own cache without threading one through every
 * call site.
 */
internal val LocalBlobImages = staticCompositionLocalOf { BlobImages.cache }
