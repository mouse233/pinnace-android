package app.pinnace.android.remote

import app.pinnace.core.ffi.Mapping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalCodecTest {

    private fun offer(
        attempt: String = SignalCodec.newAttempt(),
        ufrag: String = "ufrag",
        pwd: String = "0123456789012345678901",
        nat: String = "independent",
    ) = SignalBody(
        type = "offer",
        attempt = attempt,
        ufrag = ufrag,
        pwd = pwd,
        candidates = listOf("candidate:1 1 udp 2130706431 192.0.2.1 50000 typ host"),
        nat = nat,
    )

    @Test fun attemptIsSixteenBytesAsLowercaseHex() {
        val attempt = SignalCodec.newAttempt()
        assertEquals(32, attempt.length)
        assertTrue(attempt.all { it in '0'..'9' || it in 'a'..'f' })
        assertTrue(attempt != SignalCodec.newAttempt())
    }

    @Test fun roundTripsAFlatOffer() {
        val attempt = SignalCodec.newAttempt()
        val body = offer(attempt)
        val decoded = SignalCodec.decode(SignalCodec.encode(body))
        assertEquals(body, decoded)
    }

    @Test fun ignoresUnknownFields() {
        val attempt = SignalCodec.newAttempt()
        val text = """
            {"type":"answer","attempt":"$attempt","ufrag":"ufrag","pwd":"0123456789012345678901",
             "candidates":["candidate:1 1 udp 1 192.0.2.1 1 typ relay"],
             "nat":"unknown","extra":"ignored"}
        """.trimIndent()
        assertEquals("unknown", SignalCodec.decode(text)?.nat)
    }

    @Test fun rejectsMalformedSignals() {
        assertNull(SignalCodec.decode("not json"))
        assertNull(SignalCodec.decode(SignalCodec.encode(offer().copy(type = "bogus"))))
        assertNull(SignalCodec.decode(SignalCodec.encode(offer().copy(attempt = "short"))))
        assertNull(SignalCodec.decode(SignalCodec.encode(offer().copy(pwd = "short"))))
        assertNull(SignalCodec.decode(SignalCodec.encode(offer().copy(nat = "sideways"))))
        assertNull(SignalCodec.decode(SignalCodec.encode(offer().copy(candidates = emptyList()))))
    }

    @Test fun recognizesRelayCandidates() {
        assertTrue(SignalCodec.isRelay("candidate:1 1 udp 1 192.0.2.1 1 typ relay raddr 0.0.0.0 rport 0"))
        assertFalse(SignalCodec.isRelay("candidate:1 1 udp 1 192.0.2.1 1 typ host"))
    }

    @Test fun mappingStaysLowercaseOnTheWire() {
        assertEquals("independent", Mapping.INDEPENDENT.toNat())
        assertEquals("dependent", Mapping.DEPENDENT.toNat())
        assertEquals("unknown", Mapping.UNKNOWN.toNat())
        assertEquals(Mapping.INDEPENDENT, "independent".toMapping())
        assertEquals(Mapping.UNKNOWN, "something else".toMapping())
    }

    @Test fun answerCarriesTheAttempt() {
        val attempt = SignalCodec.newAttempt()
        val body = offer(attempt).copy(type = "answer")
        assertNotNull(SignalCodec.decode(SignalCodec.encode(body)))
    }
}
