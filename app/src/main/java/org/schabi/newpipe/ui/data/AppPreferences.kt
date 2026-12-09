package org.schabi.newpipe.ui.data

import android.content.Context
import android.content.SharedPreferences
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.ui.theme.AppColorPalette
import org.schabi.newpipe.ui.theme.ThemeMode
import org.schabi.newpipe.util.InfoCache
import java.util.Locale

enum class FeedRefreshInterval(val label: String, val intervalMillis: Long) {
    NEVER("Manual", 0L),
    MIN_15("Cada 15 min", 900_000L),
    MIN_30("Cada 30 min", 1_800_000L),
    HOUR_1("Cada hora", 3_600_000L)
}

data class YouTubeAccountProfile(
    val name: String,
    val email: String,
    val avatarUrl: String,
    val cookies: String
)

object AppPreferences {

    private const val KEY_PERSONALIZED_FEED = "enable_personalized_feed_key"
    private const val KEY_IMAGE_CACHE_MB = "image_cache_size_mb_key"
    private const val KEY_VIDEO_CACHE_MB = "video_cache_size_mb_key"
    private const val KEY_FEED_GRID_COLUMNS = "feed_grid_columns_key"
    private const val KEY_PLAYER_GESTURES = "player_brightness_volume_gestures_key"
    private const val KEY_ACCOUNT_NAME = "yt_account_display_name_key"
    private const val KEY_ACCOUNT_HANDLE = "yt_account_handle_key"
    private const val KEY_ACCOUNT_AVATAR = "yt_account_avatar_url_key"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences("${context.packageName}_preferences", Context.MODE_PRIVATE)

    private fun safeString(context: Context, key: String, default: String): String {
        val raw = runCatching { prefs(context).all[key] }.getOrNull() ?: return default
        return when (raw) {
            is String -> raw
            is Float -> String.format(Locale.US, "%.2fx", raw).replace(".00x", ".0x")
            is Number -> raw.toString()
            else -> default
        }
    }

    private fun safeInt(context: Context, key: String, default: Int): Int {
        val raw = runCatching { prefs(context).all[key] }.getOrNull() ?: return default
        return when (raw) {
            is Int -> raw
            is Number -> raw.toInt()
            is String -> raw.toIntOrNull() ?: default
            else -> default
        }
    }

    private fun safeBoolean(context: Context, key: String, default: Boolean): Boolean {
        val raw = runCatching { prefs(context).all[key] }.getOrNull() ?: return default
        return when (raw) {
            is Boolean -> raw
            is String -> raw.toBooleanStrictOrNull() ?: default
            else -> default
        }
    }

    // --- Sincronización real con NewPipeExtractor ---
    fun syncExtractorLocalization(context: Context) {
        val lang = getContentLanguage(context).trim().lowercase(Locale.ROOT).ifBlank { "es" }
        val country = getContentCountry(context).trim().uppercase(Locale.ROOT).ifBlank { "ES" }

        // Sincroniza también las claves nativas de NewPipe para que el extractor no caiga en otra región
        prefs(context).edit()
            .putString("content_language", lang)
            .putString("content_country", country)
            .apply()

        runCatching {
            NewPipe.setupLocalization(
                Localization(lang, country),
                ContentCountry(country)
            )
        }
    }

    // --- Feed personalizado y cuadrícula ---
    fun isPersonalizedFeedEnabled(context: Context): Boolean =
        safeBoolean(context, KEY_PERSONALIZED_FEED, true)

    fun setPersonalizedFeedEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_PERSONALIZED_FEED, enabled).apply()
    }

    /** 1 = Grande (1 por fila), 2 = Mediano (2 por fila), 3 = Compacto (3 por fila) */
    fun getFeedGridColumns(context: Context): Int =
        safeInt(context, KEY_FEED_GRID_COLUMNS, 1).coerceIn(1, 3)

    fun setFeedGridColumns(context: Context, columns: Int) {
        prefs(context).edit().putInt(KEY_FEED_GRID_COLUMNS, columns.coerceIn(1, 3)).apply()
    }

    // --- Caché de imágenes y vídeo ---
    fun getImageCacheSizeMb(context: Context): Int =
        safeInt(context, KEY_IMAGE_CACHE_MB, 150).coerceAtLeast(0)

    fun setImageCacheSizeMb(context: Context, sizeMb: Int) {
        prefs(context).edit().putInt(KEY_IMAGE_CACHE_MB, sizeMb.coerceAtLeast(0)).apply()
    }

    fun getVideoCacheSizeMb(context: Context): Int =
        safeInt(context, KEY_VIDEO_CACHE_MB, 512).coerceAtLeast(0)

    fun setVideoCacheSizeMb(context: Context, sizeMb: Int) {
        prefs(context).edit().putInt(KEY_VIDEO_CACHE_MB, sizeMb.coerceAtLeast(0)).apply()
    }

    // --- Gestos del reproductor ---
    fun isPlayerGesturesEnabled(context: Context): Boolean =
        safeBoolean(context, KEY_PLAYER_GESTURES, true)

    fun setPlayerGesturesEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_PLAYER_GESTURES, enabled).apply()
    }

    // --- Tema y colores ---
    fun getThemeMode(context: Context): ThemeMode {
        val raw = safeString(context, "m3_theme_mode", ThemeMode.SYSTEM.name)
        return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
    }

    fun setThemeMode(context: Context, mode: ThemeMode) {
        prefs(context).edit().putString("m3_theme_mode", mode.name).apply()
    }

    fun isDynamicColorEnabled(context: Context): Boolean =
        safeBoolean(context, "m3_dynamic_color", false)

    fun setDynamicColorEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("m3_dynamic_color", enabled).apply()
    }

    fun getColorPalette(context: Context): AppColorPalette {
        val id = safeString(context, "m3_color_palette", AppColorPalette.CRIMSON.id)
        return AppColorPalette.entries.firstOrNull { it.id == id } ?: AppColorPalette.CRIMSON
    }

    fun setColorPalette(context: Context, palette: AppColorPalette) {
        prefs(context).edit().putString("m3_color_palette", palette.id).apply()
    }

    // --- Shorts ---
    fun areShortsEnabled(context: Context): Boolean =
        safeBoolean(context, "m3_shorts_enabled", true)

    fun setShortsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("m3_shorts_enabled", enabled).apply()
    }

    fun isShortsTabVisible(context: Context): Boolean =
        safeBoolean(context, "m3_shorts_tab_visible", true)

    fun setShortsTabVisible(context: Context, visible: Boolean) {
        prefs(context).edit().putBoolean("m3_shorts_tab_visible", visible).apply()
    }

    fun isShortsAutoAdvanceEnabled(context: Context): Boolean =
        safeBoolean(context, "m3_shorts_auto_advance", false)

    fun setShortsAutoAdvanceEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("m3_shorts_auto_advance", enabled).apply()
    }

    // --- Cuenta Local vs Google / YouTube ---
    fun isYouTubeAccountLoggedIn(context: Context): Boolean =
        safeBoolean(context, "yt_account_logged_in", false)

    fun getYouTubeAccount(context: Context): YouTubeAccountProfile? {
        if (!isYouTubeAccountLoggedIn(context)) return null
        val displayName = safeString(context, KEY_ACCOUNT_NAME, "")
            .ifBlank { safeString(context, "yt_account_name", "Cuenta de Google") }
        val handleOrEmail = safeString(context, "yt_account_email", "")
            .ifBlank { safeString(context, KEY_ACCOUNT_HANDLE, "") }
        val avatar = safeString(context, KEY_ACCOUNT_AVATAR, "")
            .ifBlank { safeString(context, "yt_account_avatar", "") }

        return YouTubeAccountProfile(
            name = displayName,
            email = handleOrEmail,
            avatarUrl = avatar,
            cookies = safeString(context, "yt_account_cookies", "")
        )
    }

    fun saveYouTubeAccount(context: Context, profile: YouTubeAccountProfile) {
        prefs(context).edit()
            .putBoolean("yt_account_logged_in", true)
            .putString("yt_account_name", profile.name)
            .putString("yt_account_email", profile.email)
            .putString("yt_account_avatar", profile.avatarUrl)
            .putString("yt_account_cookies", profile.cookies)
            .putString(KEY_ACCOUNT_NAME, profile.name)
            .putString(KEY_ACCOUNT_HANDLE, profile.email)
            .putString(KEY_ACCOUNT_AVATAR, profile.avatarUrl)
            .apply()
    }

    fun saveYouTubeAccountProfile(
        context: Context,
        displayName: String,
        handle: String,
        avatarUrl: String
    ) {
        prefs(context).edit().apply {
            putString(KEY_ACCOUNT_NAME, displayName)
            putString(KEY_ACCOUNT_HANDLE, handle)
            putString(KEY_ACCOUNT_AVATAR, avatarUrl)
            if (displayName.isNotBlank()) putString("yt_account_name", displayName)
            if (handle.isNotBlank()) putString("yt_account_email", handle)
            if (avatarUrl.isNotBlank()) putString("yt_account_avatar", avatarUrl)
        }.apply()
    }

    fun getYouTubeAccountDisplayName(context: Context): String =
        safeString(context, KEY_ACCOUNT_NAME, "")
            .ifBlank { safeString(context, "yt_account_name", "") }

    fun getYouTubeAccountHandle(context: Context): String =
        safeString(context, KEY_ACCOUNT_HANDLE, "")
            .ifBlank { safeString(context, "yt_account_email", "") }

    fun getYouTubeAccountAvatarUrl(context: Context): String =
        safeString(context, KEY_ACCOUNT_AVATAR, "")
            .ifBlank { safeString(context, "yt_account_avatar", "") }

    fun clearYouTubeAccount(context: Context) {
        prefs(context).edit()
            .putBoolean("yt_account_logged_in", false)
            .remove("yt_account_name")
            .remove("yt_account_email")
            .remove("yt_account_avatar")
            .remove("yt_account_cookies")
            .remove(KEY_ACCOUNT_NAME)
            .remove(KEY_ACCOUNT_HANDLE)
            .remove(KEY_ACCOUNT_AVATAR)
            .apply()
    }

    fun isSyncAccountCookiesEnabled(context: Context): Boolean =
        safeBoolean(context, "yt_account_sync_cookies", true)

    fun setSyncAccountCookiesEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("yt_account_sync_cookies", enabled).apply()
    }

    // --- Video y Audio ---
    fun getPreferredQuality(context: Context): String =
        safeString(context, "default_resolution_key", "1080p")

    fun setPreferredQuality(context: Context, quality: String) {
        prefs(context).edit().putString("default_resolution_key", quality).apply()
    }

    fun getMobileQuality(context: Context): String =
        safeString(context, "default_mobile_resolution_key", "480p")

    fun setMobileQuality(context: Context, quality: String) {
        prefs(context).edit().putString("default_mobile_resolution_key", quality).apply()
    }

    fun getVideoFormat(context: Context): String =
        safeString(context, "default_video_format_key", "MPEG_4")

    fun setVideoFormat(context: Context, format: String) {
        prefs(context).edit().putString("default_video_format_key", format).apply()
    }

    fun getAudioFormat(context: Context): String =
        safeString(context, "default_audio_format_key", "M4A")

    fun setAudioFormat(context: Context, format: String) {
        prefs(context).edit().putString("default_audio_format_key", format).apply()
    }

    fun getDefaultPlaybackSpeed(context: Context): String {
        val raw = runCatching { prefs(context).all["playback_speed_key"] }.getOrNull()
        return when (raw) {
            is Float -> formatSpeed(raw)
            is Number -> formatSpeed(raw.toFloat())
            is String -> if (raw.endsWith("x")) raw else "${raw}x"
            else -> "1.0x"
        }
    }

    fun setDefaultPlaybackSpeed(context: Context, speed: String) {
        val numeric = speed.removeSuffix("x").toFloatOrNull() ?: 1.0f
        prefs(context).edit().putFloat("playback_speed_key", numeric).apply()
    }

    private fun formatSpeed(value: Float): String {
        return if (value % 1.0f == 0f) {
            String.format(Locale.US, "%.1fx", value)
        } else {
            String.format(Locale.US, "%sx", value.toString().trimEnd('0').trimEnd('.'))
        }
    }

    fun getPlayerOrientation(context: Context): String =
        safeString(context, "screen_orientation_key", "Automática")

    fun setPlayerOrientation(context: Context, value: String) {
        prefs(context).edit().putString("screen_orientation_key", value).apply()
    }

    // --- Contenido y Región ---
    fun getContentCountry(context: Context): String =
        safeString(context, "content_country_key", "ES")

    fun setContentCountry(context: Context, country: String) {
        val normalized = country.trim().uppercase(Locale.ROOT).ifBlank { "ES" }
        prefs(context).edit().putString("content_country_key", normalized).apply()
        syncExtractorLocalization(context)
        runCatching { InfoCache.getInstance().clearCache() }
        runCatching { NewPipeRepository.clearCache() }
    }

    fun getContentLanguage(context: Context): String =
        safeString(context, "content_language_key", "es")

    fun setContentLanguage(context: Context, lang: String) {
        val normalized = lang.trim().lowercase(Locale.ROOT).ifBlank { "es" }
        prefs(context).edit().putString("content_language_key", normalized).apply()
        syncExtractorLocalization(context)
        runCatching { InfoCache.getInstance().clearCache() }
        runCatching { NewPipeRepository.clearCache() }
    }

    // --- Descargas ---
    fun getDownloadThreads(context: Context): Int =
        safeInt(context, "streams_download_threads_key", 3)

    fun setDownloadThreads(context: Context, threads: Int) {
        prefs(context).edit().putInt("streams_download_threads_key", threads).apply()
    }

    // --- Feed ---
    fun getFeedRefreshInterval(context: Context): FeedRefreshInterval {
        val raw = safeString(context, "feed_refresh_interval_key", FeedRefreshInterval.MIN_30.name)
        return FeedRefreshInterval.entries.firstOrNull { it.name == raw } ?: FeedRefreshInterval.MIN_30
    }

    fun setFeedRefreshInterval(context: Context, interval: FeedRefreshInterval) {
        prefs(context).edit().putString("feed_refresh_interval_key", interval.name).apply()
    }

    // --- Interruptores booleanos generales ---
    fun getBoolean(context: Context, key: String, default: Boolean): Boolean =
        safeBoolean(context, key, default)

    fun setBoolean(context: Context, key: String, value: Boolean) {
        prefs(context).edit().putBoolean(key, value).apply()
    }
}
