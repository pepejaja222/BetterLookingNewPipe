package org.schabi.newpipe.ui.screens

import android.content.Context
import android.content.SharedPreferences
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.schabi.newpipe.ui.components.VideoCard
import org.schabi.newpipe.ui.data.AppPreferences
import org.schabi.newpipe.ui.data.NewPipeRepository
import org.schabi.newpipe.ui.data.VideoItem

class PersistentFeedState {
    var videos by mutableStateOf<List<VideoItem>>(emptyList())
    var cachedHomeVideos by mutableStateOf<List<VideoItem>>(emptyList())
    var pageIndex by mutableIntStateOf(0)
    var hasMore by mutableStateOf(true)
    var isInitialLoading by mutableStateOf(false)
    var isRefreshing by mutableStateOf(false)
    var isLoadingMore by mutableStateOf(false)
    var loadMoreFailed by mutableStateOf(false)
    var errorMessage by mutableStateOf<String?>(null)
    var isSearching by mutableStateOf(false)
    var searchQuery by mutableStateOf("")
    var lastLoadedAtMs by mutableStateOf(0L)
    val gridState = LazyGridState()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    feedState: PersistentFeedState,
    onOpenVideo: (String) -> Unit,
    onLongPressVideo: (VideoItem) -> Unit,
    onOpenChannel: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val refreshInterval = remember { AppPreferences.getFeedRefreshInterval(context) }

    var feedColumns by remember { mutableIntStateOf(AppPreferences.getFeedGridColumns(context)) }
    var feedConfigVersion by remember { mutableIntStateOf(0) }
    var activeLoadJob by remember { mutableStateOf<Job?>(null) }
    var activeMoreJob by remember { mutableStateOf<Job?>(null) }

    DisposableEffect(context) {
        val prefs = context.getSharedPreferences("${context.packageName}_preferences", Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                "feed_grid_columns_key" -> {
                    feedColumns = AppPreferences.getFeedGridColumns(context)
                }
                "content_country_key",
                "content_language_key",
                "yt_account_logged_in",
                "yt_account_cookies",
                "enable_personalized_feed_key" -> {
                    feedConfigVersion += 1
                }
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    var showSuggestions by remember { mutableStateOf(false) }
    var searchSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }

    fun loadInitialOrRefresh(fromPull: Boolean = false, silent: Boolean = false, force: Boolean = false) {
        if (!force && (feedState.isInitialLoading || feedState.isRefreshing)) return
        activeLoadJob?.cancel()
        activeMoreJob?.cancel()
        feedState.isLoadingMore = false
        feedState.loadMoreFailed = false

        val job = scope.launch {
            try {
                if (fromPull) {
                    feedState.isRefreshing = true
                } else if (!silent) {
                    feedState.isInitialLoading = true
                    feedState.errorMessage = null
                }

                val result = withTimeoutOrNull(18_000L) {
                    NewPipeRepository.loadPersonalizedFeedPage(
                        context = context,
                        pageIndex = 0,
                        existingUrls = emptySet()
                    )
                }

                if (result == null) {
                    if (!silent && feedState.videos.isEmpty()) {
                        feedState.errorMessage = "Tiempo de espera agotado al conectar con YouTube"
                    }
                } else {
                    result.onSuccess { rawList ->
                        val deduped = rawList.filter { it.url.isNotBlank() }.distinctBy { it.url }
                        if (deduped.isNotEmpty()) {
                            feedState.videos = deduped
                            feedState.cachedHomeVideos = deduped
                            feedState.pageIndex = 1
                            feedState.hasMore = true
                            feedState.lastLoadedAtMs = System.currentTimeMillis()
                            feedState.errorMessage = null
                        } else if (!silent && feedState.videos.isEmpty()) {
                            feedState.errorMessage = "YouTube no devolvió vídeos para esta región"
                        }
                    }.onFailure { err ->
                        if (!silent && feedState.videos.isEmpty()) {
                            feedState.errorMessage = err.localizedMessage ?: "No se pudo conectar con YouTube"
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                feedState.isInitialLoading = false
                feedState.isRefreshing = false
            }
        }
        activeLoadJob = job
    }

    fun loadNextPage() {
        if (feedState.isSearching ||
            feedState.isLoadingMore ||
            feedState.isInitialLoading ||
            feedState.isRefreshing ||
            !feedState.hasMore
        ) return

        feedState.loadMoreFailed = false
        activeMoreJob = scope.launch {
            try {
                feedState.isLoadingMore = true
                val existing = feedState.videos.map { it.url }.toSet()
                val result = withTimeoutOrNull(15_000L) {
                    NewPipeRepository.loadPersonalizedFeedPage(
                        context = context,
                        pageIndex = feedState.pageIndex,
                        existingUrls = existing
                    )
                }

                if (result == null) {
                    feedState.loadMoreFailed = true
                } else {
                    result.onSuccess { more ->
                        val cleanMore = more.filter { it.url.isNotBlank() && it.url !in existing }
                        if (cleanMore.isEmpty()) {
                            feedState.hasMore = false
                        } else {
                            val merged = (feedState.videos + cleanMore).distinctBy { it.url }
                            feedState.videos = merged
                            feedState.cachedHomeVideos = merged
                            feedState.pageIndex += 1
                        }
                    }.onFailure {
                        feedState.loadMoreFailed = true
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                feedState.isLoadingMore = false
            }
        }
    }

    fun runSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        showSuggestions = false
        searchSuggestions = emptyList()
        focusManager.clearFocus()
        activeLoadJob?.cancel()
        activeMoreJob?.cancel()

        activeLoadJob = scope.launch {
            try {
                feedState.isInitialLoading = true
                feedState.isRefreshing = false
                feedState.errorMessage = null
                val result = withTimeoutOrNull(15_000L) {
                    NewPipeRepository.searchVideos(trimmed, context)
                }
                if (result == null) {
                    feedState.errorMessage = "La búsqueda tardó demasiado. Inténtalo de nuevo."
                } else {
                    result.onSuccess { list ->
                        feedState.videos = list.filter { it.url.isNotBlank() }.distinctBy { it.url }
                    }.onFailure {
                        feedState.errorMessage = it.localizedMessage ?: "Error en la búsqueda"
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                feedState.isInitialLoading = false
            }
        }
    }

    // Recargar automáticamente si cambian país, idioma o cuenta en Ajustes
    LaunchedEffect(feedConfigVersion) {
        if (feedConfigVersion > 0 && !feedState.isSearching) {
            feedState.videos = emptyList()
            feedState.cachedHomeVideos = emptyList()
            feedState.pageIndex = 0
            feedState.hasMore = true
            loadInitialOrRefresh(force = true)
        }
    }

    // Sugerencias instantáneas conforme escribes
    LaunchedEffect(feedState.searchQuery, feedState.isSearching, showSuggestions) {
        if (!feedState.isSearching || !showSuggestions) {
            searchSuggestions = emptyList()
            return@LaunchedEffect
        }
        val clean = feedState.searchQuery.trim()
        if (clean.length < 2) {
            searchSuggestions = emptyList()
            return@LaunchedEffect
        }
        delay(180L)
        searchSuggestions = withTimeoutOrNull(4_000L) {
            NewPipeRepository.getSearchSuggestions(clean)
        }.orEmpty()
    }

    LaunchedEffect(Unit) {
        if (feedState.videos.isEmpty() && !feedState.isSearching) {
            loadInitialOrRefresh()
        }
    }

    LaunchedEffect(feedState.isSearching, refreshInterval) {
        if (!feedState.isSearching && refreshInterval.intervalMillis > 0L) {
            while (true) {
                delay(refreshInterval.intervalMillis)
                val elapsed = System.currentTimeMillis() - feedState.lastLoadedAtMs
                if (elapsed >= refreshInterval.intervalMillis && feedState.gridState.firstVisibleItemIndex == 0) {
                    loadInitialOrRefresh(silent = true)
                }
            }
        }
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val total = feedState.gridState.layoutInfo.totalItemsCount
            val lastVisible = feedState.gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total >= 6 && lastVisible >= total - 4 && !feedState.loadMoreFailed
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            loadNextPage()
        }
    }

    LaunchedEffect(feedState.isSearching) {
        if (feedState.isSearching) {
            showSuggestions = true
            runCatching { focusRequester.requestFocus() }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (feedState.isSearching) {
            Surface(
                tonalElevation = 3.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    IconButton(onClick = {
                        focusManager.clearFocus()
                        activeLoadJob?.cancel()
                        showSuggestions = false
                        searchSuggestions = emptyList()
                        feedState.isSearching = false
                        feedState.searchQuery = ""
                        feedState.errorMessage = null
                        if (feedState.cachedHomeVideos.isNotEmpty()) {
                            feedState.videos = feedState.cachedHomeVideos
                        } else {
                            feedState.videos = emptyList()
                            loadInitialOrRefresh(force = true)
                        }
                    }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Salir de búsqueda"
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                if (feedState.searchQuery.isEmpty()) {
                                    Text(
                                        text = "Buscar en YouTube...",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                BasicTextField(
                                    value = feedState.searchQuery,
                                    onValueChange = {
                                        feedState.searchQuery = it
                                        showSuggestions = true
                                    },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(
                                        onSearch = { runSearch(feedState.searchQuery) }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(focusRequester)
                                )
                            }

                            if (feedState.searchQuery.isNotEmpty()) {
                                IconButton(onClick = {
                                    feedState.searchQuery = ""
                                    showSuggestions = true
                                    searchSuggestions = emptyList()
                                }) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Limpiar texto"
                                    )
                                }
                            }
                        }
                    }

                    IconButton(onClick = { runSearch(feedState.searchQuery) }) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Buscar"
                        )
                    }
                }
            }
        } else {
            TopAppBar(
                title = {
                    Text("Para ti", style = MaterialTheme.typography.titleLarge)
                },
                actions = {
                    IconButton(onClick = {
                        if (feedState.videos.isNotEmpty()) {
                            feedState.cachedHomeVideos = feedState.videos
                        }
                        feedState.isSearching = true
                    }) {
                        Icon(Icons.Default.Search, contentDescription = "Buscar")
                    }
                }
            )
        }

        if (feedState.isSearching && showSuggestions && searchSuggestions.isNotEmpty()) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                items(searchSuggestions.distinct(), key = { it }) { suggestion ->
                    ListItem(
                        headlineContent = { Text(suggestion, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingContent = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingContent = {
                            IconButton(onClick = {
                                feedState.searchQuery = suggestion
                                showSuggestions = true
                            }) {
                                Icon(Icons.Default.NorthWest, contentDescription = "Completar búsqueda")
                            }
                        },
                        modifier = Modifier.clickable {
                            feedState.searchQuery = suggestion
                            runSearch(suggestion)
                        }
                    )
                    HorizontalDivider()
                }
            }
        } else {
            PullToRefreshBox(
                isRefreshing = feedState.isRefreshing,
                onRefresh = {
                    if (feedState.isSearching && feedState.searchQuery.isNotBlank()) {
                        runSearch(feedState.searchQuery)
                    } else {
                        loadInitialOrRefresh(fromPull = true, force = true)
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when {
                    feedState.isInitialLoading && feedState.videos.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize()) {
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        }
                    }
                    feedState.errorMessage != null && feedState.videos.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = feedState.errorMessage ?: "No se pudo cargar el contenido",
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(onClick = {
                                if (feedState.isSearching && feedState.searchQuery.isNotBlank()) {
                                    runSearch(feedState.searchQuery)
                                } else {
                                    loadInitialOrRefresh(force = true)
                                }
                            }) {
                                Text("Reintentar")
                            }
                        }
                    }
                    feedState.videos.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "No se encontraron vídeos",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(onClick = { loadInitialOrRefresh(force = true) }) {
                                Text("Recargar")
                            }
                        }
                    }
                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(feedColumns),
                            state = feedState.gridState,
                            horizontalArrangement = Arrangement.spacedBy(if (feedColumns > 1) 10.dp else 0.dp),
                            verticalArrangement = Arrangement.spacedBy(if (feedColumns > 1) 12.dp else 0.dp),
                            contentPadding = PaddingValues(
                                horizontal = if (feedColumns > 1) 10.dp else 0.dp,
                                vertical = if (feedColumns > 1) 8.dp else 0.dp
                            ),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(
                                items = feedState.videos,
                                key = { it.url },
                                contentType = { if (feedColumns == 1) "video_card" else "compact_video_card" }
                            ) { video ->
                                if (feedColumns == 1) {
                                    VideoCard(
                                        video = video,
                                        onClick = { if (video.url.isNotBlank()) onOpenVideo(video.url) },
                                        onLongClick = { onLongPressVideo(video) },
                                        onChannelClick = { url -> if (url.isNotBlank()) onOpenChannel(url) }
                                    )
                                } else {
                                    CompactGridVideoCard(
                                        video = video,
                                        showAvatar = feedColumns == 2,
                                        onClick = { if (video.url.isNotBlank()) onOpenVideo(video.url) },
                                        onLongClick = { onLongPressVideo(video) },
                                        onChannelClick = { url -> if (url.isNotBlank()) onOpenChannel(url) }
                                    )
                                }
                            }

                            if (feedState.isLoadingMore) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 16.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                    }
                                }
                            } else if (feedState.loadMoreFailed) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        TextButton(onClick = { loadNextPage() }) {
                                            Text("No se pudieron cargar más vídeos · Reintentar")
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
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactGridVideoCard(
    video: VideoItem,
    showAvatar: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onChannelClick: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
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
                .background(Color.Black)
        ) {
            AsyncImage(
                model = video.thumbnailUrl,
                contentDescription = video.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (video.duration.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.78f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                ) {
                    Text(
                        text = video.duration,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp)
        ) {
            if (showAvatar) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .clickable(enabled = video.channelUrl.isNotBlank()) {
                            onChannelClick(video.channelUrl)
                        }
                ) {
                    if (video.channelAvatarUrl.isNotBlank()) {
                        AsyncImage(
                            model = video.channelAvatarUrl,
                            contentDescription = video.channel,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = video.channel.firstOrNull()?.uppercase() ?: "C",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    style = if (showAvatar) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                val meta = if (video.views.isNotBlank() && showAvatar) {
                    "${video.channel} • ${video.views}"
                } else {
                    video.channel
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
