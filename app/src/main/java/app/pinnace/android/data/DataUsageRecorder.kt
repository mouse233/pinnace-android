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
 * Wi-Fi to cellular mid-session keeps the two classes separate. Each connection owns its counters,
 * so recording a frame is one volatile read and one atomic add - the day/host grouping key is only
 * built when a flush persists the drained totals.
 */
class DataUsageRecorder(
    context: Context,
    private val repository: DataUsageRepository,
    private val scope: CoroutineScope,
    private val meteredNetwork: MeteredNetworkMonitor = MeteredNetworkMonitor(context),
    private val flushIntervalMs: Long = FLUSH_INTERVAL_MS,
) {

    /** One connection's counters, split by metering so a mid-session network switch stays honest. */
    private class ConnectionCounters(
        val hostId: String,
        val hostName: String,
        private val metered: () -> Boolean,
    ) {
        private val receivedUnmetered = AtomicLong()
        private val receivedMetered = AtomicLong()
        private val sentUnmetered = AtomicLong()
        private val sentMetered = AtomicLong()

        @Volatile
        var closed = false

        fun addReceived(bytes: Long) {
            if (bytes <= 0L) return
            (if (metered()) receivedMetered else receivedUnmetered).addAndGet(bytes)
        }

        fun addSent(bytes: Long) {
            if (bytes <= 0L) return
            (if (metered()) sentMetered else sentUnmetered).addAndGet(bytes)
        }

        fun clear() {
            receivedUnmetered.set(0)
            receivedMetered.set(0)
            sentUnmetered.set(0)
            sentMetered.set(0)
        }

        fun add(entry: DataUsageEntry) {
            (if (entry.metered) receivedMetered else receivedUnmetered)
                .addAndGet(entry.receivedBytes)
            (if (entry.metered) sentMetered else sentUnmetered)
                .addAndGet(entry.sentBytes)
        }

        fun isDrained(): Boolean =
            receivedUnmetered.get() == 0L && receivedMetered.get() == 0L &&
                sentUnmetered.get() == 0L && sentMetered.get() == 0L

        /** Drains every counter into [day]'s entries; empty when nothing moved since the last flush. */
        fun drain(day: Long): List<DataUsageEntry> {
            val receivedPlain = receivedUnmetered.getAndSet(0)
            val receivedMeteredBytes = receivedMetered.getAndSet(0)
            val sentPlain = sentUnmetered.getAndSet(0)
            val sentMeteredBytes = sentMetered.getAndSet(0)
            if (receivedPlain == 0L && receivedMeteredBytes == 0L &&
                sentPlain == 0L && sentMeteredBytes == 0L
            ) {
                return emptyList()
            }
            return listOfNotNull(
                entry(day, metered = false, receivedPlain, sentPlain),
                entry(day, metered = true, receivedMeteredBytes, sentMeteredBytes),
            )
        }

        private fun entry(day: Long, metered: Boolean, received: Long, sent: Long) =
            if (received > 0L || sent > 0L) {
                DataUsageEntry(day, hostId, hostName, metered, received, sent)
            } else {
                null
            }
    }

    private val live = ConcurrentHashMap.newKeySet<ConnectionCounters>()
    private val lock = Mutex()

    init {
        scope.launch {
            while (isActive) {
                delay(flushIntervalMs)
                flush()
            }
        }
    }

    /** Wraps [delegate] so every frame's payload lands in this host's counters. */
    fun connection(
        delegate: ConnectionInterface,
        hostId: String,
        hostName: String,
    ): ConnectionInterface {
        val counters = ConnectionCounters(hostId, hostName) { meteredNetwork.isMetered }
        live.add(counters)
        return CountingConnection(
            delegate = delegate,
            onSent = counters::addSent,
            onReceived = counters::addReceived,
            onClosed = {
                counters.closed = true
                flushSoon()
            },
        )
    }

    /** Persists the drained counters; safe to call from any coroutine and idempotent when empty. */
    suspend fun flush() {
        lock.withLock {
            if (live.isEmpty()) return
            val day = LocalDate.now().toEpochDay()
            val drained = mutableListOf<Pair<ConnectionCounters, DataUsageEntry>>()
            val finished = mutableListOf<ConnectionCounters>()
            for (counters in live) {
                val entries = counters.drain(day)
                entries.forEach { drained += counters to it }
                // Retire a closed connection whose counters are drained, so reconnects do not
                // accumulate dead counters. Bytes buffered under it were drained above.
                if (counters.closed && entries.isEmpty() && counters.isDrained()) {
                    finished += counters
                }
            }
            live.removeAll(finished.toSet())
            if (drained.isEmpty()) return
            try {
                repository.add(drained.map { it.second })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep the bytes for the next tick rather than losing them to a transient write.
                drained.forEach { (counters, entry) -> counters.add(entry) }
            }
        }
    }

    /** Drops both buffered and stored usage after the confirmation dialog. */
    suspend fun clearUsage() {
        lock.withLock {
            live.forEach { it.clear() }
            repository.clear()
        }
    }

    private fun flushSoon() {
        scope.launch { flush() }
    }

    private companion object {
        const val FLUSH_INTERVAL_MS = 2_000L
    }
}
