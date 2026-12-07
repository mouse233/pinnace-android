package app.pinnace.android.connection

import app.pinnace.android.data.HostAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressesTest {

    @Test
    fun acceptsIpv4AndRejectsAmbiguousForms() {
        assertEquals("192.168.1.20", Addresses.canonicalIp(" 192.168.1.20 "))
        assertEquals("0.0.0.0", Addresses.canonicalIp("0.0.0.0"))
        assertEquals("255.255.255.255", Addresses.canonicalIp("255.255.255.255"))
        assertNull(Addresses.canonicalIp("192.168.1"))
        assertNull(Addresses.canonicalIp("192.168.1.256"))
        assertNull(Addresses.canonicalIp("192.168.01.1"))
        assertNull(Addresses.canonicalIp("192.168.1.1.1"))
        assertNull(Addresses.canonicalIp("mac.local"))
        assertNull(Addresses.canonicalIp(""))
    }

    @Test
    fun acceptsIpv6AndCanonicalizes() {
        assertEquals("::1", Addresses.canonicalIp("::1"))
        assertEquals("fe80::1", Addresses.canonicalIp("fe80::1"))
        assertEquals("2001:db8::1", Addresses.canonicalIp("2001:0db8:0000:0000:0000:0000:0000:0001"))
        assertNull(Addresses.canonicalIp("fe80::1%en0"))
        assertNull(Addresses.canonicalIp("2001:db8::zz"))
    }

    @Test
    fun portsAreInRange() {
        assertEquals(5988, Addresses.parsePort("5988"))
        assertEquals(1, Addresses.parsePort("1"))
        assertEquals(65535, Addresses.parsePort("65535"))
        assertNull(Addresses.parsePort("0"))
        assertNull(Addresses.parsePort("65536"))
        assertNull(Addresses.parsePort("-1"))
        assertNull(Addresses.parsePort("abc"))
    }

    @Test
    fun blankPortUsesTheDefault() {
        val result = Addresses.validate("10.0.0.2", " ")
        assertTrue(result is Addresses.Validation.Valid)
        assertEquals(HostAddress("10.0.0.2", 5988), (result as Addresses.Validation.Valid).address)
    }

    @Test
    fun displayBracketsIpv6() {
        assertEquals("10.0.0.2:5988", Addresses.display(HostAddress("10.0.0.2", 5988)))
        assertEquals("[fe80::1]:5988", Addresses.display(HostAddress("fe80::1", 5988)))
    }

    @Test
    fun invalidHostCarriesAReason() {
        val result = Addresses.validate("example.com", "5988")
        assertTrue(result is Addresses.Validation.Invalid)
    }
}
