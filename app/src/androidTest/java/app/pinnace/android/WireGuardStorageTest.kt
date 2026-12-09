package app.pinnace.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.pinnace.android.data.WireGuardConfigStore
import app.pinnace.android.data.WireGuardRepository
import app.pinnace.wireguard.WireGuardConfig
import app.pinnace.wireguard.WireGuardPeer
import app.pinnace.wireguard.WireGuardTunnel
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exercises the real Android Keystore envelope and the tunnel metadata store on
 * a device: a private key and preshared key survive a round trip, and deletion
 * removes both the encrypted document and the list entry.
 */
@RunWith(AndroidJUnit4::class)
class WireGuardStorageTest {

    @Test
    fun encryptedDocumentAndSummaryRoundTrip() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = WireGuardConfigStore(context)
        val repository = WireGuardRepository(context, store)
        val id = "instrumented-${UUID.randomUUID()}"
        val tunnel = WireGuardTunnel(
            id = id,
            name = "Instrumented tunnel",
            config = WireGuardConfig(
                privateKey = "GAloQLtowh0qtls49aZb2Hj+0xD6LCz1eKMV6jEaqn8=",
                addresses = listOf("10.8.0.2/32"),
                dns = listOf("1.1.1.1"),
                mtu = 1280,
                peers = listOf(
                    WireGuardPeer(
                        publicKey = "sOg0lTL/AxfPMrV6H8JFKSXJwehGRrB3FeVRzb3FDmI=",
                        presharedKey = "QCVDWbpJW9lQyuPXtQlBeowhFl7hUYakNhEvN2CyJGw=",
                        endpoint = "192.0.2.1:51820",
                        allowedIPs = listOf("10.8.0.0/24"),
                    ),
                ),
            ),
            importedAtEpochMs = 1_700_000_000_000,
        )
        try {
            repository.save(tunnel)
            assertEquals(tunnel, store.load(id))
            assertEquals(listOf(id), repository.tunnels.first().map { it.id })
        } finally {
            repository.delete(id)
        }
        assertNull(store.load(id))
        assertEquals(emptyList<String>(), repository.tunnels.first().map { it.id })
        store.deleteAll()
    }
}
