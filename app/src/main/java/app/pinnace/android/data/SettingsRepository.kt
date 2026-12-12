package app.pinnace.android.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {

    private val themeKey = stringPreferencesKey("theme_mode")
    private val remoteSkinKey = stringPreferencesKey("remote_skin")
    private val autoKeyboardKey = booleanPreferencesKey("auto_keyboard")

    val settings: Flow<AppSettings> =
        context.settingsDataStore.data.map { preferences ->
            val mode = preferences[themeKey]
                ?.let { stored -> ThemeMode.entries.firstOrNull { it.name == stored } }
                ?: ThemeMode.System
            val remoteSkin = preferences[remoteSkinKey]
                ?.let { stored ->
                    RemoteSkin.entries.firstOrNull { it.name == stored }
                        // The first release called this option AlwaysBlack; keep that choice.
                        ?: if (stored == "AlwaysBlack") RemoteSkin.Oled else null
                }
                ?: RemoteSkin.MatchAppearance
            val autoKeyboard = preferences[autoKeyboardKey] ?: false
            AppSettings(
                themeMode = mode,
                remoteSkin = remoteSkin,
                autoKeyboard = autoKeyboard,
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { preferences -> preferences[themeKey] = mode.name }
    }

    suspend fun setRemoteSkin(skin: RemoteSkin) {
        context.settingsDataStore.edit { preferences -> preferences[remoteSkinKey] = skin.name }
    }

    suspend fun setAutoKeyboard(enabled: Boolean) {
        context.settingsDataStore.edit { preferences -> preferences[autoKeyboardKey] = enabled }
    }
}
