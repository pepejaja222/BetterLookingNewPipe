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
import androidx.compose.material.icons.filled.PictureInPictureAlt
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.ui.components.SafeBottomSheet
import org.schabi.newpipe.ui.components.SafeOutlinedTextField
import org.schabi.newpipe.ui.data.AppPreferences
import org.schabi.newpipe.ui.data.CommentItem
import org.schabi.newpipe.ui.data.NewPipeRepository
import org.schabi.newpipe.ui.data.PlaylistItem
import org.schabi.newpipe.ui.data.VideoDetails
import org.schabi.newpipe.ui.data.VideoItem
import org.schabi.newpipe.ui.data.VideoQualityOption
import org.schabi.newpipe.ui.data.YouTubeAccountService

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
    onPlayBackground: (StreamInfo) -> Unit,
    onPlayPopup: (StreamInfo) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isGoogleAccount = AppPreferences.isYouTubeAccountLoggedIn(context)

    val httpDataSourceFactory = remember {
        DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
            .setDefaultRequestProperties(
                mapOf(
                    "Referer" to "https://www.youtube.com/",
                    "Origin" to "https://www.youtube.com"
                )
            )
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(10_000)
    }

    var hasRenderedFirstFrame by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var candidateStreams by remember { mutableStateOf<List<VideoQualityOption>>(emptyList()) }
    var streamAttemptIndex by remember { mutableIntStateOf(0) }
    var videoWidth by remember { mutableIntStateOf(0) }
    var videoHeight by remember { mutableIntStateOf(0) }

    val shortsPlayer = remember(context) {
        val instantStartControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(4_000, 20_000, 250, 500)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        ExoPlayer.Builder(context)
            .setLoadControl(instantStartControl)
            .build()
            .apply {
                repeatMode = Player.REPEAT_MODE_ONE
                playWhenReady = true
            }
    }

    DisposableEffect(shortsPlayer) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                hasRenderedFirstFrame = true
                isBuffering = false
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    isBuffering = false
                }
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) {
                    videoWidth = size.width
                    videoHeight = size.height
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (streamAttemptIndex + 1 < candidateStreams.size) {
                    streamAttemptIndex += 1
                } else {
                    isBuffering = false
                }
            }
        }
        shortsPlayer.addListener(listener)
        onDispose {
            shortsPlayer.removeListener(listener)
            shortsPlayer.release()
        }
    }

    var isPausedByUser by remember { mutableStateOf(false) }
    var currentDetails by remember { mutableStateOf<VideoDetails?>(null) }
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

    LaunchedEffect(isActiveTab) {
        if (!isActiveTab) {
            shortsPlayer.pause()
        } else if (!isPausedByUser && shortsPlayer.mediaItemCount > 0) {
            shortsPlayer.play()
        }
    }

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
                        items.drop(1).take(2).forEach { next ->
                            launch { NewPipeRepository.prefetchVideoDetails(next.url) }
                        }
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
        if (shortsState.shorts.isEmpty()) {
            loadInitialShorts()
        }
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
            shortsState.errorMessage != null && shortsState.shorts.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = shortsState.errorMessage ?: "Error al cargar Shorts",
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(onClick = { loadInitialShorts() }) {
                        Text("Reintentar")
                    }
                }
            }
            shortsState.shorts.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "No se encontraron Shorts disponibles",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(onClick = { loadInitialShorts() }) {
                        Text("Reintentar")
                    }
                }
            }
            else -> {
                val pagerState = rememberPagerState(pageCount = { shortsState.shorts.size })
                val activeShort = shortsState.shorts.getOrNull(pagerState.currentPage)

                LaunchedEffect(pagerState.currentPage) {
                    val next1 = shortsState.shorts.getOrNull(pagerState.currentPage + 1)
                    val next2 = shortsState.shorts.getOrNull(pagerState.currentPage + 2)
                    if (next1 != null) launch { NewPipeRepository.prefetchVideoDetails(next1.url) }
                    if (next2 != null) launch { NewPipeRepository.prefetchVideoDetails(next2.url) }

                    if (pagerState.currentPage >= shortsState.shorts.size - 4) {
                        loadMoreShorts()
                    }
                }

                LaunchedEffect(activeShort?.url, isActiveTab) {
                    val target = activeShort ?: return@LaunchedEffect
                    if (!isActiveTab) return@LaunchedEffect

                    hasRenderedFirstFrame = false
                    isBuffering = true
                    isPausedByUser = false
                    currentRating = "NONE"
                    currentDetails = null
                    candidateStreams = emptyList()
                    streamAttemptIndex = 0
                    shortsPlayer.stop()
                    shortsPlayer.clearMediaItems()

                    val watchUrl = NewPipeRepository.normalizeYouTubeWatchUrl(target.url)
                    NewPipeRepository.loadVideoDetails(watchUrl, context)
                        .onSuccess { details ->
                            currentDetails = details
                            val chUrl = details.channelUrl.ifBlank { target.channelUrl }
                            isSubscribed = NewPipeRepository.isSubscribed(context, chUrl)

                            // Excluir .m3u8 (requiere media3-exoplayer-hls) y usar solo flujos MP4/WebM soportados
                            val muxed = details.qualities.filter {
                                it.audioUrl == null && !it.videoUrl.contains(".m3u8", ignoreCase = true)
                            }
                            val merged = details.qualities.filter {
                                !it.audioUrl.isNullOrBlank() && !it.videoUrl.contains(".m3u8", ignoreCase = true)
                            }

                            val ordered = (muxed + merged).distinctBy { it.videoUrl }
                            candidateStreams = ordered
                            streamAttemptIndex = 0
                            if (ordered.isEmpty()) isBuffering = false
                            NewPipeRepository.markVideoAsWatched(context, watchUrl)
                        }
                        .onFailure {
                            isBuffering = false
                        }
                }

                LaunchedEffect(candidateStreams, streamAttemptIndex, isActiveTab) {
                    if (!isActiveTab) return@LaunchedEffect
                    val chosen = candidateStreams.getOrNull(streamAttemptIndex) ?: return@LaunchedEffect
                    if (chosen.videoUrl.isBlank()) return@LaunchedEffect

                    hasRenderedFirstFrame = false
                    isBuffering = true
                    shortsPlayer.stop()
                    shortsPlayer.clearMediaItems()

                    runCatching {
                        val progressiveFactory = ProgressiveMediaSource.Factory(httpDataSourceFactory)
                        val videoSource = progressiveFactory.createMediaSource(MediaItem.fromUri(chosen.videoUrl))
                        val audioUrl = chosen.audioUrl

                        if (!audioUrl.isNullOrBlank()) {
                            val audioSource = progressiveFactory.createMediaSource(MediaItem.fromUri(audioUrl))
                            shortsPlayer.setMediaSource(MergingMediaSource(videoSource, audioSource))
                        } else {
                            shortsPlayer.setMediaSource(videoSource)
                        }
                        shortsPlayer.prepare()
                        shortsPlayer.playWhenReady = !isPausedByUser
                        if (!isPausedByUser) shortsPlayer.play()
                    }.onFailure {
                        if (streamAttemptIndex + 1 < candidateStreams.size) {
                            streamAttemptIndex += 1
                        } else {
                            isBuffering = false
                        }
                    }
                }

                VerticalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { pageIdx ->
                    val shortItem = shortsState.shorts[pageIdx]
                    val isCurrentPage = pageIdx == pagerState.currentPage

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color.Black)
                            .clickable {
                                if (isCurrentPage) {
                                    if (shortsPlayer.isPlaying) {
                                        shortsPlayer.pause()
                                        isPausedByUser = true
                                    } else {
                                        shortsPlayer.play()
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
                                                shortsPlayer.setVideoTextureView(this@apply)
                                                applyCenterCropMatrix(this@apply, w, h, videoWidth, videoHeight)
                                            }

                                            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                                                applyCenterCropMatrix(this@apply, w, h, videoWidth, videoHeight)
                                            }

                                            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                                shortsPlayer.clearVideoTextureView(this@apply)
                                                return true
                                            }

                                            override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                                        }
                                    }
                                },
                                update = { tv ->
                                    if (tv.isAvailable) {
                                        shortsPlayer.setVideoTextureView(tv)
                                        applyCenterCropMatrix(tv, tv.width, tv.height, videoWidth, videoHeight)
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .alpha(if (hasRenderedFirstFrame) 1f else 0f)
                            )
                        }

                        if (isCurrentPage && isBuffering && !hasRenderedFirstFrame) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier
                                    .size(40.dp)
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
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                                    )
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
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
                            ) {
                                Text(
                                    text = "Shorts",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }

                            Surface(
                                shape = CircleShape,
                                color = if (isGoogleAccount) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
                                }
                            ) {
                                Text(
                                    text = if (isGoogleAccount) "Cuenta Google" else "Modo Local",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isGoogleAccount) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 12.dp, bottom = 20.dp)
                        ) {
                            if (isGoogleAccount) {
                                ShortSideButton(
                                    icon = Icons.Default.ThumbUp,
                                    label = currentDetails?.likesText?.ifBlank { "Me gusta" } ?: "Me gusta",
                                    active = currentRating == "LIKE",
                                    onClick = {
                                        val next = if (currentRating == "LIKE") "NONE" else "LIKE"
                                        currentRating = next
                                        scope.launch {
                                            val ok = YouTubeAccountService.rateVideoWithAccount(context, shortItem.url, next)
                                            if (ok) {
                                                Toast.makeText(
                                                    context,
                                                    if (next == "LIKE") "Me gusta añadido a tu cuenta" else "Me gusta quitado",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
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
                                        NewPipeRepository.loadComments(shortItem.url)
                                            .onSuccess { commentsList = it.comments }
                                        isLoadingComments = false
                                    }
                                }
                            )

                            if (!isGoogleAccount) {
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
                            }

                            ShortSideButton(
                                icon = Icons.Default.Download,
                                label = "Descargar",
                                active = false,
                                onClick = {
                                    val det = currentDetails
                                    if (det != null) {
                                        onOpenDownloadSheet(det)
                                    } else {
                                        scope.launch {
                                            NewPipeRepository.loadVideoDetails(shortItem.url, context)
                                                .onSuccess { onOpenDownloadSheet(it) }
                                        }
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
                                .padding(start = 16.dp, end = 86.dp, bottom = 22.dp)
                        ) {
                            val channelName = currentDetails?.channelName ?: shortItem.channel
                            val channelUrl = currentDetails?.channelUrl?.ifBlank { shortItem.channelUrl }
                                ?: shortItem.channelUrl

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable(enabled = channelUrl.isNotBlank()) {
                                    onOpenChannel(channelUrl)
                                }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer)
                                ) {
                                    val avatar = currentDetails?.channelAvatarUrl.orEmpty()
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
                                                NewPipeRepository.toggleSubscription(
                                                    context = context,
                                                    channelName = channelName,
                                                    channelUrl = channelUrl,
                                                    channelAvatarUrl = currentDetails?.channelAvatarUrl.orEmpty()
                                                ).onSuccess { nowSub ->
                                                    isSubscribed = nowSub
                                                }
                                            }
                                        },
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = if (isSubscribed) {
                                                Color.White.copy(alpha = 0.25f)
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            },
                                            contentColor = if (isSubscribed) {
                                                Color.White
                                            } else {
                                                MaterialTheme.colorScheme.onPrimary
                                            }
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
                                text = currentDetails?.title ?: shortItem.title,
                                color = Color.White,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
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
                            Text(
                                text = "Comentarios",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(8.dp))

                            if (isGoogleAccount) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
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
                                                val ok = YouTubeAccountService.postCommentWithAccount(
                                                    context,
                                                    activeShort.url,
                                                    text
                                                )
                                                Toast.makeText(
                                                    context,
                                                    if (ok) "Comentario publicado" else "No se pudo enviar el comentario",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Enviar")
                                    }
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
                                Text(
                                    text = "No hay comentarios disponibles.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 24.dp)
                                )
                            } else {
                                LazyColumn(modifier = Modifier.height(340.dp)) {
                                    items(commentsList, key = { it.id }) { comment ->
                                        ListItem(
                                            headlineContent = {
                                                Text(
                                                    text = comment.author,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            },
                                            supportingContent = {
                                                Text(
                                                    text = comment.text,
                                                    style = MaterialTheme.typography.bodySmall
                                                )
                                            }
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
                                leadingContent = { Icon(Icons.Default.Headphones, contentDescription = null) },
                                modifier = Modifier.clickable {
                                    scope.launch {
                                        NewPipeRepository.getStreamInfo(activeShort.url).onSuccess {
                                            showMoreOptionsSheet = false
                                            shortsPlayer.pause()
                                            onPlayBackground(it)
                                        }
                                    }
                                }
                            )
                            ListItem(
                                headlineContent = { Text("Reproducir en ventana emergente") },
                                leadingContent = { Icon(Icons.Default.PictureInPictureAlt, contentDescription = null) },
                                modifier = Modifier.clickable {
                                    scope.launch {
                                        NewPipeRepository.getStreamInfo(activeShort.url).onSuccess {
                                            showMoreOptionsSheet = false
                                            shortsPlayer.pause()
                                            onPlayPopup(it)
                                        }
                                    }
                                }
                            )
                            ListItem(
                                headlineContent = { Text("Añadir a lista de reproducción local") },
                                leadingContent = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null) },
                                modifier = Modifier.clickable {
                                    showMoreOptionsSheet = false
                                    scope.launch {
                                        playlists = NewPipeRepository.getPlaylists(context).getOrDefault(emptyList())
                                        showPlaylistDialog = true
                                    }
                                }
                            )
                            ListItem(
                                headlineContent = { Text("Abrir en el navegador") },
                                leadingContent = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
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
                        title = { Text("Guardar en lista local") },
                        text = {
                            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                                SafeOutlinedTextField(
                                    value = newPlaylistName,
                                    onValueChange = { newPlaylistName = it },
                                    label = "Nueva lista",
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
                                        Icon(Icons.Default.Add, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Crear y guardar")
                                    }
                                }
                                playlists.forEach { pl ->
                                    ListItem(
                                        headlineContent = { Text(pl.name) },
                                        modifier = Modifier.clickable {
                                            scope.launch {
                                                NewPipeRepository.addVideoToPlaylist(context, pl.id, activeShort.url)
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
                        confirmButton = {
                            TextButton(onClick = { showPlaylistDialog = false }) {
                                Text("Cerrar")
                            }
                        }
                    )
                }
            }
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
    val scaleX: Float
    val scaleY: Float
    if (videoRatio > viewRatio) {
        scaleX = videoRatio / viewRatio
        scaleY = 1f
    } else {
        scaleX = 1f
        scaleY = viewRatio / videoRatio
    }
    val matrix = Matrix().apply {
        setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f)
    }
    textureView.setTransform(matrix)
}

@Composable
private fun ShortSideButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable { onClick() }
    ) {
        Surface(
            shape = CircleShape,
            color = if (active) {
                MaterialTheme.colorScheme.primary
            } else {
                Color.Black.copy(alpha = 0.48f)
            },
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
        Text(
            text = label,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1
        )
    }
}
