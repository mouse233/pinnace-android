package app.pinnace.android.data

import android.content.Context
import app.pinnace.android.connection.MeteredNetworkMonitor
import app.pinnace.android.session.CountingConnection
import app.pinnace.core.ffi.ConnectionInterface
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Accumulates the bytes a live [ConnectionInterface] moves and flushes them to [repository] every
 * few seconds, so the remote stream pays only two counter updates per frame instead of a disk write.
 *
 * Metering is sampled when each sample is recorded, not when a session starts: a phone moving from
 * Wi-Fi to cellular mid-session keeps the two classes separate.
 */
class DataUsageRecorder(
    context: Context,
    private val repository: DataUsageRepository,
    private val scope: CoroutineScope,
    private val meteredNetwork: MeteredNetworkMonitor = MeteredNetworkMonitor(context),
    private val flushIntervalMs: Long = FLUSH_INTERVAL_MS,
) {

    private data class PendingKey(
        val day: Long,
        val hostId: String,
        val hostName: String,
        val metered: Boolean,
    )

    private class Counter {
        val received = AtomicLong()
        val sent = AtomicLong()
    }

    private val pending = ConcurrentHashMap<PendingKey, Counter>()
    private val lock = Mutex()

    // LocalDate.now() is cheap but not free; refresh at most once a minute so a busy receive loop
    // never pays for it per frame. A session crossing midnight can misattribute at most 60 s.
    @Volatile
    private var cachedDay = LocalDate.now().toEpochDay()

    @Volatile
    private var cachedDayAt = System.currentTimeMillis()

    init {
        scope.launch {
            while (isActive) {
                delay(flushIntervalMs)
                flush()
            }
        }
    }

    /** Wraps [delegate] so every frame's payload lands in this host's buckets. */
    fun connection(
        delegate: ConnectionInterface,
        hostId: String,
        hostName: String,
    ): ConnectionInterface = CountingConnection(
        delegate = delegate,
        onSent = { bytes -> record(hostId, hostName, receivedBytes = 0, sentBytes = bytes) },
        onReceived = { bytes -> record(hostId, hostName, receivedBytes = bytes, sentBytes = 0) },
        onClosed = ::flushSoon,
    )

    /** Persists the drained counters; safe to call from any coroutine and idempotent when empty. */
    suspend fun flush() {
        lock.withLock {
            if (pending.isEmpty()) return
            val drained = mutableListOf<DataUsageEntry>()
            for (key in pending.keys.toList()) {
                pending.computeIfPresent(key) { _, counter ->
                    val received = counter.received.getAndSet(0)
                    val sent = counter.sent.getAndSet(0)
                    if (received > 0L || sent > 0L) {
                        drained += DataUsageEntry(
                            day = key.day,
                            hostId = key.hostId,
                            hostName = key.hostName,
                            metered = key.metered,
                            receivedBytes = received,
                            sentBytes = sent,
                        )
                    }
                    if (received > 0L || sent > 0L) counter else null
                }
            }
            if (drained.isEmpty()) return
            try {
                repository.add(drained)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep the bytes for the next tick rather than losing them to a transient write.
                drained.forEach(::requeue)
            }
        }
    }

    /** Drops both buffered and stored usage after the confirmation dialog. */
    suspend fun clearUsage() {
        lock.withLock {
            pending.clear()
            repository.clear()
        }
    }

    private fun flushSoon() {
        scope.launch { flush() }
    }

    private fun record(hostId: String, hostName: String, receivedBytes: Long, sentBytes: Long) {
        if (receivedBytes <= 0L && sentBytes <= 0L) return
        val key = PendingKey(
            day = todayEpochDay(),
            hostId = hostId,
            hostName = hostName,
            metered = meteredNetwork.isMetered,
        )
        pending.compute(key) { _, existing ->
            val counter = existing ?: Counter()
            if (receivedBytes > 0L) counter.received.addAndGet(receivedBytes)
            if (sentBytes > 0L) counter.sent.addAndGet(sentBytes)
            counter
        }
    }

    private fun requeue(entry: DataUsageEntry) {
        val key = PendingKey(entry.day, entry.hostId, entry.hostName, entry.metered)
        pending.compute(key) { _, existing ->
            val counter = existing ?: Counter()
            counter.received.addAndGet(entry.receivedBytes)
            counter.sent.addAndGet(entry.sentBytes)
            counter
        }
    }

    private fun todayEpochDay(): Long {
        val now = System.currentTimeMillis()
        if (now - cachedDayAt < DAY_REFRESH_MS) return cachedDay
        synchronized(this) {
            if (now - cachedDayAt >= DAY_REFRESH_MS) {
                cachedDay = LocalDate.now().toEpochDay()
                cachedDayAt = now
            }
            return cachedDay
        }
    }

    private companion object {
        const val FLUSH_INTERVAL_MS = 2_000L
        const val DAY_REFRESH_MS = 60_000L
    }
}
