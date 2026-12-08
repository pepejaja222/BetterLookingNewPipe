package org.schabi.newpipe.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.NotInterested
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import org.schabi.newpipe.ui.data.VideoItem

@Composable
fun VideoOptionsFloatingDialog(
    video: VideoItem,
    onDismiss: () -> Unit,
    onPlayBackground: () -> Unit,
    onPlayPopup: () -> Unit,
    onSaveToPlaylist: () -> Unit,
    onDownload: () -> Unit,
    onOpenChannel: () -> Unit,
    onShare: () -> Unit,
    onNotInterested: () -> Unit,
    onBlockChannel: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 8.dp,
            shadowElevation = 12.dp,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .widthIn(min = 280.dp, max = 400.dp)
        ) {
            Column(modifier = Modifier.padding(vertical = 12.dp)) {
                // Cabecera con miniatura + botón X de cierre cómodo
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, bottom = 10.dp)
                ) {
                    AsyncImage(
                        model = video.thumbnailUrl,
                        contentDescription = video.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(76.dp)
                            .height(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = video.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = video.channel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar")
                    }
                }

                HorizontalDivider()

                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    FloatingOptionRow(Icons.Default.Headphones, "Reproducir en segundo plano") {
                        onDismiss(); onPlayBackground()
                    }
                    FloatingOptionRow(Icons.Default.PictureInPictureAlt, "Reproducir en ventana emergente") {
                        onDismiss(); onPlayPopup()
                    }
                    FloatingOptionRow(Icons.AutoMirrored.Filled.PlaylistAdd, "Guardar en lista") {
                        onDismiss(); onSaveToPlaylist()
                    }
                    FloatingOptionRow(Icons.Default.Download, "Descargar vídeo o audio") {
                        onDismiss(); onDownload()
                    }
                    if (video.channelUrl.isNotBlank()) {
                        FloatingOptionRow(Icons.Default.Person, "Ir al canal") {
                            onDismiss(); onOpenChannel()
                        }
                    }
                    FloatingOptionRow(Icons.Default.Share, "Compartir") {
                        onDismiss(); onShare()
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    FloatingOptionRow(Icons.Default.NotInterested, "No me interesa") {
                        onDismiss(); onNotInterested()
                    }
                    if (video.channelUrl.isNotBlank()) {
                        FloatingOptionRow(Icons.Default.Block, "No recomendar este canal") {
                            onDismiss(); onBlockChannel()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingOptionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 13.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
