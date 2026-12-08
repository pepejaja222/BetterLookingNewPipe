package org.schabi.newpipe.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.ui.data.AppPreferences
import org.schabi.newpipe.ui.theme.NewPipeTheme

sealed interface AppRoute {
    data object MainTabs : AppRoute
    data class VideoDetail(val url: String) : AppRoute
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
    onDownload: (StreamInfo) -> Unit,
    onShare: (String, String) -> Unit
) {
    val context = LocalContext.current
    var themeMode by remember { mutableStateOf(AppPreferences.getThemeMode(context)) }
    var dynamicColor by remember { mutableStateOf(AppPreferences.isDynamicColorEnabled(context)) }
    var preferredQuality by remember { mutableStateOf(AppPreferences.getPreferredQuality(context)) }

    var selectedTab by remember { mutableIntStateOf(0) }
    val backStack = remember {
        mutableStateListOf<AppRoute>(AppRoute.MainTabs).apply {
            if (!initialVideoUrl.isNullOrBlank()) add(AppRoute.VideoDetail(initialVideoUrl))
        }
    }

    val currentRoute = backStack.last()

    fun navigate(route: AppRoute) {
        if (isFullscreen) onSetFullscreen(false)
        backStack.add(route)
    }

    fun popBack() {
        if (isFullscreen) {
            onSetFullscreen(false)
        } else if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    BackHandler(enabled = isFullscreen || backStack.size > 1) {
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
                if (currentRoute is AppRoute.MainTabs && !isFullscreen) {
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
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (isFullscreen) PaddingValues() else innerPadding)
            ) {
                when (currentRoute) {
                    is AppRoute.MainTabs -> {
                        when (selectedTab) {
                            0 -> HomeScreen(
                                onOpenVideo = { navigate(AppRoute.VideoDetail(it)) },
                                onOpenChannel = { navigate(AppRoute.Channel(it)) },
                                onOpenSettings = { navigate(AppRoute.Settings) }
                            )
                            1 -> SubscriptionsScreen(
                                onOpenVideo = { navigate(AppRoute.VideoDetail(it)) },
                                onOpenChannel = { navigate(AppRoute.Channel(it)) },
                                onOpenSettings = { navigate(AppRoute.Settings) }
                            )
                            else -> LibraryScreen(
                                onOpenVideo = { navigate(AppRoute.VideoDetail(it)) },
                                onOpenDownloads = { navigate(AppRoute.Downloads) },
                                onOpenSettings = { navigate(AppRoute.Settings) }
                            )
                        }
                    }
                    is AppRoute.VideoDetail -> {
                        VideoDetailScreen(
                            videoUrl = currentRoute.url,
                            preferredQuality = preferredQuality,
                            isFullscreen = isFullscreen,
                            onToggleFullscreen = { onSetFullscreen(!isFullscreen) },
                            onBack = { popBack() },
                            onOpenVideo = { navigate(AppRoute.VideoDetail(it)) },
                            onOpenChannel = { navigate(AppRoute.Channel(it)) },
                            onPlayBackground = onPlayBackground,
                            onPlayPopup = onPlayPopup,
                            onDownload = onDownload,
                            onShare = onShare
                        )
                    }
                    is AppRoute.Channel -> {
                        ChannelScreen(
                            channelUrl = currentRoute.url,
                            onBack = { popBack() },
                            onOpenVideo = { navigate(AppRoute.VideoDetail(it)) }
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
