package org.schabi.newpipe.ui.screens

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.view.TextureView
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Comment
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.ui.data.AppPreferences
import org.schabi.newpipe.ui.data.CommentItem
import org.schabi.newpipe.ui.data.MediaCacheManager
import org.schabi.newpipe.ui.data.NewPipeRepository
import org.schabi.newpipe.ui.data.VideoDetails
import org.schabi.newpipe.ui.data.VideoItem
import org.schabi.newpipe.ui.data.VideoQualityOption
import org.schabi.newpipe.ui.data.YouTubeAccountService

private const val SHORTS_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"

class PersistentShortsState {
    var shorts by mutableStateOf<List<VideoItem>>(emptyList())
    var pageIndex by mutableIntStateOf(0)
    var savedPageIndex by mutableIntStateOf(0)
    var hasMore by mutableStateOf(true)
    var isLoading by mutableStateOf(false)
    var isLoadingMore by mutableStateOf(false)
    var errorMessage by mutableStateOf<String?>(null)
}

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShortsScreen(
    shortsState: PersistentShortsState,
    isActiveTab: Boolean,
    onOpenChannel: (String) -> Unit,
    onOpenDownloadSheet: (VideoDetails) -> Unit,
    onPlayBackground: (StreamInfo) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val exoPlayer = remember(context) {
        MediaCacheManager.createFastExoPlayer(context, isShort = true).apply {
            repeatMode = if (AppPreferences.isShortsAutoAdvanceEnabled(context)) {
                Player.REPEAT_MODE_OFF
            } else {
                Player.REPEAT_MODE_ONE
            }
            playWhenReady = false
        }
    }

    val httpFactory = remember {
        DefaultHttpDataSource.Factory()
            .setUserAgent(SHORTS_USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(12_000)
    }

    var isScreenResumed by remember { mutableStateOf(true) }
    var autoAdvanceEnabled by remember { mutableStateOf(AppPreferences.isShortsAutoAdvanceEnabled(context)) }
    var configVersion by remember { mutableIntStateOf(0) }

    var activeFeedJob by remember { mutableStateOf<Job?>(null) }
    var activeMoreJob by remember { mutableStateOf<Job?>(null) }

    // Pausar Shorts automáticamente cuando la Activity pase a segundo plano
    DisposableEffect(context) {
        val lifecycleOwner = context as? LifecycleOwner
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isScreenResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isScreenResumed = false
                else -> Unit
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose {
            lifecycleOwner?.lifecycle?.removeObserver(observer)
        }
    }

    // Escuchar cambios de idioma/país/cuenta o auto-avance desde Ajustes
    DisposableEffect(context) {
        val prefs = context.getSharedPreferences("${context.packageName}_preferences", Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                "m3_shorts_auto_advance" -> {
                    autoAdvanceEnabled = AppPreferences.isShortsAutoAdvanceEnabled(context)
                }
                "content_country_key",
                "content_language_key",
                "yt_account_logged_in",
                "yt_account_cookies" -> {
                    configVersion += 1
                }
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            runCatching { exoPlayer.stop() }
            runCatching { exoPlayer.release() }
        }
    }

    fun loadInitialShorts(force: Boolean = false) {
        if (!force && shortsState.isLoading) return
        activeFeedJob?.cancel()
        activeMoreJob?.cancel()
        shortsState.isLoadingMore = false

        activeFeedJob = scope.launch {
            try {
                shortsState.isLoading = true
                shortsState.errorMessage = null
                val result = withTimeoutOrNull(18_000L) {
                    NewPipeRepository.loadShortsFeedPage(
                        context = context,
                        pageIndex = 0,
                        existingUrls = emptySet()
                    )
                }
                if (result == null) {
                    shortsState.errorMessage = "Tiempo de espera agotado al cargar Shorts"
                } else {
                    result.onSuccess { list ->
                        val deduped = list.filter { it.url.isNotBlank() }.distinctBy { it.url }
                        if (deduped.isNotEmpty()) {
                            shortsState.shorts = deduped
                            shortsState.pageIndex = 1
                            shortsState.savedPageIndex = 0
                            shortsState.hasMore = true
                            shortsState.errorMessage = null
                        } else {
                            shortsState.errorMessage = "No se encontraron Shorts disponibles"
                        }
                    }.onFailure { err ->
                        shortsState.errorMessage = err.localizedMessage ?: "No se pudieron cargar los Shorts"
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                shortsState.isLoading = false
            }
        }
    }

    fun loadMoreShorts() {
        if (shortsState.isLoading || shortsState.isLoadingMore || !shortsState.hasMore) return
        activeMoreJob = scope.launch {
            try {
                shortsState.isLoadingMore = true
                val existing = shortsState.shorts.map { it.url }.toSet()
                val result = withTimeoutOrNull(15_000L) {
                    NewPipeRepository.loadShortsFeedPage(
                        context = context,
                        pageIndex = shortsState.pageIndex,
                        existingUrls = existing
                    )
                }
                result?.onSuccess { more ->
                    val fresh = more.filter { it.url.isNotBlank() && it.url !in existing }.distinctBy { it.url }
                    if (fresh.isEmpty()) {
                        shortsState.hasMore = false
                    } else {
                        shortsState.shorts = (shortsState.shorts + fresh).distinctBy { it.url }
                        shortsState.pageIndex += 1
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                shortsState.isLoadingMore = false
            }
        }
    }

    LaunchedEffect(configVersion) {
        if (configVersion > 0) {
            shortsState.shorts = emptyList()
            shortsState.pageIndex = 0
            shortsState.savedPageIndex = 0
            shortsState.hasMore = true
            loadInitialShorts(force = true)
        }
    }

    LaunchedEffect(shortsState.shorts.isEmpty()) {
        if (shortsState.shorts.isEmpty() && !shortsState.isLoading && shortsState.errorMessage == null) {
            loadInitialShorts()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        when {
            shortsState.isLoading && shortsState.shorts.isEmpty() -> {
                CircularProgressIndicator(
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            shortsState.errorMessage != null && shortsState.shorts.isEmpty() -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.8f),
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = shortsState.errorMessage ?: "Error al cargar Shorts",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(onClick = { loadInitialShorts(force = true) }) {
                        Text("Reintentar")
                    }
                }
            }

            shortsState.shorts.isNotEmpty() -> {
                val pagerState = rememberPagerState(
                    initialPage = shortsState.savedPageIndex.coerceIn(0, (shortsState.shorts.size - 1).coerceAtLeast(0)),
                    pageCount = { shortsState.shorts.size }
                )

                val currentPage = pagerState.currentPage
                val currentShort = shortsState.shorts.getOrNull(currentPage)
                val currentShortUrl = currentShort?.url.orEmpty()
                val nextShortUrl = shortsState.shorts.getOrNull(currentPage + 1)?.url.orEmpty()

                var currentDetails by remember { mutableStateOf<VideoDetails?>(null) }
                var candidateQualities by remember { mutableStateOf<List<VideoQualityOption>>(emptyList()) }
                var activeQualityIndex by remember { mutableIntStateOf(0) }
                var isShortLoading by remember { mutableStateOf(true) }
                var shortError by remember { mutableStateOf<String?>(null) }
                var retryNonce by remember { mutableIntStateOf(0) }

                var isPlaying by remember { mutableStateOf(false) }
                var isBuffering by remember { mutableStateOf(false) }
                var userPaused by remember { mutableStateOf(false) }
                var showTapFeedback by remember { mutableStateOf(false) }
                var progress by remember { mutableFloatStateOf(0f) }

                var attachedTextureView by remember { mutableStateOf<TextureView?>(null) }

                var isSubscribed by remember { mutableStateOf(false) }
                var currentRating by remember { mutableStateOf("NONE") }

                // Hoja de comentarios
                var showCommentsSheet by remember { mutableStateOf(false) }
                var comments by remember { mutableStateOf<List<CommentItem>>(emptyList()) }
                var commentsNextPage by remember { mutableStateOf<Page?>(null) }
                var isLoadingComments by remember { mutableStateOf(false) }
                var isLoadingMoreComments by remember { mutableStateOf(false) }
                var commentDraft by remember { mutableStateOf("") }
                var isPostingComment by remember { mutableStateOf(false) }

                val shouldPlayNow = isActiveTab && isScreenResumed && !userPaused && shortError == null

                LaunchedEffect(currentPage) {
                    shortsState.savedPageIndex = currentPage
                    if (currentPage >= shortsState.shorts.size - 3) {
                        loadMoreShorts()
                    }
                }

                LaunchedEffect(autoAdvanceEnabled) {
                    exoPlayer.repeatMode = if (autoAdvanceEnabled) {
                        Player.REPEAT_MODE_OFF
                    } else {
                        Player.REPEAT_MODE_ONE
                    }
                }

                // Sincronizar pausa/reanudación con pestaña activa y ciclo de vida
                LaunchedEffect(shouldPlayNow) {
                    if (shouldPlayNow) {
                        if (exoPlayer.mediaItemCount > 0) {
                            exoPlayer.playWhenReady = true
                            exoPlayer.play()
                        }
                    } else {
                        exoPlayer.playWhenReady = false
                        exoPlayer.pause()
                    }
                }

                // Listener del reproductor con fallback automático entre calidades y auto-avance
                DisposableEffect(exoPlayer, candidateQualities, activeQualityIndex, autoAdvanceEnabled, currentPage) {
                    val listener = object : Player.Listener {
                        override fun onIsPlayingChanged(playing: Boolean) {
                            isPlaying = playing
                        }

                        override fun onPlaybackStateChanged(playbackState: Int) {
                            isBuffering = playbackState == Player.STATE_BUFFERING
                            if (playbackState == Player.STATE_READY) {
                                isShortLoading = false
                                shortError = null
                            } else if (playbackState == Player.STATE_ENDED && autoAdvanceEnabled) {
                                val next = currentPage + 1
                                if (next < shortsState.shorts.size) {
                                    scope.launch {
                                        runCatching { pagerState.animateScrollToPage(next) }
                                    }
                                }
                            }
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            val nextIdx = activeQualityIndex + 1
                            if (nextIdx < candidateQualities.size) {
                                activeQualityIndex = nextIdx
                            } else {
                                isShortLoading = false
                                isBuffering = false
                                shortError = "No se pudo reproducir este Short"
                            }
                        }
                    }
                    exoPlayer.addListener(listener)
                    onDispose { exoPlayer.removeListener(listener) }
                }

                // Cargar detalles SOLO cuando cambia la URL del Short actual (nunca al paginar la lista)
                LaunchedEffect(currentShortUrl, retryNonce) {
                    if (currentShortUrl.isBlank()) return@LaunchedEffect

                    userPaused = false
                    isShortLoading = true
                    shortError = null
                    progress = 0f
                    currentDetails = null
                    candidateQualities = emptyList()
                    activeQualityIndex = 0
                    currentRating = "NONE"
                    isSubscribed = false
                    showCommentsSheet = false
                    comments = emptyList()
                    commentsNextPage = null

                    exoPlayer.stop()
                    exoPlayer.clearMediaItems()

                    val result = withTimeoutOrNull(12_000L) {
                        NewPipeRepository.loadVideoDetails(currentShortUrl, context)
                    }

                    if (result == null) {
                        isShortLoading = false
                        shortError = "Tiempo de espera agotado al cargar el Short"
                        return@LaunchedEffect
                    }

                    result.onSuccess { details ->
                        currentDetails = details
                        val ordered = buildShortStreamCandidates(details.qualities)
                        if (ordered.isEmpty()) {
                            isShortLoading = false
                            shortError = "Este Short no tiene streams reproducibles"
                        } else {
                            candidateQualities = ordered
                            activeQualityIndex = 0
                            launch {
                                if (details.channelUrl.isNotBlank()) {
                                    isSubscribed = NewPipeRepository.isSubscribed(context, details.channelUrl)
                                }
                                NewPipeRepository.markVideoAsWatched(context, currentShortUrl, watchedSeconds = 5L)
                            }
                        }
                    }.onFailure { err ->
                        isShortLoading = false
                        shortError = err.localizedMessage ?: "No se pudo cargar este Short"
                    }
                }

                // Preparar el stream seleccionado (o su fallback si falló el primero)
                LaunchedEffect(candidateQualities, activeQualityIndex) {
                    val option = candidateQualities.getOrNull(activeQualityIndex) ?: return@LaunchedEffect
                    val cachedFactory = MediaCacheManager.buildVideoDataSourceFactory(context, httpFactory)
                    val sourceFactory = ProgressiveMediaSource.Factory(cachedFactory)

                    val mediaSource = if (option.audioUrl != null) {
                        val videoSrc = sourceFactory.createMediaSource(MediaItem.fromUri(option.videoUrl))
                        val audioSrc = sourceFactory.createMediaSource(MediaItem.fromUri(option.audioUrl))
                        MergingMediaSource(videoSrc, audioSrc)
                    } else {
                        sourceFactory.createMediaSource(MediaItem.fromUri(option.videoUrl))
                    }

                    exoPlayer.setMediaSource(mediaSource)
                    exoPlayer.prepare()
                    exoPlayer.playWhenReady = isActiveTab && isScreenResumed && !userPaused
                }

                // Precarga ligera del SIGUIENTE Short únicamente (1 solo, tras estabilizar el actual)
                LaunchedEffect(nextShortUrl, isShortLoading) {
                    if (nextShortUrl.isBlank() || isShortLoading || !isActiveTab) return@LaunchedEffect
                    delay(900L)
                    NewPipeRepository.prefetchVideoDetails(nextShortUrl)
                    val nextDetails = withTimeoutOrNull(4_000L) {
                        NewPipeRepository.loadVideoDetails(nextShortUrl, context).getOrNull()
                    } ?: return@LaunchedEffect
                    val nextOption = buildShortStreamCandidates(nextDetails.qualities).firstOrNull()
                        ?: return@LaunchedEffect
                    MediaCacheManager.precacheStreamChunk(
                        context = context,
                        upstreamFactory = httpFactory,
                        url = nextOption.videoUrl,
                        bytesToCache = 650_000L
                    )
                }

                // Bucle de barra de progreso activo SOLO cuando la pestaña y el vídeo están activos
                LaunchedEffect(isActiveTab, isScreenResumed, isPlaying) {
                    while (isActiveTab && isScreenResumed && isPlaying) {
                        val dur = exoPlayer.duration
                        val pos = exoPlayer.currentPosition
                        if (dur > 0L) {
                            progress = (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                        }
                        delay(200L)
                    }
                }

                LaunchedEffect(showTapFeedback) {
                    if (showTapFeedback) {
                        delay(650L)
                        showTapFeedback = false
                    }
                }

                VerticalPager(
                    state = pagerState,
                    key = { idx -> shortsState.shorts[idx].url },
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    val shortItem = shortsState.shorts[page]
                    val isCurrentPage = page == currentPage
                    val detailsForPage = if (isCurrentPage) currentDetails else null

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                            .clickable(
                                enabled = isCurrentPage,
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() }
                            ) {
                                if (shortError != null) return@clickable
                                if (exoPlayer.isPlaying) {
                                    userPaused = true
                                    exoPlayer.pause()
                                } else {
                                    userPaused = false
                                    exoPlayer.play()
                                }
                                showTapFeedback = true
                            }
                    ) {
                        // Miniatura siempre debajo como fondo instantáneo mientras arranca el primer fotograma
                        AsyncImage(
                            model = shortItem.thumbnailUrl,
                            contentDescription = shortItem.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Renderizar TextureView SOLO en la página actual y sin re-enlazar en cada recomposición
                        if (isCurrentPage && shortError == null) {
                            AndroidView(
                                factory = { ctx ->
                                    TextureView(ctx).apply {
                                        layoutParams = FrameLayout.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT
                                        )
                                        attachedTextureView = this
                                        exoPlayer.setVideoTextureView(this)
                                    }
                                },
                                update = { view ->
                                    if (attachedTextureView !== view) {
                                        attachedTextureView = view
                                        exoPlayer.setVideoTextureView(view)
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        // Degradado inferior para legibilidad de título y controles
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(250.dp)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                                    )
                                )
                        )

                        // Estado de carga o error (nunca spinner infinito)
                        if (isCurrentPage) {
                            when {
                                shortError != null -> {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(Color.Black.copy(alpha = 0.72f))
                                            .padding(horizontal = 24.dp, vertical = 20.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ErrorOutline,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(36.dp)
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = shortError ?: "Error al reproducir",
                                            color = Color.White,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Spacer(modifier = Modifier.height(12.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Button(onClick = { retryNonce += 1 }) {
                                                Text("Reintentar")
                                            }
                                            if (currentPage + 1 < shortsState.shorts.size) {
                                                OutlinedButton(onClick = {
                                                    scope.launch {
                                                        pagerState.animateScrollToPage(currentPage + 1)
                                                    }
                                                }) {
                                                    Text("Siguiente", color = Color.White)
                                                }
                                            }
                                        }
                                    }
                                }

                                isShortLoading || isBuffering -> {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 3.dp,
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .size(40.dp)
                                    )
                                }
                            }
                        }

                        // Indicador visual al pausar/reanudar con toque
                        AnimatedVisibility(
                            visible = isCurrentPage && (showTapFeedback || userPaused),
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier.align(Alignment.Center)
                        ) {
                            Surface(
                                color = Color.Black.copy(alpha = 0.55f),
                                shape = CircleShape,
                                modifier = Modifier.size(64.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (userPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(36.dp)
                                    )
                                }
                            }
                        }

                        // Botón superior de recarga manual
                        IconButton(
                            onClick = { loadInitialShorts(force = true) },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .statusBarsPadding()
                                .padding(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Recargar Shorts",
                                tint = Color.White
                            )
                        }

                        // Columna derecha de acciones (Like, Dislike, Comentarios, Compartir, Descargar, Audio)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .navigationBarsPadding()
                                .padding(end = 12.dp, bottom = 26.dp)
                        ) {
                            ShortActionButton(
                                icon = Icons.Default.ThumbUp,
                                label = detailsForPage?.likesText?.ifBlank { "Me gusta" } ?: "Me gusta",
                                highlighted = isCurrentPage && currentRating == "LIKE",
                                onClick = {
                                    val next = if (currentRating == "LIKE") "NONE" else "LIKE"
                                    currentRating = next
                                    if (YouTubeAccountService.isAccountActive(context)) {
                                        scope.launch {
                                            YouTubeAccountService.rateVideoWithAccount(context, shortItem.url, next)
                                        }
                                    }
                                }
                            )

                            ShortActionButton(
                                icon = Icons.Default.ThumbDown,
                                label = "No me gusta",
                                highlighted = isCurrentPage && currentRating == "DISLIKE",
                                onClick = {
                                    val next = if (currentRating == "DISLIKE") "NONE" else "DISLIKE"
                                    currentRating = next
                                    if (YouTubeAccountService.isAccountActive(context)) {
                                        scope.launch {
                                            YouTubeAccountService.rateVideoWithAccount(context, shortItem.url, next)
                                        }
                                    }
                                }
                            )

                            ShortActionButton(
                                icon = Icons.Default.Comment,
                                label = "Comentarios",
                                onClick = {
                                    showCommentsSheet = true
                                    if (comments.isEmpty() && !isLoadingComments) {
                                        scope.launch {
                                            isLoadingComments = true
                                            NewPipeRepository.loadComments(shortItem.url)
                                                .onSuccess { res ->
                                                    comments = res.comments
                                                    commentsNextPage = res.nextPage
                                                }
                                            isLoadingComments = false
                                        }
                                    }
                                }
                            )

                            ShortActionButton(
                                icon = Icons.Default.Share,
                                label = "Compartir",
                                onClick = {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, detailsForPage?.title ?: shortItem.title)
                                        putExtra(Intent.EXTRA_TEXT, shortItem.url)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Compartir Short"))
                                }
                            )

                            ShortActionButton(
                                icon = Icons.Default.Download,
                                label = "Descargar",
                                onClick = {
                                    val ready = detailsForPage
                                    if (ready != null) {
                                        onOpenDownloadSheet(ready)
                                    } else {
                                        Toast.makeText(context, "Espera a que cargue el Short", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            )

                            ShortActionButton(
                                icon = Icons.Default.Headphones,
                                label = "Audio",
                                onClick = {
                                    val ready = detailsForPage
                                    if (ready != null) {
                                        userPaused = true
                                        exoPlayer.pause()
                                        onPlayBackground(ready.rawStreamInfo)
                                    }
                                }
                            )
                        }

                        // Información inferior izquierda (Canal + botón suscribirse + título)
                        val displayChannel = detailsForPage?.channelName?.ifBlank { shortItem.channel } ?: shortItem.channel
                        val displayAvatar = detailsForPage?.channelAvatarUrl?.ifBlank { shortItem.channelAvatarUrl }
                            ?: shortItem.channelAvatarUrl
                        val displayChannelUrl = detailsForPage?.channelUrl?.ifBlank { shortItem.channelUrl }
                            ?: shortItem.channelUrl
                        val displayTitle = detailsForPage?.title?.ifBlank { shortItem.title } ?: shortItem.title

                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .navigationBarsPadding()
                                .padding(start = 14.dp, end = 86.dp, bottom = 24.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer)
                                        .clickable(enabled = displayChannelUrl.isNotBlank()) {
                                            onOpenChannel(displayChannelUrl)
                                        }
                                ) {
                                    if (displayAvatar.isNotBlank()) {
                                        AsyncImage(
                                            model = displayAvatar,
                                            contentDescription = displayChannel,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text(
                                            text = displayChannel.firstOrNull()?.uppercase() ?: "C",
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                Text(
                                    text = displayChannel,
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .clickable(enabled = displayChannelUrl.isNotBlank()) {
                                            onOpenChannel(displayChannelUrl)
                                        }
                                )

                                if (isCurrentPage && displayChannelUrl.isNotBlank()) {
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = if (isSubscribed) Color.White.copy(alpha = 0.25f) else Color.White,
                                        modifier = Modifier.clickable {
                                            scope.launch {
                                                NewPipeRepository.toggleSubscription(
                                                    context = context,
                                                    channelName = displayChannel,
                                                    channelUrl = displayChannelUrl,
                                                    channelAvatarUrl = displayAvatar
                                                ).onSuccess { nowSub ->
                                                    isSubscribed = nowSub
                                                }
                                            }
                                        }
                                    ) {
                                        Text(
                                            text = if (isSubscribed) "Suscrito" else "Suscribirse",
                                            color = if (isSubscribed) Color.White else Color.Black,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                text = displayTitle,
                                color = Color.White,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Barra de progreso fina abajo del todo
                        if (isCurrentPage) {
                            LinearProgressIndicator(
                                progress = { progress },
                                color = Color.White,
                                trackColor = Color.White.copy(alpha = 0.22f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.5.dp)
                                    .align(Alignment.BottomCenter)
                            )
                        }
                    }
                }

                // BottomSheet de comentarios del Short actual
                if (showCommentsSheet) {
                    ModalBottomSheet(
                        onDismissRequest = { showCommentsSheet = false },
                        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(460.dp)
                                .padding(horizontal = 16.dp)
                        ) {
                            Text(
                                text = "Comentarios",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(8.dp))

                            if (YouTubeAccountService.isAccountActive(context)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    OutlinedTextField(
                                        value = commentDraft,
                                        onValueChange = { commentDraft = it },
                                        placeholder = { Text("Añade un comentario...") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        enabled = commentDraft.isNotBlank() && !isPostingComment,
                                        onClick = {
                                            val text = commentDraft.trim()
                                            scope.launch {
                                                isPostingComment = true
                                                val ok = YouTubeAccountService.postCommentWithAccount(
                                                    context = context,
                                                    videoUrl = currentShortUrl,
                                                    commentText = text
                                                )
                                                if (ok) {
                                                    commentDraft = ""
                                                    Toast.makeText(context, "Comentario publicado", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    Toast.makeText(context, "No se pudo publicar el comentario", Toast.LENGTH_SHORT).show()
                                                }
                                                isPostingComment = false
                                            }
                                        }
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Enviar")
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                            }

                            HorizontalDivider()

                            when {
                                isLoadingComments -> {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        CircularProgressIndicator()
                                    }
                                }

                                comments.isEmpty() -> {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        Text(
                                            text = "No hay comentarios disponibles",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                else -> {
                                    LazyColumn(
                                        contentPadding = PaddingValues(vertical = 8.dp),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        items(comments.distinctBy { it.id }, key = { it.id }) { item ->
                                            Row(
                                                verticalAlignment = Alignment.Top,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 8.dp)
                                            ) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .clip(CircleShape)
                                                        .background(MaterialTheme.colorScheme.secondaryContainer)
                                                ) {
                                                    if (item.avatarUrl.isNotBlank()) {
                                                        AsyncImage(
                                                            model = item.avatarUrl,
                                                            contentDescription = item.author,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize()
                                                        )
                                                    } else {
                                                        Text(
                                                            text = item.author.firstOrNull()?.uppercase() ?: "U",
                                                            style = MaterialTheme.typography.labelSmall
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = if (item.dateText.isNotBlank()) "${item.author} • ${item.dateText}" else item.author,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    Spacer(modifier = Modifier.height(2.dp))
                                                    Text(
                                                        text = item.text,
                                                        style = MaterialTheme.typography.bodyMedium
                                                    )
                                                }
                                            }
                                            HorizontalDivider()
                                        }

                                        val next = commentsNextPage
                                        if (next != null) {
                                            item {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = 8.dp)
                                                ) {
                                                    if (isLoadingMoreComments) {
                                                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                                    } else {
                                                        TextButton(onClick = {
                                                            scope.launch {
                                                                isLoadingMoreComments = true
                                                                NewPipeRepository.loadMoreComments(currentShortUrl, next)
                                                                    .onSuccess { more ->
                                                                        comments = (comments + more.comments).distinctBy { it.id }
                                                                        commentsNextPage = more.nextPage
                                                                    }
                                                                isLoadingMoreComments = false
                                                            }
                                                        }) {
                                                            Text("Cargar más comentarios")
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShortActionButton(
    icon: ImageVector,
    label: String,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Surface(
            color = if (highlighted) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.42f),
            shape = CircleShape,
            modifier = Modifier.size(44.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1
        )
    }
}

private fun buildShortStreamCandidates(qualities: List<VideoQualityOption>): List<VideoQualityOption> {
    if (qualities.isEmpty()) return emptyList()
    // Priorizar streams progresivos (arranque inmediato) <= 1080p y después HD con audio fusionado
    val progressive = qualities.filter { it.audioUrl == null }
    val merged = qualities.filter { it.audioUrl != null }
    val preferred = progressive.filter { parseShortRes(it.label) in 480..1080 } +
        merged.filter { parseShortRes(it.label) in 480..1080 } +
        progressive +
        merged
    return preferred.distinctBy { "${it.videoUrl}|${it.audioUrl.orEmpty()}" }
}

private fun parseShortRes(label: String): Int =
    label.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
