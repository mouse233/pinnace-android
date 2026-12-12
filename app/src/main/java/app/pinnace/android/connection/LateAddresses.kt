package app.pinnace.android.connection

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext

/**
 * PathGroup snapshots TCP addresses once after its QUIC head start. Restart an unfinished
 * connect when a new address is registered, keeping the same PathGroup and its confirmed ways.
 * The caller's timeout covers every attempt.
 */
internal suspend fun <T : Any> connectWithAddressUpdates(
    addresses: StateFlow<Long>,
    connect: suspend () -> T,
    discard: (T) -> Unit,
): T = coroutineScope {
    var connected: T? = null
    while (connected == null) {
        val generation = addresses.value
        var candidate: T? = null
        val attempt = async { connect().also { candidate = it } }
        val changed = async { addresses.first { it != generation } }
        try {
            connected = select {
                attempt.onAwait { it }
                changed.onAwait { null }
            }
        } finally {
            changed.cancel()
            if (connected == null) {
                attempt.cancel()
                withContext(NonCancellable) {
                    attempt.join()
                    candidate?.let(discard)
                }
            }
        }
    }
    connected
}
