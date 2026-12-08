package org.schabi.newpipe.ui.data

import android.content.Context
import androidx.preference.PreferenceManager

enum class ThemeMode(val key: String, val label: String) {
    SYSTEM("system", "Sistema"),
    LIGHT("light", "Claro"),
    DARK("dark", "Oscuro");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

object AppPreferences {
    private const val KEY_THEME_MODE = "m3_theme_mode"
    private const val KEY_DYNAMIC_COLOR = "m3_dynamic_color"
    private const val KEY_PREFERRED_QUALITY = "m3_preferred_quality"

    fun getThemeMode(context: Context): ThemeMode {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        return ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.key))
    }

    fun setThemeMode(context: Context, mode: ThemeMode) {
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit()
            .putString(KEY_THEME_MODE, mode.key)
            .apply()
    }

    fun isDynamicColorEnabled(context: Context): Boolean {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        return prefs.getBoolean(KEY_DYNAMIC_COLOR, true)
    }

    fun setDynamicColorEnabled(context: Context, enabled: Boolean) {
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit()
            .putBoolean(KEY_DYNAMIC_COLOR, enabled)
            .apply()
    }

    fun getPreferredQuality(context: Context): String {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        return prefs.getString(KEY_PREFERRED_QUALITY, "720p") ?: "720p"
    }

    fun setPreferredQuality(context: Context, quality: String) {
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit()
            .putString(KEY_PREFERRED_QUALITY, quality)
            .apply()
    }
}
