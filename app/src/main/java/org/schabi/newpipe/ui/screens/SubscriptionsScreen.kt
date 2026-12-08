package org.schabi.newpipe.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import org.schabi.newpipe.ui.components.VideoCard
import org.schabi.newpipe.ui.data.NewPipeRepository
import org.schabi.newpipe.ui.data.SubscriptionItem
import org.schabi.newpipe.ui.data.VideoItem

class PersistentSubscriptionsState {
    var subscriptions by mutableStateOf<List<SubscriptionItem>>(emptyList())
    var feedVideos by mutableStateOf<List<VideoItem>>(emptyList())
    var pageIndex by mutableIntStateOf(0)
    var isLoading by mutableStateOf(false)
    var isRefreshing by mutableStateOf(false)
    var isLoadingMore by mutableStateOf(false)
    var hasLoadedOnce by mutableStateOf(false)
    val listState = LazyListState()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionsScreen(
    subsState: PersistentSubscriptionsState,
    onOpenVideo: (String) -> Unit,
    onLongPressVideo: (VideoItem) -> Unit,
    onOpenChannel: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun refresh(fromPull: Boolean = false) {
        if (subsState.isLoading || subsState.isRefreshing) return
        scope.launch {
            try {
                if (fromPull) subsState.isRefreshing = true else subsState.isLoading = true
                NewPipeRepository.loadSubscriptionsFeedPage(
                    context = context,
                    pageIndex = 0,
                    existingUrls = emptySet()
                ).onSuccess { (subs, videos) ->
                    subsState.subscriptions = subs
                    subsState.feedVideos = videos
                    subsState.pageIndex = 1
                    subsState.hasLoadedOnce = true
                }
            } finally {
                subsState.isLoading = false
                subsState.isRefreshing = false
            }
        }
    }

    fun loadMore() {
        if (subsState.isLoadingMore || subsState.isLoading || subsState.subscriptions.isEmpty()) return
        scope.launch {
            try {
                subsState.isLoadingMore = true
                val existing = subsState.feedVideos.map { it.url }.toSet()
                NewPipeRepository.loadSubscriptionsFeedPage(
                    context = context,
                    pageIndex = subsState.pageIndex,
                    existingUrls = existing
                ).onSuccess { (_, moreVideos) ->
                    if (moreVideos.isNotEmpty()) {
                        subsState.feedVideos = (subsState.feedVideos + moreVideos).distinctBy { it.url }
                        subsState.pageIndex += 1
                    }
                }
            } finally {
                subsState.isLoadingMore = false
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!subsState.hasLoadedOnce) {
            refresh()
        }
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val total = subsState.listState.layoutInfo.totalItemsCount
            val lastVisible = subsState.listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 5
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            loadMore()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Suscripciones") }
        )

        PullToRefreshBox(
            isRefreshing = subsState.isRefreshing,
            onRefresh = { refresh(fromPull = true) },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when {
                subsState.isLoading && !subsState.hasLoadedOnce -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    }
                }
                subsState.subscriptions.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.Subscriptions,
                            contentDescription = null,
                            modifier = Modifier.size(56.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Aún no tienes suscripciones",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Abre cualquier canal o video y pulsa Suscribirse para seguirlo aquí.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        state = subsState.listState,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(subsState.subscriptions) { sub ->
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .width(72.dp)
                                            .clickable(enabled = sub.url.isNotBlank()) {
                                                onOpenChannel(sub.url)
                                            }
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(56.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primaryContainer)
                                        ) {
                                            if (sub.avatarUrl.isNotBlank()) {
                                                AsyncImage(
                                                    model = sub.avatarUrl,
                                                    contentDescription = sub.name,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            } else {
                                                Text(
                                                    text = sub.name.firstOrNull()?.uppercase() ?: "C",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = sub.name,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        if (subsState.feedVideos.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(32.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Toca un canal de arriba para ver sus últimos videos",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            items(
                                items = subsState.feedVideos,
                                key = { it.url },
                                contentType = { "video_card" }
                            ) { video ->
                                VideoCard(
                                    video = video,
                                    onClick = { if (video.url.isNotBlank()) onOpenVideo(video.url) },
                                    onLongClick = { onLongPressVideo(video) },
                                    onChannelClick = { url -> if (url.isNotBlank()) onOpenChannel(url) }
                                )
                            }

                            if (subsState.isLoadingMore) {
                                item {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 16.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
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
