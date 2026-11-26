package de.lennart.embyfuse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.work.WorkInfo
import coil.compose.AsyncImage
import de.lennart.embyfuse.container

@Composable
fun DownloadsScreen(onPlay: (String) -> Unit, onBack: () -> Unit) {
    val c = LocalContext.current.container
    val entries by c.downloads.entries.collectAsState()
    val works by c.downloads.workInfos().collectAsState(emptyList())

    fun progress(id: String): Int? = works
        .firstOrNull { "dl:$id" in it.tags && it.state == WorkInfo.State.RUNNING }
        ?.progress?.getInt("p", 0)

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.IconButton(onClick = onBack) {
                androidx.compose.material3.Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück")
            }
            ScreenTitle("Downloads")
        }
        if (entries.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) {
            Text("Keine Downloads", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            items(entries, key = { it.id }) { e ->
                Row(
                    Modifier.fillMaxWidth().tvFocus(RoundedCornerShape(8.dp)).clickable(enabled = e.done) { onPlay(e.id) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.width(70.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        AsyncImage(e.imageUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(e.name, maxLines = 2)
                        e.subtitle?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        if (e.done) {
                            Text("%.2f GB".format(e.size / 1e9), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            val p = progress(e.id)
                            if (p != null) LinearProgressIndicator(
                                progress = { p / 100f }, color = Accent, modifier = Modifier.padding(top = 6.dp).fillMaxWidth(),
                            ) else LinearProgressIndicator(color = Accent, modifier = Modifier.padding(top = 6.dp).fillMaxWidth())
                        }
                    }
                    IconButton(onClick = { c.downloads.remove(e.id) }) {
                        Icon(if (e.done) Icons.Default.Delete else Icons.Default.Close, "Entfernen")
                    }
                }
            }
        }
    }
}
