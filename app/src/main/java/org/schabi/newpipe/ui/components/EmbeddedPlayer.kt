package org.schabi.newpipe.ui.components

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import org.schabi.newpipe.ui.data.VideoQualityOption

private const val PLAYER_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"

@OptIn(UnstableApi::class)
@Composable
fun EmbeddedPlayer(
    exoPlayer: ExoPlayer,
    qualities: List<VideoQualityOption>,
    selectedQuality: VideoQualityOption?,
    onSelectQuality: (VideoQualityOption) -> Unit,
    isFullscreen: Boolean,
    isMiniMode: Boolean = false,
    onToggleFullscreen: () -> Unit,
    onMinimize: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showQualityMenu by remember { mutableStateOf(false) }

    DisposableEffect(exoPlayer, qualities, selectedQuality) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val currentIdx = qualities.indexOf(selectedQuality)
                if (currentIdx >= 0 && currentIdx + 1 < qualities.size) {
                    onSelectQuality(qualities[currentIdx + 1])
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
        }
    }

    LaunchedEffect(selectedQuality) {
        val option = selectedQuality ?: return@LaunchedEffect
        val currentTag = exoPlayer.currentMediaItem?.mediaId
        val targetTag = "${option.videoUrl}|${option.audioUrl.orEmpty()}"
        if (currentTag == targetTag) return@LaunchedEffect

        val resumePosition = if (exoPlayer.mediaItemCount > 0) {
            exoPlayer.currentPosition.coerceAtLeast(0L)
        } else {
            0L
        }

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(PLAYER_USER_AGENT)
            .setAllowCrossProtocolRedirects(true)

        if (option.audioUrl != null) {
            val mediaSourceFactory = ProgressiveMediaSource.Factory(httpFactory)
            val videoItem = MediaItem.Builder()
                .setMediaId(targetTag)
                .setUri(option.videoUrl)
                .build()
            val audioItem = MediaItem.Builder()
                .setUri(option.audioUrl)
                .build()
            val videoSource = mediaSourceFactory.createMediaSource(videoItem)
            val audioSource = mediaSourceFactory.createMediaSource(audioItem)
            exoPlayer.setMediaSource(MergingMediaSource(videoSource, audioSource))
        } else {
            val mediaItem = MediaItem.Builder()
                .setMediaId(targetTag)
                .setUri(option.videoUrl)
                .build()
            exoPlayer.setMediaItem(mediaItem)
        }
        exoPlayer.prepare()
        if (resumePosition > 0L) {
            exoPlayer.seekTo(resumePosition)
        }
        exoPlayer.playWhenReady = true
    }

    Box(
        modifier = modifier.background(Color.Black)
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = !isMiniMode
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { view ->
                if (view.player !== exoPlayer) {
                    view.player = exoPlayer
                }
                view.useController = !isMiniMode
            },
            modifier = Modifier.fillMaxSize()
        )

        if (!isMiniMode) {
            Surface(
                color = Color.Black.copy(alpha = 0.5f),
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
            ) {
                IconButton(onClick = {
                    if (isFullscreen) onToggleFullscreen() else onMinimize()
                }) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Minimizar reproductor",
                        tint = Color.White
                    )
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
            ) {
                if (qualities.isNotEmpty()) {
                    Box {
                        Surface(
                            color = Color.Black.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.padding(end = 6.dp)
                        ) {
                            IconButton(onClick = { showQualityMenu = true }) {
                                Icon(
                                    imageVector = Icons.Default.HighQuality,
                                    contentDescription = "Calidad",
                                    tint = Color.White
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = showQualityMenu,
                            onDismissRequest = { showQualityMenu = false }
                        ) {
                            qualities.forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        val prefix = if (option == selectedQuality) "✓ " else ""
                                        Text("$prefix${option.label}")
                                    },
                                    onClick = {
                                        showQualityMenu = false
                                        onSelectQuality(option)
                                    }
                                )
                            }
                        }
                    }
                }

                Surface(
                    color = Color.Black.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(50)
                ) {
                    IconButton(onClick = onToggleFullscreen) {
                        Icon(
                            imageVector = if (isFullscreen) {
                                Icons.Default.FullscreenExit
                            } else {
                                Icons.Default.Fullscreen
                            },
                            contentDescription = "Pantalla completa",
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}
