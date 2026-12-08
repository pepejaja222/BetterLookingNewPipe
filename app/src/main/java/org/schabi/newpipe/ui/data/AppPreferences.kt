package org.schabi.newpipe.ui.data

import android.content.Context
import android.content.SharedPreferences
import org.schabi.newpipe.ui.theme.AppColorPalette
import org.schabi.newpipe.ui.theme.ThemeMode

enum class FeedRefreshInterval(val label: String, val intervalMillis: Long) {
    NEVER("Manual", 0L),
    MIN_15("Cada 15 min", 900_000L),
    MIN_30("Cada 30 min", 1_800_000L),
    HOUR_1("Cada hora", 3_600_000L)
}

data class YouTubeAccountProfile(
    val name: String,
    val handle: String,
    val avatarUrl: String,
    val cookies: String
)

object AppPreferences {

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences("${context.packageName}_preferences", Context.MODE_PRIVATE)

    // --- Tema y colores ---
    fun getThemeMode(context: Context): ThemeMode {
        val raw = prefs(context).getString("m3_theme_mode", ThemeMode.SYSTEM.name)
        return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
    }

    fun setThemeMode(context: Context, mode: ThemeMode) {
        prefs(context).edit().putString("m3_theme_mode", mode.name).apply()
    }

    fun isDynamicColorEnabled(context: Context): Boolean =
        prefs(context).getBoolean("m3_dynamic_color", false)

    fun setDynamicColorEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("m3_dynamic_color", enabled).apply()
    }

    fun getColorPalette(context: Context): AppColorPalette {
        val id = prefs(context).getString("m3_color_palette", AppColorPalette.CRIMSON.id)
        return AppColorPalette.entries.firstOrNull { it.id == id } ?: AppColorPalette.CRIMSON
    }

    fun setColorPalette(context: Context, palette: AppColorPalette) {
        prefs(context).edit().putString("m3_color_palette", palette.id).apply()
    }

    // --- Cuenta Local vs YouTube ---
    fun isYouTubeAccountLoggedIn(context: Context): Boolean =
        prefs(context).getBoolean("yt_account_logged_in", false)

    fun getYouTubeAccount(context: Context): YouTubeAccountProfile? {
        val p = prefs(context)
        if (!p.getBoolean("yt_account_logged_in", false)) return null
        return YouTubeAccountProfile(
            name = p.getString("yt_account_name", "Cuenta de YouTube") ?: "Cuenta de YouTube",
            handle = p.getString("yt_account_handle", "") ?: "",
            avatarUrl = p.getString("yt_account_avatar", "") ?: "",
            cookies = p.getString("yt_account_cookies", "") ?: ""
        )
    }

    fun saveYouTubeAccount(context: Context, profile: YouTubeAccountProfile) {
        prefs(context).edit()
            .putBoolean("yt_account_logged_in", true)
            .putString("yt_account_name", profile.name)
            .putString("yt_account_handle", profile.handle)
            .putString("yt_account_avatar", profile.avatarUrl)
            .putString("yt_account_cookies", profile.cookies)
            .apply()
    }

    fun clearYouTubeAccount(context: Context) {
        prefs(context).edit()
            .putBoolean("yt_account_logged_in", false)
            .remove("yt_account_name")
            .remove("yt_account_handle")
            .remove("yt_account_avatar")
            .remove("yt_account_cookies")
            .apply()
    }

    fun isSyncAccountCookiesEnabled(context: Context): Boolean =
        prefs(context).getBoolean("yt_account_sync_cookies", true)

    fun setSyncAccountCookiesEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("yt_account_sync_cookies", enabled).apply()
    }

    // --- Video y Audio (NewPipe original) ---
    fun getPreferredQuality(context: Context): String =
        prefs(context).getString("default_resolution_key", "1080p") ?: "1080p"

    fun setPreferredQuality(context: Context, quality: String) {
        prefs(context).edit().putString("default_resolution_key", quality).apply()
    }

    fun getMobileQuality(context: Context): String =
        prefs(context).getString("default_mobile_resolution_key", "480p") ?: "480p"

    fun setMobileQuality(context: Context, quality: String) {
        prefs(context).edit().putString("default_mobile_resolution_key", quality).apply()
    }

    fun getVideoFormat(context: Context): String =
        prefs(context).getString("default_video_format_key", "MPEG_4") ?: "MPEG_4"

    fun setVideoFormat(context: Context, format: String) {
        prefs(context).edit().putString("default_video_format_key", format).apply()
    }

    fun getAudioFormat(context: Context): String =
        prefs(context).getString("default_audio_format_key", "M4A") ?: "M4A"

    fun setAudioFormat(context: Context, format: String) {
        prefs(context).edit().putString("default_audio_format_key", format).apply()
    }

    fun getDefaultPlaybackSpeed(context: Context): String =
        prefs(context).getString("playback_speed_key", "1.0x") ?: "1.0x"

    fun setDefaultPlaybackSpeed(context: Context, speed: String) {
        prefs(context).edit().putString("playback_speed_key", speed).apply()
    }

    fun getPlayerOrientation(context: Context): String =
        prefs(context).getString("screen_orientation_key", "Automática") ?: "Automática"

    fun setPlayerOrientation(context: Context, value: String) {
        prefs(context).edit().putString("screen_orientation_key", value).apply()
    }

    // --- Contenido y Región ---
    fun getContentCountry(context: Context): String =
        prefs(context).getString("content_country_key", "ES") ?: "ES"

    fun setContentCountry(context: Context, country: String) {
        prefs(context).edit().putString("content_country_key", country).apply()
    }

    fun getContentLanguage(context: Context): String =
        prefs(context).getString("content_language_key", "es") ?: "es"

    fun setContentLanguage(context: Context, lang: String) {
        prefs(context).edit().putString("content_language_key", lang).apply()
    }

    // --- Descargas ---
    fun getDownloadThreads(context: Context): Int =
        prefs(context).getInt("streams_download_threads_key", 3)

    fun setDownloadThreads(context: Context, threads: Int) {
        prefs(context).edit().putInt("streams_download_threads_key", threads).apply()
    }

    // --- Feed ---
    fun getFeedRefreshInterval(context: Context): FeedRefreshInterval {
        val raw = prefs(context).getString("feed_refresh_interval_key", FeedRefreshInterval.MIN_30.name)
        return FeedRefreshInterval.entries.firstOrNull { it.name == raw } ?: FeedRefreshInterval.MIN_30
    }

    fun setFeedRefreshInterval(context: Context, interval: FeedRefreshInterval) {
        prefs(context).edit().putString("feed_refresh_interval_key", interval.name).apply()
    }

    // --- Interruptores booleanos generales de NewPipe ---
    fun getBoolean(context: Context, key: String, default: Boolean): Boolean =
        prefs(context).getBoolean(key, default)

    fun setBoolean(context: Context, key: String, value: Boolean) {
        prefs(context).edit().putBoolean(key, value).apply()
    }
}
