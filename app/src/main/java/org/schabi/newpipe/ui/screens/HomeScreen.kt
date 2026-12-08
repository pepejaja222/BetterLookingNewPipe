package org.schabi.newpipe.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.schabi.newpipe.ui.components.VideoCard
import org.schabi.newpipe.ui.data.AppPreferences
import org.schabi.newpipe.ui.data.NewPipeRepository
import org.schabi.newpipe.ui.data.VideoItem

class PersistentFeedState {
    var videos by mutableStateOf<List<VideoItem>>(emptyList())
    var pageIndex by mutableIntStateOf(0)
    var hasMore by mutableStateOf(true)
    var isInitialLoading by mutableStateOf(false)
    var isRefreshing by mutableStateOf(false)
    var isLoadingMore by mutableStateOf(false)
    var errorMessage by mutableStateOf<String?>(null)
    var isSearching by mutableStateOf(false)
    var searchQuery by mutableStateOf("")
    var lastLoadedAtMs by mutableStateOf(0L)
    val listState = LazyListState()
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

    fun loadInitialOrRefresh(fromPull: Boolean = false, silent: Boolean = false) {
        if (feedState.isInitialLoading || feedState.isRefreshing) return
        scope.launch {
            try {
                if (fromPull) {
                    feedState.isRefreshing = true
                } else if (!silent) {
                    feedState.isInitialLoading = true
                    feedState.errorMessage = null
                }

                NewPipeRepository.loadPersonalizedFeedPage(
                    context = context,
                    pageIndex = 0,
                    existingUrls = emptySet()
                ).onSuccess { newList ->
                    if (newList.isNotEmpty()) {
                        feedState.videos = newList
                        feedState.pageIndex = 1
                        feedState.hasMore = true
                        feedState.lastLoadedAtMs = System.currentTimeMillis()
                    }
                    feedState.errorMessage = null
                }.onFailure { err ->
                    if (!silent && feedState.videos.isEmpty()) {
                        feedState.errorMessage = err.localizedMessage ?: "No se pudo conectar con YouTube"
                    }
                }
            } finally {
                feedState.isInitialLoading = false
                feedState.isRefreshing = false
            }
        }
    }

    fun loadNextPage() {
        if (feedState.isSearching || feedState.isLoadingMore || feedState.isInitialLoading || !feedState.hasMore) return
        scope.launch {
            try {
                feedState.isLoadingMore = true
                val existing = feedState.videos.map { it.url }.toSet()
                NewPipeRepository.loadPersonalizedFeedPage(
                    context = context,
                    pageIndex = feedState.pageIndex,
                    existingUrls = existing
                ).onSuccess { more ->
                    if (more.isEmpty()) {
                        feedState.hasMore = false
                    } else {
                        feedState.videos = (feedState.videos + more).distinctBy { it.url }
                        feedState.pageIndex += 1
                    }
                }
            } finally {
                feedState.isLoadingMore = false
            }
        }
    }

    fun runSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        focusManager.clearFocus()
        scope.launch {
            try {
                feedState.isInitialLoading = true
                feedState.errorMessage = null
                NewPipeRepository.searchVideos(trimmed, context)
                    .onSuccess { feedState.videos = it }
                    .onFailure { feedState.errorMessage = it.localizedMessage ?: "Error en la búsqueda" }
            } finally {
                feedState.isInitialLoading = false
            }
        }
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
                if (elapsed >= refreshInterval.intervalMillis && feedState.listState.firstVisibleItemIndex == 0) {
                    loadInitialOrRefresh(silent = true)
                }
            }
        }
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val total = feedState.listState.layoutInfo.totalItemsCount
            val lastVisible = feedState.listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 5
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            loadNextPage()
        }
    }

    LaunchedEffect(feedState.isSearching) {
        if (feedState.isSearching) {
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
                        feedState.isSearching = false
                        feedState.searchQuery = ""
                        feedState.videos = emptyList()
                        loadInitialOrRefresh()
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
                                    onValueChange = { feedState.searchQuery = it },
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
                                IconButton(onClick = { feedState.searchQuery = "" }) {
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
                    IconButton(onClick = { feedState.isSearching = true }) {
                        Icon(Icons.Default.Search, contentDescription = "Buscar")
                    }
                }
            )
        }

        PullToRefreshBox(
            isRefreshing = feedState.isRefreshing,
            onRefresh = {
                if (feedState.isSearching && feedState.searchQuery.isNotBlank()) {
                    runSearch(feedState.searchQuery)
                } else {
                    loadInitialOrRefresh(fromPull = true)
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
                                loadInitialOrRefresh()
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
                        Button(onClick = { loadInitialOrRefresh() }) {
                            Text("Recargar")
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        state = feedState.listState,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(
                            items = feedState.videos,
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

                        if (feedState.isLoadingMore) {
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
