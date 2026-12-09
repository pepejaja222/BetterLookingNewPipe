package org.schabi.newpipe.ui.data

import android.content.Context
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.util.Locale
import kotlin.math.exp
import kotlin.random.Random

object LocalRecommendationEngine {

    private const val PREFS_NAME = "local_reco_engine_prefs"
    private const val KEY_RECENT_SEARCHES = "recent_search_topics"
    private const val KEY_DISMISSED_URLS = "dismissed_video_urls"
    private const val KEY_BLOCKED_CHANNELS = "blocked_channel_urls"

    private val LATIN_LANGUAGES = setOf(
        "es", "en", "pt", "fr", "de", "it", "ca", "gl", "eu", "nl", "pl", "ro", "sv", "no", "da", "fi", "tr"
    )

    private val STOP_WORDS = setOf(
        "para", "como", "con", "sin", "por", "los", "las", "del", "una", "uno", "unos",
        "unas", "que", "qué", "cómo", "cuando", "donde", "este", "esta", "estos", "estas",
        "pero", "más", "mas", "muy", "todo", "todos", "toda", "todas", "sobre", "entre",
        "desde", "hasta", "hacer", "hace", "video", "vídeo", "official", "oficial", "the",
        "and", "for", "with", "from", "this", "that", "how", "what", "why", "you", "your",
        "new", "best", "full", "part", "parte", "capítulo", "episodio", "live", "directo",
        "shorts", "short", "2024", "2025", "2026"
    )

    private data class UserAffinityProfile(
        val channelWeights: Map<String, Double>,
        val channelUrls: Map<String, String>,
        val topicWeights: Map<String, Double>,
        val watchedUrls: Set<String>,
        val seedVideoUrls: List<String>,
        val searchTopics: List<String>,
        val dismissedUrls: Set<String>,
        val blockedChannels: Set<String>,
        val userConsumesNonLatin: Boolean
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

    private fun containsNonLatinScript(text: String): Boolean {
        for (ch in text) {
            val code = ch.code
            // Árabe, Hebreo, Cirílico, Devanagari/Indico, Tailandés, Coreano/Chino/Japonés
            if (code in 0x0590..0x06FF ||
                code in 0x0750..0x077F ||
                code in 0x08A0..0x08FF ||
                code in 0x0400..0x04FF ||
                code in 0x0900..0x0E7F ||
                code in 0x3040..0x30FF ||
                code in 0x4E00..0x9FFF ||
                code in 0xAC00..0xD7AF
            ) {
                return true
            }
        }
        return false
    }

    /** Evita que recomendaciones genéricas metan vídeos en árabe/hindi/etc. cuando tu app está en un idioma latino */
    fun isLanguageScriptAllowed(
        context: Context,
        title: String,
        allowNonLatinOverride: Boolean = false
    ): Boolean {
        if (allowNonLatinOverride) return true
        val lang = AppPreferences.getContentLanguage(context).trim().lowercase(Locale.ROOT)
        if (lang !in LATIN_LANGUAGES) return true
        return !containsNonLatinScript(title)
    }

    private fun buildUserProfile(context: Context): UserAffinityProfile {
        val db = NewPipeDatabase.getInstance(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        val channelWeights = mutableMapOf<String, Double>()
        val channelUrls = mutableMapOf<String, String>()
        val topicWeights = mutableMapOf<String, Double>()
        val watchedUrls = mutableSetOf<String>()
        val weightedSeeds = mutableListOf<Pair<String, Double>>()
        var nonLatinHits = 0

        val historyEntries = runCatching {
            db.streamHistoryDAO().history.blockingFirst(mutableListOf())
        }.getOrDefault(emptyList())

        historyEntries.take(60).forEachIndexed { index, entry ->
            val item = entry.toStreamInfoItem()
            val url = item.url.orEmpty()
            val title = item.name.orEmpty()
            if (url.isNotBlank()) watchedUrls.add(url)
            if (containsNonLatinScript(title)) nonLatinHits += 1

            val recencyWeight = exp(-0.05 * index)
            val channelName = item.uploaderName.orEmpty().trim()
            val channelUrl = item.uploaderUrl.orEmpty().trim()

            if (channelName.isNotBlank()) {
                val key = channelName.lowercase(Locale.ROOT)
                channelWeights[key] = (channelWeights[key] ?: 0.0) + (3.0 * recencyWeight)
                if (channelUrl.isNotBlank()) channelUrls[key] = channelUrl
            }
            extractKeywords(title).forEach { kw ->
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
                val title = item.name.orEmpty()
                val channelName = item.uploaderName.orEmpty().trim()
                val channelUrl = item.uploaderUrl.orEmpty().trim()
                if (channelName.isNotBlank()) {
                    val key = channelName.lowercase(Locale.ROOT)
                    channelWeights[key] = (channelWeights[key] ?: 0.0) + 3.5
                    if (channelUrl.isNotBlank()) channelUrls[key] = channelUrl
                }
                extractKeywords(title).forEach { kw ->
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
            if (containsNonLatinScript(query)) nonLatinHits += 2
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
            blockedChannels = prefs.getStringSet(KEY_BLOCKED_CHANNELS, emptySet()).orEmpty(),
            userConsumesNonLatin = nonLatinHits >= 2
        )
    }

    private fun defaultDiscoveryQueries(context: Context): List<String> {
        return when (AppPreferences.getContentLanguage(context).lowercase(Locale.ROOT)) {
            "en" -> listOf("technology review", "science documentary", "gaming news", "podcasts")
            "pt" -> listOf("tecnologia brasil", "curiosidades ciencia", "documentario completo", "jogos")
            "fr" -> listOf("technologie france", "documentaire science", "actualité jeux vidéo")
            "de" -> listOf("technologie deutsch", "dokumentation wissenschaft", "gaming news deutsch")
            else -> listOf(
                "tecnología análisis español",
                "curiosidades ciencia español",
                "documental completo español",
                "videojuegos noticias español",
                "podcast entrevista español"
            )
        }
    }

    suspend fun generatePersonalizedPage(
        context: Context,
        pageIndex: Int,
        existingUrls: Set<String>
    ): List<VideoItem> = withContext(Dispatchers.IO) {
        AppPreferences.syncExtractorLocalization(context)
        val profile = buildUserProfile(context)
        val shortsAllowed = AppPreferences.areShortsEnabled(context)

        fun isValid(item: VideoItem): Boolean {
            if (item.url.isBlank() || item.title.isBlank()) return false
            if (item.url in existingUrls || item.url in profile.dismissedUrls) return false
            if (item.channelUrl.isNotBlank() && item.channelUrl in profile.blockedChannels) return false
            if (!shortsAllowed && NewPipeRepository.isShortVideo(item)) return false
            if (item.url.contains("/shorts/", ignoreCase = true)) return false
            if (!isLanguageScriptAllowed(context, item.title, profile.userConsumesNonLatin)) return false
            if (pageIndex < 3 && item.url in profile.watchedUrls) return false
            return true
        }

        // Usuario nuevo sin historial local: combinar Tendencias filtradas + búsquedas en su idioma
        if (profile.channelUrls.isEmpty() && profile.seedVideoUrls.isEmpty() && profile.searchTopics.isEmpty()) {
            val trending = NewPipeRepository.loadTrending(resetPage = pageIndex == 0)
                .getOrDefault(emptyList())
                .filter(::isValid)
                .distinctBy { it.url }

            if (trending.size >= 8) return@withContext trending

            val fallbackQuery = defaultDiscoveryQueries(context)[pageIndex % defaultDiscoveryQueries(context).size]
            val searched = NewPipeRepository.runBlockingWithTimeout(6_500L) {
                val extractor = ServiceList.YouTube.getSearchExtractor(fallbackQuery)
                extractor.fetchPage()
                extractor.initialPage.items
                    .filterIsInstance<StreamInfoItem>()
                    .map { it.toVideoItem() }
                    .filter(::isValid)
            }.orEmpty()

            return@withContext (trending + searched).distinctBy { it.url }
        }

        val candidates = coroutineScope {
            val tasks = mutableListOf<Deferred<List<Pair<VideoItem, Double>>>>()

            // A) Top 2 canales por afinidad (timeout realista de 7 s)
            val rankedChannels = profile.channelWeights.entries
                .sortedByDescending { it.value }
                .mapNotNull { entry -> profile.channelUrls[entry.key]?.let { it to entry.value } }
                .distinctBy { it.first }

            if (rankedChannels.isNotEmpty()) {
                val start = (pageIndex * 2) % rankedChannels.size
                (0 until minOf(2, rankedChannels.size)).forEach { offset ->
                    val (chUrl, affinity) = rankedChannels[(start + offset) % rankedChannels.size]
                    tasks += async {
                        NewPipeRepository.runBlockingWithTimeout(7_000L) {
                            val info = ChannelInfo.getInfo(ServiceList.YouTube, chUrl)
                            val chAvatar = YouTubeAccountService.normalizeImageUrl(
                                info.avatars.lastOrNull()?.url.orEmpty()
                            )
                            val firstTab = info.tabs.firstOrNull() ?: return@runBlockingWithTimeout emptyList()
                            ChannelTabInfo.getInfo(ServiceList.YouTube, firstTab)
                                .relatedItems
                                .filterIsInstance<StreamInfoItem>()
                                .map { it.toVideoItem(fallbackAvatar = chAvatar) }
                                .filter(::isValid)
                                .take(6)
                                .mapIndexed { idx, v -> v to (affinity + (6 - idx) * 0.45 + 2.5) }
                        }.orEmpty()
                    }
                }
            }

            // B) 2 vídeos semilla (relacionados directos de YouTube)
            if (profile.seedVideoUrls.isNotEmpty()) {
                val start = (pageIndex * 2) % profile.seedVideoUrls.size
                (0 until minOf(2, profile.seedVideoUrls.size)).forEach { offset ->
                    val seedUrl = profile.seedVideoUrls[(start + offset) % profile.seedVideoUrls.size]
                    tasks += async {
                        NewPipeRepository.runBlockingWithTimeout(7_000L) {
                            val info = StreamInfo.getInfo(ServiceList.YouTube, seedUrl)
                            info.relatedItems
                                .filterIsInstance<StreamInfoItem>()
                                .map { it.toVideoItem() }
                                .filter(::isValid)
                                .take(8)
                                .map { v -> v to (scoreVideo(v, profile) + 2.2) }
                        }.orEmpty()
                    }
                }
            }

            // C) Descubrimiento por temática real del usuario
            val queries = buildDiscoveryQueries(profile)
            if (queries.isNotEmpty()) {
                val query = queries[pageIndex % queries.size]
                tasks += async {
                    NewPipeRepository.runBlockingWithTimeout(6_500L) {
                        val extractor = ServiceList.YouTube.getSearchExtractor(query)
                        extractor.fetchPage()
                        extractor.initialPage.items
                            .filterIsInstance<StreamInfoItem>()
                            .map { it.toVideoItem() }
                            .filter(::isValid)
                            .take(6)
                            .map { v -> v to (scoreVideo(v, profile) + 1.4) }
                    }.orEmpty()
                }
            }

            tasks.awaitAll().flatten().toMutableList()
        }

        // Respaldo si hubo pocos resultados
        if (candidates.size < 8) {
            val trending = NewPipeRepository.loadTrending(resetPage = pageIndex == 0)
                .getOrDefault(emptyList())
                .filter(::isValid)
                .take(10)
            trending.forEach { candidates.add(it to scoreVideo(it, profile)) }
        }

        val sorted = candidates
            .distinctBy { it.first.url }
            .sortedByDescending { it.second + Random.nextDouble(0.0, 0.9) }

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
        AppPreferences.syncExtractorLocalization(context)
        val profile = buildUserProfile(context)
        val langSuffix = when (AppPreferences.getContentLanguage(context).lowercase(Locale.ROOT)) {
            "en" -> "#shorts"
            "pt" -> "#shorts portugues"
            "fr" -> "#shorts francais"
            "de" -> "#shorts deutsch"
            else -> "#shorts español"
        }

        val queries = buildDiscoveryQueries(profile)
            .map { "$it #shorts" }
            .ifEmpty {
                defaultDiscoveryQueries(context).map { "$it $langSuffix" }
            }

        val selectedQueries = listOf(
            queries[pageIndex % queries.size],
            queries[(pageIndex + 1) % queries.size]
        ).distinct()

        val found = coroutineScope {
            selectedQueries.map { q ->
                async {
                    NewPipeRepository.runBlockingWithTimeout(6_500L) {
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
                    }.orEmpty()
                }
            }.awaitAll().flatten()
        }

        found
            .filter {
                it.url.isNotBlank() &&
                    it.url !in existingUrls &&
                    it.url !in profile.dismissedUrls &&
                    isLanguageScriptAllowed(context, it.title, profile.userConsumesNonLatin) &&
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
        queries.addAll(profile.searchTopics.take(4))
        val topChannels = profile.channelWeights.entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(2)
        queries.addAll(topChannels)
        val topKeywords = profile.topicWeights.entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(4)
        if (topKeywords.size >= 2) queries.add("${topKeywords[0]} ${topKeywords[1]}")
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
        val bestThumb = YouTubeAccountService.normalizeImageUrl(
            thumbnails.firstOrNull { it.width in 320..640 }?.url
                ?: thumbnails.lastOrNull()?.url.orEmpty()
        )
        val avatar = YouTubeAccountService.normalizeImageUrl(
            uploaderAvatars.lastOrNull()?.url.orEmpty().ifBlank { fallbackAvatar }
        )
        val formattedDuration = when {
            streamType == StreamType.LIVE_STREAM || streamType == StreamType.AUDIO_LIVE_STREAM -> "EN VIVO"
            duration <= 0 -> ""
            duration >= 3600 -> String.format(Locale.US, "%d:%02d:%02d", duration / 3600, (duration % 3600) / 60, duration % 60)
            else -> String.format(Locale.US, "%02d:%02d", (duration % 3600) / 60, duration % 60)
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
