package de.lennart.embyfuse.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.lennart.embyfuse.container
import de.lennart.embyfuse.data.BaseItem

private val sorts = listOf(
    "Name" to ("SortName" to "Ascending"),
    "Zuletzt hinzugefügt" to ("DateCreated" to "Descending"),
    "Erscheinungsjahr" to ("PremiereDate" to "Descending"),
    "Bewertung" to ("CommunityRating" to "Descending"),
)

@Composable
fun LibraryScreen(
    parentId: String,
    title: String,
    types: String?,
    onBack: () -> Unit,
    onOpen: (BaseItem) -> Unit,
) {
    val c = LocalContext.current.container
    var sortIdx by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    val items = remember(sortIdx) { mutableStateListOf<BaseItem>() }
    var total by remember(sortIdx) { mutableIntStateOf(Int.MAX_VALUE) }
    var loading by remember(sortIdx) { mutableStateOf(false) }
    var error by remember(sortIdx) { mutableStateOf<String?>(null) }
    val gridState: LazyGridState = rememberLazyGridState()

    suspend fun loadMore() {
        if (loading || items.size >= total) return
        loading = true
        try {
            val (by, order) = sorts[sortIdx].second
            val res = c.api.items(
                parentId = parentId, types = types, recursive = types != null,
                sortBy = by, sortOrder = order, start = items.size,
            )
            total = res.total
            items.addAll(res.items)
            if (res.items.isEmpty()) total = items.size
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message
            total = items.size
        }
        loading = false
    }

    LaunchedEffect(sortIdx) { loadMore() }
    LaunchedEffect(sortIdx, gridState) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last -> if (last >= items.size - 12) loadMore() }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") }
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Sortieren") }
                DropdownMenu(menu, { menu = false }) {
                    sorts.forEachIndexed { i, (label, _) ->
                        DropdownMenuItem(
                            text = { Text(if (i == sortIdx) "• $label" else label) },
                            onClick = { menu = false; sortIdx = i },
                        )
                    }
                }
            }
        }
        error?.let { Text("Fehler: $it", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(110.dp), state = gridState,
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(items, key = { it.id }) { PosterCard(it, Modifier.fillMaxWidth().animateItem(), onClick = { onOpen(it) }) }
        }
        if (loading && items.isEmpty()) Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) {
            CircularProgressIndicator(color = Accent)
        }
    }
}
