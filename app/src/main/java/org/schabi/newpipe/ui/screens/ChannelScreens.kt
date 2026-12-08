package org.schabi.newpipe.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import org.schabi.newpipe.ui.components.VideoCard
import org.schabi.newpipe.ui.data.ChannelDetails
import org.schabi.newpipe.ui.data.NewPipeRepository

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelScreen(
    channelUrl: String,
    onBack: () -> Unit,
    onOpenVideo: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var channel by remember(channelUrl) { mutableStateOf<ChannelDetails?>(null) }
    var isLoading by remember(channelUrl) { mutableStateOf(true) }
    var errorMessage by remember(channelUrl) { mutableStateOf<String?>(null) }
    var isSubscribed by remember(channelUrl) { mutableStateOf(false) }
    var selectedTab by remember(channelUrl) { mutableIntStateOf(0) }

    LaunchedEffect(channelUrl) {
        isLoading = true
        errorMessage = null
        NewPipeRepository.loadChannel(channelUrl)
            .onSuccess {
                channel = it
                isSubscribed = NewPipeRepository.isSubscribed(context, it.url)
            }
            .onFailure {
                errorMessage = it.localizedMessage ?: "No se pudo cargar el canal"
            }
        isLoading = false
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(channel?.name ?: "Canal") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atrás")
                }
            }
        )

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
                        Text(errorMessage ?: "Error", color = MaterialTheme.colorScheme.error)
                    }
                }
                channel != null -> {
                    val info = channel!!
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        item {
                            if (info.bannerUrl.isNotBlank()) {
                                AsyncImage(
                                    model = info.bannerUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(112.dp)
                                        .padding(horizontal = 16.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer)
                                ) {
                                    if (info.avatarUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = info.avatarUrl,
                                            contentDescription = info.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text(
                                            text = info.name.firstOrNull()?.uppercase() ?: "C",
                                            style = MaterialTheme.typography.headlineSmall
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(14.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = info.name,
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                    if (info.subscribersText.isNotBlank()) {
                                        Text(
                                            text = info.subscribersText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                if (isSubscribed) {
                                    FilledTonalButton(onClick = {
                                        scope.launch {
                                            NewPipeRepository.toggleSubscription(
                                                context,
                                                info.name,
                                                info.url,
                                                info.avatarUrl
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
                                                info.name,
                                                info.url,
                                                info.avatarUrl
                                            ).onSuccess { isSubscribed = it }
                                        }
                                    }) {
                                        Text("Suscribirse")
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            TabRow(selectedTabIndex = selectedTab) {
                                Tab(
                                    selected = selectedTab == 0,
                                    onClick = { selectedTab = 0 },
                                    text = { Text("Videos") }
                                )
                                Tab(
                                    selected = selectedTab == 1,
                                    onClick = { selectedTab = 1 },
                                    text = { Text("Información") }
                                )
                            }
                        }

                        if (selectedTab == 0) {
                            items(info.videos) { video ->
                                VideoCard(
                                    video = video,
                                    onClick = { if (video.url.isNotBlank()) onOpenVideo(video.url) }
                                )
                            }
                        } else {
                            item {
                                Text(
                                    text = info.description.ifBlank { "Sin descripción" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
