package org.schabi.newpipe.ui.screens

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Tune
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.schabi.newpipe.ui.data.ThemeMode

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
    onOpenAdvancedSettings: () -> Unit,
    onBack: () -> Unit
) {
    val qualityOptions = listOf("Auto", "360p", "720p", "1080p")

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
                    text = "Reproducción",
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
                    }
                }
            }

            item {
                Text(
                    text = "Motor de NewPipe",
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
                            supportingContent = { Text("Ver videos y audios descargados") },
                            leadingContent = { Icon(Icons.Default.Download, contentDescription = null) },
                            trailingContent = { Icon(Icons.Default.OpenInNew, contentDescription = null) },
                            modifier = Modifier.clickable { onOpenDownloads() }
                        )
                        ListItem(
                            headlineContent = { Text("Ajustes avanzados del motor") },
                            supportingContent = { Text("Importar/exportar base de datos, idioma de contenido, caché y proxy") },
                            leadingContent = { Icon(Icons.Default.Tune, contentDescription = null) },
                            trailingContent = { Icon(Icons.Default.OpenInNew, contentDescription = null) },
                            modifier = Modifier.clickable { onOpenAdvancedSettings() }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}
