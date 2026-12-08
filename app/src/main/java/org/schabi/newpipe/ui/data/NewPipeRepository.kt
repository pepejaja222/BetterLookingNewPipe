package org.schabi.newpipe.ui.data

import android.content.Context
import android.os.Build
import android.text.Html
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.database.subscription.SubscriptionEntity
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.local.history.HistoryRecordManager
import org.schabi.newpipe.local.playlist.LocalPlaylistManager
import java.util.Locale

data class VideoItem(
    val title: String,
    val channel: String,
    val channelUrl: String,
    val views: String,
    val duration: String,
    val thumbnailUrl: String,
    val url: String
)

data class VideoQualityOption(
    val label: String,
    val videoUrl: String,
    val audioUrl: String? = null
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
    val rawStreamInfo: StreamInfo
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
    val name: String
)

object NewPipeRepository {

    private val streamInfoCache = LruCache<String, StreamInfo>(40)
    @Volatile
    private var trendingNextPage: Page? = null

    fun clearCache() {
        streamInfoCache.evictAll()
        trendingNextPage = null
    }

    fun isShortVideo(item: VideoItem): Boolean {
        if (item.url.contains("/shorts/", ignoreCase = true)) return true
        if (item.duration.equals("SHORT", ignoreCase = true)) return true
        if (item.title.contains("#shorts", ignoreCase = true)) return true
        return false
    }

    private fun applyShortsPolicy(context: Context, list: List<VideoItem>): List<VideoItem> {
        return if (AppPreferences.areShortsEnabled(context)) {
            list
        } else {
            list.filterNot { isShortVideo(it) }
        }
    }

    private suspend fun <T> withAutoRetry(
        attempts: Int = 3,
        initialDelayMs: Long = 300L,
        block: suspend () -> T
    ): Result<T> {
        var lastError: Throwable? = null
        var waitMs = initialDelayMs
        repeat(attempts) { idx ->
            val attemptResult = runCatching { block() }
            if (attemptResult.isSuccess) return attemptResult
            lastError = attemptResult.exceptionOrNull()
            if (idx < attempts - 1) {
                delay(waitMs)
                waitMs = (waitMs * 1.6).toLong()
            }
        }
        return Result.failure(lastError ?: IllegalStateException("No se pudo conectar con YouTube"))
    }

    private fun fetchStreamInfoCached(videoUrl: String): StreamInfo {
        streamInfoCache.get(videoUrl)?.let { return it }
        val info = StreamInfo.getInfo(ServiceList.YouTube, videoUrl)
        streamInfoCache.put(videoUrl, info)
        return info
    }

    suspend fun loadTrending(resetPage: Boolean = true): Result<List<VideoItem>> =
        withContext(Dispatchers.IO) {
            withAutoRetry {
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
            }
        }

    suspend fun loadPersonalizedFeedPage(
        context: Context,
        pageIndex: Int,
        existingUrls: Set<String>
    ): Result<List<VideoItem>> = withContext(Dispatchers.IO) {
        withAutoRetry(attempts = 3) {
            // 1. Si hay cuenta de Google iniciada, cargar las recomendaciones reales de inicio
            val googleRecs = if (pageIndex == 0 && YouTubeAccountService.isAccountActive(context)) {
                YouTubeAccountService.fetchAccountHomeRecommendations(context)
                    .filterNot { isShortVideo(it) || it.url in existingUrls }
            } else {
                emptyList()
            }

            if (googleRecs.size >= 8) {
                return@withAutoRetry googleRecs.distinctBy { it.url }
            }

            val subs = getSubscriptions(context).getOrDefault(emptyList())
            val history = getHistory(context).getOrDefault(emptyList())

            if (googleRecs.isEmpty() && subs.isEmpty() && history.isEmpty()) {
                val trending = loadTrending(resetPage = pageIndex == 0).getOrThrow()
                return@withAutoRetry trending
                    .filterNot { isShortVideo(it) || it.url in existingUrls }
                    .distinctBy { it.url }
            }

            val subVideos = mutableListOf<VideoItem>()
            if (subs.isNotEmpty()) {
                val batchSize = 4
                val startIdx = (pageIndex * batchSize) % subs.size
                val selectedSubs = (0 until minOf(batchSize, subs.size)).map { offset ->
                    subs[(startIdx + offset) % subs.size]
                }
                selectedSubs.forEach { sub ->
                    if (sub.url.isNotBlank()) {
                        runCatching {
                            val info = ChannelInfo.getInfo(ServiceList.YouTube, sub.url)
                            val tab = info.tabs.firstOrNull() ?: return@runCatching
                            val tabInfo = ChannelTabInfo.getInfo(ServiceList.YouTube, tab)
                            val items = tabInfo.relatedItems
                                .filterIsInstance<StreamInfoItem>()
                                .map { it.toVideoItem() }
                                .filterNot { isShortVideo(it) || it.url in existingUrls }
                                .take(4)
                            subVideos.addAll(items)
                        }
                    }
                }
            }

            val relatedVideos = mutableListOf<VideoItem>()
            val seedPool = if (pageIndex == 0) {
                (googleRecs.take(2).map { it.url } + history.take(4).map { it.url }).distinct().take(3)
            } else {
                val deeperHistory = history.drop(pageIndex * 2).take(2).map { it.url }
                val fromCurrentFeed = existingUrls.toList().shuffled().take(2)
                (deeperHistory + fromCurrentFeed).distinct().take(3)
            }

            seedPool.forEach { seedUrl ->
                if (seedUrl.isNotBlank()) {
                    runCatching {
                        val info = fetchStreamInfoCached(seedUrl)
                        val items = info.relatedItems
                            .filterIsInstance<StreamInfoItem>()
                            .map { it.toVideoItem() }
                            .filterNot { isShortVideo(it) || it.url in existingUrls }
                            .take(5)
                        relatedVideos.addAll(items)
                    }
                }
            }

            val shuffledSubs = subVideos.shuffled()
            val shuffledRelated = relatedVideos.shuffled()
            val combined = mutableListOf<VideoItem>()
            combined.addAll(googleRecs)

            val maxLen = maxOf(shuffledSubs.size, shuffledRelated.size)
            for (i in 0 until maxLen) {
                if (i < shuffledSubs.size) combined.add(shuffledSubs[i])
                if (i < shuffledRelated.size) combined.add(shuffledRelated[i])
            }

            val freshItems = combined
                .filterNot { isShortVideo(it) || it.url in existingUrls }
                .distinctBy { it.url }

            if (freshItems.size >= 8) {
                freshItems
            } else {
                val extraTrending = loadTrending(resetPage = pageIndex == 0)
                    .getOrDefault(emptyList())
                    .filterNot { isShortVideo(it) || it.url in existingUrls }
                (freshItems + extraTrending).distinctBy { it.url }
            }
        }
    }

    suspend fun loadShortsFeedPage(
        context: Context,
        pageIndex: Int,
        existingUrls: Set<String>
    ): Result<List<VideoItem>> = withContext(Dispatchers.IO) {
        withAutoRetry(attempts = 3) {
            val collected = mutableListOf<VideoItem>()

            // 1. Si hay cuenta de Google iniciada, obtener sus Shorts personalizados
            if (YouTubeAccountService.isAccountActive(context)) {
                collected.addAll(YouTubeAccountService.fetchAccountShorts(context, pageIndex))
            }

            // 2. Complementar con búsqueda en NewPipe filtrada a formato vertical/corto
            if (collected.size < 8) {
                val queries = listOf("#shorts", "shorts", "youtube shorts viral", "shorts español")
                val query = queries[pageIndex % queries.size]
                runCatching {
                    val extractor = ServiceList.YouTube.getSearchExtractor(query)
                    extractor.fetchPage()
                    val found = extractor.initialPage.items
                        .filterIsInstance<StreamInfoItem>()
                        .filter { it.duration in 1..65 || it.url.contains("/shorts/") }
                        .map { item ->
                            val base = item.toVideoItem()
                            val cleanUrl = if (base.url.contains("watch?v=")) {
                                val id = base.url.substringAfter("v=").substringBefore("&")
                                "https://www.youtube.com/shorts/$id"
                            } else {
                                base.url
                            }
                            base.copy(url = cleanUrl, duration = "SHORT")
                        }
                    collected.addAll(found)
                }
            }

            collected
                .filter { it.url.isNotBlank() }
                .distinctBy { it.url }
                .filterNot { it.url in existingUrls }
        }
    }

    suspend fun searchVideos(query: String, context: Context? = null): Result<List<VideoItem>> =
        withContext(Dispatchers.IO) {
            withAutoRetry {
                val extractor = ServiceList.YouTube.getSearchExtractor(query)
                extractor.fetchPage()
                val raw = extractor.initialPage.items
                    .filterIsInstance<StreamInfoItem>()
                    .map { it.toVideoItem() }
                if (context != null) applyShortsPolicy(context, raw) else raw
            }
        }

    suspend fun getStreamInfo(videoUrl: String): Result<StreamInfo> = withContext(Dispatchers.IO) {
        withAutoRetry(attempts = 3) {
            fetchStreamInfoCached(videoUrl)
        }
    }

    suspend fun loadVideoDetails(videoUrl: String, context: Context? = null): Result<VideoDetails> =
        withContext(Dispatchers.IO) {
            withAutoRetry {
                val info = fetchStreamInfoCached(videoUrl)
                val bestAudioUrl = info.audioStreams
                    .filter { it.content.isNotBlank() }
                    .maxByOrNull { it.averageBitrate }
                    ?.content

                val qualities = mutableListOf<VideoQualityOption>()
                val downloadOptions = mutableListOf<DownloadStreamOption>()

                info.videoStreams
                    .filter { it.content.isNotBlank() }
                    .distinctBy { it.resolution }
                    .sortedByDescending { parseResolution(it.resolution) }
                    .forEach { stream ->
                        qualities.add(VideoQualityOption(stream.resolution, stream.content, null))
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

                if (bestAudioUrl != null) {
                    info.videoOnlyStreams
                        .filter { it.content.isNotBlank() }
                        .distinctBy { it.resolution }
                        .sortedByDescending { parseResolution(it.resolution) }
                        .forEach { stream ->
                            val label = "${stream.resolution} HD"
                            if (qualities.none { it.label == stream.resolution }) {
                                qualities.add(VideoQualityOption(label, stream.content, bestAudioUrl))
                            }
                        }
                }

                if (!info.hlsUrl.isNullOrBlank()) {
                    qualities.add(VideoQualityOption("Auto (HLS)", info.hlsUrl, null))
                }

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

                val rawRelated = info.relatedItems
                    .filterIsInstance<StreamInfoItem>()
                    .map { it.toVideoItem() }
                val filteredRelated = if (context != null) applyShortsPolicy(context, rawRelated) else rawRelated

                VideoDetails(
                    title = info.name ?: "Sin título",
                    channelName = info.uploaderName ?: "Canal desconocido",
                    channelUrl = info.uploaderUrl.orEmpty(),
                    channelAvatarUrl = info.uploaderAvatars.lastOrNull()?.url.orEmpty(),
                    viewsText = formatViews(info.viewCount),
                    likesText = formatCount(info.likeCount),
                    uploadDate = info.textualUploadDate.orEmpty(),
                    description = cleanHtml(info.description?.content),
                    thumbnailUrl = info.thumbnails.lastOrNull()?.url.orEmpty(),
                    url = info.url ?: videoUrl,
                    qualities = qualities,
                    downloadOptions = downloadOptions,
                    relatedVideos = filteredRelated,
                    rawStreamInfo = info
                )
            }
        }

    suspend fun loadComments(videoUrl: String): Result<CommentsPageResult> = withContext(Dispatchers.IO) {
        withAutoRetry(attempts = 3) {
            val commentsInfo = CommentsInfo.getInfo(ServiceList.YouTube, videoUrl)
            val items = commentsInfo.relatedItems
                .filterIsInstance<CommentsInfoItem>()
                .mapIndexed { idx, item -> item.toCommentItem("p0_$idx") }
            CommentsPageResult(
                comments = items,
                nextPage = commentsInfo.nextPage
            )
        }
    }

    suspend fun loadMoreComments(videoUrl: String, page: Page): Result<CommentsPageResult> =
        withContext(Dispatchers.IO) {
            withAutoRetry(attempts = 3) {
                val more = CommentsInfo.getMoreItems(ServiceList.YouTube, videoUrl, page)
                val items = more.items
                    .filterIsInstance<CommentsInfoItem>()
                    .mapIndexed { idx, item -> item.toCommentItem("p_${page.hashCode()}_$idx") }
                CommentsPageResult(
                    comments = items,
                    nextPage = more.nextPage
                )
            }
        }

    suspend fun markVideoAsWatched(context: Context, videoUrl: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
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
        videoUrl: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val info = fetchStreamInfoCached(videoUrl)
            val manager = LocalPlaylistManager(NewPipeDatabase.getInstance(context))
            manager.appendToPlaylist(playlistId, listOf(StreamEntity(info))).blockingGet()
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
            withAutoRetry {
                val info = ChannelInfo.getInfo(ServiceList.YouTube, channelUrl)
                val rawVideos = info.tabs.firstOrNull()?.let { firstTab ->
                    runCatching {
                        ChannelTabInfo.getInfo(ServiceList.YouTube, firstTab)
                            .relatedItems
                            .filterIsInstance<StreamInfoItem>()
                            .map { it.toVideoItem() }
                    }.getOrDefault(emptyList())
                }.orEmpty()
                val videos = if (context != null) applyShortsPolicy(context, rawVideos) else rawVideos

                ChannelDetails(
                    name = info.name ?: "Canal",
                    url = info.url ?: channelUrl,
                    avatarUrl = info.avatars.lastOrNull()?.url.orEmpty(),
                    bannerUrl = info.banners.lastOrNull()?.url.orEmpty(),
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
                    SubscriptionItem(
                        serviceId = entity.serviceId,
                        name = entity.name ?: "Canal",
                        url = entity.url.orEmpty(),
                        avatarUrl = entity.avatarUrl.orEmpty(),
                        subscribersText = formatSubscribers(entity.subscriberCount ?: -1L)
                    )
                }

                val remoteSubs = if (YouTubeAccountService.isAccountActive(context)) {
                    YouTubeAccountService.fetchAccountSubscriptions(context)
                } else {
                    emptyList()
                }

                (remoteSubs + localSubs).distinctBy { it.url }
            }
        }

    suspend fun loadSubscriptionsFeedPage(
        context: Context,
        pageIndex: Int,
        existingUrls: Set<String>
    ): Result<Pair<List<SubscriptionItem>, List<VideoItem>>> = withContext(Dispatchers.IO) {
        withAutoRetry(attempts = 3) {
            val subs = getSubscriptions(context).getOrDefault(emptyList())
            if (subs.isEmpty()) return@withAutoRetry Pair(emptyList(), emptyList())

            val batchSize = 5
            val startIdx = (pageIndex * batchSize) % subs.size
            val batch = (0 until minOf(batchSize, subs.size)).map { offset ->
                subs[(startIdx + offset) % subs.size]
            }

            val feedVideos = mutableListOf<VideoItem>()
            batch.forEach { sub ->
                if (sub.url.isNotBlank()) {
                    runCatching {
                        val info = ChannelInfo.getInfo(ServiceList.YouTube, sub.url)
                        val tab = info.tabs.firstOrNull() ?: return@runCatching
                        val items = ChannelTabInfo.getInfo(ServiceList.YouTube, tab)
                            .relatedItems
                            .filterIsInstance<StreamInfoItem>()
                            .map { it.toVideoItem() }
                            .filterNot { it.url in existingUrls }
                            .take(5)
                        feedVideos.addAll(items)
                    }
                }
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
                val remote = YouTubeAccountService.fetchAccountSubscriptions(context)
                return@withContext remote.any { it.url == channelUrl }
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
            val existing = dao.getSubscription(ServiceList.YouTube.serviceId, channelUrl)
                .blockingGet()

            val nowSubscribed = if (existing != null) {
                dao.delete(existing)
                false
            } else {
                val entity = SubscriptionEntity().apply {
                    serviceId = ServiceList.YouTube.serviceId
                    url = channelUrl
                    name = channelName
                    avatarUrl = channelAvatarUrl.ifBlank { null }
                }
                dao.insert(entity)
                true
            }

            if (YouTubeAccountService.isAccountActive(context)) {
                YouTubeAccountService.subscribeChannelWithAccount(context, channelUrl, nowSubscribed)
            }

            nowSubscribed
        }
    }

    suspend fun getHistory(context: Context): Result<List<VideoItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val dao = NewPipeDatabase.getInstance(context).streamHistoryDAO()
                dao.history.blockingFirst(mutableListOf())
                    .map { it.toStreamInfoItem().toVideoItem() }
            }
        }

    suspend fun getPlaylists(context: Context): Result<List<PlaylistItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val dao = NewPipeDatabase.getInstance(context).playlistDAO()
                dao.getAll().blockingFirst(emptyList()).map { entity ->
                    PlaylistItem(
                        id = entity.uid,
                        name = entity.name ?: "Lista sin nombre"
                    )
                }
            }
        }

    suspend fun getPlaylistVideos(
        context: Context,
        playlistId: Long
    ): Result<List<VideoItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val dao = NewPipeDatabase.getInstance(context).playlistStreamDAO()
            dao.getOrderedStreamsOf(playlistId).blockingFirst(mutableListOf())
                .map { it.toStreamInfoItem().toVideoItem() }
        }
    }

    private fun CommentsInfoItem.toCommentItem(fallbackKey: String): CommentItem {
        val textContent = cleanHtml(commentText?.content)
        val authorName = uploaderName ?: "Usuario"
        return CommentItem(
            id = "${commentId.ifBlank { fallbackKey }}_${authorName.hashCode()}",
            author = authorName,
            avatarUrl = uploaderAvatars.lastOrNull()?.url.orEmpty(),
            text = textContent,
            likesText = formatCount(likeCount.toLong()),
            dateText = textualUploadDate.orEmpty()
        )
    }

    private fun StreamInfoItem.toVideoItem(): VideoItem {
        val bestThumb = thumbnails.lastOrNull()?.url.orEmpty()
        return VideoItem(
            title = name ?: "Sin título",
            channel = uploaderName ?: "Canal desconocido",
            channelUrl = uploaderUrl.orEmpty(),
            views = formatViews(viewCount),
            duration = formatDuration(duration),
            thumbnailUrl = bestThumb,
            url = url.orEmpty()
        )
    }

    private fun parseResolution(res: String): Int =
        res.takeWhile { it.isDigit() }.toIntOrNull() ?: 0

    private fun cleanHtml(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Html.fromHtml(raw, Html.FROM_HTML_MODE_COMPACT).toString().trim()
        } else {
            @Suppress("DEPRECATION")
            Html.fromHtml(raw).toString().trim()
        }
    }

    private fun formatDuration(seconds: Long): String {
        if (seconds <= 0) return "EN VIVO"
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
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
