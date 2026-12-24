package app.pinnace.android.media

import app.pinnace.core.ffi.ReceiverReport

/** The average bitrate of one receiver-report interval, never dividing by zero. */
internal fun reportedBitsPerSecond(bytes: Long, milliseconds: Long): Long =
    bytes * 8 * 1_000 / milliseconds.coerceAtLeast(1)

/**
 * Accumulates what the host needs to know about how its video arrived, four times a second
 * (protocol v1, section 7). Arrival delay is measured against `sentAt` after subtracting the first
 * frame's offset, because the two clocks need not agree.
 */
internal class ReceiverStats {

    private val lock = Any()
    private var intervalStartUs = 0L
    private var intervalBytes = 0L
    private var intervalMinDelayUs = Long.MAX_VALUE
    private var largestBytes = 0
    private var largestTookUs = 0L
    private var baseDelayUs = Long.MIN_VALUE

    // Recent samples as two parallel ring buffers, so a frame at 120 fps allocates nothing.
    // Sized for the 2 s window at the highest frame rate the protocol allows.
    private val recentAtUs = LongArray(RECENT_CAPACITY)
    private val recentDelayUs = LongArray(RECENT_CAPACITY)
    private var recentStart = 0
    private var recentSize = 0

    fun reset(nowUs: Long) = synchronized(lock) {
        intervalStartUs = nowUs
        intervalBytes = 0
        intervalMinDelayUs = Long.MAX_VALUE
        largestBytes = 0
        largestTookUs = 0
        baseDelayUs = Long.MIN_VALUE
        recentStart = 0
        recentSize = 0
    }

    fun onFrame(bytes: Int, tookUs: UInt, sentAt: ULong, arrivalUs: Long) = synchronized(lock) {
        intervalBytes += bytes
        if (bytes > largestBytes) {
            largestBytes = bytes
            largestTookUs = tookUs.toLong()
        }
        val sent = sentAt.toLong()
        if (baseDelayUs == Long.MIN_VALUE) baseDelayUs = arrivalUs - sent
        val delayUs = arrivalUs - sent - baseDelayUs
        intervalMinDelayUs = minOf(intervalMinDelayUs, delayUs)
        if (recentSize == RECENT_CAPACITY) {
            // The window is full (more frames than the protocol allows); drop the oldest sample
            // so the newest ones, which the queue-delay estimate reads, stay accurate.
            recentStart = (recentStart + 1) % RECENT_CAPACITY
            recentSize--
        }
        val tail = (recentStart + recentSize) % RECENT_CAPACITY
        recentAtUs[tail] = arrivalUs
        recentDelayUs[tail] = delayUs
        recentSize++
        val cutoff = arrivalUs - RECENT_WINDOW_US
        while (recentSize > 0 && recentAtUs[recentStart] < cutoff) {
            recentStart = (recentStart + 1) % RECENT_CAPACITY
            recentSize--
        }
    }

    fun report(nowUs: Long): ReceiverReport = synchronized(lock) {
        val milliseconds = ((nowUs - intervalStartUs).coerceAtLeast(1_000) / 1_000)
        val recentMin = if (recentSize > 0) {
            var min = Long.MAX_VALUE
            for (i in 0 until recentSize) {
                min = minOf(min, recentDelayUs[(recentStart + i) % RECENT_CAPACITY])
            }
            min
        } else {
            intervalMinDelayUs
        }
        val queueDelayMs = if (intervalMinDelayUs == Long.MAX_VALUE) {
            0
        } else {
            (intervalMinDelayUs - recentMin).coerceAtLeast(0) / 1_000
        }
        val capacity = if (largestTookUs > 0 && largestBytes > 0) {
            largestBytes.toLong() * 8 * 1_000_000 / largestTookUs
        } else {
            null
        }
        val report = ReceiverReport(
            bytes = intervalBytes.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
            milliseconds = milliseconds.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
            queueDelay = queueDelayMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
            capacity = capacity?.coerceIn(0L, Int.MAX_VALUE.toLong())?.toInt(),
        )
        intervalBytes = 0
        intervalStartUs = nowUs
        intervalMinDelayUs = Long.MAX_VALUE
        largestBytes = 0
        largestTookUs = 0
        report
    }

    private companion object {
        const val RECENT_WINDOW_US = 2_000_000L

        // 2 s at 240 fps leaves generous headroom over any frame rate the host sends.
        const val RECENT_CAPACITY = 512
    }
}
