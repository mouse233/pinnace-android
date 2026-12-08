package app.pinnace.android.session

/**
 * When and how often a session tries to outlast a dropped connection. The transport already moves
 * a live connection between ways (protocol v1, section 9); this only covers a connection that
 * actually ended, as when the host restarted or the phone lost the network for longer than the
 * session's own pings allow.
 */
internal object ReconnectPolicy {

    const val MAX_ATTEMPTS = 5

    private const val BASE_DELAY_MS = 500L
    private const val MAX_DELAY_MS = 8_000L

    /** 0.5 s, 1 s, 2 s, 4 s, then 8 s for every later attempt. */
    fun delayMillis(attempt: Int): Long {
        if (attempt <= 1) return BASE_DELAY_MS
        var delay = BASE_DELAY_MS
        repeat(attempt - 1) { delay = (delay * 2).coerceAtMost(MAX_DELAY_MS) }
        return delay
    }

    /**
     * Only a broken connection is worth another attempt. A protocol violation, a host that refused
     * the session, or an identity problem would fail the same way again.
     */
    fun shouldRetry(failure: SessionFailure): Boolean = when (failure) {
        is SessionFailure.Network -> true
        is SessionFailure.Unreachable -> true
        SessionFailure.Closed -> true
        // The core could not classify the failure; rebuilding the connection is still worth one
        // round of attempts rather than ending a session that may only have blipped.
        is SessionFailure.Unknown -> true
        else -> false
    }
}
