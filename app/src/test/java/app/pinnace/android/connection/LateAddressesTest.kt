package app.pinnace.android.connection

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LateAddressesTest {
    @Test fun lateTcpAddressGetsASecondSnapshotAfterTheQuicHeadStart() = runTest {
        val updates = MutableStateFlow(0L)
        val firstSnapshot = CompletableDeferred<Unit>()
        var tcpReady = false
        var attempts = 0
        var firstCancelled = false
        val connection = async {
            connectWithAddressUpdates(updates, connect = {
                attempts++
                delay(300)
                if (!tcpReady) {
                    firstSnapshot.complete(Unit)
                    try {
                        awaitCancellation()
                    } finally {
                        firstCancelled = true
                    }
                }
                "TCP"
            }, discard = {})
        }
        firstSnapshot.await()
        assertFalse(connection.isCompleted)
        tcpReady = true
        updates.value++

        assertEquals("TCP", connection.await())
        assertEquals(2, attempts)
        assertTrue(firstCancelled)
    }

    @Test fun aReadyQuicPathDoesNotWaitForLateAddresses() = runTest {
        val updates = MutableStateFlow(0L)
        val connection = connectWithAddressUpdates(updates, connect = { "QUIC" }, discard = {})
        assertEquals("QUIC", connection)
    }
}
