package app.pinnace.android.session

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Coalesces the host's icon and window-picture blobs into a few UI updates.
 *
 * The host sends one blob per app and per window, each on its own frame. Publishing every one as a
 * new map made the launcher recompose once per icon while a session's app list was streaming in.
 * A burst is held for [batchMillis] and delivered as one map; blobs that arrive while a delivery
 * is in progress are drained by the same job instead of being stranded behind an active one.
 *
 * The callbacks run on [scope]'s dispatcher (the session's main scope); the maps are published
 * outside the lock.
 */
internal class BlobBatch(
    private val scope: CoroutineScope,
    private val batchMillis: Long,
    private val onIcons: (Map<String, ByteArray>) -> Unit,
    private val onThumbnails: (Map<Long, ByteArray>) -> Unit,
) {
    private val lock = Any()
    private val icons = LinkedHashMap<String, ByteArray>()
    private val thumbnails = LinkedHashMap<Long, ByteArray>()
    private var job: Job? = null

    fun icon(path: String, png: ByteArray) {
        synchronized(lock) {
            icons[path] = png
            scheduleLocked()
        }
    }

    fun thumbnail(id: Long, jpeg: ByteArray) {
        synchronized(lock) {
            thumbnails[id] = jpeg
            scheduleLocked()
        }
    }

    /** Icons that have arrived but have not reached the session's map yet. */
    fun pendingIconPaths(): Set<String> = synchronized(lock) { icons.keys.toSet() }

    private fun scheduleLocked() {
        if (job?.isActive == true) return
        job = scope.launch {
            delay(batchMillis)
            deliver()
        }
    }

    private fun deliver() {
        while (true) {
            val (iconBatch, thumbnailBatch) = synchronized(lock) {
                if (icons.isEmpty() && thumbnails.isEmpty()) {
                    job = null
                    return
                }
                val iconCopy = LinkedHashMap(icons)
                val thumbnailCopy = LinkedHashMap(thumbnails)
                icons.clear()
                thumbnails.clear()
                iconCopy to thumbnailCopy
            }
            if (iconBatch.isNotEmpty()) onIcons(iconBatch)
            if (thumbnailBatch.isNotEmpty()) onThumbnails(thumbnailBatch)
        }
    }
}
