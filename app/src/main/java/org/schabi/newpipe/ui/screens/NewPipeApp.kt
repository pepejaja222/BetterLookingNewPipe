package org.schabi.newpipe.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.ui.components.MiniPlayerBar
import org.schabi.newpipe.ui.data.AppPreferences
import org.schabi.newpipe.ui.data.NewPipeRepository
import org.schabi.newpipe.ui.data.VideoDetails
import org.schabi.newpipe.ui.data.VideoQualityOption
import org.schabi.newpipe.ui.theme.NewPipeTheme

sealed interface AppRoute {
    data object MainTabs : AppRoute
    data class Channel(val url: String) : AppRoute
    data object Settings : AppRoute
    data object Downloads : AppRoute
    data class LocalPlayer(val title: String, val uri: String, val isAudio: Boolean) : AppRoute
}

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

    var themeMode by remember { mutableStateOf(AppPreferences.getThemeMode(context)) }
    var dynamicColor by remember { mutableStateOf(AppPreferences.isDynamicColorEnabled(context)) }
    var preferredQuality by remember { mutableStateOf(AppPreferences.getPreferredQuality(context)) }

    // Instancia única de ExoPlayer para permitir minireproductor continuo
    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            playWhenReady = true
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            exoPlayer.release()
        }
    }

    // Estado del reproductor activo (expandido o en minireproductor)
    var activeVideoUrl by remember { mutableStateOf<String?>(initialVideoUrl?.takeIf { it.isNotBlank() }) }
    var activeVideoDetails by remember { mutableStateOf<VideoDetails?>(null) }
    var selectedQuality by remember { mutableStateOf<VideoQualityOption?>(null) }
    var isVideoLoading by remember { mutableStateOf(false) }
    var videoError by remember { mutableStateOf<String?>(null) }
    var isPlayerExpanded by remember { mutableStateOf(!initialVideoUrl.isNullOrBlank()) }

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

    val tabs = listOf("Inicio", "Suscripciones", "Biblioteca")
    val tabIcons = listOf(
        Icons.Default.Home,
        Icons.Default.Subscriptions,
        Icons.Default.VideoLibrary
    )

    NewPipeTheme(
        themeMode = themeMode,
        dynamicColor = dynamicColor
    ) {
        Scaffold(
            bottomBar = {
                if (!isFullscreen && !isPlayerExpanded) {
                    Column {
                        if (activeVideoUrl != null) {
                            MiniPlayerBar(
                                exoPlayer = exoPlayer,
                                videoDetails = activeVideoDetails,
                                fallbackTitle = "Cargando video...",
                                onExpand = { isPlayerExpanded = true },
                                onClose = { closeMiniPlayer() }
                            )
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
                    .padding(if (isFullscreen) PaddingValues() else innerPadding)
            ) {
                if (isPlayerExpanded && activeVideoUrl != null) {
                    VideoDetailScreen(
                        exoPlayer = exoPlayer,
                        videoUrl = activeVideoUrl!!,
                        details = activeVideoDetails,
                        selectedQuality = selectedQuality,
                        isLoading = isVideoLoading,
                        errorMessage = videoError,
                        onRetry = { loadActiveVideo(activeVideoUrl!!) },
                        onSelectQuality = { selectedQuality = it },
                        isFullscreen = isFullscreen,
                        onToggleFullscreen = { onSetFullscreen(!isFullscreen) },
                        onMinimize = {
                            if (isFullscreen) onSetFullscreen(false)
                            isPlayerExpanded = false
                        },
                        onOpenVideo = { openVideo(it) },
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
                } else {
                    when (currentRoute) {
                        is AppRoute.MainTabs -> {
                            when (selectedTab) {
                                0 -> HomeScreen(
                                    onOpenVideo = { openVideo(it) },
                                    onOpenChannel = { navigate(AppRoute.Channel(it)) },
                                    onOpenSettings = { navigate(AppRoute.Settings) }
                                )
                                1 -> SubscriptionsScreen(
                                    onOpenVideo = { openVideo(it) },
                                    onOpenChannel = { navigate(AppRoute.Channel(it)) },
                                    onOpenSettings = { navigate(AppRoute.Settings) }
                                )
                                else -> LibraryScreen(
                                    onOpenVideo = { openVideo(it) },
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
                                preferredQuality = preferredQuality,
                                onChangeThemeMode = { mode ->
                                    themeMode = mode
                                    AppPreferences.setThemeMode(context, mode)
                                },
                                onChangeDynamicColor = { enabled ->
                                    dynamicColor = enabled
                                    AppPreferences.setDynamicColorEnabled(context, enabled)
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
                }
            }
        }
    }
}
