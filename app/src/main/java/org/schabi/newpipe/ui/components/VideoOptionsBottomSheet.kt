package org.schabi.newpipe.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.ui.data.NewPipeRepository
import org.schabi.newpipe.ui.data.PlaylistItem
import org.schabi.newpipe.ui.data.VideoDetails
import org.schabi.newpipe.ui.data.VideoItem

private data class VideoMenuAction(
    val title: String,
    val icon: ImageVector,
    val onClick: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoOptionsBottomSheet(
    video: VideoItem,
    onDismiss: () -> Unit,
    onPlayBackground: (StreamInfo) -> Unit,
    onPlayPopup: (StreamInfo) -> Unit,
    onOpenDownloadSheet: (VideoDetails) -> Unit,
    onOpenChannel: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var visible by remember { mutableStateOf(false) }
    var isWorking by remember { mutableStateOf(false) }
    var showPlaylistDialog by remember { mutableStateOf(false) }
    var playlists by remember { mutableStateOf<List<PlaylistItem>>(emptyList()) }
    var newPlaylistName by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        visible = true
    }

    val actions = listOf(
        VideoMenuAction(
            title = "Comenzar a reproducir en segundo plano",
            icon = Icons.Default.Headphones,
            onClick = {
                scope.launch {
                    isWorking = true
                    NewPipeRepository.getStreamInfo(video.url)
                        .onSuccess { info ->
                            onDismiss()
                            onPlayBackground(info)
                        }
                        .onFailure {
                            Toast.makeText(context, "No se pudo cargar el audio", Toast.LENGTH_SHORT).show()
                        }
                    isWorking = false
                }
            }
        ),
        VideoMenuAction(
            title = "Reproducir en modo emergente",
            icon = Icons.Default.PictureInPictureAlt,
            onClick = {
                scope.launch {
                    isWorking = true
                    NewPipeRepository.getStreamInfo(video.url)
                        .onSuccess { info ->
                            onDismiss()
                            onPlayPopup(info)
                        }
                        .onFailure {
                            Toast.makeText(context, "No se pudo abrir en modo emergente", Toast.LENGTH_SHORT).show()
                        }
                    isWorking = false
                }
            }
        ),
        VideoMenuAction(
            title = "Descargar",
            icon = Icons.Default.Download,
            onClick = {
                scope.launch {
                    isWorking = true
                    NewPipeRepository.loadVideoDetails(video.url)
                        .onSuccess { details ->
                            onDismiss()
                            onOpenDownloadSheet(details)
                        }
                        .onFailure {
                            Toast.makeText(context, "No se pudieron obtener los formatos", Toast.LENGTH_SHORT).show()
                        }
                    isWorking = false
                }
            }
        ),
        VideoMenuAction(
            title = "Añadir a la lista de reproducción",
            icon = Icons.AutoMirrored.Filled.PlaylistAdd,
            onClick = {
                scope.launch {
                    playlists = NewPipeRepository.getPlaylists(context).getOrDefault(emptyList())
                    showPlaylistDialog = true
                }
            }
        ),
        VideoMenuAction(
            title = "Compartir",
            icon = Icons.Default.Share,
            onClick = {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, video.title)
                    putExtra(Intent.EXTRA_TEXT, video.url)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Compartir"))
                onDismiss()
            }
        ),
        VideoMenuAction(
            title = "Abrir en el navegador",
            icon = Icons.AutoMirrored.Filled.OpenInNew,
            onClick = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(video.url)))
                }
                onDismiss()
            }
        ),
        VideoMenuAction(
            title = "Marcar como visto",
            icon = Icons.Default.CheckCircleOutline,
            onClick = {
                scope.launch {
                    isWorking = true
                    NewPipeRepository.markVideoAsWatched(context, video.url)
                        .onSuccess {
                            Toast.makeText(context, "Marcado como visto", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }
                        .onFailure {
                            Toast.makeText(context, "No se pudo guardar en el historial", Toast.LENGTH_SHORT).show()
                        }
                    isWorking = false
                }
            }
        ),
        VideoMenuAction(
            title = "Mostrar detalles del canal",
            icon = Icons.Default.AccountCircle,
            onClick = {
                if (video.channelUrl.isNotBlank()) {
                    onDismiss()
                    onOpenChannel(video.channelUrl)
                } else {
                    scope.launch {
                        isWorking = true
                        NewPipeRepository.getStreamInfo(video.url)
                            .onSuccess { info ->
                                val chUrl = info.uploaderUrl.orEmpty()
                                if (chUrl.isNotBlank()) {
                                    onDismiss()
                                    onOpenChannel(chUrl)
                                }
                            }
                        isWorking = false
                    }
                }
            }
        )
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 20.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(88.dp)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    AsyncImage(
                        model = video.thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = video.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = video.channel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isWorking) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(4.dp))

            actions.forEachIndexed { index, action ->
                AnimatedVisibility(
                    visible = visible,
                    enter = fadeIn(animationSpec = tween(durationMillis = 180, delayMillis = index * 25)) +
                        slideInVertically(
                            animationSpec = tween(durationMillis = 220, delayMillis = index * 25),
                            initialOffsetY = { it / 3 }
                        )
                ) {
                    ListItem(
                        headlineContent = {
                            Text(
                                text = action.title,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        },
                        leadingContent = {
                            Icon(
                                imageVector = action.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isWorking) { action.onClick() }
                            .padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }

    if (showPlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showPlaylistDialog = false },
            title = { Text("Añadir a lista de reproducción") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        label = { Text("Crear nueva lista") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (newPlaylistName.isNotBlank()) {
                        TextButton(onClick = {
                            val name = newPlaylistName.trim()
                            scope.launch {
                                NewPipeRepository.createPlaylistWithVideo(context, name, video.url)
                                    .onSuccess {
                                        Toast.makeText(context, "Añadido a \"$name\"", Toast.LENGTH_SHORT).show()
                                        showPlaylistDialog = false
                                        onDismiss()
                                    }
                            }
                        }) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Crear y añadir")
                        }
                    }

                    if (playlists.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider()
                        playlists.forEach { playlist ->
                            ListItem(
                                headlineContent = { Text(playlist.name) },
                                modifier = Modifier.clickable {
                                    scope.launch {
                                        NewPipeRepository.addVideoToPlaylist(context, playlist.id, video.url)
                                            .onSuccess {
                                                Toast.makeText(
                                                    context,
                                                    "Añadido a \"${playlist.name}\"",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                                showPlaylistDialog = false
                                                onDismiss()
                                            }
                                    }
                                }
                            )
                        }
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
