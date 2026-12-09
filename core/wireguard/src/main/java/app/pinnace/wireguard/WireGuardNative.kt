package app.pinnace.wireguard

import app.pinnace.wireguard.wg.Forwarder
import app.pinnace.wireguard.wg.Tunnel
import app.pinnace.wireguard.wg.Wg
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Thin, typed wrapper over the gomobile bindings. Configuration and status cross
 * the Go boundary as JSON because gomobile does not bind slice-typed fields;
 * kotlinx.serialization keeps both sides' models checked.
 *
 * No Kotlin code implements WireGuard or TCP/IP: [Wg] is wireguard-go and
 * gVisor, compiled by scripts/build-wireguard.sh.
 */
object WireGuardNative {

    /** A Go or configuration error, worded for the person or the diagnostics log. */
    class Failure(message: String, cause: Throwable? = null) : Exception(message, cause)

    private val outbound = Json {
        encodeDefaults = true
        explicitNulls = false
    }
    private val inbound = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    suspend fun parse(text: String): WireGuardConfig = withContext(Dispatchers.IO) {
        try {
            inbound.decodeFromString<WireGuardConfig>(Wg.parseConfig(text))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            throw Failure(error.message ?: "The configuration could not be parsed.", error)
        }
    }

    /** Validates a hand-edited configuration before it is saved. */
    suspend fun validate(config: WireGuardConfig) = withContext(Dispatchers.IO) {
        try {
            Wg.validateConfigJSON(outbound.encodeToString(WireGuardConfig.serializer(), config))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            throw Failure(error.message ?: "The configuration is not valid.", error)
        }
    }

    internal suspend fun start(config: WireGuardConfig): NativeTunnel = withContext(Dispatchers.IO) {
        val json = outbound.encodeToString(WireGuardConfig.serializer(), config)
        try {
            NativeTunnel(Wg.startTunnel(json))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            throw Failure(error.message ?: "The tunnel could not start.", error)
        }
    }

    /** Read-only access for tests and diagnostics; the manager owns the lifecycle. */
    internal class NativeTunnel(val handle: Tunnel) {
        suspend fun status(): WireGuardStatus = withContext(Dispatchers.IO) {
            try {
                inbound.decodeFromString<WireGuardStatus>(handle.statusJSON())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                throw Failure(error.message ?: "The tunnel status could not be read.", error)
            }
        }

        /**
         * Opens a real TCP connection to the target through gVisor, not to the
         * loopback forwarder. Cancelling the coroutine calls the Go probe's
         * Cancel, which stops the dial and releases its socket.
         */
        suspend fun probeTcp(
            targetHost: String,
            targetPort: Int,
            timeoutMs: Int,
        ): WireGuardTcpProbe = withContext(Dispatchers.IO) {
            val probe = try {
                handle.beginProbe(targetHost, targetPort.toLong(), timeoutMs.toLong())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                throw Failure(error.message ?: "The tunnel probe could not start.", error)
            }
            val context = currentCoroutineContext()
            val registration = context[Job]?.invokeOnCompletion { cause ->
                if (cause is CancellationException) probe.cancel()
            }
            try {
                val encoded = try {
                    probe.await()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    context.ensureActive()
                    throw Failure(error.message ?: "The tunnel probe failed.", error)
                }
                // A cancellation while the blocking JNI call ran must win over
                // the result it happened to return.
                context.ensureActive()
                inbound.decodeFromString<WireGuardTcpProbe>(encoded)
            } finally {
                registration?.dispose()
                probe.cancel()
            }
        }

        suspend fun forward(targetHost: String, targetPort: Int): NativeForwarder =
            withContext(Dispatchers.IO) {
                try {
                    val forwarder = handle.forward(targetHost, targetPort.toLong())
                    NativeForwarder(forwarder)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    throw Failure(
                        error.message ?: "The tunnel forwarder could not be created.",
                        error,
                    )
                }
            }

        fun refresh() {
            try {
                handle.refresh()
            } catch (_: Exception) {
                // A tunnel the OS is tearing down cannot rebind; the next send reports it.
            }
        }

        fun close() {
            try {
                handle.close()
            } catch (_: Exception) {
            }
        }
    }

    internal class NativeForwarder(val handle: Forwarder) {
        val localPort: Int get() = handle.localPort().toInt()

        fun close() {
            try {
                handle.close()
            } catch (_: Exception) {
            }
        }
    }
}
