package app.pinnace.android.connection

import app.pinnace.android.data.DEFAULT_HOST_PORT
import app.pinnace.android.data.HostAddress
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Strict parsing for the MVP's IP-only direct connections. DNS names are deliberately rejected:
 * the UI promises an IP literal, and resolving a name here would silently turn a typo into a
 * lookup. IPv6 zone identifiers are deferred (the whitepaper allows them only once platform and
 * upstream behaviour are verified).
 */
object Addresses {

    sealed interface Validation {
        data class Valid(val address: HostAddress) : Validation
        data class Invalid(val reason: String) : Validation
    }

    fun validate(host: String, port: String): Validation {
        val canonical = canonicalIp(host)
            ?: return Validation.Invalid("Enter an IPv4 or IPv6 address")
        val parsedPort = if (port.isBlank()) DEFAULT_HOST_PORT else parsePort(port)
            ?: return Validation.Invalid("Port must be 1–65535")
        return Validation.Valid(HostAddress(canonical, parsedPort))
    }

    /** The canonical literal, or null for anything that is not a bare IP address. */
    fun canonicalIp(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        if (text.contains(':')) return canonicalIpv6(text)
        return canonicalIpv4(text)
    }

    fun parsePort(raw: String): Int? {
        val text = raw.trim()
        if (text.isEmpty() || text.length > 5 || !text.all(Char::isDigit)) return null
        val value = text.toIntOrNull() ?: return null
        return value.takeIf { it in 1..65535 }
    }

    fun display(address: HostAddress): String =
        if (address.host.contains(':')) "[${address.host}]:${address.port}" else "${address.host}:${address.port}"

    private fun canonicalIpv4(text: String): String? {
        val parts = text.split('.')
        if (parts.size != 4) return null
        val numbers = parts.map { part ->
            if (part.isEmpty() || part.length > 3) return null
            if (!part.all(Char::isDigit)) return null
            if (part.length > 1 && part[0] == '0') return null // ambiguous octal forms
            part.toIntOrNull()?.takeIf { it in 0..255 } ?: return null
        }
        return numbers.joinToString(".")
    }

    private fun canonicalIpv6(text: String): String? {
        // A colon implies a literal; reject a scope id until it is a confirmed feature.
        if (text.contains('%')) return null
        if (!text.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' || it == ':' || it == '.' }) return null
        return try {
            val address = InetAddress.getByName(text)
            if (address is Inet6Address) formatIpv6(address.address) else null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * RFC 5952 text: lowercase, no leading zeros, the longest run of two or more zero groups replaced by
     * `::` (the first such run on a tie). `Inet6Address.hostAddress` does not compress on the JVM, and
     * Android has varied across releases, so the format is ours.
     */
    private fun formatIpv6(bytes: ByteArray): String? {
        if (bytes.size != 16) return null
        val groups = IntArray(8) { index ->
            ((bytes[index * 2].toInt() and 0xFF) shl 8) or (bytes[index * 2 + 1].toInt() and 0xFF)
        }
        var bestStart = -1
        var bestLength = 1
        var index = 0
        while (index < groups.size) {
            if (groups[index] != 0) {
                index++
                continue
            }
            var end = index
            while (end < groups.size && groups[end] == 0) end++
            val length = end - index
            if (length > bestLength) {
                bestLength = length
                bestStart = index
            }
            index = end
        }
        fun hex(group: Int) = group.toString(16)
        if (bestStart < 0) return groups.joinToString(":") { hex(it) }
        val head = groups.take(bestStart).joinToString(":") { hex(it) }
        val tail = groups.drop(bestStart + bestLength).joinToString(":") { hex(it) }
        val zerosEnd = bestStart + bestLength
        return when {
            bestStart == 0 && zerosEnd == groups.size -> "::"
            bestStart == 0 -> "::$tail"
            zerosEnd == groups.size -> "$head::"
            else -> "$head::$tail"
        }
    }
}
