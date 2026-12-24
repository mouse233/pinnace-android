package app.pinnace.android.session

import app.pinnace.core.ffi.Carrier
import app.pinnace.core.ffi.ConnectionInterface
import app.pinnace.core.ffi.Frame
import app.pinnace.core.ffi.PathKind
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Delegates a [ConnectionInterface] and reports payload bytes in both directions. Every control,
 * input, media, blob and report frame passes through this one seam, so the Data Usage totals cover
 * the whole session without touching the Rust transport or its hot path.
 */
internal class CountingConnection(
    private val delegate: ConnectionInterface,
    private val onSent: (Long) -> Unit,
    private val onReceived: (Long) -> Unit,
    private val onClosed: () -> Unit,
) : ConnectionInterface {

    private val closed = AtomicBoolean(false)

    override fun `admit`() = delegate.`admit`()

    override fun `carrier`(): Carrier = delegate.`carrier`()

    override fun `shutdown`() {
        if (closed.compareAndSet(false, true)) {
            try {
                delegate.`shutdown`()
            } finally {
                onClosed()
            }
        }
    }

    override fun `enterSession`() = delegate.`enterSession`()

    override fun `isSameTailnetUser`(): Boolean = delegate.`isSameTailnetUser`()

    override fun `pathKind`(): PathKind = delegate.`pathKind`()

    override fun `pathQueueMs`(): UInt? = delegate.`pathQueueMs`()

    override fun `peerIp`(): String = delegate.`peerIp`()

    override fun `peerKey`(): String = delegate.`peerKey`()

    override suspend fun `recv`(): Frame = delegate.`recv`().also { frame ->
        onReceived(frame.payload.size.toLong())
    }

    override fun `rttMs`(): UInt = delegate.`rttMs`()

    override suspend fun `send`(`frame`: Frame) {
        delegate.`send`(frame)
        onSent(frame.payload.size.toLong())
    }

    override fun `videoBacklog`(): ULong = delegate.`videoBacklog`()
}
