package app.pinnace.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiscoveredTailnetHostTest {
    private val host = DiscoveredTailnetHost("Mac", "100.64.0.1", key = "host-key")

    @Test
    fun pairedLanProfileWinsAndKeepsItsSettings() {
        val paired = HostProfile(
            id = "lan",
            name = "Studio",
            addresses = listOf(HostAddress("192.168.1.40")),
            cloudflareTargetKey = host.key,
            hostKey = host.key,
            audioEnabled = false,
        )
        val unpaired = HostProfile(id = "unpaired", name = "Mac", tailnetIp = host.ip)

        val saved = host.profileFor(listOf(unpaired, paired))

        assertEquals(paired.copy(tailnetIp = host.ip), saved)
    }

    @Test
    fun anotherKeyDoesNotReplacePairedMacAtSameNameAndAddress() {
        val other = HostProfile(id = "other", name = host.name, tailnetIp = host.ip, hostKey = "different-key")

        assertNull(host.savedProfile(listOf(other)))
        assertNotEquals(other.id, host.profileFor(listOf(other)).id)
    }

    @Test
    fun rediscoveryAtNewAddressReusesUnpairedProfileWithoutTrustingIt() {
        val saved = host.profileFor(emptyList())
        val rediscovered = host.copy(ip = "100.64.0.2").profileFor(listOf(saved))

        assertEquals(saved.copy(tailnetIp = "100.64.0.2"), rediscovered)
        assertEquals(host.key, rediscovered.tailnetDiscoveredKey)
        assertFalse(rediscovered.isPaired)
        assertNull(rediscovered.withTrustedKey(host.key, "Mac", 1).tailnetDiscoveredKey)
    }

    @Test
    fun verifiedAddressCanReuseAnUnpairedProfileWithoutAnIdentity() {
        val manual = HostProfile(id = "manual", name = "Studio", addresses = listOf(HostAddress(host.ip)))
        val otherPort = manual.copy(id = "other-port", addresses = listOf(HostAddress(host.ip, 6000)))

        assertEquals(
            manual.copy(tailnetIp = host.ip, tailnetDiscoveredKey = host.key),
            host.profileFor(listOf(otherPort, manual)),
        )
    }

    @Test
    fun discoveryCanReuseACloudflareProfileByItsKey() {
        val cloudflare = HostProfile(id = "cf", name = "Studio", cloudflareTargetKey = host.key)

        assertEquals(
            cloudflare.copy(tailnetIp = host.ip, tailnetDiscoveredKey = host.key),
            host.profileFor(listOf(cloudflare)),
        )
    }
}
