package org.schabi.newpipe.ui.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.math.abs

object YouTubeAccountService {

    private const val YT_ORIGIN = "https://www.youtube.com"
    private const val YT_CLIENT_VERSION = "2.20260115.01.00"
    private const val YT_BROWSE_ENDPOINT = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false"
    private const val YT_SEARCH_ENDPOINT = "https://www.youtube.com/youtubei/v1/search?prettyPrint=false"
    private const val YT_LIKE_ENDPOINT = "https://www.youtube.com/youtubei/v1/like/like?prettyPrint=false"
    private const val YT_DISLIKE_ENDPOINT = "https://www.youtube.com/youtubei/v1/like/dislike?prettyPrint=false"
    private const val YT_REMOVELIKE_ENDPOINT = "https://www.youtube.com/youtubei/v1/like/removelike?prettyPrint=false"
    private const val YT_SUBSCRIBE_ENDPOINT = "https://www.youtube.com/youtubei/v1/subscription/subscribe?prettyPrint=false"
    private const val YT_UNSUBSCRIBE_ENDPOINT = "https://www.youtube.com/youtubei/v1/subscription/unsubscribe?prettyPrint=false"
    private const val YT_COMMENT_ENDPOINT = "https://www.youtube.com/youtubei/v1/comment/create_comment?prettyPrint=false"
    private const val YT_EDIT_PLAYLIST_ENDPOINT = "https://www.youtube.com/youtubei/v1/browse/edit_playlist?prettyPrint=false"
    private const val YT_ACCOUNT_MENU_ENDPOINT = "https://www.youtube.com/youtubei/v1/account/account_menu?prettyPrint=false"
    private const val YT_PLAYER_ENDPOINT = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false"
    private const val YT_CREATE_PLAYLIST_ENDPOINT = "https://www.youtube.com/youtubei/v1/playlist/create?prettyPrint=false"

    private const val WEB_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val JSON_MEDIA_TYPE = "application/json; charset=UTF-8".toMediaType()
    private val OG_IMAGE_REGEX = Regex("""<meta\s+property="og:image"\s+content="([^"]+)"""")
    private val YT3_AVATAR_REGEX = Regex("""https://yt3\.(?:googleusercontent|ggpht)\.com/[^\s"'\\<>]+""")

    data class AccountProfile(
        val displayName: String,
        val handle: String,
        val avatarUrl: String
    )

    val sharedHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(12, 5, TimeUnit.MINUTES))
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .writeTimeout(6, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    @Volatile
    private var homeContinuationToken: String? = null

    @Volatile
    private var shortsContinuationToken: String? = null

    fun resetContinuations() {
        homeContinuationToken = null
        shortsContinuationToken = null
    }

    fun isAccountActive(context: Context): Boolean {
        val account = AppPreferences.getYouTubeAccount(context) ?: return false
        return AppPreferences.isSyncAccountCookiesEnabled(context) && account.cookies.isNotBlank()
    }

    private fun extractCookieValue(cookies: String, name: String): String? {
        return cookies.split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("$name=") }
            ?.substringAfter("=")
            ?.takeIf { it.isNotBlank() }
    }

    private fun buildSapisidHash(cookies: String): String? {
        val sapisid = extractCookieValue(cookies, "SAPISID")
            ?: extractCookieValue(cookies, "__Secure-3PAPISID")
            ?: extractCookieValue(cookies, "__Secure-1PAPISID")
            ?: return null

        val timestamp = System.currentTimeMillis() / 1000L
        val raw = "$timestamp $sapisid$YT_ORIGIN"
        val digest = MessageDigest.getInstance("SHA-1").digest(raw.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "SAPISIDHASH ${timestamp}_$hex"
    }

    private fun buildClientContext(context: Context): JSONObject {
        val lang = AppPreferences.getContentLanguage(context)
        val country = AppPreferences.getContentCountry(context)
        return JSONObject().put(
            "client",
            JSONObject()
                .put("clientName", "WEB")
                .put("clientVersion", YT_CLIENT_VERSION)
                .put("hl", lang)
                .put("gl", country)
        )
    }

    private fun postYouTubeApi(
        context: Context,
        endpoint: String,
        body: JSONObject,
        allowPublicFallback: Boolean = false
    ): JSONObject? {
        val account = AppPreferences.getYouTubeAccount(context)
        val hasCookies = account != null &&
            AppPreferences.isSyncAccountCookiesEnabled(context) &&
            account.cookies.isNotBlank()

        if (!hasCookies && !allowPublicFallback) return null

        return runCatching {
            val reqBuilder = Request.Builder()
                .url(endpoint)
                .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                .header("User-Agent", WEB_USER_AGENT)
                .header("Origin", YT_ORIGIN)
                .header("X-Origin", YT_ORIGIN)
                .header("Referer", "$YT_ORIGIN/")
                .header("X-YouTube-Client-Name", "1")
                .header("X-YouTube-Client-Version", YT_CLIENT_VERSION)

            if (hasCookies && account != null) {
                reqBuilder.header("Cookie", account.cookies)
                reqBuilder.header("X-Goog-AuthUser", "0")
                buildSapisidHash(account.cookies)?.let { auth ->
                    reqBuilder.header("Authorization", auth)
                }
            }

            sharedHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val text = resp.body?.string().orEmpty()
                if (text.isBlank()) null else JSONObject(text)
            }
        }.getOrNull()
    }

    /** Obtiene y guarda el nombre, @handle y foto real de tu cuenta de Google */
    suspend fun fetchAccountProfile(context: Context): AccountProfile? = withContext(Dispatchers.IO) {
        if (!isAccountActive(context)) return@withContext null
        val payload = JSONObject().put("context", buildClientContext(context))
        val json = postYouTubeApi(context, YT_ACCOUNT_MENU_ENDPOINT, payload) ?: return@withContext null

        val header = findJsonObjectByKey(json, "activeAccountHeaderRenderer")
            ?: findJsonObjectByKey(json, "googleAccountHeaderRenderer")
            ?: findJsonObjectByKey(json, "accountItemRenderer")
            ?: return@withContext null

        val name = readText(header.optJSONObject("accountName"))
            .ifBlank { readText(header.optJSONObject("name")) }
        val handle = readText(header.optJSONObject("channelHandle"))
            .ifBlank { readText(header.optJSONObject("email")) }
        val avatar = header.optJSONObject("accountPhoto")
            ?.optJSONArray("thumbnails")
            ?.let { arr -> if (arr.length() > 0) arr.getJSONObject(arr.length() - 1).optString("url") else "" }
            .orEmpty()
            .let(::normalizeImageUrl)

        if (name.isNotBlank() || avatar.isNotBlank()) {
            AppPreferences.saveYouTubeAccountProfile(context, name, handle, avatar)
            return@withContext AccountProfile(name, handle, avatar)
        }
        null
    }

    /** Resuelve rápidamente la foto de perfil de un canal desde su URL */
    fun fetchChannelAvatarFast(context: Context, channelUrl: String): String {
        if (channelUrl.isBlank()) return ""
        val channelId = extractChannelId(channelUrl)
        if (!channelId.isNullOrBlank()) {
            val payload = JSONObject()
                .put("context", buildClientContext(context))
                .put("browseId", channelId)
            postYouTubeApi(
                context = context,
                endpoint = YT_BROWSE_ENDPOINT,
                body = payload,
                allowPublicFallback = true
            )?.let { json ->
                val microThumb = json.optJSONObject("microformat")
                    ?.optJSONObject("microformatDataRenderer")
                    ?.optJSONObject("thumbnail")
                    ?.optJSONArray("thumbnails")
                    ?.let { arr -> if (arr.length() > 0) arr.getJSONObject(arr.length() - 1).optString("url") else "" }
                    .orEmpty()
                if (microThumb.isNotBlank()) return normalizeImageUrl(microThumb)

                val pageAvatar = findJsonObjectByKey(json, "decoratedAvatarViewModel")
                    ?.optJSONObject("avatar")
                    ?.optJSONObject("avatarViewModel")
                    ?.optJSONObject("image")
                    ?.optJSONArray("sources")
                    ?.let { arr -> if (arr.length() > 0) arr.getJSONObject(arr.length() - 1).optString("url") else "" }
                    .orEmpty()
                if (pageAvatar.isNotBlank()) return normalizeImageUrl(pageAvatar)
            }
        }

        return runCatching {
            val req = Request.Builder()
                .url(channelUrl)
                .get()
                .header("User-Agent", WEB_USER_AGENT)
                .header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
                .build()
            sharedHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use ""
                val html = resp.body?.string().orEmpty()
                val og = OG_IMAGE_REGEX.find(html)?.groupValues?.getOrNull(1).orEmpty()
                if (og.isNotBlank()) return@use normalizeImageUrl(og)
                YT3_AVATAR_REGEX.find(html)?.value.orEmpty().let(::normalizeImageUrl)
            }
        }.getOrDefault("")
    }

    suspend fun reportPlaybackToGoogleHistory(
        context: Context,
        videoUrl: String,
        watchedSeconds: Long = 10L
    ): Boolean = withContext(Dispatchers.IO) {
        val account = AppPreferences.getYouTubeAccount(context) ?: return@withContext false
        if (!isAccountActive(context)) return@withContext false
        val videoId = extractVideoId(videoUrl) ?: return@withContext false

        val payload = JSONObject()
            .put("context", buildClientContext(context))
            .put("videoId", videoId)

        val playerJson = postYouTubeApi(context, YT_PLAYER_ENDPOINT, payload) ?: return@withContext false
        val tracking = playerJson.optJSONObject("playbackTracking") ?: return@withContext false
        val playbackBase = tracking.optJSONObject("videostatsPlaybackUrl")?.optString("baseUrl").orEmpty()
        val watchtimeBase = tracking.optJSONObject("videostatsWatchtimeUrl")?.optString("baseUrl").orEmpty()
        if (playbackBase.isBlank()) return@withContext false

        val cpn = generateCpn()
        val durationSec = playerJson.optJSONObject("videoDetails")?.optString("lengthSeconds")?.toLongOrNull() ?: 60L
        val clampedWatch = watchedSeconds.coerceIn(2L, durationSec.coerceAtLeast(2L))

        fun sendTrackingPing(rawUrl: String, extraParams: String): Boolean {
            val sep = if (rawUrl.contains("?")) "&" else "?"
            val finalUrl = "$rawUrl${sep}cpn=$cpn&ver=2&c=WEB&cver=$YT_CLIENT_VERSION&ns=yt&el=detailpage&$extraParams"
            val req = Request.Builder()
                .url(finalUrl)
                .get()
                .header("User-Agent", WEB_USER_AGENT)
                .header("Origin", YT_ORIGIN)
                .header("Referer", "$YT_ORIGIN/watch?v=$videoId")
                .header("Cookie", account.cookies)
                .build()
            return runCatching {
                sharedHttpClient.newCall(req).execute().use { it.isSuccessful || it.code == 204 }
            }.getOrDefault(false)
        }

        val ok1 = sendTrackingPing(playbackBase, "docid=$videoId&final=1")
        if (watchtimeBase.isNotBlank()) {
            sendTrackingPing(
                watchtimeBase,
                "docid=$videoId&st=0&et=$clampedWatch&cmt=$clampedWatch&len=$durationSec&state=playing&final=1"
            )
        }
        ok1
    }

    suspend fun createAccountPlaylist(
        context: Context,
        title: String,
        initialVideoUrl: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        if (!isAccountActive(context) || title.isBlank()) return@withContext false
        val payload = JSONObject()
            .put("context", buildClientContext(context))
            .put("title", title.trim())
            .put("privacyStatus", "PRIVATE")
        initialVideoUrl?.let(::extractVideoId)?.let { vid ->
            payload.put("videoIds", JSONArray().put(vid))
        }
        postYouTubeApi(context, YT_CREATE_PLAYLIST_ENDPOINT, payload) != null
    }

    // --- 1. HOME PERSONALIZADO DE LA CUENTA (CON PAGINACIÓN INFINITA) ---
    suspend fun fetchAccountHomeRecommendations(
        context: Context,
        pageIndex: Int = 0
    ): List<VideoItem> = withContext(Dispatchers.IO) {
        if (!isAccountActive(context)) return@withContext emptyList()
        val payload = JSONObject().put("context", buildClientContext(context))
        val token = if (pageIndex == 0) {
            homeContinuationToken = null
            null
        } else {
            homeContinuationToken
        }

        if (!token.isNullOrBlank()) {
            payload.put("continuation", token)
        } else {
            payload.put("browseId", "FEwhat_to_watch")
        }

        val json = postYouTubeApi(context, YT_BROWSE_ENDPOINT, payload) ?: return@withContext emptyList()
        homeContinuationToken = findContinuationToken(json)
        val results = mutable
