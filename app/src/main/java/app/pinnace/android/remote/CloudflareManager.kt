package app.pinnace.android.remote

import android.content.Context
import app.pinnace.android.R
import app.pinnace.android.connection.Addresses
import app.pinnace.android.data.HostProfile
import app.pinnace.android.data.IdentityStorage
import app.pinnace.core.ffi.IceAgent
import app.pinnace.core.ffi.IceServer
import app.pinnace.core.ffi.PathGroup
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

data class CloudflareState(
    val configured: Boolean = false,
    val signedIn: Boolean = false,
    val busy: Boolean = false,
    val authUrl: String? = null,
    val error: String? = null,
    val accountName: String? = null,
)

/**
 * The Android side of Cloudflare remote access: OAuth, the D1 mailbox and the two ICE attempts.
 *
 * The Mac owns provisioning (the `pinnace` database, its TURN key and its `host` row). This
 * manager only signs in, lists the hosts that Mac made discoverable, and exchanges one offer and
 * one answer per attempt. TLS with the pinned host key still decides who is at the other end.
 */
class CloudflareManager(
    private val context: Context,
    private val identityStorage: IdentityStorage,
    clientId: String,
) {
    private val configured = clientId.isNotBlank()
    private val oauth = if (configured) CloudflareOAuth(clientId) else null
    private val store = SecretStore(context, "cloudflare-tokens.bin", "pinnace.cloudflare.tokens.v1")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _state = MutableStateFlow(CloudflareState(configured = configured))
    private val sessionMutex = Mutex()
    private val mailboxMutex = Mutex()
    private var session: CloudflareSession? = null
    private var cachedMailbox: CloudflareMailbox? = null
    private var signInJob: Job? = null
    private val restoreJob: Job? = if (configured) scope.launch { restore() } else null

    val state: StateFlow<CloudflareState> = _state.asStateFlow()

    /** Waits for the initial Keystore token restore before checking sign-in state. */
    suspend fun ensureRestored() {
        restoreJob?.join()
    }

    private suspend fun restore() {
        val saved = store.read() ?: return
        val tokens = runCatching { json.decodeFromString<CloudflareTokens>(saved) }.getOrNull() ?: return
        sessionMutex.withLock {
            if (session == null) {
                session = makeSession(tokens)
                _state.update { it.copy(signedIn = true) }
            }
        }
    }

    fun startSignIn() {
        if (signInJob?.isActive == true) return
        signInJob = scope.launch { signIn() }
    }

    fun cancelSignIn() {
        signInJob?.cancel()
        signInJob = null
        _state.update { it.copy(busy = false, authUrl = null) }
    }

    suspend fun signIn() = withContext(Dispatchers.IO) {
        ensureRestored()
        val oauth = oauth
        if (oauth == null) {
            _state.update { it.copy(error = "This build has no Cloudflare OAuth client.") }
            return@withContext
        }
        _state.update { it.copy(busy = true, error = null, authUrl = null) }
        try {
            val returnMessage = context.getString(R.string.remote_cloudflare_browser_close)
            val tokens = oauth.signIn(returnMessage) { url -> _state.update { it.copy(authUrl = url) } }
            store.write(json.encodeToString(CloudflareTokens.serializer(), tokens))
            sessionMutex.withLock {
                session = makeSession(tokens)
                cachedMailbox = null
            }
            _state.update { it.copy(signedIn = true, busy = false, authUrl = null) }
        } catch (error: CancellationException) {
            _state.update { it.copy(busy = false, authUrl = null) }
            throw error
        } catch (error: Exception) {
            _state.update {
                it.copy(busy = false, authUrl = null, error = error.message ?: "Cloudflare sign-in failed.")
            }
        }
    }

    suspend fun signOut() = withContext(Dispatchers.IO) {
        signInJob?.cancel()
        signInJob = null
        val current = sessionMutex.withLock {
            val previous = session
            session = null
            cachedMailbox = null
            previous
        }
        if (current != null) {
            try {
                current.revoke()
            } catch (_: Exception) {
            }
        }
        store.delete()
        _state.update {
            CloudflareState(configured = configured, error = null)
        }
    }

    /** Hosts a Mac listed in this account's mailbox. */
    suspend fun hosts(): List<CloudflareHost> {
        val mailbox = mailbox()
        return try {
            runWithApi { api -> mailbox.hosts(api) }
        } catch (error: CloudflareException) {
            if (!error.signInExpired) {
                mailboxMutex.withLock { cachedMailbox = null }
            }
            throw error
        }
    }

    /** Whether [targetKey] currently has a row in this account's D1 `host` table. */
    suspend fun hasHost(targetKey: String): Boolean {
        ensureRestored()
        if (!state.value.signedIn) return false
        return try {
            val mailbox = mailbox()
            runWithApi { api -> mailbox.iceServers(targetKey, api) != null }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Starts a punching attempt and, when the Mac published TURN servers, a relaying attempt.
     * Returns null when the Mac is not listed in the D1 `host` table.
     */
    suspend fun begin(
        group: PathGroup,
        profile: HostProfile,
        targetKey: String,
        ownKey: String? = null,
        includeProfileAddresses: Boolean = true,
    ): CloudflareAttempt? {
        val mailbox = mailbox()
        val own = ownKey ?: ownKey()
        val advertised = try {
            runWithApi { api -> mailbox.iceServers(targetKey, api) }
        } catch (error: CloudflareException) {
            if (!error.signInExpired) {
                mailboxMutex.withLock { cachedMailbox = null }
            }
            throw error
        } ?: return null
        val turn = filterTurnServers(advertised)

        val plans = buildList {
            add(StunServers.map { IceServer(it, "", "") } to false)
            if (turn.isNotEmpty()) add(turn to true)
        }
        val jobs = CopyOnWriteArrayList<Job>()
        val iceJobs = CopyOnWriteArrayList<Job>()
        val agents = CopyOnWriteArrayList<IceAgent>()
        val result = CompletableDeferred<Boolean>()
        val attemptHandle = CloudflareAttempt(jobs, agents, result, plans.size)

        if (includeProfileAddresses && profile.addresses.isNotEmpty()) {
            jobs += scope.launch {
                val (literals, names) = profile.addresses.partition {
                    Addresses.canonicalIp(it.host) != null
                }
                var added = 0
                for (address in literals + names) {
                    if (!isActive || attemptHandle.isCancelled || result.isCompleted) break
                    try {
                        group.addAddress(address.host, address.port.toUShort())
                        added++
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // A stale name in the listing must not stop the mailbox attempt.
                    }
                }
                if (added > 0) {
                    while (isActive && !attemptHandle.isCancelled && !result.isCompleted) {
                        if (runCatching { group.confirmed(250u) }.getOrDefault(false)) {
                            if (result.complete(true)) {
                                iceJobs.forEach { it.cancel() }
                            }
                            break
                        }
                    }
                }
            }
        }

        plans.forEach { (servers, relay) ->
            val job = scope.launch {
                attemptHandle.runIceAttempt {
                    attempt(group, mailbox, own, targetKey, relay, servers, agents, attemptHandle)
                }
            }
            iceJobs += job
            jobs += job
        }
        return attemptHandle
    }

    private suspend fun attempt(
        group: PathGroup,
        mailbox: CloudflareMailbox,
        own: String,
        targetKey: String,
        relay: Boolean,
        servers: List<IceServer>,
        agents: CopyOnWriteArrayList<IceAgent>,
        attemptHandle: CloudflareAttempt,
    ): Boolean {
        val attemptId = SignalCodec.newAttempt()
        val agent = IceAgent.gather(servers)
        agents += agent
        var joined = false
        try {
            if (attemptHandle.isCancelled) return false
            kotlin.coroutines.coroutineContext.ensureActive()
            val candidates = agent.candidates().filter { SignalCodec.isRelay(it) == relay }
            if (candidates.isEmpty()) return false
            val credentials = agent.credentials()
            val mapping = agent.mapping()
            runWithApi { api ->
                mailbox.send(
                    own,
                    targetKey,
                    SignalBody(
                        type = "offer",
                        attempt = attemptId,
                        ufrag = credentials.ufrag,
                        pwd = credentials.pwd,
                        candidates = candidates,
                        nat = mapping.toNat(),
                    ),
                    api,
                )
            }
            val deadline = System.currentTimeMillis() + 60_000
            while (System.currentTimeMillis() < deadline && !attemptHandle.isCancelled) {
                val answer = runWithApi { api -> mailbox.takeAnswer(attemptId, own, api) }
                if (answer == null) {
                    delay(2_000)
                    continue
                }
                if (answer.sender != targetKey) continue
                agent.addRemote(answer.body.candidates, answer.body.nat.toMapping())
                joined = agent.join(
                    group,
                    if (relay) "Cloudflare · TURN" else "Cloudflare",
                    answer.body.ufrag,
                    answer.body.pwd,
                )
                return joined
            }
            return false
        } finally {
            if (!joined) {
                try {
                    agent.cancel()
                } catch (_: Exception) {
                }
            }
        }
    }

    private suspend fun mailbox(): CloudflareMailbox {
        cachedMailbox?.let { return it }
        val found = runWithApi { api -> CloudflareMailbox.find(api) }
            ?: throw CloudflareException("No Mac has turned on Cloudflare remote access in this account.")
        return mailboxMutex.withLock {
            cachedMailbox ?: found.also { cachedMailbox = it }
        }
    }

    private fun makeSession(tokens: CloudflareTokens): CloudflareSession {
        val oauth = oauth ?: throw IllegalStateException("Cloudflare is not configured")
        return CloudflareSession(oauth, tokens) { fresh ->
            store.write(json.encodeToString(CloudflareTokens.serializer(), fresh))
        }
    }

    private suspend fun <T> runWithApi(block: suspend (CloudflareApi) -> T): T {
        ensureRestored()
        val activeSession = sessionMutex.withLock { session }
            ?: throw CloudflareException("Sign in to Cloudflare first.")
        val firstToken = fetchToken(activeSession, forceRefresh = false)
        return try {
            block(CloudflareApi(firstToken))
        } catch (error: CloudflareException) {
            if (!error.signInExpired) throw error
            mailboxMutex.withLock { cachedMailbox = null }
            val freshToken = fetchToken(activeSession, forceRefresh = true)
            try {
                block(CloudflareApi(freshToken))
            } catch (retryError: CloudflareException) {
                if (retryError.signInExpired) {
                    expireSession(retryError.message)
                }
                throw retryError
            }
        }
    }

    private suspend fun fetchToken(activeSession: CloudflareSession, forceRefresh: Boolean): String =
        try {
            activeSession.token(forceRefresh)
        } catch (error: CloudflareException) {
            if (error.signInExpired) {
                expireSession(error.message)
            }
            throw error
        }

    private suspend fun expireSession(message: String?) {
        sessionMutex.withLock {
            session = null
            cachedMailbox = null
        }
        store.delete()
        _state.update { it.copy(signedIn = false, error = message) }
    }

    private suspend fun ownKey(): String {
        val identity = identityStorage.loadOrCreate()
        return try {
            identity.key()
        } finally {
            identity.destroy()
        }
    }

    internal companion object {
        val StunServers = listOf(
            "stun:stun.hitv.com:3478",
            "stun:stun.chat.bilibili.com:3478",
            "stun:stun.cloudflare.com:3478",
        )

        /** Keeps only UDP TURN entries that carry both username and credential (Protocol v1 §11). */
        fun filterTurnServers(advertised: List<CloudflareIceServer>): List<IceServer> =
            advertised.flatMap { entry ->
                val username = entry.username?.takeIf { it.isNotBlank() } ?: return@flatMap emptyList()
                val credential = entry.credential?.takeIf { it.isNotBlank() } ?: return@flatMap emptyList()
                entry.urls
                    .filter { it.startsWith("turn:") && it.contains("transport=udp") && !it.contains(":443?") }
                    .map { IceServer(it, username, credential) }
            }
    }
}

class CloudflareAttempt(
    private val jobs: List<Job>,
    private val agents: List<IceAgent>,
    private val result: CompletableDeferred<Boolean>,
    iceAttemptCount: Int,
) {
    private val cancelled = AtomicBoolean(false)
    private val remaining = AtomicInteger(iceAttemptCount)
    private val firstFailure = AtomicReference<Exception?>()

    val isCancelled: Boolean get() = cancelled.get()

    suspend fun await(): Boolean = result.await()

    internal suspend fun runIceAttempt(connect: suspend () -> Boolean) {
        try {
            if (connect()) result.complete(true)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            firstFailure.compareAndSet(null, error)
        } finally {
            if (remaining.decrementAndGet() == 0) {
                val failure = firstFailure.get()
                if (failure == null) result.complete(false) else result.completeExceptionally(failure)
            }
        }
    }

    fun cancel() {
        cancelled.set(true)
        result.complete(false)
        jobs.forEach { it.cancel() }
        agents.forEach { agent ->
            try {
                agent.cancel()
            } catch (_: Exception) {
            }
        }
    }
}

/** A sign-in kept current. Cloudflare rotates refresh tokens, so every refresh is persisted. */
private class CloudflareSession(
    private val oauth: CloudflareOAuth,
    initial: CloudflareTokens,
    private val save: suspend (CloudflareTokens) -> Unit,
) {
    private val mutex = Mutex()
    private var tokens = initial
    private var refreshAllowedAt = 0L

    suspend fun token(forceRefresh: Boolean = false): String = mutex.withLock {
        val now = System.currentTimeMillis() / 1000
        if (!forceRefresh && tokens.expiryEpochSeconds > now + 60) return tokens.accessToken
        if (now < refreshAllowedAt) {
            throw CloudflareException(
                "Cloudflare is rate limiting sign-in. Try again shortly.",
                retryAfterSeconds = refreshAllowedAt - now,
            )
        }
        val fresh = try {
            oauth.refresh(tokens)
        } catch (error: CloudflareException) {
            error.retryAfterSeconds?.let { refreshAllowedAt = System.currentTimeMillis() / 1000 + it }
            throw error
        }
        tokens = fresh
        save(fresh)
        fresh.accessToken
    }

    suspend fun revoke() = oauth.revoke(tokens)
}
