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
import java.util.Locale
import java.util.TimeZone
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

    // Filtro de búsqueda de YouTube para vídeos cortos (< 4 min)
    private const val YT_SHORTS_SEARCH_PARAMS = "EgIYAQ%3D%3D"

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
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    @Volatile
    private var homeContinuationToken: String? = null

    @Volatile
    private var shortsContinuationToken: String? = null

    @Volatile
    private var cachedVisitorData: String? = null

    fun resetContinuations() {
        homeContinuationToken = null
        shortsContinuationToken = null
        cachedVisitorData = null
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

    private fun sha1Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun buildAuthorizationHeader(cookies: String): String? {
        val timestamp = System.currentTimeMillis() / 1000L
        val parts = mutableListOf<String>()

        val sapisid = extractCookieValue(cookies, "SAPISID")
        val p1 = extractCookieValue(cookies, "__Secure-1PAPISID")
        val p3 = extractCookieValue(cookies, "__Secure-3PAPISID")

        val baseSid = sapisid ?: p3 ?: p1 ?: return null
        parts.add("SAPISIDHASH ${timestamp}_${sha1Hex("$timestamp $baseSid $YT_ORIGIN")}")
        if (p1 != null) {
            parts.add("SAPISID1PHASH ${timestamp}_${sha1Hex("$timestamp $p1 $YT_ORIGIN")}")
        }
        if (p3 != null) {
            parts.add("SAPISID3PHASH ${timestamp}_${sha1Hex("$timestamp $p3 $YT_ORIGIN")}")
        }
        return parts.joinToString(" ")
    }

    private fun buildAcceptLanguageHeader(context: Context): String {
        val lang = AppPreferences.getContentLanguage(context).trim().lowercase(Locale.ROOT).ifBlank { "es" }
        val country = AppPreferences.getContentCountry(context).trim().uppercase(Locale.ROOT).ifBlank { "ES" }
        return if (lang == "en") {
            "en-$country,en;q=0.9"
        } else {
            "$lang-$country,$lang;q=0.9,en;q=0.4"
        }
    }

    private fun buildClientContext(context: Context): JSONObject {
        val lang = AppPreferences.getContentLanguage(context).trim().lowercase(Locale.ROOT).ifBlank { "es" }
        val country = AppPreferences.getContentCountry(context).trim().uppercase(Locale.ROOT).ifBlank { "ES" }
        val tz = TimeZone.getDefault()
        val utcOffsetMinutes = tz.getOffset(System.currentTimeMillis()) / 60_000

        val clientObj = JSONObject()
            .put("clientName", "WEB")
            .put("clientVersion", YT_CLIENT_VERSION)
            .put("hl", lang)
            .put("gl", country)
            .put("timeZone", tz.id)
            .put("utcOffsetMinutes", utcOffsetMinutes)
            .put("userAgent", WEB_USER_AGENT)
            .put("browserName", "Chrome")
            .put("clientFormFactor", "UNKNOWN_FORM_FACTOR")

        cachedVisitorData?.takeIf { it.isNotBlank() }?.let {
            clientObj.put("visitorData", it)
        }

        return JSONObject().put("client", clientObj)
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
                .header("Accept-Language", buildAcceptLanguageHeader(context))
                .header("Origin", YT_ORIGIN)
                .header("X-Origin", YT_ORIGIN)
                .header("Referer", "$YT_ORIGIN/")
                .header("X-YouTube-Client-Name", "1")
                .header("X-YouTube-Client-Version", YT_CLIENT_VERSION)

            cachedVisitorData?.takeIf { it.isNotBlank() }?.let {
                reqBuilder.header("X-Goog-Visitor-Id", it)
            }

            if (hasCookies && account != null) {
                reqBuilder.header("Cookie", account.cookies)
                reqBuilder.header("X-Goog-AuthUser", "0")
                buildAuthorizationHeader(account.cookies)?.let { auth ->
                    reqBuilder.header("Authorization", auth)
                }
            } else {
                val lang = AppPreferences.getContentLanguage(context).ifBlank { "es" }
                val country = AppPreferences.getContentCountry(context).ifBlank { "ES" }
                reqBuilder.header("Cookie", "PREF=hl=$lang&gl=$country")
            }

            sharedHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val text = resp.body?.string().orEmpty()
                if (text.isBlank()) return@use null
                val json = JSONObject(text)
                val visitor = json.optJSONObject("responseContext")?.optString("visitorData").orEmpty()
                if (visitor.isNotBlank()) cachedVisitorData = visitor
                json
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
                .header("Accept-Language", buildAcceptLanguageHeader(context))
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
                .header("Accept-Language", buildAcceptLanguageHeader(context))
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
        val results = mutableListOf<VideoItem>()
        collectVideosRecursive(json, results, shortsOnly = false, maxItems = 45)
        results
            .filter { it.url.isNotBlank() && it.title.isNotBlank() && !it.url.contains("/shorts/") }
            .distinctBy { it.url }
    }

    private fun localizedShortQueries(context: Context): List<String> {
        return when (AppPreferences.getContentLanguage(context).lowercase(Locale.ROOT)) {
            "en" -> listOf("youtube shorts viral", "shorts funny", "shorts tech", "shorts facts", "shorts gaming")
            "pt" -> listOf("shorts brasil", "shorts humor", "shorts curiosidades", "shorts tecnologia")
            "fr" -> listOf("shorts france", "shorts humour", "shorts insolite", "shorts tech")
            "de" -> listOf("shorts deutsch", "shorts fakten", "shorts lustig", "shorts technik")
            else -> listOf(
                "shorts español",
                "shorts curiosidades",
                "shorts humor español",
                "shorts tecnologia español",
                "shorts ciencia español",
                "shorts videojuegos español"
            )
        }
    }

    // --- 2. SHORTS RÁPIDOS Y FIABLES (CUENTA GOOGLE + RESPALDO PÚBLICO EN TU IDIOMA) ---
    suspend fun fetchShortsFast(context: Context, pageIndex: Int = 0): List<VideoItem> =
        withContext(Dispatchers.IO) {
            val results = mutableListOf<VideoItem>()
            val clientCtx = buildClientContext(context)
            val isLoggedIn = isAccountActive(context)

            if (pageIndex == 0) {
                shortsContinuationToken = null
                if (isLoggedIn) {
                    val homePayload = JSONObject()
                        .put("context", clientCtx)
                        .put("browseId", "FEwhat_to_watch")
                    postYouTubeApi(context, YT_BROWSE_ENDPOINT, homePayload)?.let { json ->
                        collectVideosRecursive(json, results, shortsOnly = true, maxItems = 30)
                    }
                }
            }

            if (results.size < 12) {
                val searchQueries = localizedShortQueries(context)
                val searchPayload = JSONObject().put("context", clientCtx)
                val token = shortsContinuationToken
                if (pageIndex > 0 && !token.isNullOrBlank()) {
                    searchPayload.put("continuation", token)
                } else {
                    searchPayload.put("query", searchQueries[pageIndex % searchQueries.size])
                    searchPayload.put("params", YT_SHORTS_SEARCH_PARAMS)
                }

                postYouTubeApi(
                    context = context,
                    endpoint = YT_SEARCH_ENDPOINT,
                    body = searchPayload,
                    allowPublicFallback = true
                )?.let { json ->
                    shortsContinuationToken = findContinuationToken(json)
                    collectVideosRecursive(json, results, shortsOnly = true, maxItems = 40)
                }
            }

            results.filter { it.url.isNotBlank() }.distinctBy { it.url }
        }

    suspend fun fetchAccountShorts(context: Context, pageIndex: Int = 0): List<VideoItem> =
        fetchShortsFast(context, pageIndex)

    // --- 3. HISTORIAL SINCRONIZADO DE GOOGLE ---
    suspend fun fetchAccountHistory(context: Context): List<VideoItem> = withContext(Dispatchers.IO) {
        if (!isAccountActive(context)) return@withContext emptyList()
        val payload = JSONObject()
            .put("context", buildClientContext(context))
            .put("browseId", "FEhistory")
        val json = postYouTubeApi(context, YT_BROWSE_ENDPOINT, payload) ?: return@withContext emptyList()
        val results = mutableListOf<VideoItem>()
        collectVideosRecursive(json, results, shortsOnly = false, maxItems = 80)
        results.filter { it.url.isNotBlank() }.distinctBy { it.url }
    }

    // --- 4. SUSCRIPCIONES SINCRONIZADAS ---
    suspend fun fetchAccountSubscriptions(context: Context): List<SubscriptionItem> =
        withContext(Dispatchers.IO) {
            if (!isAccountActive(context)) return@withContext emptyList()
            val payload = JSONObject()
                .put("context", buildClientContext(context))
                .put("browseId", "FEchannels")
            val json = postYouTubeApi(context, YT_BROWSE_ENDPOINT, payload) ?: return@withContext emptyList()
            val subs = mutableListOf<SubscriptionItem>()
            collectChannelsRecursive(json, subs)
            subs.distinctBy { it.url }
        }

    // --- 5. LISTAS DE REPRODUCCIÓN + LIKES + VER MÁS TARDE DE GOOGLE ---
    suspend fun fetchAccountPlaylists(context: Context): List<PlaylistItem> =
        withContext(Dispatchers.IO) {
            if (!isAccountActive(context)) return@withContext emptyList()
            val discovered = mutableListOf<PlaylistItem>()

            listOf("FElibrary", "FEplaylist_aggregation").forEach { browseId ->
                val payload = JSONObject()
                    .put("context", buildClientContext(context))
                    .put("browseId", browseId)
                postYouTubeApi(context, YT_BROWSE_ENDPOINT, payload)?.let { json ->
                    collectPlaylistsRecursive(json, discovered)
                }
            }

            val byBrowseId = linkedMapOf<String, PlaylistItem>()

            val foundLikes = discovered.firstOrNull { it.remoteBrowseId == "VLLL" }
            byBrowseId["VLLL"] = PlaylistItem(
                id = -1001L,
                name = foundLikes?.name?.ifBlank { "Vídeos que me gustan" } ?: "Vídeos que me gustan",
                thumbnailUrl = foundLikes?.thumbnailUrl.orEmpty(),
                streamCount = foundLikes?.streamCount ?: 0L,
                isRemote = true,
                remoteBrowseId = "VLLL"
            )

            val foundWatchLater = discovered.firstOrNull { it.remoteBrowseId == "VLWL" }
            byBrowseId["VLWL"] = PlaylistItem(
                id = -1002L,
                name = foundWatchLater?.name?.ifBlank { "Ver más tarde" } ?: "Ver más tarde",
                thumbnailUrl = foundWatchLater?.thumbnailUrl.orEmpty(),
                streamCount = foundWatchLater?.streamCount ?: 0L,
                isRemote = true,
                remoteBrowseId = "VLWL"
            )

            discovered.forEach { pl ->
                val key = pl.remoteBrowseId.ifBlank { pl.name }
                if (key !in byBrowseId) {
                    byBrowseId[key] = pl
                }
            }

            byBrowseId.values.toList()
        }

    suspend fun fetchAccountPlaylistVideos(
        context: Context,
        browseId: String
    ): List<VideoItem> = withContext(Dispatchers.IO) {
        if (!isAccountActive(context) || browseId.isBlank()) return@withContext emptyList()
        val normalizedId = if (browseId.startsWith("VL") || browseId.startsWith("FE")) browseId else "VL$browseId"
        val payload = JSONObject()
            .put("context", buildClientContext(context))
            .put("browseId", normalizedId)
        val json = postYouTubeApi(context, YT_BROWSE_ENDPOINT, payload) ?: return@withContext emptyList()
        val results = mutableListOf<VideoItem>()
        collectVideosRecursive(json, results, shortsOnly = false, maxItems = 100)
        results.filter { it.url.isNotBlank() }.distinctBy { it.url }
    }

    suspend fun addVideoToAccountPlaylist(
        context: Context,
        playlistBrowseId: String,
        videoUrl: String
    ): Boolean = withContext(Dispatchers.IO) {
        val videoId = extractVideoId(videoUrl) ?: return@withContext false
        val playlistId = playlistBrowseId.removePrefix("VL")
        val actions = JSONArray().put(
            JSONObject()
                .put("addedVideoId", videoId)
                .put("action", "ACTION_ADD_VIDEO")
        )
        val payload = JSONObject()
            .put("context", buildClientContext(context))
            .put("playlistId", playlistId)
            .put("actions", actions)
        postYouTubeApi(context, YT_EDIT_PLAYLIST_ENDPOINT, payload) != null
    }

    suspend fun rateVideoWithAccount(
        context: Context,
        videoUrl: String,
        rating: String
    ): Boolean = withContext(Dispatchers.IO) {
        val videoId = extractVideoId(videoUrl) ?: return@withContext false
        val endpoint = when (rating) {
            "LIKE" -> YT_LIKE_ENDPOINT
            "DISLIKE" -> YT_DISLIKE_ENDPOINT
            else -> YT_REMOVELIKE_ENDPOINT
        }
        val payload = JSONObject()
            .put("context", buildClientContext(context))
            .put("target", JSONObject().put("videoId", videoId))
        postYouTubeApi(context, endpoint, payload) != null
    }

    suspend fun subscribeChannelWithAccount(
        context: Context,
        channelUrl: String,
        subscribe: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        val channelId = extractChannelId(channelUrl) ?: return@withContext false
        val endpoint = if (subscribe) YT_SUBSCRIBE_ENDPOINT else YT_UNSUBSCRIBE_ENDPOINT
        val payload = JSONObject()
            .put("context", buildClientContext(context))
            .put("channelIds", JSONArray().put(channelId))
        postYouTubeApi(context, endpoint, payload) != null
    }

    suspend fun postCommentWithAccount(
        context: Context,
        videoUrl: String,
        commentText: String
    ): Boolean = withContext(Dispatchers.IO) {
        val videoId = extractVideoId(videoUrl) ?: return@withContext false
        if (commentText.isBlank()) return@withContext false
        val payload = JSONObject()
            .put("context", buildClientContext(context))
            .put("commentText", commentText.trim())
            .put("createCommentParams", videoId)
        postYouTubeApi(context, YT_COMMENT_ENDPOINT, payload) != null
    }

    fun extractVideoId(url: String): String? {
        if (url.isBlank()) return null
        return when {
            url.contains("v=") -> url.substringAfter("v=").substringBefore("&").takeIf { it.isNotBlank() }
            url.contains("/shorts/") -> url.substringAfter("/shorts/").substringBefore("?").substringBefore("/").takeIf { it.isNotBlank() }
            url.contains("youtu.be/") -> url.substringAfter("youtu.be/").substringBefore("?").takeIf { it.isNotBlank() }
            else -> null
        }
    }

    private fun extractChannelId(channelUrl: String): String? {
        if (channelUrl.contains("/channel/")) {
            return channelUrl.substringAfter("/channel/").substringBefore("/").substringBefore("?").takeIf { it.startsWith("UC") }
        }
        return null
    }

    fun normalizeImageUrl(raw: String): String {
        val clean = raw.trim()
        return when {
            clean.isBlank() -> ""
            clean.startsWith("//") -> "https:$clean"
            else -> clean
        }
    }

    private fun generateCpn(): String {
        val chars = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_"
        return (1..16).map { chars.random() }.joinToString("")
    }

    private fun findJsonObjectByKey(node: Any?, targetKey: String): JSONObject? {
        when (node) {
            is JSONObject -> {
                if (node.has(targetKey)) return node.optJSONObject(targetKey)
                val keys = node.keys()
                while (keys.hasNext()) {
                    findJsonObjectByKey(node.opt(keys.next()), targetKey)?.let { return it }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    findJsonObjectByKey(node.opt(i), targetKey)?.let { return it }
                }
            }
        }
        return null
    }

    private fun findContinuationToken(node: Any?): String? {
        when (node) {
            is JSONObject -> {
                if (node.has("continuationCommand")) {
                    val token = node.getJSONObject("continuationCommand").optString("token")
                    if (token.isNotBlank()) return token
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    findContinuationToken(node.opt(keys.next()))?.let { return it }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    findContinuationToken(node.opt(i))?.let { return it }
                }
            }
        }
        return null
    }

    private fun collectVideosRecursive(
        node: Any?,
        out: MutableList<VideoItem>,
        shortsOnly: Boolean,
        maxItems: Int = 45
    ) {
        if (out.size >= maxItems) return
        when (node) {
            is JSONObject -> {
                if (!shortsOnly) {
                    if (node.has("videoRenderer")) {
                        parseVideoRenderer(node.getJSONObject("videoRenderer"), allowShorts = false)?.let { out.add(it) }
                    }
                    if (node.has("gridVideoRenderer")) {
                        parseVideoRenderer(node.getJSONObject("gridVideoRenderer"), allowShorts = false)?.let { out.add(it) }
                    }
                    if (node.has("compactVideoRenderer")) {
                        parseVideoRenderer(node.getJSONObject("compactVideoRenderer"), allowShorts = false)?.let { out.add(it) }
                    }
                    if (node.has("playlistVideoRenderer")) {
                        parseVideoRenderer(node.getJSONObject("playlistVideoRenderer"), allowShorts = false)?.let { out.add(it) }
                    }
                    if (node.has("lockupViewModel")) {
                        parseLockupViewModel(node.getJSONObject("lockupViewModel"))?.let { out.add(it) }
                    }
                } else {
                    if (node.has("reelWatchEndpoint")) {
                        parseReelWatchEndpoint(node.getJSONObject("reelWatchEndpoint"))?.let { out.add(it) }
                    }
                    if (node.has("reelItemRenderer")) {
                        parseReelItemRenderer(node.getJSONObject("reelItemRenderer"))?.let { out.add(it) }
                    }
                    if (node.has("shortsLockupViewModel")) {
                        parseShortsLockup(node.getJSONObject("shortsLockupViewModel"))?.let { out.add(it) }
                    }
                    if (node.has("videoRenderer")) {
                        parseVideoRenderer(node.getJSONObject("videoRenderer"), allowShorts = true)?.let { out.add(it) }
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (!shortsOnly && (k == "reelShelfRenderer" || k == "shortsLockupViewModel" || k == "reelItemRenderer")) {
                        continue
                    }
                    collectVideosRecursive(node.opt(k), out, shortsOnly, maxItems)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectVideosRecursive(node.opt(i), out, shortsOnly, maxItems)
                }
            }
        }
    }

    private fun collectPlaylistsRecursive(node: Any?, out: MutableList<PlaylistItem>) {
        if (out.size >= 60) return
        when (node) {
            is JSONObject -> {
                if (node.has("gridPlaylistRenderer") || node.has("playlistRenderer")) {
                    val pr = node.optJSONObject("gridPlaylistRenderer") ?: node.optJSONObject("playlistRenderer")
                    if (pr != null) {
                        val pid = pr.optString("playlistId")
                        val title = readText(pr.optJSONObject("title"))
                        val count = pr.optString("videoCountShortText")
                            .ifBlank { readText(pr.optJSONObject("videoCountText")) }
                            .filter { it.isDigit() }.toLongOrNull() ?: 0L
                        val thumb = pr.optJSONArray("thumbnails")
                            ?.optJSONObject(0)
                            ?.optJSONArray("thumbnails")
                            ?.let { arr -> if (arr.length() > 0) arr.getJSONObject(arr.length() - 1).optString("url") else "" }
                            .orEmpty()
                        if (pid.isNotBlank() && title.isNotBlank()) {
                            val normalizedBrowseId = if (pid.startsWith("VL")) pid else "VL$pid"
                            out.add(
                                PlaylistItem(
                                    id = -abs(pid.hashCode().toLong()).let { if (it == 0L) -9999L else it },
                                    name = title,
                                    thumbnailUrl = normalizeImageUrl(thumb),
                                    streamCount = count,
                                    isRemote = true,
                                    remoteBrowseId = normalizedBrowseId
                                )
                            )
                        }
                    }
                }
                if (node.has("lockupViewModel")) {
                    parsePlaylistLockupViewModel(node.getJSONObject("lockupViewModel"))?.let { out.add(it) }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    collectPlaylistsRecursive(node.opt(keys.next()), out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectPlaylistsRecursive(node.opt(i), out)
                }
            }
        }
    }

    private fun parsePlaylistLockupViewModel(lockup: JSONObject): PlaylistItem? {
        val contentType = lockup.optString("contentType")
        if (contentType != "LOCKUP_CONTENT_TYPE_PLAYLIST" && contentType != "LOCKUP_CONTENT_TYPE_PODCAST") {
            return null
        }
        val pid = lockup.optString("contentId").trim()
        if (pid.isBlank()) return null

        val title = lockup.optJSONObject("metadata")
            ?.optJSONObject("lockupMetadataViewModel")
            ?.optJSONObject("title")
            ?.optString("content")
            .orEmpty()
            .trim()
        if (title.isBlank()) return null

        val primaryThumbModel = lockup.optJSONObject("contentImage")
            ?.optJSONObject("collectionThumbnailViewModel")
            ?.optJSONObject("primaryThumbnail")
            ?.optJSONObject("thumbnailViewModel")
            ?: lockup.optJSONObject("contentImage")?.optJSONObject("thumbnailViewModel")

        val sources = primaryThumbModel?.optJSONObject("image")?.optJSONArray("sources")
        val thumb = if (sources != null && sources.length() > 0) {
            sources.getJSONObject(sources.length() - 1).optString("url")
        } else ""

        var count = 0L
        val overlays = primaryThumbModel?.optJSONArray("overlays")
        if (overlays != null) {
            for (i in 0 until overlays.length()) {
                val badges = overlays.optJSONObject(i)
                    ?.optJSONObject("thumbnailOverlayBadgeViewModel")
                    ?.optJSONArray("thumbnailBadges") ?: continue
                for (j in 0 until badges.length()) {
                    val badgeText = badges.optJSONObject(j)
                        ?.optJSONObject("thumbnailBadgeViewModel")
                        ?.optString("text")
                        .orEmpty()
                    val parsed = badgeText.filter { it.isDigit() }.toLongOrNull()
                    if (parsed != null && parsed > 0L) {
                        count = parsed
                        break
                    }
                }
            }
        }

        val normalizedBrowseId = if (pid.startsWith("VL")) pid else "VL$pid"
        return PlaylistItem(
            id = -abs(pid.hashCode().toLong()).let { if (it == 0L) -9999L else it },
            name = title,
            thumbnailUrl = normalizeImageUrl(thumb),
            streamCount = count,
            isRemote = true,
            remoteBrowseId = normalizedBrowseId
        )
    }

    private fun parseReelWatchEndpoint(ep: JSONObject): VideoItem? {
        val videoId = ep.optString("videoId").takeIf { it.isNotBlank() } ?: return null
        val thumb = ep.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?.let { arr -> if (arr.length() > 0) arr.getJSONObject(arr.length() - 1).optString("url") else "" }
            .orEmpty()
        return VideoItem(
            title = "YouTube Short",
            channel = "Creador",
            channelUrl = "",
            views = "",
            duration = "SHORT",
            thumbnailUrl = normalizeImageUrl(thumb).ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" },
            url = "https://www.youtube.com/shorts/$videoId",
            channelAvatarUrl = ""
        )
    }

    private fun parseVideoRenderer(vr: JSONObject, allowShorts: Boolean): VideoItem? {
        val videoId = vr.optString("videoId").takeIf { it.isNotBlank() } ?: return null
        val navUrl = vr.optJSONObject("navigationEndpoint")
            ?.optJSONObject("commandMetadata")
            ?.optJSONObject("webCommandMetadata")
            ?.optString("url")
            .orEmpty()
        val isShortUrl = navUrl.contains("/shorts/")
        val lengthText = readText(vr.optJSONObject("lengthText"))
        val isShortDuration = lengthText.startsWith("0:") || lengthText == "1:00"

        if (!allowShorts && isShortUrl) return null
        if (allowShorts && !isShortUrl && !isShortDuration) return null

        val title = readText(vr.optJSONObject("title")).ifBlank { return null }
        val ownerObj = vr.optJSONObject("ownerText")
            ?: vr.optJSONObject("longBylineText")
            ?: vr.optJSONObject("shortBylineText")
        val channelName = readText(ownerObj).ifBlank { "YouTube" }

        val chRenderer = vr.optJSONObject("channelThumbnailSupportedRenderers")
            ?.optJSONObject("channelThumbnailWithLinkRenderer")

        val browseId = ownerObj?.optJSONArray("runs")
            ?.optJSONObject(0)
            ?.optJSONObject("navigationEndpoint")
            ?.optJSONObject("browseEndpoint")
            ?.optString("browseId")
            .orEmpty()
            .ifBlank {
                chRenderer?.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint")
                    ?.optString("browseId")
                    .orEmpty()
            }

        val channelUrl = if (browseId.isNotBlank()) "https://www.youtube.com/channel/$browseId" else ""
        val thumb = vr.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?.let { arr -> if (arr.length() > 0) arr.getJSONObject(arr.length() - 1).optString("url") else "" }
            .orEmpty()

        val avatar = (chRenderer?.optJSONObject("thumbnail") ?: vr.optJSONObject("channelThumbnail"))
            ?.optJSONArray("thumbnails")
            ?.let { arr -> if (arr.length() > 0) arr.getJSONObject(arr.length() - 1).optString("url") else "" }
            .orEmpty()

        return VideoItem(
            title = title,
            channel = channelName,
            channelUrl = channelUrl,
            views = readText(vr.optJSONObject("viewCountText")),
            duration = if (allowShorts) "SHORT" else lengthText,
            thumbnailUrl = normalizeImageUrl(thumb).ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" },
            url = if (allowShorts) "https://www.youtube.com/shorts/$videoId" else "https://www.youtube.com/watch?v=$videoId",
            channelAvatarUrl = normalizeImageUrl(avatar)
        )
    }

    private fun parseLockupViewModel(lockup: JSONObject): VideoItem? {
        val contentType = lockup.optString("contentType")
        if (contentType.isNotBlank() && contentType != "LOCKUP_CONTENT_TYPE_VIDEO") return null

        val videoId = lockup.optString("contentId")
            .takeIf { it.length == 11 }
            ?: lockup.optJSONObject("rendererContext")
                ?.optJSONObject("commandContext")
                ?.optJSONObject("onTap")
                ?.optJSONObject("innertubeCommand")
                ?.optJSONObject("watchEndpoint")
                ?.optString("videoId")
                ?.takeIf { it.isNotBlank() }
            ?: return null

        val metadata = lockup.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel")
        val title = metadata?.optJSONObject("title")?.optString("content").orEmpty().ifBlank { return null }

        val rows = metadata?.optJSONObject("metadata")
            ?.optJSONObject("contentMetadataViewModel")
            ?.optJSONArray("metadataRows")

        var channelName = ""
        var viewsText = ""
        if (rows != null) {
            if (rows.length() > 0) {
                channelName = rows.optJSONObject(0)
                    ?.optJSONArray("metadataParts")
                    ?.optJSONObject(0)
                    ?.optJSONObject("text")
                    ?.optString("content")
                    .orEmpty()
            }
            if (rows.length() > 1) {
                viewsText = rows.optJSONObject(1)
                    ?.optJSONArray("metadataParts")
                    ?.optJSONObject(0)
                    ?.optJSONObject("text")
                    ?.optString("content")
                    .orEmpty()
            }
        }

        val avatarViewModel = metadata?.optJSONObject("image")?.optJSONObject("decoratedAvatarViewModel")
        val browseId = avatarViewModel
            ?.optJSONObject("rendererContext")
            ?.optJSONObject("commandContext")
            ?.optJSONObject("onTap")
            ?.optJSONObject("innertubeCommand")
            ?.optJSONObject("browseEndpoint")
            ?.optString("browseId")
            .orEmpty()

        val avatarSources = avatarViewModel
            ?.optJSONObject("avatar")
            ?.optJSONObject("avatarViewModel")
            ?.optJSONObject("image")
            ?.optJSONArray("sources")
        val rawAvatar = if (avatarSources != null && avatarSources.length() > 0) {
            avatarSources.getJSONObject(avatarSources.length() - 1).optString("url")
        } else ""

        val sources = lockup.optJSONObject("contentImage")
            ?.optJSONObject("thumbnailViewModel")
            ?.optJSONObject("image")
            ?.optJSONArray("sources")
        val rawThumb = if (sources != null && sources.length() > 0) {
            sources.getJSONObject(sources.length() - 1).optString("url")
        } else ""

        return VideoItem(
            title = title,
            channel = channelName.ifBlank { "YouTube" },
            channelUrl = if (browseId.isNotBlank()) "https://www.youtube.com/channel/$browseId" else "",
            views = viewsText,
            duration = extractLockupDuration(lockup),
            thumbnailUrl = normalizeImageUrl(rawThumb).ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" },
            url = "https://www.youtube.com/watch?v=$videoId",
            channelAvatarUrl = normalizeImageUrl(rawAvatar)
        )
    }

    private fun extractLockupDuration(lockup: JSONObject): String {
        val overlays = lockup.optJSONObject("contentImage")
            ?.optJSONObject("thumbnailViewModel")
            ?.optJSONArray("overlays") ?: return ""
        for (i in 0 until overlays.length()) {
            val badges = overlays.optJSONObject(i)
                ?.optJSONObject("thumbnailOverlayBadgeViewModel")
                ?.optJSONArray("thumbnailBadges") ?: continue
            for (j in 0 until badges.length()) {
                val text = badges.optJSONObject(j)
                    ?.optJSONObject("thumbnailBadgeViewModel")
                    ?.optString("text")
                    .orEmpty()
                    .trim()
                if (text.contains(":") || text.equals("LIVE", true) || text.equals("EN DIRECTO", true)) {
                    return text
                }
            }
        }
        return ""
    }

    private fun parseReelItemRenderer(reel: JSONObject): VideoItem? {
        val videoId = reel.optString("videoId").takeIf { it.isNotBlank() } ?: return null
        val title = readText(reel.optJSONObject("headline")).ifBlank { "YouTube Short" }
        val channelName = readText(reel.optJSONObject("shortBylineText")).ifBlank { "Creador" }
        val thumb = reel.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?.let { arr -> if (arr.length() > 0) arr.getJSONObject(arr.length() - 1).optString("url") else "" }
            .orEmpty()
        return VideoItem(
            title = title,
            channel = channelName,
            channelUrl = "",
            views = readText(reel.optJSONObject("viewCountText")),
            duration = "SHORT",
            thumbnailUrl = normalizeImageUrl(thumb).ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" },
            url = "https://www.youtube.com/shorts/$videoId",
            channelAvatarUrl = ""
        )
    }

    private fun parseShortsLockup(lockup: JSONObject): VideoItem? {
        val videoId = lockup.optJSONObject("onTap")
            ?.optJSONObject("innertubeCommand")
            ?.optJSONObject("reelWatchEndpoint")
            ?.optString("videoId")
            ?.takeIf { it.isNotBlank() }
            ?: return null
        val title = lockup.optJSONObject("overlayMetadata")
            ?.optJSONObject("primaryText")
            ?.optString("content")
            ?.takeIf { it.isNotBlank() }
            ?: "YouTube Short"
        val views = lockup.optJSONObject("overlayMetadata")
            ?.optJSONObject("secondaryText")
            ?.optString("content")
            .orEmpty()
        val sources = lockup.optJSONObject("thumbnailViewModel")
            ?.optJSONObject("thumbnailViewModel")
            ?.optJSONObject("image")
            ?.optJSONArray("sources")
            ?: lockup.optJSONObject("thumbnail")?.optJSONArray("sources")
        val rawThumb = if (sources != null && sources.length() > 0) {
            sources.getJSONObject(sources.length() - 1).optString("url")
        } else ""

        return VideoItem(
            title = title,
            channel = "Creador",
            channelUrl = "",
            views = views,
            duration = "SHORT",
            thumbnailUrl = normalizeImageUrl(rawThumb).ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" },
            url = "https://www.youtube.com/shorts/$videoId",
            channelAvatarUrl = ""
        )
    }

    private fun collectChannelsRecursive(node: Any?, out: MutableList<SubscriptionItem>) {
        if (out.size >= 120) return
        when (node) {
            is JSONObject -> {
                if (node.has("channelRenderer")) {
                    val cr = node.getJSONObject("channelRenderer")
                    val channelId = cr.optString("channelId")
                    val name = readText(cr.optJSONObject("title"))
                    val avatar = cr.optJSONObject("thumbnail")
                        ?.optJSONArray("thumbnails")
                        ?.let { arr -> if (arr.length() > 0) arr.getJSONObject(arr.length() - 1).optString("url") else "" }
                        .orEmpty()
                    val subsText = readText(cr.optJSONObject("subscriberCountText"))
                    if (channelId.isNotBlank() && name.isNotBlank()) {
                        out.add(
                            SubscriptionItem(
                                serviceId = 0,
                                name = name,
                                url = "https://www.youtube.com/channel/$channelId",
                                avatarUrl = normalizeImageUrl(avatar),
                                subscribersText = subsText
                            )
                        )
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    collectChannelsRecursive(node.opt(keys.next()), out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectChannelsRecursive(node.opt(i), out)
                }
            }
        }
    }

    private fun readText(obj: JSONObject?): String {
        if (obj == null) return ""
        if (obj.has("simpleText")) return obj.optString("simpleText")
        val runs = obj.optJSONArray("runs") ?: return ""
        return buildString {
            for (i in 0 until runs.length()) {
                append(runs.optJSONObject(i)?.optString("text").orEmpty())
            }
        }
    }
                                       }
