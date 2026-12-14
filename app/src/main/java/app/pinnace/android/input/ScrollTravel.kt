package app.pinnace.android.input

import app.pinnace.core.ffi.ScrollGesturePhase

/**
 * Turns the distance a finger moved in one event into what a scroll event carries on the wire.
 *
 * Since PinnaceHost v0.1.7 the host reads a scroll's `changed` and `ended` as the distance since
 * its `began`, because a `changed` goes as a QUIC datagram: one that is lost is made up by the
 * next, and `ended` brings whatever is left. A per-event distance read that way counts as the
 * whole scroll so far, and an `ended` at zero scrolls the content back to where it began. The
 * momentum phases carry a velocity or nothing and pass through unchanged.
 */
internal class ScrollTravel {
    private var x = 0.0
    private var y = 0.0

    /** The wire distance for the event whose own distance was [dx], [dy]. */
    fun sinceBegan(dx: Double, dy: Double, phase: ScrollGesturePhase): Pair<Double, Double> =
        when (phase) {
            ScrollGesturePhase.BEGAN -> {
                x = dx
                y = dy
                dx to dy
            }

            ScrollGesturePhase.CHANGED, ScrollGesturePhase.ENDED -> {
                x += dx
                y += dy
                x to y
            }

            else -> dx to dy
        }
}
