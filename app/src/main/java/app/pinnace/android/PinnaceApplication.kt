package app.pinnace.android

import android.app.Application

class PinnaceApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
