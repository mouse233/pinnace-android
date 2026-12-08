package app.pinnace.android.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The host screens `fetchPreview` returned, kept only in memory as the whitepaper requires: a
 * preview is sensitive, is never written to disk or backed up, and is gone when the process dies.
 *
 * The key is a host profile id, so the device list can show the last picture a session fetched.
 */
class PreviewCache {

    private val state = MutableStateFlow<Map<String, ByteArray>>(emptyMap())

    val previews: StateFlow<Map<String, ByteArray>> = state.asStateFlow()

    /** Records a JPEG; an empty payload means the host could not capture its screen. */
    fun put(profileId: String, jpeg: ByteArray) {
        if (jpeg.isEmpty()) return
        state.update { it + (profileId to jpeg) }
    }

    fun remove(profileId: String) {
        state.update { it - profileId }
    }
}
