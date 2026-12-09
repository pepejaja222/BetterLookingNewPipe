package org.schabi.newpipe.ui.screens

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.schabi.newpipe.NewMainActivity
import org.schabi.newpipe.R
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.ui.components.DownloadBottomSheet
import org.schabi.newpipe.ui.components.VideoOptionsBottomSheet
import org.schabi.newpipe.ui.data.AppPreferences
import org.schabi.newpipe.ui.data.AudioTrackOption
import org.schabi.newpipe.ui.data.MediaCacheManager
import org.schabi.newpipe.ui.data.NewPipeRepository
import org.schabi.newpipe.ui.data.VideoDetails
import org.schabi.newpipe.ui.data.VideoItem
import org.schabi.newpipe.ui.data.VideoQualityOption
import org.schabi.newpipe.ui.theme.NewPipeTheme

private const val PLAYBACK_CHANNEL_ID = "newpipe_m3_playback"
private const val PLAYBACK_NOTIFICATION_ID = 4401
private const val ACTION_TOGGLE_PLAYBACK = "org.schabi.newpipe.M3_TOGGLE_PLAYBACK"

sealed interface AppRoute {
    data object MainTabs : AppRoute
    data class Channel(val url: String) : AppRoute
    data object Settings : AppRoute
    data object Downloads : AppRoute
    data class LocalPlayer(val title: String, val uri: String, val isAudio: Boolean) : AppRoute
}

private data class BottomNavTab(
    val id: String,
    val label: String,
    val icon: ImageVector
)

@OptIn(UnstableApi::class)
@Composable
fun NewPipeApp(
    initialVideoUrl: String? = null,
    isFullscreen: Boolean,
    onSetFullscreen: (Boolean) -> Unit,
    onPlayBackground: (StreamInfo) -> Unit,
    onPlayPopup: (StreamInfo) -> Unit = {},
    onShare: (String, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }.coerceAtLeast(1f)

    LaunchedEffect(Unit) {
        MediaCacheManager.applyImageCacheConfig(context)
    }

    var themeMode by remember { mutableStateOf(AppPreferences.getThemeMode(context)) }
    var dynamicColor by remember { mutableStateOf(AppPreferences.isDynamicColorEnabled(context)) }
    var colorPalette by remember { mutableStateOf(AppPreferences.getColorPalette(context)) }
    var preferredQuality by remember { mutableStateOf(AppPreferences.getPreferredQuality(context)) }
    var shortsEnabled by remember { mutableStateOf(AppPreferences.areShortsEnabled(context)) }
    var shortsTabVisible by remember { mutableStateOf(AppPreferences.isShortsTabVisible(context)) }
    var accountRevision by remember { mutableIntStateOf(0) }

    val accountAvatarUrl = remember(accountRevision) {
        if (AppPreferences.isYouTubeAccountLoggedIn(context)) {
            AppPreferences.getYouTubeAccountAvatarUrl(context)
        } else {
            ""
        }
    }

    val homeFeedState = remember { PersistentFeedState() }
    val shortsFeedState = remember { PersistentShortsState() }
    val subsFeedState = remember { PersistentSubscriptionsState() }

    val exoPlayer = remember(context) {
        MediaCacheManager.createFastExoPlayer(context, isShort = false).apply {
            playWhenReady = true
        }
    }

    var isPlaying by remember { mutableStateOf(false) }

    var activeVideoUrl by remember { mutableStateOf<String?>(initialVideoUrl?.takeIf { it.isNotBlank() }) }
    var activeVideoDetails by remember { mutableStateOf<VideoDetails?>(null) }
    var selectedQuality by remember { mutableStateOf<VideoQualityOption?>(null) }
    var selectedAudioTrack by remember { mutableStateOf<AudioTrackOption?>(null) }
    var isVideoLoading by remember { mutableStateOf(false) }
    var videoError by remember { mutableStateOf<String?>(null) }
    var isPlayerExpanded by remember { mutableStateOf(!initialVideoUrl.isNullOrBlank()) }
    var videoLoadJob by remember { mutableStateOf<Job?>(null) }

    val expandAnim = remember { Animatable(if (!initialVideoUrl.isNullOrBlank()) 1f else 0f) }

    var contextMenuVideo by remember { mutableStateOf<VideoItem?>(null) }
    var externalDownloadDetails by remember { mutableStateOf<VideoDetails?>(null) }

    LaunchedEffect(isPlayerExpanded) {
        expandAnim.animateTo(
            targetValue = if (isPlayerExpanded) 1f else 0f,
            animationSpec = spring(
                dampingRatio = 0.90f,
                stiffness = Spring.StiffnessMediumLow
            )
        )
    }

    fun updatePlaybackNotification() {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val details = activeVideoDetails
        if (activeVideoUrl == null || details == null) {
            nm.cancel(PLAYBACK_NOTIFICATION_ID)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                PLAYBACK_CHANNEL_ID,
                "Reproducción de NewPipe",
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }

        val openIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, NewMainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleIntent = PendingIntent.getBroadcast(
            context,
            1,
            Intent(ACTION_TOGGLE_PLAYBACK).setPackage(context.packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, PLAYBACK_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(details.title)
            .setContentText(details.channelName)
            .setContentIntent(openIntent)
            .setOngoing(exoPlayer.isPlaying)
            .setOnlyAlertOnce(true)
            .addAction(
                if (exoPlayer.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (exoPlayer.isPlaying) "Pausar" else "Reproducir",
                toggleIntent
            )
            .setStyle(
                androidx.media.app.NotificationCompat.MediaStyle()
                    .setShowActionsInCompactView(0)
            )
            .build()

        nm.notify(PLAYBACK_NOTIFICATION_ID, notification)
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                updatePlaybackNotification()
            }
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == ACTION_TOGGLE_PLAYBACK) {
                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                }
            }
        }
        exoPlayer.addListener(listener)
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(ACTION_TOGGLE_PLAYBACK),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        onDispose {
            exoPlayer.removeListener(listener)
            runCatching { context.unregisterReceiver(receiver) }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(PLAYBACK_NOTIFICATION_ID)
            exoPlayer.release()
        }
    }

    fun loadActiveVideo(url: String) {
        videoLoadJob?.cancel()
        videoLoadJob = scope.launch {
            try {
                isVideoLoading = true
                videoError = null
                NewPipeRepository.loadVideoDetails(url, context)
                    .onSuccess { info ->
                        if (activeVideoUrl != url) return@onSuccess
                        activeVideoDetails = info
                        selectedQuality = info.qualities.firstOrNull {
                            it.label.contains(preferredQuality, ignoreCase = true)
                        } ?: info.qualities.firstOrNull()
                        selectedAudioTrack = info.audioTracks.firstOrNull()
                        updatePlaybackNotification()
                        launch { NewPipeRepository.markVideoAsWatched(context, url) }
                    }
                    .onFailure {
                        if (activeVideoUrl == url) {
                            videoError = it.localizedMessage ?: "No se pudo cargar el video"
                        }
                    }
            } catch (e: CancellationException) {
                throw e
            } finally {
                if (activeVideoUrl == url) {
                    isVideoLoading = false
                }
            }
        }
    }

    fun openVideo(url: String) {
        if (url.isBlank()) return
        if (isFullscreen) onSetFullscreen(false)
        if (activeVideoUrl != url) {
            videoLoadJob?.cancel()
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            activeVideoDetails = null
            selectedQuality = null
            selectedAudioTrack = null
            activeVideoUrl = url
            loadActiveVideo(url)
        }
        isPlayerExpanded = true
    }

    fun closeMiniPlayer() {
        videoLoadJob?.cancel()
        if (isFullscreen) onSetFullscreen(false)
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        activeVideoUrl = null
        activeVideoDetails = null
        selectedQuality = null
        selectedAudioTrack = null
        isPlayerExpanded = false
        scope.launch { expandAnim.snapTo(0f) }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(PLAYBACK_NOTIFICATION_ID)
    }

    LaunchedEffect(initialVideoUrl) {
        val incoming = initialVideoUrl?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        if (activeVideoUrl != incoming || activeVideoDetails == null) {
            openVideo(incoming)
        }
    }

    val navTabs = remember(shortsEnabled, shortsTabVisible) {
        buildList {
            add(BottomNavTab("home", "Para ti", Icons.Default.Home))
            if (shortsEnabled && shortsTabVisible) {
                add(BottomNavTab("shorts", "Shorts", Icons.Default.SmartDisplay))
            }
            add(BottomNavTab("subs", "Suscripciones", Icons.Default.Subscriptions))
            add(BottomNavTab("you", "Tú", Icons.Default.AccountCircle))
        }
    }

    var selectedTabId by remember { mutableStateOf("home") }
    LaunchedEffect(navTabs) {
        if (navTabs.none { it.id == selectedTabId }) {
            selectedTabId = "home"
        }
    }

    val backStack = remember { mutableStateListOf<AppRoute>(AppRoute.MainTabs) }
    val currentRoute = backStack.last()

    LaunchedEffect(selectedTabId, currentRoute, isPlayerExpanded) {
        if (selectedTabId == "shorts" && currentRoute is AppRoute.MainTabs && !isPlayerExpanded) {
            if (exoPlayer.isPlaying) exoPlayer.pause()
        }
    }

    fun navigate(route: AppRoute) {
        if (isFullscreen) onSetFullscreen(false)
        isPlayerExpanded = false
        backStack.add(route)
    }

    fun popBack() {
        when {
            isFullscreen -> onSetFullscreen(false)
            isPlayerExpanded -> isPlayerExpanded = false
            backStack.size > 1 -> backStack.removeAt(backStack.lastIndex)
        }
    }

    BackHandler(enabled = isFullscreen || isPlayerExpanded || backStack.size > 1) {
        popBack()
    }

    NewPipeTheme(
        themeMode = themeMode,
        dynamicColor = dynamicColor,
        colorPalette = colorPalette
    ) {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (!isFullscreen && !isPlayerExpanded) {
                    Column {
                        if (activeVideoUrl != null) {
                            Surface(
                                tonalElevation = 6.dp,
                                shadowElevation = 8.dp,
                                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(68.dp)
                                    .pointerInput(screenHeightPx) {
                                        detectVerticalDragGestures(
                                            onVerticalDrag = { change, dragAmount ->
                                                change.consume()
                                                val deltaProgress = -dragAmount / (screenHeightPx * 0.45f)
                                                val next = (expandAnim.value + deltaProgress).coerceIn(0f, 1f)
                                                scope.launch { expandAnim.snapTo(next) }
                                            },
                                            onDragEnd = {
                                                scope.launch {
                                                    if (expandAnim.value >= 0.14f) {
                                                        isPlayerExpanded = true
                                                    } else {
                                                        expandAnim.animateTo(
                                                            0f,
                                                            spring(dampingRatio = 0.90f, stiffness = Spring.StiffnessMediumLow)
                                                        )
                                                    }
                                                }
                                            }
                                        )
                                    }
                                    .clickable { isPlayerExpanded = true }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 10.dp, vertical = 7.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .aspectRatio(16f / 9f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surface)
                                    ) {
                                        AsyncImage(
                                            model = activeVideoDetails?.thumbnailUrl.orEmpty(),
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (isPlaying) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(Color.Black.copy(alpha = 0.32f))
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Equalizer,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(12.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = activeVideoDetails?.title ?: "Cargando video...",
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = activeVideoDetails?.channelName ?: "Toca o desliza hacia arriba",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    IconButton(onClick = {
                                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                    }) {
                                        Icon(
                                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = if (isPlaying) "Pausar" else "Reproducir"
                                        )
                                    }

                                    IconButton(onClick = { closeMiniPlayer() }) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Cerrar minireproductor"
                                        )
                                    }
                                }
                            }
                        }

                        if (currentRoute is AppRoute.MainTabs) {
                            NavigationBar {
                                navTabs.forEach { tab ->
                                    NavigationBarItem(
                                        selected = selectedTabId == tab.id,
                                        onClick = {
                                            if (tab.id == "home" && selectedTabId == "home") {
                                                scope.launch { homeFeedState.gridState.animateScrollToItem(0) }
                                            }
                                            selectedTabId = tab.id
                                        },
                                        icon = {
                                            if (tab.id == "you" && accountAvatarUrl.isNotBlank()) {
                                                AsyncImage(
                                                    model = accountAvatarUrl,
                                                    contentDescription = tab.label,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .size(24.dp)
                                                        .clip(CircleShape)
                                                )
                                            } else {
                                                Icon(tab.icon, contentDescription = tab.label)
                                            }
                                        },
                                        label = { Text(tab.label) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = if (isFullscreen) 0.dp else innerPadding.calculateBottomPadding())
            ) {
                when (currentRoute) {
                    is AppRoute.MainTabs -> {
                        when (selectedTabId) {
                            "home" -> HomeScreen(
                                feedState = homeFeedState,
                                onOpenVideo = { openVideo(it) },
                                onLongPressVideo = { contextMenuVideo = it },
                                onOpenChannel = { navigate(AppRoute.Channel(it)) }
                            )
                            "shorts" -> ShortsScreen(
                                shortsState = shortsFeedState,
                                isActiveTab = !isPlayerExpanded && !isPlaying,
                                onOpenChannel = { navigate(AppRoute.Channel(it)) },
                                onOpenDownloadSheet = { details -> externalDownloadDetails = details },
                                onPlayBackground = { info ->
                                    exoPlayer.pause()
                                    onPlayBackground(info)
                                }
                            )
                            "subs" -> SubscriptionsScreen(
                                subsState = subsFeedState,
                                onOpenVideo = { openVideo(it) },
                                onLongPressVideo = { contextMenuVideo = it },
                                onOpenChannel = { navigate(AppRoute.Channel(it)) }
                            )
                            else -> LibraryScreen(
                                onOpenVideo = { openVideo(it) },
                                onLongPressVideo = { contextMenuVideo = it },
                                onOpenDownloads = { navigate(AppRoute.Downloads) },
                                onOpenSettings = { navigate(AppRoute.Settings) }
                            )
                        }
                    }
                    is AppRoute.Channel -> {
                        ChannelScreen(
                            channelUrl = currentRoute.url,
                            onBack = { popBack() },
                            onOpenVideo = { openVideo(it) }
                        )
                    }
                    is AppRoute.Settings -> {
                        SettingsScreen(
                            themeMode = themeMode,
                            dynamicColor = dynamicColor,
                            colorPalette = colorPalette,
                            preferredQuality = preferredQuality,
                            shortsEnabled = shortsEnabled,
                            shortsTabVisible = shortsTabVisible,
                            onChangeThemeMode = { mode ->
                                themeMode = mode
                                AppPreferences.setThemeMode(context, mode)
                            },
                            onChangeDynamicColor = { enabled ->
                                dynamicColor = enabled
                                AppPreferences.setDynamicColorEnabled(context, enabled)
                            },
                            onChangeColorPalette = { palette ->
                                colorPalette = palette
                                AppPreferences.setColorPalette(context, palette)
                            },
                            onChangePreferredQuality = { quality ->
                                preferredQuality = quality
                                AppPreferences.setPreferredQuality(context, quality)
                            },
                            onChangeShortsEnabled = { enabled ->
                                shortsEnabled = enabled
                                AppPreferences.setShortsEnabled(context, enabled)
                            },
                            onChangeShortsTabVisible = { visible ->
                                shortsTabVisible = visible
                                AppPreferences.setShortsTabVisible(context, visible)
                            },
                            onAccountChanged = {
                                accountRevision += 1
                                NewPipeRepository.clearCache()
                                homeFeedState.videos = emptyList()
                                homeFeedState.cachedHomeVideos = emptyList()
                                homeFeedState.pageIndex = 0
                                homeFeedState.hasMore = true
                                shortsFeedState.shorts = emptyList()
                                shortsFeedState.pageIndex = 0
                                subsFeedState.hasLoadedOnce = false
                            },
                            onOpenDownloads = { navigate(AppRoute.Downloads) },
                            onBack = { popBack() }
                        )
                    }
                    is AppRoute.Downloads -> {
                        DownloadsScreen(
                            onBack = { popBack() },
                            onPlayLocalMedia = { title, uri, isAudio ->
                                closeMiniPlayer()
                                navigate(AppRoute.LocalPlayer(title, uri, isAudio))
                            }
                        )
                    }
                    is AppRoute.LocalPlayer -> {
                        LocalPlayerScreen(
                            title = currentRoute.title,
                            uri = currentRoute.uri,
                            isAudio = currentRoute.isAudio,
                            isFullscreen = isFullscreen,
                            onToggleFullscreen = { onSetFullscreen(!isFullscreen) },
                            onBack = { popBack() }
                        )
                    }
                }

                val targetUrl = activeVideoUrl
                if (targetUrl != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val progress = expandAnim.value
                                translationY = (1f - progress) * screenHeightPx
                                alpha = if (progress <= 0.01f) 0f else (progress * 1.35f).coerceIn(0f, 1f)
                            }
                            .then(
                                if (isPlayerExpanded && !isFullscreen) {
                                    Modifier.pointerInput(screenHeightPx) {
                                        detectVerticalDragGestures(
                                            onVerticalDrag = { change, dragAmount ->
                                                if (dragAmount > 0f || expandAnim.value < 1f) {
                                                    change.consume()
                                                    val deltaProgress = -dragAmount / (screenHeightPx * 0.55f)
                                                    val next = (expandAnim.value + deltaProgress).coerceIn(0f, 1f)
                                                    scope.launch { expandAnim.snapTo(next) }
                                                }
                                            },
                                            onDragEnd = {
                                                scope.launch {
                                                    if (expandAnim.value <= 0.78f) {
                                                        isPlayerExpanded = false
                                                    } else {
                                                        expandAnim.animateTo(
                                                            1f,
                                                            spring(dampingRatio = 0.90f, stiffness = Spring.StiffnessMediumLow)
                                                        )
                                                    }
                                                }
                                            }
                                        )
                                    }
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        VideoDetailScreen(
                            exoPlayer = exoPlayer,
                            videoUrl = targetUrl,
                            details = activeVideoDetails,
                            selectedQuality = selectedQuality,
                            isLoading = isVideoLoading,
                            errorMessage = videoError,
                            onRetry = { loadActiveVideo(targetUrl) },
                            onSelectQuality = { selectedQuality = it },
                            isFullscreen = isFullscreen,
                            onToggleFullscreen = { onSetFullscreen(!isFullscreen) },
                            onMinimize = {
                                if (isFullscreen) onSetFullscreen(false)
                                isPlayerExpanded = false
                            },
                            onOpenVideo = { openVideo(it) },
                            onLongPressVideo = { contextMenuVideo = it },
                            onOpenChannel = { navigate(AppRoute.Channel(it)) },
                            onPlayBackground = { info ->
                                exoPlayer.pause()
                                onPlayBackground(info)
                            },
                            onPlayPopup = { info ->
                                exoPlayer.pause()
                                onPlayPopup(info)
                            },
                            onShare = onShare,
                            selectedAudioTrack = selectedAudioTrack,
                            onSelectAudioTrack = { selectedAudioTrack = it }
                        )
                    }
                }
            }
        }

        val selectedMenuVideo = contextMenuVideo
        if (selectedMenuVideo != null) {
            VideoOptionsBottomSheet(
                video = selectedMenuVideo,
                onDismiss = { contextMenuVideo = null },
                onPlayBackground = { info ->
                    exoPlayer.pause()
                    onPlayBackground(info)
                },
                onPlayPopup = { info ->
                    exoPlayer.pause()
                    onPlayPopup(info)
                },
                onOpenDownloadSheet = { details ->
                    externalDownloadDetails = details
                },
                onOpenChannel = { channelUrl ->
                    navigate(AppRoute.Channel(channelUrl))
                }
            )
        }

        val pendingDownload = externalDownloadDetails
        if (pendingDownload != null) {
            DownloadBottomSheet(
                videoTitle = pendingDownload.title,
                options = pendingDownload.downloadOptions,
                onDismiss = { externalDownloadDetails = null }
            )
        }
    }
}
