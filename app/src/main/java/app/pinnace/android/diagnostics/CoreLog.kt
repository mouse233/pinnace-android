package app.pinnace.android.diagnostics

import app.pinnace.core.ffi.LogSink
import app.pinnace.core.ffi.setLogSink
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The Rust core's transport records, kept in memory for the Diagnostics section.
 *
 * `setLogSink` takes the sink once per process, so [install] is called from the Application and
 * the sink is held strongly here. ICE/TURN records can carry credentials in their text, so every
 * line is redacted before it is kept; nothing is written to disk.
 */
object CoreLog {

    data class Entry(
        val level: String,
        val target: String,
        val message: String,
        val atMillis: Long,
    )

    private const val MAX_ENTRIES = 200
    private const val MAX_MESSAGE = 500

    private val entries = ArrayDeque<Entry>()
    private val installed = AtomicBoolean(false)

    /** Keeps the foreign object alive for as long as the process is. */
    @Volatile
    private var sink: LogSink? = null

    fun install() {
        if (!installed.compareAndSet(false, true)) return
        val created = object : LogSink {
            override fun record(level: String, target: String, message: String) {
                add(level, target, message)
            }
        }
        sink = created
        try {
            setLogSink(created)
        } catch (_: Throwable) {
            // A core without the log bridge must not stop the app from starting.
            sink = null
            installed.set(false)
        }
    }

    fun add(level: String, target: String, message: String) {
        if (isRuntimeHeartbeat(level, target, message)) return
        val entry = Entry(
            level = level,
            target = target,
            message = sanitize(message),
            atMillis = System.currentTimeMillis(),
        )
        synchronized(entries) {
            if (entries.size >= MAX_ENTRIES) entries.removeFirst()
            entries.addLast(entry)
        }
    }

    /**
     * `pinnace_ffi::watch_runtime` emits an `INFO` task-count heartbeat every 10 s; drop it so
     * long sessions do not evict earlier connection/ICE records, while keeping `WARN` stalls.
     */
    private fun isRuntimeHeartbeat(level: String, target: String, message: String): Boolean =
        level.equals("INFO", ignoreCase = true) &&
            target.startsWith("pinnace_ffi") &&
            message.startsWith("the core:")

    fun snapshot(): List<Entry> = synchronized(entries) { entries.toList() }

    fun clear() {
        synchronized(entries) { entries.clear() }
    }

    /** Redacts the values of keys that would carry a secret in a transport log line. */
    internal fun sanitize(message: String): String {
        val shortened = if (message.length > MAX_MESSAGE) {
            message.take(MAX_MESSAGE) + "…"
        } else {
            message
        }
        // Most transport lines carry no secret; skip the regex unless a key looks present.
        if (!SECRET_HINT.containsMatchIn(shortened)) return shortened
        return SECRET.replace(shortened) { match ->
            "${match.groupValues[1]}${match.groupValues[2]}***"
        }
    }

    private val SECRET = Regex(
        """(?i)\b(password|passwd|pwd|credential|credentials|token|secret|authorization|username)(\s*[=:]\s*)\S+""",
    )

    // Cheap superset of SECRET's keys: a match here only means the full pass should run.
    private val SECRET_HINT = Regex(
        """(?i)\b(password|passwd|pwd|credential|credentials|token|secret|authorization|username)\b""",
    )
}
