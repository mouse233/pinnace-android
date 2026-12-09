package app.pinnace.android.media

/**
 * Holds a contiguous run of pictures. After losing a reference picture, only a new keyframe
 * makes its successors safe to submit to the codec. The caller serializes access to this queue.
 */
internal class VideoFrameQueue<T>(
    private val maxAgeUs: Long,
    private val maxFrames: Int,
    private val onKeyframeNeeded: () -> Unit,
) {
    data class Entry<T>(
        val sequence: UInt,
        val keyframe: Boolean,
        val arrivalUs: Long,
        val value: T,
    )

    private val pending = ArrayDeque<Entry<T>>()
    private var nextSequence: UInt? = null

    val needsKeyframe: Boolean get() = nextSequence == null

    fun offer(entry: Entry<T>, nowUs: Long) {
        discardExpired(nowUs)
        if (pending.size >= maxFrames || nextSequence?.let { it != entry.sequence } == true) {
            clear()
        }
        if (isExpired(entry, nowUs) || (nextSequence == null && !entry.keyframe)) {
            clear()
            onKeyframeNeeded()
            return
        }
        pending.addLast(entry)
        nextSequence = entry.sequence + 1u
    }

    fun poll(nowUs: Long): Entry<T>? {
        if (discardExpired(nowUs)) onKeyframeNeeded()
        return pending.removeFirstOrNull()
    }

    fun clear() {
        pending.clear()
        nextSequence = null
    }

    private fun discardExpired(nowUs: Long): Boolean {
        val head = pending.firstOrNull() ?: return false
        if (!isExpired(head, nowUs)) return false
        pending.removeFirst()
        while (pending.isNotEmpty()) {
            val next = pending.first()
            if (next.keyframe && !isExpired(next, nowUs)) return false
            pending.removeFirst()
        }
        nextSequence = null
        return true
    }

    private fun isExpired(entry: Entry<T>, nowUs: Long): Boolean =
        nowUs - entry.arrivalUs >= maxAgeUs
}
