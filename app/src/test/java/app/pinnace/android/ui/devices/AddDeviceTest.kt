package app.pinnace.android.ui.devices

import app.pinnace.android.connection.NearbyDiscovery
import org.junit.Assert.assertEquals
import org.junit.Test

class AddDeviceTest {

    private fun found(service: String, name: String, host: String, port: Int = 5988) =
        NearbyDiscovery.Found(
            serviceName = service,
            name = name,
            host = host,
            port = port,
            keyHint = null,
        )

    @Test
    fun `already added addresses are not offered again`() {
        val candidates = nearbyCandidates(
            found = listOf(
                found("a", "Mac A", "192.168.1.10"),
                found("b", "Mac B", "192.168.1.11"),
            ),
            known = setOf("192.168.1.10" to 5988),
        )
        assertEquals(listOf("Mac B"), candidates.map { it.name })
    }

    @Test
    fun `two services at one address collapse into the first`() {
        val candidates = nearbyCandidates(
            found = listOf(
                found("a", "Mac A", "192.168.1.10"),
                found("b", "Mac A (again)", "192.168.1.10"),
            ),
            known = emptySet(),
        )
        assertEquals(listOf("Mac A"), candidates.map { it.name })
    }

    @Test
    fun `the same host on a different port is a different address`() {
        val candidates = nearbyCandidates(
            found = listOf(
                found("a", "Mac A", "192.168.1.10", port = 5988),
                found("b", "Mac A alt", "192.168.1.10", port = 6000),
            ),
            known = setOf("192.168.1.10" to 5988),
        )
        assertEquals(listOf("Mac A alt"), candidates.map { it.name })
    }
}
