package app.pinnace.android.ui.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Every destination in the app.
 *
 * Keys are serializable so Navigation 3 can restore the back stack after process death. The
 * [Remote] key only names the host; the live [app.pinnace.android.session.ConnectedHost] cannot be
 * serialized and is owned by [PinnaceNavigator] instead.
 */
@Serializable
enum class LegalDocumentKind {
    License,
    ThirdParty,
}

@Serializable
sealed interface Route : NavKey {
    @Serializable
    data object Devices : Route

    @Serializable
    data object Settings : Route

    @Serializable
    data class LegalDocument(val kind: LegalDocumentKind) : Route

    @Serializable
    data object Diagnostics : Route

    /** Traffic the app moved for remote sessions, grouped by day and host. */
    @Serializable
    data object DataUsage : Route

    @Serializable
    data object WireGuardTunnels : Route

    /** Tailscale sign-in, node status, and discovered peers. */
    @Serializable
    data object TailscaleSettings : Route

    /** Cloudflare sign-in and discovered D1 mailbox hosts. */
    @Serializable
    data object CloudflareSettings : Route

    @Serializable
    data class WireGuardEdit(val tunnelId: String? = null) : Route

    /** Choosing a host from local or Tailnet discovery or entering an address manually. */
    @Serializable
    data object AddDevice : Route

    /**
     * The host editor. [profileId] edits an existing profile; otherwise the draft fields prefill a
     * new one, which is how a discovered host arrives here with its name and address filled in.
     */
    @Serializable
    data class EditHost(
        val profileId: String? = null,
        val draftName: String? = null,
        val draftHost: String? = null,
        val draftPort: Int? = null,
    ) : Route

    @Serializable
    data class Connect(
        val profileId: String,
        val hostName: String = "",
    ) : Route

    @Serializable
    data class Remote(val profileId: String) : Route
}
