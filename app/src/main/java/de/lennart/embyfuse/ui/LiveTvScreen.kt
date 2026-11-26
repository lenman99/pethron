package de.lennart.embyfuse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import de.lennart.embyfuse.container
import de.lennart.embyfuse.data.BaseItem
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val clock = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())

private fun instant(s: String?): Instant? = s?.let { runCatching { Instant.parse(it) }.getOrNull() }

private fun programProgress(p: BaseItem): Float {
    val a = instant(p.startDate) ?: return 0f
    val b = instant(p.endDate) ?: return 0f
    val total = (b.epochSecond - a.epochSecond).toFloat()
    if (total <= 0) return 0f
    return ((Instant.now().epochSecond - a.epochSecond) / total).coerceIn(0f, 1f)
}

private fun programTime(p: BaseItem): String {
    val a = instant(p.startDate) ?: return ""
    val b = instant(p.endDate) ?: return clock.format(a)
    return "${clock.format(a)} – ${clock.format(b)}"
}

private class LiveData(
    val channels: List<BaseItem>,
    val tags: Map<String, List<String>>,
    val categories: List<Pair<String, Set<String>>>,
)

private val categoryFilters = listOf(
    "IsMovie" to "Film", "IsSeries" to "Serien", "IsNews" to "Nachrichten", "IsKids" to "Kinder", "IsSports" to "Sport",
)

@Composable
fun LiveTvScreen(onPlay: (String) -> Unit) {
    val c = LocalContext.current.container
    // "" = all, FAVORITES = favourites, "c:<name>" = category, "t:<name>" = tag
    var filter by remember { mutableStateOf("") }
    var retry by remember { mutableIntStateOf(0) }
    val state by rememberLoad(retry) {
        coroutineScope {
            val ch = async { c.api.channels(false) }
            val tags = async { c.api.channelTags() }
            val cats = categoryFilters.map { (k, label) -> async { label to c.api.channelIds(k) } }
            LiveData(ch.await(), tags.await(), cats.map { it.await() }.filter { it.second.isNotEmpty() })
        }
    }

    val ins = LocalTabInsets.current
    Column(Modifier.fillMaxSize().padding(top = ins.calculateTopPadding())) {
        ScreenTitle("Live TV")
        LoadView(state, onRetry = { retry++ }) { data ->
            fun tagsOf(ch: BaseItem) = (ch.allTags + data.tags[ch.id].orEmpty())
                .map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            val tags = data.channels.flatMap { tagsOf(it) }.distinct().sortedBy { it.lowercase() }
            val channels = when {
                filter == FAVORITES -> data.channels.filter { it.userData?.isFavorite == true }
                filter.startsWith("c:") -> data.categories.firstOrNull { it.first == filter.drop(2) }?.second
                    ?.let { ids -> data.channels.filter { it.id in ids } }.orEmpty()
                filter.startsWith("t:") -> data.channels.filter { filter.drop(2) in tagsOf(it) }
                else -> data.channels
            }
            Column {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item { FilterChip(filter == "", { filter = "" }, { Text("Alle") }) }
                    item { FilterChip(filter == FAVORITES, { filter = FAVORITES }, { Text("Favoriten") }) }
                    items(tags) { t -> FilterChip(filter == "t:$t", { filter = "t:$t" }, { Text(t) }) }
                }
                if (channels.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Text("Keine Kanäle in dieser Auswahl", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp + ins.calculateBottomPadding())) {
                    items(channels, key = { it.id }) { ch -> ChannelRow(ch, Modifier.animateItem()) { onPlay(ch.id) } }
                }
            }
        }
    }
}

private const val FAVORITES = "\u0000favorites"

@Composable
private fun ChannelRow(ch: BaseItem, modifier: Modifier, onClick: () -> Unit) {
    val api = LocalContext.current.container.api
    val prog = ch.currentProgram
    Row(
        modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp).tvFocus(RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(96.dp).height(56.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                api.posterUrl(ch, 300), ch.name, Modifier.fillMaxSize().padding(6.dp), contentScale = ContentScale.Fit,
            )
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                listOfNotNull(ch.channelNumber, ch.name).joinToString("  "),
                fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (prog != null) {
                Text(prog.name, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color(0xFFDDDDDD))
                Text(programTime(prog), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LinearProgressIndicator(
                    progress = { programProgress(prog) }, color = Accent, trackColor = Color(0x44FFFFFF),
                    modifier = Modifier.padding(top = 4.dp).fillMaxWidth(),
                )
            } else Text("Keine Programminformationen", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
