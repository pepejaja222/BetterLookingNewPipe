package org.schabi.newpipe.ui.components

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.preference.PreferenceManager
import org.schabi.newpipe.download.DownloadDialog
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.VideoStream
import org.schabi.newpipe.streams.io.StoredDirectoryHelper
import us.shandian.giga.get.MissionRecoveryInfo
import us.shandian.giga.postprocessing.Postprocessing
import us.shandian.giga.service.DownloadManagerService
import java.util.Locale

private data class NativeDownloadOption(
    val title: String,
    val subtitle: String,
    val extension: String,
    val videoStream: VideoStream? = null,
    val audioStream: AudioStream? = null,
    val needsMuxing: Boolean = false
)

@Composable
fun ModernDownloadSheet(
    streamInfo: StreamInfo,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Vídeo, 1 = Audio
    var fileName by remember(streamInfo.url) {
        mutableStateOf(
            (streamInfo.name ?: "video")
                .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                .take(80)
        )
    }
    var threads by remember { mutableIntStateOf(3) }

    val bestAudioForMp4 = remember(streamInfo) {
        streamInfo.audioStreams
            .filter { it.format == MediaFormat.M4A }
            .maxByOrNull { it.averageBitrate }
            ?: streamInfo.audioStreams.maxByOrNull { it.averageBitrate }
    }
    val bestAudioForWebm = remember(streamInfo) {
        streamInfo.audioStreams
            .filter { it.format == MediaFormat.WEBMA || it.format == MediaFormat.WEBMA_OPUS }
            .maxByOrNull { it.averageBitrate }
            ?: streamInfo.audioStreams.maxByOrNull { it.averageBitrate }
    }

    val videoOptions = remember(streamInfo) {
        val list = mutableListOf<NativeDownloadOption>()
        // 1. Streams progresivos (ya tienen audio)
        streamInfo.videoStreams
            .filter { it.content.isNotBlank() }
            .sortedByDescending { it.resolution.takeWhile { c -> c.isDigit() }.toIntOrNull() ?: 0 }
            .forEach { vs ->
                val ext = vs.format?.suffix ?: "mp4"
                list.add(
                    NativeDownloadOption(
                        title = "${vs.resolution} (${ext.uppercase(Locale.US)})",
                        subtitle = "Vídeo + Audio integrado",
                        extension = ext,
                        videoStream = vs,
                        needsMuxing = false
                    )
                )
            }
        // 2. Streams HD video-only (NewPipe los une automáticamente con Postprocessing muxer)
        streamInfo.videoOnlyStreams
            .filter { it.content.isNotBlank() }
            .distinctBy { "${it.resolution}_${it.format?.suffix}" }
            .sortedByDescending { it.resolution.takeWhile { c -> c.isDigit() }.toIntOrNull() ?: 0 }
            .forEach { vs ->
                val isWebm = vs.format == MediaFormat.WEBM
                val pairedAudio = if (isWebm) bestAudioForWebm else bestAudioForMp4
                if (pairedAudio != null) {
                    val ext = if (isWebm) "webm" else "mp4"
                    list.add(
                        NativeDownloadOption(
                            title = "${vs.resolution} HD (${ext.uppercase(Locale.US)})",
                            subtitle = "Alta definición (unión automática de audio de NewPipe)",
                            extension = ext,
                            videoStream = vs,
                            audioStream = pairedAudio,
                            needsMuxing = true
                        )
                    )
                }
            }
        list
    }

    val audioOptions = remember(streamInfo) {
        streamInfo.audioStreams
            .filter { it.content.isNotBlank() }
            .sortedByDescending { it.averageBitrate }
            .map { audio ->
                val ext = audio.format?.suffix ?: "m4a"
                val kbps = if (audio.averageBitrate > 0) "${audio.averageBitrate} kbps" else "Alta calidad"
                NativeDownloadOption(
                    title = "${ext.uppercase(Locale.US)} • $kbps",
                    subtitle = audio.format?.name ?: "Audio",
                    extension = ext,
                    audioStream = audio,
                    needsMuxing = false
                )
            }
    }

    val currentList = if (selectedTab == 0) videoOptions else audioOptions
    var selectedIdx by remember(selectedTab) { mutableIntStateOf(0) }

    SafeBottomSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
        ) {
            Text(
                text = "Descargar",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(10.dp))

            SafeOutlinedTextField(
                value = fileName,
                onValueChange = { fileName = it },
                label = "Nombre del archivo",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    label = { Text("Vídeo") },
                    leadingIcon = { Icon(Icons.Default.Videocam, null) }
                )
                FilterChip(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    label = { Text("Audio") },
                    leadingIcon = { Icon(Icons.Default.Audiotrack, null) }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 240.dp)
            ) {
                itemsIndexed(currentList) { idx, opt ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selectedIdx == idx) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clickable { selectedIdx = idx }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            RadioButton(selected = selectedIdx == idx, onClick = { selectedIdx = idx })
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(opt.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                SettingsSupportingText(opt.subtitle)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Hilos de descarga: $threads", style = MaterialTheme.typography.bodyMedium)
            }
            Slider(
                value = threads.toFloat(),
                onValueChange = { threads = it.toInt().coerceIn(1, 8) },
                valueRange = 1f..8f,
                steps = 6
            )

            Spacer(modifier = Modifier.height(8.dp))
            Button(
                enabled = currentList.isNotEmpty() && fileName.isNotBlank(),
                shape = RoundedCornerShape(16.dp),
                onClick = {
                    val chosen = currentList.getOrNull(selectedIdx) ?: return@Button
                    val started = startNativeNewPipeDownload(
                        context = context,
                        streamInfo = streamInfo,
                        option = chosen,
                        fileName = fileName.trim(),
                        threads = threads,
                        isAudio = selectedTab == 1
                    )
                    if (started) {
                        Toast.makeText(context, "Descarga iniciada en NewPipe", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    } else {
                        // Si aún no se configuró la carpeta SAF de NewPipe, abre el selector nativo de NewPipe
                        val activity = context as? FragmentActivity
                        if (activity != null) {
                            onDismiss()
                            DownloadDialog(context, streamInfo).show(activity.supportFragmentManager, "downloadDialog")
                        } else {
                            Toast.makeText(context, "Configura la carpeta de descargas en Ajustes", Toast.LENGTH_LONG).show()
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                Icon(Icons.Default.Download, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Descargar ahora")
            }
        }
    }
}

private fun startNativeNewPipeDownload(
    context: Context,
    streamInfo: StreamInfo,
    option: NativeDownloadOption,
    fileName: String,
    threads: Int,
    isAudio: Boolean
): Boolean {
    return runCatching {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val pathKey = if (isAudio) "download_path_audio_key" else "download_path_video_key"
        val dirUriStr = prefs.getString(pathKey, null)?.takeIf { it.isNotBlank() } ?: return false
        val storageDir = StoredDirectoryHelper(context, Uri.parse(dirUriStr), if (isAudio) "audio" else "video")
        if (!storageDir.isDirect && !storageDir.canWrite()) return false

        val finalName = "$fileName.${option.extension}"
        val mime = if (isAudio) "audio/${option.extension}" else "video/${option.extension}"
        val storageFile = storageDir.createUniqueFile(finalName, mime) ?: return false

        val urls: Array<String>
        val recovery: ArrayList<MissionRecoveryInfo>
        val psName: String?
        val kind = if (isAudio) 'a' else 'v'

        if (option.needsMuxing && option.videoStream != null && option.audioStream != null) {
            urls = arrayOf(option.videoStream.content, option.audioStream.content)
            recovery = arrayListOf(
                MissionRecoveryInfo(option.videoStream),
                MissionRecoveryInfo(option.audioStream)
            )
            psName = if (option.extension == "webm") {
                Postprocessing.ALGORITHM_WEBM_MUXER
            } else {
                Postprocessing.ALGORITHM_MP4_FROM_DASH_MUXER
            }
        } else if (isAudio && option.audioStream != null) {
            urls = arrayOf(option.audioStream.content)
            recovery = arrayListOf(MissionRecoveryInfo(option.audioStream))
            psName = when (option.audioStream.format) {
                MediaFormat.M4A -> Postprocessing.ALGORITHM_M4A_NO_DASH
                MediaFormat.WEBMA, MediaFormat.WEBMA_OPUS -> Postprocessing.ALGORITHM_OGG_FROM_WEBM_DEMUXER
                else -> null
            }
        } else if (option.videoStream != null) {
            urls = arrayOf(option.videoStream.content)
            recovery = arrayListOf(MissionRecoveryInfo(option.videoStream))
            psName = null
        } else {
            return false
        }

        DownloadManagerService.startMission(
            context,
            urls,
            storageFile,
            kind,
            threads,
            streamInfo.url,
            psName,
            null,
            0L,
            recovery
        )
        true
    }.getOrDefault(false)
}
