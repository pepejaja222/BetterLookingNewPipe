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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import org.schabi.newpipe.NewMainActivity
import org.schabi.newpipe.R
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.ui.components.DownloadBottomSheet
import org.schabi.newpipe.ui.components.EmbeddedPlayer
import org.schabi.newpipe.ui.components.VideoOptionsBottomSheet
import org.schabi.newpipe.ui.data.AppPreferences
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

@OptIn(UnstableApi::class)
@Composable
fun NewPipeApp(
    initialVideoUrl: String? = null,
    isFullscreen: Boolean,
    onSetFullscreen: (Boolean) -> Unit,
    onPlayBackground: (StreamInfo) -> Unit,
    onPlayPopup: (StreamInfo) -> Unit,
    onShare: (String, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }.coerceAtLeast(1f)

    var themeMode by remember { mutableStateOf(AppPreferences.getThemeMode(context)) }
    var dynamicColor by remember { mutableStateOf(AppPreferences.isDynamicColorEnabled(context)) }
    var colorPalette by remember { mutableStateOf(AppPreferences.getColorPalette(context)) }
    var preferredQuality by remember { mutableStateOf(AppPreferences.getPreferredQuality(context)) }

    // Estados persistentes de las pestañas para no recargar al cambiar entre ellas
    val homeFeedState = remember { PersistentFeedState() }
    val subsFeedState = remember { PersistentSubscriptionsState() }

    // ExoPlayer optimizado para arranque rápido de reproducción
    val exoPlayer = remember(context) {
        val fastLoadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(12_000, 45_000, 600, 1_200)
            .build()
        ExoPlayer.Builder(context)
            .setLoadControl(fastLoadControl)
            .build()
            .apply { playWhenReady = true }
    }

    var isPlaying by remember { mutableStateOf(false) }

    var activeVideoUrl by remember { mutableStateOf<String?>(initialVideoUrl?.takeIf { it.isNotBlank() }) }
    var activeVideoDetails by remember { mutableStateOf<VideoDetails?>(null) }
    var selectedQuality by remember { mutableStateOf<VideoQualityOption?>(null) }
    var isVideoLoading by remember { mutableStateOf(false) }
    var videoError by remember { mutableStateOf<String?>(null) }
    var isPlayerExpanded by remember { mutableStateOf(!initialVideoUrl.isNullOrBlank()) }

    // Progreso fluido: 0f = minimizado, 1f = expandido
    val expandAnim = remember { Animatable(if (!initialVideoUrl.isNullOrBlank()) 1f else 0f) }

    var contextMenuVideo by remember { mutableStateOf<VideoItem?>(null) }
    var externalDownloadDetails by remember { mutableStateOf<VideoDetails?>(null) }

    LaunchedEffect(isPlayerExpanded) {
        expandAnim.animateTo(
            targetValue = if (isPlayerExpanded) 1f else 0f,
            animationSpec = spring(
                dampingRatio = 0.9f,
                stiffness = Spring.StiffnessMedium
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
        scope.launch {
            isVideoLoading = true
            videoError = null
            NewPipeRepository.loadVideoDetails(url)
                .onSuccess { info ->
                    activeVideoDetails = info
                    selectedQuality = info.qualities.firstOrNull {
                        it.label.contains(preferredQuality, ignoreCase = true)
                    } ?: info.qualities.firstOrNull()
                    updatePlaybackNotification()
                    NewPipeRepository.markVideoAsWatched(context, url)
                }
                .onFailure {
                    videoError = it.localizedMessage ?: "No se pudo cargar el video"
                }
            isVideoLoading = false
        }
    }

    fun openVideo(url: String) {
        if (url.isBlank()) return
        if (isFullscreen) onSetFullscreen(false)
        if (activeVideoUrl != url) {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            activeVideoDetails = null
            selectedQuality = null
            activeVideoUrl = url
            loadActiveVideo(url)
        }
        isPlayerExpanded = true
    }

    fun closeMiniPlayer() {
        if (isFullscreen) onSetFullscreen(false)
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        activeVideoUrl = null
        activeVideoDetails = null
        selectedQuality = null
        isPlayerExpanded = false
        scope.launch { expandAnim.snapTo(0f) }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(PLAYBACK_NOTIFICATION_ID)
    }

    LaunchedEffect(initialVideoUrl) {
        if (!initialVideoUrl.isNullOrBlank() && activeVideoDetails == null) {
            loadActiveVideo(initialVideoUrl)
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    val backStack = remember { mutableStateListOf<AppRoute>(AppRoute.MainTabs) }
    val currentRoute = backStack.last()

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

    val tabs = listOf("Para ti", "Suscripciones", "Tú")
    val tabIcons = listOf(
        Icons.Default.Home,
        Icons.Default.Subscriptions,
        Icons.Default.AccountCircle
    )

    NewPipeTheme(
        themeMode = themeMode,
        dynamicColor = dynamicColor,
        colorPalette = colorPalette
    ) {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (!isFullscreen && expandAnim.value < 0.5f) {
                    Column {
                        if (activeVideoUrl != null) {
                            Surface(
                                tonalElevation = 6.dp,
                                shadowElevation = 8.dp,
                                shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(70.dp)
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
                                                        expandAnim.animateTo(
                                                            1f,
                                                            spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium)
                                                        )
                                                    } else {
                                                        isPlayerExpanded = false
                                                        expandAnim.animateTo(
                                                            0f,
                                                            spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium)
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
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .aspectRatio(16f / 9f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(MaterialTheme.colorScheme.surface)
                                    ) {
                                        if (expandAnim.value <= 0.05f) {
                                            EmbeddedPlayer(
                                                exoPlayer = exoPlayer,
                                                qualities = activeVideoDetails?.qualities.orEmpty(),
                                                selectedQuality = selectedQuality,
                                                onSelectQuality = { selectedQuality = it },
                                                isFullscreen = false,
                                                isMiniMode = true,
                                                onToggleFullscreen = {},
                                                onMinimize = {},
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            AsyncImage(
                                                model = activeVideoDetails?.thumbnailUrl.orEmpty(),
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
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
                                            text = activeVideoDetails?.channelName ?: "Desliza hacia arriba para abrir",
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
                                tabs.forEachIndexed { index, label ->
                                    NavigationBarItem(
                                        selected = selectedTab == index,
                                        onClick = { selectedTab = index },
                                        icon = { Icon(tabIcons[index], contentDescription = label) },
                                        label = { Text(label) }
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
                        when (selectedTab) {
                            0 -> HomeScreen(
                                feedState = homeFeedState,
                                onOpenVideo = { openVideo(it) },
                                onLongPressVideo = { contextMenuVideo = it },
                                onOpenChannel = { navigate(AppRoute.Channel(it)) }
                            )
                            1 -> SubscriptionsScreen(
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

                // Vista expandida del reproductor acelerada por GPU (graphicsLayer)
                val targetUrl = activeVideoUrl
                if (targetUrl != null && expandAnim.value > 0.05f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationY = (1f - expandAnim.value) * screenHeightPx
                                alpha = (expandAnim.value * 1.4f).coerceIn(0f, 1f)
                            }
                            .pointerInput(isFullscreen, screenHeightPx) {
                                if (!isFullscreen) {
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
                                                    expandAnim.animateTo(
                                                        0f,
                                                        spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium)
                                                    )
                                                } else {
                                                    isPlayerExpanded = true
                                                    expandAnim.animateTo(
                                                        1f,
                                                        spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium)
                                                    )
                                                }
                                            }
                                        }
                                    )
                                }
                            }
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
                            onShare = onShare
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
