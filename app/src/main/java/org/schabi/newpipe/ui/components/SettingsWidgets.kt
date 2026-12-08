package org.schabi.newpipe.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import org.schabi.newpipe.ui.data.AppPreferences
import org.schabi.newpipe.ui.data.NewPipeRepository
import org.schabi.newpipe.ui.data.PlaylistItem

// Color más oscuro y legible para los subtítulos pequeños en Ajustes
@Composable
fun SettingsSupportingText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
    )
}

@Composable
fun PersonalizedRecommendationsSettingItem() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(AppPreferences.isPersonalizedFeedEnabled(context)) }

    ListItem(
        headlineContent = {
            Text(
                text = "Recomendaciones personalizadas",
                fontWeight = FontWeight.Medium
            )
        },
        supportingContent = {
            SettingsSupportingText(
                if (enabled) "Activo: personaliza «Para ti» y «Shorts» según tus gustos"
                else "Desactivado: muestra únicamente tendencias generales"
            )
        },
        trailingContent = {
            Switch(
                checked = enabled,
                onCheckedChange = { checked ->
                    enabled = checked
                    AppPreferences.setPersonalizedFeedEnabled(context, checked)
                    NewPipeRepository.clearCache()
                }
            )
        },
        modifier = Modifier.clickable {
            val next = !enabled
            enabled = next
            AppPreferences.setPersonalizedFeedEnabled(context, next)
            NewPipeRepository.clearCache()
        }
    )
}

@Composable
fun SettingsPlaylistsCard(
    playlists: List<PlaylistItem>,
    onOpenPlaylist: (PlaylistItem) -> Unit,
    modifier: Modifier = Modifier,
    collapsedMaxItems: Int = 3
) {
    var expanded by remember { mutableStateOf(false) }
    val visiblePlaylists = if (expanded) playlists else playlists.take(collapsedMaxItems)

    Surface(
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 2.dp,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .animateContentSize()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Tus listas (${playlists.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (playlists.isEmpty()) {
                SettingsSupportingText("Aún no tienes listas guardadas.")
            } else {
                visiblePlaylists.forEachIndexed { idx, playlist ->
                    YouTubeStylePlaylistRow(
                        playlist = playlist,
                        onClick = { onOpenPlaylist(playlist) }
                    )
                    if (idx < visiblePlaylists.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                    }
                }

                if (playlists.size > collapsedMaxItems) {
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = { expanded = !expanded },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text(
                            text = if (expanded) "Mostrar menos"
                            else "Ver todas las listas (${playlists.size - collapsedMaxItems} más)"
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun YouTubeStylePlaylistRow(
    playlist: PlaylistItem,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
    ) {
        // Miniatura 16:9 estilo YouTube con barra oscura lateral e icono de lista + contador
        Box(
            modifier = Modifier
                .width(106.dp)
                .height(60.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
            if (playlist.thumbnailUrl.isNotBlank()) {
                AsyncImage(
                    model = playlist.thumbnailUrl,
                    contentDescription = playlist.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(30.dp).align(Alignment.CenterStart).padding(start = 18.dp)
                )
            }

            // Panel lateral semitransparente estilo YouTube
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(40.dp)
                    .background(Color.Black.copy(alpha = 0.72f))
            ) {
                if (playlist.streamCount > 0) {
                    Text(
                        text = playlist.streamCount.toString(),
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (playlist.isRemote) Icons.Default.CloudDone else Icons.Default.PhoneAndroid,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.70f),
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                val countPart = if (playlist.streamCount > 0) "${playlist.streamCount} vídeos • " else ""
                SettingsSupportingText(
                    countPart + if (playlist.isRemote) "Cuenta de Google" else "Lista local"
                )
            }
        }
    }
}

@Composable
fun FeedColumnsSettingItem() {
    val context = LocalContext.current
    var columns by remember { mutableStateOf(AppPreferences.getFeedGridColumns(context)) }
    val options = listOf(1 to "Grande (1)", 2 to "Mediano (2)", 3 to "Compacto (3)")

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text("Tamaño de vídeos en el feed", fontWeight = FontWeight.Medium)
        SettingsSupportingText("Elige cuántos vídeos aparecen por fila en Inicio y búsquedas")
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (count, label) ->
                androidx.compose.material3.FilterChip(
                    selected = columns == count,
                    onClick = {
                        columns = count
                        AppPreferences.setFeedGridColumns(context, count)
                    },
                    label = { Text(label) }
                )
            }
        }
    }
}

@Composable
fun PlayerGesturesSettingItem() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(AppPreferences.isPlayerGesturesEnabled(context)) }

    ListItem(
        headlineContent = { Text("Gestos de brillo y volumen", fontWeight = FontWeight.Medium) },
        supportingContent = {
            SettingsSupportingText("Desliza verticalmente a izquierda (brillo) y derecha (volumen) al ver un vídeo")
        },
        trailingContent = {
            Switch(
                checked = enabled,
                onCheckedChange = {
                    enabled = it
                    AppPreferences.setPlayerGesturesEnabled(context, it)
                }
            )
        },
        modifier = Modifier.clickable {
            val next = !enabled
            enabled = next
            AppPreferences.setPlayerGesturesEnabled(context, next)
        }
    )
}

/** Cabecera para la pestaña "Tú" y Ajustes con la foto y nombre reales de Google */
@Composable
fun GoogleAccountProfileHeader(
    onLoginClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isLoggedIn = AppPreferences.isYouTubeAccountLoggedIn(context)
    var name by remember { mutableStateOf(AppPreferences.getYouTubeAccountDisplayName(context)) }
    var handle by remember { mutableStateOf(AppPreferences.getYouTubeAccountHandle(context)) }
    var avatarUrl by remember { mutableStateOf(AppPreferences.getYouTubeAccountAvatarUrl(context)) }

    androidx.compose.runtime.LaunchedEffect(isLoggedIn) {
        if (isLoggedIn) {
            org.schabi.newpipe.ui.data.YouTubeAccountService.fetchAccountProfile(context)?.let { profile ->
                name = profile.displayName
                handle = profile.handle
                avatarUrl = profile.avatarUrl
            }
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = !isLoggedIn, onClick = onLoginClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(56.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer)
        ) {
            if (isLoggedIn && avatarUrl.isNotBlank()) {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = name.firstOrNull()?.uppercase() ?: if (isLoggedIn) "G" else "T",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (isLoggedIn) name.ifBlank { "Cuenta de Google" } else "Modo Local",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            SettingsSupportingText(
                if (isLoggedIn) handle.ifBlank { "Sincronizado con YouTube" }
                else "Pulsa para iniciar sesión con tu cuenta de Google"
            )
        }
    }
}
