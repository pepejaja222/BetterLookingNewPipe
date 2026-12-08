package org.schabi.newpipe.ui.screens

import android.content.Intent
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.net.Uri
import android.view.TextureView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.ui.components.SafeBottomSheet
import org.schabi.newpipe.ui.components.SafeOutlinedTextField
import org.schabi.newpipe.ui.data.AppPreferences
import org.schabi.newpipe.ui.data.CommentItem
import org.schabi.newpipe.ui.data.MediaCacheManager
import org.schabi.newpipe.ui.data.NewPipeRepository
import org.schabi.newpipe.ui.data.PlaylistItem
import org.schabi.newpipe.ui.data.VideoDetails
import org.schabi.newpipe.ui.data.VideoItem
import org.schabi.newpipe.ui.data.VideoQualityOption
import org.schabi.newpipe.ui.data.YouTubeAccountService

private const val PLAYER_POOL_SIZE = 3

class PersistentShortsState {
    var shorts by mutableStateOf<List<VideoItem>>(emptyList())
    var pageIndex by mutableIntStateOf(0)
    var isLoading by mutableStateOf(false)
    var isLoadingMore by mutableStateOf(false)
    var errorMessage by mutableStateOf<String?>(null)
}

@OptIn(ExperimentalFoundationApi::class, UnstableApi::class)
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
    val isGoogleAccount = AppPreferences.isYouTubeAccountLoggedIn(context)

    val httpDataSourceFactory = remember {
        DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
            .setDefaultRequestProperties(
                mapOf("Referer" to "https://www.youtube.com/", "Origin" to "https://www.youtube.com")
            )
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(6_000)
            .setReadTimeoutMs(8_000)
    }

    // Pool de 3 ExoPlayers (anterior, actual y siguiente) con caché y seek rápido
    val playerPool = remember(context) {
        List(PLAYER_POOL_SIZE) {
            MediaCacheManager.createFastExoPlayer(context, isShort = true).apply {
                repeatMode = Player.REPEAT_MODE_ONE
                playWhenReady = false
            }
        }
    }

    val loadedUrlBySlot = remember { mutableStateMapOf<Int, String>() }
    val detailsCache = remember { mutableStateMapOf<String, VideoDetails>() }
    val firstFrameBySlot = remember { mutableStateMapOf(0 to false, 1 to false, 2 to false) }
    val videoSizeBySlot = remember { mutableStateMapOf(0 to (0 to 0), 1 to (0 to 0), 2 to (0 to 0)) }

    DisposableEffect(playerPool) {
        val listeners = playerPool.mapIndexed { slot, player ->
            val listener = object : Player.Listener {
                override fun onRenderedFirstFrame() {
                    firstFrameBySlot[slot] = true
                }

                override fun onVideoSizeChanged(size: VideoSize) {
                    if (size.width > 0 && size.height > 0) {
                        videoSizeBySlot[slot] = size.width to size.height
                    }
                }
            }
            player.addListener(listener)
            listener
        }
        onDispose {
            playerPool.forEachIndexed { idx, player ->
                player.removeListener(listeners[idx])
                player.release()
            }
        }
    }

    fun pickBestProgressiveOption(details: VideoDetails): VideoQualityOption? {
        val muxed = details.qualities.firstOrNull {
            it.audioUrl == null && !it.videoUrl.contains(".m3u8", ignoreCase = true)
        }
        if (muxed != null) return muxed
        return details.qualities.firstOrNull {
            !it.audioUrl.isNullOrBlank() && !it.videoUrl.contains(".m3u8", ignoreCase = true)
        }
    }

    suspend fun prepareShortInSlot(slot: Int, shortItem: VideoItem, autoPlay: Boolean) {
        val watchUrl = NewPipeRepository.normalizeYouTubeWatchUrl(shortItem.url)
        val player = playerPool[slot]

        if (loadedUrlBySlot[slot] == watchUrl && player.mediaItemCount > 0) {
            if (autoPlay) {
                player.playWhenReady = true
                player.play()
            }
            return
        }

        val details = detailsCache[watchUrl] ?: NewPipeRepository.loadVideoDetails(watchUrl, context)
            .getOrNull()
            ?.also { detailsCache[watchUrl] = it }
            ?: return

        val chosen = pickBestProgressiveOption(details) ?: return

        runCatching {
            firstFrameBySlot[slot] = false
            loadedUrlBySlot[slot] = watchUrl
            player.stop()
            player.clearMediaItems()

            val cachedFactory = MediaCacheManager.buildVideoDataSourceFactory(context, httpDataSourceFactory)
            val factory = ProgressiveMediaSource.Factory(cachedFactory)
            val vSource = factory.createMediaSource(MediaItem.fromUri(chosen.videoUrl))
            val aUrl = chosen.audioUrl
            if (!aUrl.isNullOrBlank()) {
                val aSource = factory.createMediaSource(MediaItem.fromUri(aUrl))
                player.setMediaSource(MergingMediaSource(vSource, aSource))
            } else {
                player.setMediaSource(vSource)
            }
            player.playWhenReady = autoPlay
            player.prepare()
            if (autoPlay) player.play()
        }
    }

    var isPausedByUser by remember { mutableStateOf(false) }
    var currentRating by remember { mutableStateOf("NONE") }
    var isSubscribed by remember { mutableStateOf(false) }

    var showCommentsSheet by remember { mutableStateOf(false) }
    var commentsList by remember { mutableStateOf<List<CommentItem>>(emptyList()) }
    var isLoadingComments by remember { mutableStateOf(false) }
    var commentDraft by remember { mutableStateOf("") }
    var showMoreOptionsSheet by remember { mutableStateOf(false) }
    var showPlaylistDialog by remember { mutableStateOf(false) }
    var playlists by remember { mutableStateOf<List<PlaylistItem>>(emptyList()) }
    var newPlaylistName by remember { mutableStateOf("") }

    fun loadInitialShorts() {
        if (shortsState.isLoading) return
        scope.launch {
            try {
                shortsState.isLoading = true
                shortsState.errorMessage = null
                NewPipeRepository.loadShortsFeedPage(context, pageIndex = 0, existingUrls = emptySet())
                    .onSuccess { items ->
                        shortsState.shorts = items
                        shortsState.pageIndex = 1
                    }
                    .onFailure { err ->
                        shortsState.errorMessage = err.localizedMessage ?: "No se pudieron cargar los Shorts"
                    }
            } finally {
                shortsState.isLoading = false
            }
        }
    }

    fun loadMoreShorts() {
        if (shortsState.isLoadingMore || shortsState.isLoading) return
        scope.launch {
            try {
                shortsState.isLoadingMore = true
                val existing = shortsState.shorts.map { it.url }.toSet()
                NewPipeRepository.loadShortsFeedPage(context, pageIndex = shortsState.pageIndex, existingUrls = existing)
                    .onSuccess { more ->
                        if (more.isNotEmpty()) {
                            shortsState.shorts = (shortsState.shorts + more).distinctBy { it.url }
                            shortsState.pageIndex += 1
                        }
                    }
            } finally {
                shortsState.isLoadingMore = false
            }
        }
    }

    LaunchedEffect(Unit) {
        if (shortsState.shorts.isEmpty()) loadInitialShorts()
    }

    LaunchedEffect(isActiveTab) {
        if (!isActiveTab) playerPool.forEach { it.pause() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        when {
            shortsState.isLoading && shortsState.shorts.isEmpty() -> {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }
            shortsState.shorts.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = shortsState.errorMessage ?: "No se encontraron Shorts disponibles",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(onClick = { loadInitialShorts() }) { Text("Reintentar") }
                }
            }
            else -> {
                val pagerState = rememberPagerState(pageCount = { shortsState.shorts.size })
                val activeShort = shortsState.shorts.getOrNull(pagerState.currentPage)
                val currentSlot = pagerState.currentPage % PLAYER_POOL_SIZE
                val nextSlot = (pagerState.currentPage + 1) % PLAYER_POOL_SIZE
                val activeWatchUrl = activeShort?.let { NewPipeRepository.normalizeYouTubeWatchUrl(it.url) }.orEmpty()

                LaunchedEffect(pagerState.currentPage, isActiveTab, shortsState.shorts.size) {
                    val target = activeShort ?: return@LaunchedEffect
                    if (!isActiveTab) return@LaunchedEffect

                    isPausedByUser = false
                    currentRating = "NONE"

                    // Pausar todos los reproductores menos el actual
                    playerPool.forEachIndexed { idx, p -> if (idx != currentSlot) p.pause() }

                    // Reproducir el Short actual
                    launch {
                        prepareShortInSlot(currentSlot, target, autoPlay = true)
                        val det = detailsCache[activeWatchUrl]
                        val chUrl = det?.channelUrl?.ifBlank { target.channelUrl } ?: target.channelUrl
                        isSubscribed = NewPipeRepository.isSubscribed(context, chUrl)
                        NewPipeRepository.markVideoAsWatched(context, activeWatchUrl)
                    }

                    // Pre-descargar en disco los primeros 1.8 MB de N+1 y N+2 en paralelo
                    listOf(1, 2).forEach { ahead ->
                        shortsState.shorts.getOrNull(pagerState.currentPage + ahead)?.let { upcoming ->
                            launch {
                                val upWatchUrl = NewPipeRepository.normalizeYouTubeWatchUrl(upcoming.url)
                                val det = detailsCache[upWatchUrl]
                                    ?: NewPipeRepository.loadVideoDetails(upWatchUrl, context).getOrNull()
                                        ?.also { detailsCache[upWatchUrl] = it }
                                val opt = det?.let(::pickBestProgressiveOption) ?: return@launch

                                MediaCacheManager.precacheStreamChunk(context, httpDataSourceFactory, opt.videoUrl)
                                opt.audioUrl?.takeIf { it.isNotBlank() }?.let { audioUrl ->
                                    MediaCacheManager.precacheStreamChunk(
                                        context = context,
                                        upstreamFactory = httpDataSourceFactory,
                                        url = audioUrl,
                                        bytesToCache = 400_000L
                                    )
                                }

                                if (ahead == 1) {
                                    prepareShortInSlot(nextSlot, upcoming, autoPlay = false)
                                }
                            }
                        }
                    }

                    // Pre-extraer metadatos del Short +3
                    shortsState.shorts.getOrNull(pagerState.currentPage + 3)?.let { plusThree ->
                        launch { NewPipeRepository.prefetchVideoDetails(plusThree.url) }
                    }

                    if (pagerState.currentPage >= shortsState.shorts.size - 4) {
                        loadMoreShorts()
                    }
                }

                VerticalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { pageIdx ->
                    val shortItem = shortsState.shorts[pageIdx]
                    val isCurrentPage = pageIdx == pagerState.currentPage
                    val slot = pageIdx % PLAYER_POOL_SIZE
                    val player = playerPool[slot]
                    val hasFrame = firstFrameBySlot[slot] == true
                    val (vw, vh) = videoSizeBySlot[slot] ?: (0 to 0)
                    val pageWatchUrl = NewPipeRepository.normalizeYouTubeWatchUrl(shortItem.url)
                    val pageDetails = detailsCache[pageWatchUrl]

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color.Black)
                            .clickable {
                                if (isCurrentPage) {
                                    if (player.isPlaying) {
                                        player.pause()
                                        isPausedByUser = true
                                    } else {
                                        player.play()
                                        isPausedByUser = false
                                    }
                                }
                            }
                    ) {
                        AsyncImage(
                            model = shortItem.thumbnailUrl,
                            contentDescription = shortItem.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )

                        if (isCurrentPage) {
                            AndroidView(
                                factory = { ctx ->
                                    TextureView(ctx).apply {
                                        isOpaque = false
                                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                                player.setVideoTextureView(this@apply)
                                                applyCenterCropMatrix(this@apply, w, h, vw, vh)
                                            }
                                            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                                                applyCenterCropMatrix(this@apply, w, h, vw, vh)
                                            }
                                            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                                player.clearVideoTextureView(this@apply)
                                                return true
                                            }
                                            override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                                        }
                                    }
                                },
                                update = { tv ->
                                    if (tv.isAvailable) {
                                        player.setVideoTextureView(tv)
                                        applyCenterCropMatrix(tv, tv.width, tv.height, vw, vh)
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .alpha(if (hasFrame) 1f else 0f)
                            )
                        }

                        if (isCurrentPage && !hasFrame) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier
                                    .size(38.dp)
                                    .align(Alignment.Center)
                            )
                        }

                        if (isCurrentPage && isPausedByUser) {
                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.55f),
                                modifier = Modifier
                                    .size(64.dp)
                                    .align(Alignment.Center)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Reanudar",
                                    tint = Color.White,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(250.dp)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))
                                )
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)) {
                                Text(
                                    text = "Shorts",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = if (isGoogleAccount) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
                            ) {
                                Text(
                                    text = if (isGoogleAccount) "Cuenta Google" else "Modo Local",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isGoogleAccount) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 12.dp, bottom = 28.dp)
                        ) {
                            if (isGoogleAccount) {
                                ShortSideButton(
                                    icon = Icons.Default.ThumbUp,
                                    label = pageDetails?.likesText?.ifBlank { "Me gusta" } ?: "Me gusta",
                                    active = currentRating == "LIKE",
                                    onClick = {
                                        val next = if (currentRating == "LIKE") "NONE" else "LIKE"
                                        currentRating = next
                                        scope.launch {
                                            YouTubeAccountService.rateVideoWithAccount(context, shortItem.url, next)
                                        }
                                    }
                                )
                                ShortSideButton(
                                    icon = Icons.Default.ThumbDown,
                                    label = "No me gusta",
                                    active = currentRating == "DISLIKE",
                                    onClick = {
                                        val next = if (currentRating == "DISLIKE") "NONE" else "DISLIKE"
                                        currentRating = next
                                        scope.launch {
                                            YouTubeAccountService.rateVideoWithAccount(context, shortItem.url, next)
                                        }
                                    }
                                )
                            }
                            ShortSideButton(
                                icon = Icons.AutoMirrored.Filled.Comment,
                                label = "Comentarios",
                                active = false,
                                onClick = {
                                    showCommentsSheet = true
                                    scope.launch {
                                        isLoadingComments = true
                                        NewPipeRepository.loadComments(shortItem.url).onSuccess { commentsList = it.comments }
                                        isLoadingComments = false
                                    }
                                }
                            )
                            ShortSideButton(
                                icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                                label = "Guardar",
                                active = false,
                                onClick = {
                                    scope.launch {
                                        playlists = NewPipeRepository.getPlaylists(context).getOrDefault(emptyList())
                                        showPlaylistDialog = true
                                    }
                                }
                            )
                            ShortSideButton(
                                icon = Icons.Default.Download,
                                label = "Descargar",
                                active = false,
                                onClick = {
                                    if (pageDetails != null) onOpenDownloadSheet(pageDetails)
                                    else scope.launch {
                                        NewPipeRepository.loadVideoDetails(shortItem.url, context)
                                            .onSuccess { onOpenDownloadSheet(it) }
                                    }
                                }
                            )
                            ShortSideButton(
                                icon = Icons.Default.Share,
                                label = "Compartir",
                                active = false,
                                onClick = {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, shortItem.url)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Compartir Short"))
                                }
                            )
                            ShortSideButton(
                                icon = Icons.Default.MoreVert,
                                label = "Más",
                                active = false,
                                onClick = { showMoreOptionsSheet = true }
                            )
                        }

                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 16.dp, end = 86.dp, bottom = 30.dp)
                        ) {
                            val channelName = pageDetails?.channelName ?: shortItem.channel
                            val channelUrl = pageDetails?.channelUrl?.ifBlank { shortItem.channelUrl } ?: shortItem.channelUrl
                            val avatar = pageDetails?.channelAvatarUrl.orEmpty().ifBlank { shortItem.channelAvatarUrl }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable(enabled = channelUrl.isNotBlank()) { onOpenChannel(channelUrl) }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer)
                                ) {
                                    if (avatar.isNotBlank()) {
                                        AsyncImage(
                                            model = avatar,
                                            contentDescription = channelName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text(
                                            text = channelName.firstOrNull()?.uppercase() ?: "C",
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = channelName,
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (channelUrl.isNotBlank()) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    FilledTonalButton(
                                        onClick = {
                                            scope.launch {
                                                NewPipeRepository.toggleSubscription(context, channelName, channelUrl, avatar)
                                                    .onSuccess { isSubscribed = it }
                                            }
                                        },
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = if (isSubscribed) Color.White.copy(alpha = 0.25f)
                                            else MaterialTheme.colorScheme.primary,
                                            contentColor = if (isSubscribed) Color.White
                                            else MaterialTheme.colorScheme.onPrimary
                                        ),
                                        shape = CircleShape
                                    ) {
                                        Text(
                                            text = if (isSubscribed) "Suscrito" else "Suscribirse",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = pageDetails?.title ?: shortItem.title,
                                color = Color.White,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Barra de deslizamiento estilo YouTube solo para Shorts de más de 15 segundos
                        if (isCurrentPage) {
                            ShortProgressScrubber(
                                player = player,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                if (showCommentsSheet && activeShort != null) {
                    SafeBottomSheet(onDismiss = { showCommentsSheet = false }) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        ) {
                            Text("Comentarios", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Spacer(modifier = Modifier.height(8.dp))
                            if (isGoogleAccount) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    SafeOutlinedTextField(
                                        value = commentDraft,
                                        onValueChange = { commentDraft = it },
                                        placeholder = "Añade un comentario público...",
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        enabled = commentDraft.isNotBlank(),
                                        onClick = {
                                            val text = commentDraft.trim()
                                            commentDraft = ""
                                            scope.launch {
                                                val ok = YouTubeAccountService.postCommentWithAccount(context, activeShort.url, text)
                                                Toast.makeText(
                                                    context,
                                                    if (ok) "Comentario publicado" else "Error al publicar",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    ) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Enviar") }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                            if (isLoadingComments) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator()
                                }
                            } else if (commentsList.isEmpty()) {
                                Text("No hay comentarios disponibles.", modifier = Modifier.padding(vertical = 24.dp))
                            } else {
                                LazyColumn(modifier = Modifier.height(340.dp)) {
                                    items(commentsList, key = { it.id }) { comment ->
                                        ListItem(
                                            headlineContent = { Text(comment.author, fontWeight = FontWeight.SemiBold) },
                                            supportingContent = { Text(comment.text) }
                                        )
                                        HorizontalDivider()
                                    }
                                }
                            }
                        }
                    }
                }

                if (showMoreOptionsSheet && activeShort != null) {
                    SafeBottomSheet(onDismiss = { showMoreOptionsSheet = false }) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp)
                        ) {
                            ListItem(
                                headlineContent = { Text("Reproducir en segundo plano") },
                                leadingContent = { Icon(Icons.Default.Headphones, null) },
                                modifier = Modifier.clickable {
                                    scope.launch {
                                        NewPipeRepository.getStreamInfo(activeShort.url).onSuccess {
                                            showMoreOptionsSheet = false
                                            playerPool.forEach { p -> p.pause() }
                                            onPlayBackground(it)
                                        }
                                    }
                                }
                            )
                            ListItem(
                                headlineContent = { Text("Abrir en el navegador") },
                                leadingContent = { Icon(Icons.AutoMirrored.Filled.OpenInNew, null) },
                                modifier = Modifier.clickable {
                                    showMoreOptionsSheet = false
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(activeShort.url)))
                                    }
                                }
                            )
                        }
                    }
                }

                if (showPlaylistDialog && activeShort != null) {
                    AlertDialog(
                        onDismissRequest = { showPlaylistDialog = false },
                        title = { Text("Guardar en lista") },
                        text = {
                            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                                SafeOutlinedTextField(
                                    value = newPlaylistName,
                                    onValueChange = { newPlaylistName = it },
                                    label = "Nueva lista local",
                                    placeholder = "Nombre de la lista...",
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (newPlaylistName.isNotBlank()) {
                                    TextButton(onClick = {
                                        val name = newPlaylistName.trim()
                                        scope.launch {
                                            NewPipeRepository.createPlaylistWithVideo(context, name, activeShort.url)
                                                .onSuccess {
                                                    Toast.makeText(context, "Guardado en \"$name\"", Toast.LENGTH_SHORT).show()
                                                    showPlaylistDialog = false
                                                }
                                        }
                                    }) {
                                        Icon(Icons.Default.Add, null)
                                        Spacer(Modifier.width(6.dp))
                                        Text("Crear y guardar")
                                    }
                                }
                                playlists.forEach { pl ->
                                    ListItem(
                                        headlineContent = { Text(pl.name) },
                                        supportingContent = { Text(if (pl.isRemote) "Cuenta de Google" else "Lista local") },
                                        modifier = Modifier.clickable {
                                            scope.launch {
                                                NewPipeRepository.addVideoToPlaylist(context, pl.id, activeShort.url, pl.remoteBrowseId)
                                                    .onSuccess {
                                                        Toast.makeText(context, "Guardado en \"${pl.name}\"", Toast.LENGTH_SHORT).show()
                                                        showPlaylistDialog = false
                                                    }
                                            }
                                        }
                                    )
                                }
                            }
                        },
                        confirmButton = { TextButton(onClick = { showPlaylistDialog = false }) { Text("Cerrar") } }
                    )
                }
            }
        }
    }
}

@Composable
private fun ShortProgressScrubber(
    player: ExoPlayer,
    modifier: Modifier = Modifier
) {
    var posMs by remember { mutableLongStateOf(0L) }
    var durMs by remember { mutableLongStateOf(0L) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(player) {
        while (true) {
            durMs = player.duration.coerceAtLeast(0L)
            if (!scrubbing) posMs = player.currentPosition.coerceAtLeast(0L)
            delay(150L)
        }
    }

    if (durMs > 15_000L) {
        Column(modifier = modifier) {
            if (scrubbing) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = 4.dp)
                ) {
                    Text(
                        text = "${scrubMs / 1000}s / ${durMs / 1000}s",
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            Slider(
                value = (if (scrubbing) scrubMs else posMs).toFloat().coerceIn(0f, durMs.toFloat()),
                onValueChange = {
                    scrubbing = true
                    scrubMs = it.toLong()
                },
                onValueChangeFinished = {
                    player.seekTo(scrubMs)
                    posMs = scrubMs
                    scrubbing = false
                },
                valueRange = 0f..durMs.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = if (scrubbing) Color.White else Color.Transparent,
                    activeTrackColor = Color(0xFFFF0033),
                    inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (scrubbing) 24.dp else 14.dp)
            )
        }
    }
}

private fun applyCenterCropMatrix(
    textureView: TextureView,
    viewWidth: Int,
    viewHeight: Int,
    videoWidth: Int,
    videoHeight: Int
) {
    if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) return
    val viewRatio = viewWidth.toFloat() / viewHeight.toFloat()
    val videoRatio = videoWidth.toFloat() / videoHeight.toFloat()
    val scaleX = if (videoRatio > viewRatio) videoRatio / viewRatio else 1f
    val scaleY = if (videoRatio > viewRatio) 1f else viewRatio / videoRatio
    textureView.setTransform(Matrix().apply { setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f) })
}

@Composable
private fun ShortSideButton(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onClick() }) {
        Surface(
            shape = CircleShape,
            color = if (active) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.48f),
            modifier = Modifier.size(46.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) MaterialTheme.colorScheme.onPrimary else Color.White,
                modifier = Modifier.padding(11.dp)
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(text = label, color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}
