package org.schabi.newpipe.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Comment
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.ui.components.CompactVideoCard
import org.schabi.newpipe.ui.components.EmbeddedPlayer
import org.schabi.newpipe.ui.data.CommentItem
import org.schabi.newpipe.ui.data.NewPipeRepository
import org.schabi.newpipe.ui.data.VideoDetails
import org.schabi.newpipe.ui.data.VideoQualityOption

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoDetailScreen(
    videoUrl: String,
    preferredQuality: String,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onBack: () -> Unit,
    onOpenVideo: (String) -> Unit,
    onOpenChannel: (String) -> Unit,
    onPlayBackground: (StreamInfo) -> Unit,
    onPlayPopup: (StreamInfo) -> Unit,
    onDownload: (StreamInfo) -> Unit,
    onShare: (String, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var details by remember(videoUrl) { mutableStateOf<VideoDetails?>(null) }
    var selectedQuality by remember(videoUrl) { mutableStateOf<VideoQualityOption?>(null) }
    var isLoading by remember(videoUrl) { mutableStateOf(true) }
    var errorMessage by remember(videoUrl) { mutableStateOf<String?>(null) }
    var isSubscribed by remember(videoUrl) { mutableStateOf(false) }
    var showDescription by remember(videoUrl) { mutableStateOf(false) }
    var showCommentsSheet by remember(videoUrl) { mutableStateOf(false) }
    var comments by remember(videoUrl) { mutableStateOf<List<CommentItem>>(emptyList()) }
    var isLoadingComments by remember(videoUrl) { mutableStateOf(false) }

    fun loadDetails() {
        scope.launch {
            isLoading = true
            errorMessage = null
            NewPipeRepository.loadVideoDetails(videoUrl)
                .onSuccess { info ->
                    details = info
                    selectedQuality = info.qualities.firstOrNull {
                        it.label.contains(preferredQuality, ignoreCase = true)
                    } ?: info.qualities.firstOrNull()
                    isSubscribed = NewPipeRepository.isSubscribed(context, info.channelUrl)
                }
                .onFailure {
                    errorMessage = it.localizedMessage ?: "No se pudo cargar el video"
                }
            isLoading = false
        }
    }

    LaunchedEffect(videoUrl) { loadDetails() }

    if (isFullscreen) {
        EmbeddedPlayer(
            qualities = details?.qualities.orEmpty(),
            selectedQuality = selectedQuality,
            onSelectQuality = { selectedQuality = it },
            isFullscreen = true,
            onToggleFullscreen = onToggleFullscreen,
            onBack = onBack,
            modifier = Modifier.fillMaxSize()
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Reproductor embebido 16:9 en la zona superior
        if (details != null && selectedQuality != null) {
            EmbeddedPlayer(
                qualities = details!!.qualities,
                selectedQuality = selectedQuality,
                onSelectQuality = { selectedQuality = it },
                isFullscreen = false,
                onToggleFullscreen = onToggleFullscreen,
                onBack = onBack,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(Color.Black)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Atrás",
                        tint = Color.White
                    )
                }
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = Color.White
                    )
                }
            }
        }

        when {
            isLoading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
            errorMessage != null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = errorMessage ?: "Error",
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(onClick = { loadDetails() }) {
                        Text("Reintentar")
                    }
                }
            }
            details != null -> {
                val info = details!!
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    // Título y estadísticas
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = info.title,
                                style = MaterialTheme.typography.titleLarge
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            val metaParts = listOfNotNull(
                                info.viewsText.takeIf { it.isNotBlank() },
                                info.uploadDate.takeIf { it.isNotBlank() },
                                info.likesText.takeIf { it.isNotBlank() }?.let { "$it me gusta" }
                            )
                            Text(
                                text = metaParts.joinToString(" • "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Fila de canal + botón real de Suscribirse
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = info.channelUrl.isNotBlank()) {
                                    onOpenChannel(info.channelUrl)
                                }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                            ) {
                                if (info.channelAvatarUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = info.channelAvatarUrl,
                                        contentDescription = info.channelName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = info.channelName.firstOrNull()?.uppercase() ?: "C",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Text(
                                text = info.channelName,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )

                            Spacer(modifier = Modifier.width(8.dp))

                            if (isSubscribed) {
                                FilledTonalButton(onClick = {
                                    scope.launch {
                                        NewPipeRepository.toggleSubscription(
                                            context,
                                            info.channelName,
                                            info.channelUrl,
                                            info.channelAvatarUrl
                                        ).onSuccess { isSubscribed = it }
                                    }
                                }) {
                                    Text("Suscrito")
                                }
                            } else {
                                Button(onClick = {
                                    scope.launch {
                                        NewPipeRepository.toggleSubscription(
                                            context,
                                            info.channelName,
                                            info.channelUrl,
                                            info.channelAvatarUrl
                                        ).onSuccess { isSubscribed = it }
                                    }
                                }) {
                                    Text("Suscribirse")
                                }
                            }
                        }
                    }

                    // Acciones de NewPipe (Segundo plano, Popup, Descarga, Compartir, Comentarios)
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item {
                                AssistChip(
                                    onClick = { onPlayBackground(info.rawStreamInfo) },
                                    label = { Text("2.º plano") },
                                    leadingIcon = {
                                        Icon(Icons.Default.Headphones, contentDescription = null)
                                    }
                                )
                            }
                            item {
                                AssistChip(
                                    onClick = { onPlayPopup(info.rawStreamInfo) },
                                    label = { Text("Ventana") },
                                    leadingIcon = {
                                        Icon(Icons.Default.PictureInPictureAlt, contentDescription = null)
                                    }
                                )
                            }
                            item {
                                AssistChip(
                                    onClick = { onDownload(info.rawStreamInfo) },
                                    label = { Text("Descargar") },
                                    leadingIcon = {
                                        Icon(Icons.Default.Download, contentDescription = null)
                                    }
                                )
                            }
                            item {
                                AssistChip(
                                    onClick = { onShare(info.title, info.url) },
                                    label = { Text("Compartir") },
                                    leadingIcon = {
                                        Icon(Icons.Default.Share, contentDescription = null)
                                    }
                                )
                            }
                            item {
                                AssistChip(
                                    onClick = {
                                        showCommentsSheet = true
                                        if (comments.isEmpty()) {
                                            scope.launch {
                                                isLoadingComments = true
                                                comments = NewPipeRepository.loadComments(info.url)
                                                    .getOrDefault(emptyList())
                                                isLoadingComments = false
                                            }
                                        }
                                    },
                                    label = { Text("Comentarios") },
                                    leadingIcon = {
                                        Icon(Icons.Default.Comment, contentDescription = null)
                                    }
                                )
                            }
                        }
                    }

                    // Descripción desplegable
                    if (info.description.isNotBlank()) {
                        item {
                            Surface(
                                tonalElevation = 2.dp,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                                    .clickable { showDescription = !showDescription }
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text(
                                        text = if (showDescription) "Descripción (toca para ocultar)" else "Descripción (toca para leer más)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = info.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = if (showDescription) Int.MAX_VALUE else 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // Videos relacionados
                    if (info.relatedVideos.isNotEmpty()) {
                        item {
                            Text(
                                text = "A continuación",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                            )
                        }
                        items(info.relatedVideos) { related ->
                            CompactVideoCard(
                                video = related,
                                onClick = { if (related.url.isNotBlank()) onOpenVideo(related.url) }
                            )
                        }
                    }
                }
            }
        }
    }

    // Hoja inferior de comentarios Material 3
    if (showCommentsSheet) {
        ModalBottomSheet(onDismissRequest = { showCommentsSheet = false }) {
            Text(
                text = "Comentarios",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
            HorizontalDivider()
            if (isLoadingComments) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else if (comments.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No hay comentarios disponibles",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.height(420.dp)
                ) {
                    items(comments) { comment ->
                        Row(verticalAlignment = Alignment.Top) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.secondaryContainer)
                            ) {
                                if (comment.avatarUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = comment.avatarUrl,
                                        contentDescription = comment.author,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = comment.author.firstOrNull()?.uppercase() ?: "U",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${comment.author} • ${comment.dateText}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = comment.text,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                if (comment.likesText.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Default.ThumbUp,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = comment.likesText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
