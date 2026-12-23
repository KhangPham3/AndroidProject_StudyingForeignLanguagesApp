package com.dnc.ailang.data.local

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode(val labelVi: String) {
    SYSTEM("Hệ thống"),
    LIGHT("Sáng"),
    DARK("Tối"),
}

enum class AccentPreset(
    val labelVi: String,
    val shortLabel: String,
    val lightPrimary: Long,
    val lightDeep: Long,
    val lightSecondary: Long,
    val darkPrimary: Long,
    val darkDeep: Long,
    val darkSecondary: Long,
) {
    COBALT(
        labelVi = "Xanh Biển",
        shortLabel = "Biển",
        lightPrimary = 0xFF1E4E8C,
        lightDeep = 0xFF143663,
        lightSecondary = 0xFF3A6EA5,
        darkPrimary = 0xFF6CA4E8,
        darkDeep = 0xFF477EC2,
        darkSecondary = 0xFF8AB8EE,
    ),
    INDIGO(
        labelVi = "Đất Nung",
        shortLabel = "Đất nung",
        lightPrimary = 0xFFC25236,
        lightDeep = 0xFF943A23,
        lightSecondary = 0xFFD97254,
        darkPrimary = 0xFFE8836B,
        darkDeep = 0xFFC56149,
        darkSecondary = 0xFFF2A490,
    ),
    EMERALD(
        labelVi = "Rừng Thông",
        shortLabel = "Thông",
        lightPrimary = 0xFF226B52,
        lightDeep = 0xFF164D3A,
        lightSecondary = 0xFF3D8A6E,
        darkPrimary = 0xFF5AC29C,
        darkDeep = 0xFF399E7A,
        darkSecondary = 0xFF82D6B6,
    ),
    VIOLET(
        labelVi = "Mận Chín",
        shortLabel = "Mận",
        lightPrimary = 0xFF6D3B7E,
        lightDeep = 0xFF4D265B,
        lightSecondary = 0xFF8E5AA0,
        darkPrimary = 0xFFBA8CD0,
        darkDeep = 0xFF9968B0,
        darkSecondary = 0xFFD0AEE2,
    ),
}

data class UiPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accentPreset: AccentPreset = AccentPreset.COBALT,
    val soundEffectsEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val ttsSpeechRate: Float = 1.0f,
)

class UiPreferencesStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _preferences = MutableStateFlow(loadPreferences())
    val preferences: StateFlow<UiPreferences> = _preferences.asStateFlow()

    private fun loadPreferences(): UiPreferences {
        val themeRaw = prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name)
        val themeMode = runCatching { ThemeMode.valueOf(themeRaw ?: ThemeMode.SYSTEM.name) }
            .getOrDefault(ThemeMode.SYSTEM)

        val accentRaw = prefs.getString(KEY_ACCENT_PRESET, AccentPreset.COBALT.name)
        val accentPreset = runCatching { AccentPreset.valueOf(accentRaw ?: AccentPreset.COBALT.name) }
            .getOrDefault(AccentPreset.COBALT)

        val soundEnabled = prefs.getBoolean(KEY_SOUND_ENABLED, true)
        val hapticsEnabled = prefs.getBoolean(KEY_HAPTICS_ENABLED, true)
        val speechRate = prefs.getFloat(KEY_TTS_RATE, 1.0f).coerceIn(0.65f, 1.4f)

        return UiPreferences(
            themeMode = themeMode,
            accentPreset = accentPreset,
            soundEffectsEnabled = soundEnabled,
            hapticsEnabled = hapticsEnabled,
            ttsSpeechRate = speechRate,
        )
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _preferences.value = _preferences.value.copy(themeMode = mode)
    }

    fun toggleDarkLight(currentlyDark: Boolean) {
        setThemeMode(if (currentlyDark) ThemeMode.LIGHT else ThemeMode.DARK)
    }

    fun setAccentPreset(preset: AccentPreset) {
        prefs.edit().putString(KEY_ACCENT_PRESET, preset.name).apply()
        _preferences.value = _preferences.value.copy(accentPreset = preset)
    }

    fun setSoundEffectsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SOUND_ENABLED, enabled).apply()
        _preferences.value = _preferences.value.copy(soundEffectsEnabled = enabled)
    }

    fun setHapticsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HAPTICS_ENABLED, enabled).apply()
        _preferences.value = _preferences.value.copy(hapticsEnabled = enabled)
    }

    fun setTtsSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.65f, 1.4f)
        prefs.edit().putFloat(KEY_TTS_RATE, clamped).apply()
        _preferences.value = _preferences.value.copy(ttsSpeechRate = clamped)
    }

    private companion object {
        const val PREFS_NAME = "ailang_ui_prefs"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_ACCENT_PRESET = "accent_preset"
        const val KEY_SOUND_ENABLED = "sound_effects_enabled"
        const val KEY_HAPTICS_ENABLED = "haptics_enabled"
        const val KEY_TTS_RATE = "tts_speech_rate"
    }
}
