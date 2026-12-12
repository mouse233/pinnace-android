package app.pinnace.android.ui.remote

import app.pinnace.android.session.LauncherSnapshot
import app.pinnace.android.session.RemoteSession
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** How long the launcher's first frame may wait for the session to send its contents. */
internal const val LAUNCHER_PREPARE_TIMEOUT_MS = 10_000L

/**
 * The loading indicator's stages, one step for each thing the session finished. The wavy
 * indicator travels to [progress] when the stage advances.
 */
internal enum class LauncherLoadingStage(val progress: Float) {
    Connecting(0.08f),
    SessionReady(0.24f),
    Contents(0.38f),
    Icons(0.58f),
    Previews(0.78f),
    Decoding(0.93f),
}

/**
 * Waits for the session's first launcher snapshot, then awaits its icons and window previews and
 * warms [blobCache] at the target card/icon sizes so the launcher opens without pop-in.
 */
internal suspend fun prepareLauncherAssets(
    session: RemoteSession,
    blobCache: BlobImageCache,
    iconTargetPx: Int,
    thumbnailTargetPx: Int,
    onStage: (LauncherLoadingStage) -> Unit,
): Boolean {
    val snapshot = withTimeoutOrNull(LAUNCHER_PREPARE_TIMEOUT_MS) {
        session.launcher.filterNotNull().first()
    } ?: return false
    onStage(LauncherLoadingStage.Contents)
    val assets = launcherAssets(snapshot)
    onStage(LauncherLoadingStage.Icons)
    awaitLauncherAssets(
        icons = session.icons,
        thumbnails = session.thumbnails,
        assets = assets,
        onProgress = { iconsReady, previewsReady ->
            onStage(
                when {
                    !iconsReady -> LauncherLoadingStage.Icons
                    !previewsReady -> LauncherLoadingStage.Previews
                    else -> LauncherLoadingStage.Decoding
                },
            )
        },
    )
    onStage(LauncherLoadingStage.Decoding)
    val iconsNow = session.icons.value
    val thumbnailsNow = session.thumbnails.value
    coroutineScope {
        assets.iconPaths.forEach { path ->
            iconsNow[path]?.let { bytes -> launch { blobCache.load(bytes, iconTargetPx) } }
        }
        assets.windowIds.forEach { id ->
            thumbnailsNow[id]?.let { bytes ->
                launch { blobCache.load(bytes, thumbnailTargetPx) }
            }
        }
    }
    return true
}

/** The pictures the first launcher frame needs: every icon path and every window ID. */
internal data class LauncherAssets(
    val iconPaths: Set<String>,
    val windowIds: Set<Long>,
)

internal fun launcherAssets(snapshot: LauncherSnapshot): LauncherAssets {
    val icons = buildSet {
        snapshot.windows.forEach { window -> window.appPath?.let { add(it) } }
        snapshot.dock.forEach { add(it.path) }
        snapshot.apps.forEach { add(it.path) }
    }
    return LauncherAssets(
        iconPaths = icons,
        windowIds = snapshot.windows.mapTo(HashSet()) { it.id },
    )
}

/**
 * Waits until every expected icon and window preview has arrived.
 *
 * The protocol has no "the launcher's pictures are done" message, and the host simply skips a
 * thumbnail it cannot capture or an icon it cannot draw. So this also stops once the blobs have
 * stopped arriving for [idleMillis] (the slow tail is one picture that will never come), and hard
 * caps the wait at [capMillis] so a stuck transfer cannot hold the launcher back forever.
 *
 * [onProgress] runs whenever the two halves change between done and pending, which is what moves
 * the loading indicator from one stage to the next.
 *
 * Returns whether the set is complete.
 */
internal suspend fun awaitLauncherAssets(
    icons: StateFlow<Map<String, ByteArray>>,
    thumbnails: StateFlow<Map<Long, ByteArray>>,
    assets: LauncherAssets,
    idleMillis: Long = 1_000,
    capMillis: Long = 10_000,
    pollMillis: Long = 40,
    now: () -> Long = { System.nanoTime() / 1_000_000 },
    onProgress: (iconsReady: Boolean, previewsReady: Boolean) -> Unit = { _, _ -> },
): Boolean {
    val start = now()
    var lastCount = -1
    var lastProgress = start
    var reportedIcons: Boolean? = null
    var reportedPreviews: Boolean? = null
    while (true) {
        val receivedIcons = icons.value
        val receivedWindows = thumbnails.value
        val iconsReady = assets.iconPaths.all { it in receivedIcons }
        val previewsReady = assets.windowIds.all { it in receivedWindows }
        if (iconsReady != reportedIcons || previewsReady != reportedPreviews) {
            reportedIcons = iconsReady
            reportedPreviews = previewsReady
            onProgress(iconsReady, previewsReady)
        }
        if (iconsReady && previewsReady) return true
        val count = receivedIcons.size + receivedWindows.size
        val at = now()
        if (count != lastCount) {
            lastCount = count
            lastProgress = at
        }
        if (at - start >= capMillis || at - lastProgress >= idleMillis) return false
        delay(pollMillis)
    }
}
