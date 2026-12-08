package org.schabi.newpipe.ui.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
        "new", "best", "full", "part", "parte", "capítulo", "episodio", "live", "directo"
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
        prefs.edit()
            .putString(KEY_RECENT_SEARCHES, current.take(12).joinToString("|"))
            .apply()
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

        // 1. Historial de reproducciones (con decaimiento exponencial según antigüedad)
        val historyEntries = runCatching {
            db.streamHistoryDAO().history.blockingFirst(mutableListOf())
        }.getOrDefault(emptyList())

        historyEntries.take(80).forEachIndexed { index, entry ->
            val item = entry.toStreamInfoItem()
            val url = item.url.orEmpty()
            if (url.isNotBlank()) watchedUrls.add(url)

            val recencyWeight = exp(-0.045 * index)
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

            if (url.isNotBlank() && index < 25) {
                weightedSeeds.add(url to recencyWeight)
            }
        }

        // 2. Suscripciones locales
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

        // 3. Vídeos guardados en listas de reproducción (alta intención positiva)
        val playlists = runCatching {
            db.playlistDAO().getAll().blockingFirst(emptyList())
        }.getOrDefault(emptyList())

        playlists.take(8).forEach { pl ->
            val streams = runCatching {
                db.playlistStreamDAO().getOrderedStreamsOf(pl.uid).blockingFirst(mutableListOf())
            }.getOrDefault(emptyList())

            streams.take(15).forEach { plEntry ->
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
                if (url.isNotBlank()) {
                    weightedSeeds.add(url to 1.2)
                }
            }
        }

        // 4. Búsquedas recientes en la app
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

        val dismissedUrls = prefs.getStringSet(KEY_DISMISSED_URLS, emptySet()).orEmpty()
        val blockedChannels = prefs.getStringSet(KEY_BLOCKED_CHANNELS, emptySet()).orEmpty()

        val sortedSeeds = weightedSeeds
            .distinctBy { it.first }
            .sortedByDescending { it.second }
            .map { it.first }

        return UserAffinityProfile(
            channelWeights = channelWeights,
            channelUrls = channelUrls,
            topicWeights = topicWeights,
            watchedUrls = watchedUrls,
            seedVideoUrls = sortedSeeds,
            searchTopics = searchTopics,
            dismissedUrls = dismissedUrls,
            blockedChannels = blockedChannels
        )
    }

    suspend fun generatePersonalizedPage(
        context: Context,
        pageIndex: Int,
        existingUrls: Set<String>
    ): List<VideoItem> = withContext(Dispatchers.IO) {
        val profile = buildUserProfile(context)
        val shortsAllowed = AppPreferences.areShortsEnabled(context)

        fun isValidCandidate(item: VideoItem): Boolean {
            if (item.url.isBlank() || item.title.isBlank()) return false
            if (item.url in existingUrls || item.url in profile.dismissedUrls) return false
            if (item.channelUrl.isNotBlank() && item.channelUrl in profile.blockedChannels) return false
            if (!shortsAllowed && NewPipeRepository.isShortVideo(item)) return false
            if (item.url.contains("/shorts/", ignoreCase = true)) return false
            // Evitar saturar con vídeos ya vistos en páginas iniciales
            if (pageIndex < 3 && item.url in profile.watchedUrls) return false
            return true
        }

        // Si el usuario es completamente nuevo (sin historial, sin suscripciones ni búsquedas)
        if (profile.channelUrls.isEmpty() && profile.seedVideoUrls.isEmpty() && profile.searchTopics.isEmpty()) {
            return@withContext NewPipeRepository.loadTrending(resetPage = pageIndex == 0)
                .getOrDefault(emptyList())
                .filter(::isValidCandidate)
                .distinctBy { it.url }
        }

        val candidates = mutableListOf<Pair<VideoItem, Double>>()

        // FUENTE A (40%): Canales con mayor afinidad (suscritos + más vistos en historial)
        val rankedChannelUrls = profile.channelWeights.entries
            .sortedByDescending { it.value }
            .mapNotNull { entry -> profile.channelUrls[entry.key]?.let { it to entry.value } }
            .distinctBy { it.first }

        if (rankedChannelUrls.isNotEmpty()) {
            val batchSize = 4
            val start = (pageIndex * batchSize) % rankedChannelUrls.size
            val selectedChannels = (0 until minOf(batchSize, rankedChannelUrls.size)).map { offset ->
                rankedChannelUrls[(start + offset) % rankedChannelUrls.size]
            }
            selectedChannels.forEach { (chUrl, affinity) ->
                runCatching {
                    val info = ChannelInfo.getInfo(ServiceList.YouTube, chUrl)
                    val firstTab = info.tabs.firstOrNull() ?: return@runCatching
                    val items = ChannelTabInfo.getInfo(ServiceList.YouTube, firstTab)
                        .relatedItems
                        .filterIsInstance<StreamInfoItem>()
                        .map { it.toVideoItem() }
                        .filter(::isValidCandidate)
                        .take(5)

                    items.forEachIndexed { idx, video ->
                        // Los vídeos más recientes del canal reciben mayor puntuación
                        val freshnessBonus = (5 - idx) * 0.45
                        candidates.add(video to (affinity + freshnessBonus + 2.0))
                    }
                }
            }
        }

        // FUENTE B (35%): Grafo de vídeos relacionados desde semillas ponderadas
        val seedPool = if (profile.seedVideoUrls.isNotEmpty()) {
            val start = (pageIndex * 3) % profile.seedVideoUrls.size
            (0 until minOf(3, profile.seedVideoUrls.size)).map { offset ->
                profile.seedVideoUrls[(start + offset) % profile.seedVideoUrls.size]
            }
        } else {
            emptyList()
        }

        seedPool.forEach { seedUrl ->
            runCatching {
                val info = StreamInfo.getInfo(ServiceList.YouTube, seedUrl)
                val related = info.relatedItems
                    .filterIsInstance<StreamInfoItem>()
                    .map { it.toVideoItem() }
                    .filter(::isValidCandidate)
                    .take(6)

                related.forEach { video ->
                    candidates.add(video to (scoreVideo(video, profile) + 1.8))
                }
            }
        }

        // FUENTE C (15%): Descubrimiento inteligente por intereses/temáticas extraídas
        val discoveryQueries = buildDiscoveryQueries(profile)
        if (discoveryQueries.isNotEmpty()) {
            val query = discoveryQueries[pageIndex % discoveryQueries.size]
            runCatching {
                val extractor = ServiceList.YouTube.getSearchExtractor(query)
                extractor.fetchPage()
                val discovered = extractor.initialPage.items
                    .filterIsInstance<StreamInfoItem>()
                    .map { it.toVideoItem() }
                    .filter(::isValidCandidate)
                    .take(6)

                discovered.forEach { video ->
                    candidates.add(video to (scoreVideo(video, profile) + 1.2))
                }
            }
        }

        // FUENTE D (10%): Tendencias filtradas y ordenadas según el perfil del usuario
        if (candidates.size < 10) {
            val trending = NewPipeRepository.loadTrending(resetPage = pageIndex == 0)
                .getOrDefault(emptyList())
                .filter(::isValidCandidate)
                .take(8)
            trending.forEach { video ->
                candidates.add(video to scoreVideo(video, profile))
            }
        }

        // Ordenar por puntuación personalizada + ligera aleatoriedad controlada y limitar a 2 vídeos por canal
        val sorted = candidates
            .distinctBy { it.first.url }
            .sortedByDescending { it.second + Random.nextDouble(0.0, 1.15) }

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

    private fun scoreVideo(video: VideoItem, profile: UserAffinityProfile): Double {
        var score = 0.0
        val chKey = video.channel.lowercase(Locale.ROOT)
        score += (profile.channelWeights[chKey] ?: 0.0) * 1.2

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

        if (topKeywords.size >= 2) {
            queries.add("${topKeywords[0]} ${topKeywords[1]}")
        }
        if (topKeywords.size >= 4) {
            queries.add("${topKeywords[2]} ${topKeywords[3]}")
        }
        return queries.distinct()
    }

    private fun extractKeywords(text: String): List<String> {
        return text.lowercase(Locale.ROOT)
            .replace(Regex("[^a-záéíóúüñ0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 4 && it !in STOP_WORDS && it.toIntOrNull() == null }
            .distinct()
    }

    private fun StreamInfoItem.toVideoItem(): VideoItem {
        val bestThumb = thumbnails.lastOrNull()?.url.orEmpty()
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
            url = url.orEmpty()
        )
    }
}
