package org.schabi.newpipe.ui.data

import android.content.Context
import android.os.Build
import android.text.Html
import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.database.subscription.SubscriptionEntity
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.local.history.HistoryRecordManager
import org.schabi.newpipe.local.playlist.LocalPlaylistManager
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class VideoItem(
    val title: String,
    val channel: String,
    val channelUrl: String,
    val views: String,
    val duration: String,
    val thumbnailUrl: String,
    val url: String,
    val channelAvatarUrl: String = ""
)

data class VideoQualityOption(
    val label: String,
    val videoUrl: String,
    val audioUrl: String? = null
)

data class AudioTrackOption(
    val id: String,
    val label: String,
    val languageCode: String,
    val url: String,
    val isOriginal: Boolean
)

data class DownloadStreamOption(
    val label: String,
    val extension: String,
    val url: String,
    val isAudio: Boolean
)

data class VideoDetails(
    val title: String,
    val channelName: String,
    val channelUrl: String,
    val channelAvatarUrl: String,
    val viewsText: String,
    val likesText: String,
    val uploadDate: String,
    val description: String,
    val thumbnailUrl: String,
    val url: String,
    val qualities: List<VideoQualityOption>,
    val downloadOptions: List<DownloadStreamOption>,
    val relatedVideos: List<VideoItem>,
    val rawStreamInfo: StreamInfo,
    val audioTracks: List<AudioTrackOption> = emptyList()
)

data class CommentItem(
    val id: String,
    val author: String,
    val avatarUrl: String,
    val text: String,
    val likesText: String,
    val dateText: String
)

data class CommentsPageResult(
    val comments: List<CommentItem>,
    val nextPage: Page?
)

data class ChannelDetails(
    val name: String,
    val url: String,
    val avatarUrl: String,
    val bannerUrl: String,
    val subscribersText: String,
    val description: String,
    val videos: List<VideoItem>
)

data class SubscriptionItem(
    val serviceId: Int,
    val name: String,
    val url: String,
    val avatarUrl: String,
    val subscribersText: String
)

data class PlaylistItem(
    val id: Long,
    val name: String,
    val thumbnailUrl: String = "",
    val streamCount: Long = 0L,
    val isRemote: Boolean = false,
    val remoteBrowseId: String = ""
)

object NewPipeRepository {

    private const val AVATAR_CACHE_PREFS = "channel_avatar_cache_prefs"

    private val streamInfoCache = LruCache<String, StreamInfo>(60)
    private val suggestionCache = LruCache<String, List<String>>(80)
    private val channelAvatarCache = ConcurrentHashMap<String, String>()
    private val avatarPrefetchInFlight = ConcurrentHashMap.newKeySet<String>()
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val blockingExecutor = Executors.newFixedThreadPool(8) { runnable ->
        Thread(runnable, "np-extractor").apply { isDaemon = true }
    }

    @Volatile
    private var trendingNextPage: Page? = null

    internal suspend fun <T> runBlockingWithTimeout(
        timeoutMs: Long,
        block: () -> T
    ): T? = withContext(Dispatchers.IO) {
        val future = blockingExecutor.submit<T?> { runCatching { block() }.getOrNull() }
        try {
            future.get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: Throwable) {
            future.cancel(true)
            null
        }
    }

    fun clearCache() {
        streamInfoCache.evictAll()
        suggestionCache.evictAll()
        trendingNextPage = null
        YouTubeAccountService.resetContinuations()
    }

    fun normalizeYouTubeWatchUrl(rawUrl: String): String {
        if (rawUrl.contains("/shorts/")) {
            val id = rawUrl.substringAfter("/shorts/").substringBefore("?").substringBefore("/")
            if (id.isNotBlank()) return "https://www.youtube.com/watch?v=$id"
        }
        return rawUrl
    }

    fun isShortVideo(item: VideoItem): Boolean {
        if (item.url.contains("/shorts/", ignoreCase = true)) return true
        if (item.duration.equals("SHORT", ignoreCase = true)) return true
        if (item.title.contains("#shorts", ignoreCase = true)) return true
        return false
    }

    private fun applyShortsPolicy(context: Context, list: List<VideoItem>): List<VideoItem> {
        return if (AppPreferences.areShortsEnabled(context)) list else list.filterNot { isShortVideo(it) }
    }

    private fun rememberChannelAvatar(context: Context?, channelUrl: String, avatarUrl: String) {
        val cleanUrl = channelUrl.trim()
        val cleanAvatar = YouTubeAccountService.normalizeImageUrl(avatarUrl)
        if (cleanUrl.isBlank() || cleanAvatar.isBlank()) return
        channelAvatarCache[cleanUrl] = cleanAvatar
        context?.applicationContext
            ?.getSharedPreferences(AVATAR_CACHE_PREFS, Context.MODE_PRIVATE)
            ?.edit()
            ?.putString(cleanUrl, cleanAvatar)
            ?.apply()
    }

    private fun getCachedChannelAvatar(context: Context, channelUrl: String): String {
        val cleanUrl = channelUrl.trim()
        if (cleanUrl.isBlank()) return ""
        channelAvatarCache[cleanUrl]?.let { if (it.isNotBlank()) return it }
        val persisted = context.applicationContext
            .getSharedPreferences(AVATAR_CACHE_PREFS, Context.MODE_PRIVATE)
            .getString(cleanUrl, "")
            .orEmpty()
        if (persisted.isNotBlank()) {
            channelAvatarCache[cleanUrl] = persisted
            return persisted
        }
        return ""
    }

    internal suspend fun enrichWithChannelAvatars(
        context: Context,
        videos: List<VideoItem>
    ): List<VideoItem> = withContext(Dispatchers.IO) {
        if (videos.isEmpty()) return@withContext videos

        val appCtx = context.applicationContext
        val localSubAvatars = runCatching {
            NewPipeDatabase.getInstance(appCtx)
                .subscriptionDAO()
                .getAll()
                .blockingFirst(emptyList())
                .associate { it.url.orEmpty() to YouTubeAccountService.normalizeImageUrl(it.avatarUrl.orEmpty()) }
        }.getOrDefault(emptyMap())

        val enriched = videos.map { v ->
            val current = YouTubeAccountService.normalizeImageUrl(v.channelAvatarUrl)
            if (current.isNotBlank()) {
                rememberChannelAvatar(appCtx, v.channelUrl, current)
                v.copy(channelAvatarUrl = current)
            } else {
                val cached = getCachedChannelAvatar(appCtx, v.channelUrl)
                    .ifBlank { localSubAvatars[v.channelUrl].orEmpty() }
                if (cached.isNotBlank()) {
                    rememberChannelAvatar(appCtx, v.channelUrl, cached)
                    v.copy(channelAvatarUrl = cached)
                } else {
                    v
                }
            }
        }

        val missingChannels = enriched
            .filter { it.channelAvatarUrl.isBlank() && it.channelUrl.isNotBlank() }
            .map { it.channelUrl }
            .distinct()
            .take(4)

        if (missingChannels.isNotEmpty()) {
            backgroundScope.launch {
                missingChannels.forEach { chUrl ->
                    if (avatarPrefetchInFlight.add(chUrl)) {
                        try {
                            val avatar = runBlockingWithTimeout(2_500L) {
                                YouTubeAccountService.fetchChannelAvatarFast(appCtx, chUrl)
                            }.orEmpty()
                            if (avatar.isNotBlank()) {
                                rememberChannelAvatar(appCtx, chUrl, avatar)
                            }
                        } finally {
                            avatarPrefetchInFlight.remove(chUrl)
                        }
                    }
                }
            }
        }

        enriched
    }

    private suspend fun <T> withAutoRetry(
        attempts: Int = 2,
        initialDelayMs: Long = 250L,
        block: suspend () -> T
    ): Result<T> {
        var lastError: Throwable? = null
        var waitMs = initialDelayMs
        repeat(attempts) { idx ->
            val res = runCatching { block() }
            if (res.isSuccess) return res
            lastError = res.exceptionOrNull()
            if (idx < attempts - 1) {
                delay(waitMs)
                waitMs = (waitMs * 1.4).toLong()
            }
        }
        return Result.failure(lastError ?: IllegalStateException("No se pudo conectar con YouTube"))
    }

    private fun fetchStreamInfoCached(videoUrl: String): StreamInfo {
        val watchUrl = normalizeYouTubeWatchUrl(videoUrl)
        streamInfoCache.get(watchUrl)?.let { return it }
        val info = StreamInfo.getInfo(ServiceList.YouTube, watchUrl)
        streamInfoCache.put(watchUrl, info)
        return info
    }

    suspend fun prefetchVideoDetails(videoUrl: String) = withContext(Dispatchers.IO) {
        if (videoUrl.isBlank()) return@withContext
        runBlockingWithTimeout(6_000L) { fetchStreamInfoCached(videoUrl) }
    }

    suspend fun getSearchSuggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2) return@withContext emptyList()
        val cacheKey = clean.lowercase(Locale.ROOT)
        suggestionCache.get(cacheKey)?.let { return@withContext it }

        val suggestions = runBlockingWithTimeout(2_500L) {
            ServiceList.YouTube.suggestionExtractor.suggestionList(clean)
        }.orEmpty()

        if (suggestions.isNotEmpty()) suggestionCache.put(cacheKey, suggestions)
        suggestions
    }

    suspend fun loadTrending(resetPage: Boolean = true): Result<List<VideoItem>> =
        withContext(Dispatchers.IO) {
            withAutoRetry {
                runBlockingWithTimeout(9_000L) {
                    val extractor = ServiceList.YouTube.kioskList.defaultKioskExtractor
                    if (resetPage || trendingNextPage == null) {
                        extractor.fetchPage()
                        val page = extractor.initialPage
                        trendingNextPage = page.nextPage
                        page.items.filterIsInstance<StreamInfoItem>().map { it.toVideoItem() }
                    } else {
                        val more = extractor.getPage(trendingNextPage)
                        trendingNextPage = more.nextPage
                        more.items.filterIsInstance<StreamInfoItem>().map { it.toVideoItem() }
                    }
                } ?: throw IllegalStateException("Tiempo de espera agotado al cargar tendencias")
            }
        }

    suspend fun loadPersonalizedFeedPage(
        context: Context,
        pageIndex: Int,
        existingUrls: Set<String>
    ): Result<List<VideoItem>> = withContext(Dispatchers.IO) {
        runCatching {
            AppPreferences.syncExtractorLocalization(context)

            val rawVideos = if (!AppPreferences.isPersonalizedFeedEnabled(context)) {
                loadTrending(resetPage = pageIndex == 0)
                    .getOrDefault(emptyList())
                    .filterNot { isShortVideo(it) || it.url in existingUrls }
                    .filter { LocalRecommendationEngine.isLanguageScriptAllowed(context, it.title) }
                    .distinctBy { it.url }
            } else {
                var result: List<VideoItem> = emptyList()
                if (YouTubeAccountService.isAccountActive(context)) {
                    val googleRecs = withTimeoutOrNull(9_000L) {
                        YouTubeAccountService.fetchAccountHomeRecommendations(context, pageIndex)
                    }.orEmpty()
                        .filterNot { isShortVideo(it) || it.url in existingUrls }
                        .distinctBy { it.url }

                    if (googleRecs.isNotEmpty()) {
                        result = googleRecs
                    }
                }
                if (result.size < 6) {
                    val existingPlusGoogle = existingUrls + result.map { it.url }
                    val localRecs = LocalRecommendationEngine.generatePersonalizedPage(
                        context = context,
                        pageIndex = pageIndex,
                        existingUrls = existingPlusGoogle
                    )
                    result = (result + localRecs).distinctBy { it.url }
                }
                result
            }

            enrichWithChannelAvatars(context, rawVideos)
        }
    }

    suspend fun loadShortsFeedPage(
        context: Context,
        pageIndex: Int,
        existingUrls: Set<String>
    ): Result<List<VideoItem>> = withContext(Dispatchers.IO) {
        runCatching {
            AppPreferences.syncExtractorLocalization(context)
            val personalized = AppPreferences.isPersonalizedFeedEnabled(context)
            val isGoogle = YouTubeAccountService.isAccountActive(context)

            val collected = coroutineScope {
                val fastDeferred = async {
                    withTimeoutOrNull(8_000L) {
                        YouTubeAccountService.fetchShortsFast(context, pageIndex)
                    }.orEmpty()
                }
                val localAlgoDeferred = async {
                    if (personalized && !isGoogle) {
                        withTimeoutOrNull(8_000L) {
                            LocalRecommendationEngine.generatePersonalizedShortsPage(context, pageIndex, existingUrls)
                        }.orEmpty()
                    } else emptyList()
                }

                if (personalized && !isGoogle) {
                    localAlgoDeferred.await() + fastDeferred.await()
                } else {
                    fastDeferred.await() + localAlgoDeferred.await()
                }
            }

            var filtered = collected
                .filter {
                    it.url.isNotBlank() &&
                        it.url !in existingUrls &&
                        LocalRecommendationEngine.isLanguageScriptAllowed(context, it.title, allowNonLatinOverride = isGoogle)
                }
                .distinctBy { it.url }

            if (filtered.size < 4) {
                val fallback = LocalRecommendationEngine.generatePersonalizedShortsPage(
                    context = context,
                    pageIndex = pageIndex,
                    existingUrls = existingUrls + filtered.map { it.url }
                )
                filtered = (filtered + fallback)
                    .filter { it.url.isNotBlank() && it.url !in existingUrls }
                    .distinctBy { it.url }
            }

            filtered
        }
    }

    suspend fun searchVideos(query: String, context: Context? = null): Result<List<VideoItem>> =
        withContext(Dispatchers.IO) {
            if (context != null) {
                AppPreferences.syncExtractorLocalization(context)
                LocalRecommendationEngine.recordSearchTopic(context, query)
            }
            withAutoRetry {
                val raw = runBlockingWithTimeout(9_000L) {
                    val extractor = ServiceList.YouTube.getSearchExtractor(query)
                    extractor.fetchPage()
                    extractor.initialPage.items
                        .filterIsInstance<StreamInfoItem>()
                        .map { it.toVideoItem() }
                } ?: throw IllegalStateException("Tiempo de espera agotado en la búsqueda")

                val filtered = if (context != null) applyShortsPolicy(context, raw) else raw
                if (context != null) enrichWithChannelAvatars(context, filtered) else filtered
            }
        }

    suspend fun getStreamInfo(videoUrl: String): Result<StreamInfo> = withContext(Dispatchers.IO) {
        withAutoRetry { fetchStreamInfoCached(videoUrl) }
    }

    /**
     * Agrupa todas las pistas de audio por idioma/tipo y las ordena priorizando siempre:
     * 1) Pista Original en el idioma del usuario
     * 2) Pista Original del vídeo (evita doblajes automáticos en árabe/otros idiomas)
     * 3) Doblaje en el idioma del usuario
     * 4) Pista sin metadatos (vídeos estándar de un solo idioma)
     * 5) Inglés como respaldo y resto de doblajes al final
     */
    private fun buildAudioTrackOptions(
        info: StreamInfo,
        context: Context?
    ): List<AudioTrackOption> {
        val validStreams = info.audioStreams.filter { it.content.isNotBlank() }
        if (validStreams.isEmpty()) return emptyList()

        val displayLocale = Locale.getDefault()
        val preferredLang = context
            ?.let { AppPreferences.getContentLanguage(it).trim().lowercase(Locale.ROOT) }
            ?.takeIf { it.isNotBlank() }
            ?: displayLocale.language.lowercase(Locale.ROOT).ifBlank { "es" }

        fun isOriginalStream(stream: AudioStream): Boolean {
            val name = stream.audioTrackName.orEmpty()
            return stream.audioTrackType == AudioTrackType.ORIGINAL ||
                name.contains("original", ignoreCase = true)
        }

        fun isDescriptiveStream(stream: AudioStream): Boolean {
            val name = stream.audioTrackName.orEmpty()
            return stream.audioTrackType == AudioTrackType.DESCRIPTIVE ||
                name.contains("descriptive", ignoreCase = true) ||
                name.contains("audiodescrip", ignoreCase = true)
        }

        fun streamLangCode(stream: AudioStream): String =
            stream.audioLocale?.language?.trim()?.lowercase(Locale.ROOT).orEmpty()

        fun streamGroupKey(stream: AudioStream): String {
            val lang = streamLangCode(stream)
            val orig = isOriginalStream(stream)
            val desc = isDescriptiveStream(stream)
            val cleanName = stream.audioTrackName.orEmpty().trim().lowercase(Locale.ROOT)
            return if (lang.isNotBlank()) {
                "$lang|$orig|$desc"
            } else {
                "nolang|$orig|$desc|$cleanName"
            }
        }

        fun buildLabel(stream: AudioStream): String {
            val orig = isOriginalStream(stream)
            val desc = isDescriptiveStream(stream)
            val localeName = stream.audioLocale
                ?.getDisplayName(displayLocale)
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(displayLocale) else ch.toString()
                }
            val rawName = stream.audioTrackName.orEmpty().trim()
            val base = localeName ?: rawName.ifBlank { "Original" }

            return when {
                orig && !base.contains("original", ignoreCase = true) -> "$base (Original)"
                desc && !base.contains("descrip", ignoreCase = true) -> "$base (Audiodescripción)"
                else -> base
            }
        }

        fun scoreStream(stream: AudioStream): Double {
            val lang = streamLangCode(stream)
            val orig = isOriginalStream(stream)
            val desc = isDescriptiveStream(stream)
            val baseScore = when {
                orig && lang == preferredLang -> 1000.0
                orig -> 900.0
                lang == preferredLang && !desc -> 800.0
                lang.isBlank() && !desc && stream.audioTrackType == null -> 750.0
                lang == "en" && !desc -> 400.0
                !desc -> 100.0
                else -> -200.0
            }
            return baseScore + (stream.averageBitrate.coerceAtLeast(0) / 10_000.0)
        }

        return validStreams
            .groupBy { streamGroupKey(it) }
            .values
            .mapNotNull { group -> group.maxByOrNull { it.averageBitrate } }
            .sortedByDescending { scoreStream(it) }
            .map { stream ->
                AudioTrackOption(
                    id = streamGroupKey(stream),
                    label = buildLabel(stream),
                    languageCode = streamLangCode(stream),
                    url = stream.content,
                    isOriginal = isOriginalStream(stream)
                )
            }
            .distinctBy { it.label }
    }

    suspend fun loadVideoDetails(videoUrl: String, context: Context? = null): Result<VideoDetails> =
        withContext(Dispatchers.IO) {
            if (context != null) AppPreferences.syncExtractorLocalization(context)
            withAutoRetry {
                val info = fetchStreamInfoCached(videoUrl)
                val channelAvatar = YouTubeAccountService.normalizeImageUrl(
                    info.uploaderAvatars.lastOrNull()?.url.orEmpty()
                )
                rememberChannelAvatar(context, info.uploaderUrl.orEmpty(), channelAvatar)

                val audioTracks = buildAudioTrackOptions(info, context)
                val bestAudioUrl = audioTracks.firstOrNull()?.url
                val hasMultiAudio = audioTracks.size > 1

                val qualitiesMap = linkedMapOf<Int, VideoQualityOption>()
                val downloadOptions = mutableListOf<DownloadStreamOption>()

                // Si el vídeo tiene múltiples pistas de audio, priorizar videoOnly + pista seleccionada
                // para que cambiar de idioma funcione en todas las resoluciones (360p..4K)
                if (hasMultiAudio && bestAudioUrl != null) {
                    info.videoOnlyStreams
                        .filter { it.content.isNotBlank() }
                        .distinctBy { it.resolution }
                        .sortedByDescending { parseResolution(it.resolution) }
                        .forEach { stream ->
                            val resNum = parseResolution(stream.resolution)
                            val label = if (resNum >= 720) "${stream.resolution} HD" else stream.resolution
                            qualitiesMap.putIfAbsent(
                                resNum,
                                VideoQualityOption(label, stream.content, bestAudioUrl)
                            )
                        }
                }

                // Streams progresivos (video + audio integrado)
                info.videoStreams
                    .filter { it.content.isNotBlank() }
                    .distinctBy { it.resolution }
                    .sortedByDescending { parseResolution(it.resolution) }
                    .forEach { stream ->
                        val resNum = parseResolution(stream.resolution)
                        qualitiesMap.putIfAbsent(
                            resNum,
                            VideoQualityOption(stream.resolution, stream.content, null)
                        )
                        val ext = stream.format?.suffix?.lowercase(Locale.US) ?: "mp4"
                        downloadOptions.add(
                            DownloadStreamOption(
                                label = "Video ${stream.resolution} (${ext.uppercase(Locale.US)})",
                                extension = ext,
                                url = stream.content,
                                isAudio = false
                            )
                        )
                    }

                // Streams HD/FullHD/4K (videoOnly + mejor audio elegido) si no se añadieron antes
                if (!hasMultiAudio && bestAudioUrl != null) {
                    info.videoOnlyStreams
                        .filter { it.content.isNotBlank() }
                        .distinctBy { it.resolution }
                        .sortedByDescending { parseResolution(it.resolution) }
                        .forEach { stream ->
                            val resNum = parseResolution(stream.resolution)
                            if (!qualitiesMap.containsKey(resNum)) {
                                val label = if (resNum >= 720) "${stream.resolution} HD" else stream.resolution
                                qualitiesMap[resNum] = VideoQualityOption(label, stream.content, bestAudioUrl)
                            }
                        }
                }

                val qualities = qualitiesMap.entries
                    .sortedByDescending { it.key }
                    .map { it.value }

                // Descargas de audio ordenadas respetando primero el idioma original/preferido
                if (hasMultiAudio) {
                    audioTracks.forEach { track ->
                        downloadOptions.add(
                            DownloadStreamOption(
                                label = "Audio · ${track.label}",
                                extension = "m4a",
                                url = track.url,
                                isAudio = true
                            )
                        )
                    }
                } else {
                    info.audioStreams
                        .filter { it.content.isNotBlank() }
                        .sortedByDescending { it.averageBitrate }
                        .forEach { stream ->
                            val ext = stream.format?.suffix?.lowercase(Locale.US) ?: "m4a"
                            val kbps = if (stream.averageBitrate > 0) "${stream.averageBitrate} kbps" else "Alta calidad"
                            downloadOptions.add(
                                DownloadStreamOption(
                                    label = "Audio ${ext.uppercase(Locale.US)} ($kbps)",
                                    extension = ext,
                                    url = stream.content,
                                    isAudio = true
                                )
                            )
                        }
                }

                val rawRelated = info.relatedItems
                    .filterIsInstance<StreamInfoItem>()
                    .map { it.toVideoItem() }
                val filteredRelated = if (context != null) applyShortsPolicy(context, rawRelated) else rawRelated

                VideoDetails(
                    title = info.name ?: "Sin título",
                    channelName = info.uploaderName ?: "Canal desconocido",
                    channelUrl = info.uploaderUrl.orEmpty(),
                    channelAvatarUrl = channelAvatar,
                    viewsText = formatViews(info.viewCount),
                    likesText = formatCount(info.likeCount),
                    uploadDate = info.textualUploadDate.orEmpty(),
                    description = cleanHtml(info.description?.content),
                    thumbnailUrl = YouTubeAccountService.normalizeImageUrl(info.thumbnails.lastOrNull()?.url.orEmpty()),
                    url = info.url ?: videoUrl,
                    qualities = qualities,
                    downloadOptions = downloadOptions,
                    relatedVideos = filteredRelated,
                    rawStreamInfo = info,
                    audioTracks = audioTracks
                )
            }
        }

    suspend fun loadComments(videoUrl: String): Result<CommentsPageResult> = withContext(Dispatchers.IO) {
        withAutoRetry {
            val watchUrl = normalizeYouTubeWatchUrl(videoUrl)
            val commentsInfo = CommentsInfo.getInfo(ServiceList.YouTube, watchUrl)
            val items = commentsInfo.relatedItems
                .filterIsInstance<CommentsInfoItem>()
                .mapIndexed { idx, item -> item.toCommentItem("p0_$idx") }
            CommentsPageResult(items, commentsInfo.nextPage)
        }
    }

    suspend fun loadMoreComments(videoUrl: String, page: Page): Result<CommentsPageResult> =
        withContext(Dispatchers.IO) {
            withAutoRetry {
                val watchUrl = normalizeYouTubeWatchUrl(videoUrl)
                val more = CommentsInfo.getMoreItems(ServiceList.YouTube, watchUrl, page)
                val items = more.items
                    .filterIsInstance<CommentsInfoItem>()
                    .mapIndexed { idx, item -> item.toCommentItem("p_${page.hashCode()}_$idx") }
                CommentsPageResult(items, more.nextPage)
            }
        }

    suspend fun markVideoAsWatched(context: Context, videoUrl: String, watchedSeconds: Long = 10L): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (YouTubeAccountService.isAccountActive(context)) {
                    YouTubeAccountService.reportPlaybackToGoogleHistory(context, videoUrl, watchedSeconds)
                }
                if (AppPreferences.getBoolean(context, "enable_watch_history_key", true)) {
                    val info = fetchStreamInfoCached(videoUrl)
                    HistoryRecordManager(context).onViewed(info).blockingGet()
                }
                Unit
            }
        }

    suspend fun clearWatchHistory(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            NewPipeDatabase.getInstance(context).streamHistoryDAO().deleteAll()
            Unit
        }
    }

    suspend fun clearSearchHistory(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            NewPipeDatabase.getInstance(context).searchHistoryDAO().deleteAll()
            Unit
        }
    }

    suspend fun addVideoToPlaylist(
        context: Context,
        playlistId: Long,
        videoUrl: String,
        remoteBrowseId: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (remoteBrowseId.isNotBlank() && YouTubeAccountService.isAccountActive(context)) {
                YouTubeAccountService.addVideoToAccountPlaylist(context, remoteBrowseId, videoUrl)
            } else {
                val info = fetchStreamInfoCached(videoUrl)
                val manager = LocalPlaylistManager(NewPipeDatabase.getInstance(context))
                manager.appendToPlaylist(playlistId, listOf(StreamEntity(info))).blockingGet()
            }
            Unit
        }
    }

    suspend fun createPlaylistWithVideo(
        context: Context,
        playlistName: String,
        videoUrl: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val info = fetchStreamInfoCached(videoUrl)
            val manager = LocalPlaylistManager(NewPipeDatabase.getInstance(context))
            manager.createPlaylist(playlistName, listOf(StreamEntity(info))).blockingGet()
            Unit
        }
    }

    suspend fun loadChannel(channelUrl: String, context: Context? = null): Result<ChannelDetails> =
        withContext(Dispatchers.IO) {
            if (context != null) AppPreferences.syncExtractorLocalization(context)
            withAutoRetry {
                val info = ChannelInfo.getInfo(ServiceList.YouTube, channelUrl)
                val avatar = YouTubeAccountService.normalizeImageUrl(info.avatars.lastOrNull()?.url.orEmpty())
                rememberChannelAvatar(context, info.url ?: channelUrl, avatar)

                val rawVideos = info.tabs.firstOrNull()?.let { firstTab ->
                    runCatching {
                        ChannelTabInfo.getInfo(ServiceList.YouTube, firstTab)
                            .relatedItems
                            .filterIsInstance<StreamInfoItem>()
                            .map { it.toVideoItem(fallbackAvatar = avatar) }
                    }.getOrDefault(emptyList())
                }.orEmpty()
                val videos = if (context != null) applyShortsPolicy(context, rawVideos) else rawVideos

                ChannelDetails(
                    name = info.name ?: "Canal",
                    url = info.url ?: channelUrl,
                    avatarUrl = avatar,
                    bannerUrl = YouTubeAccountService.normalizeImageUrl(info.banners.lastOrNull()?.url.orEmpty()),
                    subscribersText = formatSubscribers(info.subscriberCount),
                    description = cleanHtml(info.description),
                    videos = videos
                )
            }
        }

    suspend fun getSubscriptions(context: Context): Result<List<SubscriptionItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val dao = NewPipeDatabase.getInstance(context).subscriptionDAO()
                val localSubs = dao.getAll().blockingFirst(emptyList()).map { entity ->
                    val avatar = YouTubeAccountService.normalizeImageUrl(entity.avatarUrl.orEmpty())
                    rememberChannelAvatar(context, entity.url.orEmpty(), avatar)
                    SubscriptionItem(
                        serviceId = entity.serviceId,
                        name = entity.name ?: "Canal",
                        url = entity.url.orEmpty(),
                        avatarUrl = avatar,
                        subscribersText = formatSubscribers(entity.subscriberCount ?: -1L)
                    )
                }
                val remoteSubs = if (YouTubeAccountService.isAccountActive(context)) {
                    withTimeoutOrNull(7_000L) {
                        YouTubeAccountService.fetchAccountSubscriptions(context)
                    }.orEmpty().also { list ->
                        list.forEach { rememberChannelAvatar(context, it.url, it.avatarUrl) }
                    }
                } else emptyList()

                (remoteSubs + localSubs).distinctBy { it.url }
            }
        }

    suspend fun loadSubscriptionsFeedPage(
        context: Context,
        pageIndex: Int,
        existingUrls: Set<String>
    ): Result<Pair<List<SubscriptionItem>, List<VideoItem>>> = withContext(Dispatchers.IO) {
        runCatching {
            AppPreferences.syncExtractorLocalization(context)
            val subs = getSubscriptions(context).getOrDefault(emptyList())
            if (subs.isEmpty()) return@runCatching Pair(emptyList(), emptyList())

            val batchSize = 5
            val startIdx = pageIndex * batchSize
            if (startIdx >= subs.size) {
                return@runCatching Pair(subs, emptyList())
            }

            val endIdx = minOf(startIdx + batchSize, subs.size)
            val batch = subs.subList(startIdx, endIdx)

            val feedVideos = coroutineScope {
                batch.filter { it.url.isNotBlank() }.map { sub ->
                    async {
                        runBlockingWithTimeout(7_000L) {
                            val info = ChannelInfo.getInfo(ServiceList.YouTube, sub.url)
                            val chAvatar = YouTubeAccountService.normalizeImageUrl(
                                info.avatars.lastOrNull()?.url.orEmpty().ifBlank { sub.avatarUrl }
                            )
                            rememberChannelAvatar(context, sub.url, chAvatar)
                            val tab = info.tabs.firstOrNull() ?: return@runBlockingWithTimeout emptyList()
                            ChannelTabInfo.getInfo(ServiceList.YouTube, tab)
                                .relatedItems
                                .filterIsInstance<StreamInfoItem>()
                                .map { it.toVideoItem(fallbackAvatar = chAvatar) }
                                .filterNot { it.url in existingUrls }
                                .take(5)
                        }.orEmpty()
                    }
                }.awaitAll().flatten()
            }

            Pair(subs, applyShortsPolicy(context, feedVideos.distinctBy { it.url }))
        }
    }

    suspend fun isSubscribed(context: Context, channelUrl: String): Boolean =
        withContext(Dispatchers.IO) {
            if (channelUrl.isBlank()) return@withContext false
            val localMatch = runCatching {
                val dao = NewPipeDatabase.getInstance(context).subscriptionDAO()
                dao.getSubscription(ServiceList.YouTube.serviceId, channelUrl).blockingGet() != null
            }.getOrDefault(false)
            if (localMatch) return@withContext true

            if (YouTubeAccountService.isAccountActive(context)) {
                return@withContext withTimeoutOrNull(4_500L) {
                    YouTubeAccountService.fetchAccountSubscriptions(context).any { it.url == channelUrl }
                } ?: false
            }
            false
        }

    suspend fun toggleSubscription(
        context: Context,
        channelName: String,
        channelUrl: String,
        channelAvatarUrl: String
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val dao = NewPipeDatabase.getInstance(context).subscriptionDAO()
            val existing = dao.getSubscription(ServiceList.YouTube.serviceId, channelUrl).blockingGet()
            val nowSubscribed = if (existing != null) {
                dao.delete(existing)
                false
            } else {
                dao.insert(
                    SubscriptionEntity().apply {
                        serviceId = ServiceList.YouTube.serviceId
                        url = channelUrl
                        name = channelName
                        avatarUrl = channelAvatarUrl.ifBlank { null }
                    }
                )
                true
            }
            if (YouTubeAccountService.isAccountActive(context)) {
                YouTubeAccountService.subscribeChannelWithAccount(context, channelUrl, nowSubscribed)
            }
            nowSubscribed
        }
    }

    suspend fun getHistory(context: Context): Result<List<VideoItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val local = NewPipeDatabase.getInstance(context)
                .streamHistoryDAO().history.blockingFirst(mutableListOf())
                .map { it.toStreamInfoItem().toVideoItem() }
            val remote = if (YouTubeAccountService.isAccountActive(context)) {
                withTimeoutOrNull(7_000L) { YouTubeAccountService.fetchAccountHistory(context) }.orEmpty()
            } else emptyList()
            (remote + local).distinctBy { it.url }
        }
    }

    suspend fun getPlaylists(context: Context): Result<List<PlaylistItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val db = NewPipeDatabase.getInstance(context)
            val local = db.playlistDAO().getAll().blockingFirst(emptyList()).map { entity ->
                val streams = runCatching {
                    db.playlistStreamDAO().getOrderedStreamsOf(entity.uid).blockingFirst(mutableListOf())
                }.getOrDefault(emptyList())
                val firstThumb = YouTubeAccountService.normalizeImageUrl(
                    streams.firstOrNull()?.toStreamInfoItem()?.thumbnails?.lastOrNull()?.url.orEmpty()
                )
                PlaylistItem(
                    id = entity.uid,
                    name = entity.name ?: "Lista sin nombre",
                    thumbnailUrl = firstThumb,
                    streamCount = streams.size.toLong(),
                    isRemote = false
                )
            }
            val remote = if (YouTubeAccountService.isAccountActive(context)) {
                withTimeoutOrNull(7_000L) { YouTubeAccountService.fetchAccountPlaylists(context) }.orEmpty()
            } else emptyList()

            remote + local
        }
    }

    suspend fun getPlaylistVideos(
        context: Context,
        playlistId: Long,
        remoteBrowseId: String = ""
    ): Result<List<VideoItem>> = withContext(Dispatchers.IO) {
        runCatching {
            if (remoteBrowseId.isNotBlank() && YouTubeAccountService.isAccountActive(context)) {
                YouTubeAccountService.fetchAccountPlaylistVideos(context, remoteBrowseId)
            } else {
                NewPipeDatabase.getInstance(context)
                    .playlistStreamDAO().getOrderedStreamsOf(playlistId).blockingFirst(mutableListOf())
                    .map { it.toStreamInfoItem().toVideoItem() }
            }
        }
    }

    private fun CommentsInfoItem.toCommentItem(fallbackKey: String): CommentItem = CommentItem(
        id = "${commentId.ifBlank { fallbackKey }}_${(uploaderName ?: "u").hashCode()}",
        author = uploaderName ?: "Usuario",
        avatarUrl = YouTubeAccountService.normalizeImageUrl(uploaderAvatars.lastOrNull()?.url.orEmpty()),
        text = cleanHtml(commentText?.content),
        likesText = formatCount(likeCount.toLong()),
        dateText = textualUploadDate.orEmpty()
    )

    private fun StreamInfoItem.toVideoItem(fallbackAvatar: String = ""): VideoItem {
        val bestThumb = YouTubeAccountService.normalizeImageUrl(
            thumbnails.firstOrNull { it.width in 320..640 }?.url
                ?: thumbnails.lastOrNull()?.url.orEmpty()
        )
        val avatar = YouTubeAccountService.normalizeImageUrl(
            uploaderAvatars.lastOrNull()?.url.orEmpty().ifBlank { fallbackAvatar }
        )
        return VideoItem(
            title = name ?: "Sin título",
            channel = uploaderName ?: "Canal desconocido",
            channelUrl = uploaderUrl.orEmpty(),
            views = formatViews(viewCount),
            duration = formatDuration(duration, streamType),
            thumbnailUrl = bestThumb,
            url = url.orEmpty(),
            channelAvatarUrl = avatar
        )
    }

    private fun parseResolution(res: String): Int = res.takeWhile { it.isDigit() }.toIntOrNull() ?: 0

    private fun cleanHtml(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Html.fromHtml(raw, Html.FROM_HTML_MODE_COMPACT).toString().trim()
        } else {
            @Suppress("DEPRECATION")
            Html.fromHtml(raw).toString().trim()
        }
    }

    private fun formatDuration(seconds: Long, streamType: StreamType? = null): String {
        if (streamType == StreamType.LIVE_STREAM || streamType == StreamType.AUDIO_LIVE_STREAM) {
            return "EN VIVO"
        }
        if (seconds <= 0) return ""
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }

    private fun formatViews(views: Long): String = when {
        views < 0 -> ""
        views >= 1_000_000 -> String.format(Locale.US, "%.1fM vistas", views / 1_000_000.0)
        views >= 1_000 -> String.format(Locale.US, "%.1fk vistas", views / 1_000.0)
        else -> "$views vistas"
    }

    private fun formatCount(count: Long): String = when {
        count < 0 -> ""
        count >= 1_000_000 -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
        count >= 1_000 -> String.format(Locale.US, "%.1fk", count / 1_000.0)
        else -> count.toString()
    }

    private fun formatSubscribers(count: Long): String = when {
        count < 0 -> ""
        count >= 1_000_000 -> String.format(Locale.US, "%.2fM suscriptores", count / 1_000_000.0)
        count >= 1_000 -> String.format(Locale.US, "%.1fk suscriptores", count / 1_000.0)
        else -> "$count suscriptores"
    }
}
