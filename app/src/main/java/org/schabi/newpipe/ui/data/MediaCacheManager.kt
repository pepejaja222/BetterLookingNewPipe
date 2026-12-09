package org.schabi.newpipe.ui.data

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import coil.Coil
import coil.ImageLoader
import coil.annotation.ExperimentalCoilApi
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.util.InfoCache
import java.io.File
import java.util.Locale

@OptIn(UnstableApi::class, ExperimentalCoilApi::class)
object MediaCacheManager {

    private const val IMAGE_CACHE_DIR = "compose_image_cache"
    private const val VIDEO_CACHE_DIR = "compose_video_cache"

    @Volatile
    private var videoSimpleCache: SimpleCache? = null

    @Volatile
    private var currentVideoCacheLimitMb: Int = -1

    private fun imageCacheDir(context: Context): File =
        File(context.cacheDir, IMAGE_CACHE_DIR)

    private fun videoCacheDir(context: Context): File =
        File(context.cacheDir, VIDEO_CACHE_DIR)

    fun applyImageCacheConfig(context: Context) {
        val appContext = context.applicationContext
        val maxMb = AppPreferences.getImageCacheSizeMb(appContext)
        val builder = ImageLoader.Builder(appContext)
            .okHttpClient(YouTubeAccountService.sharedHttpClient)
            .crossfade(true)
            .respectCacheHeaders(false)
            .memoryCache {
                MemoryCache.Builder(appContext)
                    .maxSizePercent(if (maxMb > 0) 0.25 else 0.05)
                    .build()
            }

        if (maxMb > 0) {
            builder
                .diskCachePolicy(CachePolicy.ENABLED)
                .diskCache {
                    DiskCache.Builder()
                        .directory(imageCacheDir(appContext))
                        .maxSizeBytes(maxMb.toLong() * 1024L * 1024L)
                        .build()
                }
        } else {
            builder.diskCachePolicy(CachePolicy.DISABLED)
        }

        Coil.setImageLoader(builder.build())
    }

    @Synchronized
    fun getOrCreateVideoCache(context: Context): SimpleCache? {
        val appContext = context.applicationContext
        val desiredMb = AppPreferences.getVideoCacheSizeMb(appContext)

        if (desiredMb <= 0) {
            releaseVideoCacheLocked()
            return null
        }

        if (videoSimpleCache != null && currentVideoCacheLimitMb == desiredMb) {
            return videoSimpleCache
        }

        releaseVideoCacheLocked()
        val dir = videoCacheDir(appContext).apply { mkdirs() }
        val maxBytes = desiredMb.toLong() * 1024L * 1024L

        return runCatching {
            SimpleCache(
                dir,
                LeastRecentlyUsedCacheEvictor(maxBytes),
                StandaloneDatabaseProvider(appContext)
            ).also {
                videoSimpleCache = it
                currentVideoCacheLimitMb = desiredMb
            }
        }.getOrNull()
    }

    fun buildVideoDataSourceFactory(
        context: Context,
        upstreamFactory: DataSource.Factory
    ): DataSource.Factory {
        val cache = getOrCreateVideoCache(context) ?: return upstreamFactory
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    fun createFastExoPlayer(context: Context, isShort: Boolean = false): ExoPlayer {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                if (isShort) 4_000 else 15_000,
                if (isShort) 25_000 else 60_000,
                if (isShort) 150 else 350,
                if (isShort) 350 else 800
            )
            .setBackBuffer(if (isShort) 15_000 else 30_000, true)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        return ExoPlayer.Builder(context)
            .setLoadControl(loadControl)
            .build()
            .apply {
                setSeekParameters(SeekParameters.CLOSEST_SYNC)
            }
    }

    suspend fun precacheStreamChunk(
        context: Context,
        upstreamFactory: DataSource.Factory,
        url: String,
        bytesToCache: Long = 1_800_000L
    ) = withContext(Dispatchers.IO) {
        if (url.isBlank() || url.contains(".m3u8", ignoreCase = true)) return@withContext
        val cache = getOrCreateVideoCache(context) ?: return@withContext
        runCatching {
            val cacheDataSource = CacheDataSource.Factory()
                .setCache(cache)
                .setUpstreamDataSourceFactory(upstreamFactory)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                .createDataSource()

            val dataSpec = DataSpec.Builder()
                .setUri(url)
                .setPosition(0L)
                .setLength(bytesToCache)
                .build()

            CacheWriter(cacheDataSource, dataSpec, null, null).cache()
        }
    }

    @Synchronized
    private fun releaseVideoCacheLocked() {
        runCatching { videoSimpleCache?.release() }
        videoSimpleCache = null
        currentVideoCacheLimitMb = -1
    }

    suspend fun getImageCacheUsageBytes(context: Context): Long = withContext(Dispatchers.IO) {
        dirSizeBytes(imageCacheDir(context))
    }

    suspend fun getVideoCacheUsageBytes(context: Context): Long = withContext(Dispatchers.IO) {
        dirSizeBytes(videoCacheDir(context)) +
            dirSizeBytes(File(context.cacheDir, "exoplayer"))
    }

    suspend fun clearImageCache(context: Context) = withContext(Dispatchers.IO) {
        runCatching {
            val loader = Coil.imageLoader(context)
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
        }
        runCatching { imageCacheDir(context).deleteRecursively() }
        applyImageCacheConfig(context)
    }

    suspend fun clearVideoCache(context: Context) = withContext(Dispatchers.IO) {
        synchronized(this@MediaCacheManager) {
            releaseVideoCacheLocked()
        }
        runCatching { videoCacheDir(context).deleteRecursively() }
        runCatching { File(context.cacheDir, "exoplayer").deleteRecursively() }
    }

    suspend fun clearMetadataCache() = withContext(Dispatchers.IO) {
        runCatching { InfoCache.getInstance().clearCache() }
        runCatching { NewPipeRepository.clearCache() }
    }

    fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            String.format(Locale.getDefault(), "%.2f GB", mb / 1024.0)
        } else {
            String.format(Locale.getDefault(), "%.1f MB", mb)
        }
    }

    private fun dirSizeBytes(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { dirSizeBytes(it) } ?: 0L
    }
}
