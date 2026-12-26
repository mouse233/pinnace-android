package app.pinnace.android.connection

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteConfirmationTest {
    @Test
    fun aNegativeConfirmationCannotReportReachable() = runTest {
        assertFalse(awaitRemoteConfirmation(100, { false }, { awaitCancellation() }))
    }

    @Test
    fun aSettledGroupMustHaveAConfirmedPath() = runTest {
        assertFalse(awaitRemoteConfirmation(100, { awaitCancellation() }, { false }))
        assertTrue(awaitRemoteConfirmation(100, { awaitCancellation() }, { true }))
        assertTrue(awaitRemoteConfirmation(100, { true }, { awaitCancellation() }))
    }

    @Test
    fun onlyTheProbesOwnTimeoutBecomesANegativeResult() = runTest {
        assertFalse(awaitRemoteConfirmation(100, { awaitCancellation() }, { awaitCancellation() }))
        val result = withTimeoutOrNull(10) {
            awaitRemoteConfirmation(100, { awaitCancellation() }, { awaitCancellation() })
        }
        assertNull(result)
    }
}
