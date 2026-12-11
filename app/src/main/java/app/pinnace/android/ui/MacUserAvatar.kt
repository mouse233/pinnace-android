package app.pinnace.android.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pinnace.android.R
import app.pinnace.android.ui.remote.rememberBlobImage
import app.pinnace.core.ffi.MacUser

/**
 * The Mac account picture the host sends with `passwordRequired`, `screenLocked` and `hello`, or a
 * person icon when the account has none. The JPEG never touches disk.
 */
@Composable
fun MacUserAvatar(user: MacUser, size: Dp = 56.dp) {
    val picture = rememberBlobImage(user.picture)
    if (picture != null) {
        Image(
            bitmap = picture,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(CircleShape),
        )
    } else {
        Icon(
            painter = painterResource(R.drawable.symbol_person),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(size * 0.7f),
        )
    }
}
