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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SmartDisplay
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import org.schabi.newpipe.ui.components.SafeOutlinedTextField
import org.schabi.newpipe.ui.components.YouTubeLoginDialog
import org.schabi.newpipe.ui.data.AppPreferences
import org.schabi.newpipe.ui.data.FeedRefreshInterval
import org.schabi.newpipe.ui.data.MediaCacheManager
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
    shortsEnabled: Boolean,
    shortsTabVisible: Boolean,
    onChangeThemeMode: (ThemeMode) -> Unit,
    onChangeDynamicColor: (Boolean) -> Unit,
    onChangeColorPalette: (AppColorPalette) -> Unit,
    onChangePreferredQuality: (String) -> Unit,
    onChangeShortsEnabled: (Boolean) -> Unit,
    onChangeShortsTabVisible: (Boolean) -> Unit,
    onAccountChanged: () -> Unit,
    onOpenDownloads: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var filterQuery by remember { mutableStateOf("") }
    fun matchesFilter(vararg texts: String): Boolean {
        if (filterQuery.isBlank()) return true
        val q = filterQuery.trim()
        return texts.any { it.contains(q, ignoreCase = true) }
    }

    // Estado del cuadro desplegable "Cuenta"
    var accountExpanded by remember { mutableStateOf(false) }
    var ytAccount by remember { mutableStateOf(AppPreferences.getYouTubeAccount(context)) }
    var syncCookies by remember { mutableStateOf(AppPreferences.isSyncAccountCookiesEnabled(context)) }
    var showYouTubeLogin by remember { mutableStateOf(false) }

    // Estados de preferencias de NewPipe
    var feedGridColumns by remember { mutableIntStateOf(AppPreferences.getFeedGridColumns(context)) }
    var personalizedFeed by remember { mutableStateOf(AppPreferences.isPersonalizedFeedEnabled(context)) }
    var imageCacheLimitMb by remember { mutableIntStateOf(AppPreferences.getImageCacheSizeMb(context)) }
    var videoCacheLimitMb by remember { mutableIntStateOf(AppPreferences.getVideoCacheSizeMb(context)) }
    var imageCacheUsageBytes by remember { mutableLongStateOf(0L) }
    var videoCacheUsageBytes by remember { mutableLongStateOf(0L) }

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
    var shortsAutoAdvance by remember { mutableStateOf(AppPreferences.isShortsAutoAdvanceEnabled(context)) }
    var showMediaThumb by remember { mutableStateOf(AppPreferences.getBoolean(context, "show_thumbnail_key", true)) }
    var externalVideoPlayer by remember { mutableStateOf(AppPreferences.getBoolean(context, "use_external_video_player_key", false)) }
    var externalAudioPlayer by remember { mutableStateOf(AppPreferences.getBoolean(context, "use_external_audio_player_key", false)) }
    var autoPlay by remember { mutableStateOf(AppPreferences.getBoolean(context, "auto_play_key", true)) }
    var resumePlayback by remember { mutableStateOf(AppPreferences.getBoolean(context, "resume_playback_key", true)) }
    var gestureControls by remember { mutableStateOf(AppPreferences.isPlayerGesturesEnabled(context)) }
    var brightnessGesture by remember { mutableStateOf(AppPreferences.getBoolean(context, "bright_gesture_control_key", true)) }
    var volumeGesture by remember { mutableStateOf(AppPreferences.getBoolean(context, "volume_gesture_control_key", true)) }
    var inexactSeek by remember { mutableStateOf(AppPreferences.getBoolean(context, "use_inexact_seek_key", true)) }
    var autoBackgroundPlay by remember { mutableStateOf(AppPreferences.getBoolean(context, "auto_background_play_key", false)) }
    var mobileDownloads by remember { mutableStateOf(AppPreferences.getBoolean(context, "downloads_cross_network_key", false)) }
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

    fun refreshCacheUsage() {
        scope.launch {
            imageCacheUsageBytes = MediaCacheManager.getImageCacheUsageBytes(context)
            videoCacheUsageBytes = MediaCacheManager.getVideoCacheUsageBytes(context)
        }
    }

    LaunchedEffect(Unit) {
        refreshCacheUsage()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Ajustes") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atrás")
                }
            }
        )

        SafeOutlinedTextField(
            value = filterQuery,
            onValueChange = { filterQuery = it },
            placeholder = "Buscar ajuste...",
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (filterQuery.isNotEmpty()) {
                    IconButton(onClick = { filterQuery = "" }) {
                        Icon(Icons.Default.Close, contentDescription = "Limpiar")
                    }
                }
            },
            singleLine = true,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        )

        Spacer(modifier = Modifier.height(6.dp))

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. CUADRO DESPLEGABLE "CUENTA"
            if (matchesFilter("cuenta", "google", "youtube", "local", "sesión", "perfil")) {
                item {
                    ElevatedCard(
                        shape = RoundedCornerShape(22.dp),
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
                                        .size(52.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AccountCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(32.dp),
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    val avatar = ytAccount?.avatarUrl.orEmpty()
                                        .ifBlank { AppPreferences.getYouTubeAccountAvatarUrl(context) }
                                    if (avatar.isNotBlank()) {
                                        AsyncImage(
                                            model = avatar,
                                            contentDescription = "Foto de perfil",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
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
                                        text = ytAccount?.name?.ifBlank { "Cuenta de Google" }
                                            ?: "Cuenta local en este dispositivo",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    val email = ytAccount?.email.orEmpty()
                                        .ifBlank { AppPreferences.getYouTubeAccountHandle(context) }
                                    if (email.isNotBlank()) {
                                        Text(
                                            text = email,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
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
                                            text = "Modo Local activo: tus suscripciones, historial y listas son privados y no salen de tu teléfono.",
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
                                            Text("Iniciar sesión con cuenta de Google")
                                        }
                                    } else {
                                        Text(
                                            text = "Toda la aplicación (recomendaciones de Para ti, suscripciones, Shorts y votos) usa tu cuenta de Google.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(modifier = Modifier.height(10.dp))

                                        SettingsToggleRow(
                                            title = "Sincronizar feeds y acciones con Google",
                                            subtitle = "Usa tus recomendaciones, suscripciones y Me gusta de YouTube",
                                            checked = syncCookies,
                                            onCheckedChange = {
                                                syncCookies = it
                                                AppPreferences.setSyncAccountCookiesEnabled(context, it)
                                                onAccountChanged()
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
                                                    onAccountChanged()
                                                    Toast.makeText(context, "Cambiado a cuenta Local", Toast.LENGTH_SHORT).show()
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
            }

            // 2. APARIENCIA Y PALETA DE COLORES
            if (matchesFilter("apariencia", "tema", "color", "oscuro", "claro", "paleta", "dinámicos", "tamaño", "miniaturas", "feed", "columnas")) {
                item {
                    SettingsSectionCard(
                        title = "Apariencia y colores",
                        icon = Icons.Default.Palette
                    ) {
                        Text(
                            text = "Tema de fondo",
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
                            text = "Tamaño de miniaturas en el feed",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        ) {
                            listOf(
                                1 to "Grande (1)",
                                2 to "Mediano (2)",
                                3 to "Compacto (3)"
                            ).forEach { (cols, label) ->
                                FilterChip(
                                    selected = feedGridColumns == cols,
                                    onClick = {
                                        feedGridColumns = cols
                                        AppPreferences.setFeedGridColumns(context, cols)
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "Paleta de colores (se adapta a modo claro y oscuro)",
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
                                title = "Colores dinámicos Material You",
                                subtitle = "Toma los colores del fondo de pantalla del sistema",
                                checked = dynamicColor,
                                onCheckedChange = onChangeDynamicColor
                            )
                        }

                        SettingsToggleRow(
                            title = "Miniaturas en la notificación",
                            subtitle = "Muestra la portada del video en el control multimedia",
                            checked = showMediaThumb,
                            onCheckedChange = {
                                showMediaThumb = it
                                AppPreferences.setBoolean(context, "show_thumbnail_key", it)
                            }
                        )
                    }
                }
            }

            // 3. SHORTS Y NAVEGACIÓN
            if (matchesFilter("shorts", "barra", "pestaña", "ocultar", "desactivar")) {
                item {
                    SettingsSectionCard(
                        title = "Shorts y barra inferior",
                        icon = Icons.Default.SmartDisplay
                    ) {
                        SettingsToggleRow(
                            title = "Activar Shorts en la aplicación",
                            subtitle = "Si lo desactivas, se ocultan los Shorts de toda la app (feeds, búsquedas y barra)",
                            checked = shortsEnabled,
                            onCheckedChange = {
                                onChangeShortsEnabled(it)
                                onAccountChanged()
                            }
                        )
                        if (shortsEnabled) {
                            SettingsToggleRow(
                                title = "Mostrar apartado Shorts en la barra inferior",
                                subtitle = "Muestra el acceso directo de Shorts junto a Para ti y Suscripciones",
                                checked = shortsTabVisible,
                                onCheckedChange = onChangeShortsTabVisible
                            )
                            SettingsToggleRow(
                                title = "Avance automático en Shorts",
                                subtitle = "Pasa al siguiente Short al terminar el actual",
                                checked = shortsAutoAdvance,
                                onCheckedChange = {
                                    shortsAutoAdvance = it
                                    AppPreferences.setShortsAutoAdvanceEnabled(context, it)
                                }
                            )
                        }
                    }
                }
            }

            // 4. REPRODUCCIÓN DE VIDEO Y AUDIO
            if (matchesFilter("reproducción", "video", "audio", "calidad", "resolución", "velocidad", "gestos", "segundo plano", "externo")) {
                item {
                    SettingsSectionCard(
                        title = "Reproducción de video y audio",
                        icon = Icons.Default.PlayCircleOutline
                    ) {
                        SettingsChoiceRow(
                            title = "Resolución predeterminada (Wi-Fi)",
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
                            subtitle = "Reproduce el siguiente video relacionado al finalizar",
                            checked = autoPlay,
                            onCheckedChange = {
                                autoPlay = it
                                AppPreferences.setBoolean(context, "auto_play_key", it)
                            }
                        )
                        SettingsToggleRow(
                            title = "Reanudar reproducción",
                            subtitle = "Continúa desde el último segundo guardado",
                            checked = resumePlayback,
                            onCheckedChange = {
                                resumePlayback = it
                                AppPreferences.setBoolean(context, "resume_playback_key", it)
                            }
                        )
                        SettingsToggleRow(
                            title = "Reproducir en segundo plano al salir",
                            subtitle = "Continúa escuchando el audio al minimizar la aplicación",
                            checked = autoBackgroundPlay,
                            onCheckedChange = {
                                autoBackgroundPlay = it
                                AppPreferences.setBoolean(context, "auto_background_play_key", it)
                            }
                        )
                        SettingsToggleRow(
                            title = "Controles gestuales en pantalla",
                            subtitle = "Permite deslizar verticalmente para brillo y volumen",
                            checked = gestureControls,
                            onCheckedChange = {
                                gestureControls = it
                                AppPreferences.setPlayerGesturesEnabled(context, it)
                                AppPreferences.setBoolean(context, "player_gesture_controls_key", it)
                            }
                        )
                        SettingsToggleRow(
                            title = "Gesto de brillo (izquierda)",
                            subtitle = "Desliza en el lado izquierdo del video para ajustar brillo",
                            checked = brightnessGesture,
                            onCheckedChange = {
                                brightnessGesture = it
                                AppPreferences.setBoolean(context, "bright_gesture_control_key", it)
                            }
                        )
                        SettingsToggleRow(
                            title = "Gesto de volumen (derecha)",
                            subtitle = "Desliza en el lado derecho del video para ajustar volumen",
                            checked = volumeGesture,
                            onCheckedChange = {
                                volumeGesture = it
                                AppPreferences.setBoolean(context, "volume_gesture_control_key", it)
                            }
                        )
                        SettingsToggleRow(
                            title = "Búsqueda rápida inexacta",
                            subtitle = "Salta al fotograma clave más cercano al adelantar",
                            checked = inexactSeek,
                            onCheckedChange = {
                                inexactSeek = it
                                AppPreferences.setBoolean(context, "use_inexact_seek_key", it)
                            }
                        )
                        SettingsToggleRow(
                            title = "Usar reproductor de video externo",
                            subtitle = "Abre los videos en apps externas como VLC o MPV",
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
            }

            // 5. FEED, CONTENIDO Y REGIÓN
            if (matchesFilter("contenido", "feed", "personalizado", "recomendaciones", "país", "idioma", "comentarios", "relacionados", "edad", "kodi", "actualizaciones", "tamaño", "miniaturas", "columnas")) {
                item {
                    SettingsSectionCard(
                        title = "Feed, contenido y región",
                        icon = Icons.Default.Explore
                    ) {
                        SettingsToggleRow(
                            title = "Recomendaciones personalizadas en «Para ti»",
                            subtitle = "Adapta el feed a tus suscripciones, historial o cuenta de Google",
                            checked = personalizedFeed,
                            onCheckedChange = {
                                personalizedFeed = it
                                AppPreferences.setPersonalizedFeedEnabled(context, it)
                                onAccountChanged()
                            }
                        )
                        SettingsChoiceRow(
                            title = "Actualización automática de «Para ti»",
                            value = refreshInterval.label,
                            onClick = {
                                activeChoiceDialog = ChoiceDialogState(
                                    title = "Intervalo de actualización",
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
                            subtitle = "Muestra sugerencias debajo del reproductor",
                            checked = showRelated,
                            onCheckedChange = {
                                showRelated = it
                                AppPreferences.setBoolean(context, "show_next_and_similar_items_key", it)
                            }
                        )
                        SettingsToggleRow(
                            title = "Mostrar descripción del video",
                            subtitle = "Permite desplegar la descripción completa",
                            checked = showDescription,
                            onCheckedChange = {
                                showDescription = it
                                AppPreferences.setBoolean(context, "show_description_key", it)
                            }
                        )
                        SettingsToggleRow(
                            title = "Contenido con restricción de edad",
                            subtitle = "Incluye videos marcados para mayores de 18 años",
                            checked = ageRestricted,
                            onCheckedChange = {
                                ageRestricted = it
                                AppPreferences.setBoolean(context, "show_age_restricted_content", it)
                            }
                        )
                        SettingsToggleRow(
                            title = "Mantener pulsado para opciones rápidas",
                            subtitle = "Habilita el menú contextual al mantener pulsada una tarjeta",
                            checked = holdToAppend,
                            onCheckedChange = {
                                holdToAppend = it
                                AppPreferences.setBoolean(context, "show_hold_to_append_key", it)
                            }
                        )
                        SettingsToggleRow(
                            title = "Mostrar opción «Reproducir con Kodi»",
                            subtitle = "Añade envío directo a Kore / Kodi",
                            checked = showKodi,
                            onCheckedChange = {
                                showKodi = it
                                AppPreferences.setBoolean(context, "show_play_with_kodi_key", it)
                            }
                        )
                        SettingsToggleRow(
                            title = "Buscar actualizaciones automáticamente",
                            subtitle = "Comprueba nuevas versiones de la aplicación",
                            checked = autoUpdateEnabled,
                            onCheckedChange = {
                                autoUpdateEnabled = it
                                AppPreferences.setBoolean(context, "auto_update_enabled_key", it)
                            }
                        )
                    }
                }
            }

            // 6. DESCARGAS Y ALMACENAMIENTO
            if (matchesFilter("descargas", "almacenamiento", "hilos", "carpeta", "datos móviles")) {
                item {
                    SettingsSectionCard(
                        title = "Descargas y almacenamiento",
                        icon = Icons.Default.Download
                    ) {
                        ListItem(
                            headlineContent = { Text("Abrir gestor de descargas") },
                            supportingContent = { Text("Carpeta Downloads/NewPipe • Reproducir, compartir o borrar") },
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
                            subtitle = "Permite iniciar descargas sin conexión Wi-Fi",
                            checked = mobileDownloads,
                            onCheckedChange = {
                                mobileDownloads = it
                                AppPreferences.setBoolean(context, "downloads_cross_network_key", it)
                            }
                        )
                        SettingsToggleRow(
                            title = "Preguntar siempre dónde guardar",
                            subtitle = "Pide confirmar ruta antes de iniciar la descarga",
                            checked = askWhereToDownload,
                            onCheckedChange = {
                                askWhereToDownload = it
                                AppPreferences.setBoolean(context, "ask_where_to_download_key", it)
                            }
                        )
                    }
                }
            }

            // 7. PRIVACIDAD, HISTORIAL Y CACHÉ
            if (matchesFilter("privacidad", "historial", "caché", "borrar", "limpiar", "imágenes", "video", "disco")) {
                item {
                    SettingsSectionCard(
                        title = "Privacidad, historial y caché",
                        icon = Icons.Default.History
                    ) {
                        SettingsToggleRow(
                            title = "Guardar historial de reproducción",
                            subtitle = "Registra localmente los videos reproducidos",
                            checked = watchHistoryEnabled,
                            onCheckedChange = {
                                watchHistoryEnabled = it
                                AppPreferences.setBoolean(context, "enable_watch_history_key", it)
                            }
                        )
                        SettingsToggleRow(
                            title = "Guardar historial de búsqueda",
                            subtitle = "Recuerda tus búsquedas recientes",
                            checked = searchHistoryEnabled,
                            onCheckedChange = {
                                searchHistoryEnabled = it
                                AppPreferences.setBoolean(context, "enable_search_history_key", it)
                            }
                        )
                        SettingsChoiceRow(
                            title = "Límite de caché de imágenes",
                            value = if (imageCacheLimitMb == 0) {
                                "Desactivada"
                            } else {
                                "$imageCacheLimitMb MB (En uso: ${MediaCacheManager.formatSize(imageCacheUsageBytes)})"
                            },
                            onClick = {
                                val options = listOf("0 MB (Desactivada)", "50 MB", "150 MB", "300 MB", "500 MB")
                                val currentLabel = if (imageCacheLimitMb == 0) "0 MB (Desactivada)" else "$imageCacheLimitMb MB"
                                activeChoiceDialog = ChoiceDialogState(
                                    title = "Caché de imágenes",
                                    options = options,
                                    current = currentLabel,
                                    onSelect = { chosen ->
                                        val mb = chosen.substringBefore(" ").toIntOrNull() ?: 150
                                        imageCacheLimitMb = mb
                                        AppPreferences.setImageCacheSizeMb(context, mb)
                                        MediaCacheManager.applyImageCacheConfig(context)
                                        refreshCacheUsage()
                                    }
                                )
                            }
                        )
                        SettingsChoiceRow(
                            title = "Límite de caché de vídeo y Shorts",
                            value = if (videoCacheLimitMb == 0) {
                                "Desactivada"
                            } else {
                                "$videoCacheLimitMb MB (En uso: ${MediaCacheManager.formatSize(videoCacheUsageBytes)})"
                            },
                            onClick = {
                                val options = listOf("0 MB (Desactivada)", "256 MB", "512 MB", "1024 MB", "2048 MB")
                                val currentLabel = if (videoCacheLimitMb == 0) "0 MB (Desactivada)" else "$videoCacheLimitMb MB"
                                activeChoiceDialog = ChoiceDialogState(
                                    title = "Caché de vídeo y Shorts",
                                    options = options,
                                    current = currentLabel,
                                    onSelect = { chosen ->
                                        val mb = chosen.substringBefore(" ").toIntOrNull() ?: 512
                                        videoCacheLimitMb = mb
                                        AppPreferences.setVideoCacheSizeMb(context, mb)
                                        MediaCacheManager.getOrCreateVideoCache(context)
                                        refreshCacheUsage()
                                    }
                                )
                            }
                        )
                        ListItem(
                            headlineContent = { Text("Limpiar caché de imágenes") },
                            supportingContent = { Text("Ocupado: ${MediaCacheManager.formatSize(imageCacheUsageBytes)}") },
                            modifier = Modifier.clickable {
                                scope.launch {
                                    MediaCacheManager.clearImageCache(context)
                                    refreshCacheUsage()
                                    Toast.makeText(context, "Caché de imágenes borrada", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                        ListItem(
                            headlineContent = { Text("Limpiar caché de vídeo y Shorts") },
                            supportingContent = { Text("Ocupado: ${MediaCacheManager.formatSize(videoCacheUsageBytes)}") },
                            modifier = Modifier.clickable {
                                scope.launch {
                                    MediaCacheManager.clearVideoCache(context)
                                    refreshCacheUsage()
                                    Toast.makeText(context, "Caché de vídeo borrada", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                        ListItem(
                            headlineContent = { Text("Borrar historial de reproducción") },
                            supportingContent = { Text("Elimina todos los videos vistos del historial") },
                            modifier = Modifier.clickable {
                                scope.launch {
                                    NewPipeRepository.clearWatchHistory(context)
                                    Toast.makeText(context, "Historial de reproducción borrado", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                        ListItem(
                            headlineContent = { Text("Borrar historial de búsqueda") },
                            supportingContent = { Text("Elimina todas las búsquedas guardadas") },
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
                                scope.launch {
                                    MediaCacheManager.clearMetadataCache()
                                    Toast.makeText(context, "Caché de metadatos limpiada", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                }
            }

            // 8. ACERCA DE
            if (matchesFilter("acerca", "versión", "licencia", "newpipe")) {
                item {
                    SettingsSectionCard(
                        title = "Acerca de",
                        icon = Icons.Default.Info
                    ) {
                        ListItem(
                            headlineContent = { Text("BetterLookingNewPipe") },
                            supportingContent = { Text("Interfaz Material You • Basado en NewPipe (GNU GPLv3)") }
                        )
                    }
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
                onAccountChanged()
                Toast.makeText(context, "Conectado como ${profile.name}", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Surface(
        tonalElevation = 1.dp,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(vertical = 12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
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
