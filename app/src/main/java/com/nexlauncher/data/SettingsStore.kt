package com.nexlauncher.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Persisted launcher configuration. */
class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("nex_settings", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<LauncherSettings> = _settings

    private fun load(): LauncherSettings {
        val raw = prefs.getString(KEY, null) ?: return LauncherSettings()
        return try {
            json.decodeFromString<LauncherSettings>(raw)
        } catch (t: Throwable) {
            LauncherSettings()
        }
    }

    fun current(): LauncherSettings = _settings.value

    fun update(transform: (LauncherSettings) -> LauncherSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs.edit().putString(KEY, json.encodeToString(next)).apply()
    }

    fun set(next: LauncherSettings) = update { next }

    /** Infer a sensible Java requirement for a Minecraft version. */
    fun javaRequirement(mcVersion: String): Int {
        val parsed = mcVersion.split('.', '-').take(2).mapNotNull { it.toIntOrNull() }
        val major = parsed.getOrNull(0) ?: 1
        val minor = parsed.getOrNull(1) ?: 20
        // New Mojang version calendar: 25.x/26.x style versions require Java 21.
        if (major >= 25) return 21
        return when {
            minor >= 20 -> 21
            minor >= 18 -> 17
            else -> 8
        }
    }

    companion object {
        private const val KEY = "settings_json"
    }
}
