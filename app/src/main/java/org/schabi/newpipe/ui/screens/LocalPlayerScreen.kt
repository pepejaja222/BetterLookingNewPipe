package org.schabi.newpipe.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import org.schabi.newpipe.ui.components.EmbeddedPlayer
import org.schabi.newpipe.ui.data.VideoQualityOption

@Composable
fun LocalPlayerScreen(
    title: String,
    uri: String,
    isAudio: Boolean,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val localPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            playWhenReady = true
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            localPlayer.release()
        }
    }

    val localOption = remember(uri) {
        VideoQualityOption(label = "Local", videoUrl = uri, audioUrl = null)
    }

    if (isFullscreen) {
        EmbeddedPlayer(
            exoPlayer = localPlayer,
            qualities = emptyList(),
            selectedQuality = localOption,
            onSelectQuality = {},
            isFullscreen = true,
            onToggleFullscreen = onToggleFullscreen,
            onMinimize = onBack,
            modifier = Modifier.fillMaxSize()
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        EmbeddedPlayer(
            exoPlayer = localPlayer,
            qualities = emptyList(),
            selectedQuality = localOption,
            onSelectQuality = {},
            isFullscreen = false,
            onToggleFullscreen = onToggleFullscreen,
            onMinimize = onBack,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
        )

        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (isAudio) "Audio descargado (reproducción sin conexión)" else "Video descargado (reproducción sin conexión)",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
