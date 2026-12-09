package org.schabi.newpipe.ui.screens

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.schabi.newpipe.ui.components.CompactVideoCard
import org.schabi.newpipe.ui.components.SafeOutlinedTextField
import org.schabi.newpipe.ui.data.AppPreferences
import org.schabi.newpipe.ui.data.NewPipeRepository
import org.schabi.newpipe.ui.data.PlaylistItem
import org.schabi.newpipe.ui.data.VideoItem
import org.schabi.newpipe.ui.data.YouTubeAccountService

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpenVideo: (String) -> Unit,
    onLongPressVideo: (VideoItem) -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val isGoogleLoggedIn = AppPreferences.isYouTubeAccountLoggedIn(context)
    var accountName by remember {
        mutableStateOf(
            if (isGoogleLoggedIn) {
                AppPreferences.getYouTubeAccountDisplayName(context).ifBlank { "Cuenta de Google" }
            } else {
                "Cuenta local"
            }
        )
    }
    var accountHandle by remember {
        mutableStateOf(
            if (isGoogleLoggedIn) {
                AppPreferences.getYouTubeAccountHandle(context)
            } else {
                "Datos privados en este dispositivo"
            }
        )
    }
    var accountAvatarUrl by remember {
        mutableStateOf(
            if (isGoogleLoggedIn) AppPreferences.getYouTubeAccountAvatarUrl(context) else ""
        )
    }

    var history by remember { mutableStateOf<List<VideoItem>>(emptyList()) }
    var playlists by remember { mutableStateOf<List<PlaylistItem>>(emptyList()) }
    var selectedPlaylist by remember { mutableStateOf<PlaylistItem?>(null) }
    var playlistVideos by remember { mutableStateOf<List<VideoItem>>(emptyList()) }
    var isLoadingPlaylistVideos by remember { mutableStateOf(false) }

    var showAllHistory by remember { mutableStateOf(false) }
    var showAllPlaylists by remember { mutableStateOf(false) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var newPlaylistTitle by remember { mutableStateOf("") }

    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }

    fun loadData(fromPull: Boolean = false) {
        scope.launch {
            if (fromPull) isRefreshing = true else isLoading = true
            try {
                coroutineScope {
                    val profileJob = async {
                        if (AppPreferences.isYouTubeAccountLoggedIn(context)) {
                            YouTubeAccountService.fetchAccountProfile(context)
                        } else null
                    }
                    val historyJob = async {
                        NewPipeRepository.getHistory(context).getOrDefault(emptyList())
                    }
                    val playlistsJob = async {
                        NewPipeRepository.getPlaylists(context).getOrDefault(emptyList())
                    }

                    profileJob.await()?.let { prof ->
                        if (prof.displayName.isNotBlank()) accountName = prof.displayName
                        if (prof.handle.isNotBlank()) accountHandle = prof.handle
                        if (prof.avatarUrl.isNotBlank()) accountAvatarUrl = prof.avatarUrl
                    }
                    history = historyJob.await()
                    playlists = playlistsJob.await()
                }
            } finally {
                isLoading = false
                isRefreshing = false
            }
        }
    }

    fun openPlaylist(playlist: PlaylistItem) {
        selectedPlaylist = playlist
        playlistVideos = emptyList()
        isLoadingPlaylistVideos = true
        scope.launch {
            try {
                playlistVideos = NewPipeRepository
                    .getPlaylistVideos(context, playlist.id, playlist.remoteBrowseId)
                    .getOrDefault(emptyList())
            } finally {
                isLoadingPlaylistVideos = false
            }
        }
    }

    LaunchedEffect(Unit) { loadData() }

    // 1. Vista detalle de una lista de reproducción
    val activePlaylist = selectedPlaylist
    if (activePlaylist != null) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopAppBar(
                title = {
                    Column {
                        Text(activePlaylist.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = buildString {
                                append(if (activePlaylist.isRemote) "YouTube" else "Lista local")
                                val count = if (playlistVideos.isNotEmpty()) playlistVideos.size.toLong() else activePlaylist.streamCount
                                if (count > 0L) append(" • $count vídeos")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { selectedPlaylist = null }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                }
            )

            when {
                isLoadingPlaylistVideos -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                playlistVideos.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Esta lista está vacía",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                else -> {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        playlistVideos.firstOrNull()?.url?.takeIf { it.isNotBlank() }?.let(onOpenVideo)
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = CircleShape
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Reproducir todo")
                                }
                            }
                        }
                        items(playlistVideos, key = { it.url }) { video ->
                            CompactVideoCard(
                                video = video,
                                onClick = { if (video.url.isNotBlank()) onOpenVideo(video.url) },
                                onLongClick = { onLongPressVideo(video) }
                            )
                        }
                    }
                }
            }
        }
        return
    }

    // 2. Vista "Ver todo" del historial
    if (showAllHistory) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopAppBar(
                title = { Text("Historial") },
                navigationIcon = {
                    IconButton(onClick = { showAllHistory = false }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                }
            )
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(history, key = { it.url }) { video ->
                    CompactVideoCard(
                        video = video,
                        onClick = { if (video.url.isNotBlank()) onOpenVideo(video.url) },
                        onLongClick = { onLongPressVideo(video) }
                    )
                }
            }
        }
        return
    }

    // 3. Vista "Ver todo" de listas de reproducción
    if (showAllPlaylists) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopAppBar(
                title = { Text("Listas de reproducción") },
                navigationIcon = {
                    IconButton(onClick = { showAllPlaylists = false }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                actions = {
                    if (isGoogleLoggedIn) {
                        IconButton(onClick = { showCreatePlaylistDialog = true }) {
                            Icon(Icons.Default.Add, contentDescription = "Nueva lista")
                        }
                    }
                }
            )
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(playlists, key = { "${it.id}_${it.remoteBrowseId}" }) { playlist ->
                    YouTubePlaylistRowCard(
                        playlist = playlist,
                        onClick = {
                            showAllPlaylists = false
                            openPlaylist(playlist)
                        }
                    )
                }
            }
        }
        return
    }

    // 4. Pantalla principal "Tú" estilo YouTube
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Tú") },
            actions = {
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Default.Settings, contentDescription = "Ajustes")
                }
            }
        )

        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { loadData(fromPull = true) },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (isLoading && history.isEmpty() && playlists.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Cabecera de perfil con foto real
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenSettings() }
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(62.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AccountCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(38.dp)
                                )
                                if (accountAvatarUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = accountAvatarUrl,
                                        contentDescription = accountName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(14.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = accountName,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (accountHandle.isNotBlank()) {
                                    Text(
                                        text = accountHandle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // Accesos rápidos Descargas y Ajustes
                    item {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Surface(
                                tonalElevation = 2.dp,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onOpenDownloads() }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(14.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Download,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text("Descargas", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = "Sin conexión",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            Surface(
                                tonalElevation = 2.dp,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onOpenSettings() }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(14.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Settings,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text("Ajustes", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = "Cuenta y feed",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // SECCIÓN HISTORIAL (carrusel horizontal estilo YouTube)
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Historial",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (history.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = { showAllHistory = true },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                    shape = CircleShape
                                ) {
                                    Text("Ver todo", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }

                    if (history.isEmpty()) {
                        item {
                            Text(
                                text = "Todavía no has visto ningún vídeo",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                        }
                    } else {
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(history.take(16), key = { it.url }) { video ->
                                    HistoryCarouselCard(
                                        video = video,
                                        onClick = { if (video.url.isNotBlank()) onOpenVideo(video.url) },
                                        onLongClick = { onLongPressVideo(video) }
                                    )
                                }
                            }
                        }
                    }

                    // SECCIÓN LISTAS DE REPRODUCCIÓN (estilo YouTube con portadas apiladas)
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 12.dp, top = 22.dp, bottom = 10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Listas de reproducción",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isGoogleLoggedIn) {
                                    IconButton(onClick = { showCreatePlaylistDialog = true }) {
                                        Icon(Icons.Default.Add, contentDescription = "Crear lista")
                                    }
                                }
                                if (playlists.isNotEmpty()) {
                                    OutlinedButton(
                                        onClick = { showAllPlaylists = true },
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                        shape = CircleShape
                                    ) {
                                        Text("Ver todo", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }

                    if (playlists.isEmpty()) {
                        item {
                            Text(
                                text = "Aún no tienes listas guardadas. Pulsa «Guardar» en cualquier vídeo para crear una.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                        }
                    } else {
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(playlists, key = { "${it.id}_${it.remoteBrowseId}" }) { playlist ->
                                    YouTubePlaylistCarouselCard(
                                        playlist = playlist,
                                        onClick = { openPlaylist(playlist) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreatePlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            title = { Text("Nueva lista en YouTube") },
            text = {
                SafeOutlinedTextField(
                    value = newPlaylistTitle,
                    onValueChange = { newPlaylistTitle = it },
                    placeholder = "Nombre de la lista...",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                FilledTonalButton(
                    enabled = newPlaylistTitle.isNotBlank(),
                    onClick = {
                        val title = newPlaylistTitle.trim()
                        newPlaylistTitle = ""
                        showCreatePlaylistDialog = false
                        scope.launch {
                            val ok = YouTubeAccountService.createAccountPlaylist(context, title, null)
                            Toast.makeText(
                                context,
                                if (ok) "Lista \"$title\" creada" else "No se pudo crear la lista",
                                Toast.LENGTH_SHORT
                            ).show()
                            if (ok) loadData(fromPull = true)
                        }
                    }
                ) {
                    Text("Crear")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryCarouselCard(
    video: VideoItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(164.dp)
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = video.thumbnailUrl,
                contentDescription = video.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (video.duration.isNotBlank()) {
                Surface(
                    color = Color.Black.copy(alpha = 0.80f),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                ) {
                    Text(
                        text = video.duration,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = video.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = video.channel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun YouTubePlaylistCarouselCard(
    playlist: PlaylistItem,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(168.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
    ) {
        PlaylistStackedThumbnail(
            playlist = playlist,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = playlist.name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = if (playlist.isRemote) "Privada • YouTube" else "Lista local",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun YouTubePlaylistRowCard(
    playlist: PlaylistItem,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
    ) {
        PlaylistStackedThumbnail(
            playlist = playlist,
            modifier = Modifier.width(156.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = buildString {
                    append(if (playlist.isRemote) "Cuenta de Google" else "Lista local")
                    if (playlist.streamCount > 0L) append(" • ${playlist.streamCount} vídeos")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PlaylistStackedThumbnail(
    playlist: PlaylistItem,
    modifier: Modifier = Modifier
) {
    val isLikes = playlist.remoteBrowseId == "VLLL"
    val isWatchLater = playlist.remoteBrowseId == "VLWL"

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        // Efecto superior de tarjeta apilada estilo YouTube
        Box(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .height(4.dp)
                .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f))
        )
        Spacer(modifier = Modifier.height(1.dp))

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    when {
                        isLikes -> Brush.linearGradient(listOf(Color(0xFF1A237E), Color(0xFF3949AB)))
                        isWatchLater -> Brush.linearGradient(listOf(Color(0xFF263238), Color(0xFF455A64)))
                        else -> Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.surfaceVariant,
                                MaterialTheme.colorScheme.secondaryContainer
                            )
                        )
                    }
                )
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
                    imageVector = when {
                        isLikes -> Icons.Default.ThumbUp
                        isWatchLater -> Icons.Default.WatchLater
                        else -> Icons.AutoMirrored.Filled.PlaylistPlay
                    },
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(34.dp)
                )
            }

            // Insignia inferior derecha con el contador o icono de lista
            Surface(
                color = Color.Black.copy(alpha = 0.78f),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                    if (playlist.streamCount > 0L) {
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = playlist.streamCount.toString(),
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
    }
}
