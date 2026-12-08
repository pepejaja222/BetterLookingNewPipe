package org.schabi.newpipe.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import org.schabi.newpipe.ui.data.FeedRefreshInterval
import org.schabi.newpipe.ui.data.NewPipeRepository
import org.schabi.newpipe.ui.data.VideoItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenVideo: (String) -> Unit,
    onOpenChannel: (String) -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val categories = listOf("Para ti", "Tendencias", "Música", "Videojuegos", "Tecnología", "Noticias")

    var refreshInterval by remember { mutableStateOf(AppPreferences.getFeedRefreshInterval(context)) }
    var selectedCategory by rememberSaveable { mutableStateOf("Para ti") }
    var isSearching by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var videos by remember { mutableStateOf<List<VideoItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun loadCategory(category: String, silent: Boolean = false) {
        selectedCategory = category
        scope.launch {
            if (!silent) {
                isLoading = true
                errorMessage = null
            }
            val result = when (category) {
                "Para ti" -> NewPipeRepository.loadPersonalizedFeed(context)
                "Tendencias" -> NewPipeRepository.loadTrending()
                else -> NewPipeRepository.searchVideos(category)
            }
            result
                .onSuccess { newList ->
                    if (newList.isNotEmpty() || !silent) {
                        videos = newList
                    }
                    errorMessage = null
                }
                .onFailure {
                    if (!silent) {
                        errorMessage = it.localizedMessage ?: "Error al cargar contenido"
                    }
                }
            if (!silent) {
                isLoading = false
            }
        }
    }

    fun runSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        focusManager.clearFocus()
        scope.launch {
            isLoading = true
            errorMessage = null
            NewPipeRepository.searchVideos(trimmed)
                .onSuccess { videos = it }
                .onFailure { errorMessage = it.localizedMessage ?: "Error en la búsqueda" }
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        refreshInterval = AppPreferences.getFeedRefreshInterval(context)
        if (videos.isEmpty()) {
            loadCategory(selectedCategory)
        } else if (selectedCategory == "Para ti" && refreshInterval == FeedRefreshInterval.REALTIME) {
            loadCategory("Para ti", silent = true)
        }
    }

    LaunchedEffect(selectedCategory, isSearching, refreshInterval) {
        if (selectedCategory == "Para ti" && !isSearching && refreshInterval.intervalMillis > 0L) {
            while (true) {
                delay(refreshInterval.intervalMillis)
                loadCategory("Para ti", silent = true)
            }
        }
    }

    LaunchedEffect(isSearching) {
        if (isSearching) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (isSearching) {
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
                        isSearching = false
                        searchQuery = ""
                        loadCategory(selectedCategory)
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
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = "Buscar en YouTube...",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(
                                        onSearch = { runSearch(searchQuery) }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(focusRequester)
                                )
                            }

                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Limpiar texto"
                                    )
                                }
                            }
                        }
                    }

                    IconButton(onClick = { runSearch(searchQuery) }) {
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
                    Text("NewPipe", style = MaterialTheme.typography.titleLarge)
                },
                actions = {
                    IconButton(onClick = { isSearching = true }) {
                        Icon(Icons.Default.Search, contentDescription = "Buscar")
                    }
                    IconButton(onClick = { loadCategory(selectedCategory) }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Actualizar")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Ajustes")
                    }
                }
            )

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(categories) { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = { loadCategory(category) },
                        label = { Text(category) }
                    )
                }
            }

            if (selectedCategory == "Para ti") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val entries = FeedRefreshInterval.entries
                            val next = entries[(entries.indexOf(refreshInterval) + 1) % entries.size]
                            refreshInterval = next
                            AppPreferences.setFeedRefreshInterval(context, next)
                        }
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Suscripciones y relacionados • Auto: ${refreshInterval.label} (toca para cambiar)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                isLoading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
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
                            text = errorMessage ?: "Error desconocido",
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(onClick = {
                            if (isSearching && searchQuery.isNotBlank()) {
                                runSearch(searchQuery)
                            } else {
                                loadCategory(selectedCategory)
                            }
                        }) {
                            Text("Reintentar")
                        }
                    }
                }
                videos.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No se encontraron resultados",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                else -> {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(videos) { video ->
                            VideoCard(
                                video = video,
                                onClick = { if (video.url.isNotBlank()) onOpenVideo(video.url) },
                                onChannelClick = { url -> if (url.isNotBlank()) onOpenChannel(url) }
                            )
                        }
                    }
                }
            }
        }
    }
}
