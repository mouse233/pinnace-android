package app.pinnace.android.remote

import app.pinnace.core.ffi.IceAgent
import app.pinnace.core.ffi.IceServer
import app.pinnace.core.ffi.NoHandle
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudflareManagerLogicTest {

    @Test fun filterTurnServersRequiresUdpNon443AndBothCredentials() {
        val advertised = listOf(
            CloudflareIceServer(
                urls = listOf(
                    "stun:stun.cloudflare.com:3478",
                    "turn:turn.cloudflare.com:3478?transport=udp",
                    "turn:turn.cloudflare.com:443?transport=udp",
                    "turns:turn.cloudflare.com:5349?transport=tcp",
                ),
                username = "user",
                credential = "secret",
            ),
            CloudflareIceServer(
                urls = listOf("turn:missing-cred.example:3478?transport=udp"),
                username = "user",
                credential = null,
            ),
            CloudflareIceServer(
                urls = listOf("turn:blank-user.example:3478?transport=udp"),
                username = " ",
                credential = "secret",
            ),
        )
        val filtered = CloudflareManager.filterTurnServers(advertised)
        assertEquals(
            listOf(IceServer("turn:turn.cloudflare.com:3478?transport=udp", "user", "secret")),
            filtered,
        )
    }

    @Test fun cloudflareAttemptObservesLateAddedAgentsAndCancelsJobs() {
        val jobs = CopyOnWriteArrayList<Job>()
        val agents = CopyOnWriteArrayList<IceAgent>()
        val result = CompletableDeferred<Boolean>()
        val attempt = CloudflareAttempt(jobs, agents, result, iceAttemptCount = 1)

        val job = Job()
        jobs += job
        // Simulates IceAgent.gather completing after begin() already returned CloudflareAttempt.
        agents += IceAgent(NoHandle)

        assertFalse(attempt.isCancelled)
        attempt.cancel()

        assertTrue(attempt.isCancelled)
        assertTrue(job.isCancelled)
    }

    @Test fun iceGatherFailureLeavesTheOtherAttemptRunning() = runTest {
        val attempt = CloudflareAttempt(emptyList(), emptyList(), CompletableDeferred(), iceAttemptCount = 2)
        supervisorScope {
            launch { attempt.runIceAttempt { error("ICE gather failed") } }.join()
            launch { attempt.runIceAttempt { true } }
            assertTrue(attempt.await())
        }
    }

    @Test fun onlyIceGatherFailureReachesTheRouteCaller() = runTest {
        val attempt = CloudflareAttempt(emptyList(), emptyList(), CompletableDeferred(), iceAttemptCount = 1)
        val error = IllegalStateException("ICE gather failed")
        supervisorScope {
            launch { attempt.runIceAttempt { throw error } }
            val reported = runCatching { attempt.await() }.exceptionOrNull()
            assertTrue(reported is IllegalStateException)
            assertEquals(error.message, reported?.message)
        }
    }
}
