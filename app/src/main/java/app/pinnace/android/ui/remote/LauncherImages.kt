package app.pinnace.android.ui.remote

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap

/**
 * Per-key blob lookup so an arriving icon or thumbnail invalidates only the leaf composable that
 * reads that key instead of recomposing the whole launcher.
 */
@Stable
internal fun interface BlobLookup<K> {
    operator fun get(key: K): ByteArray?
}

/**
 * Reactive per-key store backed by individual [MutableState] slots. Updating a batch from
 * `RemoteSession` notifies only the currently composed items whose key actually changed.
 */
@Stable
internal class KeyedBlobs<K> : BlobLookup<K> {
    private val states = HashMap<K, MutableState<ByteArray?>>()
    private val snapshot = HashMap<K, ByteArray>()

    fun updateFrom(map: Map<K, ByteArray>) {
        for ((key, value) in map) {
            val previous = snapshot[key]
            if (previous !== value) {
                snapshot[key] = value
                states[key]?.value = value
            }
        }
        if (snapshot.size > map.size) {
            val iterator = snapshot.keys.iterator()
            while (iterator.hasNext()) {
                val key = iterator.next()
                if (key !in map) {
                    iterator.remove()
                    states[key]?.value = null
                }
            }
        }
    }

    override operator fun get(key: K): ByteArray? =
        states.getOrPut(key) { mutableStateOf(snapshot[key]) }.value
}

/**
 * Returns a [State] holding the decoded [ImageBitmap] for [bytes] at [targetPx].
 *
 * Cache hits populate the state synchronously on the first composition without launching a
 * coroutine. Observers that read [State.value] inside draw blocks update directly in the draw
 * phase without triggering recomposition.
 *
 * The decoded picture outlives a change of [bytes]. The host re-sends every window preview each
 * time the launcher opens, as fresh bytes that the identity-keyed cache cannot reuse; replacing
 * the shown picture only once the new one has decoded keeps a refreshed preview from flashing back
 * to its placeholder icon in the meantime.
 */
@Composable
internal fun rememberBlobImageState(bytes: ByteArray?, targetPx: Int = 0): State<ImageBitmap?> {
    val cache = LocalBlobImages.current
    val state = remember(cache, targetPx) {
        mutableStateOf(bytes?.let { cache.getCached(it, targetPx) })
    }
    LaunchedEffect(cache, bytes, targetPx) {
        if (bytes == null) {
            state.value = null
            return@LaunchedEffect
        }
        val cached = cache.getCached(bytes, targetPx)
        if (cached != null) {
            state.value = cached
            return@LaunchedEffect
        }
        val decoded = cache.load(bytes, targetPx)
        if (decoded != null) state.value = decoded
    }
    return state
}

/**
 * An icon or window picture from a host blob, decoded and cached off the main thread.
 */
@Composable
internal fun rememberBlobImage(bytes: ByteArray?, targetPx: Int = 0): ImageBitmap? =
    rememberBlobImageState(bytes, targetPx).value
