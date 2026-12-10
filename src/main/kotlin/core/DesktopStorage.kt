package core

import data.AppSettings
import data.Profile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.prefs.Preferences

/**
 * Pure Kotlin JVM persistence layer replacing Android Context.filesDir & DataStore.
 * Stores `profiles.json` and `settings.json` under `%APPDATA%/NovanexVPN/` and
 * lightweight UI preferences in `java.util.prefs.Preferences`.
 */
class DesktopProfileRepository {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    private val profilesFile: File
        get() = File(SingBoxManager.getAppDataDir(), "profiles.json")

    suspend fun loadProfiles(): List<Profile> = withContext(Dispatchers.IO) {
        try {
            if (profilesFile.exists()) {
                json.decodeFromString<List<Profile>>(profilesFile.readText(Charsets.UTF_8))
            } else {
                emptyList()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun saveProfiles(profiles: List<Profile>) = withContext(Dispatchers.IO) {
        profilesFile.writeText(json.encodeToString(profiles), Charsets.UTF_8)
    }

    suspend fun addProfile(profile: Profile) {
        val profiles = loadProfiles().toMutableList()
        profiles.add(profile)
        saveProfiles(profiles)
    }

    suspend fun deleteProfile(id: String) {
        saveProfiles(loadProfiles().filter { it.id != id })
    }

    suspend fun deleteProfilesByIds(ids: List<String>) {
        saveProfiles(loadProfiles().filter { it.id !in ids })
    }

    suspend fun deleteProfilesBySource(sourceDomain: String) {
        saveProfiles(loadProfiles().filter { it.sourceDomain != sourceDomain })
    }

    suspend fun updateProfileUsage(id: String, up: Long, down: Long) {
        val updated = loadProfiles().map {
            if (it.id == id) {
                it.copy(
                    totalUp = (it.totalUp ?: 0L) + up,
                    totalDown = (it.totalDown ?: 0L) + down
                )
            } else {
                it
            }
        }
        saveProfiles(updated)
    }
}

class DesktopSettingsRepository {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }
    private val prefs: Preferences = Preferences.userRoot().node("com/novanex/vpnpro")

    private val settingsFile: File
        get() = File(SingBoxManager.getAppDataDir(), "settings.json")

    private val _themeFlow = MutableStateFlow(prefs.get(KEY_THEME, "dark"))
    val themeFlow: Flow<String> = _themeFlow.asStateFlow()

    suspend fun loadSettings(): AppSettings = withContext(Dispatchers.IO) {
        try {
            if (settingsFile.exists()) {
                json.decodeFromString<AppSettings>(settingsFile.readText(Charsets.UTF_8))
            } else {
                AppSettings()
            }
        } catch (_: Exception) {
            AppSettings()
        }
    }

    suspend fun saveSettings(settings: AppSettings) = withContext(Dispatchers.IO) {
        settingsFile.writeText(json.encodeToString(settings), Charsets.UTF_8)
    }

    fun getTheme(): String = prefs.get(KEY_THEME, "dark")

    fun setTheme(theme: String) {
        prefs.put(KEY_THEME, theme)
        prefs.flush()
        _themeFlow.value = theme
    }

    companion object {
        private const val KEY_THEME = "theme"
    }
}
