package app.pinnace.android.remote

import android.content.Context
import app.pinnace.android.data.HostProfile
import app.pinnace.android.data.IdentityStorage
import app.pinnace.core.ffi.IceAgent
import app.pinnace.core.ffi.IceServer
import app.pinnace.core.ffi.Mapping
import app.pinnace.core.ffi.PathGroup
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    context: Context,
    private val identityStorage: IdentityStorage,
    clientId: String,
) {
    private val configured = clientId.isNotBlank()
    private val oauth = if (configured) CloudflareOAuth(clientId) else null
    private val store = SecretStore(context, "cloudflare-tokens.bin", "pinnace.cloudflare.tokens.v1")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _state = MutableStateFlow(CloudflareState(configured = configured))
    private var session: CloudflareSession? = null

    val state: StateFlow<CloudflareState> = _state.asStateFlow()

    init {
        if (configured) {
            scope.launch { restore() }
        }
    }

    private suspend fun restore() {
        val saved = store.read() ?: return
        val tokens = runCatching { json.decodeFromString<CloudflareTokens>(saved) }.getOrNull() ?: return
        session = makeSession(tokens)
        _state.update { it.copy(signedIn = true) }
    }

    suspend fun signIn() {
        val oauth = oauth
        if (oauth == null) {
            _state.update { it.copy(error = "This build has no Cloudflare OAuth client.") }
            return
        }
        _state.update { it.copy(busy = true, error = null, authUrl = null) }
        try {
            val tokens = oauth.signIn { url -> _state.update { it.copy(authUrl = url) } }
            store.write(json.encodeToString(CloudflareTokens.serializer(), tokens))
            session = makeSession(tokens)
            _state.update { it.copy(signedIn = true, busy = false, authUrl = null) }
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) {
                _state.update { it.copy(busy = false, authUrl = null) }
                throw error
            }
            _state.update {
                it.copy(busy = false, authUrl = null, error = error.message ?: "Cloudflare sign-in failed.")
            }
        }
    }

    suspend fun signOut() {
        val current = session
        session = null
        if (current != null) runCatching { current.revoke() }
        store.delete()
        _state.update {
            CloudflareState(configured = configured, error = null)
        }
    }

    /** Hosts a Mac listed in this account's mailbox. */
    suspend fun hosts(): List<CloudflareHost> {
        val api = api()
        val mailbox = CloudflareMailbox.find(api)
            ?: throw CloudflareException("No Mac has turned on Cloudflare remote access in this account.")
        return mailbox.hosts(api)
    }

    /**
     * Starts a punching attempt and, when the Mac published TURN servers, a relaying attempt.
     * Every host address the Mac listed is added to the group as a saved way too, so a Mac on the
     * same network answers before ICE finishes.
     */
    suspend fun begin(group: PathGroup, profile: HostProfile, targetKey: String): CloudflareAttempt {
        val api = api()
        val mailbox = CloudflareMailbox.find(api)
            ?: throw CloudflareException("No Mac has turned on Cloudflare remote access in this account.")
        val own = ownKey()
        val advertised = mailbox.iceServers(targetKey, api)
        val turn = advertised.flatMap { entry ->
            entry.urls
                .filter { it.startsWith("turn:") && it.contains("transport=udp") && !it.contains(":443?") }
                .map { IceServer(it, entry.username.orEmpty(), entry.credential.orEmpty()) }
        }
        profile.addresses.forEach { address ->
            try {
                group.addAddress(address.host, address.port.toUShort())
            } catch (_: Exception) {
                // A stale name in the listing must not stop the mailbox attempt.
            }
        }

        val plans = buildList {
            add(StunServers.map { IceServer(it, "", "") } to false)
            if (turn.isNotEmpty()) add(turn to true)
        }
        val jobs = CopyOnWriteArrayList<Job>()
        val agents = CopyOnWriteArrayList<IceAgent>()
        val result = CompletableDeferred<Boolean>()
        val remaining = AtomicInteger(plans.size)
        plans.forEach { (servers, relay) ->
            jobs += scope.launch {
                try {
                    if (attempt(group, api, mailbox, own, targetKey, relay, servers, agents)) {
                        result.complete(true)
                    }
                } finally {
                    if (remaining.decrementAndGet() == 0 && !result.isCompleted) {
                        result.complete(false)
                    }
                }
            }
        }
        return CloudflareAttempt(jobs.toList(), agents.toList(), result)
    }

    private suspend fun attempt(
        group: PathGroup,
        api: CloudflareApi,
        mailbox: CloudflareMailbox,
        own: String,
        targetKey: String,
        relay: Boolean,
        servers: List<IceServer>,
        agents: CopyOnWriteArrayList<IceAgent>,
    ): Boolean {
        val attemptId = SignalCodec.newAttempt()
        val agent = IceAgent.gather(servers)
        agents += agent
        var joined = false
        try {
            val candidates = agent.candidates().filter { SignalCodec.isRelay(it) == relay }
            if (candidates.isEmpty()) return false
            val credentials = agent.credentials()
            val mapping = agent.mapping()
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
            val deadline = System.currentTimeMillis() + 60_000
            while (System.currentTimeMillis() < deadline) {
                val answer = mailbox.takeAnswer(attemptId, own, api)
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
        } catch (error: kotlinx.coroutines.CancellationException) {
            agent.cancel()
            throw error
        } catch (_: Exception) {
            agent.cancel()
            return false
        }
    }

    private fun makeSession(tokens: CloudflareTokens): CloudflareSession {
        val oauth = oauth ?: throw IllegalStateException("Cloudflare is not configured")
        return CloudflareSession(oauth, tokens) { fresh ->
            store.write(json.encodeToString(CloudflareTokens.serializer(), fresh))
        }
    }

    private suspend fun api(): CloudflareApi {
        val session = session ?: throw CloudflareException("Sign in to Cloudflare first.")
        val token = try {
            session.token()
        } catch (error: CloudflareException) {
            if (error.signInExpired) {
                this.session = null
                store.delete()
                _state.update { it.copy(signedIn = false, error = error.message) }
            }
            throw error
        }
        return CloudflareApi(token)
    }

    private suspend fun ownKey(): String {
        val identity = identityStorage.loadOrCreate()
        return try {
            identity.key()
        } finally {
            identity.destroy()
        }
    }

    private companion object {
        val StunServers = listOf(
            "stun:stun.hitv.com:3478",
            "stun:stun.chat.bilibili.com:3478",
            "stun:stun.cloudflare.com:3478",
        )
    }
}

class CloudflareAttempt(
    private val jobs: List<Job>,
    private val agents: List<IceAgent>,
    private val result: CompletableDeferred<Boolean>,
) {
    suspend fun await(): Boolean = result.await()

    fun cancel() {
        jobs.forEach { it.cancel() }
        agents.forEach { runCatching { it.cancel() } }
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

    suspend fun token(): String = mutex.withLock {
        val now = System.currentTimeMillis() / 1000
        if (tokens.expiryEpochSeconds > now + 60) return tokens.accessToken
        val fresh = oauth.refresh(tokens)
        tokens = fresh
        save(fresh)
        fresh.accessToken
    }

    suspend fun revoke() = oauth.revoke(tokens)
}
