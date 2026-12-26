package app.pinnace.wireguard

import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The one owner of live WireGuard tunnels and their loopback forwarders.
 *
 * Tunnels start on demand and stop after [idleTimeoutMs] without a user, so a
 * device-list probe, a connection test and a session share one device instead of
 * building three. A tunnel's configuration is frozen while it is in use; an edit
 * applies the next time it starts. Forwarders are shared per (tunnel, target),
 * which is what lets the TCP and UDP carriers reach the same host over one
 * loopback port.
 *
 * Nothing here runs in the background: a tunnel exists only while a lease is
 * held, and the short idle grace only prevents churn between two close actions
 * (for example a probe followed by a session).
 */
class WireGuardTunnelManager internal constructor(
    private val backend: WireGuardBackend,
    private val idleTimeoutMs: Long = DEFAULT_IDLE_TIMEOUT_MS,
    private val statusIntervalMs: Long = DEFAULT_STATUS_INTERVAL_MS,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    /** Starts (or joins) a tunnel and holds it until [TunnelLease.release]. */
    constructor(
        idleTimeoutMs: Long = DEFAULT_IDLE_TIMEOUT_MS,
        statusIntervalMs: Long = DEFAULT_STATUS_INTERVAL_MS,
    ) : this(
        NativeWireGuardBackend,
        idleTimeoutMs,
        statusIntervalMs,
        CoroutineScope(SupervisorJob() + Dispatchers.Default),
        Dispatchers.IO,
    )

    private data class TunnelRuntime(
        val key: String,
        val config: WireGuardConfig,
        val tunnel: WireGuardBackend.TunnelHandle,
        var refs: Int = 0,
        var stopJob: Job? = null,
    )

    private data class ForwarderKey(val tunnelKey: String, val host: String, val port: Int)

    private data class ForwarderRuntime(
        val key: ForwarderKey,
        val forwarder: WireGuardBackend.ForwarderHandle,
        var refs: Int = 0,
        var closeJob: Job? = null,
    )

    private class Transition {
        val mutex = Mutex()
        val drained = CompletableDeferred<Unit>()
        var users = 0
    }

    // Shutdown blocks new transitions while existing ones drain. Slow endpoint
    // resolution and forwarder creation only serialize users of the same key.
    private val lock = Any()
    private val shutdownGate = Mutex()
    private val transitions = mutableMapOf<String, Transition>()

    private suspend fun <T> withTunnelLock(key: String, action: suspend () -> T): T {
        val transition = shutdownGate.withLock {
            synchronized(lock) {
                transitions.getOrPut(key) { Transition() }.also { it.users++ }
            }
        }
        try {
            return transition.mutex.withLock { action() }
        } finally {
            synchronized(lock) {
                transition.users--
                if (transition.users == 0) {
                    transitions.remove(key)
                    transition.drained.complete(Unit)
                }
            }
        }
    }

    private val tunnels = mutableMapOf<String, TunnelRuntime>()
    private val forwarders = mutableMapOf<ForwarderKey, ForwarderRuntime>()

    /**
     * A lease on a running tunnel, without a forwarder. Used by the tunnel
     * manager screen to show handshake and traffic while it is open.
     */
    inner class TunnelLease internal constructor(internal val key: String) {
        private val released = AtomicBoolean(false)

        fun release() {
            if (released.compareAndSet(false, true)) releaseTunnel(key)
        }

        fun refresh() = refreshTunnel(key)
    }

    /**
     * A loopback endpoint for one fixed target. [localPort] serves both TCP and
     * UDP; hand it to `PathGroup.addAddress` as `127.0.0.1`.
     */
    inner class RouteLease internal constructor(
        internal val key: String,
        internal val host: String,
        internal val port: Int,
        val localPort: Int,
    ) {
        private val released = AtomicBoolean(false)

        fun release() {
            if (released.compareAndSet(false, true)) releaseRoute(key, host, port)
        }

        fun refresh() = refreshTunnel(key)

        /**
         * A real remote TCP probe through this route's tunnel and fixed target,
         * not through the loopback forwarder. The lease keeps the tunnel alive
         * for the duration; cancellation propagates to the Go dial.
         */
        suspend fun probeTcp(timeoutMs: Int): WireGuardTcpProbe {
            val runtime = synchronized(lock) { tunnels[key] }
                ?: return WireGuardTcpProbe(
                    outcome = WireGuardProbeOutcome.Unavailable,
                    detail = "The WireGuard tunnel is not running.",
                )
            return runtime.tunnel.probeTcp(host, port, timeoutMs)
        }
    }

    suspend fun acquireTunnel(key: String, config: WireGuardConfig): TunnelLease =
        withTunnelLock(key) {
            val runtime = ensureTunnelLocked(key, config)
            synchronized(lock) {
                runtime.refs += 1
                runtime.stopJob?.cancel()
                runtime.stopJob = null
            }
            TunnelLease(key)
        }

    suspend fun acquireRoute(
        key: String,
        config: WireGuardConfig,
        targetHost: String,
        targetPort: Int,
    ): RouteLease {
        if (targetPort !in 1..65535) {
            throw WireGuardNative.Failure("The tunnel target port must be 1–65535.")
        }
        return withTunnelLock(key) {
            val tunnel = ensureTunnelLocked(key, config)
            val forwarderKey = ForwarderKey(key, targetHost, targetPort)
            val existing = synchronized(lock) { forwarders[forwarderKey] }
            if (existing != null) {
                synchronized(lock) {
                    existing.refs += 1
                    existing.closeJob?.cancel()
                    existing.closeJob = null
                }
                return@withTunnelLock RouteLease(key, targetHost, targetPort, existing.forwarder.localPort)
            }

            // The forwarder itself holds a tunnel reference, so the tunnel cannot be
            // stopped while its loopback port is still open for reuse.
            synchronized(lock) {
                tunnel.refs += 1
                tunnel.stopJob?.cancel()
                tunnel.stopJob = null
            }
            val forwarder = try {
                tunnel.tunnel.forward(targetHost, targetPort)
            } catch (error: Throwable) {
                synchronized(lock) { tunnel.refs = max(0, tunnel.refs - 1) }
                scheduleStopIfIdle(tunnel)
                throw error
            }
            val runtime = ForwarderRuntime(forwarderKey, forwarder, refs = 1)
            synchronized(lock) { forwarders[forwarderKey] = runtime }
            RouteLease(key, targetHost, targetPort, forwarder.localPort)
        }
    }

    /**
     * Emits live status every [statusIntervalMs] while collected. A stopped
     * tunnel emits null rather than a stale handshake; collection stops the
     * polling, so no tunnel is inspected off-screen.
     */
    fun statusFlow(key: String): Flow<WireGuardStatus?> = flow {
        while (currentCoroutineContext().isActive) {
            val runtime = synchronized(lock) { tunnels[key] }
            val status = try {
                runtime?.let { it.tunnel.status() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            }
            emit(status)
            delay(statusIntervalMs)
        }
    }

    /** Rebinds every running tunnel's sockets after Android changed networks. */
    suspend fun refreshAll() {
        val running = synchronized(lock) { tunnels.values.map { it.tunnel } }
        if (running.isEmpty()) return
        withContext(ioDispatcher) {
            running.forEach { it.refresh() }
        }
    }

    /** Stops everything now. The process ending also releases the sockets. */
    suspend fun shutdown() {
        shutdownGate.withLock {
            val pending = synchronized(lock) { transitions.values.toList() }
            pending.forEach { it.drained.await() }
            val openForwarders = synchronized(lock) {
                forwarders.values.toList().also { forwarders.clear() }
            }
            openForwarders.forEach { it.closeJob?.cancel(); it.forwarder.close() }
            val openTunnels = synchronized(lock) {
                tunnels.values.toList().also { tunnels.clear() }
            }
            openTunnels.forEach { it.stopJob?.cancel(); it.tunnel.close() }
        }
    }

    private suspend fun ensureTunnelLocked(key: String, config: WireGuardConfig): TunnelRuntime {
        val existing = synchronized(lock) { tunnels[key] }
        if (existing != null) {
            // A configuration edit must not cut a live session. The running tunnel
            // keeps the configuration it started with; the next start uses the new one.
            val inUse = synchronized(lock) { existing.refs }
            if (existing.config == config || inUse > 0) return existing
            synchronized(lock) { tunnels.remove(key) }
            existing.stopJob?.cancel()
            existing.tunnel.close()
        }
        val tunnel = backend.start(config)
        val runtime = TunnelRuntime(key, config, tunnel)
        synchronized(lock) { tunnels[key] = runtime }
        return runtime
    }

    private fun releaseTunnel(key: String) {
        val runtime = synchronized(lock) {
            val running = tunnels[key] ?: return
            running.refs = max(0, running.refs - 1)
            running
        }
        scheduleStopIfIdle(runtime)
    }

    private fun scheduleStopIfIdle(runtime: TunnelRuntime) {
        synchronized(lock) {
            if (runtime.refs > 0 || tunnels[runtime.key] !== runtime) return
            if (runtime.stopJob?.isActive == true) return
            runtime.stopJob = scope.launch {
                delay(idleTimeoutMs)
                withTunnelLock(runtime.key) {
                    val removable = synchronized(lock) {
                        runtime.refs == 0 && tunnels[runtime.key] === runtime
                    }
                    if (!removable) return@withTunnelLock
                    synchronized(lock) { tunnels.remove(runtime.key) }
                    runtime.tunnel.close()
                }
            }
        }
    }

    private fun releaseRoute(key: String, host: String, port: Int) {
        val forwarderKey = ForwarderKey(key, host, port)
        val runtime = synchronized(lock) {
            val running = forwarders[forwarderKey] ?: return
            running.refs = max(0, running.refs - 1)
            running
        }
        synchronized(lock) {
            if (runtime.refs > 0 || forwarders[forwarderKey] !== runtime) return
            if (runtime.closeJob?.isActive == true) return
            runtime.closeJob = scope.launch {
                delay(idleTimeoutMs)
                withTunnelLock(key) {
                    val removable = synchronized(lock) {
                        runtime.refs == 0 && forwarders[forwarderKey] === runtime
                    }
                    if (!removable) return@withTunnelLock
                    synchronized(lock) { forwarders.remove(forwarderKey) }
                    runtime.forwarder.close()
                    releaseTunnel(forwarderKey.tunnelKey)
                }
            }
        }
    }

    private fun refreshTunnel(key: String) {
        val runtime = synchronized(lock) { tunnels[key] } ?: return
        scope.launch(ioDispatcher) { runtime.tunnel.refresh() }
    }

    private companion object {
        const val DEFAULT_IDLE_TIMEOUT_MS = 60_000L
        const val DEFAULT_STATUS_INTERVAL_MS = 2_000L
    }
}

/**
 * The narrow surface the manager needs. The production implementation is the
 * Go bridge; unit tests substitute an in-memory tunnel so lifecycle and sharing
 * are verified without loading an Android shared library.
 */
internal interface WireGuardBackend {
    suspend fun start(config: WireGuardConfig): TunnelHandle

    interface TunnelHandle {
        suspend fun status(): WireGuardStatus
        suspend fun forward(targetHost: String, targetPort: Int): ForwarderHandle
        suspend fun probeTcp(targetHost: String, targetPort: Int, timeoutMs: Int): WireGuardTcpProbe
        fun refresh()
        fun close()
    }

    interface ForwarderHandle {
        val localPort: Int
        fun close()
    }
}

internal object NativeWireGuardBackend : WireGuardBackend {
    override suspend fun start(config: WireGuardConfig): WireGuardBackend.TunnelHandle {
        val tunnel = WireGuardNative.start(config)
        return object : WireGuardBackend.TunnelHandle {
            override suspend fun status(): WireGuardStatus = tunnel.status()

            override suspend fun forward(
                targetHost: String,
                targetPort: Int,
            ): WireGuardBackend.ForwarderHandle {
                val forwarder = tunnel.forward(targetHost, targetPort)
                return object : WireGuardBackend.ForwarderHandle {
                    override val localPort: Int get() = forwarder.localPort
                    override fun close() = forwarder.close()
                }
            }

            override suspend fun probeTcp(
                targetHost: String,
                targetPort: Int,
                timeoutMs: Int,
            ): WireGuardTcpProbe = tunnel.probeTcp(targetHost, targetPort, timeoutMs)

            override fun refresh() = tunnel.refresh()
            override fun close() = tunnel.close()
        }
    }
}
