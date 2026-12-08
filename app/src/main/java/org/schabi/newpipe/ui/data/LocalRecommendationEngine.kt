package org.schabi.newpipe.ui.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.Locale
import kotlin.math.exp
import kotlin.random.Random

object LocalRecommendationEngine {

    private const val PREFS_NAME = "local_reco_engine_prefs"
    private const val KEY_RECENT_SEARCHES = "recent_search_topics"
    private const val KEY_DISMISSED_URLS = "dismissed_video_urls"
    private const val KEY_BLOCKED_CHANNELS = "blocked_channel_urls"

    private val STOP_WORDS = setOf(
        "para", "como", "con", "sin", "por", "los", "las", "del", "una", "uno", "unos",
        "unas", "que", "qué", "cómo", "cuando", "donde", "este", "esta", "estos", "estas",
        "pero", "más", "mas", "muy", "todo", "todos", "toda", "todas", "sobre", "entre",
        "desde", "hasta", "hacer", "hace", "video", "vídeo", "official", "oficial", "the",
        "and", "for", "with", "from", "this", "that", "how", "what", "why", "you", "your",
        "new", "best", "full", "part", "parte", "capítulo", "episodio", "live", "directo", "shorts"
    )

    private data class UserAffinityProfile(
        val channelWeights: Map<String, Double>,
        val channelUrls: Map<String, String>,
        val topicWeights: Map<String, Double>,
        val watchedUrls: Set<String>,
        val seedVideoUrls: List<String>,
        val searchTopics: List<String>,
        val dismissedUrls: Set<String>,
        val blockedChannels: Set<String>
    )

    fun recordSearchTopic(context: Context, query: String) {
        val clean = query.trim()
        if (clean.length < 3) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = prefs.getString(KEY_RECENT_SEARCHES, "")
            .orEmpty()
            .split("|")
            .filter { it.isNotBlank() }
            .toMutableList()

        current.removeAll { it.equals(clean, ignoreCase = true) }
        current.add(0, clean)
        prefs.edit().putString(KEY_RECENT_SEARCHES, current.take(12).joinToString("|")).apply()
    }

    fun dismissVideo(context: Context, video: VideoItem) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val set = prefs.getStringSet(KEY_DISMISSED_URLS, emptySet()).orEmpty().toMutableSet()
        if (video.url.isNotBlank()) set.add(video.url)
        prefs.edit().putStringSet(KEY_DISMISSED_URLS, set).apply()
    }

    fun blockChannel(context: Context, channelUrl: String) {
        if (channelUrl.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val set = prefs.getStringSet(KEY_BLOCKED_CHANNELS, emptySet()).orEmpty().toMutableSet()
        set.add(channelUrl)
        prefs.edit().putStringSet(KEY_BLOCKED_CHANNELS, set).apply()
    }

    private fun buildUserProfile(context: Context): UserAffinityProfile {
        val db = NewPipeDatabase.getInstance(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        val channelWeights = mutableMapOf<String, Double>()
        val channelUrls = mutableMapOf<String, String>()
        val topicWeights = mutableMapOf<String, Double>()
        val watchedUrls = mutableSetOf<String>()
        val weightedSeeds = mutableListOf<Pair<String, Double>>()

        val historyEntries = runCatching {
            db.streamHistoryDAO().history.blockingFirst(mutableListOf())
        }.getOrDefault(emptyList())

        historyEntries.take(60).forEachIndexed { index, entry ->
            val item = entry.toStreamInfoItem()
            val url = item.url.orEmpty()
            if (url.isNotBlank()) watchedUrls.add(url)

            val recencyWeight = exp(-0.05 * index)
            val channelName = item.uploaderName.orEmpty().trim()
            val channelUrl = item.uploaderUrl.orEmpty().trim()

            if (channelName.isNotBlank()) {
                val key = channelName.lowercase(Locale.ROOT)
                channelWeights[key] = (channelWeights[key] ?: 0.0) + (3.0 * recencyWeight)
                if (channelUrl.isNotBlank()) channelUrls[key] = channelUrl
            }
            extractKeywords(item.name.orEmpty()).forEach { kw ->
                topicWeights[kw] = (topicWeights[kw] ?: 0.0) + (1.4 * recencyWeight)
            }
            if (url.isNotBlank() && index < 20) {
                weightedSeeds.add(url to recencyWeight)
            }
        }

        val subscriptions = runCatching {
            db.subscriptionDAO().getAll().blockingFirst(emptyList())
        }.getOrDefault(emptyList())

        subscriptions.forEach { sub ->
            val name = sub.name.orEmpty().trim()
            val url = sub.url.orEmpty().trim()
            if (name.isNotBlank()) {
                val key = name.lowercase(Locale.ROOT)
                channelWeights[key] = (channelWeights[key] ?: 0.0) + 2.8
                if (url.isNotBlank()) channelUrls[key] = url
            }
        }

        val playlists = runCatching {
            db.playlistDAO().getAll().blockingFirst(emptyList())
        }.getOrDefault(emptyList())

        playlists.take(6).forEach { pl ->
            val streams = runCatching {
                db.playlistStreamDAO().getOrderedStreamsOf(pl.uid).blockingFirst(mutableListOf())
            }.getOrDefault(emptyList())

            streams.take(12).forEach { plEntry ->
                val item = plEntry.toStreamInfoItem()
                val url = item.url.orEmpty()
                val channelName = item.uploaderName.orEmpty().trim()
                val channelUrl = item.uploaderUrl.orEmpty().trim()
                if (channelName.isNotBlank()) {
                    val key = channelName.lowercase(Locale.ROOT)
                    channelWeights[key] = (channelWeights[key] ?: 0.0) + 3.5
                    if (channelUrl.isNotBlank()) channelUrls[key] = channelUrl
                }
                extractKeywords(item.name.orEmpty()).forEach { kw ->
                    topicWeights[kw] = (topicWeights[kw] ?: 0.0) + 2.0
                }
                if (url.isNotBlank()) weightedSeeds.add(url to 1.2)
            }
        }

        val searchTopics = prefs.getString(KEY_RECENT_SEARCHES, "")
            .orEmpty()
            .split("|")
            .filter { it.isNotBlank() }

        searchTopics.forEachIndexed { idx, query ->
            val boost = exp(-0.15 * idx) * 2.5
            extractKeywords(query).forEach { kw ->
                topicWeights[kw] = (topicWeights[kw] ?: 0.0) + boost
            }
        }

        return UserAffinityProfile(
            channelWeights = channelWeights,
            channelUrls = channelUrls,
            topicWeights = topicWeights,
            watchedUrls = watchedUrls,
            seedVideoUrls = weightedSeeds.distinctBy { it.first }.sortedByDescending { it.second }.map { it.first },
            searchTopics = searchTopics,
            dismissedUrls = prefs.getStringSet(KEY_DISMISSED_URLS, emptySet()).orEmpty(),
            blockedChannels = prefs.getStringSet(KEY_BLOCKED_CHANNELS, emptySet()).orEmpty()
        )
    }

    suspend fun generatePersonalizedPage(
        context: Context,
        pageIndex: Int,
        existingUrls: Set<String>
    ): List<VideoItem> = withContext(Dispatchers.IO) {
        val profile = buildUserProfile(context)
        val shortsAllowed = AppPreferences.areShortsEnabled(context)

        fun isValid(item: VideoItem): Boolean {
            if (item.url.isBlank() || item.title.isBlank()) return false
            if (item.url in existingUrls || item.url in profile.dismissedUrls) return false
            if (item.channelUrl.isNotBlank() && item.channelUrl in profile.blockedChannels) return false
            if (!shortsAllowed && NewPipeRepository.isShortVideo(item)) return false
            if (item.url.contains("/shorts/", ignoreCase = true)) return false
            if (pageIndex < 3 && item.url in profile.watchedUrls) return false
            return true
        }

        if (profile.channelUrls.isEmpty() && profile.seedVideoUrls.isEmpty() && profile.searchTopics.isEmpty()) {
            return@withContext NewPipeRepository.loadTrending(resetPage = pageIndex == 0)
                .getOrDefault(emptyList())
                .filter(::isValid)
                .distinctBy { it.url }
        }

        val candidates = coroutineScope {
            val tasks = mutableListOf<kotlinx.coroutines.Deferred<List<Pair<VideoItem, Double>>>>()

            // A) Top 2 canales por afinidad en paralelo (timeout 3.5s c/u)
            val rankedChannels = profile.channelWeights.entries
                .sortedByDescending { it.value }
                .mapNotNull { entry -> profile.channelUrls[entry.key]?.let { it to entry.value } }
                .distinctBy { it.first }

            if (rankedChannels.isNotEmpty()) {
                val start = (pageIndex * 2) % rankedChannels.size
                (0 until minOf(2, rankedChannels.size)).forEach { offset ->
                    val (chUrl, affinity) = rankedChannels[(start + offset) % rankedChannels.size]
                    tasks += async {
                        withTimeoutOrNull(3_500L) {
                            runCatching {
                                val info = ChannelInfo.getInfo(ServiceList.YouTube, chUrl)
                                val chAvatar = info.avatars.lastOrNull()?.url.orEmpty()
                                val firstTab = info.tabs.firstOrNull() ?: return@runCatching emptyList()
                                ChannelTabInfo.getInfo(ServiceList.YouTube, firstTab)
                                    .relatedItems
                                    .filterIsInstance<StreamInfoItem>()
                                    .map { it.toVideoItem(fallbackAvatar = chAvatar) }
                                    .filter(::isValid)
                                    .take(5)
                                    .mapIndexed { idx, v -> v to (affinity + (5 - idx) * 0.45 + 2.0) }
                            }.getOrDefault(emptyList())
                        }.orEmpty()
                    }
                }
            }

            // B) 2 vídeos semilla en paralelo (timeout 3.5s c/u)
            if (profile.seedVideoUrls.isNotEmpty()) {
                val start = (pageIndex * 2) % profile.seedVideoUrls.size
                (0 until minOf(2, profile.seedVideoUrls.size)).forEach { offset ->
                    val seedUrl = profile.seedVideoUrls[(start + offset) % profile.seedVideoUrls.size]
                    tasks += async {
                        withTimeoutOrNull(3_500L) {
                            runCatching {
                                val info = StreamInfo.getInfo(ServiceList.YouTube, seedUrl)
                                info.relatedItems
                                    .filterIsInstance<StreamInfoItem>()
                                    .map { it.toVideoItem() }
                                    .filter(::isValid)
                                    .take(6)
                                    .map { v -> v to (scoreVideo(v, profile) + 1.8) }
                            }.getOrDefault(emptyList())
                        }.orEmpty()
                    }
                }
            }

            // C) Descubrimiento por temática en paralelo (timeout 3.5s)
            val queries = buildDiscoveryQueries(profile)
            if (queries.isNotEmpty()) {
                val query = queries[pageIndex % queries.size]
                tasks += async {
                    withTimeoutOrNull(3_500L) {
                        runCatching {
                            val extractor = ServiceList.YouTube.getSearchExtractor(query)
                            extractor.fetchPage()
                            extractor.initialPage.items
                                .filterIsInstance<StreamInfoItem>()
                                .map { it.toVideoItem() }
                                .filter(::isValid)
                                .take(6)
                                .map { v -> v to (scoreVideo(v, profile) + 1.2) }
                        }.getOrDefault(emptyList())
                    }.orEmpty()
                }
            }

            tasks.awaitAll().flatten().toMutableList()
        }

        // Respaldo inmediato si hubo pocos resultados
        if (candidates.size < 8) {
            val trending = withTimeoutOrNull(3_500L) {
                NewPipeRepository.loadTrending(resetPage = pageIndex == 0).getOrDefault(emptyList())
            }.orEmpty().filter(::isValid).take(10)
            trending.forEach { candidates.add(it to scoreVideo(it, profile)) }
        }

        val sorted = candidates
            .distinctBy { it.first.url }
            .sortedByDescending { it.second + Random.nextDouble(0.0, 1.0) }

        val finalFeed = mutableListOf<VideoItem>()
        val perChannelCount = mutableMapOf<String, Int>()
        for ((video, _) in sorted) {
            val chKey = video.channel.lowercase(Locale.ROOT)
            val count = perChannelCount[chKey] ?: 0
            if (count < 2) {
                finalFeed.add(video)
                perChannelCount[chKey] = count + 1
            }
            if (finalFeed.size >= 18) break
        }
        finalFeed
    }

    // --- ALGORITMO LOCAL APLICADO TAMBIÉN A SHORTS ---
    suspend fun generatePersonalizedShortsPage(
        context: Context,
        pageIndex: Int,
        existingUrls: Set<String>
    ): List<VideoItem> = withContext(Dispatchers.IO) {
        val profile = buildUserProfile(context)
        val queries = buildDiscoveryQueries(profile)
            .map { "$it #shorts" }
            .ifEmpty { listOf("#shorts", "shorts español", "youtube shorts viral") }

        val selectedQueries = listOf(
            queries[pageIndex % queries.size],
            queries[(pageIndex + 1) % queries.size]
        ).distinct()

        val found = coroutineScope {
            selectedQueries.map { q ->
                async {
                    withTimeoutOrNull(3_500L) {
                        runCatching {
                            val extractor = ServiceList.YouTube.getSearchExtractor(q)
                            extractor.fetchPage()
                            extractor.initialPage.items
                                .filterIsInstance<StreamInfoItem>()
                                .filter { it.url.contains("/shorts/") || it.duration in 1..75 }
                                .map { item ->
                                    val base = item.toVideoItem()
                                    val cleanUrl = if (base.url.contains("watch?v=")) {
                                        val id = base.url.substringAfter("v=").substringBefore("&")
                                        "https://www.youtube.com/shorts/$id"
                                    } else base.url
                                    base.copy(url = cleanUrl, duration = "SHORT")
                                }
                        }.getOrDefault(emptyList())
                    }.orEmpty()
                }
            }.awaitAll().flatten()
        }

        found
            .filter {
                it.url.isNotBlank() &&
                    it.url !in existingUrls &&
                    it.url !in profile.dismissedUrls &&
                    (it.channelUrl.isBlank() || it.channelUrl !in profile.blockedChannels)
            }
            .distinctBy { it.url }
            .sortedByDescending { scoreVideo(it, profile) + Random.nextDouble(0.0, 0.8) }
    }

    private fun scoreVideo(video: VideoItem, profile: UserAffinityProfile): Double {
        var score = (profile.channelWeights[video.channel.lowercase(Locale.ROOT)] ?: 0.0) * 1.2
        extractKeywords(video.title).forEach { kw ->
            score += (profile.topicWeights[kw] ?: 0.0) * 0.85
        }
        return score
    }

    private fun buildDiscoveryQueries(profile: UserAffinityProfile): List<String> {
        val queries = mutableListOf<String>()
        queries.addAll(profile.searchTopics.take(3))
        val topKeywords = profile.topicWeights.entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(6)
        if (topKeywords.size >= 2) queries.add("${topKeywords[0]} ${topKeywords[1]}")
        if (topKeywords.size >= 4) queries.add("${topKeywords[2]} ${topKeywords[3]}")
        return queries.distinct()
    }

    private fun extractKeywords(text: String): List<String> {
        return text.lowercase(Locale.ROOT)
            .replace(Regex("[^a-záéíóúüñ0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 4 && it !in STOP_WORDS && it.toIntOrNull() == null }
            .distinct()
    }

    private fun StreamInfoItem.toVideoItem(fallbackAvatar: String = ""): VideoItem {
        val bestThumb = thumbnails.firstOrNull { it.width in 320..640 }?.url
            ?: thumbnails.lastOrNull()?.url.orEmpty()
        val avatar = uploaderAvatars.lastOrNull()?.url.orEmpty().ifBlank { fallbackAvatar }
        val secs = duration
        val formattedDuration = when {
            secs <= 0 -> "EN VIVO"
            secs >= 3600 -> String.format(Locale.US, "%d:%02d:%02d", secs / 3600, (secs % 3600) / 60, secs % 60)
            else -> String.format(Locale.US, "%02d:%02d", (secs % 3600) / 60, secs % 60)
        }
        val viewsText = when {
            viewCount < 0 -> ""
            viewCount >= 1_000_000 -> String.format(Locale.US, "%.1fM vistas", viewCount / 1_000_000.0)
            viewCount >= 1_000 -> String.format(Locale.US, "%.1fk vistas", viewCount / 1_000.0)
            else -> "$viewCount vistas"
        }
        return VideoItem(
            title = name ?: "Sin título",
            channel = uploaderName ?: "Canal desconocido",
            channelUrl = uploaderUrl.orEmpty(),
            views = viewsText,
            duration = formattedDuration,
            thumbnailUrl = bestThumb,
            url = url.orEmpty(),
            channelAvatarUrl = avatar
        )
    }
}
