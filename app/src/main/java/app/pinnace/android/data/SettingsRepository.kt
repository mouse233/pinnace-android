package app.pinnace.android.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {

    private val themeKey = stringPreferencesKey("theme_mode")
    private val desktopSizeKey = stringPreferencesKey("desktop_size")
    private val remoteSkinKey = stringPreferencesKey("remote_skin")

    val settings: Flow<AppSettings> =
        context.settingsDataStore.data.map { preferences ->
            val mode = preferences[themeKey]
                ?.let { stored -> ThemeMode.entries.firstOrNull { it.name == stored } }
                ?: ThemeMode.System
            val desktopSize = preferences[desktopSizeKey]
                ?.let { stored -> DesktopSizeMode.entries.firstOrNull { it.name == stored } }
                ?: DesktopSizeMode.Native
            val remoteSkin = preferences[remoteSkinKey]
                ?.let { stored ->
                    RemoteSkin.entries.firstOrNull { it.name == stored }
                        // The first release called this option AlwaysBlack; keep that choice.
                        ?: if (stored == "AlwaysBlack") RemoteSkin.Oled else null
                }
                ?: RemoteSkin.MatchAppearance
            AppSettings(themeMode = mode, desktopSize = desktopSize, remoteSkin = remoteSkin)
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { preferences -> preferences[themeKey] = mode.name }
    }

    suspend fun setDesktopSize(size: DesktopSizeMode) {
        context.settingsDataStore.edit { preferences -> preferences[desktopSizeKey] = size.name }
    }

    suspend fun setRemoteSkin(skin: RemoteSkin) {
        context.settingsDataStore.edit { preferences -> preferences[remoteSkinKey] = skin.name }
    }
}
