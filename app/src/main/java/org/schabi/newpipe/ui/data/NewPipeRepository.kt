package org.schabi.newpipe.ui.data

import android.content.Context
import android.os.Build
import android.text.Html
import kotlinx.coroutines.Dispatchers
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

    suspend fun loadTrending(): Result<List<VideoItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val extractor = ServiceList.YouTube.kioskList.defaultKioskExtractor
            extractor.fetchPage()
            extractor.initialPage.items
                .filterIsInstance<StreamInfoItem>()
                .map { it.toVideoItem() }
        }
    }

    suspend fun loadPersonalizedFeed(context: Context): Result<List<VideoItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val subs = getSubscriptions(context).getOrDefault(emptyList())
                val history = getHistory(context).getOrDefault(emptyList())

                if (subs.isEmpty() && history.isEmpty()) {
                    return@runCatching loadTrending().getOrThrow()
                }

                val subVideos = mutableListOf<VideoItem>()
                subs.shuffled().take(6).forEach { sub ->
                    if (sub.url.isNotBlank()) {
                        runCatching {
                            val info = ChannelInfo.getInfo(ServiceList.YouTube, sub.url)
                            val tab = info.tabs.firstOrNull() ?: return@runCatching
                            val items = ChannelTabInfo.getInfo(ServiceList.YouTube, tab)
                                .relatedItems
                                .filterIsInstance<StreamInfoItem>()
                                .take(4)
                                .map { it.toVideoItem() }
                            subVideos.addAll(items)
                        }
                    }
                }

                val relatedVideos = mutableListOf<VideoItem>()
                history.take(5).shuffled().take(3).forEach { seedVideo ->
                    if (seedVideo.url.isNotBlank()) {
                        runCatching {
                            val info = StreamInfo.getInfo(ServiceList.YouTube, seedVideo.url)
                            val items = info.relatedItems
                                .filterIsInstance<StreamInfoItem>()
                                .take(6)
                                .map { it.toVideoItem() }
                            relatedVideos.addAll(items)
                        }
                    }
                }

                val shuffledSubs = subVideos.shuffled()
                val shuffledRelated = relatedVideos.shuffled()
                val combined = mutableListOf<VideoItem>()
                val maxLen = maxOf(shuffledSubs.size, shuffledRelated.size)

                for (i in 0 until maxLen) {
                    if (i < shuffledSubs.size) combined.add(shuffledSubs[i])
                    if (i < shuffledRelated.size) combined.add(shuffledRelated[i])
                }

                val distinctFeed = combined.distinctBy { it.url }
                if (distinctFeed.isNotEmpty()) {
                    distinctFeed
                } else {
                    loadTrending().getOrThrow()
                }
            }
        }

    suspend fun searchVideos(query: String): Result<List<VideoItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val extractor = ServiceList.YouTube.getSearchExtractor(query)
            extractor.fetchPage()
            extractor.initialPage.items
                .filterIsInstance<StreamInfoItem>()
                .map { it.toVideoItem() }
        }
    }

    suspend fun getStreamInfo(videoUrl: String): Result<StreamInfo> = withContext(Dispatchers.IO) {
        runCatching {
            StreamInfo.getInfo(ServiceList.YouTube, videoUrl)
        }
    }

    suspend fun loadVideoDetails(videoUrl: String): Result<VideoDetails> = withContext(Dispatchers.IO) {
        runCatching {
            val info = StreamInfo.getInfo(ServiceList.YouTube, videoUrl)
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
                relatedVideos = info.relatedItems
                    .filterIsInstance<StreamInfoItem>()
                    .map { it.toVideoItem() },
                rawStreamInfo = info
            )
        }
    }

    suspend fun loadComments(videoUrl: String): Result<CommentsPageResult> = withContext(Dispatchers.IO) {
        runCatching {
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
            runCatching {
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
                val info = StreamInfo.getInfo(ServiceList.YouTube, videoUrl)
                HistoryRecordManager(context).onViewed(info).blockingGet()
                Unit
            }
        }

    suspend fun addVideoToPlaylist(
        context: Context,
        playlistId: Long,
        videoUrl: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val info = StreamInfo.getInfo(ServiceList.YouTube, videoUrl)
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
            val info = StreamInfo.getInfo(ServiceList.YouTube, videoUrl)
            val manager = LocalPlaylistManager(NewPipeDatabase.getInstance(context))
            manager.createPlaylist(playlistName, listOf(StreamEntity(info))).blockingGet()
            Unit
        }
    }

    suspend fun loadChannel(channelUrl: String): Result<ChannelDetails> = withContext(Dispatchers.IO) {
        runCatching {
            val info = ChannelInfo.getInfo(ServiceList.YouTube, channelUrl)
            val videos = info.tabs.firstOrNull()?.let { firstTab ->
                runCatching {
                    ChannelTabInfo.getInfo(ServiceList.YouTube, firstTab)
                        .relatedItems
                        .filterIsInstance<StreamInfoItem>()
                        .map { it.toVideoItem() }
                }.getOrDefault(emptyList())
            }.orEmpty()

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
                dao.getAll().blockingFirst(emptyList()).map { entity ->
                    SubscriptionItem(
                        serviceId = entity.serviceId,
                        name = entity.name ?: "Canal",
                        url = entity.url.orEmpty(),
                        avatarUrl = entity.avatarUrl.orEmpty(),
                        subscribersText = formatSubscribers(entity.subscriberCount ?: -1L)
                    )
                }
            }
        }

    suspend fun loadSubscriptionsFeed(
        context: Context
    ): Result<Pair<List<SubscriptionItem>, List<VideoItem>>> = withContext(Dispatchers.IO) {
        runCatching {
            val subs = getSubscriptions(context).getOrDefault(emptyList())
            val feedVideos = mutableListOf<VideoItem>()

            subs.take(8).forEach { sub ->
                if (sub.url.isNotBlank()) {
                    runCatching {
                        val info = ChannelInfo.getInfo(ServiceList.YouTube, sub.url)
                        val tab = info.tabs.firstOrNull() ?: return@runCatching
                        val items = ChannelTabInfo.getInfo(ServiceList.YouTube, tab)
                            .relatedItems
                            .filterIsInstance<StreamInfoItem>()
                            .take(4)
                            .map { it.toVideoItem() }
                        feedVideos.addAll(items)
                    }
                }
            }
            Pair(subs, feedVideos)
        }
    }

    suspend fun isSubscribed(context: Context, channelUrl: String): Boolean =
        withContext(Dispatchers.IO) {
            if (channelUrl.isBlank()) return@withContext false
            runCatching {
                val dao = NewPipeDatabase.getInstance(context).subscriptionDAO()
                dao.getSubscription(ServiceList.YouTube.serviceId, channelUrl)
                    .blockingGet() != null
            }.getOrDefault(false)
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

            if (existing != null) {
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
