package org.schabi.newpipe.ui.screens

import android.os.Build
import android.webkit.CookieManager
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import org.schabi.newpipe.ui.components.YouTubeLoginDialog
import org.schabi.newpipe.ui.data.AppPreferences
import org.schabi.newpipe.ui.data.FeedRefreshInterval
import org.schabi.newpipe.ui.data.NewPipeRepository
import org.schabi.newpipe.ui.theme.AppColorPalette
import org.schabi.newpipe.ui.theme.ThemeMode

private data class ChoiceDialogState(
    val title: String,
    val options: List<String>,
    val current: String,
    val onSelect: (String) -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    themeMode: ThemeMode,
    dynamicColor: Boolean,
    colorPalette: AppColorPalette,
    preferredQuality: String,
    onChangeThemeMode: (ThemeMode) -> Unit,
    onChangeDynamicColor: (Boolean) -> Unit,
    onChangeColorPalette: (AppColorPalette) -> Unit,
    onChangePreferredQuality: (String) -> Unit,
    onOpenDownloads: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Estado del cuadro desplegable "Cuenta"
    var accountExpanded by remember { mutableStateOf(false) }
    var ytAccount by remember { mutableStateOf(AppPreferences.getYouTubeAccount(context)) }
    var syncCookies by remember { mutableStateOf(AppPreferences.isSyncAccountCookiesEnabled(context)) }
    var showYouTubeLogin by remember { mutableStateOf(false) }

    // Estados de preferencias de NewPipe original
    var mobileQuality by remember { mutableStateOf(AppPreferences.getMobileQuality(context)) }
    var videoFormat by remember { mutableStateOf(AppPreferences.getVideoFormat(context)) }
    var audioFormat by remember { mutableStateOf(AppPreferences.getAudioFormat(context)) }
    var playbackSpeed by remember { mutableStateOf(AppPreferences.getDefaultPlaybackSpeed(context)) }
    var orientation by remember { mutableStateOf(AppPreferences.getPlayerOrientation(context)) }
    var contentCountry by remember { mutableStateOf(AppPreferences.getContentCountry(context)) }
    var contentLang by remember { mutableStateOf(AppPreferences.getContentLanguage(context)) }
    var downloadThreads by remember { mutableIntStateOf(AppPreferences.getDownloadThreads(context)) }
    var refreshInterval by remember { mutableStateOf(AppPreferences.getFeedRefreshInterval(context)) }

    // Interruptores booleanos
    var showMediaThumb by remember { mutableStateOf(AppPreferences.getBoolean(context, "show_thumbnail_key", true)) }
    var externalVideoPlayer by remember { mutableStateOf(AppPreferences.getBoolean(context, "use_external_video_player_key", false)) }
    var externalAudioPlayer by remember { mutableStateOf(AppPreferences.getBoolean(context, "use_external_audio_player_key", false)) }
    var autoPlay by remember { mutableStateOf(AppPreferences.getBoolean(context, "auto_play_key", true)) }
    var resumePlayback by remember { mutableStateOf(AppPreferences.getBoolean(context, "resume_playback_key", true)) }
    var rememberPopupPos by remember { mutableStateOf(AppPreferences.getBoolean(context, "popup_remember_size_pos_key", true)) }
    var gestureControls by remember { mutableStateOf(AppPreferences.getBoolean(context, "player_gesture_controls_key", true)) }
    var brightnessGesture by remember { mutableStateOf(AppPreferences.getBoolean(context, "bright_gesture_control_key", true)) }
    var volumeGesture by remember { mutableStateOf(AppPreferences.getBoolean(context, "volume_gesture_control_key", true)) }
    var inexactSeek by remember { mutableStateOf(AppPreferences.getBoolean(context, "use_inexact_seek_key", true)) }
    var autoBackgroundPlay by remember { mutableStateOf(AppPreferences.getBoolean(context, "auto_background_play_key", false)) }
    var wifiOnlyDownloads by remember { mutableStateOf(AppPreferences.getBoolean(context, "downloads_cross_network_key", false)) }
    var askWhereToDownload by remember { mutableStateOf(AppPreferences.getBoolean(context, "ask_where_to_download_key", false)) }
    var ageRestricted by remember { mutableStateOf(AppPreferences.getBoolean(context, "show_age_restricted_content", false)) }
    var showComments by remember { mutableStateOf(AppPreferences.getBoolean(context, "show_comments_key", true)) }
    var showRelated by remember { mutableStateOf(AppPreferences.getBoolean(context, "show_next_and_similar_items_key", true)) }
    var showDescription by remember { mutableStateOf(AppPreferences.getBoolean(context, "show_description_key", true)) }
    var showKodi by remember { mutableStateOf(AppPreferences.getBoolean(context, "show_play_with_kodi_key", false)) }
    var holdToAppend by remember { mutableStateOf(AppPreferences.getBoolean(context, "show_hold_to_append_key", true)) }
    var watchHistoryEnabled by remember { mutableStateOf(AppPreferences.getBoolean(context, "enable_watch_history_key", true)) }
    var searchHistoryEnabled by remember { mutableStateOf(AppPreferences.getBoolean(context, "enable_search_history_key", true)) }
    var autoUpdateEnabled by remember { mutableStateOf(AppPreferences.getBoolean(context, "auto_update_enabled_key", true)) }

    var activeChoiceDialog by remember { mutableStateOf<ChoiceDialogState?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Ajustes") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atrás")
                }
            }
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. CUADRO DESPLEGABLE "CUENTA"
            item {
                ElevatedCard(
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { accountExpanded = !accountExpanded }
                                .padding(16.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                            ) {
                                val avatar = ytAccount?.avatarUrl.orEmpty()
                                if (avatar.isNotBlank()) {
                                    AsyncImage(
                                        model = avatar,
                                        contentDescription = "Foto de perfil",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.AccountCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(32.dp),
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(14.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Cuenta",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        shape = CircleShape,
                                        color = if (ytAccount != null) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        }
                                    ) {
                                        Text(
                                            text = if (ytAccount != null) "YouTube" else "Local",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (ytAccount != null) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = ytAccount?.name ?: "Perfil local sin iniciar sesión",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Icon(
                                imageVector = if (accountExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (accountExpanded) "Contraer" else "Desplegar"
                            )
                        }

                        AnimatedVisibility(
                            visible = accountExpanded,
                            enter = expandVertically(),
                            exit = shrinkVertically()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            ) {
                                HorizontalDivider()
                                Spacer(modifier = Modifier.height(12.dp))

                                if (ytAccount == null) {
                                    Text(
                                        text = "Estás usando una cuenta local. Tus suscripciones, listas e historial se guardan únicamente en este dispositivo.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Button(
                                        onClick = { showYouTubeLogin = true },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Iniciar sesión con cuenta de YouTube")
                                    }
                                } else {
                                    Text(
                                        text = "Sesión conectada como ${ytAccount?.name}. Puedes alternar al modo local o cerrar sesión cuando quieras.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))

                                    SettingsToggleRow(
                                        title = "Usar cookies de sesión en YouTube",
                                        subtitle = "Permite acceder a contenido restringido de tu cuenta",
                                        checked = syncCookies,
                                        onCheckedChange = {
                                            syncCookies = it
                                            AppPreferences.setSyncAccountCookiesEnabled(context, it)
                                        }
                                    )

                                    Spacer(modifier = Modifier.height(8.dp))

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        OutlinedButton(
                                            onClick = { showYouTubeLogin = true },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Cambiar cuenta")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                CookieManager.getInstance().removeAllCookies(null)
                                                CookieManager.getInstance().flush()
                                                AppPreferences.clearYouTubeAccount(context)
                                                ytAccount = null
                                                Toast.makeText(context, "Sesión cerrada (Modo Local)", Toast.LENGTH_SHORT).show()
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Usar Local")
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))
                            }
                        }
                    }
                }
            }

            // 2. APARIENCIA Y PALETA DE COLORES
            item {
                SettingsSectionCard(title = "Apariencia y colores") {
                    Text(
                        text = "Modo de fondo",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = themeMode == mode,
                                onClick = { onChangeThemeMode(mode) },
                                label = { Text(mode.label) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "Paleta de colores (adaptada a claro y oscuro)",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        items(AppColorPalette.entries) { palette ->
                            val selected = !dynamicColor && colorPalette == palette
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        if (dynamicColor) onChangeDynamicColor(false)
                                        onChangeColorPalette(palette)
                                    }
                                    .padding(6.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                colors = listOf(palette.lightPreview, palette.darkPreview)
                                            )
                                        )
                                        .then(
                                            if (selected) {
                                                Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                            } else {
                                                Modifier
                                            }
                                        )
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.surface
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = palette.label.substringBefore(" "),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        SettingsToggleRow(
                            title = "Colores dinámicos del sistema (Material You)",
                            subtitle = "Usa los colores del fondo de pantalla en lugar de la paleta elegida",
                            checked = dynamicColor,
                            onCheckedChange = onChangeDynamicColor
                        )
                    }

                    SettingsToggleRow(
                        title = "Miniaturas en la notificación multimedia",
                        subtitle = "Muestra la portada del video en el panel de notificaciones",
                        checked = showMediaThumb,
                        onCheckedChange = {
                            showMediaThumb = it
                            AppPreferences.setBoolean(context, "show_thumbnail_key", it)
                        }
                    )
                }
            }

            // 3. VIDEO Y AUDIO (TODAS LAS OPCIONES DE NEWPIPE)
            item {
                SettingsSectionCard(title = "Video y audio") {
                    SettingsChoiceRow(
                        title = "Resolución predeterminada",
                        value = preferredQuality,
                        onClick = {
                            activeChoiceDialog = ChoiceDialogState(
                                title = "Resolución predeterminada",
                                options = listOf("1080p", "720p", "480p", "360p", "240p", "144p"),
                                current = preferredQuality,
                                onSelect = onChangePreferredQuality
                            )
                        }
                    )
                    SettingsChoiceRow(
                        title = "Resolución en datos móviles",
                        value = mobileQuality,
                        onClick = {
                            activeChoiceDialog = ChoiceDialogState(
                                title = "Resolución en datos móviles",
                                options = listOf("Igual que Wi-Fi", "720p", "480p", "360p", "240p", "144p"),
                                current = mobileQuality,
                                onSelect = {
                                    mobileQuality = it
                                    AppPreferences.setMobileQuality(context, it)
                                }
                            )
                        }
                    )
                    SettingsChoiceRow(
                        title = "Formato de video predeterminado",
                        value = videoFormat,
                        onClick = {
                            activeChoiceDialog = ChoiceDialogState(
                                title = "Formato de video",
                                options = listOf("MPEG_4", "WEBM", "3GPP"),
                                current = videoFormat,
                                onSelect = {
                                    videoFormat = it
                                    AppPreferences.setVideoFormat(context, it)
                                }
                            )
                        }
                    )
                    SettingsChoiceRow(
                        title = "Formato de audio predeterminado",
                        value = audioFormat,
                        onClick = {
                            activeChoiceDialog = ChoiceDialogState(
                                title = "Formato de audio",
                                options = listOf("M4A", "WEBM", "MP3"),
                                current = audioFormat,
                                onSelect = {
                                    audioFormat = it
                                    AppPreferences.setAudioFormat(context, it)
                                }
                            )
                        }
                    )
                    SettingsChoiceRow(
                        title = "Velocidad de reproducción por defecto",
                        value = playbackSpeed,
                        onClick = {
                            activeChoiceDialog = ChoiceDialogState(
                                title = "Velocidad por defecto",
                                options = listOf("0.5x", "0.75x", "1.0x", "1.25x", "1.5x", "1.75x", "2.0x"),
                                current = playbackSpeed,
                                onSelect = {
                                    playbackSpeed = it
                                    AppPreferences.setDefaultPlaybackSpeed(context, it)
                                }
                            )
                        }
                    )
                    SettingsChoiceRow(
                        title = "Orientación del reproductor",
                        value = orientation,
                        onClick = {
                            activeChoiceDialog = ChoiceDialogState(
                                title = "Orientación del reproductor",
                                options = listOf("Automática", "Horizontal", "Vertical"),
                                current = orientation,
                                onSelect = {
                                    orientation = it
                                    AppPreferences.setPlayerOrientation(context, it)
                                }
                            )
                        }
                    )

                    SettingsToggleRow(
                        title = "Reproducción automática",
                        subtitle = "Reproduce automáticamente el siguiente video relacionado",
                        checked = autoPlay,
                        onCheckedChange = {
                            autoPlay = it
                            AppPreferences.setBoolean(context, "auto_play_key", it)
                        }
                    )
                    SettingsToggleRow(
                        title = "Reanudar reproducción",
                        subtitle = "Continúa desde el último segundo reproducido",
                        checked = resumePlayback,
                        onCheckedChange = {
                            resumePlayback = it
                            AppPreferences.setBoolean(context, "resume_playback_key", it)
                        }
                    )
                    SettingsToggleRow(
                        title = "Reproducir en segundo plano al salir",
                        subtitle = "Pasa automáticamente a audio al minimizar la aplicación",
                        checked = autoBackgroundPlay,
                        onCheckedChange = {
                            autoBackgroundPlay = it
                            AppPreferences.setBoolean(context, "auto_background_play_key", it)
                        }
                    )
                    SettingsToggleRow(
                        title = "Controles gestuales en el reproductor",
                        subtitle = "Activa gestos verticales para volumen y brillo",
                        checked = gestureControls,
                        onCheckedChange = {
                            gestureControls = it
                            AppPreferences.setBoolean(context, "player_gesture_controls_key", it)
                        }
                    )
                    SettingsToggleRow(
                        title = "Gesto de brillo (lado izquierdo)",
                        subtitle = "Desliza verticalmente a la izquierda para ajustar el brillo",
                        checked = brightnessGesture,
                        onCheckedChange = {
                            brightnessGesture = it
                            AppPreferences.setBoolean(context, "bright_gesture_control_key", it)
                        }
                    )
                    SettingsToggleRow(
                        title = "Gesto de volumen (lado derecho)",
                        subtitle = "Desliza verticalmente a la derecha para ajustar el volumen",
                        checked = volumeGesture,
                        onCheckedChange = {
                            volumeGesture = it
                            AppPreferences.setBoolean(context, "volume_gesture_control_key", it)
                        }
                    )
                    SettingsToggleRow(
                        title = "Búsqueda rápida inexacta",
                        subtitle = "Acelera el salto al fotograma clave más cercano al adelantar",
                        checked = inexactSeek,
                        onCheckedChange = {
                            inexactSeek = it
                            AppPreferences.setBoolean(context, "use_inexact_seek_key", it)
                        }
                    )
                    SettingsToggleRow(
                        title = "Recordar tamaño y posición de ventana emergente",
                        subtitle = "Conserva la última ubicación del reproductor flotante",
                        checked = rememberPopupPos,
                        onCheckedChange = {
                            rememberPopupPos = it
                            AppPreferences.setBoolean(context, "popup_remember_size_pos_key", it)
                        }
                    )
                    SettingsToggleRow(
                        title = "Usar reproductor de video externo",
                        subtitle = "Abre los videos en una app externa como VLC o MPV",
                        checked = externalVideoPlayer,
                        onCheckedChange = {
                            externalVideoPlayer = it
                            AppPreferences.setBoolean(context, "use_external_video_player_key", it)
                        }
                    )
                    SettingsToggleRow(
                        title = "Usar reproductor de audio externo",
                        subtitle = "Envía las pistas de audio a un reproductor externo",
                        checked = externalAudioPlayer,
                        onCheckedChange = {
                            externalAudioPlayer = it
                            AppPreferences.setBoolean(context, "use_external_audio_player_key", it)
                        }
                    )
                }
            }

            // 4. DESCARGAS
            item {
                SettingsSectionCard(title = "Descargas") {
                    ListItem(
                        headlineContent = { Text("Gestor de archivos descargados") },
                        supportingContent = { Text("Carpeta Downloads/NewPipe • Abrir, compartir o borrar") },
                        modifier = Modifier.clickable { onOpenDownloads() }
                    )
                    SettingsChoiceRow(
                        title = "Hilos simultáneos por descarga",
                        value = "$downloadThreads hilos",
                        onClick = {
                            activeChoiceDialog = ChoiceDialogState(
                                title = "Hilos de descarga",
                                options = listOf("1", "2", "3", "4", "6", "8"),
                                current = downloadThreads.toString(),
                                onSelect = {
                                    val count = it.toIntOrNull() ?: 3
                                    downloadThreads = count
                                    AppPreferences.setDownloadThreads(context, count)
                                }
                            )
                        }
                    )
                    SettingsToggleRow(
                        title = "Descargar también con datos móviles",
                        subtitle = "Permite iniciar descargas sin estar conectado a Wi-Fi",
                        checked = wifiOnlyDownloads,
                        onCheckedChange = {
                            wifiOnlyDownloads = it
                            AppPreferences.setBoolean(context, "downloads_cross_network_key", it)
                        }
                    )
                    SettingsToggleRow(
                        title = "Preguntar siempre dónde guardar",
                        subtitle = "Muestra el selector de ruta antes de iniciar cada descarga",
                        checked = askWhereToDownload,
                        onCheckedChange = {
                            askWhereToDownload = it
                            AppPreferences.setBoolean(context, "ask_where_to_download_key", it)
                        }
                    )
                }
            }

            // 5. CONTENIDO
            item {
                SettingsSectionCard(title = "Contenido") {
                    SettingsChoiceRow(
                        title = "País de contenido predeterminado",
                        value = contentCountry,
                        onClick = {
                            activeChoiceDialog = ChoiceDialogState(
                                title = "País de contenido",
                                options = listOf("ES", "MX", "AR", "CO", "CL", "US", "GB", "FR", "DE", "JP"),
                                current = contentCountry,
                                onSelect = {
                                    contentCountry = it
                                    AppPreferences.setContentCountry(context, it)
                                }
                            )
                        }
                    )
                    SettingsChoiceRow(
                        title = "Idioma de contenido predeterminado",
                        value = contentLang,
                        onClick = {
                            activeChoiceDialog = ChoiceDialogState(
                                title = "Idioma de contenido",
                                options = listOf("es", "en", "pt", "fr", "de", "it", "ja"),
                                current = contentLang,
                                onSelect = {
                                    contentLang = it
                                    AppPreferences.setContentLanguage(context, it)
                                }
                            )
                        }
                    )
                    SettingsToggleRow(
                        title = "Mostrar contenido con restricción de edad",
                        subtitle = "Incluye videos marcados para mayores de 18 años",
                        checked = ageRestricted,
                        onCheckedChange = {
                            ageRestricted = it
                            AppPreferences.setBoolean(context, "show_age_restricted_content", it)
                        }
                    )
                    SettingsToggleRow(
                        title = "Mostrar comentarios",
                        subtitle = "Carga la sección de comentarios debajo del video",
                        checked = showComments,
                        onCheckedChange = {
                            showComments = it
                            AppPreferences.setBoolean(context, "show_comments_key", it)
                        }
                    )
                    SettingsToggleRow(
                        title = "Mostrar videos siguientes y relacionados",
                        subtitle = "Muestra recomendaciones debajo del reproductor",
                        checked = showRelated,
                        onCheckedChange = {
                            showRelated = it
                            AppPreferences.setBoolean(context, "show_next_and_similar_items_key", it)
                        }
                    )
                    SettingsToggleRow(
                        title = "Mostrar descripción del video",
                        subtitle = "Permite desplegar la descripción y metadatos del video",
                        checked = showDescription,
                        onCheckedChange = {
                            showDescription = it
                            AppPreferences.setBoolean(context, "show_description_key", it)
                        }
                    )
                    SettingsToggleRow(
                        title = "Mantener pulsado para añadir a la cola",
                        subtitle = "Habilita el menú contextual rápido en tarjetas de video",
                        checked = holdToAppend,
                        onCheckedChange = {
                            holdToAppend = it
                            AppPreferences.setBoolean(context, "show_hold_to_append_key", it)
                        }
                    )
                    SettingsToggleRow(
                        title = "Mostrar opción «Reproducir con Kodi»",
                        subtitle = "Añade envío directo a servidores multimedia Kore / Kodi",
                        checked = showKodi,
                        onCheckedChange = {
                            showKodi = it
                            AppPreferences.setBoolean(context, "show_play_with_kodi_key", it)
                        }
                    )
                }
            }

            // 6. HISTORIAL Y CACHÉ
            item {
                SettingsSectionCard(title = "Historial y caché") {
                    SettingsToggleRow(
                        title = "Guardar historial de reproducción",
                        subtitle = "Registra localmente los videos que ves",
                        checked = watchHistoryEnabled,
                        onCheckedChange = {
                            watchHistoryEnabled = it
                            AppPreferences.setBoolean(context, "enable_watch_history_key", it)
                        }
                    )
                    SettingsToggleRow(
                        title = "Guardar historial de búsqueda",
                        subtitle = "Recuerda tus búsquedas recientes en este dispositivo",
                        checked = searchHistoryEnabled,
                        onCheckedChange = {
                            searchHistoryEnabled = it
                            AppPreferences.setBoolean(context, "enable_search_history_key", it)
                        }
                    )
                    ListItem(
                        headlineContent = { Text("Borrar historial de reproducción") },
                        supportingContent = { Text("Elimina todos los videos vistos del historial local") },
                        modifier = Modifier.clickable {
                            scope.launch {
                                NewPipeRepository.clearWatchHistory(context)
                                Toast.makeText(context, "Historial de reproducción borrado", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                    ListItem(
                        headlineContent = { Text("Borrar historial de búsqueda") },
                        supportingContent = { Text("Elimina todas las consultas guardadas") },
                        modifier = Modifier.clickable {
                            scope.launch {
                                NewPipeRepository.clearSearchHistory(context)
                                Toast.makeText(context, "Historial de búsqueda borrado", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                    ListItem(
                        headlineContent = { Text("Limpiar caché de metadatos") },
                        supportingContent = { Text("Fuerza la recarga de enlaces y datos de videos") },
                        modifier = Modifier.clickable {
                            NewPipeRepository.clearCache()
                            Toast.makeText(context, "Caché limpiada", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }

            // 7. FEED Y ACTUALIZACIONES
            item {
                SettingsSectionCard(title = "Feed y actualizaciones") {
                    SettingsChoiceRow(
                        title = "Intervalo de actualización de «Para ti»",
                        value = refreshInterval.label,
                        onClick = {
                            activeChoiceDialog = ChoiceDialogState(
                                title = "Actualización automática del feed",
                                options = FeedRefreshInterval.entries.map { it.label },
                                current = refreshInterval.label,
                                onSelect = { chosen ->
                                    val selected = FeedRefreshInterval.entries.first { it.label == chosen }
                                    refreshInterval = selected
                                    AppPreferences.setFeedRefreshInterval(context, selected)
                                }
                            )
                        }
                    )
                    SettingsToggleRow(
                        title = "Buscar actualizaciones automáticamente",
                        subtitle = "Comprueba si hay nuevas versiones disponibles",
                        checked = autoUpdateEnabled,
                        onCheckedChange = {
                            autoUpdateEnabled = it
                            AppPreferences.setBoolean(context, "auto_update_enabled_key", it)
                        }
                    )
                }
            }

            // 8. ACERCA DE
            item {
                SettingsSectionCard(title = "Acerca de") {
                    ListItem(
                        headlineContent = { Text("BetterLookingNewPipe") },
                        supportingContent = { Text("Interfaz Material You • Basado en NewPipe (GNU GPLv3)") }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }

    val dialogState = activeChoiceDialog
    if (dialogState != null) {
        AlertDialog(
            onDismissRequest = { activeChoiceDialog = null },
            title = { Text(dialogState.title) },
            text = {
                Column {
                    dialogState.options.forEach { option ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    dialogState.onSelect(option)
                                    activeChoiceDialog = null
                                }
                                .padding(vertical = 8.dp)
                        ) {
                            RadioButton(
                                selected = option == dialogState.current,
                                onClick = {
                                    dialogState.onSelect(option)
                                    activeChoiceDialog = null
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(option)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { activeChoiceDialog = null }) {
                    Text("Cerrar")
                }
            }
        )
    }

    if (showYouTubeLogin) {
        YouTubeLoginDialog(
            onDismiss = { showYouTubeLogin = false },
            onAccountConnected = { profile ->
                AppPreferences.saveYouTubeAccount(context, profile)
                ytAccount = profile
                showYouTubeLogin = false
                Toast.makeText(context, "Conectado como ${profile.name}", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        tonalElevation = 1.dp,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(vertical = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        trailingContent = {
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        },
        modifier = Modifier.clickable { onCheckedChange(!checked) }
    )
}

@Composable
private fun SettingsChoiceRow(
    title: String,
    value: String,
    onClick: () -> Unit
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(value, color = MaterialTheme.colorScheme.primary) },
        modifier = Modifier.clickable { onClick() }
    )
}
