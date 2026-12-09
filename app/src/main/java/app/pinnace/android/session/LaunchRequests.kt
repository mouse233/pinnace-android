package app.pinnace.android.session

import app.pinnace.core.ffi.ControlRequest

/**
 * The protocol replies without a request ID. Keep one command on the wire and let the newest
 * selection replace any command still waiting to be sent.
 */
internal class LaunchRequests {
    data class Command(val id: Long, val request: ControlRequest)

    private var inFlight: Command? = null
    private var queued: Command? = null

    val activeId: Long? get() = inFlight?.id

    fun queue(command: Command) {
        queued = command
    }

    fun takeNext(): Command? {
        if (inFlight != null) return null
        val command = queued ?: return null
        queued = null
        inFlight = command
        return command
    }

    fun finish(): Command? = inFlight.also { inFlight = null }

    fun failSend(command: Command): Boolean {
        if (inFlight !== command) return false
        inFlight = null
        return true
    }

    fun cancelQueued() {
        queued = null
    }

    fun reset() {
        inFlight = null
        queued = null
    }
}
