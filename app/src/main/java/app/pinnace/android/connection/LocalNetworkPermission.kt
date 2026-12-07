package app.pinnace.android.connection

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Android 17 (API 37) gates local-network sockets behind a runtime permission. The app targets 37,
 * so a direct connection to a Mac needs [Manifest.permission.ACCESS_LOCAL_NETWORK] even though the
 * Rust core opens the socket itself. Below 37 the permission does not exist and is treated as
 * granted.
 */
object LocalNetworkPermission {

    val isEnforced: Boolean get() = Build.VERSION.SDK_INT >= 37

    fun isGranted(context: Context): Boolean {
        if (!isEnforced) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_LOCAL_NETWORK,
        ) == PackageManager.PERMISSION_GRANTED
    }
}
