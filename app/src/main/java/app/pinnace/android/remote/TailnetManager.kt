package app.pinnace.android.remote

import android.content.Context
import android.os.Build
import android.security.keystore.KeyPermanentlyInvalidatedException
import app.pinnace.core.ffi.PathGroup
import app.pinnace.core.ffi.PinnaceException
import app.pinnace.core.ffi.Tailnet
import app.pinnace.core.ffi.TailnetLogin
import app.pinnace.core.ffi.TailnetPeer
import app.pinnace.core.ffi.TailnetProblem
import app.pinnace.core.ffi.TailnetStatus
import app.pinnace.core.ffi.tailnetGenerateMachineKey
import app.pinnace.core.ffi.tailnetLoginWithAuthKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class TailnetState(
    val signedIn: Boolean = false,
    val busy: Boolean = false,
    val status: TailnetStatus? = null,
    val peers: List<TailnetPeer> = emptyList(),
    val authUrl: String? = null,
    val error: String? = null,
)

/**
 * The embedded userspace Tailnet node for this phone.
 *
 * The node is process-wide: starting one per connection would redo the control and WireGuard
 * handshakes and lose the remembered host addresses. Signing out keeps the machine key so the same
 * Tailscale device returns, and deletes the state (which contains the node's private keys).
 */
class TailnetManager(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateStore = SecretStore(context, "tailnet-state.bin", "pinnace.tailnet.state.v1")
    private val machineStore = SecretStore(context, "tailnet-machine.bin", "pinnace.tailnet.machine.v1")
    private val _state = MutableStateFlow(TailnetState())
    @Volatile private var node: Tailnet? = null
    @Volatile private var login: TailnetLogin? = null
    private var watcher: Job? = null
    private var signInJob: Job? = null
    @Volatile private var signInCancelled = false
    private var started = false
    private val startMutex = Mutex()
    private val signInMutex = Mutex()

    val state: StateFlow<TailnetState> = _state.asStateFlow()

    init {
        scope.launch { ensureStarted() }
    }

    /** Starts the stored node on first use, so an unused route never runs in the background. */
    suspend fun ensureStarted() {
        withContext(Dispatchers.IO) {
            startMutex.withLock {
                if (started) return@withLock
                restore()
                started = true
            }
        }
    }

    private suspend fun restore() {
        val saved = stateStore.read() ?: return
        try {
            resume(saved)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: PinnaceException.Tailnet) {
            stateStore.delete()
            node?.shutdown()
            node = null
            _state.update {
                it.copy(
                    signedIn = false,
                    error = if (error.problem is TailnetProblem.BadState) null else error.problem.message(),
                )
            }
        } catch (error: Exception) {
            node?.shutdown()
            node = null
            _state.update { it.copy(signedIn = false, error = error.message) }
        }
    }

    fun startSignIn(controlUrl: String?, authKey: String?) {
        if (signInJob?.isActive == true) return
        signInJob = scope.launch { signIn(controlUrl, authKey) }
    }

    fun cancelSignIn() {
        signInCancelled = true
        login?.cancel()
        login = null
        signInJob?.cancel()
        signInJob = null
        _state.update { it.copy(busy = false, authUrl = null, error = null) }
    }

    suspend fun signIn(controlUrl: String?, authKey: String?) = withContext(Dispatchers.IO) {
        ensureStarted()
        signInMutex.withLock {
            signInCancelled = false
            _state.update { it.copy(busy = true, error = null, authUrl = null) }
            val control = controlUrl?.trim()?.takeIf { it.isNotEmpty() }
            try {
                val machineKey = machineStore.read() ?: tailnetGenerateMachineKey().also {
                    machineStore.write(it)
                }
                val saved = if (authKey.isNullOrBlank()) {
                    val pending = TailnetLogin.start(control, hostname(), machineKey)
                    login = pending
                    val url = pending.authUrl()
                    if (url.isNotEmpty()) _state.update { it.copy(authUrl = url) }
                    val json = pending.waitAuthorized()
                    login = null
                    json
                } else {
                    tailnetLoginWithAuthKey(control, hostname(), authKey.trim(), machineKey)
                }
                resume(saved, persist = true)
                _state.update { it.copy(busy = false, authUrl = null, signedIn = true, error = null) }
            } catch (cancelled: CancellationException) {
                login?.cancel()
                login = null
                _state.update { it.copy(busy = false, authUrl = null) }
                throw cancelled
            } catch (error: Exception) {
                login?.cancel()
                login = null
                if (signInCancelled || !isActive) {
                    _state.update { it.copy(busy = false, authUrl = null) }
                    return@withLock
                }
                val detail = if (error is PinnaceException.Tailnet) {
                    error.problem.message()
                } else if (error is KeyPermanentlyInvalidatedException) {
                    KEY_INVALIDATED_MESSAGE
                } else {
                    error.message ?: "Tailscale sign-in failed."
                }
                _state.update {
                    it.copy(busy = false, authUrl = null, error = detail)
                }
            }
        }
    }

    private suspend fun stopNode(): Tailnet? {
        val current = node
        node = null
        stopTailnetWatcher(watcher) { current?.shutdown() }
        watcher = null
        return current
    }

    private suspend fun resume(saved: String, persist: Boolean = false) {
        // Finish any snapshot write from the old account before committing the new one.
        stopNode()
        if (persist) stateStore.write(saved)
        val started = Tailnet.resume(saved)
        node = started
        val status = started.status()
        _state.update {
            it.copy(signedIn = true, status = status, peers = runCatching { started.peers() }.getOrDefault(emptyList()))
        }
        watcher = scope.launch {
            var lastSaved = saved
            while (true) {
                val next = try {
                    started.nextStatus() ?: break
                } catch (_: Exception) {
                    break
                }
                _state.update {
                    it.copy(
                        signedIn = true,
                        status = next,
                        peers = runCatching { started.peers() }.getOrDefault(it.peers),
                        error = next.problem?.message(),
                    )
                }
                val snapshot = runCatching { started.stateJson() }.getOrNull()
                if (!snapshot.isNullOrEmpty() && snapshot != lastSaved) {
                    lastSaved = snapshot
                    stateStore.write(snapshot)
                }
            }
        }
    }

    suspend fun refreshPeers() = withContext(Dispatchers.IO) {
        val node = node ?: return@withContext
        _state.update {
            it.copy(
                status = runCatching { node.status() }.getOrNull() ?: it.status,
                peers = runCatching { node.peers() }.getOrDefault(it.peers),
            )
        }
    }

    suspend fun signOut() = clearAccount(resetKeys = false)

    private suspend fun clearAccount(resetKeys: Boolean) = withContext(Dispatchers.IO + NonCancellable) {
        signInCancelled = true
        signInJob?.cancel()
        login?.cancel()
        // Drain a cold restore and any interactive login before touching their stores.
        startMutex.withLock { started = true }
        signInMutex.withLock {
            login = null
            val current = stopNode()
            try {
                current?.logout()
            } catch (_: Exception) {
            }
            if (resetKeys) {
                stateStore.reset()
                machineStore.reset()
            } else {
                stateStore.delete()
            }
            _state.value = TailnetState()
        }
    }

    /**
     * Forgets everything this phone stored for Tailscale: the node state, the machine key and the
     * Keystore keys that protect them. The next sign-in registers a new device, so the old one
     * stays in the Tailscale admin console until it is removed there.
     */
    suspend fun reset() = clearAccount(resetKeys = true)

    /** Adds the host to `group` as one more way, or returns false when the Tailnet has no such peer. */
    suspend fun join(group: PathGroup, hostKey: String?, ip: String?, label: String): Boolean {
        val node = node ?: throw IllegalStateException("Tailscale is not signed in.")
        return node.join(group, hostKey, ip, label)
    }

    private fun TailnetProblem.message(): String = when (this) {
        TailnetProblem.NodeRemoved -> "This device was removed in the Tailscale admin console."
        TailnetProblem.KeyExpired -> "This device's Tailscale key expired; sign in again."
        TailnetProblem.NoLoginLink -> "Tailscale returned no sign-in link."
        TailnetProblem.LoginTimedOut -> "The Tailscale sign-in timed out."
        TailnetProblem.LoginEnded -> "The Tailscale sign-in ended."
        is TailnetProblem.BadState -> "The saved Tailscale state can't be read; sign in again."
        is TailnetProblem.Refused -> this.message
        is TailnetProblem.Other -> this.detail
    }

    private companion object {
        /** Android refused the Keystore key that protects the saved sign-in; nothing is reset for the person. */
        const val KEY_INVALIDATED_MESSAGE =
            "Android's key store can no longer use the key that protects this Tailscale sign-in " +
                "(key permanently invalidated). This is usually caused by a Keystore-spoofing module " +
                "such as TEESimulator. Exclude Pinnace from it; if the error stays, clear Pinnace's " +
                "storage in system settings and sign in again."
    }

    private fun hostname(): String {
        val model = Build.MODEL.lowercase().replace(Regex("[^a-z0-9-]+"), "-").trim('-')
        return "pinnace-android-" + model.ifEmpty { "phone" }.take(40)
    }
}

// Shutdown wakes a pending native nextStatus call. Join before the next
// account can write state, even if the watcher was already saving a snapshot.
internal suspend fun stopTailnetWatcher(watcher: Job?, shutdown: () -> Unit) {
    watcher?.cancel()
    shutdown()
    watcher?.join()
}
