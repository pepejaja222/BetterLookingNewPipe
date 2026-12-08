package org.schabi.newpipe.ui.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.Locale

data class VideoItem(
    val title: String,
    val channel: String,
    val views: String,
    val duration: String,
    val thumbnailUrl: String,
    val url: String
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

    suspend fun searchVideos(query: String): Result<List<VideoItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val extractor = ServiceList.YouTube.getSearchExtractor(query)
            extractor.fetchPage()
            extractor.initialPage.items
                .filterIsInstance<StreamInfoItem>()
                .map { it.toVideoItem() }
        }
    }

    private fun StreamInfoItem.toVideoItem(): VideoItem {
        val bestThumb = thumbnails.lastOrNull()?.url.orEmpty()
        return VideoItem(
            title = name ?: "Sin título",
            channel = uploaderName ?: "Canal desconocido",
            views = formatViews(viewCount),
            duration = formatDuration(duration),
            thumbnailUrl = bestThumb,
            url = url ?: ""
        )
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
}
