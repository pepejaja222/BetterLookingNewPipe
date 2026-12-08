package org.schabi.newpipe.ui.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object YouTubeAccountService {

    private const val YT_ORIGIN = "https://www.youtube.com"
    private const val YT_BROWSE_ENDPOINT = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false"
    private const val YT_SEARCH_ENDPOINT = "https://www.youtube.com/youtubei/v1/search?prettyPrint=false"
    private const val YT_REEL_SEQUENCE_ENDPOINT = "https://www.youtube.com/youtubei/v1/reel/reel_watch_sequence?prettyPrint=false"
    private const val YT_LIKE_ENDPOINT = "https://www.youtube.com/youtubei/v1/like/like?prettyPrint=false"
    private const val YT_DISLIKE_ENDPOINT = "https://www.youtube.com/youtubei/v1/like/dislike?prettyPrint=false"
    private const val YT_REMOVELIKE_ENDPOINT = "https://www.youtube.com/youtubei/v1/like/removelike?prettyPrint=false"
    private const val YT_SUBSCRIBE_ENDPOINT = "https://www.youtube.com/youtubei/v1/subscription/subscribe?prettyPrint=false"
    private const val YT_UNSUBSCRIBE_ENDPOINT = "https://www.youtube.com/youtubei/v1/subscription/unsubscribe?prettyPrint=false"
    private const val YT_COMMENT_ENDPOINT = "https://www.youtube.com/youtubei/v1/comment/create_comment?prettyPrint=false"

    private const val WEB_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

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
        val raw = "$timestamp $sapisid $YT_ORIGIN"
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
                .put("clientVersion", "2.20250115.01.00")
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
            val url = URL(endpoint)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 6_000
                readTimeout = 8_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("User-Agent", WEB_USER_AGENT)
                setRequestProperty("Origin", YT_ORIGIN)
                setRequestProperty("Referer", "$YT_ORIGIN/")
                setRequestProperty("X-YouTube-Client-Name", "1")
                setRequestProperty("X-YouTube-Client-Version", "2.20250115.01.00")
                if (hasCookies && account != null) {
                    setRequestProperty("Cookie", account.cookies)
                    buildSapisidHash(account.cookies)?.let { auth ->
                        setRequestProperty("Authorization", auth)
                    }
                }
            }

            conn.outputStream.use { os ->
                os.write(body.toString().toByteArray(Charsets.UTF_8))
            }

            val code = conn.responseCode
            if (code in 200..299) {
                val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                JSONObject(text)
            } else {
                null
            }
        }.getOrNull()
    }

    suspend fun fetchAccountHomeRecommendations(context: Context): List<VideoItem> =
        withContext(Dispatchers.IO) {
            if (!isAccountActive(context)) return@withContext emptyList()
            val payload = JSONObject()
                .put("context", buildClientContext(context))
                .put("browseId", "FEwhat_to_watch")

            val json = postYouTubeApi(context, YT_BROWSE_ENDPOINT, payload) ?: return@withContext emptyList()
            val results = mutableListOf<VideoItem>()
            collectVideosRecursive(json, results, shortsOnly = false)
            results
                .filter { it.url.isNotBlank() && it.title.isNotBlank() && !it.url.contains("/shorts/") }
                .distinctBy { it.url }
        }

    suspend fun fetchShortsFast(context: Context, pageIndex: Int = 0): List<VideoItem> =
        withContext(Dispatchers.IO) {
            val results = mutableListOf<VideoItem>()
            val clientCtx = buildClientContext(context)

            // 1. Secuencia nativa de Shorts (funciona tanto con cuenta como sin cuenta)
            val seqPayload = JSONObject().put("context", clientCtx)
            postYouTubeApi(
                context = context,
                endpoint = YT_REEL_SEQUENCE_ENDPOINT,
                body = seqPayload,
                allowPublicFallback = true
            )?.let { json ->
                collectVideosRecursive(json, results, shortsOnly = true)
            }

            // 2. Búsqueda rápida de Shorts en Innertube si necesitamos más variedad
            if (results.size < 12) {
                val queries = listOf(
                    "#shorts",
                    "shorts viral",
                    "youtube shorts",
                    "shorts español",
                    "shorts humor",
                    "shorts curiosidades"
                )
                val query = queries[pageIndex % queries.size]
                val searchPayload = JSONObject()
                    .put("context", clientCtx)
                    .put("query", query)

                postYouTubeApi(
                    context = context,
                    endpoint = YT_SEARCH_ENDPOINT,
                    body = searchPayload,
                    allowPublicFallback = true
                )?.let { json ->
                    collectVideosRecursive(json, results, shortsOnly = true)
                }
            }

            results
                .filter { it.url.isNotBlank() }
                .distinctBy { it.url }
        }

    suspend fun fetchAccountShorts(context: Context, pageIndex: Int = 0): List<VideoItem> =
        fetchShortsFast(context, pageIndex)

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

    private fun normalizeImageUrl(raw: String): String {
        val clean = raw.trim()
        return when {
            clean.startsWith("//") -> "https:$clean"
            else -> clean
        }
    }

    private fun collectVideosRecursive(
        node: Any?,
        out: MutableList<VideoItem>,
        shortsOnly: Boolean
    ) {
        if (out.size >= 50) return
        when (node) {
            is JSONObject -> {
                if (!shortsOnly) {
                    if (node.has("videoRenderer")) {
                        parseVideoRenderer(node.getJSONObject("videoRenderer"), allowShorts = false)?.let { out.add(it) }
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
                    collectVideosRecursive(node.opt(k), out, shortsOnly)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectVideosRecursive(node.opt(i), out, shortsOnly)
                }
            }
        }
    }

    private fun parseReelWatchEndpoint(ep: JSONObject): VideoItem? {
        val videoId = ep.optString("videoId").takeIf { it.isNotBlank() } ?: return null
        val thumb = ep.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?.let { arr -> if (arr.length() > 0) arr.getJSONObject(arr.length() - 1).optString("url") else "" }
            .orEmpty()
        val finalThumb = normalizeImageUrl(thumb).ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }
        return VideoItem(
            title = "YouTube Short",
            channel = "Creador",
            channelUrl = "",
            views = "",
            duration = "SHORT",
            thumbnailUrl = finalThumb,
            url = "https://www.youtube.com/shorts/$videoId"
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
        val isShortDuration = lengthText.startsWith("0:") || lengthText.startsWith("1:00")

        if (!allowShorts && isShortUrl) return null
        if (allowShorts && !isShortUrl && !isShortDuration) return null

        val title = readText(vr.optJSONObject("title")).ifBlank { return null }
        val ownerObj = vr.optJSONObject("ownerText") ?: vr.optJSONObject("longBylineText")
        val channelName = readText(ownerObj).ifBlank { "YouTube" }
        val browseId = ownerObj?.optJSONArray("runs")
            ?.optJSONObject(0)
            ?.optJSONObject("navigationEndpoint")
            ?.optJSONObject("browseEndpoint")
            ?.optString("browseId")
            .orEmpty()
        val channelUrl = if (browseId.isNotBlank()) "https://www.youtube.com/channel/$browseId" else ""
        val thumb = vr.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?.let { arr -> if (arr.length() > 0) arr.getJSONObject(arr.length() - 1).optString("url") else "" }
            .orEmpty()
        val finalThumb = normalizeImageUrl(thumb).ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }
        val views = readText(vr.optJSONObject("viewCountText"))

        return VideoItem(
            title = title,
            channel = channelName,
            channelUrl = channelUrl,
            views = views,
            duration = if (allowShorts) "SHORT" else lengthText,
            thumbnailUrl = finalThumb,
            url = if (allowShorts) "https://www.youtube.com/shorts/$videoId" else "https://www.youtube.com/watch?v=$videoId"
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

        val browseId = metadata?.optJSONObject("image")
            ?.optJSONObject("decoratedAvatarViewModel")
            ?.optJSONObject("rendererContext")
            ?.optJSONObject("commandContext")
            ?.optJSONObject("onTap")
            ?.optJSONObject("innertubeCommand")
            ?.optJSONObject("browseEndpoint")
            ?.optString("browseId")
            .orEmpty()

        val sources = lockup.optJSONObject("contentImage")
            ?.optJSONObject("thumbnailViewModel")
            ?.optJSONObject("image")
            ?.optJSONArray("sources")
        val rawThumb = if (sources != null && sources.length() > 0) {
            sources.getJSONObject(sources.length() - 1).optString("url")
        } else {
            ""
        }
        val finalThumb = normalizeImageUrl(rawThumb).ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }

        return VideoItem(
            title = title,
            channel = channelName.ifBlank { "YouTube" },
            channelUrl = if (browseId.isNotBlank()) "https://www.youtube.com/channel/$browseId" else "",
            views = viewsText,
            duration = "",
            thumbnailUrl = finalThumb,
            url = "https://www.youtube.com/watch?v=$videoId"
        )
    }

    private fun parseReelItemRenderer(reel: JSONObject): VideoItem? {
        val videoId = reel.optString("videoId").takeIf { it.isNotBlank() } ?: return null
        val title = readText(reel.optJSONObject("headline")).ifBlank { "YouTube Short" }
        val channelName = readText(reel.optJSONObject("shortBylineText")).ifBlank { "Creador" }
        val thumb = reel.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?.let { arr -> if (arr.length() > 0) arr.getJSONObject(arr.length() - 1).optString("url") else "" }
            .orEmpty()
        val finalThumb = normalizeImageUrl(thumb).ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }
        val views = readText(reel.optJSONObject("viewCountText"))
        return VideoItem(
            title = title,
            channel = channelName,
            channelUrl = "",
            views = views,
            duration = "SHORT",
            thumbnailUrl = finalThumb,
            url = "https://www.youtube.com/shorts/$videoId"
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
        } else {
            ""
        }
        val finalThumb = normalizeImageUrl(rawThumb).ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }

        return VideoItem(
            title = title,
            channel = "Creador",
            channelUrl = "",
            views = views,
            duration = "SHORT",
            thumbnailUrl = finalThumb,
            url = "https://www.youtube.com/shorts/$videoId"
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
                    val fullAvatar = normalizeImageUrl(avatar)
                    val subsText = readText(cr.optJSONObject("subscriberCountText"))
                    if (channelId.isNotBlank() && name.isNotBlank()) {
                        out.add(
                            SubscriptionItem(
                                serviceId = 0,
                                name = name,
                                url = "https://www.youtube.com/channel/$channelId",
                                avatarUrl = fullAvatar,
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
