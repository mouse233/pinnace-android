package app.pinnace.android.data

import java.util.UUID

/** A Tailnet peer whose Pinnace device key was read during a transport handshake. */
internal data class DiscoveredTailnetHost(val name: String, val ip: String, val key: String) {
    fun savedProfile(profiles: List<HostProfile>): HostProfile? =
        profiles.firstOrNull { it.hostKey == key }
            ?: profiles.firstOrNull {
                it.hostKey == null && (it.tailnetDiscoveredKey ?: it.cloudflareTargetKey) == key
            }
            ?: profiles.firstOrNull {
                it.hostKey == null && it.tailnetDiscoveredKey == null && it.cloudflareTargetKey == null &&
                    (it.tailnetIp == ip || HostAddress(ip) in it.addresses)
            }

    fun profileFor(profiles: List<HostProfile>): HostProfile {
        val existing = savedProfile(profiles)
        if (existing != null) {
            return existing.copy(
                tailnetIp = ip,
                tailnetDiscoveredKey = key.takeUnless { existing.isPaired },
            )
        }
        return HostProfile(
            id = UUID.randomUUID().toString(),
            name = name.ifBlank { ip },
            tailnetIp = ip,
            tailnetDiscoveredKey = key,
        )
    }
}
