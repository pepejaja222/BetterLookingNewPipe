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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.HighQuality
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import org.schabi.newpipe.ui.data.VideoQualityOption

@OptIn(UnstableApi::class)
@Composable
fun EmbeddedPlayer(
    qualities: List<VideoQualityOption>,
    selectedQuality: VideoQualityOption?,
    onSelectQuality: (VideoQualityOption) -> Unit,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showQualityMenu by remember { mutableStateOf(false) }

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            playWhenReady = true
        }
    }

    LaunchedEffect(selectedQuality) {
        val option = selectedQuality ?: return@LaunchedEffect
        val resumePosition = exoPlayer.currentPosition.coerceAtLeast(0L)

        if (option.audioUrl != null) {
            val dataSourceFactory = DefaultHttpDataSource.Factory()
            val mediaSourceFactory = ProgressiveMediaSource.Factory(dataSourceFactory)
            val videoSource = mediaSourceFactory.createMediaSource(MediaItem.fromUri(option.videoUrl))
            val audioSource = mediaSourceFactory.createMediaSource(MediaItem.fromUri(option.audioUrl))
            exoPlayer.setMediaSource(MergingMediaSource(videoSource, audioSource))
        } else {
            exoPlayer.setMediaItem(MediaItem.fromUri(option.videoUrl))
        }
        exoPlayer.prepare()
        if (resumePosition > 0L) {
            exoPlayer.seekTo(resumePosition)
        }
        exoPlayer.playWhenReady = true
    }

    DisposableEffect(Unit) {
        onDispose {
            exoPlayer.release()
        }
    }

    Box(
        modifier = modifier.background(Color.Black)
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = true
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Botón atrás flotante
        Surface(
            color = Color.Black.copy(alpha = 0.5f),
            shape = RoundedCornerShape(50),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
        ) {
            IconButton(onClick = {
                if (isFullscreen) onToggleFullscreen() else onBack()
            }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Atrás",
                    tint = Color.White
                )
            }
        }

        // Controles superiores de calidad y pantalla completa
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
