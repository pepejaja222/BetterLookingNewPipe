package org.schabi.newpipe.ui.screens

import android.content.Context
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.BuildConfig
import org.schabi.newpipe.ui.data.AppPreferences
import org.schabi.newpipe.ui.data.FeedRefreshInterval
import org.schabi.newpipe.ui.data.ThemeMode
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    themeMode: ThemeMode,
    dynamicColor: Boolean,
    preferredQuality: String,
    onChangeThemeMode: (ThemeMode) -> Unit,
    onChangeDynamicColor: (Boolean) -> Unit,
    onChangePreferredQuality: (String) -> Unit,
    onOpenDownloads: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { PreferenceManager.getDefaultSharedPreferences(context) }

    val qualityOptions = listOf("Auto", "360p", "720p", "1080p")
    val countries = listOf(
        "ES" to "España",
        "MX" to "México",
        "AR" to "Argentina",
        "CO" to "Colombia",
        "US" to "EE. UU."
    )
    val languages = listOf(
        "es" to "Español",
        "en" to "Inglés",
        "pt" to "Portugués"
    )

    var selectedCountry by remember {
        mutableStateOf(prefs.getString("content_country", "ES") ?: "ES")
    }
    var selectedLanguage by remember {
        mutableStateOf(prefs.getString("content_language", "es") ?: "es")
    }
    var refreshInterval by remember {
        mutableStateOf(AppPreferences.getFeedRefreshInterval(context))
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val ok = exportDatabaseBackup(context, uri)
                Toast.makeText(
                    context,
                    if (ok) "Copia de seguridad guardada" else "No se pudo exportar la copia",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val ok = importDatabaseBackup(context, uri)
                Toast.makeText(
                    context,
                    if (ok) "Copia restaurada. Reinicia la app para ver los cambios." else "Archivo de respaldo no válido",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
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

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Apariencia",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    tonalElevation = 2.dp,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Tema", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = themeMode == mode,
                                    onClick = { onChangeThemeMode(mode) },
                                    label = { Text(mode.label) }
                                )
                            }
                        }

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Spacer(modifier = Modifier.height(12.dp))
                            ListItem(
                                headlineContent = { Text("Colores dinámicos (Material You)") },
                                supportingContent = { Text("Adapta la app a los colores de tu fondo de pantalla") },
                                trailingContent = {
                                    Switch(
                                        checked = dynamicColor,
                                        onCheckedChange = onChangeDynamicColor
                                    )
                                }
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    text = "Reproducción y contenido",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    tonalElevation = 2.dp,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Actualización del feed \"Para ti\"", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            FeedRefreshInterval.entries.forEach { interval ->
                                FilterChip(
                                    selected = refreshInterval == interval,
                                    onClick = {
                                        refreshInterval = interval
                                        AppPreferences.setFeedRefreshInterval(context, interval)
                                    },
                                    label = { Text(interval.label) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        Text("Calidad predeterminada", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            qualityOptions.forEach { quality ->
                                FilterChip(
                                    selected = preferredQuality == quality,
                                    onClick = { onChangePreferredQuality(quality) },
                                    label = { Text(quality) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        Text("País de tendencias", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            countries.forEach { (code, label) ->
                                FilterChip(
                                    selected = selectedCountry == code,
                                    onClick = {
                                        selectedCountry = code
                                        prefs.edit().putString("content_country", code).apply()
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        Text("Idioma de contenido", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            languages.forEach { (code, label) ->
                                FilterChip(
                                    selected = selectedLanguage == code,
                                    onClick = {
                                        selectedLanguage = code
                                        prefs.edit().putString("content_language", code).apply()
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "Descargas y copia de seguridad",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    tonalElevation = 2.dp,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        ListItem(
                            headlineContent = { Text("Gestor de descargas") },
                            supportingContent = { Text("Ver y reproducir videos y audios guardados") },
                            leadingContent = { Icon(Icons.Default.Download, contentDescription = null) },
                            modifier = Modifier.clickable { onOpenDownloads() }
                        )
                        ListItem(
                            headlineContent = { Text("Exportar copia de seguridad") },
                            supportingContent = { Text("Guardar suscripciones, historial y listas en un .zip") },
                            leadingContent = { Icon(Icons.Default.Backup, contentDescription = null) },
                            modifier = Modifier.clickable {
                                exportLauncher.launch("NewPipeData-Backup.zip")
                            }
                        )
                        ListItem(
                            headlineContent = { Text("Importar copia de seguridad") },
                            supportingContent = { Text("Restaurar suscripciones e historial desde un .zip") },
                            leadingContent = { Icon(Icons.Default.Restore, contentDescription = null) },
                            modifier = Modifier.clickable {
                                importLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                            }
                        )
                    }
                }
            }

            item {
                Text(
                    text = "Información",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    tonalElevation = 2.dp,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ListItem(
                        headlineContent = { Text("NewPipe Material 3") },
                        supportingContent = { Text("Versión ${BuildConfig.VERSION_NAME} • Interfaz Jetpack Compose") },
                        leadingContent = { Icon(Icons.Default.Info, contentDescription = null) }
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

private suspend fun exportDatabaseBackup(context: Context, targetUri: Uri): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
            val dbFile = context.getDatabasePath("newpipe.db")
            context.contentResolver.openOutputStream(targetUri)?.use { out ->
                ZipOutputStream(out).use { zip ->
                    if (dbFile.exists()) {
                        zip.putNextEntry(ZipEntry("newpipe.db"))
                        dbFile.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
            }
            true
        }.getOrDefault(false)
    }

private suspend fun importDatabaseBackup(context: Context, sourceUri: Uri): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
            val dbFile = context.getDatabasePath("newpipe.db")
            var restored = false
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                ZipInputStream(input).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        if (entry.name.endsWith("newpipe.db")) {
                            dbFile.parentFile?.mkdirs()
                            dbFile.outputStream().use { zip.copyTo(it) }
                            File(dbFile.path + "-wal").delete()
                            File(dbFile.path + "-shm").delete()
                            restored = true
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
            }
            restored
        }.getOrDefault(false)
    }
