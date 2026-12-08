package app.pinnace.android.connection

import kotlin.text.Charsets.UTF_8
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NearbyDiscoveryTest {

    @Test
    fun readsTheTxtRecords() {
        val found = NearbyDiscovery.parse(
            serviceName = "PinnaceHost",
            host = "192.0.2.10",
            port = 5988,
            attributes = mapOf(
                "host" to "Ann's MacBook Pro".toByteArray(UTF_8),
                "key" to "abc123".toByteArray(UTF_8),
            ),
        )
        assertEquals("Ann's MacBook Pro", found.name)
        assertEquals("192.0.2.10", found.host)
        assertEquals(5988, found.port)
        assertEquals("abc123", found.keyHint)
    }

    @Test
    fun fallsBackToTheServiceName() {
        val found = NearbyDiscovery.parse(
            serviceName = "PinnaceHost",
            host = "192.0.2.10",
            port = 5988,
            attributes = emptyMap(),
        )
        assertEquals("PinnaceHost", found.name)
        assertNull(found.keyHint)
    }

    @Test
    fun ignoresBlankTxtValues() {
        val found = NearbyDiscovery.parse(
            serviceName = "PinnaceHost",
            host = "192.0.2.10",
            port = 5988,
            attributes = mapOf(
                "host" to "   ".toByteArray(UTF_8),
                "key" to ByteArray(0),
            ),
        )
        assertEquals("PinnaceHost", found.name)
        assertNull(found.keyHint)
    }

    @Test
    fun usesTheDnsSdServiceType() {
        assertEquals("_pinnace._tcp.", NearbyDiscovery.SERVICE_TYPE)
    }
}
