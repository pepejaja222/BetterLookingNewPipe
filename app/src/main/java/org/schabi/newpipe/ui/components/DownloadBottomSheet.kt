package org.schabi.newpipe.ui.components

import android.Manifest
import android.app.DownloadManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import org.schabi.newpipe.ui.data.DownloadStreamOption
import java.io.File

private const val DOWNLOAD_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadBottomSheet(
    videoTitle: String,
    options: List<DownloadStreamOption>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var fileName by remember(videoTitle) {
        mutableStateOf(
            videoTitle.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(80)
        )
    }
    var pendingOption by remember { mutableStateOf<DownloadStreamOption?>(null) }

    val storagePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        val opt = pendingOption
        if (opt != null) {
            enqueueSystemDownload(context, fileName.ifBlank { "NewPipe_Video" }, opt)
            pendingOption = null
            onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Text(
                text = "Descargar",
                style = MaterialTheme.typography.titleLarge
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = fileName,
                onValueChange = { fileName = it },
                label = { Text("Nombre del archivo") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(8.dp))

            if (options.isEmpty()) {
                Text(
                    text = "No hay formatos descargables disponibles para este video.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            } else {
                options.forEach { option ->
                    Surface(
                        tonalElevation = 1.dp,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable {
                                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.WRITE_EXTERNAL_STORAGE
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    pendingOption = option
                                    storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                                } else {
                                    enqueueSystemDownload(
                                        context = context,
                                        title = fileName.ifBlank { "NewPipe_Video" },
                                        option = option
                                    )
                                    onDismiss()
                                }
                            }
                    ) {
                        ListItem(
                            headlineContent = { Text(option.label) },
                            supportingContent = {
                                Text(if (option.isAudio) "Solo pista de audio" else "Archivo de video")
                            },
                            leadingContent = {
                                Icon(
                                    imageVector = if (option.isAudio) {
                                        Icons.Default.AudioFile
                                    } else {
                                        Icons.Default.VideoFile
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            trailingContent = {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = "Iniciar descarga"
                                )
                            }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

private fun enqueueSystemDownload(
    context: Context,
    title: String,
    option: DownloadStreamOption
) {
    try {
        val safeName = title
            .replace(Regex("[^a-zA-Z0-9áéíóúÁÉÍÓÚñÑüÜ _-]"), "_")
            .trim()
            .ifBlank { "NewPipe_Media" }
        val fullFileName = "$safeName.${option.extension}"
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
        if (dm == null) {
            Toast.makeText(context, "Gestor de descargas no disponible", Toast.LENGTH_SHORT).show()
            return
        }

        val baseRequest = DownloadManager.Request(Uri.parse(option.url))
            .setTitle(fullFileName)
            .setDescription("Descargando con NewPipe")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .addRequestHeader("User-Agent", DOWNLOAD_USER_AGENT)

        try {
            val publicDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "NewPipe"
            )
            if (!publicDir.exists()) publicDir.mkdirs()
            baseRequest.setDestinationInExternalPublicDir(
                Environment.DIRECTORY_DOWNLOADS,
                "NewPipe/$fullFileName"
            )
            dm.enqueue(baseRequest)
        } catch (_: Throwable) {
            val fallbackRequest = DownloadManager.Request(Uri.parse(option.url))
                .setTitle(fullFileName)
                .setDescription("Descargando con NewPipe")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .addRequestHeader("User-Agent", DOWNLOAD_USER_AGENT)
                .setDestinationInExternalFilesDir(
                    context,
                    Environment.DIRECTORY_DOWNLOADS,
                    "NewPipe/$fullFileName"
                )
            dm.enqueue(fallbackRequest)
        }

        Toast.makeText(context, "Descarga iniciada: $fullFileName", Toast.LENGTH_SHORT).show()
    } catch (t: Throwable) {
        Toast.makeText(
            context,
            "Error al descargar: ${t.localizedMessage ?: "URL no válida"}",
            Toast.LENGTH_LONG
        ).show()
    }
}
