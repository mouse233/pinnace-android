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

    private class Sample(val atUs: Long, val delayUs: Long)

    private val lock = Any()
    private var intervalStartUs = 0L
    private var intervalBytes = 0L
    private var intervalMinDelayUs = Long.MAX_VALUE
    private var largestBytes = 0
    private var largestTookUs = 0L
    private var baseDelayUs = Long.MIN_VALUE
    private val recent = ArrayDeque<Sample>()

    fun reset(nowUs: Long) = synchronized(lock) {
        intervalStartUs = nowUs
        intervalBytes = 0
        intervalMinDelayUs = Long.MAX_VALUE
        largestBytes = 0
        largestTookUs = 0
        baseDelayUs = Long.MIN_VALUE
        recent.clear()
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
        recent.addLast(Sample(arrivalUs, delayUs))
        val cutoff = arrivalUs - RECENT_WINDOW_US
        while (recent.isNotEmpty() && recent.first().atUs < cutoff) recent.removeFirst()
    }

    fun report(nowUs: Long): ReceiverReport = synchronized(lock) {
        val milliseconds = ((nowUs - intervalStartUs).coerceAtLeast(1_000) / 1_000)
        val recentMin = recent.minOfOrNull { it.delayUs } ?: intervalMinDelayUs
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
            bytes = intervalBytes,
            milliseconds = milliseconds,
            queueDelay = queueDelayMs,
            capacity = capacity,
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
    }
}
