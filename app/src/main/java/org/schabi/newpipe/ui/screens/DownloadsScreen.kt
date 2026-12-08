package org.schabi.newpipe.ui.screens

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class DownloadedMediaItem(
    val id: String,
    val title: String,
    val uri: String,
    val sizeText: String,
    val isAudio: Boolean,
    val dateModified: Long,
    val filePath: String? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    onBack: () -> Unit,
    onPlayLocalMedia: (title: String, uri: String, isAudio: Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(0) }
    var allDownloads by remember { mutableStateOf<List<DownloadedMediaItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var itemToDelete by remember { mutableStateOf<DownloadedMediaItem?>(null) }

    fun refreshDownloads() {
        scope.launch {
            isLoading = true
            allDownloads = loadDownloadedFiles(context)
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { refreshDownloads() }

    val filteredItems = when (selectedTab) {
        1 -> allDownloads.filter { !it.isAudio }
        2 -> allDownloads.filter { it.isAudio }
        else -> allDownloads
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Descargas") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atrás")
                }
            },
            actions = {
                IconButton(onClick = { refreshDownloads() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Actualizar")
                }
            }
        )

        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Todos (${allDownloads.size})") }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Videos") }
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text("Audios") }
            )
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                isLoading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                filteredItems.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.DownloadDone,
                            contentDescription = null,
                            modifier = Modifier.size(56.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "No hay archivos descargados",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Abre cualquier video y pulsa Descargar para guardarlo en tu dispositivo.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = 8.dp)
                    ) {
                        items(filteredItems, key = { it.id }) { item ->
                            Surface(
                                tonalElevation = 1.dp,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                                    .clickable {
                                        onPlayLocalMedia(item.title, item.uri, item.isAudio)
                                    }
                            ) {
                                ListItem(
                                    headlineContent = {
                                        Text(
                                            text = item.title,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    supportingContent = {
                                        val kind = if (item.isAudio) "Audio" else "Video"
                                        Text("$kind • ${item.sizeText}")
                                    },
                                    leadingContent = {
                                        Icon(
                                            imageVector = if (item.isAudio) {
                                                Icons.Default.AudioFile
                                            } else {
                                                Icons.Default.VideoFile
                                            },
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    trailingContent = {
                                        Row {
                                            IconButton(onClick = {
                                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = if (item.isAudio) "audio/*" else "video/*"
                                                    putExtra(Intent.EXTRA_STREAM, Uri.parse(item.uri))
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                context.startActivity(
                                                    Intent.createChooser(shareIntent, "Compartir archivo")
                                                )
                                            }) {
                                                Icon(
                                                    Icons.Default.Share,
                                                    contentDescription = "Compartir"
                                                )
                                            }
                                            IconButton(onClick = { itemToDelete = item }) {
                                                Icon(
                                                    Icons.Default.Delete,
                                                    contentDescription = "Eliminar"
                                                )
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val pendingDelete = itemToDelete
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = { Text("Eliminar descarga") },
            text = { Text("¿Quieres borrar \"${pendingDelete.title}\" del dispositivo?") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        deleteDownloadedFile(context, pendingDelete)
                        itemToDelete = null
                        refreshDownloads()
                    }
                }) {
                    Text("Eliminar")
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToDelete = null }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

private suspend fun loadDownloadedFiles(context: Context): List<DownloadedMediaItem> =
    withContext(Dispatchers.IO) {
        val items = mutableListOf<DownloadedMediaItem>()
        val seenNames = mutableSetOf<String>()

        fun queryMediaStore(collection: Uri, isAudio: Boolean) {
            runCatching {
                val pathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    MediaStore.MediaColumns.RELATIVE_PATH
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.MediaColumns.DATA
                }
                val projection = arrayOf(
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.DATE_MODIFIED,
                    pathCol
                )
                context.contentResolver.query(
                    collection,
                    projection,
                    "$pathCol LIKE ?",
                    arrayOf("%NewPipe%"),
                    "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)

                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idIdx)
                        val name = cursor.getString(nameIdx) ?: continue
                        if (name.endsWith(".giga")) continue
                        val size = cursor.getLong(sizeIdx)
                        val date = cursor.getLong(dateIdx)
                        val contentUri = ContentUris.withAppendedId(collection, id).toString()

                        if (seenNames.add(name)) {
                            items.add(
                                DownloadedMediaItem(
                                    id = contentUri,
                                    title = name.substringBeforeLast('.'),
                                    uri = contentUri,
                                    sizeText = formatFileSize(size),
                                    isAudio = isAudio,
                                    dateModified = date
                                )
                            )
                        }
                    }
                }
            }
        }

        queryMediaStore(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, isAudio = false)
        queryMediaStore(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, isAudio = true)

        val candidateDirs = listOf(
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "NewPipe"),
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "NewPipe"),
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "NewPipe"),
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.let { File(it, "NewPipe") }
        )
        )

        val audioExtensions = setOf("m4a", "mp3", "opus", "ogg", "webm", "aac", "wav")
        val videoExtensions = setOf("mp4", "mkv", "3gp")

        candidateDirs.forEach { dir ->
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.forEach { file ->
                    if (file.isFile && !file.name.endsWith(".giga") && seenNames.add(file.name)) {
                        val ext = file.extension.lowercase(Locale.US)
                        if (ext in audioExtensions || ext in videoExtensions) {
                            val isAudio = ext in audioExtensions && dir.name != "Movies"
                            items.add(
                                DownloadedMediaItem(
                                    id = file.absolutePath,
                                    title = file.nameWithoutExtension,
                                    uri = Uri.fromFile(file).toString(),
                                    sizeText = formatFileSize(file.length()),
                                    isAudio = isAudio,
                                    dateModified = file.lastModified() / 1000L,
                                    filePath = file.absolutePath
                                )
                            )
                        }
                    }
                }
            }
        }

        items.sortedByDescending { it.dateModified }
    }

private suspend fun deleteDownloadedFile(context: Context, item: DownloadedMediaItem) =
    withContext(Dispatchers.IO) {
        runCatching {
            if (item.filePath != null) {
                File(item.filePath).delete()
            } else {
                context.contentResolver.delete(Uri.parse(item.uri), null, null)
            }
        }
    }

private fun formatFileSize(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> String.format(Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
    bytes >= 1_024L -> String.format(Locale.US, "%.0f KB", bytes / 1_024.0)
    else -> "$bytes B"
}
