package app.pinnace.android.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HostProfileMigrationTest {
    private val saved = """
        {
          "id": "host",
          "name": "Mac",
          "connectionMode": "WireGuard",
          "addresses": [{"host":"192.0.2.10","port":5988}],
          "wireGuard": {"tunnelId":"wg","targetHost":"192.0.2.20","targetPort":5988}
        }
    """.trimIndent()

    @Test fun legacyWireGuardProfileStillIsolatesItsSavedDirectAddresses() {
        val profile = Json.decodeFromString<HostProfile>(saved)
        assertEquals(listOf(HostAddress("192.0.2.10")), profile.addresses)
        assertTrue(profile.usesWireGuardOnly)
    }

    @Test fun recordsRewrittenByTheRegressedVersionStillIsolateUntilTheUserOptsOut() {
        val rewritten = saved.replace("\"connectionMode\":", "\"wireGuardOnly\": false, \"connectionMode\":")
        val profile = Json.decodeFromString<HostProfile>(rewritten)
        assertTrue(profile.usesWireGuardOnly)
        assertFalse(profile.copy(connectionMode = ConnectionMode.Direct).usesWireGuardOnly)
    }
}
