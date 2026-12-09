package org.schabi.newpipe.ui.screens

import android.content.Context
import android.content.SharedPreferences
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
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.schabi.newpipe.ui.components.VideoCard
import org.schabi.newpipe.ui.data.NewPipeRepository
import org.schabi.newpipe.ui.data.SubscriptionItem
import org.schabi.newpipe.ui.data.VideoItem

class PersistentSubscriptionsState {
    var subscriptions by mutableStateOf<List<SubscriptionItem>>(emptyList())
    var videos by mutableStateOf<List<VideoItem>>(emptyList())
    var pageIndex by mutableIntStateOf(0)
    var hasLoadedOnce by mutableStateOf(false)
    var hasMore by mutableStateOf(true)
    var isInitialLoading by mutableStateOf(false)
    var isRefreshing by mutableStateOf(false)
    var isLoadingMore by mutableStateOf(false)
    var loadMoreFailed by mutableStateOf(false)
    var errorMessage by mutableStateOf<String?>(null)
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

    var activeLoadJob by remember { mutableStateOf<Job?>(null) }
    var activeMoreJob by remember { mutableStateOf<Job?>(null) }
    var configVersion by remember { mutableIntStateOf(0) }

    DisposableEffect(context) {
        val prefs = context.getSharedPreferences("${context.packageName}_preferences", Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                "yt_account_logged_in",
                "yt_account_cookies",
                "content_country_key",
                "content_language_key" -> {
                    configVersion += 1
                }
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun loadInitialOrRefresh(fromPull: Boolean = false, force: Boolean = false) {
        if (!force && (subsState.isInitialLoading || subsState.isRefreshing)) return
        activeLoadJob?.cancel()
        activeMoreJob?.cancel()
        subsState.isLoadingMore = false
        subsState.loadMoreFailed = false

        activeLoadJob = scope.launch {
            try {
                if (fromPull) {
                    subsState.isRefreshing = true
                } else {
                    subsState.isInitialLoading = true
                }
                subsState.errorMessage = null

                val result = withTimeoutOrNull(20_000L) {
                    NewPipeRepository.loadSubscriptionsFeedPage(
                        context = context,
                        pageIndex = 0,
                        existingUrls = emptySet()
                    )
                }

                if (result == null) {
                    if (subsState.subscriptions.isEmpty() && subsState.videos.isEmpty()) {
                        subsState.errorMessage = "Tiempo de espera agotado al cargar tus suscripciones"
                    }
                } else {
                    result.onSuccess { (subs, vids) ->
                        val cleanSubs = subs.filter { it.url.isNotBlank() }.distinctBy { it.url }
                        val cleanVids = vids.filter { it.url.isNotBlank() }.distinctBy { it.url }
                        subsState.subscriptions = cleanSubs
                        subsState.videos = cleanVids
                        subsState.pageIndex = 1
                        subsState.hasMore = cleanSubs.size > 5
                        subsState.hasLoadedOnce = true
                        subsState.errorMessage = null
                    }.onFailure { err ->
                        if (subsState.subscriptions.isEmpty() && subsState.videos.isEmpty()) {
                            subsState.errorMessage = err.localizedMessage ?: "No se pudieron cargar tus suscripciones"
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                subsState.isInitialLoading = false
                subsState.isRefreshing = false
            }
        }
    }

    fun loadMore() {
        if (subsState.isInitialLoading ||
            subsState.isRefreshing ||
            subsState.isLoadingMore ||
            !subsState.hasMore
        ) return

        subsState.loadMoreFailed = false
        activeMoreJob = scope.launch {
            try {
                subsState.isLoadingMore = true
                val existing = subsState.videos.map { it.url }.toSet()
                val result = withTimeoutOrNull(18_000L) {
                    NewPipeRepository.loadSubscriptionsFeedPage(
                        context = context,
                        pageIndex = subsState.pageIndex,
                        existingUrls = existing
                    )
                }

                if (result == null) {
                    subsState.loadMoreFailed = true
                } else {
                    result.onSuccess { (subs, moreVideos) ->
                        val cleanSubs = subs.filter { it.url.isNotBlank() }.distinctBy { it.url }
                        if (cleanSubs.isNotEmpty()) {
                            subsState.subscriptions = cleanSubs
                        }
                        val nextPageIndex = subsState.pageIndex + 1
                        val fresh = moreVideos.filter { it.url.isNotBlank() && it.url !in existing }.distinctBy { it.url }
                        if (fresh.isNotEmpty()) {
                            subsState.videos = (subsState.videos + fresh).distinctBy { it.url }
                        }
                        subsState.pageIndex = nextPageIndex
                        // Detener paginación en cuanto se recorren todos los canales suscritos
                        if (nextPageIndex * 5 >= cleanSubs.size) {
                            subsState.hasMore = false
                        }
                    }.onFailure {
                        subsState.loadMoreFailed = true
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                subsState.isLoadingMore = false
            }
        }
    }

    LaunchedEffect(configVersion) {
        if (configVersion > 0) {
            subsState.hasLoadedOnce = false
            subsState.subscriptions = emptyList()
            subsState.videos = emptyList()
            subsState.pageIndex = 0
            subsState.hasMore = true
            loadInitialOrRefresh(force = true)
        }
    }

    LaunchedEffect(subsState.hasLoadedOnce) {
        if (!subsState.hasLoadedOnce && !subsState.isInitialLoading) {
            loadInitialOrRefresh()
        }
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val total = subsState.listState.layoutInfo.totalItemsCount
            val lastVisible = subsState.listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total >= 4 &&
                lastVisible >= total - 3 &&
                subsState.hasMore &&
                !subsState.loadMoreFailed
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            loadMore()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text("Suscripciones", style = MaterialTheme.typography.titleLarge)
            }
        )

        PullToRefreshBox(
            isRefreshing = subsState.isRefreshing,
            onRefresh = { loadInitialOrRefresh(fromPull = true, force = true) },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when {
                subsState.isInitialLoading && subsState.subscriptions.isEmpty() && subsState.videos.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    }
                }

                subsState.errorMessage != null && subsState.subscriptions.isEmpty() && subsState.videos.isEmpty() -> {
                    Column(
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = subsState.errorMessage ?: "Error al cargar suscripciones",
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(onClick = { loadInitialOrRefresh(force = true) }) {
                            Text("Reintentar")
                        }
                    }
                }

                subsState.hasLoadedOnce && subsState.subscriptions.isEmpty() -> {
                    Column(
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Subscriptions,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(52.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Aún no tienes suscripciones",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Suscríbete a canales o inicia sesión con tu cuenta de Google en Ajustes para sincronizarlos aquí.",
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
                        if (subsState.subscriptions.isNotEmpty()) {
                            item(key = "subs_channels_strip") {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(
                                        items = subsState.subscriptions,
                                        key = { it.url }
                                    ) { sub ->
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier
                                                .width(68.dp)
                                                .clickable { onOpenChannel(sub.url) }
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(54.dp)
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
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(5.dp))
                                            Text(
                                                text = sub.name,
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }
                                HorizontalDivider()
                            }
                        }

                        if (subsState.videos.isEmpty() && !subsState.isInitialLoading) {
                            item(key = "subs_empty_feed") {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(32.dp)
                                ) {
                                    Text(
                                        text = "No se pudieron obtener vídeos recientes de tus canales",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Button(onClick = { loadInitialOrRefresh(force = true) }) {
                                        Text("Recargar")
                                    }
                                }
                            }
                        } else {
                            items(
                                items = subsState.videos,
                                key = { it.url },
                                contentType = { "sub_video_card" }
                            ) { video ->
                                VideoCard(
                                    video = video,
                                    onClick = { if (video.url.isNotBlank()) onOpenVideo(video.url) },
                                    onLongClick = { onLongPressVideo(video) },
                                    onChannelClick = { url -> if (url.isNotBlank()) onOpenChannel(url) }
                                )
                            }
                        }

                        if (subsState.isLoadingMore) {
                            item(key = "subs_loading_more") {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 16.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                }
                            }
                        } else if (subsState.loadMoreFailed) {
                            item(key = "subs_load_more_error") {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp)
                                ) {
                                    TextButton(onClick = { loadMore() }) {
                                        Text("Error al cargar más · Reintentar")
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
