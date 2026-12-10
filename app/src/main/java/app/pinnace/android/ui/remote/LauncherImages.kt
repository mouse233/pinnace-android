package app.pinnace.android.ui.remote

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap

/**
 * An icon or window picture from a host blob, decoded and cached off the main thread.
 *
 * [targetPx] is the size the picture is drawn at, in pixels; the blob is downsampled to it and the
 * result is cached under that size. Pass 0 when the drawn size is not known (a full-screen
 * preview), which decodes at the blob's own size. The same blob instance is shared by the host's
 * snapshot, so scrolling an item out of view and back reuses the cached decode instead of starting
 * another one.
 */
@Composable
internal fun rememberBlobImage(bytes: ByteArray?, targetPx: Int = 0): ImageBitmap? {
    val cache = LocalBlobImages.current
    // A cached decode is available synchronously, so a tile that scrolls back in has its picture
    // in its first frame instead of a placeholder followed by a second composition. The branch is
    // stable for a given blob and size, so a hit does not pay for a coroutine at all.
    val cached = remember(cache, bytes, targetPx) { cache.cached(bytes, targetPx) }
    if (cached != null) return cached
    val image by produceState<ImageBitmap?>(
        initialValue = null,
        cache,
        bytes,
        targetPx,
    ) {
        value = cache.load(bytes, targetPx)
    }
    return image
}
