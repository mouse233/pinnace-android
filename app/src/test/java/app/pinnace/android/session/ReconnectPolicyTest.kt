package app.pinnace.android.session

import app.pinnace.core.ffi.Failure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReconnectPolicyTest {

    @Test
    fun backsOffUpToTheCap() {
        assertEquals(500L, ReconnectPolicy.delayMillis(1))
        assertEquals(1_000L, ReconnectPolicy.delayMillis(2))
        assertEquals(2_000L, ReconnectPolicy.delayMillis(3))
        assertEquals(4_000L, ReconnectPolicy.delayMillis(4))
        assertEquals(8_000L, ReconnectPolicy.delayMillis(5))
        assertEquals(8_000L, ReconnectPolicy.delayMillis(6))
    }

    @Test
    fun anUnknownAttemptStillWaitsTheBaseDelay() {
        assertEquals(500L, ReconnectPolicy.delayMillis(0))
        assertEquals(500L, ReconnectPolicy.delayMillis(-3))
    }

    @Test
    fun retriesOnlyWhenTheConnectionCouldComeBack() {
        assertTrue(ReconnectPolicy.shouldRetry(SessionFailure.Network("reset")))
        assertTrue(ReconnectPolicy.shouldRetry(SessionFailure.Unreachable("no answer")))
        assertTrue(ReconnectPolicy.shouldRetry(SessionFailure.Closed))
        assertTrue(ReconnectPolicy.shouldRetry(SessionFailure.Unknown("unclassified")))
    }

    @Test
    fun doesNotRetryWhatWouldFailAgain() {
        assertFalse(ReconnectPolicy.shouldRetry(SessionFailure.ProtocolError("bad frame")))
        assertFalse(ReconnectPolicy.shouldRetry(SessionFailure.HostFailed(Failure.ScreenLocked)))
        assertFalse(ReconnectPolicy.shouldRetry(SessionFailure.Cancelled))
        assertFalse(ReconnectPolicy.shouldRetry(SessionFailure.HostIdentityMismatch))
        assertFalse(ReconnectPolicy.shouldRetry(SessionFailure.IdentityUnavailable("keystore")))
        assertFalse(
            ReconnectPolicy.shouldRetry(
                SessionFailure.ReconnectFailed(SessionFailure.Network("reset")),
            ),
        )
    }
}
