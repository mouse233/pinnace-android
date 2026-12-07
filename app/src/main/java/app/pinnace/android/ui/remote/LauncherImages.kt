package app.pinnace.android.ui.remote

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Decodes an icon or window picture off the main thread. The host sends each blob once; the same
 * ByteArray instance stays in the session's map, so a recomposition does not decode it again.
 */
@Composable
internal fun rememberBlobImage(bytes: ByteArray?): ImageBitmap? {
    val image by produceState<ImageBitmap?>(initialValue = null, bytes) {
        value = bytes?.let {
            withContext(Dispatchers.IO) {
                BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap()
            }
        }
    }
    return image
}
