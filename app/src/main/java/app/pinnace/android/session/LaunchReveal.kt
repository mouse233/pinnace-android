package app.pinnace.android.session

import app.pinnace.core.ffi.DisplaySize

/**
 * Decides when the picture of a just-launched window has stopped changing size.
 *
 * The host replies `launched` as soon as the window is on the phone's display, then keeps filling
 * it for the next few seconds and may grow the stage when the app refuses a smaller window. The
 * encoded picture therefore often changes size after `launched`; revealing it before then shows the
 * window at one scale and then jumps to another. This waits for the size to stay put, with a floor
 * so a late first change is not missed and a ceiling so a window that keeps resizing cannot hold
 * the launcher forever.
 */
internal class LaunchReveal(
    private val minWaitMs: Long = MIN_WAIT_MS,
    private val quietMs: Long = QUIET_MS,
    private val maxWaitMs: Long = MAX_WAIT_MS,
) {
    private var startedAt: Long? = null
    private var lastChangeAt = 0L
    private var lastSize: DisplaySize? = null

    /** Records the picture size seen at [nowMs] and says whether the reveal may proceed. */
    fun observe(nowMs: Long, size: DisplaySize?): Boolean {
        val start = startedAt
        if (start == null) {
            startedAt = nowMs
            lastChangeAt = nowMs
            lastSize = size
            return false
        }
        if (size != lastSize) {
            lastSize = size
            lastChangeAt = nowMs
        }
        val elapsed = nowMs - start
        return elapsed >= maxWaitMs || (elapsed >= minWaitMs && nowMs - lastChangeAt >= quietMs)
    }

    companion object {
        /** Long enough for the host's first fill, which runs right after `launched`, to be seen. */
        const val MIN_WAIT_MS = 500L

        /** How long the picture must hold its size before it is considered filled. */
        const val QUIET_MS = 400L

        /** A cap so a window that keeps resizing still reaches the screen. */
        const val MAX_WAIT_MS = 3_000L
    }
}
