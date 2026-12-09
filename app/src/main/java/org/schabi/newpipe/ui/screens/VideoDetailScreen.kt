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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.ui.components.CompactVideoCard
import org.schabi.newpipe.ui.components.DownloadBottomSheet
import org.schabi.newpipe.ui.components.EmbeddedPlayer
import org.schabi.newpipe.ui.data.AudioTrackOption
import org.schabi.newpipe.ui.data.CommentItem
import org.schabi.newpipe.ui.data.NewPipeRepository
import org.schabi.newpipe.ui.data.VideoDetails
import org.schabi.newpipe.ui.data.VideoItem
import org.schabi.newpipe.ui.data.VideoQualityOption

@Composable
fun VideoDetailScreen(
    exoPlayer: ExoPlayer,
    videoUrl: String,
    details: VideoDetails?,
    selectedQuality: VideoQualityOption?,
    isLoading: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    onSelectQuality: (VideoQualityOption) -> Unit,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onMinimize: () -> Unit,
    onOpenVideo: (String) -> Unit,
    onLongPressVideo: (VideoItem) -> Unit,
    onOpenChannel: (String) -> Unit,
    onPlayBackground: (StreamInfo) -> Unit,
    onPlayPopup: (StreamInfo) -> Unit,
    onShare: (String, String) -> Unit,
    selectedAudioTrack: AudioTrackOption? = null,
    onSelectAudioTrack: (AudioTrackOption) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isSubscribed by remember(videoUrl, details?.channelUrl) { mutableStateOf(false) }
    var showDownloadSheet by remember(videoUrl) { mutableStateOf(false) }
    var showAudioTrackMenu by remember(videoUrl) { mutableStateOf(false) }

    var comments by remember(videoUrl) { mutableStateOf<List<CommentItem>>(emptyList()) }
    var nextCommentsPage by remember(videoUrl) { mutableStateOf<Page?>(null) }
    var isLoadingComments by remember(videoUrl) { mutableStateOf(false) }
    var isLoadingMoreComments by remember(videoUrl) { mutableStateOf(false) }
    var commentsError by remember(videoUrl) { mutableStateOf<String?>(null) }
    var commentsLoadedOnce by remember(videoUrl) { mutableStateOf(false) }

    val pagerState = rememberPagerState(pageCount = { 3 })
    val commentsListState = rememberLazyListState()
    val pagerTabs = listOf("Relacionados", "Comentarios", "Descripción")

    LaunchedEffect(details?.channelUrl) {
        val chUrl = details?.channelUrl
        if (!chUrl.isNullOrBlank()) {
            isSubscribed = NewPipeRepository.isSubscribed(context, chUrl)
        }
    }

    fun fetchInitialComments() {
        val targetUrl = details?.url ?: videoUrl
        scope.launch {
            isLoadingComments = true
            commentsError = null
            NewPipeRepository.loadComments(targetUrl)
                .onSuccess { pageResult ->
                    comments = pageResult.comments
                    nextCommentsPage = pageResult.nextPage
                    commentsLoadedOnce = true
                }
                .onFailure {
                    commentsError = "No se pudieron cargar los comentarios o están desactivados en este video."
                }
            isLoadingComments = false
        }
    }

    fun fetchNextCommentsPage() {
        val page = nextCommentsPage ?: return
        if (isLoadingMoreComments || isLoadingComments) return
        val targetUrl = details?.url ?: videoUrl
        scope.launch {
            isLoadingMoreComments = true
            NewPipeRepository.loadMoreComments(targetUrl, page)
                .onSuccess { pageResult ->
                    comments = (comments + pageResult.comments).distinctBy { it.id }
                    nextCommentsPage = pageResult.nextPage
                }
            isLoadingMoreComments = false
        }
    }

    LaunchedEffect(pagerState.currentPage, details?.url) {
        if (pagerState.currentPage == 1 && !commentsLoadedOnce && !isLoadingComments) {
            fetchInitialComments()
        }
    }

    val shouldLoadMoreComments by remember {
        derivedStateOf {
            val total = commentsListState.layoutInfo.totalItemsCount
            val lastVisible = commentsListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 4
        }
    }

    LaunchedEffect(shouldLoadMoreComments, nextCommentsPage) {
        if (shouldLoadMoreComments && nextCommentsPage != null) {
            fetchNextCommentsPage()
        }
    }

    if (isFullscreen) {
        EmbeddedPlayer(
            exoPlayer = exoPlayer,
            qualities = details?.qualities.orEmpty(),
            selectedQuality = selectedQuality,
            onSelectQuality = onSelectQuality,
            isFullscreen = true,
            onToggleFullscreen = onToggleFullscreen,
            onMinimize = onMinimize,
            audioTracks = details?.audioTracks.orEmpty(),
            selectedAudioTrack = selectedAudioTrack,
            onSelectAudioTrack = onSelectAudioTrack,
            modifier = Modifier.fillMaxSize()
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        if (details != null && selectedQuality != null) {
            EmbeddedPlayer(
                exoPlayer = exoPlayer,
                qualities = details.qualities,
                selectedQuality = selectedQuality,
                onSelectQuality = onSelectQuality,
                isFullscreen = false,
                onToggleFullscreen = onToggleFullscreen,
                onMinimize = onMinimize,
                audioTracks = details.audioTracks,
                selectedAudioTrack = selectedAudioTrack,
                onSelectAudioTrack = onSelectAudioTrack,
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
                    onClick = onMinimize,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Icon(
                        Icons.Default.KeyboardArrowDown,
                        contentDescription = "Minimizar",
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
                        text = errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(onClick = onRetry) {
                        Text("Reintentar")
                    }
                }
            }
            details != null -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                ) {
                    Text(
                        text = details.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = details.channelUrl.isNotBlank()) {
                                onMinimize()
                                onOpenChannel(details.channelUrl)
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer)
                        ) {
                            if (details.channelAvatarUrl.isNotBlank()) {
                                AsyncImage(
                                    model = details.channelAvatarUrl,
                                    contentDescription = details.channelName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    text = details.channelName.firstOrNull()?.uppercase() ?: "C",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = details.channelName,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (details.viewsText.isNotBlank()) {
                                Text(
                                    text = details.viewsText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (isSubscribed) {
                            FilledTonalButton(onClick = {
                                scope.launch {
                                    NewPipeRepository.toggleSubscription(
                                        context,
                                        details.channelName,
                                        details.channelUrl,
                                        details.channelAvatarUrl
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
                                        details.channelName,
                                        details.channelUrl,
                                        details.channelAvatarUrl
                                    ).onSuccess { isSubscribed = it }
                                }
                            }) {
                                Text("Suscribirse")
                            }
                        }
                    }

                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (details.audioTracks.size > 1) {
                            item {
                                Box {
                                    AssistChip(
                                        onClick = { showAudioTrackMenu = true },
                                        label = {
                                            Text(
                                                text = selectedAudioTrack?.label ?: "Idioma de audio",
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(Icons.Default.Translate, contentDescription = null)
                                        }
                                    )
                                    DropdownMenu(
                                        expanded = showAudioTrackMenu,
                                        onDismissRequest = { showAudioTrackMenu = false }
                                    ) {
                                        details.audioTracks.forEach { track ->
                                            DropdownMenuItem(
                                                text = {
                                                    val prefix = if (track.id == selectedAudioTrack?.id) "✓ " else ""
                                                    Text("$prefix${track.label}")
                                                },
                                                onClick = {
                                                    showAudioTrackMenu = false
                                                    onSelectAudioTrack(track)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            AssistChip(
                                onClick = { onPlayBackground(details.rawStreamInfo) },
                                label = { Text("2.º plano") },
                                leadingIcon = {
                                    Icon(Icons.Default.Headphones, contentDescription = null)
                                }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = { onPlayPopup(details.rawStreamInfo) },
                                label = { Text("Ventana") },
                                leadingIcon = {
                                    Icon(Icons.Default.PictureInPictureAlt, contentDescription = null)
                                }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = { showDownloadSheet = true },
                                label = { Text("Descargar") },
                                leadingIcon = {
                                    Icon(Icons.Default.Download, contentDescription = null)
                                }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = { onShare(details.title, details.url) },
                                label = { Text("Compartir") },
                                leadingIcon = {
                                    Icon(Icons.Default.Share, contentDescription = null)
                                }
                            )
                        }
                    }

                    TabRow(selectedTabIndex = pagerState.currentPage) {
                        pagerTabs.forEachIndexed { index, title ->
                            Tab(
                                selected = pagerState.currentPage == index,
                                onClick = {
                                    scope.launch { pagerState.animateScrollToPage(index) }
                                },
                                text = { Text(title) }
                            )
                        }
                    }
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) { page ->
                    when (page) {
                        0 -> {
                            if (details.relatedVideos.isEmpty()) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "No hay videos relacionados",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                LazyColumn(modifier = Modifier.fillMaxSize()) {
                                    items(details.relatedVideos) { related ->
                                        CompactVideoCard(
                                            video = related,
                                            onClick = {
                                                if (related.url.isNotBlank()) onOpenVideo(related.url)
                                            },
                                            onLongClick = { onLongPressVideo(related) }
                                        )
                                    }
                                }
                            }
                        }

                        1 -> {
                            when {
                                isLoadingComments -> {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator()
                                    }
                                }
                                commentsError != null -> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(24.dp),
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = commentsError ?: "",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center
                                        )
                                        Spacer(modifier = Modifier.height(12.dp))
                                        FilledTonalButton(onClick = { fetchInitialComments() }) {
                                            Text("Reintentar")
                                        }
                                    }
                                }
                                comments.isEmpty() -> {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "No hay comentarios en este video",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                else -> {
                                    LazyColumn(
                                        state = commentsListState,
                                        contentPadding = PaddingValues(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(14.dp),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        items(comments, key = { it.id }) { comment ->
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

                                        if (isLoadingMoreComments) {
                                            item {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = 12.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    CircularProgressIndicator(modifier = Modifier.size(26.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(16.dp)
                            ) {
                                Surface(
                                    tonalElevation = 2.dp,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        val stats = listOfNotNull(
                                            details.viewsText.takeIf { it.isNotBlank() },
                                            details.uploadDate.takeIf { it.isNotBlank() },
                                            details.likesText.takeIf { it.isNotBlank() }?.let { "$it me gusta" }
                                        ).joinToString(" • ")

                                        if (stats.isNotBlank()) {
                                            Text(
                                                text = stats,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Spacer(modifier = Modifier.height(8.dp))
                                        }

                                        Text(
                                            text = details.description.ifBlank { "Sin descripción disponible." },
                                            style = MaterialTheme.typography.bodyMedium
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

    if (showDownloadSheet && details != null) {
        DownloadBottomSheet(
            videoTitle = details.title,
            options = details.downloadOptions,
            onDismiss = { showDownloadSheet = false }
        )
    }
}
