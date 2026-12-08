package app.pinnace.android

import android.app.Application
import app.pinnace.android.diagnostics.CoreLog

class PinnaceApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        // Bridge the core's ICE/TURN/transport records before any connection can make one.
        CoreLog.install()
    }
}
