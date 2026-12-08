/**
     * Crea un ExoPlayer optimizado para arranque rápido y seek casi instantáneo:
     * - 30 s de backBuffer en RAM (retroceder 10 s = 0 ms)
     * - SeekParameters.CLOSEST_SYNC (salto inmediato al keyframe más cercano)
     * - Caché en disco compartida
     */
    fun createFastExoPlayer(context: Context, isShort: Boolean = false): androidx.media3.exoplayer.ExoPlayer {
        val loadControl = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                if (isShort) 4_000 else 15_000,
                if (isShort) 25_000 else 60_000,
                if (isShort) 150 else 350,
                if (isShort) 350 else 800
            )
            .setBackBuffer(if (isShort) 15_000 else 30_000, true)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        return androidx.media3.exoplayer.ExoPlayer.Builder(context)
            .setLoadControl(loadControl)
            .build()
            .apply {
                setSeekParameters(androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC)
            }
    }

    /**
     * Pre-descarga en segundo plano los primeros bytes (por defecto 1.8 MB) de un Short
     * directamente en el SimpleCache de disco para que al deslizar arranque en < 150 ms.
     */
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

            val dataSpec = androidx.media3.datasource.DataSpec.Builder()
                .setUri(url)
                .setPosition(0L)
                .setLength(bytesToCache)
                .build()

            androidx.media3.datasource.cache.CacheWriter(cacheDataSource, dataSpec, null, null).cache()
        }
    }
