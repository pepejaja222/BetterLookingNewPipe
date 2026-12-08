package org.schabi.newpipe.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay
import org.schabi.newpipe.ui.data.NewPipeRepository

@Composable
fun LiveSearchSuggestions(
    query: String,
    onSelectSuggestion: (String) -> Unit,
    onInsertSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }

    // Cancela automáticamente la búsqueda previa si sigues escribiendo antes de 160 ms
    LaunchedEffect(query) {
        val clean = query.trim()
        if (clean.length < 2) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(160L)
        suggestions = NewPipeRepository.getSearchSuggestions(clean)
    }

    if (suggestions.isNotEmpty()) {
        LazyColumn(modifier = modifier.fillMaxWidth()) {
            items(suggestions, key = { it }) { suggestion ->
                ListItem(
                    headlineContent = { Text(suggestion) },
                    leadingContent = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingContent = {
                        IconButton(onClick = { onInsertSuggestion(suggestion) }) {
                            Icon(Icons.Default.NorthWest, contentDescription = "Completar texto")
                        }
                    },
                    modifier = Modifier.clickable { onSelectSuggestion(suggestion) }
                )
                HorizontalDivider()
            }
        }
    }
}
