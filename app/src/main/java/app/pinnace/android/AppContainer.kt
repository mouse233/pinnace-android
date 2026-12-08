package app.pinnace.android

import android.content.Context
import app.pinnace.android.data.CredentialStore
import app.pinnace.android.data.HostRepository
import app.pinnace.android.data.IdentityStorage
import app.pinnace.android.connection.HostProbe
import app.pinnace.android.connection.NearbyDiscovery
import app.pinnace.android.data.PreviewCache
import app.pinnace.android.data.SettingsRepository
import app.pinnace.android.session.HostConnector

/** Process-wide dependencies; there is no DI framework for an app of this size. */
class AppContainer(context: Context) {
    val hosts = HostRepository(context)
    val settings = SettingsRepository(context)
    val identity = IdentityStorage(context)
    val previews = PreviewCache()
    val credentials = CredentialStore(context)
    val connector = HostConnector(identityStorage = identity, hosts = hosts)
    val probe = HostProbe(identityStorage = identity)
    val nearby = NearbyDiscovery(context)
}
