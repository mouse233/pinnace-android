package app.pinnace.android.session

import app.pinnace.android.connection.ConnectionRoute
import app.pinnace.android.connection.DirectRouteProvider
import app.pinnace.android.connection.RouteLease
import app.pinnace.android.connection.RouteProvider
import app.pinnace.android.connection.RouteUnavailable
import app.pinnace.android.data.DataUsageRecorder
import app.pinnace.android.data.DesktopSizeMode
import app.pinnace.android.data.HostRepository
import app.pinnace.android.data.IdentityStorage
import app.pinnace.android.remote.CloudflareException
import app.pinnace.core.ffi.ActivePath
import app.pinnace.core.ffi.Carrier
import app.pinnace.core.ffi.ConnectionInterface
import app.pinnace.core.ffi.HostInfo
import app.pinnace.core.ffi.Identity
import app.pinnace.core.ffi.PathGroup
import app.pinnace.core.ffi.PathKind
import app.pinnace.core.ffi.PinnaceException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Opens a direct connection to a saved host and drives it through admission. Trust is saved only when the
 * code on the host's screen proved the host's key; a pinned key is never replaced by a different one.
 */
class HostConnector(
    private val identityStorage: IdentityStorage,
    private val hosts: HostRepository,
    private val dataUsage: DataUsageRecorder,
    private val routeProvider: RouteProvider = DirectRouteProvider,
    private val connectTimeoutMs: UInt = 15_000u,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    suspend fun connect(
        profileId: String,
        clientName: String,
        prompts: AdmissionPrompts,
        onState: suspend (AdmissionState) -> Unit = {},
    ): ConnectedHost {
        val profile = hosts.get(profileId)
            ?: throw SessionException(SessionFailure.Unknown("host profile $profileId is gone"))
        val lease = try {
            routeProvider.acquire(profile)
        } catch (error: RouteUnavailable) {
            val failure = when {
                error.localNetworkPermissionRequired -> SessionFailure.LocalNetworkPermissionRequired

                profile.usesWireGuardOnly ||
                    (profile.addresses.isEmpty() &&
                        profile.wireGuard != null &&
                        profile.tailnetIp == null &&
                        profile.cloudflareTargetKey == null) ->
                    SessionFailure.WireGuardUnavailable(error.message ?: "The WireGuard tunnel is unavailable.")

                profile.addresses.isEmpty() &&
                    (profile.tailnetIp != null || profile.cloudflareTargetKey != null || profile.hostKey != null) ->
                    SessionFailure.RemoteRouteUnavailable(error.message ?: "The remote route is unavailable.")

                else -> SessionFailure.NoAddresses
            }
            throw SessionException(failure, error)
        }
        if (lease.routes.isEmpty()) {
            lease.close()
            throw SessionException(SessionFailure.NoAddresses)
        }

        fun transportFailure(failure: SessionFailure, cause: Throwable? = null): SessionException {
            val canTryLocalNetwork = when (failure) {
                is SessionFailure.Network,
                is SessionFailure.Unreachable,
                is SessionFailure.WireGuardUnavailable,
                is SessionFailure.RemoteRouteUnavailable,
                -> lease.localNetworkPermissionBlocked
                else -> false
            }
            return SessionException(
                if (canTryLocalNetwork) SessionFailure.LocalNetworkPermissionRequired else failure,
                cause,
            )
        }

        val identity = try {
            loadIdentity()
        } catch (error: Throwable) {
            lease.close()
            throw error
        }
        val expectedKey = profile.hostKey ?: profile.tailnetDiscoveredKey
        val group = try {
            PathGroup(identity, expectedKey?.let { listOf(it) })
        } catch (error: PinnaceException) {
            identity.destroy()
            lease.close()
            throw SessionException(error.asSessionFailure(), error)
        }

        var connection: ConnectionInterface? = null
        try {
            val ownKey = identity.key()
            // Tailscale and Cloudflare add their own way here; a direct lease only adds its
            // addresses. The budget covers a mailbox round trip and the ICE attempts, not the
            // QUIC/TCP race that follows.
            val prepared = try {
                withTimeout(lease.prepareBudgetMs) {
                    withContext(Dispatchers.IO) { lease.prepare(group, ownKey) }
                }
            } catch (timedOut: TimeoutCancellationException) {
                val failure = if (group.refusedKey()) {
                    SessionFailure.HostIdentityMismatch
                } else {
                    SessionFailure.Unreachable(unreachableDetail(profile.displayName))
                }
                throw transportFailure(failure, timedOut)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (group.refusedKey() || (error is PinnaceException && error.indicatesKeyMismatch())) {
                    throw SessionException(SessionFailure.HostIdentityMismatch, error)
                }
                val failure = when {
                    error is RouteUnavailable ||
                        (error is CloudflareException && error.signInExpired) ||
                        error is IllegalStateException ->
                        SessionFailure.RemoteRouteUnavailable(error.message ?: "The remote route failed.")

                    error is PinnaceException -> error.asSessionFailure()
                    profile.addresses.isEmpty() ->
                        SessionFailure.Network(error.message ?: "The remote route failed.")

                    else ->
                        SessionFailure.Unreachable(error.message ?: unreachableDetail(profile.displayName))
                }
                throw transportFailure(failure, error)
            }
            if (!prepared) {
                val failure = if (group.refusedKey()) {
                    SessionFailure.HostIdentityMismatch
                } else {
                    SessionFailure.Unreachable(unreachableDetail(profile.displayName))
                }
                throw transportFailure(failure)
            }

            // connect() owns the upstream QUIC/TCP race: it starts a TLS/TCP
            // handshake beside the QUIC one and uses TCP if QUIC has not finished
            // its head start. confirmed() observes only QUIC probes, so waiting
            // for it first would strand TCP-only networks. The outer timeout is
            // finite and cancelling it frees the Rust future (and its sockets).
            val connectBudget = maxOf(connectTimeoutMs.toLong(), lease.connectBudgetMs)
            val exhaustedEarly = AtomicBoolean(false)
            val live = try {
                // The timeout runs on the caller's dispatcher; the blocking
                // poll of the Rust future runs on IO. Otherwise a busy UniFFI
                // poll can starve the timer and hang the main thread.
                withTimeout(connectBudget) {
                    coroutineScope {
                        val startedAt = System.nanoTime()
                        val connectDeferred = async(Dispatchers.IO) { lease.connect(group) }
                        val exhaustWatcher = if (lease.connectBudgetMs > connectTimeoutMs.toLong()) {
                            launch {
                                lease.awaitExhausted()
                                withContext(Dispatchers.IO) { group.settled() }
                                val remainingTcpWindow = lease.remainingTcpWindowMs(startedAt, connectTimeoutMs.toLong())
                                if (remainingTcpWindow > 0) delay(remainingTcpWindow)
                                exhaustedEarly.set(true)
                                connectDeferred.cancel()
                            }
                        } else {
                            null
                        }
                        try {
                            connectDeferred.await()
                        } finally {
                            exhaustWatcher?.cancel()
                        }
                    }
                }
            } catch (timedOut: TimeoutCancellationException) {
                val failure = if (group.refusedKey()) {
                    SessionFailure.HostIdentityMismatch
                } else {
                    SessionFailure.Unreachable(unreachableDetail(profile.displayName))
                }
                throw transportFailure(failure, timedOut)
            } catch (cancelled: CancellationException) {
                if (exhaustedEarly.get()) {
                    val failure = if (group.refusedKey()) {
                        SessionFailure.HostIdentityMismatch
                    } else {
                        SessionFailure.Unreachable(unreachableDetail(profile.displayName))
                    }
                    throw transportFailure(failure, cancelled)
                }
                throw cancelled
            } catch (error: PinnaceException) {
                if (group.refusedKey() || error.indicatesKeyMismatch()) {
                    throw SessionException(SessionFailure.HostIdentityMismatch, error)
                }
                throw transportFailure(error.asSessionFailure(), error)
            }
            connection = live
            // Count admission too: it is traffic this phone spent to reach this Mac.
            val tracked = dataUsage.connection(live, profile.id, profile.displayName)
            connection = tracked
            if (!profile.usesWireGuardOnly) {
                val target = profile.cloudflareTargetKey
                val peerKey = runCatching { live.peerKey() }.getOrNull()
                if (target != null && peerKey != null && peerKey != target) {
                    throw SessionException(SessionFailure.HostIdentityMismatch)
                }
            }
            onState(AdmissionState.Connecting)

            val outcome = try {
                AdmissionClient(
                    channel = ConnectionAdmissionChannel(tracked),
                    hostName = profile.displayName,
                    clientName = clientName,
                    ownKey = ownKey,
                    trustedKey = profile.hostKey,
                    prompts = prompts,
                    listener = onState,
                ).admit()
            } catch (error: PinnaceException) {
                throw SessionException(error.asSessionFailure(), error)
            }

            if (!profile.usesWireGuardOnly) {
                val target = profile.cloudflareTargetKey
                if (target != null && outcome.hostKey != target) {
                    throw SessionException(SessionFailure.HostIdentityMismatch)
                }
            }

            val now = clock()
            if (outcome.pairedNow) {
                hosts.setTrustedKey(profile.id, outcome.hostKey, outcome.host.computerName, now)
            } else {
                hosts.markSeen(profile.id, now)
            }

            return ConnectedHost(
                profileId = profile.id,
                host = outcome.host,
                hostKey = outcome.hostKey,
                connection = tracked,
                group = group,
                identity = identity,
                audioEnabled = profile.audioEnabled,
                automaticPerformance = profile.automaticPerformance,
                maxBitrate = profile.maxBitrate,
                maxFps = profile.maxFps,
                hdrEnabled = profile.hdrEnabled,
                desktopSize = profile.desktopSize,
                fitsContent = profile.fitsContent,
                observeOnly = profile.observeOnly,
                routes = lease.routes,
                lease = lease,
            )
        } catch (error: Throwable) {
            try {
                connection?.shutdown()
            } catch (_: Exception) {
            }
            try {
                group.destroy()
            } catch (_: Exception) {
            }
            try {
                identity.destroy()
            } catch (_: Exception) {
            }
            lease.close()
            throw error
        }
    }

    private suspend fun loadIdentity(): Identity = try {
        identityStorage.loadOrCreate()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        throw SessionException(
            SessionFailure.IdentityUnavailable(
                error.message ?: "The device identity could not be loaded.",
            ),
            error,
        )
    }

    private fun unreachableDetail(hostName: String): String =
        "No answer from $hostName over QUIC or TLS/TCP. Check that the addresses are right and the host's pairing window is open."

    /**
     * A wrong pinned key over TCP surfaces as rustls InvalidCertificate, because
     * the typed core error is only Network; QUIC reports it through refusedKey().
     * Both are the same person-visible diagnosis and never a silent re-pair.
     */
    private fun PinnaceException.indicatesKeyMismatch(): Boolean {
        if (this !is PinnaceException.Network) return false
        return detail.contains("ApplicationVerificationFailure", ignoreCase = true) ||
            detail.contains("InvalidCertificate", ignoreCase = true)
    }
}

/**
 * An admitted connection at the `admitted` phase, ready for `beginSession` (media follows in M3).
 * The path group must stay alive with the connection so the core can move it to a better path.
 */
class ConnectedHost internal constructor(
    val profileId: String,
    val host: HostInfo,
    val hostKey: String,
    val connection: ConnectionInterface,
    private val group: PathGroup,
    private val identity: Identity,
    /** The saved profile's sound preference; the host must also advertise `HostFeature.AUDIO`. */
    val audioEnabled: Boolean = true,
    /** Derive the session's limits from whether the current network is metered. */
    val automaticPerformance: Boolean = true,
    /** The saved profile's custom bitrate ceiling in bits per second, when the person set one. */
    val maxBitrate: Int? = null,
    /** The saved profile's custom frame-rate ceiling, when the person set one. */
    val maxFps: Int? = null,
    /** The saved profile's HDR preference, before the decoder's capability is considered. */
    val hdrEnabled: Boolean = false,
    /** The saved profile's logical desktop size preference. */
    val desktopSize: DesktopSizeMode = DesktopSizeMode.Native,
    /** The saved profile's layout preference; `beginSession` seeds `SessionOptions.fitsContent`. */
    val fitsContent: Boolean = true,
    /** Start as `SessionRole.OBSERVE` so this phone watches until it sends `takeControl`. */
    val observeOnly: Boolean = false,
    /** The routes this session was opened with, best first; the first is the carrier route. */
    val routes: List<ConnectionRoute>,
    private val lease: RouteLease,
) {
    /** The carrier route this session was opened with, for diagnostics. */
    val route: ConnectionRoute get() = routes.first()

    val pathKind: PathKind get() = connection.pathKind()
    val carrier: Carrier get() = connection.carrier()
    val rttMs: UInt get() = connection.rttMs()

    /** The address the host's packets came from, as this device sees it. */
    val peerIp: String?
        get() = try {
            connection.peerIp()
        } catch (_: PinnaceException) {
            null
        }

    /** The best kind among the ways confirmed to this host, if any is. */
    fun bestPath(): PathKind? = try {
        group.best()
    } catch (_: PinnaceException) {
        null
    }

    /** The way the connection is going by now, with the label it was added under. */
    fun activePath(): ActivePath? = try {
        group.active()
    } catch (_: PinnaceException) {
        null
    }

    /**
     * Confirms anew every way the host isn't known to answer over, so a stalled path is dropped
     * before the next check. The live connection keeps its current way until another answers.
     */
    fun refreshPaths() {
        try {
            group.refresh()
        } catch (_: PinnaceException) {
        }
    }

    /** Waits until no way is still being confirmed; then [bestPath] is the final answer. */
    suspend fun settlePaths() {
        try {
            group.settled()
        } catch (_: PinnaceException) {
        }
    }

    /**
     * Confirms every way to the host anew, as after the phone moved from Wi-Fi to cellular. The
     * live connection stays on its current path until another one answers.
     */
    fun networkChanged() {
        // The process-wide ConnectivityManager callback rebinds every running
        // tunnel, so this path only re-races the Rust core's own routes.
        try {
            group.networkChanged()
        } catch (_: PinnaceException) {
            // A closed group cannot re-race; the session reports the failure through recv.
        }
    }

    /** Ends the session and releases the Rust handles. Safe to call more than once. */
    fun close() {
        try {
            connection.shutdown()
        } catch (_: Exception) {
        }
        try {
            group.destroy()
        } catch (_: Exception) {
        }
        try {
            identity.destroy()
        } catch (_: Exception) {
        }
        lease.close()
    }
}
