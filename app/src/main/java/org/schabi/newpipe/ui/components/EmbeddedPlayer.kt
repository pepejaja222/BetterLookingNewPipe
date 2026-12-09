package org.schabi.newpipe.ui.components

import android.view.TextureView
import android.view.ViewGroup
import android.widget.FrameLayout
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import kotlinx.coroutines.delay
import org.schabi.newpipe.ui.data.AppPreferences
import org.schabi.newpipe.ui.data.AudioTrackOption
import org.schabi.newpipe.ui.data.MediaCacheManager
import org.schabi.newpipe.ui.data.VideoQualityOption
import java.util.Locale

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
    modifier: Modifier = Modifier,
    audioTracks: List<AudioTrackOption> = emptyList(),
    selectedAudioTrack: AudioTrackOption? = null,
    onSelectAudioTrack: (AudioTrackOption) -> Unit = {}
) {
    val context = LocalContext.current
    var showQualityMenu by remember { mutableStateOf(false) }
    var showAudioMenu by remember { mutableStateOf(false) }
    var showControls by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(exoPlayer.isPlaying) }
    var isBuffering by remember { mutableStateOf(exoPlayer.playbackState == Player.STATE_BUFFERING) }
    var videoAspectRatio by remember { mutableFloatStateOf(16f / 9f) }

    var currentPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableFloatStateOf(0f) }

    val currentVideoGroupKey = remember(qualities) {
        qualities.firstOrNull()?.videoUrl.orEmpty()
    }
    var lastLoadedGroupKey by remember { mutableStateOf("") }
    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }

    LaunchedEffect(exoPlayer) {
        val defaultSpeed = AppPreferences.getDefaultPlaybackSpeed(context)
            .removeSuffix("x")
            .toFloatOrNull()
            ?.coerceIn(0.25f, 3.0f) ?: 1.0f
        exoPlayer.setPlaybackSpeed(defaultSpeed)
    }

    DisposableEffect(exoPlayer, qualities, selectedQuality) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoAspectRatio = (videoSize.width.toFloat() * videoSize.pixelWidthHeightRatio) /
                        videoSize.height.toFloat()
                }
            }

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

    DisposableEffect(exoPlayer) {
        onDispose {
            textureViewRef?.let { tv ->
                runCatching { exoPlayer.clearVideoTextureView(tv) }
            }
        }
    }

    LaunchedEffect(exoPlayer, showControls, isMiniMode) {
        while (!isMiniMode && showControls) {
            if (!isScrubbing) {
                currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                val d = exoPlayer.duration
                if (d > 0L) durationMs = d
            }
            delay(400L)
        }
    }

    LaunchedEffect(showControls, isPlaying, showQualityMenu, showAudioMenu, isScrubbing) {
        if (showControls && isPlaying && !showQualityMenu && !showAudioMenu && !isScrubbing) {
            delay(3_500L)
            showControls = false
        }
    }

    LaunchedEffect(selectedQuality, selectedAudioTrack, currentVideoGroupKey) {
        val option = selectedQuality ?: return@LaunchedEffect
        val effectiveAudioUrl = if (option.audioUrl != null) {
            selectedAudioTrack?.url?.takeIf { it.isNotBlank() } ?: option.audioUrl
        } else {
            null
        }

        val currentTag = exoPlayer.currentMediaItem?.mediaId
        val targetTag = "${option.videoUrl}|${effectiveAudioUrl.orEmpty()}"
        if (currentTag == targetTag) return@LaunchedEffect

        val isSameVideoSwitch =
            lastLoadedGroupKey.isNotEmpty() && lastLoadedGroupKey == currentVideoGroupKey
        val resumePosition = if (isSameVideoSwitch && exoPlayer.mediaItemCount > 0) {
            exoPlayer.currentPosition.coerceAtLeast(0L)
        } else {
            0L
        }
        lastLoadedGroupKey = currentVideoGroupKey

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(PLAYER_USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(12_000)

        val cachedDataSourceFactory = MediaCacheManager.buildVideoDataSourceFactory(context, httpFactory)
        val mediaSourceFactory = ProgressiveMediaSource.Factory(cachedDataSourceFactory)

        if (effectiveAudioUrl != null) {
            val videoItem = MediaItem.Builder()
                .setMediaId(targetTag)
                .setUri(option.videoUrl)
                .build()
            val audioItem = MediaItem.Builder()
                .setUri(effectiveAudioUrl)
                .build()
            val videoSource = mediaSourceFactory.createMediaSource(videoItem)
            val audioSource = mediaSourceFactory.createMediaSource(audioItem)
            exoPlayer.setMediaSource(MergingMediaSource(videoSource, audioSource))
        } else {
            val mediaItem = MediaItem.Builder()
                .setMediaId(targetTag)
                .setUri(option.videoUrl)
                .build()
            exoPlayer.setMediaSource(mediaSourceFactory.createMediaSource(mediaItem))
        }

        exoPlayer.prepare()
        if (resumePosition > 0L) {
            exoPlayer.seekTo(resumePosition)
        }
        exoPlayer.playWhenReady = true
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .background(Color.Black)
            .clickable(
                enabled = !isMiniMode,
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) {
                showControls = !showControls
            }
    ) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    textureViewRef = this
                    exoPlayer.setVideoTextureView(this)
                }
            },
            update = { view ->
                if (textureViewRef !== view) {
                    textureViewRef = view
                    exoPlayer.setVideoTextureView(view)
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .aspectRatio(videoAspectRatio.coerceIn(0.5f, 2.4f), matchHeightConstraintsFirst = false)
        )

        if (isBuffering) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 3.dp,
                modifier = Modifier.size(38.dp)
            )
        }

        if (!isMiniMode) {
            AnimatedVisibility(
                visible = showControls,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.36f))
                ) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.45f),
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
                        // Selector de idioma / pista de audio
                        if (audioTracks.size > 1) {
                            Box {
                                Surface(
                                    color = Color.Black.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.padding(end = 6.dp)
                                ) {
                                    IconButton(onClick = { showAudioMenu = true }) {
                                        Icon(
                                            imageVector = Icons.Default.Translate,
                                            contentDescription = "Idioma de audio",
                                            tint = Color.White
                                        )
                                    }
                                }

                                DropdownMenu(
                                    expanded = showAudioMenu,
                                    onDismissRequest = { showAudioMenu = false }
                                ) {
                                    audioTracks.forEach { track ->
                                        DropdownMenuItem(
                                            text = {
                                                val prefix = if (track.id == selectedAudioTrack?.id) "✓ " else ""
                                                Text("$prefix${track.label}")
                                            },
                                            onClick = {
                                                showAudioMenu = false
                                                onSelectAudioTrack(track)
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // Selector de calidad
                        if (qualities.isNotEmpty()) {
                            Box {
                                Surface(
                                    color = Color.Black.copy(alpha = 0.45f),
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
                            color = Color.Black.copy(alpha = 0.45f),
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

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        IconButton(onClick = {
                            exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                        }) {
                            Icon(
                                imageVector = Icons.Default.Replay10,
                                contentDescription = "Retroceder 10 segundos",
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        Surface(
                            color = Color.Black.copy(alpha = 0.55f),
                            shape = CircleShape,
                            modifier = Modifier.size(56.dp)
                        ) {
                            IconButton(onClick = {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            }) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isPlaying) "Pausar" else "Reproducir",
                                    tint = Color.White,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                        }

                        IconButton(onClick = {
                            val maxDur = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                            exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(maxDur))
                        }) {
                            Icon(
                                imageVector = Icons.Default.Forward10,
                                contentDescription = "Adelantar 10 segundos",
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }

                    if (durationMs > 0L) {
                        val shownPos = if (isScrubbing) scrubPositionMs.toLong() else currentPosMs
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = formatPlayerTime(shownPos),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Slider(
                                    value = shownPos.toFloat().coerceIn(0f, durationMs.toFloat()),
                                    onValueChange = {
                                        isScrubbing = true
                                        scrubPositionMs = it
                                    },
                                    onValueChangeFinished = {
                                        exoPlayer.seekTo(scrubPositionMs.toLong())
                                        currentPosMs = scrubPositionMs.toLong()
                                        isScrubbing = false
                                    },
                                    valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                                    colors = SliderDefaults.colors(
                                        thumbColor = MaterialTheme.colorScheme.primary,
                                        activeTrackColor = MaterialTheme.colorScheme.primary,
                                        inactiveTrackColor = Color.White.copy(alpha = 0.35f)
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = formatPlayerTime(durationMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatPlayerTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}
