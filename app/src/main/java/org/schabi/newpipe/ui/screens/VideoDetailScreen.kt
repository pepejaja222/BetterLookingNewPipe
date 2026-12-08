package org.schabi.newpipe.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.ui.components.CompactVideoCard
import org.schabi.newpipe.ui.components.DownloadBottomSheet
import org.schabi.newpipe.ui.components.EmbeddedPlayer
import org.schabi.newpipe.ui.data.CommentItem
import org.schabi.newpipe.ui.data.NewPipeRepository
import org.schabi.newpipe.ui.data.VideoDetails
import org.schabi.newpipe.ui.data.VideoQualityOption
import kotlin.math.abs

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
    onOpenChannel: (String) -> Unit,
    onPlayBackground: (StreamInfo) -> Unit,
    onPlayPopup: (StreamInfo) -> Unit,
    onShare: (String, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val minimizeThresholdPx = with(density) { 130.dp.toPx() }
    val dragOffsetY = remember { Animatable(0f) }

    var isSubscribed by remember(videoUrl, details?.channelUrl) { mutableStateOf(false) }
    var showDownloadSheet by remember(videoUrl) { mutableStateOf(false) }

    var comments by remember(videoUrl) { mutableStateOf<List<CommentItem>>(emptyList()) }
    var isLoadingComments by remember(videoUrl) { mutableStateOf(false) }
    var commentsError by remember(videoUrl) { mutableStateOf<String?>(null) }
    var commentsLoadedOnce by remember(videoUrl) { mutableStateOf(false) }

    val pagerState = rememberPagerState(pageCount = { 3 })
    val pagerTabs = listOf("Relacionados", "Comentarios", "Descripción")

    LaunchedEffect(videoUrl) {
        dragOffsetY.snapTo(0f)
    }

    LaunchedEffect(details?.channelUrl) {
        val chUrl = details?.channelUrl
        if (!chUrl.isNullOrBlank()) {
            isSubscribed = NewPipeRepository.isSubscribed(context, chUrl)
        }
    }

    fun fetchComments() {
        val targetUrl = details?.url ?: videoUrl
        scope.launch {
            isLoadingComments = true
            commentsError = null
            NewPipeRepository.loadComments(targetUrl)
                .onSuccess {
                    comments = it
                    commentsLoadedOnce = true
                }
                .onFailure {
                    commentsError = "No se pudieron cargar los comentarios o están desactivados en este video."
                }
            isLoadingComments = false
        }
    }

    LaunchedEffect(pagerState.currentPage, details?.url) {
        if (pagerState.currentPage == 1 && !commentsLoadedOnce && !isLoadingComments) {
            fetchComments()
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
            modifier = Modifier.fillMaxSize()
        )
        return
    }

    val swipeDownModifier = Modifier.pointerInput(minimizeThresholdPx) {
        val touchSlop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(
                requireUnconsumed = false,
                pass = PointerEventPass.Initial
            )
            var totalDx = 0f
            var totalDy = 0f
            var isVerticalMinimizeDrag = false
            var prevPosition = down.position

            while (true) {
                val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                    ?: event.changes.firstOrNull()
                    ?: break

                if (!change.pressed) {
                    if (isVerticalMinimizeDrag) {
                        change.consume()
                        val currentOffset = dragOffsetY.value
                        scope.launch {
                            if (currentOffset >= minimizeThresholdPx) {
                                dragOffsetY.animateTo(
                                    targetValue = minimizeThresholdPx * 2.2f,
                                    animationSpec = tween(durationMillis = 150)
                                )
                                dragOffsetY.snapTo(0f)
                                onMinimize()
                            } else {
                                dragOffsetY.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMedium
                                    )
                                )
                            }
                        }
                    }
                    break
                }

                val delta = change.position - prevPosition
                prevPosition = change.position
                totalDx += delta.x
                totalDy += delta.y

                if (!isVerticalMinimizeDrag) {
                    if (totalDy > touchSlop && abs(totalDy) > abs(totalDx) * 1.35f) {
                        isVerticalMinimizeDrag = true
                    } else if (abs(totalDx) > touchSlop && abs(totalDx) > abs(totalDy)) {
                        break
                    }
                }

                if (isVerticalMinimizeDrag) {
                    change.consume()
                    val nextOffset = (dragOffsetY.value + delta.y).coerceAtLeast(0f)
                    scope.launch {
                        dragOffsetY.snapTo(nextOffset)
                    }
                }
            }
        }
    }

    val dragProgress = (dragOffsetY.value / (minimizeThresholdPx * 2f)).coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = dragOffsetY.value
                val scale = 1f - (dragProgress * 0.08f)
                scaleX = scale
                scaleY = scale
                alpha = 1f - (dragProgress * 0.25f)
            }
    ) {
        // Zona superior deslizable hacia abajo para minimizar al minireproductor
        Column(modifier = Modifier.fillMaxWidth().then(swipeDownModifier)) {
            if (details != null && selectedQuality != null) {
                EmbeddedPlayer(
                    exoPlayer = exoPlayer,
                    qualities = details.qualities,
                    selectedQuality = selectedQuality,
                    onSelectQuality = onSelectQuality,
                    isFullscreen = false,
                    onToggleFullscreen = onToggleFullscreen,
                    onMinimize = onMinimize,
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

            if (details != null) {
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
                                            }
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
                                        FilledTonalButton(onClick = { fetchComments() }) {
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
                                        contentPadding = PaddingValues(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(14.dp),
                                        modifier = Modifier.fillMaxSize()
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
