package de.lennart.embyfuse.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.lennart.embyfuse.container
import de.lennart.embyfuse.data.BaseItem
import kotlinx.coroutines.delay

private val historyJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; coerceInputValues = true }
private val historySer = kotlinx.serialization.builtins.ListSerializer(BaseItem.serializer())

private fun loadHistory(sp: android.content.SharedPreferences): List<BaseItem> =
    runCatching { historyJson.decodeFromString(historySer, sp.getString("items", "[]") ?: "[]") }.getOrDefault(emptyList())

private fun saveHistory(sp: android.content.SharedPreferences, list: List<BaseItem>) {
    sp.edit().putString("items", historyJson.encodeToString(historySer, list)).apply()
}

@Composable
fun SearchScreen(onOpen: (BaseItem) -> Unit) {
    val ctx = LocalContext.current
    val c = ctx.container
    val sp = remember { ctx.getSharedPreferences("search_history", android.content.Context.MODE_PRIVATE) }
    var history by remember { mutableStateOf(loadHistory(sp)) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<BaseItem>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(query) {
        if (query.isBlank()) { results = emptyList(); return@LaunchedEffect }
        delay(400)
        busy = true; error = null
        try {
            results = c.api.items(types = "Movie,Series", search = query.trim(), limit = 60).items
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message
        }
        busy = false
    }

    val showHistory = query.isBlank() && history.isNotEmpty()
    val shown = if (query.isBlank()) history else results
    val ins = LocalTabInsets.current
    Column(Modifier.fillMaxSize().padding(top = ins.calculateTopPadding())) {
        OutlinedTextField(
            query, { query = it }, singleLine = true,
            placeholder = { Text("Filme und Serien suchen") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
        if (showHistory) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Zuletzt angesehen", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton({ history = emptyList(); saveHistory(sp, emptyList()) }) { Text("Löschen") }
        }
        error?.let { Text("Fehler: $it", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp)) }
        Box(Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(110.dp), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 16.dp + ins.calculateBottomPadding()),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(shown, key = { it.id }) {
                    PosterCard(it, Modifier.fillMaxWidth().animateItem(), onClick = {
                        history = (listOf(it) + history.filter { h -> h.id != it.id }).take(24).also { l -> saveHistory(sp, l) }
                        onOpen(it)
                    })
                }
            }
            if (busy) CircularProgressIndicator(Modifier.align(Alignment.TopCenter), color = Accent)
            if (!busy && results.isEmpty() && query.isNotBlank()) Text(
                "Keine Ergebnisse", Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
