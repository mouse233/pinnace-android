package app.pinnace.android.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CoreLogTest {

    @Before
    fun clear() {
        CoreLog.clear()
    }

    @Test
    fun redactsSecretValues() {
        assertEquals(
            "turn username=*** credential=***",
            CoreLog.sanitize("turn username=alice credential=p@ss:word"),
        )
        assertEquals(
            "Password=*** token=***",
            CoreLog.sanitize("Password=hunter2 token=abc123"),
        )
        assertEquals(
            "authorization: ***",
            CoreLog.sanitize("authorization: xyz"),
        )
    }

    @Test
    fun keepsOrdinaryText() {
        assertEquals(
            "punching to 192.0.2.1:3478",
            CoreLog.sanitize("punching to 192.0.2.1:3478"),
        )
    }

    @Test
    fun trimsLongMessages() {
        val long = "x".repeat(800)
        val sanitized = CoreLog.sanitize(long)
        assertTrue(sanitized.length < long.length)
        assertTrue(sanitized.endsWith("…"))
    }

    @Test
    fun keepsOnlyTheNewestEntries() {
        repeat(205) { CoreLog.add("INFO", "pinnace_core", "line $it") }
        val snapshot = CoreLog.snapshot()
        assertEquals(200, snapshot.size)
        assertEquals("line 5", snapshot.first().message)
        assertEquals("line 204", snapshot.last().message)
    }

    @Test
    fun dropsPeriodicRuntimeHeartbeatsButKeepsStallWarnings() {
        CoreLog.add("INFO", "pinnace_ffi", "the core: 3 tasks alive, 0 queued")
        CoreLog.add("WARN", "pinnace_ffi", "the core ran a task 300 ms late; 3 tasks alive, 1 queued")
        CoreLog.add("WARN", "pinnace_ffi", "can't resolve host.local: failed")

        val snapshot = CoreLog.snapshot()
        assertEquals(2, snapshot.size)
        assertEquals("WARN", snapshot[0].level)
        assertTrue(snapshot[0].message.startsWith("the core ran a task"))
        assertEquals("WARN", snapshot[1].level)
    }
}
